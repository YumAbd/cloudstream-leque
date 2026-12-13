#!/usr/bin/env python3
"""CloudXtream V5.0.28: radio in the background, zoom and grid sizes, swipe to change channel.

- Radio keeps playing with the screen locked or the app minimised: a media playback service with a
  notification (play / pause, station and logo) and a wake lock for the stream. Settings > Live TV >
  Radio in the background (on by default). The radio stops by itself when a film, an episode or a TV
  channel starts.
- Side menu: left as it was on TV boxes and sticks (V5.0.26 could make its items taller there);
  shortened only when it runs off a short screen.
- Settings > Layout: Display size from 60% to 130% (zoom out / in) and Text size, both inside the
  screen's edges; Poster size for films and series: Small, Medium, Large, Largest.
- Settings > Live TV: channel grid size (Small, Medium, Large).
- Live TV player on touch screens: swipe right to left for the previous channel, left to right for
  the next one.
"""
from pathlib import Path
import sys
ROOT=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path("upstream").resolve()
HERE=Path(__file__).resolve().parent
files={}
def read(path):
    return files[path] if path in files else (ROOT/path).read_text(encoding="utf8")
def patch(path,before,after):
    current=read(path)
    count=current.count(before)
    if count!=1: sys.exit("FAIL: V5.0.28 anchor count="+str(count)+" in "+path+": "+before[:70])
    files[path]=current.replace(before,after,1)

src="app/src/main/java/com/lagradost/cloudstream3/"
files[src+"ui/CxScreen.kt"]=(HERE/"android"/"CxScreen.kt").read_text(encoding="utf8")

p="app/src/main/AndroidManifest.xml"
patch(p,"""    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />""",
"""    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" /> <!-- Radio in the background -->
    <uses-permission android:name="android.permission.WAKE_LOCK" /> <!-- Radio stream with the screen off -->""")
patch(p,"""        <service
            android:name=".services.VideoDownloadService\"""","""        <service
            android:name=".ui.live.CxRadioService"
            android:exported="true"
            android:foregroundServiceType="mediaPlayback">
            <intent-filter>
                <action android:name="androidx.media3.session.MediaSessionService" />
            </intent-filter>
        </service>
        <service
            android:name=".services.VideoDownloadService\"""")

# A film or episode starting stops the radio (trailer previews on the home screen do not).
p=src+"ui/player/CS3IPlayer.kt"
patch(p,"""        autoPlay: Boolean?,
        preview: Boolean,
    ) {""","""        autoPlay: Boolean?,
        preview: Boolean,
    ) {
        if (!preview) com.lagradost.cloudstream3.ui.live.CxRadio.stop()""")

# Settings > Layout: text size next to display size; poster size as four simple choices.
p="app/src/main/res/xml/settings_ui.xml"
patch(p,"""            android:key="cx_ui_scale"
            android:title="Saiz paparan / Display size" />""","""            android:key="cx_ui_scale"
            android:title="Saiz paparan / Display size" />
        <Preference
            android:icon="@drawable/title_24px"
            android:key="cx_font_scale"
            android:title="Saiz tulisan / Text size" />""")
patch(p,"""        <SeekBarPreference
            android:defaultValue="0"
            android:icon="@drawable/baseline_grid_view_24"
            android:key="@string/poster_size_key"
            android:max="15"
            android:summary="@string/poster_size_settings_des"
            android:title="@string/poster_size_settings"
            app:adjustable="true"
            app:min="0"
            app:seekBarIncrement="1"
            app:showSeekBarValue="true" />""","""        <Preference
            android:icon="@drawable/baseline_grid_view_24"
            android:key="@string/poster_size_key"
            android:title="@string/poster_size_settings" />""")

p=src+"ui/settings/SettingsUI.kt"
patch(p,"""        getPref(R.string.poster_size_key)?.setOnPreferenceChangeListener { _, newValue ->
            HomeChildItemAdapter.sharedPool.clear()
            ParentItemAdapter.sharedPool.clear()
            SearchAdapter.sharedPool.clear()
            context?.let { HomeChildItemAdapter.updatePosterSize(it, newValue as? Int) }
            true
        }""","""        // Poster size (films and series): each step is 10% (0 = the usual size).
        getPref(R.string.poster_size_key)?.let { pref ->
            val ms = com.lagradost.cloudstream3.ui.CxScreen.malay(requireContext())
            val steps = listOf(-3, 0, 3, 6)
            val names = if (ms) listOf("Kecil (lebih banyak poster)", "Sederhana", "Besar", "Paling besar") else listOf("Small (more posters)", "Medium", "Large", "Largest")
            fun current() = settingsManager.getInt(getString(R.string.poster_size_key), 0).let { v -> steps.indices.minByOrNull { kotlin.math.abs(steps[it] - v) } ?: 1 }
            pref.summary = names[current()]
            pref.setOnPreferenceClickListener {
                activity?.showBottomDialog(
                    items = names,
                    selectedIndex = current(),
                    name = pref.title.toString(),
                    showApply = true,
                    dismissCallback = {},
                    callback = {
                        settingsManager.edit { putInt(getString(R.string.poster_size_key), steps[it]) }
                        HomeChildItemAdapter.sharedPool.clear()
                        ParentItemAdapter.sharedPool.clear()
                        SearchAdapter.sharedPool.clear()
                        context?.let { c -> HomeChildItemAdapter.updatePosterSize(c, steps[it]) }
                        pref.summary = names[it]
                    }
                )
                return@setOnPreferenceClickListener true
            }
        }""")
patch(p,"""        getPref(R.string.app_theme_key)?.setOnPreferenceClickListener {""","""        // Text size: the text alone, larger or smaller.
        findPreference<androidx.preference.Preference>(com.lagradost.cloudstream3.ui.CxScreen.FONT_KEY)?.let { pref ->
            val screen = com.lagradost.cloudstream3.ui.CxScreen
            val ctx = requireContext()
            val ms = screen.malay(ctx)
            fun index() = screen.FONT_CHOICES.indexOf(screen.fontChoice(ctx)).coerceAtLeast(0)
            pref.title = if (ms) "Saiz tulisan" else "Text size"
            pref.summary = screen.fontNames(ms)[index()]
            pref.setOnPreferenceClickListener {
                activity?.showBottomDialog(
                    items = screen.fontNames(ms),
                    selectedIndex = index(),
                    name = if (ms) "Saiz tulisan" else "Text size",
                    showApply = true,
                    dismissCallback = {},
                    callback = {
                        settingsManager.edit { putString(screen.FONT_KEY, screen.FONT_CHOICES[it]) }
                        pref.summary = screen.fontNames(ms)[it]
                        activity?.recreate()
                    }
                )
                return@setOnPreferenceClickListener true
            }
        }

        getPref(R.string.app_theme_key)?.setOnPreferenceClickListener {""")

for path,source in files.items():
    target=ROOT/path
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_text(source,encoding="utf8")
print("PASS: V5.0.28 background radio and sizes",len(files),"files")
