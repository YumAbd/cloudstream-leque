package com.lagradost.cloudstream3.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getActivity
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.ui.CxScreen
import com.lagradost.cloudstream3.ui.CxTheme
import com.lagradost.cloudstream3.ui.CxHomeExtras
import com.lagradost.cloudstream3.ui.CxLite
import com.lagradost.cloudstream3.ui.CxVoice
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.ui.result.ResultViewModel2
import com.lagradost.cloudstream3.ui.result.START_ACTION_RESUME_LATEST
import com.lagradost.cloudstream3.ui.result.getId
import com.lagradost.cloudstream3.utils.AppContextUtils.html
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.SingleSelectionHelper.showBottomDialog
import com.lagradost.cloudstream3.utils.UIHelper.navigate
import java.util.concurrent.CopyOnWriteArraySet

private fun dp(c: Context, v: Int) = CxTheme.dp(c, v)
private fun ms(c: Context, malay: String, english: String) = if (CxScreen.malay(c)) malay else english

private fun roundClip(view: View, radiusDp: Int) {
    view.clipToOutline = true
    view.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(v: View, outline: Outline) {
            outline.setRoundRect(0, 0, v.width, v.height, dp(v.context, radiusDp).toFloat())
        }
    }
}

/**
 * The Movie top bar (V5.0.29), fixed while the page scrolls: logo on the left, search, library and
 * downloads on the right, then the tabs (Utama / Semua Movie / Siri / Kegemaran) and the source.
 */
