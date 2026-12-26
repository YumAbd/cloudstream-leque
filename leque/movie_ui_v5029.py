#!/usr/bin/env python3
"""CloudXtream V5.0.29: size settings on the real Layout screen, separate Live TV grids, side menu
with a More sub-menu, the new Movie screens and a brighter theme.

- Settings > Layout (the screen the app shows): Display size (zoom out / in), Text size and Poster
  size (Small, Medium, Large, Largest). V5.0.26 / V5.0.28 had put them on an older screen the app
  no longer opens. Also "Tema alam semula jadi" (the new background, on by default).
- Side menu (landscape / TV): Live TV, Movie, Search, Radio and "More"; More opens a sub-menu with
  coloured icons for Library, Downloads and Settings (as the phone bar already did).
- Every menu icon is an outline icon in its own colour; the selected one sits on a soft pill.
- Movie home: pill tabs Utama / Semua Movie / Siri / Kegemaran. "Semua Movie" and "Siri" open a
  poster grid of every title of the source (or of all extensions) with genre, year, sort, search
  and three poster sizes.
- A calm nature background behind the main screens (Movie, Live TV, Radio, Search, Library,
  Downloads) with pill shaped, gradient controls.
- Live TV: the category grid and the channel grid each have their own size.
"""
from pathlib import Path
import shutil
import sys
ROOT=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path("upstream").resolve()
HERE=Path(__file__).resolve().parent
files={}
def read(path):
    return files[path] if path in files else (ROOT/path).read_text(encoding="utf8")
def patch(path,before,after):
    current=read(path)
    count=current.count(before)
    if count!=1: sys.exit("FAIL: V5.0.29 anchor count="+str(count)+" in "+path+": "+before[:70])
    files[path]=current.replace(before,after,1)

src="app/src/main/java/com/lagradost/cloudstream3/"
res="app/src/main/res/"
# (The Live TV sources are copied by live_tv_v5024.py from this same folder, so its changes are in.)
for name,dest in (("CxScreen.kt","ui/CxScreen.kt"),("CxTheme.kt","ui/CxTheme.kt"),("CxBrowseFragment.kt","ui/home/CxBrowseFragment.kt"),("CxHome.kt","ui/home/CxHome.kt"),("CxMainCache.kt","ui/CxMainCache.kt")):
    files[src+dest]=(HERE/"android"/name).read_text(encoding="utf8")
# Background pictures (drawn by leque/make_backgrounds.py, already blurred); one is picked at random.
binaries={res+"drawable-nodpi/cx_bg_%d.webp"%i:HERE/"android"/"res"/("cx_bg_%d.webp"%i) for i in (1,2,3)}

