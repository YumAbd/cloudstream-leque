package com.lagradost.cloudstream3.ui.home

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.ui.CxTheme
import com.lagradost.cloudstream3.ui.settings.Globals.EMULATOR
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import com.lagradost.cloudstream3.utils.AppContextUtils.filterProviderByPreferredMedia
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.UIHelper.navigate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Home pill tabs (V5.0.29): Utama (the normal home), Semua Movie, Siri and Kegemaran.
 * Shared by the home header and [CxBrowseFragment].
 */
object CxHomeTabs {
    /** The tab row; [selected] 0 Utama, 1 Semua Movie, 2 Siri, 3 Kegemaran. */
    fun build(context: android.content.Context, selected: Int, onHome: () -> Unit): View {
        val malay = com.lagradost.cloudstream3.ui.CxScreen.malay(context)
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val labels = listOf(
            Triple(if (malay) "Utama" else "Home", R.drawable.cx_o_home, Color.rgb(56, 189, 248)),
            Triple(if (malay) "Semua Movie" else "All movies", R.drawable.cx_o_movie, Color.rgb(251, 113, 133)),
            Triple(if (malay) "Siri" else "Series", R.drawable.cx_o_series, Color.rgb(167, 139, 250)),
            Triple(if (malay) "Kegemaran" else "Favourites", R.drawable.cx_o_heart, Color.rgb(244, 114, 182)),
        )
        labels.forEachIndexed { i, (label, icon, color) ->
            // Home and Favourites: icon only (the name shows as a tooltip / for TalkBack).
            val iconOnly = i == 0 || i == 3
            val pill = CxTheme.pill(context, if (iconOnly) "" else label, i == selected, icon, color) { v ->
                if (i == selected) return@pill
                val activity = com.lagradost.cloudstream3.CommonActivity.activity ?: return@pill
                when (i) {
                    0 -> onHome()
                    1, 2 -> activity.navigate(R.id.navigation_cx_browse, Bundle().apply { putString("type", if (i == 1) "movie" else "series") })
                    3 -> activity.navigate(R.id.navigation_library)
                }
            }
            // The remote's way up out of a Movie list lands here (see CxInput).
            if (i == selected) pill.tag = com.lagradost.cloudstream3.ui.CxInput.TAB_TAG
            if (iconOnly) {
                pill.contentDescription = label
                androidx.appcompat.widget.TooltipCompat.setTooltipText(pill, label)
                pill.compoundDrawablePadding = 0
                val h = CxTheme.dp(context, 15); val v = CxTheme.dp(context, 11)
                pill.setPadding(h, v, h, v)
                pill.compoundDrawablesRelative[0]?.let { d -> val s = CxTheme.dp(context, 20); d.setBounds(0, 0, s, s); pill.setCompoundDrawablesRelative(d, null, null, null) }
            }
            row.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = CxTheme.dp(context, 8)
            })
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false; clipToPadding = false
            tag = "cx_home_tabs_row"
            addView(row)
        }
    }

    /** Puts the tabs at the top of the home header (once). */
    fun addTo(header: ViewGroup, tv: Boolean) {
        if (header.findViewWithTag<View>("cx_home_tabs") != null) return
        val ctx = header.context
        val tabs = build(ctx, 0) {}
        tabs.tag = "cx_home_tabs"
        val side = CxTheme.dp(ctx, if (tv) 14 else 12)
        tabs.setPadding(side, CxTheme.dp(ctx, if (tv) 4 else 8), side, CxTheme.dp(ctx, 6))
        // Phone: under the banner; TV: above it.
        val index = if (tv) minOf(1, header.childCount) else {
            val banner = header.findViewById<View?>(R.id.home_preview_viewpager_text)
            if (banner != null && banner.parent === header) header.indexOfChild(banner) + 1 else minOf(1, header.childCount)
        }
        header.addView(tabs, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
}

/**
 * "Semua Movie" / "Siri" (V5.0.29): every title of the chosen source (or of all extensions) in one
 * poster grid, with genre (the source's sections), year and sort filters, a search box and three
 * poster sizes. Touch, remote (D-pad), mouse and keyboard friendly.
 */
class CxBrowseFragment : Fragment() {
    private data class Entry(val item: SearchResponse, val section: String, val order: Int) {
        val year: Int? get() = when (item) {
            is MovieSearchResponse -> item.year
            is TvSeriesSearchResponse -> item.year
            is AnimeSearchResponse -> item.year
            else -> null
        }
    }

    private val tv get() = isLayout(TV or EMULATOR)
    private val malay get() = com.lagradost.cloudstream3.ui.CxScreen.malay(requireContext())
    private fun t(ms: String, en: String) = if (malay) ms else en
    private fun dp(v: Int) = CxTheme.dp(requireContext(), v)

    private val type get() = arguments?.getString("type") ?: "movie"
    private val prefs get() = PreferenceManager.getDefaultSharedPreferences(requireContext())

    private val all = mutableListOf<Entry>()
    private val seen = HashSet<String>()
    private var shown: List<Entry> = emptyList()
    private var genre: String? = null
    private var year: Int? = null
    private var sort = 0
    private var query = ""
    private var page = 0
    private var hasMore = true
    private var loading: Job? = null
    /** True from the first request of a page until its last answer. */
    private var isLoading = false
    private var focusGiven = false
    /** null = all extensions. */
    private var source: String? = null

    private lateinit var grid: RecyclerView
    private lateinit var layout: GridLayoutManager
    private lateinit var count: TextView
    private lateinit var status: TextView
    private lateinit var progress: com.google.android.material.progressindicator.LinearProgressIndicator
    private var loadDone = 0
    private var loadTotal = 0
    private lateinit var sourcePill: TextView
    private lateinit var genrePill: TextView
    private lateinit var yearPill: TextView
    private lateinit var sortPill: TextView

    private fun matchesType(t: TvType?): Boolean = when (type) {
        "movie" -> t == null || t in setOf(TvType.Movie, TvType.AnimeMovie, TvType.Documentary, TvType.Torrent)
        "series" -> t == null || t in setOf(TvType.TvSeries, TvType.Anime, TvType.OVA, TvType.Cartoon, TvType.AsianDrama, TvType.Documentary)
        else -> true
    }

    private fun providers(): List<MainAPI> = runCatching {
        requireContext().filterProviderByPreferredMedia(hasHomePageIsRequired = true)
    }.getOrDefault(emptyList()).filter { api -> api.hasMainPage && api.supportedTypes.any { matchesType(it) } }

    private val posterSize get() = prefs.getInt("cx_browse_size", 1).coerceIn(0, 2)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        source = savedInstanceState?.getString("source", null) ?: DataStoreHelper.currentHomePage
            ?.takeIf { name -> providers().any { it.name == name } }
        val side = dp(if (tv) 18 else 12)
        // The same fixed top bar as the Movie home; the content below it has the side margins.
        val outer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(CxHomeBar.build(ctx, if (type == "series") 2 else 1, null) {
            activity?.navigate(R.id.navigation_home)
        }.first, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(side + bars.left, 0, side + bars.right, 0); insets
        }
        outer.addView(root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Title, source and count.
        val small = !tv && CxTheme.compact(ctx)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(if (small) 6 else 12), 0, dp(if (small) 6 else 8)) }
        head.addView(TextView(ctx).apply {
            text = if (type == "series") t("Semua siri", "All series") else t("Semua movie", "All movies")
            textSize = if (tv) 24f else if (small) 18f else 21f; setTextColor(CxTheme.FG); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        })
        count = TextView(ctx).apply { textSize = if (small) 12f else 13f; setTextColor(CxTheme.MUTED); setPadding(dp(if (small) 8 else 12), 0, 0, 0); setSingleLine(true) }
        head.addView(count, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sourcePill = CxTheme.pill(ctx, "", icon = R.drawable.cx_o_source, iconColor = Color.rgb(52, 211, 153)) { chooseSource() }
        sourcePill.maxWidth = dp(if (tv) 320 else if (small) 160 else 220); sourcePill.ellipsize = TextUtils.TruncateAt.END
        head.addView(sourcePill)
        root.addView(head)

        // Filters, poster size and search.
        val filters = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) }
        val search = EditText(ctx).apply {
            hint = t("Cari tajuk…", "Search titles…"); setHintTextColor(CxTheme.MUTED); setTextColor(CxTheme.FG); textSize = 14f
            setSingleLine(true); inputType = InputType.TYPE_CLASS_TEXT; imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = CxTheme.pillStates(ctx)
            if (small) { textSize = 13f; setPadding(dp(14), dp(8), dp(14), dp(8)); minWidth = dp(120) }
            else { setPadding(dp(18), dp(11), dp(18), dp(11)); minWidth = dp(170) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim().orEmpty(); refresh() }
            })
        }
        filters.addView(search, lp())
        genrePill = CxTheme.pill(ctx, "", icon = R.drawable.cx_o_genre, iconColor = Color.rgb(251, 191, 36)) { chooseGenre() }
        genrePill.tag = com.lagradost.cloudstream3.ui.CxInput.BROWSE_UP_TAG
        yearPill = CxTheme.pill(ctx, "", icon = R.drawable.cx_o_calendar, iconColor = Color.rgb(96, 165, 250)) { chooseYear() }
        sortPill = CxTheme.pill(ctx, "", icon = R.drawable.cx_o_sort, iconColor = Color.rgb(244, 114, 182)) { chooseSort() }
        filters.addView(genrePill, lp()); filters.addView(yearPill, lp()); filters.addView(sortPill, lp())
        // Poster size: one grid button with a small drop-down (Small / Medium / Large).
        val sizeButton = ImageView(ctx).apply {
            setImageResource(R.drawable.cx_o_grid); imageTintList = android.content.res.ColorStateList.valueOf(Color.rgb(45, 212, 191))
            contentDescription = t("Saiz poster", "Poster size")
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
            background = CxTheme.pillStates(ctx); val p = dp(10); setPadding(p, p, p, p)
            isFocusable = true; isClickable = true
        }
        sizeButton.setOnClickListener { v ->
            val labels = listOf(t("Kecil", "Small"), t("Sederhana", "Medium"), t("Besar", "Large"))
            val menu = androidx.appcompat.widget.PopupMenu(ctx, v)
            labels.forEachIndexed { i, label -> menu.menu.add(0, i, i, label).apply { isCheckable = true; isChecked = i == posterSize } }
            menu.menu.setGroupCheckable(0, true, true)
            menu.setOnMenuItemClickListener { item ->
                prefs.edit().putInt("cx_browse_size", item.itemId).apply()
                updateSpan(grid.width); grid.adapter?.notifyDataSetChanged(); true
            }
            menu.show()
        }
        filters.addView(sizeButton, LinearLayout.LayoutParams(dp(if (small) 38 else 44), dp(if (small) 38 else 44)).apply { marginEnd = dp(8) })
        root.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(filters) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        // Loading: a moving gradient bar right under the filters, easy to see.
        progress = com.google.android.material.progressindicator.LinearProgressIndicator(ctx).apply {
            isIndeterminate = true; setIndicatorColor(*CxTheme.GRADIENT); trackColor = CxTheme.withAlpha(Color.WHITE, 28)
            trackCornerRadius = dp(3); trackThickness = dp(5); visibility = View.INVISIBLE
        }
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        layout = object : GridLayoutManager(ctx, 4) {
            override fun requestChildRectangleOnScreen(parent: RecyclerView, child: View, rect: android.graphics.Rect, immediate: Boolean, focusedChildVisible: Boolean): Boolean {
                if (!tv) return super.requestChildRectangleOnScreen(parent, child, rect, immediate, focusedChildVisible)
                // TV remote: keep the focused row in the middle; moving left / right in a row does not scroll.
                val dy = (child.top + child.height / 2) - (parent.height - parent.paddingBottom) / 2
                if (dy == 0) return false
                if (immediate) parent.scrollBy(0, dy) else parent.smoothScrollBy(0, dy)
                return true
            }
        }
        grid = RecyclerView(ctx).apply {
            layoutManager = this@CxBrowseFragment.layout; adapter = Adapter(); clipToPadding = false
            tag = "cx_browse_grid"
            setPadding(0, 0, 0, dp(24)); itemAnimator = null
            addOnLayoutChangeListener { _, l, _, r, _, ol, _, or_, _ -> if (r - l != or_ - ol) post { updateSpan(r - l) } }
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (dy > 0 && layout.findLastVisibleItemPosition() >= shown.size - layout.spanCount * 4) loadMore()
                }
            })
        }
        status = TextView(ctx).apply {
            textSize = 15f; setTextColor(CxTheme.FG); gravity = Gravity.CENTER; visibility = View.GONE
            background = CxTheme.solid(ctx, Color.argb(200, 12, 24, 38), 22, CxTheme.STROKE)
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        root.addView(FrameLayout(ctx).apply {
            addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = dp(48) })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        updatePills()
        return outer
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("source", source)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.requestApplyInsets(view)
        if (all.isEmpty()) reload() else refresh()
    }

    private fun updateSpan(width: Int) {
        if (width <= 0 || !isAdded) return
        val small = !tv && CxTheme.compact(requireContext())
        val cell = dp(when (posterSize) { 0 -> if (tv) 112 else if (small) 84 else 96; 2 -> if (tv) 190 else if (small) 140 else 150; else -> if (tv) 146 else if (small) 100 else 118 })
        val span = maxOf(2, width / cell)
        if (layout.spanCount != span) { layout.spanCount = span; grid.adapter?.notifyDataSetChanged() }
    }

    private fun updatePills() {
        sourcePill.text = t("Sumber: ", "Source: ") + (source ?: t("Semua extension", "All extensions"))
        genrePill.text = genre ?: t("Genre", "Genre")
        yearPill.text = year?.toString() ?: t("Tahun", "Year")
        sortPill.text = sortNames()[sort]
        CxTheme.setPillSelected(genrePill, genre != null)
        CxTheme.setPillSelected(yearPill, year != null)
    }

    private fun sortNames() = listOf(t("Terkini", "Latest"), t("A – Z", "A – Z"), t("Tahun terbaru", "Newest year"))

    private fun choose(title: String, names: List<String>, selected: Int, pick: (Int) -> Unit) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(names.toTypedArray(), selected) { d, i -> d.dismiss(); pick(i) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun chooseSource() {
        val apis = providers().map { it.name }
        val names = listOf(t("Semua extension", "All extensions")) + apis
        choose(t("Sumber", "Source"), names, source?.let { apis.indexOf(it) + 1 } ?: 0) { i ->
            val next = if (i == 0) null else apis[i - 1]
            if (next != source) {
                source = next
                // The same source on the Movie home (All extensions only applies here).
                if (next != null) DataStoreHelper.currentHomePage = next
                // A newly chosen extension is fetched fresh, not from the cache.
                com.lagradost.cloudstream3.ui.CxMainCache.invalidate(next)
                reload()
            }
        }
    }

    private fun chooseGenre() {
        val sections = all.filter { matchesType(it.item.type) }.groupingBy { it.section }.eachCount().entries.sortedByDescending { it.value }
        val names = listOf(t("Semua genre", "All genres")) + sections.map { "${it.key}  (${it.value})" }
        choose(t("Genre", "Genre"), names, genre?.let { g -> sections.indexOfFirst { it.key == g } + 1 } ?: 0) { i ->
            genre = if (i == 0) null else sections[i - 1].key; refresh()
        }
    }

    private fun chooseYear() {
        val years = all.mapNotNull { it.year }.distinct().sortedDescending()
        if (years.isEmpty()) {
            com.lagradost.cloudstream3.CommonActivity.showToast(t("Sumber ini tiada maklumat tahun", "This source has no years"))
            return
        }
        val names = listOf(t("Semua tahun", "All years")) + years.map { it.toString() }
        choose(t("Tahun", "Year"), names, year?.let { years.indexOf(it) + 1 } ?: 0) { i ->
            year = if (i == 0) null else years[i - 1]; refresh()
        }
    }

    private fun chooseSort() = choose(t("Susun", "Sort"), sortNames(), sort) { sort = it; refresh() }

    private fun reload() {
        loading?.cancel(); loading = null; isLoading = false
        all.clear(); seen.clear(); page = 0; hasMore = true; genre = null; year = null
        updatePills(); refresh(); loadMore()
    }

    private fun loadMore() {
        if (isLoading || !hasMore || !isAdded) return
        val apis = providers().let { list -> source?.let { s -> list.filter { it.name == s } } ?: list }
        if (apis.isEmpty()) {
            hasMore = false
            status.text = t("Tiada sumber movie. Pasang extension di Tetapan > Extension.", "No movie sources. Add extensions in Settings > Extensions.")
            status.visibility = View.VISIBLE
            return
        }
        val next = page + 1
        // One request per section, so titles appear as soon as the first section arrives
        // (a heavy source no longer keeps the screen empty until everything is loaded).
        val jobs = apis.flatMap { api -> if (api.mainPage.isEmpty()) listOf(api to null) else api.mainPage.indices.map { api to it } }
        loadDone = 0; loadTotal = jobs.size
        isLoading = true
        refresh()
        loading = viewLifecycleOwner.lifecycleScope.launch {
            val gate = Semaphore(6)
            val perApi = apis.associate { it.name to Semaphore(if (it.sequentialMainPage) 1 else 3) }
            var anyNext = false
            jobs.map { (api, index) ->
                async(Dispatchers.IO) {
                    perApi.getValue(api.name).withPermit {
                        gate.withPermit {
                            if (api.sequentialMainPage && index != null && index > 0) kotlinx.coroutines.delay(api.sequentialMainPageDelay)
                            val result = runCatching { APIRepository(api).getMainPage(next, index) }.getOrNull()
                            val pages = (result as? Resource.Success)?.value.orEmpty().filterNotNull()
                            withContext(Dispatchers.Main) {
                                if (!isAdded) return@withContext
                                loadDone++
                                for (p in pages) {
                                    if (p.hasNext) anyNext = true
                                    for (list in p.items) for (item in list.list) {
                                        val key = item.apiName + "|" + item.url
                                        if (seen.add(key)) all += Entry(item, list.name, all.size)
                                    }
                                }
                                refresh()
                            }
                        }
                    }
                }
            }.awaitAll()
            page = next
            hasMore = anyNext && next < 20
            isLoading = false
            refresh()
            // Filters can leave too few titles to scroll: fetch more.
            if (hasMore && shown.size < layout.spanCount * 3) loadMore()
        }
    }

    private fun refresh() {
        if (!isAdded || !::grid.isInitialized) return
        var list = all.filter { matchesType(it.item.type) }
        genre?.let { g -> list = list.filter { it.section == g } }
        year?.let { y -> list = list.filter { it.year == y } }
        if (query.isNotEmpty()) list = list.filter { it.item.name.contains(query, ignoreCase = true) }
        list = when (sort) {
            1 -> list.sortedBy { it.item.name.lowercase() }
            2 -> list.sortedWith(compareByDescending<Entry> { it.year ?: 0 }.thenBy { it.order })
            else -> list
        }
        val before = shown
        val wasSkeleton = skeleton
        shown = list
        // Remote: once the first posters are in, put the focus on the first one (unless the user
        // is already somewhere on this page or in the side menu).
        if (tv && !focusGiven && list.isNotEmpty()) {
            focusGiven = true
            grid.post {
                val inRail = activity?.findViewById<View?>(R.id.nav_rail_view)?.hasFocus() == true
                if (isAdded && !inRail && view?.findFocus().let { it == null || it === grid }) {
                    (layout.findViewByPosition(0) ?: grid.getChildAt(0))?.requestFocus()
                }
            }
        }
        val busy = isLoading
        count.text = if (malay) "${list.size} tajuk" else "${list.size} titles"
        val appended = !wasSkeleton && !skeleton && before.isNotEmpty() && list.size > before.size &&
            before.indices.all { before[it] === list[it] }
        when {
            appended -> grid.adapter?.notifyItemRangeInserted(before.size, list.size - before.size)
            !wasSkeleton && !skeleton && list.size == before.size && list.indices.all { before[it] === list[it] } -> {}
            else -> grid.adapter?.notifyDataSetChanged()
        }
        progress.visibility = if (busy) View.VISIBLE else View.INVISIBLE
        when {
            // Still loading: say so (with progress), never "no titles".
            busy && list.isEmpty() -> {
                status.visibility = View.VISIBLE
                status.text = t("Memuatkan…", "Loading…") +
                    (if (loadTotal > 0) "  " + (loadDone * 100 / loadTotal).coerceIn(0, 100) + "%" else "")
            }
            list.isEmpty() -> {
                status.visibility = View.VISIBLE
                status.text = if (all.isEmpty()) t("Tiada tajuk dari sumber ini.", "No titles from this source.")
                    else t("Tiada tajuk sepadan dengan penapis.", "No titles match the filters.")
            }
            else -> status.visibility = View.GONE
        }
        updatePills()
    }

    private inner class Holder(root: View, val poster: ImageView, val title: TextView, val badge: TextView, val sub: TextView) : RecyclerView.ViewHolder(root)

    private val skeleton get() = shown.isEmpty() && isLoading

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        init { setHasStableIds(true) }

        override fun getItemId(position: Int): Long =
            shown.getOrNull(position)?.let { (it.item.apiName + "|" + it.item.url).hashCode().toLong() and 0xffffffffL }
                ?: (-1L - position)

        // While the first titles load: grey poster shapes that gently pulse.
        override fun getItemCount() = if (skeleton) layout.spanCount * 3 else shown.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(8))
                isFocusable = true; isClickable = true
                background = android.graphics.drawable.StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), CxTheme.solid(ctx, Color.argb(60, 255, 255, 255), 16, Color.WHITE, 2))
                    addState(intArrayOf(android.R.attr.state_hovered), CxTheme.solid(ctx, Color.argb(40, 255, 255, 255), 16))
                    addState(intArrayOf(android.R.attr.state_pressed), CxTheme.solid(ctx, Color.argb(40, 255, 255, 255), 16))
                    addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                }
            }
            val frame = object : FrameLayout(ctx) {
                override fun onMeasure(w: Int, h: Int) {
                    val width = MeasureSpec.getSize(w)
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(width * 3 / 2, MeasureSpec.EXACTLY))
                }
            }.apply {
                background = CxTheme.solid(ctx, CxTheme.SURFACE_HIGH, 14)
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(14).toFloat())
                    }
                }
            }
            val poster = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            frame.addView(poster, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val badge = TextView(ctx).apply {
                textSize = 10f; setTextColor(CxTheme.ON_ACCENT); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                background = CxTheme.gradient(ctx, 8); setPadding(dp(7), dp(2), dp(7), dp(2))
            }
            frame.addView(badge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { setMargins(dp(6), dp(6), 0, 0) })
            card.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val title = TextView(ctx).apply {
                textSize = 13f; setTextColor(CxTheme.FG); setLines(2); ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(2), dp(6), dp(2), 0)
            }
            val sub = TextView(ctx).apply { textSize = 11f; setTextColor(CxTheme.MUTED); setSingleLine(true); ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(1), dp(2), 0) }
            card.addView(title); card.addView(sub)
            card.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return Holder(card, poster, title, badge, sub)
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val pulse = h.itemView.getTag(R.id.home_preview_viewpager) as? android.animation.ObjectAnimator
            val e = shown.getOrNull(position)
            if (e == null) {
                h.title.text = ""; h.sub.text = ""; h.badge.visibility = View.GONE
                h.poster.loadImage(null as String?); h.poster.setImageDrawable(null)
                h.itemView.setOnClickListener(null); h.itemView.isFocusable = false
                if (pulse == null && !com.lagradost.cloudstream3.ui.CxLite.on(h.itemView.context)) {
                    val anim = android.animation.ObjectAnimator.ofFloat(h.itemView, View.ALPHA, 0.35f, 0.9f).apply {
                        duration = 750; repeatMode = android.animation.ValueAnimator.REVERSE; repeatCount = android.animation.ValueAnimator.INFINITE
                        startDelay = (position % layout.spanCount) * 90L
                    }
                    h.itemView.setTag(R.id.home_preview_viewpager, anim); anim.start()
                } else if (pulse != null && !pulse.isStarted) pulse.start()
                return
            }
            pulse?.cancel(); h.itemView.alpha = 1f; h.itemView.isFocusable = true
            val item = e.item
            h.title.text = item.name
            h.title.textSize = if (posterSize == 0 || (!tv && CxTheme.compact(h.itemView.context))) 12f else 13f
            h.sub.text = listOfNotNull(e.year?.toString(), if (source == null) item.apiName else e.section).joinToString(" · ")
            val q = item.quality?.name
            h.badge.text = q; h.badge.visibility = if (q.isNullOrBlank()) View.GONE else View.VISIBLE
            h.poster.loadImage(item.posterUrl, item.posterHeaders)
            h.itemView.contentDescription = item.name
            h.itemView.setOnClickListener { activity?.loadSearchResult(item) }
        }
    }
}
