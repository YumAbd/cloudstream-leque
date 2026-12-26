#!/usr/bin/env python3
"""CloudXtream 5.0.30: features that make the app nicer to use, without making it heavier.

- Light mode (Settings > Layout): no background picture, still banner, smaller picture memory,
  no picture fade, fewer Home categories loaded at once. On by default on devices with little memory.
- Movie Home: "Just added" and "Popular now" rows (made from the lists already loaded), Live TV
  favourites row, the banner's Play says "Continue" for titles already started (CxHome.kt).
- Voice search (microphone in the Movie top bar), Radio sleep timer, Live TV programme reminders.
- Kids profile: bright background, a Kids badge and cartoon / anime titles only (when marked).
- "Next episode · 10 s" card at the end of an episode, with Cancel.
- How long each extension takes to open its Home page is sent once a day to the admin panel.
"""
from pathlib import Path
import shutil
import sys

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path("upstream").resolve()
HERE = Path(__file__).resolve().parent
files = {}


def read(path):
    return files[path] if path in files else (ROOT / path).read_text(encoding="utf8")


def patch(path, before, after):
    current = read(path)
    if current.count(before) != 1:
        sys.exit("FAIL: 5.0.30 features anchor count=" + str(current.count(before)) + " in " + path + ": " + before[:70])
    files[path] = current.replace(before, after, 1)


src = "app/src/main/java/com/lagradost/cloudstream3/"
res = "app/src/main/res/"
files[src + "ui/CxFeatures.kt"] = (HERE / "android" / "CxFeatures.kt").read_text(encoding="utf8")
binaries = {res + "drawable-nodpi/cx_bg_kids.webp": HERE / "android" / "res" / "cx_bg_kids.webp"}

# ---------------------------------------------------------------- extension load times + fewer parallel loads
p = src + "ui/APIRepository.kt"
patch(p, """        if (cached != null && cached.fresh(api.name)) {
            cxCache.served(api.name, page, nameIndex, cached.savedAt)""", """        if (cached != null && cached.fresh(api.name)) {
            cxCache.served(api.name, page, nameIndex, cached.savedAt)
            if (page == 1 && nameIndex == null) com.lagradost.cloudstream3.ui.CxMetrics.cacheHit(com.lagradost.cloudstream3.CloudStreamApp.context, api.name)""")
patch(p, """        cxCache.firstUse(api.name)
        val result = cxNetMainPage(page, nameIndex)""", """        cxCache.firstUse(api.name)
        val cxStarted = System.currentTimeMillis()
        val result = cxNetMainPage(page, nameIndex)
        if (page == 1 && nameIndex == null) {
            val cxApp = com.lagradost.cloudstream3.CloudStreamApp.context
            com.lagradost.cloudstream3.ui.CxMetrics.loaded(cxApp, api.name, System.currentTimeMillis() - cxStarted, result is Resource.Success)
            runCatching { com.lagradost.cloudstream3.ui.CxMetrics.flushIfDue(cxApp) }
        }""")
patch(p, """                        with(CoroutineScope(coroutineContext)) {
                            api.mainPage.map { data ->
                                async {
                                    try {
                                        api.getMainPage(
                                            page,
                                            MainPageRequest(data.name, data.data, data.horizontalImages)
                                        )
                                    } finally {""", """                        with(CoroutineScope(coroutineContext)) {
                            // 5.0.30: a few categories at a time (all at once overloaded small boxes).
                            val cxGate = kotlinx.coroutines.sync.Semaphore(
                                if (com.lagradost.cloudstream3.ui.CxLite.on(com.lagradost.cloudstream3.CloudStreamApp.context)) 3 else 6)
                            api.mainPage.map { data ->
                                async {
                                    try {
                                        cxGate.acquire()
                                        try {
                                            api.getMainPage(
                                                page,
                                                MainPageRequest(data.name, data.data, data.horizontalImages)
                                            )
                                        } finally { cxGate.release() }
                                    } finally {""")

# ---------------------------------------------------------------- "Just added" / "Popular now" rows, Kids filter
p = src + "ui/home/HomeViewModel.kt"
patch(p, """                    val items = data.value.mapNotNull { it?.items }.flatten()
""", """                    // 5.0.30: "Just added" / "Popular now" rows in front (from these same lists), Kids filter.
                    runCatching {
                        val lists = expandable.values.map { it.list }
                        val shown = com.lagradost.cloudstream3.ui.CxHomeExtras.rows(context, api.name, lists)
                        if (shown !== lists) {
                            val old = LinkedHashMap(expandable)
                            expandable.clear()
                            for (l in shown) {
                                val same = old[l.name]?.takeIf { it.list.list.size == l.list.size }
                                expandable[l.name] = same ?: ExpandableHomepageList(l.copy(list = CopyOnWriteArrayList(l.list)), 1, false)
                            }
                        }
                    }
                    val items = data.value.mapNotNull { it?.items }.flatten()
""")