# Outline icons (24dp, white stroke; each place tints them in its own colour).
OUTLINE={
 'cx_o_live':'M5,7h14a2,2 0 0,1 2,2v9a2,2 0 0,1 -2,2H5a2,2 0 0,1 -2,-2V9a2,2 0 0,1 2,-2z M8,3l4,4l4,-4',
 'cx_o_movie':'M4,5h16a1,1 0 0,1 1,1v12a1,1 0 0,1 -1,1H4a1,1 0 0,1 -1,-1V6a1,1 0 0,1 1,-1z M3,9h18 M7,5l2,4 M12,5l2,4 M17,5l2,4',
 'cx_o_home':'M4,11l8,-7l8,7 M6,9.5V20h12V9.5 M10,20v-5h4v5',
 'cx_o_series':'M3,6h14a1,1 0 0,1 1,1v10a1,1 0 0,1 -1,1H3a1,1 0 0,1 -1,-1V7a1,1 0 0,1 1,-1z M21,8v8 M8.5,9.5v5l4,-2.5z',
 'cx_o_heart':'M12,20c0,0 -7,-4.4 -8.6,-9.1C2.3,7.6 4.4,4.5 7.6,4.5c1.9,0 3.4,1.1 4.4,2.6c1,-1.5 2.5,-2.6 4.4,-2.6c3.2,0 5.3,3.1 4.2,6.4C19,15.6 12,20 12,20z',
 'cx_o_search':'M10.5,4a6.5,6.5 0 1,0 0,13a6.5,6.5 0 1,0 0,-13z M15.5,15.5L20.5,20.5',
 'cx_o_radio':'M4,9h16a1,1 0 0,1 1,1v9a1,1 0 0,1 -1,1H4a1,1 0 0,1 -1,-1v-9a1,1 0 0,1 1,-1z M6,9l11,-5 M8.5,12a2.5,2.5 0 1,0 0,5a2.5,2.5 0 1,0 0,-5z M14,13h4 M14,16h4',
 'cx_o_more':'M12,4.5a1.5,1.5 0 1,0 0,3a1.5,1.5 0 1,0 0,-3z M12,10.5a1.5,1.5 0 1,0 0,3a1.5,1.5 0 1,0 0,-3z M12,16.5a1.5,1.5 0 1,0 0,3a1.5,1.5 0 1,0 0,-3z',
 'cx_o_library':'M6,4h12a1,1 0 0,1 1,1v15l-7,-4l-7,4V5a1,1 0 0,1 1,-1z',
 'cx_o_download':'M12,4v11 M7,10l5,5l5,-5 M5,20h14',
 'cx_o_settings':'M4,7h9 M17,7h3 M15,5v4 M4,17h3 M11,17h9 M9,15v4 M4,12h4 M12,12h8 M10,10v4',
 'cx_o_profile':'M12,4a4,4 0 1,0 0,8a4,4 0 1,0 0,-8z M4.5,20c0.8,-3.6 3.9,-6 7.5,-6s6.7,2.4 7.5,6',
 'cx_o_source':'M4,6h16 M4,12h16 M4,18h9 M16,17l2,2l4,-4',
 'cx_o_genre':'M4,4h7l9,9l-7,7l-9,-9z M8.5,7.5a1,1 0 1,0 0,2a1,1 0 1,0 0,-2z',
 'cx_o_calendar':'M5,6h14a1,1 0 0,1 1,1v12a1,1 0 0,1 -1,1H5a1,1 0 0,1 -1,-1V7a1,1 0 0,1 1,-1z M4,10h16 M8,4v4 M16,4v4',
 'cx_o_sort':'M7,4v16 M3.5,16.5L7,20l3.5,-3.5 M13,6h8 M13,11h6 M13,16h4',
 'cx_o_grid':'M4,4h6v6H4z M14,4h6v6h-6z M4,14h6v6H4z M14,14h6v6h-6z',
 'cx_o_mic':'M12,3a3,3 0 0,1 3,3v6a3,3 0 0,1 -6,0V6a3,3 0 0,1 3,-3z M5.5,11a6.5,6.5 0 0,0 13,0 M12,17.5V21 M8.5,21h7',
 'cx_o_timer':'M12,7v5l3,2 M12,3.5a8.5,8.5 0 1,0 0,17a8.5,8.5 0 1,0 0,-17z M9.5,1.5h5',
 'cx_o_bell':'M6,16V11a6,6 0 0,1 12,0v5l1.5,2h-15z M10,20.5a2,2 0 0,0 4,0',
 'cx_o_list':'M9,6h11 M9,12h11 M9,18h11 M4.5,5.5h1v1h-1z M4.5,11.5h1v1h-1z M4.5,17.5h1v1h-1z',
}
for name,path in OUTLINE.items():
    files[res+"drawable/"+name+".xml"]=('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
        '    <path android:fillColor="#00000000" android:strokeColor="#FFFFFFFF" android:strokeWidth="1.8"\n'
        '        android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="'+path+'"/>\n</vector>\n')

# Menu icons carry their own colour (a tint on the menu could be reset, leaving them white).
MENU_COLORS={'cx_o_live':'#FFFB7185','cx_o_movie':'#FF38BDF8','cx_o_search':'#FFA78BFA','cx_o_radio':'#FFFBBF24','cx_o_more':'#FF34D399',
             'cx_o_settings':'#FFF472B6','cx_o_profile':'#FF2DD4BF'}
