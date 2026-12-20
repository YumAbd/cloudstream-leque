package com.lagradost.cloudstream3.ui

import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LiveSearchResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TorrentSearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newLiveSearchResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTorrentSearchResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Movie page cache (V5.0.27-prerelease_v7). Every list an extension gives for its home / "All
 * movies" pages is kept on the phone, so opening the Movie page again shows it at once:
 * - for 5 minutes the saved lists are used as they are (no waiting for the extension);
 * - after 5 minutes they are fetched again (Home refreshes quietly, keeping what is shown);
 * - choosing an extension (or Reload) always fetches it fresh;
 * - without a connection, or when the extension fails, the last saved lists are shown.
 */
object CxMainCache {
    const val FRESH_MS = 5 * 60_000L
    /** Saved lists older than this are thrown away. */
    private const val KEEP_MS = 7L * 24 * 60 * 60_000L
    private const val VERSION = 1

    class Entry(val savedAt: Long, val data: List<HomePageResponse>) {
        fun fresh(api: String) = System.currentTimeMillis() - savedAt in 0 until FRESH_MS && savedAt >= (notBefore[api] ?: 0L)
    }

    /** Lists saved before this time (per extension) must be fetched again. */
    private val notBefore = ConcurrentHashMap<String, Long>()
    /** When the lists now shown on the Movie home were fetched from the extension. */
    private val shownAt = ConcurrentHashMap<String, Long>()

    /** Extensions that have opened their site since the app started. */
    private val opened = ConcurrentHashMap.newKeySet<String>()

    /** True the first time [api] is used since the app started (its site has not been opened yet). */
    fun firstUse(api: String): Boolean = opened.add(api)

    /** The user picked [api] (or pressed Reload): fetch it fresh. */
    fun invalidate(api: String?) { if (api != null) notBefore[api] = System.currentTimeMillis() }

    /** Age of the Movie home lists of [api], in ms (Long.MAX_VALUE if unknown). */
    fun homeAge(api: String?): Long = shownAt[api ?: return Long.MAX_VALUE]?.let { System.currentTimeMillis() - it } ?: Long.MAX_VALUE

    fun served(api: String, page: Int, index: Int?, savedAt: Long) {
        if (page == 1 && index == null) shownAt[api] = savedAt
    }

    private fun dir(): File? = CloudStreamApp.context?.cacheDir?.let { File(it, "cx_main").apply { mkdirs() } }

    private fun file(api: MainAPI, page: Int, index: Int?): File? {
        val key = Integer.toHexString(api.name.hashCode()) + "_" + Integer.toHexString(api.mainUrl.hashCode())
        return dir()?.let { File(it, key + "_p" + page + "_" + (index?.toString() ?: "all") + ".json") }
    }

    fun read(api: MainAPI, page: Int, index: Int?): Entry? = runCatching {
        val f = file(api, page, index)?.takeIf { it.isFile } ?: return null
        val root = JSONObject(f.readText())
        if (root.optInt("v") != VERSION) return null
        val savedAt = root.optLong("t")
        if (System.currentTimeMillis() - savedAt > KEEP_MS) { f.delete(); return null }
        val pages = root.getJSONArray("pages")
        val out = ArrayList<HomePageResponse>(pages.length())
        for (i in 0 until pages.length()) {
            val p = pages.getJSONObject(i)
            val lists = p.getJSONArray("lists")
            val homeLists = ArrayList<HomePageList>(lists.length())
            for (j in 0 until lists.length()) {
                val l = lists.getJSONObject(j)
                val items = l.getJSONArray("items")
                val list = ArrayList<SearchResponse>(items.length())
                for (k in 0 until items.length()) decode(api, items.getJSONObject(k))?.let { list += it }
                homeLists += HomePageList(l.getString("name"), list, l.optBoolean("horizontal"))
            }
            out += newHomePageResponse(homeLists, p.optBoolean("next"))
        }
        if (out.all { page -> page.items.all { it.list.isEmpty() } }) null else Entry(savedAt, out)
    }.getOrNull()

