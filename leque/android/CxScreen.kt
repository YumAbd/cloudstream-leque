package com.lagradost.cloudstream3.ui

import android.content.Context
import android.content.res.Configuration
import android.view.Surface
import android.view.View
import android.view.WindowManager
import androidx.preference.PreferenceManager
import com.google.android.material.navigationrail.NavigationRailView
import kotlin.math.roundToInt

/**
 * Screen fit for small, dense screens (car AI boxes and car head units: 1280x720 or 1920x720 shown at
 * phone density, so everything looks large and the side menu runs off the screen).
 *
 * "Display size" (Settings > Layout): Auto, or a fixed zoom from 60% to 130%. Auto only shrinks screens
 * whose natural orientation is landscape (car units, TV boxes, tablets) and that are less than 480dp
 * tall; phones keep their size. "Text size" zooms the text alone. Both zoom what is drawn inside the
 * screen: the screen's edges (and the overscan setting) stay as they are.
 */
object CxScreen {
    const val KEY = "cx_ui_scale"
    val CHOICES = listOf("auto", "0.6", "0.7", "0.8", "0.9", "1.0", "1.1", "1.2", "1.3")
    fun names(ms: Boolean) = listOf(if (ms) "Auto (ikut skrin)" else "Auto (fit the screen)") +
        CHOICES.drop(1).map { v -> (v.toFloat() * 100).roundToInt().let { p -> "$p%" + when (p) {
            100 -> if (ms) " (biasa)" else " (normal)"
            in 0..99 -> if (ms) " · zoom keluar" else " · zoom out"
            else -> if (ms) " · zoom masuk" else " · zoom in"
        } } }

    const val FONT_KEY = "cx_font_scale"
    val FONT_CHOICES = listOf("0.85", "1.0", "1.15", "1.3", "1.5")
    fun fontNames(ms: Boolean) = if (ms) listOf("Kecil (85%)", "Biasa (100%)", "Besar (115%)", "Lebih besar (130%)", "Paling besar (150%)")
        else listOf("Small (85%)", "Normal (100%)", "Large (115%)", "Larger (130%)", "Largest (150%)")
    fun fontChoice(context: Context): String =
        runCatching { PreferenceManager.getDefaultSharedPreferences(context).getString(FONT_KEY, "1.0") }.getOrNull() ?: "1.0"
    private fun fontFactor(context: Context) = fontChoice(context).toFloatOrNull()?.coerceIn(0.7f, 1.6f) ?: 1f

