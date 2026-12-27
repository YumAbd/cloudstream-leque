package com.lagradost.cloudstream3.ui

import android.app.Activity
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.appcompat.widget.SearchView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigationrail.NavigationRailView
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.settings.Globals.TV
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout

/**
 * Mouse and keyboard on Android TV (V5.0.23). The remote (D-pad) keeps working exactly as before:
 * these only add behaviour for a mouse / air mouse and a physical keyboard.
 *
 *  - Focus follows the mouse: pointing at a button or card focuses it, so it is highlighted like
 *    with the remote and the remote continues from there. Only fully visible views are focused, so
 *    a list never scrolls by itself under the pointer.
 *  - Moving the mouse in the player shows its controls (see [onMouseMove]).
 *  - Esc goes back, like the remote's Back button.
 *  - Typing a letter outside the player and text fields opens Search with it (not digits: some
 *    TV remotes have number buttons).
 */
object CxInput {
    /** Set by the player while it is open: called when the mouse moves (at most every 250 ms). */
    @Volatile var onMouseMove: (() -> Unit)? = null

    private val rect = Rect()
    private val location = IntArray(2)
    private var lastFocusMs = 0L
    private var lastMoveMs = 0L
    private val main = Handler(Looper.getMainLooper())

    private fun isMouse(event: MotionEvent) =
        event.isFromSource(InputDevice.SOURCE_MOUSE) || event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) ||
            event.isFromSource(InputDevice.SOURCE_TOUCHPAD)

    /** From Activity.dispatchGenericMotionEvent; never consumes the event. */
    fun onGenericMotion(activity: Activity, event: MotionEvent?) {
        if (event == null || event.actionMasked != MotionEvent.ACTION_HOVER_MOVE || !isMouse(event)) return
        if (!isLayout(TV)) return
        val now = SystemClock.uptimeMillis()
        if (now - lastMoveMs >= 250) {
            lastMoveMs = now
            try { onMouseMove?.invoke() } catch (_: Exception) {}
        }
        if (now - lastFocusMs < 60) return
        lastFocusMs = now
        // Never take focus away from a text field the user may be typing in.
        val current = activity.currentFocus
        if (current is EditText) return
        val root = activity.window?.decorView ?: return
        val target = focusableAt(root, event.rawX.toInt(), event.rawY.toInt()) ?: return
        if (target === current || target is EditText) return
        if (!target.getGlobalVisibleRect(rect) || rect.width() < target.width || rect.height() < target.height) return
        // Also leaves touch mode, so the focus highlight is shown.
        target.requestFocusFromTouch()
    }

    /** The deepest visible, enabled, focusable and clickable view under the point. */
    private fun focusableAt(view: View, x: Int, y: Int): View? {
        if (!view.isShown || view.alpha <= 0f) return null
        view.getLocationOnScreen(location)
        if (x < location[0] || y < location[1] || x >= location[0] + view.width || y >= location[1] + view.height) return null
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                focusableAt(view.getChildAt(i), x, y)?.let { return it }
            }
        }
        return if (view.isFocusable && view.isEnabled && (view.isClickable || view.isLongClickable)) view else null
    }

    /**
     * From Activity.dispatchKeyEvent, before the app's own handling. Returns true when the key was
     * used here. [search]: this activity has the Search page (MainActivity).
     */
    private val FOCUS_KEYS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_NAVIGATE_NEXT, KeyEvent.KEYCODE_NAVIGATE_PREVIOUS)

    /**
     * Arrow keys the screen did not use: the focus is moved here, as Android would do it, but a
     * list redrawn under the remote (e.g. a Home row reloading) cannot crash the app with
     * "parameter must be a descendant of this view"; that move is just skipped.
     */
    fun moveFocus(activity: Activity, event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            else -> return false
        }
        val root = activity.window?.decorView as? ViewGroup ?: return false
        val focused = activity.currentFocus ?: return false
        remember(focused)
        return try {
            var next = focused.focusSearch(direction) ?: return false
            // Up out of a Movie list (Home rows, All movies grid): straight to the selected tab of the
            // top bar (All movies, Genre... are next to it), never to an icon somewhere else.
            if (direction == View.FOCUS_UP) {
                val list = movieList(focused)
                if (list != null && !isUnder(next, list)) {
                    // All movies: its filters row (Genre first); Home: the selected tab.
                    val tag = if (list.tag == "cx_browse_grid") BROWSE_UP_TAG else TAB_TAG
                    root.findViewWithTag<View>(tag)?.takeIf { it.isShown }?.let { next = it }
                }
            }
            if (next === focused) return true
            val rect = Rect()
            focused.getFocusedRect(rect)
            root.offsetDescendantRectToMyCoords(focused, rect)
            root.offsetRectIntoDescendantCoords(next, rect)
            if (next.requestFocus(direction, rect)) focused.playSoundEffect(android.view.SoundEffectConstants.getContantForFocusDirection(direction))
            true
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("CxInput", "Focus move skipped: a list changed under the remote")
            true
        }
    }

    /** Tag of the selected Movie tab (Home / All movies / Series / Favourites). */
    const val TAB_TAG = "cx_tab_selected"
    /** The banner's Play button on the Movie Home (each slide has one). */
    const val HERO_PLAY_TAG = "cx_hero_play"

    /** The Play button of the slide on screen, if the banner is visible. */
    private fun heroPlay(root: View): View? {
        val hero = root.findViewWithTag<View>("cx_hero")?.takeIf { it.isShown } ?: return null
        val found = ArrayList<View>()
        fun walk(v: View) {
            if (v.tag == HERO_PLAY_TAG) found += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(hero)
        val r = Rect()
        // The slide on screen: its button is (mostly) visible; the slides beside it are off screen.
        return found.firstOrNull { b -> b.isShown && b.isFocusable && b.getGlobalVisibleRect(r) && r.width() >= b.width / 2 && r.height() >= b.height / 2 }
    }

    private fun isInBar(view: View): Boolean {
        var p: Any? = view
        while (p is View) { if (p.tag == "cx_home_tabs_row") return true; p = p.parent }
        return false
    }

    /**
     * Down from the Movie tabs row: the banner's Play button (it sits to the right, so Android's
     * own search went past it to the first row of posters).
     */
    private fun barDownToHero(activity: Activity, focused: View): Boolean {
        if (!isInBar(focused)) return false
        val root = activity.window?.decorView ?: return false
        return heroPlay(root)?.requestFocus() == true
    }

    /** Where Up out of the All movies grid lands (the Genre filter). */
    const val BROWSE_UP_TAG = "cx_browse_up"

    private fun isUnder(view: View, parent: View): Boolean {
        var p: Any? = view
        while (p != null) { if (p === parent) return true; p = (p as? View)?.parent }
        return false
    }

    /** The Movie list [view] is in: the Home rows or the All movies grid. */
    private fun movieList(view: View): View? {
        var p: Any? = view.parent
        while (p is View) {
            if (p.id == R.id.home_master_recycler || p.tag == "cx_browse_grid") return p
            p = p.parent
        }
        return null
    }

    // The list row the remote was last on, so a list redrawn under it keeps the focus there.
    private var lastList: java.lang.ref.WeakReference<androidx.recyclerview.widget.RecyclerView>? = null
    private var lastPosition = -1

    private fun remember(focused: View) {
        var child: View = focused
        var p: Any? = focused.parent
        while (p is View) {
            if (p is androidx.recyclerview.widget.RecyclerView) {
                val pos = p.getChildAdapterPosition(child)
                if (pos != androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
                    lastList = java.lang.ref.WeakReference(p); lastPosition = pos
                }
                return
            }
            child = p; p = p.parent
        }
    }

    /**
     * Up from a Movie list (before the app's own focus rules, which pointed at hidden or far-away
     * buttons): a move that stays in the list is left alone; one that leaves it goes to the top bar's
     * selected tab (Home) or the Genre filter (All movies).
     */
    private fun leaveListUp(activity: Activity, focused: View): Boolean {
        val list = movieList(focused) ?: return false
        val next = try {
            com.lagradost.cloudstream3.CommonActivity.getNextFocus(activity, focused, com.lagradost.cloudstream3.FocusDirection.Up)
                ?: focused.focusSearch(View.FOCUS_UP)
        } catch (_: Exception) { null }
        val root = activity.window?.decorView ?: return false
        val hero = if (list.id == R.id.home_master_recycler) root.findViewWithTag<View>("cx_hero") else null
        val inHero = hero != null && isUnder(focused, hero)
        // A move that stays in the list (the row above, or into the banner) is left alone.
        if (next != null && next !== focused && isUnder(next, list) && next.isShown) return false
        // Movie Home: from the rows, up goes to the banner first; from the banner, to the tabs.
        if (hero != null && !inHero) {
            heroPlay(root)?.let { if (it.requestFocus()) return true }
            // The banner is scrolled away: back to the top, then onto it.
            (list as? androidx.recyclerview.widget.RecyclerView)?.let { rv ->
                if (rv.computeVerticalScrollOffset() > 0 && next != null && !isUnder(next, list)) {
                    rv.scrollToPosition(0)
                    rv.post { heroPlay(root)?.requestFocus() ?: root.findViewWithTag<View>(TAB_TAG)?.requestFocus() }
                    return true
                }
            }
        }
        val target = root.findViewWithTag<View>(if (list.tag == "cx_browse_grid") BROWSE_UP_TAG else TAB_TAG)
            ?.takeIf { it.isShown && it.isFocusable } ?: return false
        return target.requestFocus()
    }

    /** Follows every focus change of the window (once per window), so [remember] is always current. */
    private fun trackFocus(activity: Activity) {
        val root = activity.window?.decorView ?: return
        if (root.getTag(R.id.home_master_recycler) != null) return
        root.setTag(R.id.home_master_recycler, true)
        root.viewTreeObserver.addOnGlobalFocusChangeListener { _, now -> if (now != null) try { remember(now) } catch (_: Exception) {} }
    }

    /** Focus back on the same row of the same list, if it is still on screen. */
    private fun refocusList(): Boolean {
        val list = lastList?.get() ?: return false
        if (!list.isAttachedToWindow || lastPosition < 0) return false
        val holder = list.findViewHolderForAdapterPosition(lastPosition)
            ?: list.findViewHolderForAdapterPosition(minOf(lastPosition, (list.adapter?.itemCount ?: 1) - 1))
        return holder?.itemView?.requestFocus() == true
    }

    /** True while [view] is still part of the window's view tree. */
    private fun isInside(view: View, root: View): Boolean {
        var p: Any? = view
        while (p != null) {
            if (p === root) return true
            p = (p as? View)?.parent ?: return false
        }
        return false
    }

    fun onKey(activity: Activity, event: KeyEvent?, search: Boolean): Boolean {
        if (event == null) return false
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled)
                (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.onBackPressed()
            return true
        }
        // A focused view taken off the screen (a list redrawn under the remote's focus) makes Android
        // crash on the next arrow key ("parameter must be a descendant of this view"): focus goes back
        // onto the screen instead.
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in FOCUS_KEYS) {
            trackFocus(activity)
            val focused = activity.currentFocus
            val root = activity.window?.decorView
            if (focused != null && root != null && !isInside(focused, root)) {
                try { focused.clearFocus() } catch (_: Exception) {}
                // Same row of the same list first (the list was only redrawn); the top of the screen
                // only if that list is gone too.
                if (!refocusList()) root.requestFocus(View.FOCUS_DOWN)
                return true
            }
            if (focused != null) remember(focused)
            if (focused != null && event.keyCode == KeyEvent.KEYCODE_DPAD_UP && leaveListUp(activity, focused)) return true
            if (focused != null && event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && barDownToHero(activity, focused)) return true
        }
        if (!search || !isLayout(TV) || event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        // The player uses letters as shortcuts while it is open.
        if (CommonActivity.keyEventListener != null) return false
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        if (activity.currentFocus is EditText) return false
        val ch = event.unicodeChar.takeIf { it > 0 }?.toChar() ?: return false
        if (!Character.isLetter(ch)) return false
        openSearch(activity, ch.toString())
        return true
    }

    /** Voice search: opens the Search page and searches for [text] straight away. */
    fun searchFor(activity: Activity, text: String) = openSearch(activity, text, submit = true)

    private fun openSearch(activity: Activity, text: String, submit: Boolean = false) {
        if (fillSearch(activity, text, submit)) return
        activity.findViewById<NavigationRailView>(R.id.nav_rail_view)?.selectedItemId = R.id.navigation_search
        activity.findViewById<BottomNavigationView>(R.id.nav_view)?.selectedItemId = R.id.navigation_search
        // The Search page needs a moment to appear.
        var tries = 0
        fun retry() {
            if (activity.isFinishing || activity.isDestroyed) return
            if (fillSearch(activity, text, submit) || ++tries > 10) return
            main.postDelayed({ retry() }, 150)
        }
        main.postDelayed({ retry() }, 150)
    }

    /** Puts the typed text in the visible Search box (without searching yet) and focuses it. */
    private fun fillSearch(activity: Activity, text: String, submit: Boolean = false): Boolean {
        val box = activity.findViewById<SearchView>(R.id.main_search) ?: return false
        if (!box.isShown) return false
        if (submit) { box.setQuery(text, true); box.clearFocus(); return true }
        box.setQuery(box.query.toString() + text, false)
        box.requestFocusFromTouch()
        box.isIconified = false
        return true
    }
}