    fun write(api: MainAPI, page: Int, index: Int?, data: List<HomePageResponse?>) {
        runCatching {
            val pages = JSONArray()
            var count = 0
            for (p in data) {
                p ?: continue
                val lists = JSONArray()
                for (l in p.items) {
                    val items = JSONArray()
                    for (r in l.list) encode(r)?.let { items.put(it); count++ }
                    lists.put(JSONObject().put("name", l.name).put("horizontal", l.isHorizontalImages).put("items", items))
                }
                pages.put(JSONObject().put("next", p.hasNext).put("lists", lists))
            }
            if (count == 0) return // never replace good lists with an empty answer
            val f = file(api, page, index) ?: return
            val tmp = File(f.path + ".tmp")
            tmp.writeText(JSONObject().put("v", VERSION).put("t", System.currentTimeMillis()).put("pages", pages).toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    private fun encode(r: SearchResponse): JSONObject? = runCatching {
        val o = JSONObject()
        when (r) {
            is AnimeSearchResponse -> {
                o.put("k", "a"); r.year?.let { o.put("y", it) }; r.otherName?.let { o.put("on", it) }
                r.dubStatus?.let { set -> o.put("dub", JSONArray(set.map { it.name })) }
                if (r.episodes.isNotEmpty()) o.put("ep", JSONObject().apply { r.episodes.forEach { (k, v) -> put(k.name, v) } })
            }
            is TvSeriesSearchResponse -> { o.put("k", "t"); r.year?.let { o.put("y", it) }; r.episodes?.let { o.put("eps", it) } }
            is MovieSearchResponse -> { o.put("k", "m"); r.year?.let { o.put("y", it) } }
            is LiveSearchResponse -> { o.put("k", "l"); r.lang?.let { o.put("lang", it) } }
            is TorrentSearchResponse -> o.put("k", "r")
            else -> return null // a kind of title this cache does not know: fetched live only
        }
        o.put("n", r.name).put("u", r.url).put("api", r.apiName)
        r.type?.let { o.put("ty", it.name) }
        r.posterUrl?.let { o.put("p", it) }
        r.posterHeaders?.takeIf { it.isNotEmpty() }?.let { o.put("h", JSONObject(it as Map<*, *>)) }
        r.id?.let { o.put("id", it) }
        r.quality?.let { o.put("q", it.name) }
        r.score?.let { o.put("s", it.toDouble(10)) }
        o
    }.getOrNull()

    private fun decode(api: MainAPI, o: JSONObject): SearchResponse? = runCatching {
        // Titles that came from another extension through this one keep being fetched live.
        if (o.optString("api") != api.name) return null
        val name = o.getString("n")
        val url = o.getString("u")
        val type = o.optString("ty").takeIf { it.isNotEmpty() }?.let { t -> runCatching { TvType.valueOf(t) }.getOrNull() }
        val year = if (o.has("y")) o.optInt("y") else null
        val r: SearchResponse = when (o.getString("k")) {
            "a" -> api.newAnimeSearchResponse(name, url, type ?: TvType.Anime, fix = false) {
                this.year = year
                otherName = o.optString("on").takeIf { it.isNotEmpty() }
                o.optJSONArray("dub")?.let { a ->
                    dubStatus = (0 until a.length()).mapNotNull { runCatching { DubStatus.valueOf(a.getString(it)) }.getOrNull() }.toMutableSet()
                }
                o.optJSONObject("ep")?.let { e ->
                    e.keys().forEach { k -> runCatching { episodes[DubStatus.valueOf(k)] = e.getInt(k) } }
                }
            }
            "t" -> api.newTvSeriesSearchResponse(name, url, type ?: TvType.TvSeries, fix = false) {
                this.year = year
                episodes = if (o.has("eps")) o.optInt("eps") else null
            }
            "m" -> api.newMovieSearchResponse(name, url, type ?: TvType.Movie, fix = false) { this.year = year }
            "l" -> api.newLiveSearchResponse(name, url, type ?: TvType.Live, fix = false) {
                lang = o.optString("lang").takeIf { it.isNotEmpty() }
            }
            "r" -> api.newTorrentSearchResponse(name, url, type ?: TvType.Torrent, fix = false)
            else -> return null
        }
        r.type = type
        r.posterUrl = o.optString("p").takeIf { it.isNotEmpty() }
        o.optJSONObject("h")?.let { h -> r.posterHeaders = h.keys().asSequence().associateWith { h.getString(it) } }
        if (o.has("id")) r.id = o.optInt("id")
        o.optString("q").takeIf { it.isNotEmpty() }?.let { q -> r.quality = runCatching { SearchQuality.valueOf(q) }.getOrNull() }
        if (o.has("s")) r.score = Score.from10(o.optDouble("s"))
        r
    }.getOrNull()
}
