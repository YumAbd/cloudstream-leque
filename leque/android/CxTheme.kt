package com.lagradost.cloudstream3.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceManager
import com.google.android.material.navigation.NavigationBarView
import com.lagradost.cloudstream3.R
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * CloudXtream look (V5.0.29): a calm nature background behind the main screens, pill shaped
 * controls with a soft gradient, and a different outline colour for every menu icon.
 * Settings > Layout > "Tema alam semula jadi" turns the background off.
 */
object CxTheme {
    const val KEY = "cx_nature_theme"

    val BG = Color.rgb(5, 12, 21)
    val SURFACE = Color.argb(214, 15, 29, 46)
    val SURFACE_HIGH = Color.rgb(34, 52, 74)
    val STROKE = Color.argb(46, 255, 255, 255)
    val FG = Color.rgb(236, 244, 250)
    val MUTED = Color.rgb(150, 172, 192)
    val ON_ACCENT = Color.rgb(4, 18, 30)
    val ACCENT = Color.rgb(56, 189, 248)
    /** Sky blue → indigo → violet. */
    val GRADIENT = intArrayOf(Color.rgb(56, 189, 248), Color.rgb(129, 140, 248), Color.rgb(192, 132, 252))
    val WARM = intArrayOf(Color.rgb(251, 146, 60), Color.rgb(244, 63, 94))
    /** Colours for categories / genres, so every tile looks a bit different. */
    val PALETTE = intArrayOf(
        Color.rgb(56, 189, 248), Color.rgb(251, 113, 133), Color.rgb(167, 139, 250), Color.rgb(251, 191, 36),
        Color.rgb(52, 211, 153), Color.rgb(244, 114, 182), Color.rgb(96, 165, 250), Color.rgb(251, 146, 60),
        Color.rgb(45, 212, 191), Color.rgb(192, 132, 252),
    )
    fun colorFor(name: String): Int = PALETTE[Math.floorMod(name.lowercase().trim().hashCode(), PALETTE.size)]
    fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /** A tile tinted with [color]: soft colour at the top fading to the normal surface. */
    fun tintedTile(context: Context, color: Int, radiusDp: Int, base: Int = SURFACE) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(withAlpha(color, 70), base)).apply {
            cornerRadius = dpf(context, radiusDp.toFloat()); setStroke(dp(context, 1), withAlpha(color, 90))
        }

    /** Menu id → outline colour. */
    val ICON_COLORS: Map<Int, Int> = mapOf(
        R.id.navigation_live to Color.rgb(251, 113, 133),
        R.id.navigation_home to Color.rgb(56, 189, 248),
        R.id.navigation_search to Color.rgb(167, 139, 250),
        R.id.navigation_radio to Color.rgb(251, 191, 36),
        R.id.navigation_cx_more to Color.rgb(52, 211, 153),
        R.id.navigation_library to Color.rgb(96, 165, 250),
        R.id.navigation_downloads to Color.rgb(74, 222, 128),
        R.id.navigation_settings to Color.rgb(244, 114, 182),
    )

    /** The picture behind the screens: on unless turned off, or Light mode is on (5.0.30). */
    fun enabled(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY, true) && !CxLite.on(context)

    fun setEnabled(context: Context, on: Boolean) =
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY, on).apply()

    fun dp(context: Context, v: Int) = (v * context.resources.displayMetrics.density).roundToInt()

    /** Small phone screens (under 400 dp wide): tighter bars, pills and text (5.0.30). */
    fun compact(context: Context) = context.resources.configuration.screenWidthDp in 1 until 400
    fun dpf(context: Context, v: Float) = v * context.resources.displayMetrics.density

    fun gradient(context: Context, radiusDp: Int, colors: IntArray = GRADIENT) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply { cornerRadius = dpf(context, radiusDp.toFloat()) }

    fun solid(context: Context, color: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1) = GradientDrawable().apply {
        cornerRadius = dpf(context, radiusDp.toFloat()); setColor(color)
        stroke?.let { setStroke(dp(context, strokeDp), it) }
    }

    /** Pill background: gradient when selected, a white ring when focused (remote / keyboard). */
    fun pillStates(context: Context, radiusDp: Int = 22, normal: Int = SURFACE): StateListDrawable = StateListDrawable().apply {
        val selectedFocused = gradient(context, radiusDp).apply { setStroke(dp(context, 2), Color.WHITE) }
        addState(intArrayOf(android.R.attr.state_selected, android.R.attr.state_focused), selectedFocused)
        addState(intArrayOf(android.R.attr.state_focused), solid(context, SURFACE_HIGH, radiusDp, Color.WHITE, 2))
        addState(intArrayOf(android.R.attr.state_selected), gradient(context, radiusDp))
        addState(intArrayOf(android.R.attr.state_pressed), solid(context, SURFACE_HIGH, radiusDp, STROKE))
        addState(intArrayOf(android.R.attr.state_hovered), solid(context, SURFACE_HIGH, radiusDp, STROKE))
        addState(intArrayOf(), solid(context, normal, radiusDp, STROKE))
    }

    /** A pill shaped chip / tab. */
    fun pill(context: Context, label: String, selected: Boolean = false, icon: Int? = null, iconColor: Int? = null, onClick: (View) -> Unit): TextView =
        TextView(context).apply {
            text = label; textSize = 14f; setSingleLine(true); gravity = Gravity.CENTER
            isSelected = selected
            setTextColor(if (selected) ON_ACCENT else FG)
            setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
            background = pillStates(context)
            if (compact(context)) { textSize = 13f; setPadding(dp(context, 13), dp(context, 8), dp(context, 13), dp(context, 8)) }
            else setPadding(dp(context, 18), dp(context, 11), dp(context, 18), dp(context, 11))
            if (icon != null) {
                ContextCompat.getDrawable(context, icon)?.mutate()?.let { d ->
                    val s = dp(context, 18); d.setBounds(0, 0, s, s)
                    d.setTint(if (selected) ON_ACCENT else iconColor ?: FG)
                    setCompoundDrawablesRelative(d, null, null, null); compoundDrawablePadding = dp(context, 8)
                }
            }
            isFocusable = true; isClickable = true
            setOnClickListener { onClick(it) }
        }

    /** A pill in its own colour (genres / categories); gradient when selected. */
    fun colorPill(context: Context, label: String, color: Int, selected: Boolean, onClick: (View) -> Unit): TextView =
        pill(context, label, selected, onClick = onClick).apply {
            background = StateListDrawable().apply {
                val r = 22
                addState(intArrayOf(android.R.attr.state_selected, android.R.attr.state_focused), gradient(context, r).apply { setStroke(dp(context, 2), Color.WHITE) })
                addState(intArrayOf(android.R.attr.state_focused), solid(context, withAlpha(color, 110), r, Color.WHITE, 2))
                addState(intArrayOf(android.R.attr.state_selected), gradient(context, r))
                addState(intArrayOf(android.R.attr.state_pressed), solid(context, withAlpha(color, 110), r, color))
                addState(intArrayOf(), solid(context, withAlpha(color, 48), r, withAlpha(color, 150)))
            }
            if (!selected) setTextColor(Color.WHITE)
        }

    fun setPillSelected(view: TextView, selected: Boolean) {
        view.isSelected = selected
        view.setTextColor(if (selected) ON_ACCENT else FG)
        view.setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
    }

    /** The picture, centre-cropped, under a dark gradient so text stays easy to read. */
    private class CoverDrawable(private val bitmap: Bitmap) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val shade = Paint()
        private val matrix = Matrix()
        override fun onBoundsChange(bounds: Rect) {
            val scale = max(bounds.width() / bitmap.width.toFloat(), bounds.height() / bitmap.height.toFloat())
            matrix.setScale(scale, scale)
            matrix.postTranslate(bounds.left + (bounds.width() - bitmap.width * scale) / 2f, bounds.top + (bounds.height() - bitmap.height * scale) / 2f)
            shade.shader = LinearGradient(0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(),
                intArrayOf(Color.argb(150, 3, 8, 16), Color.argb(105, 3, 8, 16), Color.argb(200, 3, 8, 16)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        override fun draw(canvas: Canvas) {
            canvas.drawColor(BG)
            canvas.drawBitmap(bitmap, matrix, paint)
            canvas.drawRect(bounds, shade)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }

    private var cached: Bitmap? = null
    private var cachedKids = false

    private fun background(context: Context): Drawable? = runCatching {
        // Kids profile: a bright, happy picture (5.0.30).
        val kids = CxHomeExtras.kids(context)
        if (kids != cachedKids) { cached = null; cachedKids = kids }
        val bmp = cached ?: if (kids) run {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            BitmapFactory.decodeResource(context.resources, R.drawable.cx_bg_kids, opts)
        } else run {
            val metrics = context.resources.displayMetrics
            val opts = BitmapFactory.Options().apply {
                // Small screens do not need the full picture.
                inSampleSize = if (max(metrics.widthPixels, metrics.heightPixels) < 1000) 2 else 1
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            // One of three soft, blurred pictures, chosen at random each time the app starts.
            val pictures = intArrayOf(R.drawable.cx_bg_1, R.drawable.cx_bg_2, R.drawable.cx_bg_3)
            BitmapFactory.decodeResource(context.resources, pictures[kotlin.random.Random.nextInt(pictures.size)], opts)
        }
        cached = bmp
        bmp?.let { CoverDrawable(it) }
    }.getOrNull()

    private fun themeColor(context: Context, attr: Int): Int? {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true) && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) tv.data else null
    }

    /** Fragments whose plain backgrounds are removed so the picture shows through. */
    private val SEE_THROUGH = setOf(
        "HomeFragment", "SearchFragment", "LibraryFragment", "DownloadFragment",
        "CxLiveFragment", "CxBrowseFragment",
    )

    /** Removes full-width plain backgrounds in the theme's two background colours (a few levels deep). */
    fun seeThrough(root: View) {
        val ctx = root.context
        val colors = listOfNotNull(
            themeColor(ctx, R.attr.primaryGrayBackground),
            themeColor(ctx, R.attr.primaryBlackBackground),
        ).toSet()
        fun walk(v: View, depth: Int) {
            val bg = v.background
            if (bg is ColorDrawable && (bg.color in colors || Color.alpha(bg.color) == 255 && depth == 0) &&
                (v.layoutParams?.width == ViewGroup.LayoutParams.MATCH_PARENT || depth == 0)) {
                v.background = null
            }
            if (depth < 3 && v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
        }
        walk(root, 0)
    }

    /** Main screen: background picture, see-through screens and the coloured menu. */
    fun apply(activity: FragmentActivity, rail: NavigationBarView?, bar: NavigationBarView?) {
        styleNav(rail); styleNav(bar)
        runCatching { fixRailInsets(activity.findViewById(R.id.nav_host_fragment), rail) }
        if (!startupShown) { startupShown = true; runCatching { showStartup(activity) } }
        if (!enabled(activity)) return
        background(activity)?.let { activity.window.setBackgroundDrawable(it) }
        val translucent = Color.argb(170, 5, 12, 21)
        rail?.setBackgroundColor(translucent)
        bar?.setBackgroundColor(Color.argb(225, 5, 12, 21))
        if (registered.add(activity.hashCode())) {
            activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                    if (f.javaClass.simpleName in SEE_THROUGH) runCatching { seeThrough(v) }
                }
            }, true)
        }
    }
    private val registered = mutableSetOf<Int>()

    @Volatile private var startupShown = false

    /**
     * Start-up screen after the system splash: the CloudXtream logo, and a loading bar when the
     * first screen takes a moment (extensions, playlists). Gone as soon as that screen is ready.
     */
    private fun showStartup(activity: FragmentActivity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val ctx = activity
        val picture = background(ctx) ?: ColorDrawable(BG)
        val overlay = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = picture
            isClickable = true; isFocusable = true; elevation = dpf(ctx, 30f)
        }
        overlay.addView(ImageView(ctx).apply { setImageResource(R.drawable.leque_launcher_foreground) }, LinearLayout.LayoutParams(dp(ctx, 150), dp(ctx, 150)))
        overlay.addView(TextView(ctx).apply {
            text = "CloudXtream"; textSize = 24f; setTextColor(FG); setTypeface(Typeface.DEFAULT, Typeface.BOLD); gravity = Gravity.CENTER
        })
        val bar = com.google.android.material.progressindicator.LinearProgressIndicator(ctx).apply {
            isIndeterminate = true; setIndicatorColor(*GRADIENT); trackColor = Color.argb(30, 255, 255, 255)
            trackCornerRadius = dp(ctx, 3); trackThickness = dp(ctx, 6); visibility = View.INVISIBLE
        }
        overlay.addView(bar, LinearLayout.LayoutParams(dp(ctx, 220), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 22) })
        val note = TextView(ctx).apply {
            text = if (CxScreen.malay(ctx)) "Memuatkan…" else "Loading…"; textSize = 13f; setTextColor(MUTED); gravity = Gravity.CENTER
            setPadding(0, dp(ctx, 10), 0, 0); visibility = View.INVISIBLE
        }
        overlay.addView(note)
        content.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.requestFocus()
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        // Only when it takes a while: no flicker on fast devices.
        handler.postDelayed({ bar.visibility = View.VISIBLE; note.visibility = View.VISIBLE }, 700)
        var closed = false
        fun close() {
            if (closed) return
            closed = true
            overlay.animate().alpha(0f).setDuration(250).withEndAction { (overlay.parent as? ViewGroup)?.removeView(overlay) }.start()
        }
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                if (f is androidx.navigation.fragment.NavHostFragment) return
                fm.unregisterFragmentLifecycleCallbacks(this)
                v.post { handler.postDelayed({ close() }, 200) }
            }
        }, true)
        // Already shown (the first screen was ready before this ran).
        handler.post {
            val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)
            if (host?.childFragmentManager?.fragments?.any { it.view != null } == true) handler.postDelayed({ close() }, 300)
        }
        // Never stay longer than this, whatever happens.
        handler.postDelayed({ close() }, 12_000)
    }

    /** Each menu icon keeps its own colour; the selected one sits on a soft pill. */
    fun styleNav(nav: NavigationBarView?) {
        nav ?: return
        runCatching {
            nav.itemIconTintList = null
            // Set again once the screen is built, in case something restored the white tint.
            nav.post { runCatching { nav.itemIconTintList = null } }
            nav.itemActiveIndicatorColor = ColorStateList.valueOf(Color.argb(56, 255, 255, 255))
            // Remote: the icons keep their own colours, so the item the remote is on gets a bright
            // frame and fill instead (it used to show only by a tint change, now gone).
            val ctx = nav.context
            // Kept away from the item's edges (and the screen edge), so the frame is never cut off.
            fun inset(d: Drawable) = android.graphics.drawable.InsetDrawable(d, dp(ctx, 7), dp(ctx, 3), dp(ctx, 7), dp(ctx, 3))
            nav.itemBackground = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), inset(solid(ctx, Color.argb(70, 56, 189, 248), 14, Color.WHITE, 2)))
                addState(intArrayOf(android.R.attr.state_hovered), inset(solid(ctx, Color.argb(40, 255, 255, 255), 14)))
                addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            }
            nav.itemTextColor = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.WHITE, FG, MUTED))
            // A little bigger while focused, so it is easy to follow from the sofa.
            nav.post {
                val items = nav.menu
                for (i in 0 until items.size()) {
                    val view = nav.findViewById<View?>(items.getItem(i).itemId) ?: continue
                    if (view.getTag(R.id.nav_rail_view) != null) continue
                    view.setTag(R.id.nav_rail_view, true)
                    val old = view.onFocusChangeListener
                    view.onFocusChangeListener = View.OnFocusChangeListener { v, has ->
                        old?.onFocusChange(v, has)
                        // Only the icon grows a little; the item itself keeps its size (no frame pushed off screen).
                        val icon = (v as? ViewGroup)?.let { g -> (0 until g.childCount).map { g.getChildAt(it) }.firstOrNull { it is android.widget.ImageView }
                            ?: (0 until g.childCount).mapNotNull { (g.getChildAt(it) as? ViewGroup) }.flatMap { c -> (0 until c.childCount).map { c.getChildAt(it) } }.firstOrNull { it is android.widget.ImageView } }
                        icon?.animate()?.scaleX(if (has) 1.15f else 1f)?.scaleY(if (has) 1.15f else 1f)?.setDuration(120)?.start()
                    }
                }
            }
            val menu = nav.menu
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                val color = ICON_COLORS[item.itemId] ?: continue
                item.icon = item.icon?.mutate()?.apply { setTint(color) }
            }
        }
    }

    /**
     * The side menu already sits over the notch / cutout, so the screens beside it must not leave
     * that space again (it showed as an empty strip between the menu and the content).
     */
    fun fixRailInsets(host: View?, rail: View?) {
        if (host == null || rail == null) return
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(host) { _, insets ->
            if (rail.visibility != View.VISIBLE) return@setOnApplyWindowInsetsListener insets
            try {
            val rtl = host.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val builder = androidx.core.view.WindowInsetsCompat.Builder(insets)
            for (type in intArrayOf(androidx.core.view.WindowInsetsCompat.Type.systemBars(), androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
                    androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.view.WindowInsetsCompat.Type.navigationBars())) {
                val i = insets.getInsets(type)
                builder.setInsets(type, if (rtl) androidx.core.graphics.Insets.of(i.left, i.top, 0, i.bottom) else androidx.core.graphics.Insets.of(0, i.top, i.right, i.bottom))
            }
            val cutout = insets.displayCutout
            if (cutout != null && (if (rtl) cutout.safeInsetRight else cutout.safeInsetLeft) > 0 && (if (rtl) cutout.safeInsetLeft else cutout.safeInsetRight) == 0) builder.setDisplayCutout(null)
            builder.build()
            } catch (e: Throwable) { insets }
        }
        var shown = rail.visibility == View.VISIBLE
        rail.viewTreeObserver.addOnGlobalLayoutListener {
            val now = rail.visibility == View.VISIBLE
            if (now != shown) { shown = now; host.requestApplyInsets() }
        }
        host.requestApplyInsets()
    }

    data class MoreEntry(val id: Int, val icon: Int, val title: String)

    /**
     * Sub-menu with coloured icons next to the "More" item: beside the rail (landscape) or above
     * the bottom bar (portrait). Works with touch, the remote and a keyboard.
     */
    fun showMore(activity: Activity, anchor: View, beside: Boolean, entries: List<MoreEntry>, onPick: (Int) -> Unit) {
        val ctx = activity
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = solid(ctx, Color.argb(244, 12, 24, 38), 22, STROKE)
            setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8))
            elevation = dpf(ctx, 12f)
        }
        val popup = PopupWindow(box, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.isOutsideTouchable = true
        popup.elevation = dpf(ctx, 12f)
        val rows = entries.map { e ->
            val color = ICON_COLORS[e.id] ?: ACCENT
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), gradient(ctx, 18).apply { alpha = 90 })
                    addState(intArrayOf(android.R.attr.state_pressed), solid(ctx, SURFACE_HIGH, 18))
                    addState(intArrayOf(android.R.attr.state_hovered), solid(ctx, SURFACE_HIGH, 18))
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
                setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 18), dp(ctx, 8))
                isFocusable = true; isClickable = true
                val circle = FrameLayout(ctx).apply {
                    background = solid(ctx, Color.argb(36, Color.red(color), Color.green(color), Color.blue(color)), 20, color, 2)
                    addView(ImageView(ctx).apply {
                        setImageResource(e.icon); imageTintList = ColorStateList.valueOf(color)
                    }, FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER))
                }
                addView(circle, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)))
                addView(TextView(ctx).apply {
                    text = e.title; textSize = 15f; setTextColor(FG); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setPadding(dp(ctx, 14), 0, 0, 0)
                })
                setOnClickListener { popup.dismiss(); onPick(e.id) }
            }.also { box.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(ctx, 2), 0, dp(ctx, 2)) }) }
        }
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = box.measuredWidth; val h = box.measuredHeight
        val loc = IntArray(2); anchor.getLocationInWindow(loc)
        val root = activity.window.decorView
        val screenW = root.width; val screenH = root.height
        val margin = dp(ctx, 8)
        val (x, y) = if (beside) {
            // Beside the rail, centred on the item, kept on screen.
            (loc[0] + anchor.width + margin) to (loc[1] + anchor.height / 2 - h / 2).coerceIn(margin, max(margin, screenH - h - margin))
        } else {
            (loc[0] + anchor.width / 2 - w / 2).coerceIn(margin, max(margin, screenW - w - margin)) to max(margin, loc[1] - h - margin)
        }
        popup.showAtLocation(root, Gravity.TOP or Gravity.START, x, y)
        rows.firstOrNull()?.post { rows.first().requestFocus() }
    }
}