object CxHomeBar {
    private fun iconButton(context: Context, icon: Int, color: Int, label: String, onClick: () -> Unit) = ImageView(context).apply {
        setImageResource(icon); imageTintList = ColorStateList.valueOf(color)
        contentDescription = label
        androidx.appcompat.widget.TooltipCompat.setTooltipText(this, label)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), CxTheme.solid(context, CxTheme.withAlpha(color, 90), 22, Color.WHITE, 2))
            addState(intArrayOf(android.R.attr.state_pressed), CxTheme.solid(context, CxTheme.withAlpha(color, 90), 22))
            addState(intArrayOf(), CxTheme.solid(context, CxTheme.withAlpha(color, 38), 22, CxTheme.withAlpha(color, 120)))
        }
        val p = dp(context, if (CxTheme.compact(context)) 7 else 9); setPadding(p, p, p, p)
        isFocusable = true; isClickable = true
        setOnClickListener { onClick() }
    }

    /**
     * The bar. [onSource] opens the source choice, [onHome] goes back to the normal home.
     * Returns the bar and its source pill (to update its text).
     */
    fun build(context: Context, selectedTab: Int, onSource: (() -> Unit)?, onHome: () -> Unit): Pair<LinearLayout, TextView?> {
        val tv = com.lagradost.cloudstream3.ui.settings.Globals.isLayout(com.lagradost.cloudstream3.ui.settings.Globals.TV or com.lagradost.cloudstream3.ui.settings.Globals.EMULATOR)
        val small = !tv && CxTheme.compact(context)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(240, 5, 12, 21), Color.argb(215, 5, 12, 21), Color.argb(150, 5, 12, 21)))
            isClickable = true // touches do not fall through to the list behind
        }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.leque_launcher_foreground); scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "CloudXtream"
        }, LinearLayout.LayoutParams(dp(context, if (small) 30 else 40), dp(context, if (small) 30 else 40)))
        row.addView(TextView(context).apply {
            text = "CloudXtream"; textSize = if (tv) 21f else if (small) 16f else 19f; setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            // Very narrow screens: the logo alone, so the buttons keep their room.
            if (context.resources.configuration.screenWidthDp in 1 until 340) visibility = View.GONE
            setTextColor(CxTheme.FG); setPadding(dp(context, 6), 0, 0, 0); setSingleLine(true)
        })
        if (CxHomeExtras.kids(context)) row.addView(TextView(context).apply {
            text = ms(context, "🧸 Kanak-kanak", "🧸 Kids"); textSize = 12f; setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.rgb(4, 18, 30)); background = CxTheme.solid(context, Color.rgb(251, 191, 36), 12)
            setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(context, 10) })
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val gap = dp(context, if (small) 5 else 8)
        val button = dp(context, if (small) 36 else 42)
        fun add(v: View) = row.addView(v, LinearLayout.LayoutParams(button, button).apply { marginStart = gap })
        if (CxVoice.available(context)) add(iconButton(context, R.drawable.cx_o_mic, Color.rgb(251, 113, 133), ms(context, "Carian suara", "Voice search")) {
            context.getActivity()?.let { CxVoice.start(it) }
        })
        add(iconButton(context, R.drawable.cx_o_search, Color.rgb(167, 139, 250), ms(context, "Cari", "Search")) {
            context.getActivity()?.navigate(R.id.navigation_search)
        })
        add(iconButton(context, R.drawable.cx_o_library, Color.rgb(96, 165, 250), context.getString(R.string.library)) {
            context.getActivity()?.navigate(R.id.navigation_library)
        })
        add(iconButton(context, R.drawable.cx_o_download, Color.rgb(74, 222, 128), context.getString(R.string.title_downloads)) {
            context.getActivity()?.navigate(R.id.navigation_downloads)
        })
        bar.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Tabs, then the source on the same scrolling row.
        val tabs = CxHomeTabs.build(context, selectedTab, onHome)
        var sourcePill: TextView? = null
        if (onSource != null) {
            val inner = ((tabs as ViewGroup).getChildAt(0) as LinearLayout)
            sourcePill = CxTheme.pill(context, ms(context, "Sumber", "Source"), icon = R.drawable.cx_o_source, iconColor = Color.rgb(52, 211, 153)) { onSource() }.apply {
                maxWidth = dp(context, 260); ellipsize = TextUtils.TruncateAt.END
            }
            inner.addView(sourcePill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(context, 4) })
        }
        bar.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(context, if (small) 6 else 8) })
        sourcePill?.tag = "cx_source_pill"
        val side = dp(context, if (tv) 16 else 12)
        // The Movie page's own root uses up the window insets, so the bar would never hear about the
        // status bar and slid under it: read the window's insets directly as well.
        var sides = 0 to 0
        fun pad(v: View) {
            val top = statusTop(v)
            if (v.paddingTop != top + dp(context, 6) || v.paddingLeft != side + sides.first)
                v.setPadding(side + sides.first, top + dp(context, if (small) 4 else 6), side + sides.second, dp(context, if (small) 6 else 10))
        }
        bar.setPadding(side, dp(context, if (small) 4 else 6), side, dp(context, if (small) 6 else 10))
        ViewCompat.setOnApplyWindowInsetsListener(bar) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            sides = bars.left to bars.right
            pad(v); insets
        }
        bar.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { pad(v); v.post { pad(v) } }
            override fun onViewDetachedFromWindow(v: View) {}
        })
        bar.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> if (v.paddingTop != statusTop(v) + dp(context, 6)) v.post { pad(v) } }
        return bar to sourcePill
    }

    /** Height of the status bar (and notch) over the top of the page; 0 when the app is not drawn under it. */
    fun statusTop(v: View): Int {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return 0
        val insets = ViewCompat.getRootWindowInsets(v) ?: return 0
        return insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
    }

    /** Shows the Home source on the bar's source pill. */
    fun setSource(root: View?, name: String?) {
        val pill = root?.findViewWithTag<TextView>("cx_source_pill") ?: return
        pill.text = ms(pill.context, "Sumber: ", "Source: ") + (name ?: "—")
    }

    /** Puts the fixed bar on the Movie home; the list scrolls underneath it. */
    @SuppressLint("ClickableViewAccessibility")
    fun attach(fragment: Fragment, root: ViewGroup, list: RecyclerView, loading: ViewGroup?, apiHolder: View?, changeApi: View?,
               apiName: androidx.lifecycle.LiveData<String>, refresh: (() -> Unit)? = null) {
        val ctx = root.context
        if (root.findViewWithTag<View>("cx_home_bar") != null) return
        // Upstream's own floating source button and buttons are replaced by the bar.
        apiHolder?.visibility = View.GONE
        val (bar, sourcePill) = build(ctx, 0, { changeApi?.performClick() }) {}
        bar.tag = "cx_home_bar"
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        bar.elevation = dp(ctx, 4).toFloat()
        list.clipToPadding = false
        bar.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) {
                val h = bottom - top
                list.setPadding(list.paddingLeft, h, list.paddingRight, list.paddingBottom)
                loading?.setPadding(loading.paddingLeft, h, loading.paddingRight, loading.paddingBottom)
            }
        }
        runCatching {
            apiName.observe(fragment.viewLifecycleOwner) { name ->
                sourcePill?.text = ms(ctx, "Sumber: ", "Source: ") + (name ?: "—")
            }
        }
        loading?.let { CxHomeProgress.attach(it) }
        // Cached lists older than 5 minutes are fetched again (on return to the page and every minute).
        if (refresh != null) {
            val tick = object : Runnable {
                override fun run() {
                    if (fragment.isResumed) runCatching { refresh() }
                    bar.postDelayed(this, 60_000)
                }
            }
            bar.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { v.removeCallbacks(tick); v.postDelayed(tick, 2_000) }
                override fun onViewDetachedFromWindow(v: View) { v.removeCallbacks(tick) }
            })
        }
        ViewCompat.requestApplyInsets(bar)
    }
}