for name,color in MENU_COLORS.items():
    files[res+"drawable/"+name.replace('cx_o_','cx_m_')+".xml"]=files[res+"drawable/"+name+".xml"].replace('#FFFFFFFF',color).replace('android:strokeWidth="1.8"','android:strokeWidth="2"')

def item(i,icon,title): return '        <item android:id="@+id/'+i+'" android:icon="@drawable/'+icon+'" android:title="'+title+'" />\n'
HEAD='<?xml version="1.0" encoding="utf-8"?>\n<menu xmlns:android="http://schemas.android.com/apk/res/android">\n'
# Main menu (portrait and landscape): Live TV, Movie, Radio, Settings, Profile. Search, Library and
# Downloads are in the Movie top bar.
MAIN=item("navigation_live","cx_m_live","Live TV")+item("navigation_home","cx_m_movie","Filem")+\
    item("navigation_radio","cx_m_radio","Radio")+item("navigation_settings","cx_m_settings","@string/title_settings")+\
    item("navigation_cx_profile","cx_m_profile","Profil")
if 'navigation_library' not in read(res+"menu/cx_rail_menu.xml"): sys.exit("FAIL: V5.0.29 unexpected cx_rail_menu.xml")
files[res+"menu/cx_rail_menu.xml"]=HEAD+MAIN+"</menu>\n"
if 'navigation_cx_more' not in read(res+"menu/bottom_nav_menu.xml"): sys.exit("FAIL: V5.0.29 unexpected bottom_nav_menu.xml")
files[res+"menu/bottom_nav_menu.xml"]=HEAD+MAIN+"</menu>\n"
# The More item left the menu, but code still refers to its id.
files[res+"values/cx_ids.xml"]='<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <item name="navigation_cx_more" type="id" />\n</resources>\n'

# 5.0.30: TV Back inside the Movie lists goes to the top bar's selected tab (the old source button
# it used to focus is hidden, so the focus went nowhere).
p=src+"ui/home/HomeFragment.kt"
patch(p,"""                binding?.homeChangeApi?.post {
                    binding?.homeChangeApi?.requestFocus()
                }""","""                binding?.homeChangeApi?.post {
                    val tab = binding?.root?.findViewWithTag<View>(com.lagradost.cloudstream3.ui.CxInput.TAB_TAG)
                    if (tab?.isShown == true) tab.requestFocus() else binding?.homeChangeApi?.requestFocus()
                }""")

# V5.0.27-prerelease_v7: Movie lists are cached on the phone (see CxMainCache): used as they are for
# 5 minutes, then fetched again; choosing an extension or Reload fetches fresh; failures fall back.
p=src+"ui/APIRepository.kt"
patch(p,"""    suspend fun getMainPage(page: Int, nameIndex: Int? = null): Resource<List<HomePageResponse?>> {
""","""    suspend fun getMainPage(page: Int, nameIndex: Int? = null): Resource<List<HomePageResponse?>> {
        val cxCache = com.lagradost.cloudstream3.ui.CxMainCache
        val cached = runCatching { cxCache.read(api, page, nameIndex) }.getOrNull()
        if (cached != null && cached.fresh(api.name)) {
            cxCache.served(api.name, page, nameIndex, cached.savedAt)
            if (cxCache.firstUse(api.name)) {
                // 5.0.29: the extension has not opened its site yet since the app started. Some find
                // their current address or get their cookies there and need it before a film can
                // play, so it is done now in the background (the saved lists are shown meanwhile).
                ioSafe {
                    val fresh = cxNetMainPage(page, nameIndex)
                    if (fresh is Resource.Success) runCatching { cxCache.write(api, page, nameIndex, fresh.value) }
                }
            }
            return Resource.Success(cached.data)
        }
        cxCache.firstUse(api.name)
        val result = cxNetMainPage(page, nameIndex)
        if (result is Resource.Success) {
            runCatching { cxCache.write(api, page, nameIndex, result.value) }
            cxCache.served(api.name, page, nameIndex, System.currentTimeMillis())
        } else if (cached != null) {
            // The extension failed (or no connection): show the last lists, try again later.
            cxCache.served(api.name, page, nameIndex, System.currentTimeMillis())
            return Resource.Success(cached.data)
        }
        return result
    }

    private suspend fun cxNetMainPage(page: Int, nameIndex: Int?): Resource<List<HomePageResponse?>> {
""")
patch(p,"""import com.lagradost.cloudstream3.utils.Coroutines.atomicListOf
""","""import com.lagradost.cloudstream3.utils.Coroutines.atomicListOf
import com.lagradost.cloudstream3.utils.Coroutines.ioSafe
""")
p=src+"ui/home/HomeViewModel.kt"
patch(p,"""        ioSafe {
            //println("trying to load $preferredApiName")
""","""        ioSafe {
            //println("trying to load $preferredApiName")
            // Chosen by the user (new extension, Reload): fetch fresh, not from the cache.
            if (fromUI && forceReload) com.lagradost.cloudstream3.ui.CxMainCache.invalidate(preferredApiName)
""")
patch(p,"""        _page.postValue(Resource.Loading())
        _preview.postValue(Resource.Loading())
        // cancel the current preview expand as that is no longer relevant""","""        val cxQuietNow = cxQuiet
        cxQuiet = false
        if (!cxQuietNow) {
            _page.postValue(Resource.Loading())
            _preview.postValue(Resource.Loading())
        }
        // cancel the current preview expand as that is no longer relevant""")
