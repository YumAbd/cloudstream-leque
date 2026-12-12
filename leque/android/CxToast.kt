package com.lagradost.cloudstream3.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast

/**
 * Android 7.1 (API 25) bug: a toast shown after its window token expired (the main thread was busy,
 * or the screen was left) throws BadTokenException from the system's toast handler and kills the
 * app. Every toast goes through here: on API 25 its view adds its window through a WindowManager
 * that drops that one error (the toast is simply not shown).
 */
object CxToast {
    @JvmStatic
    fun makeText(context: Context?, text: CharSequence?, duration: Int): Toast = guard(Toast.makeText(context, text, duration))

    @JvmStatic
    fun makeText(context: Context?, resId: Int, duration: Int): Toast = guard(Toast.makeText(context, resId, duration))

    @JvmStatic
    fun guard(toast: Toast): Toast {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.N_MR1) return toast
        runCatching {
            @Suppress("DEPRECATION") val view = toast.view ?: return toast
            val field = View::class.java.getDeclaredField("mContext")
            field.isAccessible = true
            field.set(view, SafeContext(view.context))
        }.onFailure { Log.w("CxToast", "toast guard not applied: $it") }
        return toast
    }

    /** The toast handler asks the view's context for the application context's WindowManager. */
    private class SafeContext(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = SafeAppContext(baseContext.applicationContext ?: baseContext)
    }

    private class SafeAppContext(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? {
            val service = super.getSystemService(name)
            return if (name == Context.WINDOW_SERVICE && service is WindowManager) SafeWindowManager(service) else service
        }
    }

    private class SafeWindowManager(private val base: WindowManager) : WindowManager {
        @Suppress("DEPRECATION")
        override fun getDefaultDisplay(): Display = base.defaultDisplay
        override fun removeViewImmediate(view: View?) = base.removeViewImmediate(view)
        override fun addView(view: View?, params: ViewGroup.LayoutParams?) {
            try {
                base.addView(view, params)
            } catch (e: WindowManager.BadTokenException) {
                Log.w("CxToast", "toast skipped: window token expired")
            }
        }
        override fun updateViewLayout(view: View?, params: ViewGroup.LayoutParams?) = base.updateViewLayout(view, params)
        override fun removeView(view: View?) = base.removeView(view)
    }
}
