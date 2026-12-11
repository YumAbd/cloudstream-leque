#!/usr/bin/env python3
"""CloudXtream V5.0.26: the interface fits small, dense screens (car AI boxes, car head units).

- Settings > Layout > Display size: Auto (default), 70%, 80%, 90%, 100% or 115%. Auto shrinks only
  screens whose natural orientation is landscape and that are under 480dp tall (car units show
  1280x720 or 1920x720 at phone density, so everything looked large); phones keep their size.
- The side menu always fits the screen height: items get shorter when there is not enough room,
  so no icon (or the profile button) is cut off.
- Live TV player: the channel list (Up) is wider on large screens and long channel and category
  names wrap onto two lines instead of being cut.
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
    if count!=1: sys.exit("FAIL: V5.0.26 anchor count="+str(count)+" in "+path+": "+before[:70])
    files[path]=current.replace(before,after,1)

src="app/src/main/java/com/lagradost/cloudstream3/"
files[src+"ui/CxScreen.kt"]=(HERE/"android"/"CxScreen.kt").read_text(encoding="utf8")

ATTACH="""    override fun attachBaseContext(newBase: android.content.Context) =
        super.attachBaseContext(com.lagradost.cloudstream3.ui.CxScreen.wrap(newBase))

"""
for p in (src+"MainActivity.kt",src+"ui/account/AccountSelectActivity.kt",src+"ui/account/AccountSelectActivity2.kt"):
    patch(p,"""    override fun onCreate(savedInstanceState: Bundle?) {""",ATTACH+"""    override fun onCreate(savedInstanceState: Bundle?) {""")

p=src+"MainActivity.kt"
patch(p,"""        val rail = binding?.navRailView
        if (rail != null) {
""","""        val rail = binding?.navRailView
        if (rail != null) {
            com.lagradost.cloudstream3.ui.CxScreen.fitRail(rail)
""")

p="app/src/main/res/xml/settings_ui.xml"
patch(p,"""            android:key="@string/app_layout_key"
            android:title="@string/app_layout" />""","""            android:key="@string/app_layout_key"
            android:title="@string/app_layout" />
        <Preference
            android:icon="@drawable/baseline_grid_view_24"
            android:key="cx_ui_scale"
            android:title="Saiz paparan / Display size" />""")

p=src+"ui/settings/SettingsUI.kt"
patch(p,"""        getPref(R.string.app_theme_key)?.setOnPreferenceClickListener {""","""        // Display size: how large the whole interface is drawn (car screens, small TV boxes).
        findPreference<androidx.preference.Preference>(com.lagradost.cloudstream3.ui.CxScreen.KEY)?.let { pref ->
            val screen = com.lagradost.cloudstream3.ui.CxScreen
            val ctx = requireContext()
            val ms = screen.malay(ctx)
            fun summary() {
                val i = screen.CHOICES.indexOf(screen.choice(ctx)).coerceAtLeast(0)
                pref.summary = screen.names(ms)[i]
            }
            pref.title = if (ms) "Saiz paparan" else "Display size"
            summary()
            pref.setOnPreferenceClickListener {
                activity?.showBottomDialog(
                    items = screen.names(ms),
                    selectedIndex = screen.CHOICES.indexOf(screen.choice(ctx)).coerceAtLeast(0),
                    name = if (ms) "Saiz paparan" else "Display size",
                    showApply = true,
                    dismissCallback = {},
                    callback = {
                        settingsManager.edit { putString(screen.KEY, screen.CHOICES[it]) }
                        summary()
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
print("PASS: V5.0.26 screen fit",len(files),"files")