/** Progress of the home page while its extension loads: name, bar and percentage. */
object CxHomeProgress {
    @Volatile private var api: String? = null
    @Volatile private var done = 0
    @Volatile private var total = 0
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    private fun changed() = main.post { listeners.forEach { runCatching { it() } } }

    /** Called when the home starts loading [name] with [sections] sections. */
    fun start(name: String, sections: Int) { api = name; done = 0; total = sections; changed() }

    /** Called after each section (whether it loaded or failed). */
    fun step(name: String) { if (name == api) { done = (done + 1).coerceAtMost(total); changed() } }

    fun attach(loading: ViewGroup) {
        val ctx = loading.context
        if (loading.findViewWithTag<View>("cx_home_progress") != null) return
        val card = LinearLayout(ctx).apply {
            tag = "cx_home_progress"
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = CxTheme.solid(ctx, Color.argb(232, 10, 22, 36), 24, CxTheme.STROKE)
            setPadding(dp(ctx, 22), dp(ctx, 18), dp(ctx, 22), dp(ctx, 18))
            elevation = dp(ctx, 8).toFloat()
        }
        val title = TextView(ctx).apply { textSize = 16f; setTextColor(CxTheme.FG); setTypeface(Typeface.DEFAULT, Typeface.BOLD); gravity = Gravity.CENTER }
        val bar = LinearProgressIndicator(ctx).apply {
            setIndicatorColor(*CxTheme.GRADIENT); trackColor = CxTheme.withAlpha(Color.WHITE, 30)
            trackCornerRadius = dp(ctx, 4); trackThickness = dp(ctx, 8); max = 100
        }
        val percent = TextView(ctx).apply { textSize = 15f; setTypeface(Typeface.DEFAULT, Typeface.BOLD); setTextColor(CxTheme.FG); gravity = Gravity.CENTER; setPadding(0, dp(ctx, 8), 0, 0) }
        card.addView(title)
        card.addView(bar, LinearLayout.LayoutParams(dp(ctx, 260), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 12) })
        card.addView(percent)
        loading.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val update = {
            val name = api
            title.text = ms(ctx, "Memuatkan…", "Loading…")
            if (total <= 0 || name == null) {
                if (!bar.isIndeterminate) { bar.visibility = View.INVISIBLE; bar.isIndeterminate = true; bar.visibility = View.VISIBLE }
                percent.text = "0%"
            } else {
                val pct = (done * 100 / total).coerceIn(0, 100)
                if (bar.isIndeterminate) { bar.visibility = View.INVISIBLE; bar.isIndeterminate = false; bar.visibility = View.VISIBLE }
                bar.setProgressCompat(maxOf(pct, 3), true)
                percent.text = "$pct%"
            }
        }
        val listener: () -> Unit = { update() }
        card.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { listeners.add(listener); update() }
            override fun onViewDetachedFromWindow(v: View) { listeners.remove(listener) }
        })
        update()
    }
}

/**
 * Featured titles (V5.0.29), website-slider style and smaller than before: the poster on the left,
 * then title, details, description, Play and Bookmark. Slides by itself; swipe or use the remote.
 */
object CxHero {
    private const val TAG = "cx_hero"

    private fun watchLabel(ctx: Context, type: WatchType) =
        if (type == WatchType.NONE) ms(ctx, "Simpan", "Bookmark") else ctx.getString(type.stringRes)

