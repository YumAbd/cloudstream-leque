package com.lagradost.cloudstream3.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.preference.PreferenceManager
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private fun malay(c: Context) = CxScreen.malay(c)
private fun t(c: Context, ms: String, en: String) = if (malay(c)) ms else en

/**
 * Light mode (5.0.30): for older boxes and phones with little memory. No background picture, no
 * moving banner, smaller picture memory and fewer pages loaded at the same time. On by default
 * when the device has under about 2.5 GB of memory; can be changed in Settings > Layout.
 */
object CxLite {
    private const val KEY = "cx_lite_mode"

    fun lowMemory(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        am.isLowRamDevice || info.totalMem < 2_600L * 1024 * 1024
    }.getOrDefault(false)

    @Volatile private var cached: Boolean? = null

    fun on(context: Context?): Boolean {
        cached?.let { return it }
        val c = context ?: return false
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(KEY, lowMemory(c)).also { cached = it }
    }

    fun set(context: Context, value: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY, value).apply()
        cached = value
    }
}

/**
 * How long each extension takes to open its Home page (5.0.30), sent once a day to the
 * CloudXtream admin panel, so slow extensions can be spotted and not made the default.
 */
object CxMetrics {
    private const val PREFS = "cx_metrics"
    private const val DAY = 24 * 60 * 60_000L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun update(c: Context, api: String, change: (JSONObject) -> Unit) {
        val p = prefs(c)
        val all = runCatching { JSONObject(p.getString("data", "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (!all.has(api) && all.length() >= 40) return
        val o = all.optJSONObject(api) ?: JSONObject()
        change(o)
        all.put(api, o)
        p.edit().putString("data", all.toString()).apply()
    }

    /** A Home page fetched from the extension, in [ms]; [ok] false when it failed. */
    fun loaded(c: Context?, api: String, ms: Long, ok: Boolean) {
        c ?: return
        runCatching {
            update(c, api) { o ->
                if (ok) {
                    o.put("loads", o.optInt("loads") + 1)
                    o.put("total_ms", o.optLong("total_ms") + ms)
                    o.put("max_ms", maxOf(o.optLong("max_ms"), ms))
                } else o.put("failures", o.optInt("failures") + 1)
            }
        }
    }

    /** A Home page shown from the saved lists (no waiting). */
    fun cacheHit(c: Context?, api: String) {
        c ?: return
        runCatching { update(c, api) { o -> o.put("cache_hits", o.optInt("cache_hits") + 1) } }
    }

    /** Sends the day's figures (at most once a day; call from a background thread). */
    fun flushIfDue(c: Context?) {
        c ?: return
        val p = prefs(c)
        val now = System.currentTimeMillis()
        if (now - p.getLong("sent", 0L) < DAY) return
        p.edit().putLong("sent", now).apply()
        val all = synchronized(this) { runCatching { JSONObject(p.getString("data", "{}") ?: "{}") }.getOrDefault(JSONObject()) }
        if (all.length() == 0) return
        val items = JSONArray()
        all.keys().forEach { api ->
            val o = all.optJSONObject(api) ?: return@forEach
            val loads = o.optInt("loads")
            items.put(JSONObject().put("extension", api.take(80)).put("loads", loads)
                .put("avg_ms", if (loads > 0) o.optLong("total_ms") / loads else 0).put("max_ms", o.optLong("max_ms"))
                .put("cache_hits", o.optInt("cache_hits")).put("failures", o.optInt("failures")))
        }
        val sent = runCatching {
            com.lagradost.cloudstream3.activation.CxWorkerActivation.signedPost(c, "/api/device/metrics",
                JSONObject().put("items", items).put("app_version", com.lagradost.cloudstream3.BuildConfig.VERSION_NAME))
        }.isSuccess
        if (sent) synchronized(this) { p.edit().putString("data", "{}").apply() }
    }
}

/**
 * Two extra rows at the top of the Movie Home (5.0.30), made from the lists the extension already
 * gave (no extra requests): "Baru ditambah" (titles first seen in the last 3 days) and "Popular
 * sekarang" (titles the extension shows in several of its categories at once). In a Kids profile
 * the Home keeps cartoon / anime titles only (when the extension marks them).
 */
object CxHomeExtras {
    private const val NEW_DAYS = 3

    private fun key(r: SearchResponse) = r.url

    private fun store(c: Context, api: String) =
        File(c.filesDir, "cx_seen").apply { mkdirs() }.let { File(it, Integer.toHexString(api.hashCode()) + ".json") }

    /** Adds the extra rows in front of [lists] (and filters for Kids). */
    fun rows(c: Context?, api: String, lists: List<HomePageList>): List<HomePageList> {
        c ?: return lists
        return runCatching {
            val items = lists.flatMap { it.list }
            if (items.isEmpty()) return lists
            val now = System.currentTimeMillis()
            // First time each title was seen; the very first look marks everything as old.
            val f = store(c, api)
            val seen = runCatching { JSONObject(f.readText()) }.getOrNull()
            val first = seen == null
            val map = seen ?: JSONObject()
            var changed = false
            for (r in items) if (!map.has(key(r))) { map.put(key(r), if (first) 0L else now); changed = true }
            if (changed) {
                // Keep the newest 3000.
                if (map.length() > 3000) {
                    val sorted = map.keys().asSequence().map { it to map.optLong(it) }.sortedByDescending { it.second }.take(3000).toList()
                    val trimmed = JSONObject(); sorted.forEach { (k, v) -> trimmed.put(k, v) }
                    trimmed.toString().let { f.writeText(it) }
                } else f.writeText(map.toString())
            }
            val fresh = items.filter { map.optLong(key(it)) > now - NEW_DAYS * 24 * 60 * 60_000L }.distinctBy { key(it) }.take(30)
            // Popular: in two or more categories at once.
            val count = HashMap<String, Int>()
            for (l in lists) for (k in l.list.map { key(it) }.toSet()) count[k] = (count[k] ?: 0) + 1
            val popular = items.distinctBy { key(it) }.filter { (count[key(it)] ?: 0) >= 2 }
                .sortedByDescending { count[key(it)] ?: 0 }.take(30)
            val extra = ArrayList<HomePageList>()
            if (fresh.size >= 3) extra += HomePageList(t(c, "🆕 Baru ditambah", "🆕 Just added"), fresh)
            if (popular.size >= 4) extra += HomePageList(t(c, "🔥 Popular sekarang", "🔥 Popular now"), popular)
            val base = if (kids(c)) kidsOnly(lists) else lists
            val extraKids = if (kids(c)) extra.mapNotNull { l -> l.list.filter(::kidsType).takeIf { it.size >= 3 }?.let { HomePageList(l.name, it) } } else extra
            extraKids + base
        }.getOrDefault(lists)
    }

    fun kids(c: Context) = runCatching {
        com.lagradost.cloudstream3.ui.account.CxKids.isKids(c, com.lagradost.cloudstream3.utils.DataStoreHelper.selectedKeyIndex)
    }.getOrDefault(false)

    private fun kidsType(r: SearchResponse) = r.type in setOf(TvType.Cartoon, TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    /** Kids: cartoon / anime titles only, when the extension marks the types (else unchanged). */
    private fun kidsOnly(lists: List<HomePageList>): List<HomePageList> {
        val filtered = lists.mapNotNull { l -> l.list.filter(::kidsType).takeIf { it.isNotEmpty() }?.let { HomePageList(l.name, it, l.isHorizontalImages) } }
        return if (filtered.sumOf { it.list.size } >= 6) filtered else lists
    }
}

/** Voice search (5.0.30): the microphone in the Movie top bar, using Android's own voice typing. */
object CxVoice {
    private fun intent(c: Context) = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, t(c, "Sebut tajuk movie", "Say a movie title"))
        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, if (malay(c)) "ms-MY" else "en-US")

    fun available(c: Context): Boolean = runCatching {
        c.packageManager.queryIntentActivities(intent(c), 0).isNotEmpty()
    }.getOrDefault(false)

    fun start(activity: Activity) {
        val owner = activity as? androidx.activity.ComponentActivity ?: return
        val holder = arrayOfNulls<androidx.activity.result.ActivityResultLauncher<Intent>>(1)
        val launcher = owner.activityResultRegistry.register("cx_voice_" + System.nanoTime(),
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
            holder[0]?.unregister()
            val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) CxInput.searchFor(activity, text)
        }
        holder[0] = launcher
        try { launcher.launch(intent(activity)) } catch (e: Exception) {
            launcher.unregister()
            android.widget.Toast.makeText(activity, t(activity, "Carian suara tiada pada peranti ini", "Voice search is not available on this device"), android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

/** Sleep timer for the Radio (5.0.30): the station stops after the chosen time. */
object CxSleep {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile var endsAt = 0L
        private set
    private val stop = Runnable { endsAt = 0L; com.lagradost.cloudstream3.ui.live.CxRadio.stop() }

    fun minutesLeft(): Int = if (endsAt == 0L) 0 else maxOf(1, ((endsAt - System.currentTimeMillis()) / 60_000L).toInt() + 1)

    fun choose(c: Context, done: () -> Unit) {
        val minutes = intArrayOf(0, 15, 30, 45, 60, 90, 120)
        val names = minutes.map { if (it == 0) t(c, "Tutup", "Off") else t(c, "$it minit", "$it minutes") }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(c)
            .setTitle(t(c, "Pemasa tidur", "Sleep timer"))
            .setItems(names) { _, i ->
                handler.removeCallbacks(stop)
                if (minutes[i] == 0) endsAt = 0L else {
                    endsAt = System.currentTimeMillis() + minutes[i] * 60_000L
                    handler.postDelayed(stop, minutes[i] * 60_000L)
                }
                android.widget.Toast.makeText(c, if (minutes[i] == 0) t(c, "Pemasa tidur dimatikan", "Sleep timer off")
                    else t(c, "Radio berhenti dalam ${minutes[i]} minit", "Radio stops in ${minutes[i]} minutes"), android.widget.Toast.LENGTH_SHORT).show()
                done()
            }
            .show()
    }
}

/**
 * Programme reminders (5.0.30): long press an upcoming programme in the Live TV schedule and a
 * notification comes 5 minutes before it starts (also when the app is closed).
 */
object CxReminders {
    private const val CHANNEL = "cx_reminders"
    private const val PREFS = "cx_reminders"
    private const val AHEAD = 5 * 60_000L

    private fun id(channel: String, start: Long) = "cx_reminder_" + Integer.toHexString(channel.hashCode()) + "_" + start

    fun isSet(c: Context, channel: String, start: Long) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(id(channel, start), 0L) > System.currentTimeMillis()

    /** Sets or removes the reminder; returns true when it is now set. */
    fun toggle(activity: Activity, channel: String, title: String, start: Long): Boolean {
        val c = activity.applicationContext
        val key = id(channel, start)
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wm = WorkManager.getInstance(c)
        if (isSet(c, channel, start)) {
            wm.cancelUniqueWork(key); prefs.edit().remove(key).apply()
            return false
        }
        val delay = maxOf(0L, start - AHEAD - System.currentTimeMillis())
        val work = OneTimeWorkRequestBuilder<CxReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString("channel", channel).putString("title", title).putLong("start", start).build())
            .build()
        wm.enqueueUniqueWork(key, ExistingWorkPolicy.REPLACE, work)
        // Old entries are dropped as new ones are added.
        prefs.edit().apply {
            prefs.all.forEach { (k, v) -> if ((v as? Long ?: 0L) < System.currentTimeMillis()) remove(k) }
            putLong(key, start)
        }.apply()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7310) }
        }
        return true
    }

    fun notify(c: Context, channel: String, title: String, start: Long) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, t(c, "Peringatan rancangan TV", "TV programme reminders"),
                    android.app.NotificationManager.IMPORTANCE_HIGH))
        }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val pending = open?.let { android.app.PendingIntent.getActivity(c, (channel + start).hashCode(), it,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE) }
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(start))
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(com.lagradost.cloudstream3.R.drawable.cx_m_live)
            .setContentTitle(channel + " · " + clock)
            .setContentText(t(c, "$title bermula sebentar lagi", "$title starts soon"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { if (pending != null) setContentIntent(pending) }
            .build()
        runCatching { NotificationManagerCompat.from(c).notify((channel + start).hashCode(), n) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(id(channel, start)).apply()
    }
}

class CxReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val channel = inputData.getString("channel") ?: return Result.success()
        val title = inputData.getString("title") ?: return Result.success()
        val start = inputData.getLong("start", 0L)
        // Too late (the box was off): no reminder for a programme that already ended.
        if (start > 0 && System.currentTimeMillis() < start + 30 * 60_000L) CxReminders.notify(applicationContext, channel, title, start)
        return Result.success()
    }
}