patch(p,"""            is Resource.Failure -> {
                @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                _page.postValue(data!!)
                @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                _preview.postValue(data!!)
            }""","""            is Resource.Failure -> {
                // A quiet refresh that failed keeps the lists already shown.
                if (!cxQuietNow) {
                    @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                    _page.postValue(data!!)
                    @Suppress("UNNECESSARY_NOT_NULL_ASSERTION")
                    _preview.postValue(data!!)
                }
            }""")
patch(p,"""    private fun load(api: MainAPI): Job = ioSafe {""","""    @Volatile private var cxQuiet = false

    /** Lists shown for more than 5 minutes: fetch them again without emptying the page. */
    fun cxRefreshIfStale() {
        if (isCurrentlyLoadingName != null || page.value !is Resource.Success) return
        val current = repo?.name ?: return
        val wanted = DataStoreHelper.currentHomePage
        if (wanted != null && wanted != current && wanted != randomApi.name) return
        if (com.lagradost.cloudstream3.ui.CxMainCache.homeAge(current) < com.lagradost.cloudstream3.ui.CxMainCache.FRESH_MS) return
        val api = getApiFromNameNull(current) ?: return
        cxQuiet = true
        loadAndCancel(api)
    }

    private fun load(api: MainAPI): Job = ioSafe {""")

# V5.0.27-prerelease_v6: the bar shows the Home source; Home follows a source chosen elsewhere
# (All movies), and the background extension sync no longer restarts the whole Home every 5 minutes.
p=src+"ui/home/HomeFragment.kt"
patch(p,"""                homeChangeApi.text = displayApiName
""","""                homeChangeApi.text = displayApiName
                com.lagradost.cloudstream3.ui.home.CxHomeBar.setSource(root, displayApiName)
""")
patch(p,"""        homeViewModel.loadAndCancel(DataStoreHelper.currentHomePage, false)
""","""        homeViewModel.loadAndCancel(DataStoreHelper.currentHomePage, DataStoreHelper.currentHomePage.let { wanted ->
            wanted != null && wanted != randomApi.name && homeViewModel.apiName.value != null && homeViewModel.apiName.value != wanted
        })
""")
p=src+"plugins/LequePluginSync.kt"
patch(p,"""    private fun cxApplyDefaultHome(activity: Activity, chosen: Pair<String, String>?) {""",
    """    private fun cxApplyDefaultHome(activity: Activity, chosen: Pair<String, String>?): Boolean {""")
patch(p,"""            Log.w(TAG, "Default provider not registered")
            return
        }""","""            Log.w(TAG, "Default provider not registered")
            return false
        }""")