    fun choice(context: Context): String =
        runCatching { PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, "auto") }.getOrNull() ?: "auto"

    /** The scale to apply: below 1 shrinks the interface. */
    fun factor(context: Context): Float {
        val chosen = choice(context)
        if (chosen != "auto") return chosen.toFloatOrNull()?.coerceIn(0.6f, 1.3f) ?: 1f
        val config = context.resources.configuration
        val shortSide = config.smallestScreenWidthDp
        if (shortSide <= 0 || shortSide >= 480 || !naturallyLandscape(context, config)) return 1f
        return (shortSide / 480f).coerceIn(0.65f, 1f)
    }

    private fun naturallyLandscape(context: Context, config: Configuration): Boolean = runCatching {
        @Suppress("DEPRECATION")
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        val turned = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        landscape != turned
    }.getOrDefault(false)

    /** [base] with the chosen display and text size; activities pass it to super.attachBaseContext. */
    fun wrap(base: Context): Context = runCatching {
        val f = factor(base)
        val font = fontFactor(base)
        if (f in 0.99f..1.01f && font in 0.99f..1.01f) return base
        val config = Configuration(base.resources.configuration)
        config.fontScale = config.fontScale * font
        if (f in 0.99f..1.01f) return base.createConfigurationContext(config)
        val dpi = (config.densityDpi * f).roundToInt().coerceAtLeast(100)
        val ratio = config.densityDpi.toFloat() / dpi
        config.densityDpi = dpi
        config.screenWidthDp = (config.screenWidthDp * ratio).roundToInt()
        config.screenHeightDp = (config.screenHeightDp * ratio).roundToInt()
        config.smallestScreenWidthDp = (config.smallestScreenWidthDp * ratio).roundToInt()
        base.createConfigurationContext(config)
    }.getOrDefault(base)

    /**
     * The side menu fits the screen height. Nothing changes while every item fits (TV boxes keep
     * their usual menu); when the last item would run past the bottom (short car screens), the
     * spacing goes first, then the items get shorter, so every icon and the profile button stay on
     * screen.
     */
    fun fitRail(rail: NavigationRailView) {
        val density = rail.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()
        val ids = listOf(
            com.lagradost.cloudstream3.R.id.navigation_live, com.lagradost.cloudstream3.R.id.navigation_home,
            com.lagradost.cloudstream3.R.id.navigation_search, com.lagradost.cloudstream3.R.id.navigation_radio,
            com.lagradost.cloudstream3.R.id.navigation_library, com.lagradost.cloudstream3.R.id.navigation_downloads,
            com.lagradost.cloudstream3.R.id.navigation_settings, com.lagradost.cloudstream3.R.id.navigation_cx_more, com.lagradost.cloudstream3.R.id.navigation_cx_profile,
        )
        var fittedHeight = -1
        rail.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height <= 0 || height == fittedHeight) return@addOnLayoutChangeListener
            rail.post {
                runCatching {
                    val items = ids.mapNotNull { id -> rail.findViewById<View?>(id)?.takeIf { it.visibility == View.VISIBLE && it.height > 0 } }
                    if (items.isEmpty()) return@post
                    fittedHeight = height
                    fun yIn(v: View): Int { var y = 0; var cur: View? = v; while (cur != null && cur !== rail) { y += cur.top; cur = cur.parent as? View }; return y }
                    val footer = rail.findViewById<View?>(com.lagradost.cloudstream3.R.id.nav_footer_root)?.takeIf { it.visibility == View.VISIBLE && it.height > 0 }
                    val limit = (footer?.let { yIn(it) } ?: (rail.height - rail.paddingBottom)) - dp(4)
                    val last = yIn(items.last()) + items.last().height
                    val overflow = last - limit
                    if (overflow <= 0) return@post
                    // Too tall: no spacing, then shorter items (never below 32dp).
                    val count = items.size
                    val itemNow = items.maxOf { it.height }
                    val room = limit - rail.paddingTop
                    val each = (room / count).coerceIn(dp(32), itemNow)
                    rail.itemSpacing = 0
                    if (each < itemNow) {
                        rail.itemMinimumHeight = each
                        // The items' own padding sets how short they can get.
                        runCatching { rail.itemPaddingTop = 0; rail.itemPaddingBottom = 0 }
                        if (each < dp(44)) runCatching { rail.itemIconSize = dp(20) }
                    }
                    rail.requestLayout()
                }
            }
        }
    }

    /** A one-choice list (Settings > Layout). */
    fun choose(context: Context, title: String, names: List<String>, selected: Int, onPick: (Int) -> Unit) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setSingleChoiceItems(names.toTypedArray(), selected) { dialog, which -> dialog.dismiss(); if (which != selected) onPick(which) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun displayName(context: Context): String = names(malay(context))[CHOICES.indexOf(choice(context)).coerceAtLeast(0)]
    fun fontName(context: Context): String = fontNames(malay(context))[FONT_CHOICES.indexOf(fontChoice(context)).coerceAtLeast(0)]

    /** Settings > Layout > Display size; the screen is drawn again with it. */
    fun chooseDisplay(activity: android.app.Activity, done: () -> Unit) {
        val ms = malay(activity)
        choose(activity, if (ms) "Saiz paparan (zoom)" else "Display size (zoom)", names(ms), CHOICES.indexOf(choice(activity)).coerceAtLeast(0)) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit().putString(KEY, CHOICES[it]).apply()
            done(); activity.recreate()
        }
    }

    /** Settings > Layout > Text size. */
    fun chooseFont(activity: android.app.Activity, done: () -> Unit) {
        val ms = malay(activity)
        choose(activity, if (ms) "Saiz tulisan" else "Text size", fontNames(ms), FONT_CHOICES.indexOf(fontChoice(activity)).coerceAtLeast(0)) {
            PreferenceManager.getDefaultSharedPreferences(activity).edit().putString(FONT_KEY, FONT_CHOICES[it]).apply()
            done(); activity.recreate()
        }
    }

    /** Poster size for films and series: each step is 10% (0 = usual size). */
    val POSTER_STEPS = listOf(-3, 0, 3, 6)
    fun posterNames(ms: Boolean) = if (ms) listOf("Kecil (lebih banyak poster)", "Sederhana", "Besar", "Paling besar") else listOf("Small (more posters)", "Medium", "Large", "Largest")
    fun posterIndex(value: Int) = POSTER_STEPS.indices.minByOrNull { kotlin.math.abs(POSTER_STEPS[it] - value) } ?: 1

    /** Whether the interface language is Malay (for the setting's labels). */
    fun malay(context: Context) = androidx.core.os.ConfigurationCompat.getLocales(context.resources.configuration)[0]?.language == "ms"
}