# ---------------------------------------------------------------- pictures: lighter on small devices
p = src + "utils/ImageModuleCoil.kt"
patch(p, """        val isBrokenHardware = hasPotentialBrokenHardware()
        return ImageLoader.Builder(context)
            .crossfade(200)""", """        val isBrokenHardware = hasPotentialBrokenHardware()
        // 5.0.30 Light mode: pictures in half the memory, a smaller memory cache and no fade.
        val cxLite = com.lagradost.cloudstream3.ui.CxLite.on(context)
        return ImageLoader.Builder(context)
            .crossfade(if (cxLite) 0 else 200)""")
patch(p, """                MemoryCache.Builder().maxSizePercent(context, 0.1)//10 % of heap for mem-cache""",
      """                MemoryCache.Builder().maxSizePercent(context, if (cxLite) 0.05 else 0.1)//10 % of heap for mem-cache""")
patch(p, """                if (isBrokenHardware) { // coil will auto choose optimal config on modern device
                    bitmapConfig(Bitmap.Config.ARGB_8888)
                }""", """                if (isBrokenHardware) { // coil will auto choose optimal config on modern device
                    bitmapConfig(Bitmap.Config.ARGB_8888)
                } else if (cxLite) {
                    bitmapConfig(Bitmap.Config.RGB_565)
                }""")

# ---------------------------------------------------------------- Settings > Layout: Light mode
p = src + "ui/settings/SettingsUIScreen.kt"
patch(p, """        val cxNature = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.lagradost.cloudstream3.ui.CxTheme.enabled(cxContext)) }""",
      """        val cxNature = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.lagradost.cloudstream3.ui.CxTheme.enabled(cxContext)) }
        val cxLite = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.lagradost.cloudstream3.ui.CxLite.on(cxContext)) }""")
patch(p, """                            com.lagradost.cloudstream3.ui.CxTheme.setEnabled(cxContext, on)
                            cxNature.value = on
                            activity?.recreate()
                        },
                    ),""", """                            com.lagradost.cloudstream3.ui.CxTheme.setEnabled(cxContext, on)
                            cxNature.value = on
                            activity?.recreate()
                        },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = if (cxMs) "Mod ringan" else "Light mode",
                        subtitle = if (cxLite.value) (if (cxMs) "Hidup: tanpa gambar latar & animasi, guna kurang memori (sesuai box lama)" else "On: no background picture or animations, uses less memory (for older boxes)")
                            else (if (cxMs) "Mati: paparan penuh" else "Off: full look"),
                        icon = painterResource(R.drawable.baseline_grid_view_24),
                        onClick = {
                            val on = !cxLite.value
                            com.lagradost.cloudstream3.ui.CxLite.set(cxContext, on)
                            cxLite.value = on
                            cxNature.value = com.lagradost.cloudstream3.ui.CxTheme.enabled(cxContext)
                            activity?.recreate()
                        },
                    ),""")

# ---------------------------------------------------------------- "Next episode · 10 s"
p = src + "ui/player/GeneratorPlayer.kt"
patch(p, """        if (percentage >= PRELOAD_NEXT_EPISODE_PERCENTAGE) {
            viewModel.preLoadNextLinks()
        }""", """        if (percentage >= PRELOAD_NEXT_EPISODE_PERCENTAGE) {
            viewModel.preLoadNextLinks()
        }

        // 5.0.30: "Next episode · N s" in the last 15 seconds (Cancel skips autoplay once).
        runCatching {
            val ctx = context
            val autoplay = ctx != null && PreferenceManager.getDefaultSharedPreferences(ctx)
                .getBoolean(ctx.getString(R.string.autoplay_next_key), true)
            val left = (duration - position) / 1000
            val show = autoplay && duration > 4 * 60_000L && left in 1..15 && viewModel.hasNextEpisode() == true
            com.lagradost.cloudstream3.ui.CxNext.update(activity, viewModel.state.generatorState?.id, left, show) { nextEpisode() }
        }""")
patch(p, """        super.onDestroy()
    }

    var maxEpisodeSet: Int? = null""", """        com.lagradost.cloudstream3.ui.CxNext.hide(activity)
        super.onDestroy()
    }

    var maxEpisodeSet: Int? = null""")
patch(src + "ui/player/PlayerView.kt", """                if (PreferenceManager.getDefaultSharedPreferences(ctx)
                        ?.getBoolean(ctx.getString(R.string.autoplay_next_key), true) == true
                ) {""", """                if (PreferenceManager.getDefaultSharedPreferences(ctx)
                        ?.getBoolean(ctx.getString(R.string.autoplay_next_key), true) == true &&
                    !com.lagradost.cloudstream3.ui.CxNext.skip
                ) {""")
patch(src + "ui/player/CS3IPlayer.kt", """                            if (PreferenceManager.getDefaultSharedPreferences(context)
                                    ?.getBoolean(
                                        context.getString(R.string.autoplay_next_key),
                                        true
                                    ) == true
                            ) {""", """                            if (PreferenceManager.getDefaultSharedPreferences(context)
                                    ?.getBoolean(
                                        context.getString(R.string.autoplay_next_key),
                                        true
                                    ) == true && !com.lagradost.cloudstream3.ui.CxNext.skip
                            ) {""")

for path, source in files.items():
    target = ROOT / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(source, encoding="utf8")
for path, source in binaries.items():
    target = ROOT / path
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)
print("PASS: 5.0.30 features", len(files) + len(binaries), "files")