    fun bind(header: View, tv: Boolean, preview: Resource<Pair<Boolean, List<LoadResponse>>>, viewModel: HomeViewModel) {
        val root = header as? ViewGroup ?: return
        val ctx = root.context
        // Hide upstream's big banner (phone) / big card (TV) and its own profile row.
        val oldBlock: View? = if (tv) {
            var v: View? = root.findViewById(R.id.home_preview_info_btt)
            while (v != null && v.parent !== root) v = v.parent as? View
            v
        } else root.findViewById(R.id.home_preview_viewpager_text)
        oldBlock?.visibility = View.GONE
        root.findViewById<View?>(R.id.alternative_account_padding)?.visibility = View.GONE
        if (tv) (root.layoutParams as? ViewGroup.MarginLayoutParams)?.let { if (it.topMargin != 0) { it.topMargin = 0; root.layoutParams = it } }

        var hero = root.findViewWithTag<FrameLayout>(TAG)
        if (hero == null) {
            hero = create(ctx, tv, viewModel)
            val index = oldBlock?.let { root.indexOfChild(it) + 1 } ?: minOf(1, root.childCount)
            root.addView(hero, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        runCatching { CxHomeLive.bind(root, hero) }
        val state = hero.getTag(R.id.home_preview_viewpager) as State
        when (preview) {
            is Resource.Success -> {
                hero.visibility = View.VISIBLE
                state.hasMore = preview.value.first
                state.submit(preview.value.second)
            }
            is Resource.Loading -> { hero.visibility = View.VISIBLE; state.submit(emptyList()) }
            else -> hero.visibility = View.GONE
        }
    }

    private class State(val pager: ViewPager2, val dots: LinearLayout, val adapter: Adapter) {
        var hasMore = false
        val handler = Handler(Looper.getMainLooper())
        var lastTouch = 0L
        val tick = object : Runnable {
            override fun run() {
                val count = adapter.items.size
                val idle = System.currentTimeMillis() - lastTouch > 8000
                if (count > 1 && idle && pager.isAttachedToWindow && !pager.hasFocus() && !CxLite.on(pager.context)) {
                    pager.setCurrentItem((pager.currentItem + 1) % count, true)
                }
                handler.postDelayed(this, 7000)
            }
        }
        fun submit(list: List<LoadResponse>) {
            val skeleton = list.isEmpty()
            adapter.skeleton = skeleton
            if (adapter.items != list || skeleton) {
                adapter.items = list.toList()
                adapter.notifyDataSetChanged()
            }
            updateDots()
        }
        fun updateDots() {
            val ctx = dots.context
            val count = minOf(adapter.items.size, 12)
            if (dots.childCount != count) {
                dots.removeAllViews()
                repeat(count) { dots.addView(View(ctx), LinearLayout.LayoutParams(dp(ctx, 7), dp(ctx, 7)).apply { marginStart = dp(ctx, 3); marginEnd = dp(ctx, 3) }) }
            }
            val current = pager.currentItem
            for (i in 0 until dots.childCount) {
                val on = i == current % maxOf(1, count)
                val lp = dots.getChildAt(i).layoutParams
                lp.width = dp(ctx, if (on) 20 else 7); dots.getChildAt(i).layoutParams = lp
                dots.getChildAt(i).background = if (on) CxTheme.gradient(ctx, 4) else CxTheme.solid(ctx, CxTheme.withAlpha(Color.WHITE, 70), 4)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun create(ctx: Context, tv: Boolean, viewModel: HomeViewModel): FrameLayout {
        val height = dp(ctx, if (tv) 250 else if (CxTheme.compact(ctx)) 192 else 226)
        val box = FrameLayout(ctx).apply { tag = TAG; setPadding(dp(ctx, if (tv) 14 else 12), dp(ctx, 6), dp(ctx, if (tv) 14 else 12), 0) }
        val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val pager = ViewPager2(ctx).apply { offscreenPageLimit = 1 }
        val adapter = Adapter(tv, viewModel, height)
        pager.adapter = adapter
        val dots = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(ctx, 8), 0, dp(ctx, 4)) }
        column.addView(pager, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        column.addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val state = State(pager, dots, adapter)
        adapter.onUserAction = { state.lastTouch = System.currentTimeMillis() }
        adapter.page = { delta ->
            state.lastTouch = System.currentTimeMillis()
            val n = adapter.items.size
            if (n > 1) pager.setCurrentItem((pager.currentItem + delta + n) % n, true)
        }
        box.setTag(R.id.home_preview_viewpager, state)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                state.updateDots()
                if (position >= adapter.items.size - 2 && state.hasMore) { state.hasMore = false; viewModel.loadMoreHomeScrollResponses() }
            }
            override fun onPageScrollStateChanged(s: Int) { if (s == ViewPager2.SCROLL_STATE_DRAGGING) state.lastTouch = System.currentTimeMillis() }
        })
        box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { state.handler.removeCallbacks(state.tick); state.handler.postDelayed(state.tick, 7000) }
            override fun onViewDetachedFromWindow(v: View) { state.handler.removeCallbacks(state.tick) }
        })
        return box
    }

    private class Holder(view: View, val bg: ImageView, val poster: ImageView, val title: TextView, val meta: TextView,
                         val tags: TextView, val plot: TextView, val play: TextView, val save: TextView, val info: TextView) : RecyclerView.ViewHolder(view)

    private class Adapter(val tv: Boolean, val viewModel: HomeViewModel, val height: Int) : RecyclerView.Adapter<Holder>() {
        var items: List<LoadResponse> = emptyList()
        var skeleton = false
        var onUserAction: () -> Unit = {}
        var page: (Int) -> Unit = {}

        override fun getItemCount() = if (skeleton) 1 else items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val ctx = parent.context
            val card = FrameLayout(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                background = CxTheme.solid(ctx, CxTheme.SURFACE, 22, CxTheme.STROKE)
            }
            roundClip(card, 22)
            val bg = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0.55f }
            card.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            card.addView(View(ctx).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.argb(245, 5, 12, 21), Color.argb(215, 5, 12, 21), Color.argb(140, 5, 12, 21)))
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; val p = dp(ctx, 14); setPadding(p, p, p, p) }
            val posterH = height - dp(ctx, 28)
            val poster = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = CxTheme.solid(ctx, CxTheme.SURFACE_HIGH, 14)
                isFocusable = false
            }
            roundClip(poster, 14)
            row.addView(poster, LinearLayout.LayoutParams(posterH * 2 / 3, posterH))
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 16), 0, 0, 0) }
            val title = TextView(ctx).apply {
                textSize = if (tv) 22f else if (CxTheme.compact(ctx)) 16f else 19f; setTypeface(Typeface.DEFAULT, Typeface.BOLD); setTextColor(CxTheme.FG)
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }
            val meta = TextView(ctx).apply { textSize = 13f; setTextColor(Color.rgb(125, 211, 252)); setSingleLine(true); ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(ctx, 4), 0, 0) }
            val tags = TextView(ctx).apply { textSize = 12f; setTextColor(CxTheme.MUTED); setSingleLine(true); ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(ctx, 2), 0, 0) }
            val plot = TextView(ctx).apply {
                textSize = if (CxTheme.compact(ctx)) 12f else 13f; setTextColor(Color.rgb(200, 214, 226)); maxLines = if (tv) 4 else if (CxTheme.compact(ctx)) 2 else 3
                ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(ctx, 6), 0, 0)
            }
            col.addView(title); col.addView(meta); col.addView(tags)
            col.addView(plot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(ctx, 8), 0, 0) }
            fun button(text: String, icon: Int, primary: Boolean) = CxTheme.pill(ctx, text, primary, icon, Color.WHITE) {}.apply {
                if (primary) setTextColor(CxTheme.ON_ACCENT)
                textSize = if (CxTheme.compact(ctx)) 12.5f else 14f
            }
            val play = button(ms(ctx, "Tonton", "Play"), R.drawable.cx_ic_play, true).apply { tag = com.lagradost.cloudstream3.ui.CxInput.HERO_PLAY_TAG }
            val save = button(ms(ctx, "Simpan", "Bookmark"), R.drawable.cx_o_library, false)
            val info = button(ms(ctx, "Info", "Info"), R.drawable.cx_o_more, false)
            fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(ctx, 8) }
            buttons.addView(play, lp()); buttons.addView(save, lp()); buttons.addView(info, lp())
            col.addView(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(buttons) })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            card.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // Remote: left on the first button / right on the last one changes the slide.
            play.setOnKeyListener { _, code, e -> if (e.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) { page(-1); true } else false }
            info.setOnKeyListener { _, code, e -> if (e.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) { page(1); true } else false }
            return Holder(card, bg, poster, title, meta, tags, plot, play, save, info)
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val ctx = h.itemView.context
            val item = items.getOrNull(position)
            val pulse = h.itemView.getTag(R.id.home_preview_viewpager) as? android.animation.ObjectAnimator
            if (item == null) {
                // Waiting for the extension: a softly pulsing empty card.
                h.title.text = ms(ctx, "Memuatkan tajuk pilihan…", "Loading featured titles…")
                h.meta.text = ""; h.tags.text = ""; h.plot.text = ""
                h.poster.setImageDrawable(null); h.bg.setImageDrawable(null)
                listOf(h.play, h.save, h.info).forEach { it.visibility = View.INVISIBLE }
                if (pulse == null && !CxLite.on(ctx)) {
                    val a = android.animation.ObjectAnimator.ofFloat(h.poster, View.ALPHA, 0.35f, 1f).apply {
                        duration = 800; repeatCount = android.animation.ValueAnimator.INFINITE; repeatMode = android.animation.ValueAnimator.REVERSE
                    }
                    h.itemView.setTag(R.id.home_preview_viewpager, a); a.start()
                } else if (pulse != null && !pulse.isStarted) pulse.start()
                return
            }
            pulse?.cancel(); h.poster.alpha = 1f
            listOf(h.play, h.save, h.info).forEach { it.visibility = View.VISIBLE }
            h.title.text = item.name.html()
            val score = item.score?.toStringNull(0.1, 10, 1, false)
            h.meta.text = listOfNotNull(
                item.year?.toString(),
                item.duration?.takeIf { it > 0 }?.let { "$it min" },
                score?.let { "★ $it" },
                item.type.name.replace(Regex("([a-z])([A-Z])"), "$1 $2"),
            ).joinToString("  ·  ")
            h.tags.text = item.tags?.take(4)?.joinToString(" • ").orEmpty()
            h.tags.visibility = if (h.tags.text.isNullOrEmpty() || CxTheme.compact(ctx)) View.GONE else View.VISIBLE
            h.plot.text = item.plot?.html() ?: ""
            h.poster.loadImage(item.posterUrl ?: item.backgroundPosterUrl, item.posterHeaders)
            h.bg.loadImage(item.backgroundPosterUrl ?: item.posterUrl, item.posterHeaders)
            h.play.setOnClickListener { v -> onUserAction(); viewModel.click(LoadClickCallback(START_ACTION_RESUME_LATEST, v, position, item)) }
            h.info.setOnClickListener { v -> onUserAction(); viewModel.click(LoadClickCallback(0, v, position, item)) }
            h.poster.setOnClickListener { v -> onUserAction(); viewModel.click(LoadClickCallback(0, v, position, item)) }
            h.itemView.setOnTouchListener { _, _ -> onUserAction(); false }
            val id = item.getId()
            // Started before: the button says Continue (it resumes where the user stopped).
            val resume = runCatching { DataStoreHelper.getLastWatched(id) }.getOrNull()
            h.play.text = if (resume != null) ms(ctx, "Sambung", "Continue") else ms(ctx, "Tonton", "Play")
            h.save.text = watchLabel(ctx, DataStoreHelper.getResultWatchState(id))
            h.save.setOnClickListener { v ->
                onUserAction()
                v.context.getActivity()?.showBottomDialog(
                    WatchType.entries.map { v.context.getString(it.stringRes) },
                    DataStoreHelper.getResultWatchState(id).ordinal,
                    v.context.getString(R.string.action_add_to_bookmarks),
                    showApply = false,
                    {}) { which ->
                    val newValue = WatchType.entries[which]
                    ResultViewModel2().updateWatchStatus(newValue, v.context, item) { changed: Boolean ->
                        if (changed) h.save.text = watchLabel(ctx, newValue)
                    }
                }
            }
        }
    }
}