patch(p,"""        if (current.isNullOrBlank() || current == previous || current == api.name) {
            DataStoreHelper.currentHomePage = api.name
            prefs.edit().putString(APPLIED_DEFAULT, api.name).apply()
        }""","""        if (current.isNullOrBlank() || current == previous || current == api.name) {
            DataStoreHelper.currentHomePage = api.name
            prefs.edit().putString(APPLIED_DEFAULT, api.name).apply()
            return current != api.name
        }
        return false""")
patch(p,"""                cxApplyDefaultHome(activity, chosen)
""","""                val cxHomeChanged = cxApplyDefaultHome(activity, chosen)
""")
patch(p,"""                MainActivity.afterPluginsLoadedEvent.invoke(true)""",
    """                // Restart Home only when something changed (it used to reload every 5 minutes).
                MainActivity.afterPluginsLoadedEvent.invoke(successes > 0 || removed > 0 || cxHomeChanged)""")

# A test build (5.0.27-prerelease_v2) is offered the release of the same number (5.0.27).
p=src+"utils/InAppUpdater.kt"
patch(p,"""        val localCode = code(packageName?.let { packageManager.getPackageInfo(it, 0) }?.versionName)""",
        """        val cxLocalName = packageName?.let { packageManager.getPackageInfo(it, 0) }?.versionName
        val localCode = code(cxLocalName)
        val cxLocalIsTest = cxLocalName?.contains("-prerelease") == true || cxLocalName?.contains("-beta") == true""")
patch(p,"""            localCode != null && localCode < remoteCode,""","""            localCode != null && (localCode < remoteCode || (localCode == remoteCode && cxLocalIsTest)),""")

# "Semua Movie" / "Siri" screen.
patch(res+"navigation/mobile_navigation.xml",'''    <fragment
        android:id="@+id/navigation_live"''','''    <fragment
        android:id="@+id/navigation_cx_browse"
        android:name="com.lagradost.cloudstream3.ui.home.CxBrowseFragment"
        android:label="Semua"
        app:enterAnim="@anim/enter_anim"
        app:exitAnim="@anim/exit_anim"
        app:popEnterAnim="@anim/enter_anim"
        app:popExitAnim="@anim/exit_anim" />

    <fragment
        android:id="@+id/navigation_live"''')

p=src+"MainActivity.kt"
patch(p,"""        val isNavVisible = listOf(
            R.id.navigation_home,""","""        val isNavVisible = listOf(
            R.id.navigation_home,
            R.id.navigation_cx_browse,""")
# Library and Downloads open from the Movie top bar: Movie stays highlighted.
for item_id in ("navigation_library","navigation_downloads","navigation_settings"):
    fallback="navigation_settings" if item_id=="navigation_settings" else "navigation_home"
    patch(p,"                    navRailView.menu.findItem(R.id."+item_id+")?.isChecked = true\n",
            "                    (navRailView.menu.findItem(R.id."+item_id+") ?: navRailView.menu.findItem(R.id."+fallback+"))?.isChecked = true\n")
    patch(p,"                    (navView.menu.findItem(R.id."+item_id+") ?: navView.menu.findItem(R.id.navigation_cx_more))?.isChecked = true\n",
            "                    (navView.menu.findItem(R.id."+item_id+") ?: navView.menu.findItem(R.id."+fallback+"))?.isChecked = true\n")
# Profile is a menu item: it opens the profile picker (the rail's own profile button is hidden).
patch(p,"""    private fun onNavDestinationSelected(item: MenuItem, navController: NavController): Boolean {
""","""    private fun onNavDestinationSelected(item: MenuItem, navController: NavController): Boolean {
        if (item.itemId == R.id.navigation_cx_profile) {
            showAccountSelectLinear()
            return false
        }
""")
patch(p,"""                        navProfileRoot.isVisible = true
                    } else {""","""                        navProfileRoot.isGone = true // CloudXtream: Profile is a menu item
                    } else {""")