/**
 * "Next episode in 10 s" (5.0.30): in the last seconds of an episode, a card with the time left;
 * press it to start the next episode now, or "Batal" to stay (autoplay is then skipped once).
 */
object CxNext {
    /** Autoplay is skipped for the episode the user cancelled it in. */
    @Volatile var skip = false
    private var cancelledFor: Int? = null
    private const val TAG = "cx_next_card"

    fun update(activity: Activity?, episodeId: Int?, secondsLeft: Long, show: Boolean, playNext: () -> Unit) {
        activity ?: return
        if (episodeId != cancelledFor) { cancelledFor = null; skip = false }
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        var card = root.findViewWithTag<LinearLayout>(TAG)
        if (!show || cancelledFor != null) { card?.let { root.removeView(it) }; return }
        val c = activity
        if (card == null) {
            card = LinearLayout(c).apply {
                tag = TAG; orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                val pad = CxTheme.dp(c, 6); setPadding(pad, pad, pad, pad)
                background = CxTheme.solid(c, Color.argb(225, 10, 22, 36), 24, CxTheme.STROKE)
                elevation = CxTheme.dp(c, 8).toFloat()
            }
            val next = CxTheme.pill(c, "", true, com.lagradost.cloudstream3.R.drawable.cx_ic_play, Color.WHITE) { playNext(); hide(activity) }.apply {
                setTextColor(CxTheme.ON_ACCENT); tag = "cx_next_text"
            }
            val cancel = CxTheme.pill(c, t(c, "Batal", "Cancel")) { cancelledFor = episodeId; skip = true; hide(activity) }
            card.addView(next); card.addView(cancel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = CxTheme.dp(c, 8) })
            root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                val m = CxTheme.dp(c, 24); setMargins(m, m, m, CxTheme.dp(c, 90))
            })
        }
        card.findViewWithTag<TextView>("cx_next_text")?.text = t(c, "Episod seterusnya · ${secondsLeft}s", "Next episode · ${secondsLeft}s")
    }

    fun hide(activity: Activity?) {
        val root = activity?.findViewById<FrameLayout>(android.R.id.content) ?: return
        root.findViewWithTag<View>(TAG)?.let { root.removeView(it) }
    }
}