/**
 * Live TV favourites on the Movie Home (5.0.30): one row of the user's favourite channels, with
 * the programme on now when a guide is already loaded (Home never downloads a guide itself).
 */
object CxHomeLive {
    private const val TAG = "cx_home_live"

    fun bind(header: ViewGroup, after: View?) {
        val ctx = header.context
        val favourites = runCatching { com.lagradost.cloudstream3.ui.live.CxLive.favourites(ctx, "") }.getOrDefault(emptyList())
        var box = header.findViewWithTag<LinearLayout>(TAG)
        if (favourites.isEmpty()) { box?.visibility = View.GONE; return }
        if (box == null) {
            box = LinearLayout(ctx).apply { tag = TAG; orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 4)) }
            val index = after?.let { header.indexOfChild(it) + 1 }?.takeIf { it > 0 } ?: minOf(1, header.childCount)
            header.addView(box, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        box.visibility = View.VISIBLE
        box.removeAllViews()
        box.addView(TextView(ctx).apply {
            text = ms(ctx, "📺 Live TV kegemaran", "📺 Favourite Live TV"); textSize = 17f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD); setTextColor(CxTheme.FG); setPadding(dp(ctx, 4), 0, 0, dp(ctx, 8))
        })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val guide = com.lagradost.cloudstream3.ui.live.CxEpg.loadedGuide()
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        favourites.take(20).forEachIndexed { i, c ->
            val tile = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8))
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), CxTheme.solid(ctx, Color.argb(70, 56, 189, 248), 16, Color.WHITE, 2))
                    addState(intArrayOf(), CxTheme.solid(ctx, CxTheme.SURFACE, 16, CxTheme.STROKE))
                }
                isFocusable = true; isClickable = true
                setOnClickListener { play(ctx, favourites, i) }
            }
            val logo = FrameLayout(ctx).apply { background = CxTheme.solid(ctx, CxTheme.SURFACE_HIGH, 12) }
            val initials = TextView(ctx).apply {
                text = c.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
                textSize = 18f; setTypeface(Typeface.DEFAULT, Typeface.BOLD); setTextColor(CxTheme.MUTED); gravity = Gravity.CENTER
            }
            val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; val p = dp(ctx, 8); setPadding(p, p, p, p) }
            logo.addView(initials, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            logo.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            c.logo?.let { url -> initials.visibility = View.INVISIBLE; image.loadImage(url) }
            tile.addView(logo, LinearLayout.LayoutParams(dp(ctx, 112), dp(ctx, 66)))
            tile.addView(TextView(ctx).apply {
                text = c.name; textSize = 13f; setTextColor(CxTheme.FG); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setSingleLine(true); ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; setPadding(0, dp(ctx, 6), 0, 0)
            }, LinearLayout.LayoutParams(dp(ctx, 112), ViewGroup.LayoutParams.WRAP_CONTENT))
            val now = guide?.let { runCatching { com.lagradost.cloudstream3.ui.live.CxEpg.nowNext(it, c).first }.getOrNull() }
            if (now != null) tile.addView(TextView(ctx).apply {
                text = "▶ " + now.title + " · " + clock.format(java.util.Date(now.stop))
                textSize = 11f; setTextColor(Color.rgb(125, 211, 252)); setSingleLine(true); ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(dp(ctx, 112), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(tile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(ctx, 10) })
        }
        box.addView(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; addView(row) })
    }

    /** Same as in Live TV: the player moves through the favourites with CH+ / CH-. */
    private fun play(ctx: Context, list: List<com.lagradost.cloudstream3.ui.live.LiveChannel>, index: Int) {
        val c = list.getOrNull(index) ?: return
        val activity = ctx.getActivity() ?: return
        com.lagradost.cloudstream3.ui.live.CxLive.addRecent(ctx, c, "")
        com.lagradost.cloudstream3.ui.live.CxRadio.stop()
        if (c.isYoutube) {
            activity.startActivity(android.content.Intent(activity, com.lagradost.cloudstream3.ui.live.CxYoutubeActivity::class.java)
                .putExtra("channel", c.url.removePrefix("youtube:")).putExtra("title", c.name))
            return
        }
        val playable = list.filter { !it.isYoutube }.ifEmpty { listOf(c) }
        val at = playable.indexOf(c).coerceAtLeast(0)
        val title = ms(ctx, "Kegemaran", "Favourites")
        com.lagradost.cloudstream3.ui.live.CxLive.playing = playable
        if (com.lagradost.cloudstream3.ui.live.CxLive.classicPlayer(ctx))
            activity.navigate(R.id.global_to_navigation_player, com.lagradost.cloudstream3.ui.player.GeneratorPlayer.newInstance(
                com.lagradost.cloudstream3.ui.live.CxLiveGenerator(playable, title), at))
        else com.lagradost.cloudstream3.ui.live.CxLivePlayerActivity.start(ctx, playable, at, title, null)
    }
}