patch(p,"""    /** Phone bar "More" (V5.0.24): Library, Downloads and Settings. */
    private fun showCxMore(navController: NavController) {
        val anchor = binding?.navView?.findViewById<View>(R.id.navigation_cx_more) ?: binding?.navView ?: return
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        popup.menu.add(0, R.id.navigation_library, 0, getString(R.string.library))
        popup.menu.add(0, R.id.navigation_downloads, 1, getString(R.string.title_downloads))
        popup.menu.add(0, R.id.navigation_settings, 2, getString(R.string.title_settings))
        popup.setOnMenuItemClickListener { lastNavTime = 0L; onNavDestinationSelected(it, navController); true }
        popup.show()
    }
""","""    /** "More" (V5.0.24 phone bar, V5.0.29 also the side menu): Library, Downloads and Settings. */
    private fun showCxMore(navController: NavController) {
        val rail = binding?.navRailView?.takeIf { it.isVisible && it.width > 0 }
        val anchor = rail?.findViewById<View>(R.id.navigation_cx_more)
            ?: binding?.navView?.findViewById<View>(R.id.navigation_cx_more) ?: rail ?: binding?.navView ?: return
        val entries = listOf(
            com.lagradost.cloudstream3.ui.CxTheme.MoreEntry(R.id.navigation_library, R.drawable.cx_o_library, getString(R.string.library)),
            com.lagradost.cloudstream3.ui.CxTheme.MoreEntry(R.id.navigation_downloads, R.drawable.cx_o_download, getString(R.string.title_downloads)),
            com.lagradost.cloudstream3.ui.CxTheme.MoreEntry(R.id.navigation_settings, R.drawable.cx_o_settings, getString(R.string.title_settings)),
        )
        com.lagradost.cloudstream3.ui.CxTheme.showMore(this, anchor, rail != null, entries) { id ->
            lastNavTime = 0L
            val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
            onNavDestinationSelected(popup.menu.add(0, id, 0, ""), navController)
        }
    }
""")
patch(p,"""                    R.id.navigation_library,
                    R.id.navigation_settings,
                )) {
                    fromView.findViewById<View?>(focusView)?.nextFocusRightId = targetView""","""                    R.id.navigation_library,
                    R.id.navigation_settings,
                    R.id.navigation_cx_more,
                    R.id.navigation_cx_profile,
                )) {
                    fromView.findViewById<View?>(focusView)?.nextFocusRightId = targetView""")
patch(p,"""            rail.findViewById<View?>(R.id.navigation_settings)?.nextFocusDownId =""",
        """            (rail.findViewById<View?>(R.id.navigation_cx_profile) ?: rail.findViewById<View?>(R.id.navigation_settings))?.nextFocusDownId =""")
patch(p,"""                R.id.navigation_downloads,
                R.id.navigation_settings
            )) {""","""                R.id.navigation_downloads,
                R.id.navigation_settings,
                R.id.navigation_cx_more,
                R.id.navigation_cx_profile
            )) {""")
patch(p,"""        val rail = binding?.navRailView
        if (rail != null) {
            com.lagradost.cloudstream3.ui.CxScreen.fitRail(rail)""","""        com.lagradost.cloudstream3.ui.CxTheme.apply(this, binding?.navRailView, binding?.navView)
        val rail = binding?.navRailView
        if (rail != null) {
            com.lagradost.cloudstream3.ui.CxScreen.fitRail(rail)""")

p=src+"ui/home/HomeFragment.kt"
patch(p,"""            R.id.navigation_library,
            R.id.navigation_settings,
        )) {
            rail.findViewById<View>(focusView)?.nextFocusRightId = target""","""            R.id.navigation_library,
            R.id.navigation_settings,
            R.id.navigation_live,
            R.id.navigation_radio,
            R.id.navigation_cx_more,
            R.id.navigation_cx_profile,
        )) {
            rail.findViewById<View>(focusView)?.nextFocusRightId = target""")

