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
 * "Display size" (Settings > Layout): Auto, or a fixed scale. Auto only shrinks screens whose natural
 * orientation is landscape (car units, TV boxes, tablets) and that are less than 480dp tall; phones
 * keep their size.
 */
object CxScreen {
    const val KEY = "cx_ui_scale"
    val CHOICES = listOf("auto", "0.7", "0.8", "0.9", "1.0", "1.15")
    fun names(ms: Boolean) = if (ms) listOf("Auto (ikut skrin)", "Paling kecil (70%)", "Kecil (80%)", "Sederhana (90%)", "Biasa (100%)", "Besar (115%)")
        else listOf("Auto (fit the screen)", "Smallest (70%)", "Small (80%)", "Medium (90%)", "Normal (100%)", "Large (115%)")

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

    /** [base] with the chosen density; activities pass it to super.attachBaseContext. */
    fun wrap(base: Context): Context = runCatching {
        val f = factor(base)
        if (f in 0.99f..1.01f) return base
        val config = Configuration(base.resources.configuration)
        val dpi = (config.densityDpi * f).roundToInt().coerceAtLeast(100)
        val ratio = config.densityDpi.toFloat() / dpi
        config.densityDpi = dpi
        config.screenWidthDp = (config.screenWidthDp * ratio).roundToInt()
        config.screenHeightDp = (config.screenHeightDp * ratio).roundToInt()
        config.smallestScreenWidthDp = (config.smallestScreenWidthDp * ratio).roundToInt()
        base.createConfigurationContext(config)
    }.getOrDefault(base)

    /**
     * The side menu fits the screen height: shorter items when there is not enough room, so every
     * icon (and the profile button under them) stays on screen.
     */
    fun fitRail(rail: NavigationRailView) {
        val density = rail.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()
        var fittedHeight = -1
        rail.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            if (bottom - top == fittedHeight || bottom <= top) return@addOnLayoutChangeListener
            fittedHeight = bottom - top
            val items = (0 until rail.menu.size()).count { rail.menu.getItem(it).isVisible }.coerceAtLeast(1)
            val footer = rail.findViewById<View?>(com.lagradost.cloudstream3.R.id.nav_footer_root)?.takeIf { it.visibility == View.VISIBLE }?.let { dp(56) } ?: 0
            val room = bottom - top - v.paddingTop - v.paddingBottom - footer - dp(8)
            val each = (room / items).coerceIn(dp(34), dp(56))
            val spacing = if (each < dp(52)) 0 else rail.itemSpacing
            if (rail.itemMinimumHeight != each || rail.itemSpacing != spacing) v.post {
                rail.itemMinimumHeight = each
                rail.itemSpacing = spacing
            }
        }
    }

    /** Whether the interface language is Malay (for the setting's labels). */
    fun malay(context: Context) = context.resources.configuration.locales[0]?.language == "ms"
}
