package com.ios18.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var layoutPrefs: SharedPreferences

    private lateinit var homePager: ViewPager2
    private lateinit var pagerAdapter: HomePagerAdapter
    private lateinit var dockArea: View
    private lateinit var dockRecycler: RecyclerView
    private lateinit var dockAdapter: AppAdapter
    private lateinit var pageDots: LinearLayout
    private lateinit var searchBarHolder: View
    private lateinit var searchPillRow: View
    private lateinit var searchPill: TextView
    private lateinit var btnQuickAdd: TextView
    private lateinit var spotlight: SpotlightOverlay
    private lateinit var editSheets: HomeEditSheets
    private lateinit var settingsOverlay: SettingsAndWallpaperOverlay
    private lateinit var gridSettingsOverlay: GridSettingsOverlay
    private lateinit var searchPillOverlay: SearchPillSettingsOverlay
    private lateinit var contextMenu: ContextMenuOverlay

    private lateinit var topEditBar: View
    private lateinit var btnCancel: TextView
    private lateinit var btnEye: ImageView
    private lateinit var btnDone: TextView
    private lateinit var editDockBar: View

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()
    private var currentHomePages: List<List<AppModel>> = emptyList()
    private var editMode = false
    private var pendingReload = false

    private var touchStartX = 0f
    private var touchStartY = 0f
    private var swipeHandled = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val showPillRunnable = Runnable { setPillMode(true) }
    private val iosSpringInterpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)

    private var libMode = 0
    private var libShowSuggest = true
    private var libShowNew = true
    private var libQuery = ""
    private var libSearch: EditText? = null
    private var libCancel: View? = null
    private var libToggle: View? = null
    private var libRecycler: RecyclerView? = null
    private var folderOverlay: View? = null
    private var folderPanelView: View? = null

    private val libraryAdapter: LibraryAdapter by lazy {
        LibraryAdapter(
            prefs = prefs,
            onAppClick = { app, anchor -> launchApp(app, anchor) },
            onAppLongClick = { app, anchor -> contextMenu.showLibraryMenu(app, anchor) },
            onFolderOpen = { title, apps -> showLibraryFolderPopup(title, apps) }
        )
    }

    private val categoryOrder = listOf(
        "Communication", "Social", "Media", "Tools", "Productivity", "Games", "Other"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = LauncherPrefs(this)
        layoutPrefs = getSharedPreferences("home_layout", Context.MODE_PRIVATE)
        libMode = layoutPrefs.getInt("lib_mode", 0)
        libShowSuggest = layoutPrefs.getBoolean("lib_suggest", true)
        libShowNew = layoutPrefs.getBoolean("lib_new", true)

        hideSystemBarsKeepCustomStatusBar()
        initViews()
        applyWallpaperBackground()
        loadInstalledApps()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    contextMenu.isShowing -> contextMenu.dismiss()
                    folderOverlay != null -> closeLibraryFolderPopup()
                    gridSettingsOverlay.isShowing -> gridSettingsOverlay.dismiss()
                    searchPillOverlay.isShowing -> searchPillOverlay.dismiss()
                    settingsOverlay.isShowing -> settingsOverlay.dismiss()
                    editSheets.isShowing -> editSheets.dismiss()
                    spotlight.isShowing -> spotlight.hide()
                    editMode -> setEditMode(false)
                    libQuery.isNotEmpty() -> libSearch?.setText("")
                    homePager.currentItem != 0 -> homePager.setCurrentItem(0, true)
                }
            }
        })
    }

    private fun hideSystemBarsKeepCustomStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBarsKeepCustomStatusBar()
        pagerAdapter.refresh()
        refreshLibrary()
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // ---------- Helper animasi sentuh ala iOS 18 ----------

    private fun attachSpringPress(target: View, pressedScale: Float = 0.91f) {
        target.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(105)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240)
                        .setInterpolator(OvershootInterpolator(1.35f))
                        .start()
                }
            }
            false
        }
    }

    // ---------- Wallpaper background ----------

    private fun applyWallpaperBackground() {
        val rootView = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) ?: return
        when (prefs.wallpaperPreset) {
            1 -> rootView.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#38BDF8"))
            )
            2 -> rootView.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#EC4899"))
            )
            3 -> rootView.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#090D16"), Color.parseColor("#312E81"))
            )
            4 -> rootView.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#065F46"), Color.parseColor("#0284C7"))
            )
            else -> rootView.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    // ---------- Swipe turun buka pencarian ----------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::spotlight.isInitialized && !spotlight.isShowing && !editMode &&
            (!::editSheets.isInitialized || !editSheets.isShowing) &&
            (!::settingsOverlay.isInitialized || !settingsOverlay.isShowing) &&
            (!::gridSettingsOverlay.isInitialized || !gridSettingsOverlay.isShowing) &&
            (!::searchPillOverlay.isInitialized || !searchPillOverlay.isShowing) &&
            (!::contextMenu.isInitialized || !contextMenu.isShowing) &&
            folderOverlay == null
        ) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = ev.x
                    touchStartY = ev.y
                    swipeHandled = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val onHomePage = homePager.currentItem < pagerAdapter.itemCount - 1
                    if (!swipeHandled && onHomePage) {
                        val dy = ev.y - touchStartY
                        val dx = ev.x - touchStartX
                        val density = resources.displayMetrics.density
                        if (dy > 90 * density && abs(dy) > abs(dx) * 1.5f) {
                            swipeHandled = true
                            spotlight.show()
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Pil "Search" + tombol (+) & styling Edit Mode ----------

    private fun glassPill(fillHex: String, radiusDp: Float, strokeHex: String = "#4DFFFFFF"): GradientDrawable {
        val d = resources.displayMetrics.density
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
            cornerRadius = radiusDp * d
        }
    }

    private fun glassCircle(fillHex: String = "#3DFFFFFF"): GradientDrawable {
        val d = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(fillHex))
            setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#59FFFFFF"))
        }
    }

    private fun setupSearchPill() {
        val density = resources.displayMetrics.density
        searchPill.background = glassPill("#42FFFFFF", 20f)
        btnQuickAdd.background = glassCircle("#42FFFFFF")

        val icon = ContextCompat.getDrawable(this, android.R.drawable.ic_menu_search)?.mutate()
        icon?.let {
            it.setTint(Color.WHITE)
            val s = (15 * density).toInt()
            it.setBounds(0, 0, s, s)
            searchPill.setCompoundDrawablesRelative(it, null, null, null)
        }
        attachSpringPress(searchPill, 0.92f)
        attachSpringPress(btnQuickAdd, 0.88f)

        searchPill.setOnClickListener { spotlight.show() }
        btnQuickAdd.setOnClickListener { setEditMode(true) }

        applySearchPillLayout()

        searchPillRow.alpha = 1f
        searchPillRow.scaleX = 1f
        searchPillRow.scaleY = 1f
        pageDots.alpha = 0f
        pageDots.scaleX = 0.9f
        pageDots.scaleY = 0.9f
    }

    private fun applySearchPillLayout() {
        val d = resources.displayMetrics.density
        val hPx = (prefs.searchPillHeightDp * d).toInt()
        val wPx = (86 * d * (prefs.searchPillWidthScale / 100f)).toInt()

        searchPill.layoutParams = (searchPill.layoutParams as LinearLayout.LayoutParams).apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT
            height = hPx
        }
        searchPill.minWidth = wPx
        searchPill.textSize = when {
            prefs.searchPillHeightDp >= 34 -> 14f
            prefs.searchPillHeightDp <= 24 -> 11f
            else -> 13f
        }
        searchPill.text = if (prefs.appLanguage == "en") "Search" else "Cari"

        btnQuickAdd.layoutParams = (btnQuickAdd.layoutParams as LinearLayout.LayoutParams).apply {
            width = hPx
            height = hPx
        }

        searchBarHolder.layoutParams = (searchBarHolder.layoutParams as LinearLayout.LayoutParams).apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            bottomMargin = (prefs.searchPillHeightOffset * d).toInt()
        }
    }

    private fun setupEditChrome() {
        btnCancel.background = glassPill("#42FFFFFF", 17f)
        btnEye.background = glassCircle("#42FFFFFF")
        btnDone.background = glassPill("#FF0A84FF", 17f, "#66FFFFFF")

        findViewById<View>(R.id.iconEditWallpaper).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditHome).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditWidget).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditSettings).background = glassCircle("#42FFFFFF")

        attachSpringPress(btnCancel, 0.91f)
        attachSpringPress(btnEye, 0.88f)
        attachSpringPress(btnDone, 0.91f)

        val btnWall = findViewById<View>(R.id.editBtnWallpaper)
        val btnHome = findViewById<View>(R.id.editBtnHome)
        val btnWidget = findViewById<View>(R.id.editBtnWidget)
        val btnSettings = findViewById<View>(R.id.editBtnSettings)

        attachSpringPress(btnWall, 0.90f)
        attachSpringPress(btnHome, 0.90f)
        attachSpringPress(btnWidget, 0.90f)
        attachSpringPress(btnSettings, 0.90f)

        btnCancel.setOnClickListener { setEditMode(false) }
        btnDone.setOnClickListener { setEditMode(false) }
        btnEye.setOnClickListener {
            prefs.hideLabels = !prefs.hideLabels
            pagerAdapter.refresh()
            Toast.makeText(
                this,
                if (prefs.hideLabels) "Label aplikasi disembunyikan" else "Label aplikasi ditampilkan",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnWall.setOnClickListener {
            editSheets.dismiss()
            settingsOverlay.showWallpaperCarousel()
        }
        btnHome.setOnClickListener {
            settingsOverlay.dismiss()
            editSheets.showHomeFloatingMenu()
        }
        btnWidget.setOnClickListener {
            settingsOverlay.dismiss()
            editSheets.showWidgetBottomSheet()
        }
        btnSettings.setOnClickListener {
            editSheets.dismiss()
            settingsOverlay.showSettings()
        }
    }

    private fun setPillMode(pill: Boolean) {
        searchPillRow.animate().cancel()
        pageDots.animate().cancel()

        searchPillRow.animate()
            .alpha(if (pill) 1f else 0f)
            .scaleX(if (pill) 1f else 0.88f)
            .scaleY(if (pill) 1f else 0.88f)
            .setDuration(240)
            .setInterpolator(iosSpringInterpolator)
            .start()

        pageDots.animate()
            .alpha(if (pill) 0f else 1f)
            .scaleX(if (pill) 0.88f else 1f)
            .scaleY(if (pill) 0.88f else 1f)
            .setDuration(240)
            .setInterpolator(iosSpringInterpolator)
            .start()

        searchPill.isClickable = pill
        btnQuickAdd.isClickable = pill
        searchPill.isEnabled = pill
        btnQuickAdd.isEnabled = pill
    }

    private fun hasActiveWidget(): Boolean =
        prefs.showWeatherWidget || prefs.showBatteryWidget ||
            prefs.showClockWidget || prefs.showCalendarWidget ||
            prefs.showToolsWidget || prefs.showMusicWidget

    private fun currentHomeApps(): List<AppModel> {
        val hidden = hiddenSet()
        val dockPkgs = dockApps.map { it.packageName }.toSet()
        val rawHomeApps = allApps.filter { it.packageName !in hidden && it.packageName !in dockPkgs }
        val savedOrder = prefs.loadHomeOrder()
        val orderIdx = savedOrder.withIndex().associate { it.value to it.index }
        return rawHomeApps.sortedWith(
            compareBy({ orderIdx[it.packageName] ?: Int.MAX_VALUE }, { it.label.lowercase() })
        )
    }

    private fun initViews() {
        homePager = findViewById(R.id.homePager)
        dockArea = findViewById(R.id.dockArea)
        dockRecycler = findViewById(R.id.dockRecycler)
        pageDots = findViewById(R.id.pageDots)
        searchBarHolder = findViewById(R.id.searchBarHolder)
        searchPillRow = findViewById(R.id.searchPillRow)
        searchPill = findViewById(R.id.searchPill)
        btnQuickAdd = findViewById(R.id.btnQuickAdd)

        topEditBar = findViewById(R.id.topEditBar)
        btnCancel = findViewById(R.id.btnCancel)
        btnEye = findViewById(R.id.btnEye)
        btnDone = findViewById(R.id.btnDone)
        editDockBar = findViewById(R.id.editDockBar)

        gridSettingsOverlay = GridSettingsOverlay(
            activity = this,
            prefs = prefs,
            blurTargets = listOf(homePager, dockArea),
            homeApps = { currentHomeApps() },
            dockApps = { dockApps },
            hasWidget = { hasActiveWidget() },
            onApplied = { rebuildHome() }
        )

        searchPillOverlay = SearchPillSettingsOverlay(
            activity = this,
            prefs = prefs,
            blurTargets = listOf(homePager, dockArea),
            dockApps = { dockApps },
            onApplied = {
                applySearchPillLayout()
                rebuildHome()
            }
        )

        contextMenu = ContextMenuOverlay(
            activity = this,
            prefs = prefs,
            blurTargets = listOf(homePager, dockArea),
            onEditHomeScreen = { setEditMode(true) },
            onAppInfo = { app -> openAppInfo(app) },
            onToggleDock = { app -> toggleAppInDock(app) },
            onSetIconSize = { app, sizeType ->
                prefs.setIconSizeType(app.packageName, sizeType)
                rebuildHome()
            },
            onRemoveFromHome = { app -> hideFromHome(app) },
            onDeleteApp = { app -> uninstallApp(app) },
            onAddToHome = { app -> addAppToHome(app) }
        )

        editSheets = HomeEditSheets(
            activity = this,
            prefs = prefs,
            allApps = { allApps },
            hiddenPackages = { hiddenSet() },
            onToggleAppHidden = { pkg, hide ->
                val set = hiddenSet()
                if (hide) set.add(pkg) else set.remove(pkg)
                layoutPrefs.edit().putStringSet("hidden", set).apply()
                rebuildHome()
            },
            onRebuildHome = { rebuildHome() },
            onRefreshAppearance = {
                pagerAdapter.refresh()
                dockAdapter.notifyDataSetChanged()
                refreshLibrary()
            },
            onOpenGridSettings = { gridSettingsOverlay.show() },
            onOpenSearchPillSettings = { searchPillOverlay.show() }
        )

        settingsOverlay = SettingsAndWallpaperOverlay(
            activity = this,
            prefs = prefs,
            getLibMode = { libMode },
            getLibSuggest = { libShowSuggest },
            getLibNew = { libShowNew },
            onToggleLibMode = {
                libMode = if (libMode == 0) 1 else 0
                saveLibPrefs()
                refreshLibrary()
            },
            onToggleLibSuggest = {
                libShowSuggest = !libShowSuggest
                saveLibPrefs()
                refreshLibrary()
            },
            onToggleLibNew = {
                libShowNew = !libShowNew
                saveLibPrefs()
                refreshLibrary()
            },
            onResetHiddenApps = {
                layoutPrefs.edit().remove("hidden").apply()
                rebuildHome()
            },
            onOpenHomeMenu = { editSheets.showHomeFloatingMenu() },
            onOpenWidgets = { editSheets.showWidgetBottomSheet() },
            onOpenGridSettings = { gridSettingsOverlay.show() },
            onOpenSearchPillSettings = { searchPillOverlay.show() },
            onOpenSystemWallpaper = {
                prefs.wallpaperPreset = 0
                applyWallpaperBackground()
                startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
            },
            onApplyWallpaper = { applyWallpaperBackground() },
            onRefreshAll = {
                applySearchPillLayout()
                rebuildHome()
                dockAdapter.notifyDataSetChanged()
                refreshLibrary()
            }
        )

        pagerAdapter = HomePagerAdapter(
            pages = listOf(emptyList()),
            prefs = prefs,
            spanCount = { if (isLandscape()) 6 else prefs.gridColumns },
            onAppClick = { app, anchor -> if (!editMode) launchApp(app, anchor) },
            onAppLongClick = { app, anchor ->
                if (!editMode) contextMenu.showHomeMenu(app, anchor, isInDock = false)
            },
            onRemoveClick = { app -> contextMenu.showIosRemoveDialog(app) },
            onBackgroundLongClick = { setEditMode(true) },
            onWidgetAction = { action -> handleWidgetAction(action) },
            onPageReordered = { pageIndex, reorderedApps ->
                savePageOrder(pageIndex, reorderedApps)
            },
            bindLibrary = { view -> bindLibraryPage(view) }
        )
        homePager.adapter = pagerAdapter
        homePager.offscreenPageLimit = 2

        // Efek depth & scale halus ala swipe halaman iOS 18
        homePager.setPageTransformer { page, position ->
            val clamped = position.coerceIn(-1f, 1f)
            val p = abs(clamped)
            val scale = 1f - 0.055f * p
            page.scaleX = scale
            page.scaleY = scale
            page.alpha = 1f - 0.32f * p
            page.translationX = -clamped * page.width * 0.05f
        }

        homePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                buildDots(pagerAdapter.itemCount, position)
                if (position != pagerAdapter.itemCount - 1) {
                    libSearch?.let {
                        it.clearFocus()
                        hideKeyboard(it)
                    }
                }
            }

            override fun onPageScrollStateChanged(state: Int) {
                uiHandler.removeCallbacks(showPillRunnable)
                if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    uiHandler.postDelayed(showPillRunnable, 1200)
                } else {
                    setPillMode(false)
                }
            }

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                if (editMode) return
                val last = pagerAdapter.itemCount - 1
                val p = when {
                    last <= 0 -> 0f
                    position >= last -> 1f
                    position == last - 1 -> positionOffset
                    else -> 0f
                }
                applyDockProgress(p)
            }
        })

        dockAdapter = AppAdapter(
            apps = dockApps,
            prefs = prefs,
            onAppClick = { app, anchor -> if (!editMode) launchApp(app, anchor) },
            onAppLongClick = { app, anchor ->
                if (!editMode) contextMenu.showHomeMenu(app, anchor, isInDock = true)
            },
            showLabels = false
        )
        dockRecycler.layoutManager = GridLayoutManager(this, 4)
        dockRecycler.adapter = dockAdapter

        findViewById<View>(R.id.homeBar).setOnClickListener {
            if (editMode) setEditMode(false)
        }

        spotlight = SpotlightOverlay(
            activity = this,
            prefs = prefs,
            blurTargets = listOf(homePager, dockArea),
            allApps = { allApps },
            suggestions = { recentAppsHistory },
            onLaunch = { app, anchor -> launchApp(app, anchor) }
        )

        setupSearchPill()
        setupEditChrome()
    }

    // ---------- Dock & Urutan Home ----------

    private fun toggleAppInDock(app: AppModel) {
        val existingIdx = dockApps.indexOfFirst { it.packageName == app.packageName }
        if (existingIdx >= 0) {
            if (dockApps.size <= 1) {
                Toast.makeText(this, "Minimal 1 ikon di Dock", Toast.LENGTH_SHORT).show()
                return
            }
            dockApps.removeAt(existingIdx)
        } else {
            if (dockApps.size >= 4) {
                dockApps.removeAt(dockApps.lastIndex)
            }
            dockApps.add(app)
            val hidden = hiddenSet()
            if (hidden.remove(app.packageName)) {
                layoutPrefs.edit().putStringSet("hidden", hidden).apply()
            }
        }
        prefs.saveDockPackages(dockApps.map { it.packageName })
        rebuildHome()
    }

    private fun addAppToHome(app: AppModel) {
        val hidden = hiddenSet()
        hidden.remove(app.packageName)
        layoutPrefs.edit().putStringSet("hidden", hidden).apply()

        val dockIdx = dockApps.indexOfFirst { it.packageName == app.packageName }
        if (dockIdx >= 0 && dockApps.size > 1) {
            dockApps.removeAt(dockIdx)
            prefs.saveDockPackages(dockApps.map { it.packageName })
        }

        val order = prefs.loadHomeOrder().toMutableList()
        if (app.packageName !in order) {
            order.add(app.packageName)
            prefs.saveHomeOrder(order)
        }
        rebuildHome()
    }

    private fun savePageOrder(pageIndex: Int, reorderedPageApps: List<AppModel>) {
        if (pageIndex < 0 || pageIndex >= currentHomePages.size - 1) return
        val newAllHome = mutableListOf<AppModel>()
        for (i in 0 until currentHomePages.size - 1) {
            if (i == pageIndex) newAllHome.addAll(reorderedPageApps)
            else newAllHome.addAll(currentHomePages[i])
        }
        prefs.saveHomeOrder(newAllHome.map { it.packageName })
        val updatedPages = currentHomePages.toMutableList()
        updatedPages[pageIndex] = reorderedPageApps
        currentHomePages = updatedPages
    }

    // ---------- Widget actions ----------

    private fun handleWidgetAction(action: String) {
        val parts = action.split(":")
        if (parts.size != 2) return
        val cmd = parts[0]
        val key = parts[1]

        when (cmd) {
            "remove" -> {
                when (key) {
                    "weather" -> prefs.showWeatherWidget = false
                    "battery" -> prefs.showBatteryWidget = false
                    "clock" -> prefs.showClockWidget = false
                    "calendar" -> prefs.showCalendarWidget = false
                    "tools" -> prefs.showToolsWidget = false
                    "music" -> prefs.showMusicWidget = false
                }
                rebuildHome()
            }
            "prev", "next" -> {
                val delta = if (cmd == "next") 1 else 2
                when (key) {
                    "weather" -> prefs.weatherStyle = (prefs.weatherStyle + delta) % 3
                    "battery" -> prefs.batteryStyle = (prefs.batteryStyle + delta) % 3
                    "clock" -> prefs.clockStyle = (prefs.clockStyle + delta) % 3
                    "calendar" -> prefs.calendarStyle = (prefs.calendarStyle + delta) % 3
                    "tools" -> prefs.toolsStyle = (prefs.toolsStyle + delta) % 3
                    "music" -> prefs.musicStyle = (prefs.musicStyle + delta) % 3
                }
                pagerAdapter.refresh()
            }
            "open" -> {
                val msg = when (key) {
                    "weather" -> "Widget Weather aktif"
                    "battery" -> "Status baterai perangkat real-time"
                    "clock" -> "Widget Jam aktif"
                    "calendar" -> "Widget Kalender aktif"
                    "tools" -> "Widget Info RAM aktif"
                    else -> "Tidak ada pemutar musik bawaan ditemukan"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun uninstallApp(app: AppModel) {
        try {
            pendingReload = true
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
        } catch (e: Exception) {
            pendingReload = false
            Toast.makeText(this, "Tidak bisa menghapus aplikasi ini", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(app: AppModel) {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${app.packageName}")
                )
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Info aplikasi tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- App Library ----------

    private fun bindLibraryPage(root: View) {
        val rv = root.findViewById<RecyclerView>(R.id.libRecycler)
        val search = root.findViewById<EditText>(R.id.libSearch)
        val cancel = root.findViewById<View>(R.id.libCancel)
        val toggle = root.findViewById<View>(R.id.libToggle)

        libRecycler = rv
        libSearch = search
        libCancel = cancel
        libToggle = toggle
        toggle.background = glassCircle("#3DFFFFFF")
        attachSpringPress(toggle, 0.88f)

        if (rv.adapter == null) {
            rv.layoutManager = GridLayoutManager(this, 2)
            rv.adapter = libraryAdapter

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    libQuery = s?.toString() ?: ""
                    cancel.visibility =
                        if (libQuery.isNotEmpty() || search.hasFocus()) View.VISIBLE else View.GONE
                    refreshLibrary()
                }
            })

            search.setOnFocusChangeListener { _, hasFocus ->
                cancel.visibility =
                    if (hasFocus || libQuery.isNotEmpty()) View.VISIBLE else View.GONE
            }

            search.setOnEditorActionListener { v, _, _ ->
                hideKeyboard(v)
                true
            }

            cancel.setOnClickListener {
                search.setText("")
                search.clearFocus()
                hideKeyboard(search)
                cancel.visibility = View.GONE
            }

            toggle.setOnClickListener {
                settingsOverlay.showSettings()
            }
        }

        refreshLibrary()
    }

    private fun refreshLibrary() {
        val rv = libRecycler
        val q = libQuery.trim().lowercase()
        if (q.isNotEmpty()) {
            val cols = if (isLandscape()) 6 else 4
            (rv?.layoutManager as? GridLayoutManager)?.spanCount = cols
            val result = allApps.filter { it.label.lowercase().contains(q) }
            libraryAdapter.submit(result.map { LibItem.Entry(it) })
            return
        }

        if (libMode == 1) {
            val cols = if (isLandscape()) 6 else 4
            (rv?.layoutManager as? GridLayoutManager)?.spanCount = cols
            libraryAdapter.submit(allApps.map { LibItem.Entry(it) })
            return
        }

        val cols = if (isLandscape()) 3 else 2
        (rv?.layoutManager as? GridLayoutManager)?.spanCount = cols

        val out = mutableListOf<LibItem>()
        if (libShowSuggest) {
            val suggest = recentAppsHistory.ifEmpty { allApps.take(4) }.take(8)
            if (suggest.isNotEmpty()) out.add(LibItem.FolderCard("Suggestions", suggest))
        }
        if (libShowNew) {
            val newest = allApps.filter { it.installTime > 0 }
                .sortedByDescending { it.installTime }
                .take(8)
            if (newest.isNotEmpty()) out.add(LibItem.FolderCard("Recently Added", newest))
        }

        val groups = allApps.groupBy { categoryOf(it) }
        for (name in categoryOrder) {
            val list = groups[name] ?: continue
            if (list.isEmpty()) continue
            out.add(LibItem.FolderCard(name, list))
        }
        libraryAdapter.submit(out)
    }

    private fun showLibraryFolderPopup(title: String, apps: List<AppModel>) {
        closeLibraryFolderPopup()
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val host = findViewById<ViewGroup>(android.R.id.content)
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#80000000"))
            alpha = 0f
            isClickable = true
            setOnClickListener { closeLibraryFolderPopup() }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassPill("#CC262E3D", 28f, "#4DFFFFFF")
            setPadding(px(16), px(18), px(16), px(18))
            isClickable = true
            scaleX = 0.84f
            scaleY = 0.84f
            alpha = 0f
        }
        panel.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, px(12))
        })

        val rv = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, if (isLandscape()) 6 else 4)
            adapter = AppAdapter(
                apps = apps,
                prefs = prefs,
                onAppClick = { app, anchor ->
                    closeLibraryFolderPopup()
                    launchApp(app, anchor)
                },
                onAppLongClick = { app, anchor ->
                    closeLibraryFolderPopup()
                    contextMenu.showLibraryMenu(app, anchor)
                },
                showLabels = true
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(360)
            )
        }
        panel.addView(rv)

        overlay.addView(
            panel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER
                marginStart = px(18)
                marginEnd = px(18)
            }
        )

        host.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        folderOverlay = overlay
        folderPanelView = panel

        overlay.animate().alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        panel.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(290)
            .setInterpolator(OvershootInterpolator(1.18f))
            .start()
    }

    private fun closeLibraryFolderPopup() {
        val v = folderOverlay ?: return
        val p = folderPanelView
        folderOverlay = null
        folderPanelView = null
        p?.animate()?.cancel()
        p?.animate()
            ?.scaleX(0.88f)
            ?.scaleY(0.88f)
            ?.alpha(0f)
            ?.setDuration(180)
            ?.setInterpolator(iosSpringInterpolator)
            ?.start()
        v.animate().cancel()
        v.animate()
            .alpha(0f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { (v.parent as? ViewGroup)?.removeView(v) }
            .start()
    }

    private fun saveLibPrefs() {
        layoutPrefs.edit()
            .putInt("lib_mode", libMode)
            .putBoolean("lib_suggest", libShowSuggest)
            .putBoolean("lib_new", libShowNew)
            .apply()
    }

    private fun categoryOf(app: AppModel): String {
        when (app.category) {
            0 -> return "Games"
            1, 2, 3 -> return "Media"
            4, 5 -> return "Communication"
            6 -> return "Tools"
            7 -> return "Productivity"
        }
        val p = app.packageName.lowercase()
        fun has(vararg k: String): Boolean = k.any { p.contains(it) }
        return when {
            has("whatsapp", "telegram", "messenger", "wechat", "naver.line", "discord") -> "Communication"
            has("instagram", "facebook", "snapchat", "twitter", "tiktok", "musically", "trill", "pinterest") -> "Social"
            has("garena", "supercell", "activision", "roblox", "moonton", "gameloft", "mojang", "bandai", "naruto") -> "Games"
            has("youtube", "spotify", "netflix", "music", "video", "player", "photos",
                "gallery", "camera", "capcut", "canva", "alight", "inshot") -> "Media"
            has("docs", "sheets", "drive", "notes", "office", "calendar", "gmail", "mail",
                "keep", "claude", "chatgpt") -> "Productivity"
            has("settings", "dialer", "contacts", "clock", "calculator", "files", "manager",
                "weather", "browser", "chrome", "dana", "xshare", "archiver", "recorder") -> "Tools"
            else -> "Other"
        }
    }

    private fun hideKeyboard(v: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }

    // ---------- Animasi dock ----------

    private fun applyDockProgress(p: Float) {
        val travel = dockArea.height + 40 * resources.displayMetrics.density
        dockArea.translationY = travel * p
        dockArea.alpha = (1f - p).coerceIn(0f, 1f)
        dockArea.visibility = if (p >= 1f) View.INVISIBLE else View.VISIBLE
    }

    private fun syncDockToCurrentPage() {
        if (editMode) {
            applyDockProgress(0f)
            return
        }
        val last = pagerAdapter.itemCount - 1
        applyDockProgress(if (last > 0 && homePager.currentItem >= last) 1f else 0f)
    }

    // ---------- Home / edit mode ----------

    private fun setEditMode(on: Boolean) {
        if (!on && ::editSheets.isInitialized) editSheets.dismiss()
        if (!on && ::settingsOverlay.isInitialized) settingsOverlay.dismiss()
        if (!on && ::gridSettingsOverlay.isInitialized) gridSettingsOverlay.dismiss()
        if (!on && ::searchPillOverlay.isInitialized) searchPillOverlay.dismiss()
        if (!on && ::contextMenu.isInitialized) contextMenu.dismiss()
        editMode = on
        pagerAdapter.editMode = on
        pagerAdapter.refresh()

        val dp = resources.displayMetrics.density
        topEditBar.animate().cancel()
        editDockBar.animate().cancel()
        searchBarHolder.animate().cancel()
        dockRecycler.animate().cancel()

        if (on) {
            topEditBar.visibility = View.VISIBLE
            topEditBar.alpha = 0f
            topEditBar.translationY = -16f * dp
            topEditBar.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(iosSpringInterpolator)
                .start()

            editDockBar.visibility = View.VISIBLE
            editDockBar.alpha = 0f
            editDockBar.translationY = 22f * dp
            editDockBar.scaleX = 0.94f
            editDockBar.scaleY = 0.94f
            editDockBar.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(290)
                .setInterpolator(iosSpringInterpolator)
                .start()

            searchBarHolder.animate()
                .alpha(0f)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(170)
                .withEndAction { if (editMode) searchBarHolder.visibility = View.GONE }
                .start()

            dockRecycler.animate()
                .alpha(0f)
                .scaleX(0.94f)
                .scaleY(0.94f)
                .setDuration(170)
                .withEndAction { if (editMode) dockRecycler.visibility = View.GONE }
                .start()

            if (homePager.currentItem == pagerAdapter.itemCount - 1 && pagerAdapter.itemCount > 1) {
                homePager.setCurrentItem(0, true)
            }
            applyDockProgress(0f)
        } else {
            topEditBar.animate()
                .alpha(0f)
                .translationY(-14f * dp)
                .setDuration(190)
                .setInterpolator(iosSpringInterpolator)
                .withEndAction { if (!editMode) topEditBar.visibility = View.GONE }
                .start()

            editDockBar.animate()
                .alpha(0f)
                .translationY(18f * dp)
                .setDuration(190)
                .setInterpolator(iosSpringInterpolator)
                .withEndAction { if (!editMode) editDockBar.visibility = View.GONE }
                .start()

            searchBarHolder.visibility = View.VISIBLE
            searchBarHolder.alpha = 0f
            searchBarHolder.scaleX = 0.92f
            searchBarHolder.scaleY = 0.92f
            searchBarHolder.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(iosSpringInterpolator)
                .start()

            dockRecycler.visibility = View.VISIBLE
            dockRecycler.alpha = 0f
            dockRecycler.scaleX = 0.94f
            dockRecycler.scaleY = 0.94f
            dockRecycler.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(iosSpringInterpolator)
                .start()

            syncDockToCurrentPage()
        }
    }

    private fun hiddenSet(): MutableSet<String> =
        (layoutPrefs.getStringSet("hidden", emptySet()) ?: emptySet()).toMutableSet()

    private fun hideFromHome(app: AppModel) {
        val set = hiddenSet()
        set.add(app.packageName)
        layoutPrefs.edit().putStringSet("hidden", set).apply()
        rebuildHome()
    }

    private fun rebuildHome() {
        val homeApps = currentHomeApps()
        val hasWidget = hasActiveWidget()
        val widgetRows = if (hasWidget) (if (prefs.showMusicWidget) 3 else 2) else 0
        val firstCount = prefs.gridColumns * (prefs.gridRows - widgetRows).coerceAtLeast(1)
        val perPage = prefs.gridColumns * prefs.gridRows

        val pages = mutableListOf<List<AppModel>>()
        if (homeApps.isEmpty()) {
            pages.add(emptyList())
        } else {
            pages.add(homeApps.take(firstCount))
            val rest = homeApps.drop(firstCount)
            if (rest.isNotEmpty()) pages.addAll(rest.chunked(perPage))
        }
        pages.add(emptyList())

        currentHomePages = pages
        pagerAdapter.submit(pages)
        dockAdapter.updateData(dockApps)
        val cur = homePager.currentItem.coerceAtMost(pages.size - 1)
        buildDots(pages.size, cur)
        homePager.post { syncDockToCurrentPage() }
    }

    private fun buildDots(count: Int, selected: Int) {
        pageDots.removeAllViews()
        val density = resources.displayMetrics.density
        val size = (7 * density).toInt()
        val activeWidth = (18 * density).toInt()
        val margin = (4 * density).toInt()
        for (i in 0 until count) {
            val isSelected = i == selected
            val dot = View(this)
            val lp = LinearLayout.LayoutParams(if (isSelected) activeWidth else size, size)
            lp.setMargins(margin, 0, margin, 0)
            dot.layoutParams = lp
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = size / 2f
                setColor(if (isSelected) Color.WHITE else Color.parseColor("#66FFFFFF"))
            }
            if (isSelected) {
                dot.scaleX = 0.72f
                dot.scaleY = 0.72f
                dot.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(OvershootInterpolator(1.8f))
                    .start()
            }
            pageDots.addView(dot)
        }
    }

    // ---------- Apps ----------

    private fun loadInstalledApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolvedList = pm.queryIntentActivities(intent, 0)
        allApps.clear()
        for (info in resolvedList) {
            val pkg = info.activityInfo.packageName
            if (pkg == packageName) continue
            val cat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                info.activityInfo.applicationInfo.category else -1
            val installTime = try {
                pm.getPackageInfo(pkg, 0).firstInstallTime
            } catch (e: Exception) {
                0L
            }
            allApps.add(
                AppModel(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    icon = info.loadIcon(pm),
                    category = cat,
                    installTime = installTime
                )
            )
        }
        allApps.sortBy { it.label.lowercase() }

        val savedDock = prefs.loadDockPackages()
        dockApps.clear()
        if (savedDock.isNotEmpty()) {
            for (pkg in savedDock) {
                if (dockApps.size >= 4) break
                allApps.firstOrNull { it.packageName == pkg }?.let { dockApps.add(it) }
            }
        }
        if (dockApps.isEmpty()) {
            val preferred = listOf(
                "com.google.android.dialer", "com.android.dialer",
                "com.google.android.apps.messaging", "com.android.chrome",
                "com.android.camera", "com.google.android.GoogleCamera"
            )
            for (p in preferred) {
                if (dockApps.size >= 4) break
                allApps.firstOrNull { it.packageName == p }?.let { dockApps.add(it) }
            }
            for (a in allApps) {
                if (dockApps.size >= 4) break
                if (dockApps.none { it.packageName == a.packageName }) dockApps.add(a)
            }
            prefs.saveDockPackages(dockApps.map { it.packageName })
        }

        rebuildHome()
    }

    private fun launchApp(app: AppModel, sourceView: View? = null) {
        recentAppsHistory.removeAll { it.packageName == app.packageName }
        recentAppsHistory.add(0, app)
        if (recentAppsHistory.size > 10) recentAppsHistory.removeAt(recentAppsHistory.lastIndex)

        val launchIntent = packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        if (sourceView != null && sourceView.width > 0 && sourceView.height > 0) {
            sourceView.animate().cancel()
            sourceView.animate()
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(75)
                .withEndAction {
                    sourceView.scaleX = 1f
                    sourceView.scaleY = 1f
                }
                .start()
            try {
                val opts = ActivityOptions.makeClipRevealAnimation(
                    sourceView,
                    0,
                    0,
                    sourceView.width,
                    sourceView.height
                )
                startActivity(launchIntent, opts.toBundle())
                return
            } catch (_: Exception) {
            }
        }
        startActivity(launchIntent)
    }

    override fun onResume() {
        super.onResume()
        hideSystemBarsKeepCustomStatusBar()
        applySearchPillLayout()
        if (pendingReload) {
            pendingReload = false
            loadInstalledApps()
        } else {
            pagerAdapter.refresh()
            refreshLibrary()
        }
    }

    override fun onPause() {
        super.onPause()
        closeLibraryFolderPopup()
        if (::contextMenu.isInitialized) contextMenu.dismiss()
        if (::gridSettingsOverlay.isInitialized) gridSettingsOverlay.dismiss()
        if (::searchPillOverlay.isInitialized) searchPillOverlay.dismiss()
        if (::settingsOverlay.isInitialized) settingsOverlay.dismiss()
        if (::editSheets.isInitialized) editSheets.dismiss()
        if (::spotlight.isInitialized && spotlight.isShowing) spotlight.hide(false)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(showPillRunnable)
        super.onDestroy()
    }
}