# Fixed top bar on the Movie home (logo, search, library, downloads, tabs, source); upstream's
# floating source button and TV button row are replaced by it.
patch(p,"""            homeApiFab.isVisible = isLayout(PHONE)""","""            homeApiFab.isVisible = false""")
patch(p,"""            homeMasterRecycler.doOnLayout { updateTvRailFocus() }
""","""            com.lagradost.cloudstream3.ui.home.CxHomeBar.attach(this@HomeFragment, homeRoot, homeMasterRecycler, homeLoading, homeApiHolder, homeChangeApi, homeViewModel.apiName, homeViewModel::cxRefreshIfStale)
            homeMasterRecycler.doOnLayout { updateTvRailFocus() }
""")
patch(p,"""                            scrollParent.isVisible = true
                            scrollParent.translationY = rect[1].toFloat() - 60.toPx
""","""                            scrollParent.isVisible = false
""")

# Featured titles: a smaller website-style slider instead of the big banner.
p=src+"ui/home/HomeParentItemAdapterPreview.kt"
patch(p,"""                    //previewHeader.isVisible = false
                }
            }
        }
""","""                    //previewHeader.isVisible = false
                }
            }
            com.lagradost.cloudstream3.ui.home.CxHero.bind(itemView, binding is FragmentHomeHeadTvBinding, preview, viewModel)
        }
""")

# Home loading: the extension's name and how far it is (each section counts).
p=src+"ui/APIRepository.kt"
patch(p,"""                } ?: run {
                    if (api.sequentialMainPage) {""","""                } ?: run {
                    com.lagradost.cloudstream3.ui.home.CxHomeProgress.start(api.name, api.mainPage.size)
                    if (api.sequentialMainPage) {""")
patch(p,"""                            first = false

                            api.getMainPage(
                                page,
                                MainPageRequest(data.name, data.data, data.horizontalImages)
                            )""","""                            first = false

                            try {
                                api.getMainPage(
                                    page,
                                    MainPageRequest(data.name, data.data, data.horizontalImages)
                                )
                            } finally {
                                com.lagradost.cloudstream3.ui.home.CxHomeProgress.step(api.name)
                            }""")
patch(p,"""                                async {
                                    api.getMainPage(
                                        page,
                                        MainPageRequest(data.name, data.data, data.horizontalImages)
                                    )
                                }""","""                                async {
                                    try {
                                        api.getMainPage(
                                            page,
                                            MainPageRequest(data.name, data.data, data.horizontalImages)
                                        )
                                    } finally {
                                        com.lagradost.cloudstream3.ui.home.CxHomeProgress.step(api.name)
                                    }
                                }""")

# Start-up: the CloudXtream logo instead of the cloud (Android 11 and older, TV boxes), on the
# app's dark background; MainActivity then shows a loading bar if start-up takes a while.
if 'ic_launcher_foreground' not in read(res+"drawable/splash_background.xml"): sys.exit("FAIL: V5.0.29 unexpected splash_background.xml")
files[res+"drawable/splash_background.xml"]='''<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item>
        <color android:color="#FF050C15"/>
    </item>
    <item android:width="180dp" android:height="180dp" android:gravity="center" android:drawable="@drawable/leque_launcher_foreground">
    </item>
</layer-list>
'''
# The phone header lets the background picture through.
patch(res+"layout/fragment_home_head.xml",'''    android:background="?attr/primaryBlackBackground"
    android:orientation="vertical">''','''    android:background="@android:color/transparent"
    android:orientation="vertical">''')

p=src+"ui/settings/SettingsUIScreen.kt"
patch(p,"""import com.mihon.presentation.settings.SearchableSettings
""","""import com.mihon.presentation.settings.SearchableSettings
import com.mihon.presentation.settings.collectAsState
""")
patch(p,"""    override fun getPreferences(): List<Preference> {
        val settings = rememberAppSettings()
""","""    override fun getPreferences(): List<Preference> {
        val settings = rememberAppSettings()
        val cxContext = androidx.compose.ui.platform.LocalContext.current
        val cxScreen = com.lagradost.cloudstream3.ui.CxScreen
        val cxMs = cxScreen.malay(cxContext)
        val cxDisplay = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(cxScreen.displayName(cxContext)) }
        val cxFont = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(cxScreen.fontName(cxContext)) }
        val cxNature = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.lagradost.cloudstream3.ui.CxTheme.enabled(cxContext)) }
""")
patch(p,"""                        onValueChanged = { newValue ->
                            settings.ui.layout.set(newValue) // We need to set before we recreate
                            safe {
                                activity?.updateTv()
                                activity?.recreate()
                            }
                            return@ListPreference false
                        }),""","""                        onValueChanged = { newValue ->
                            settings.ui.layout.set(newValue) // We need to set before we recreate
                            safe {
                                activity?.updateTv()
                                activity?.recreate()
                            }
                            return@ListPreference false
                        }),
                    // Zoom of the whole interface and of the text, inside the screen's edges.
                    Preference.PreferenceItem.TextPreference(
                        title = if (cxMs) "Saiz paparan (zoom)" else "Display size (zoom)",
                        subtitle = cxDisplay.value,
                        icon = painterResource(R.drawable.baseline_grid_view_24),
                        onClick = { activity?.let { a -> cxScreen.chooseDisplay(a) { cxDisplay.value = cxScreen.displayName(a) } } },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = if (cxMs) "Saiz tulisan" else "Text size",
                        subtitle = cxFont.value,
                        icon = painterResource(R.drawable.title_24px),
                        onClick = { activity?.let { a -> cxScreen.chooseFont(a) { cxFont.value = cxScreen.fontName(a) } } },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = if (cxMs) "Tema alam semula jadi" else "Nature theme",
                        subtitle = if (cxNature.value) (if (cxMs) "Hidup: latar pemandangan, butang pil berwarna" else "On: landscape background, coloured pill buttons")
                            else (if (cxMs) "Mati: latar gelap biasa" else "Off: plain dark background"),
                        icon = painterResource(R.drawable.baseline_grid_view_24),
                        onClick = {
                            val on = !cxNature.value
                            com.lagradost.cloudstream3.ui.CxTheme.setEnabled(cxContext, on)
                            cxNature.value = on
                            activity?.recreate()
                        },
                    ),""")
patch(p,"""                    Preference.PreferenceItem.SliderPreference(
                        preference = settings.ui.posterSize,
                        title = stringResource(R.string.poster_size_settings),
                        subtitle = stringResource(R.string.poster_size_settings_des),
                        valueRange = 0..15,
                        icon = painterResource(R.drawable.baseline_grid_view_24),
                        onValueChanged = { newValue ->
                            HomeChildItemAdapter.sharedPool.clear()
                            ParentItemAdapter.sharedPool.clear()
                            SearchAdapter.sharedPool.clear()
                            activity?.let { HomeChildItemAdapter.updatePosterSize(it, newValue) }
                            settings.ui.posterSize.set(newValue)
                            return@SliderPreference false
                        }),""","""                    // Poster size: four simple choices (Small shows more posters per row).
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(R.string.poster_size_settings),
                        subtitle = cxScreen.posterNames(cxMs)[cxScreen.posterIndex(settings.ui.posterSize.collectAsState().value)],
                        icon = painterResource(R.drawable.baseline_grid_view_24),
                        onClick = {
                            activity?.let { a ->
                                cxScreen.choose(a, a.getString(R.string.poster_size_settings), cxScreen.posterNames(cxMs), cxScreen.posterIndex(settings.ui.posterSize.get())) { i ->
                                    val value = cxScreen.POSTER_STEPS[i]
                                    HomeChildItemAdapter.sharedPool.clear()
                                    ParentItemAdapter.sharedPool.clear()
                                    SearchAdapter.sharedPool.clear()
                                    HomeChildItemAdapter.updatePosterSize(a, value)
                                    settings.ui.posterSize.set(value)
                                }
                            }
                        },
                    ),""")

for path,source in files.items():
    target=ROOT/path
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_text(source,encoding="utf8")
for path,source in binaries.items():
    target=ROOT/path
    target.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(source,target)
print("PASS: V5.0.29",len(files)+len(binaries),"files")
