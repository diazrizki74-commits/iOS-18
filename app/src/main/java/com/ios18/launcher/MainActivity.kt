package com.ios18.launcher

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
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

    private lateinit var topEditBar: View
    private lateinit var btnCancel: TextView
    private lateinit var btnEye: ImageView
    private lateinit var btnDone: TextView
    private lateinit var editDockBar: View

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()
    private var editMode = false
    private var pendingReload = false

    // Gesture swipe turun -> pencarian
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var swipeHandled = false

    // Pil "Search" <-> titik halaman
    private val uiHandler = Handler(Looper.getMainLooper())
    private val showPillRunnable = Runnable { setPillMode(true) }

    // App Library
    private var libMode = 0
    private var libShowSuggest = true
    private var libShowNew = true
    private var libQuery = ""
    private var libSearch: EditText? = null
    private var libCancel: View? = null
    private var libToggle: TextView? = null

    private val libraryAdapter: LibraryAdapter by lazy {
        LibraryAdapter(
            prefs = prefs,
            onAppClick = { app -> launchApp(app) },
            onAppLongClick = { app, v -> showAppMenu(app, v, false) }
        )
    }

    private val categoryOrder = listOf(
        "Sosial", "Hiburan & Kreativitas", "Game", "Produktivitas", "Utilitas", "Lainnya"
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
                    settingsOverlay.isShowing -> settingsOverlay.dismiss()
                    editSheets.isShowing -> editSheets.dismiss()
                    spotlight.isShowing -> spotlight.hide()
                    editMode -> setEditMode(false)
                    libQuery.isNotEmpty() -> libSearch?.setText("")
                    homePager.currentItem != 0 -> homePager.currentItem = 0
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
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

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
            (!::settingsOverlay.isInitialized || !settingsOverlay.isShowing)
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
        searchPill.background = glassPill("#42FFFFFF", 14f)
        btnQuickAdd.background = glassCircle("#42FFFFFF")

        val icon = ContextCompat.getDrawable(this, android.R.drawable.ic_menu_search)?.mutate()
        icon?.let {
            it.setTint(Color.WHITE)
            val s = (15 * density).toInt()
            it.setBounds(0, 0, s, s)
            searchPill.setCompoundDrawablesRelative(it, null, null, null)
        }
        searchPill.setOnClickListener { spotlight.show() }
        btnQuickAdd.setOnClickListener { setEditMode(true) }

        searchPillRow.alpha = 1f
        pageDots.alpha = 0f
    }

    private fun setupEditChrome() {
        btnCancel.background = glassPill("#42FFFFFF", 17f)
        btnEye.background = glassCircle("#42FFFFFF")
        btnDone.background = glassPill("#FF0A84FF", 17f, "#66FFFFFF")

        findViewById<View>(R.id.iconEditWallpaper).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditHome).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditWidget).background = glassCircle("#42FFFFFF")
        findViewById<View>(R.id.iconEditSettings).background = glassCircle("#42FFFFFF")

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

        findViewById<View>(R.id.editBtnWallpaper).setOnClickListener {
            editSheets.dismiss()
            settingsOverlay.showWallpaperCarousel()
        }
        findViewById<View>(R.id.editBtnHome).setOnClickListener {
            settingsOverlay.dismiss()
            editSheets.showHomeFloatingMenu()
        }
        findViewById<View>(R.id.editBtnWidget).setOnClickListener {
            settingsOverlay.dismiss()
            editSheets.showWidgetBottomSheet()
        }
        findViewById<View>(R.id.editBtnSettings).setOnClickListener {
            editSheets.dismiss()
            settingsOverlay.showSettings()
        }
    }

    private fun setPillMode(pill: Boolean) {
        searchPillRow.animate().cancel()
        pageDots.animate().cancel()
        searchPillRow.animate().alpha(if (pill) 1f else 0f).setDuration(160).start()
        pageDots.animate().alpha(if (pill) 0f else 1f).setDuration(160).start()
        searchPill.isClickable = pill
        btnQuickAdd.isClickable = pill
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
            }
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
            onOpenSystemWallpaper = {
                prefs.wallpaperPreset = 0
                applyWallpaperBackground()
                startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
            },
            onApplyWallpaper = { applyWallpaperBackground() },
            onRefreshAll = {
                pagerAdapter.refresh()
                dockAdapter.notifyDataSetChanged()
                refreshLibrary()
            }
        )

        pagerAdapter = HomePagerAdapter(
            pages = listOf(emptyList()),
            prefs = prefs,
            spanCount = { if (isLandscape()) 6 else prefs.gridColumns },
            onAppClick = { app -> if (!editMode) launchApp(app) },
            onAppLongClick = { app, v -> if (!editMode) showAppMenu(app, v, true) },
            onRemoveClick = { app -> hideFromHome(app) },
            onBackgroundLongClick = { setEditMode(true) },
            onWidgetAction = { action -> handleWidgetAction(action) },
            bindLibrary = { view -> bindLibraryPage(view) }
        )
        homePager.adapter = pagerAdapter
        homePager.offscreenPageLimit = 2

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
            onAppClick = { app, _ -> if (!editMode) launchApp(app) },
            onAppLongClick = { app, v -> if (!editMode) showAppMenu(app, v, false) },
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
            onLaunch = { app -> launchApp(app) }
        )

        setupSearchPill()
        setupEditChrome()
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

    // ---------- Menu tahan lama ----------

    private fun showAppMenu(app: AppModel, anchor: View, homeActions: Boolean) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Hapus aplikasi")
        if (homeActions) {
            popup.menu.add(0, 2, 1, "Edit layar utama")
            popup.menu.add(0, 3, 2, "Sembunyikan aplikasi")
        }
        popup.menu.add(0, 4, 3, "Info aplikasi")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> uninstallApp(app)
                2 -> setEditMode(true)
                3 -> hideFromHome(app)
                4 -> openAppInfo(app)
            }
            true
        }
        popup.show()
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
        val toggle = root.findViewById<TextView>(R.id.libToggle)

        libSearch = search
        libCancel = cancel
        libToggle = toggle

        val span = if (isLandscape()) 6 else 4

        if (rv.adapter == null) {
            val gm = GridLayoutManager(this, span)
            gm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (libraryAdapter.isFullWidth(position)) gm.spanCount else 1
            }
            rv.layoutManager = gm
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
                libMode = if (libMode == 0) 1 else 0
                saveLibPrefs()
                refreshLibrary()
            }
        } else {
            (rv.layoutManager as? GridLayoutManager)?.spanCount = span
        }

        refreshLibrary()
    }

    private fun refreshLibrary() {
        val (items, rows) = libraryItems(libQuery)
        libraryAdapter.submit(items, rows)
        libToggle?.text = if (libMode == 0) "☰" else "▦"
    }

    private fun saveLibPrefs() {
        layoutPrefs.edit()
            .putInt("lib_mode", libMode)
            .putBoolean("lib_suggest", libShowSuggest)
            .putBoolean("lib_new", libShowNew)
            .apply()
    }

    private fun libraryItems(query: String): Pair<List<LibItem>, Boolean> {
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            val result = allApps.filter { it.label.lowercase().contains(q) }
            return Pair(result.map { LibItem.Entry(it) }, true)
        }

        val out = mutableListOf<LibItem>()

        if (libMode == 1) {
            var lastLetter = ""
            for (a in allApps) {
                val first = a.label.trim().take(1).uppercase()
                val letter = if (first.isNotEmpty() && first[0].isLetter()) first else "#"
                if (letter != lastLetter) {
                    out.add(LibItem.Header(letter))
                    lastLetter = letter
                }
                out.add(LibItem.Entry(a))
            }
            return Pair(out, true)
        }

        if (libShowSuggest) {
            val suggest = recentAppsHistory.take(8)
            if (suggest.isNotEmpty()) {
                out.add(LibItem.Header("Saran"))
                suggest.forEach { out.add(LibItem.Entry(it)) }
            }
        }

        if (libShowNew) {
            val newest = allApps.filter { it.installTime > 0 }
                .sortedByDescending { it.installTime }
                .take(8)
            if (newest.isNotEmpty()) {
                out.add(LibItem.Header("Baru Ditambahkan"))
                newest.forEach { out.add(LibItem.Entry(it)) }
            }
        }

        val groups = allApps.groupBy { categoryOf(it) }
        for (name in categoryOrder) {
            val list = groups[name] ?: continue
            if (list.isEmpty()) continue
            out.add(LibItem.Header(name))
            list.forEach { out.add(LibItem.Entry(it)) }
        }
        return Pair(out, false)
    }

    private fun categoryOf(app: AppModel): String {
        when (app.category) {
            0 -> return "Game"
            1, 2, 3 -> return "Hiburan & Kreativitas"
            4, 5 -> return "Sosial"
            6 -> return "Utilitas"
            7 -> return "Produktivitas"
        }
        val p = app.packageName.lowercase()
        fun has(vararg k: String): Boolean = k.any { p.contains(it) }
        return when {
            has("whatsapp", "telegram", "instagram", "facebook", "discord", "snapchat",
                "twitter", "tiktok", "musically", "trill", "messenger", "wechat", "naver.line") -> "Sosial"
            has("garena", "supercell", "activision", "roblox", "moonton", "gameloft", "mojang") -> "Game"
            has("youtube", "spotify", "netflix", "music", "video", "player", "photos",
                "gallery", "camera", "capcut", "canva", "alight", "inshot") -> "Hiburan & Kreativitas"
            has("docs", "sheets", "drive", "notes", "office", "calendar", "gmail", "mail",
                "keep", "claude", "chatgpt") -> "Produktivitas"
            has("settings", "dialer", "contacts", "clock", "calculator", "files", "manager",
                "weather", "browser", "chrome", "dana", "xshare", "archiver", "recorder") -> "Utilitas"
            else -> "Lainnya"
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
        editMode = on
        pagerAdapter.editMode = on
        pagerAdapter.refresh()
        topEditBar.visibility = if (on) View.VISIBLE else View.GONE
        searchBarHolder.visibility = if (on) View.GONE else View.VISIBLE
        dockRecycler.visibility = if (on) View.GONE else View.VISIBLE
        editDockBar.visibility = if (on) View.VISIBLE else View.GONE
        if (on) {
            if (homePager.currentItem == pagerAdapter.itemCount - 1 && pagerAdapter.itemCount > 1) {
                homePager.currentItem = 0
            }
            applyDockProgress(0f)
        } else {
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
        val hidden = hiddenSet()
        val dockPkgs = dockApps.map { it.packageName }.toSet()
        val homeApps = allApps.filter { it.packageName !in hidden && it.packageName !in dockPkgs }

        val hasWidget = prefs.showWeatherWidget || prefs.showBatteryWidget ||
            prefs.showClockWidget || prefs.showCalendarWidget ||
            prefs.showToolsWidget || prefs.showMusicWidget
        val firstCount = if (hasWidget) prefs.gridColumns * 3 else prefs.gridColumns * 6
        val pages = mutableListOf<List<AppModel>>()
        if (homeApps.isEmpty()) {
            pages.add(emptyList())
        } else {
            pages.add(homeApps.take(firstCount))
            val rest = homeApps.drop(firstCount)
            if (rest.isNotEmpty()) pages.addAll(rest.chunked(prefs.gridColumns * 6))
        }
        pages.add(emptyList())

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
        val margin = (4 * density).toInt()
        for (i in 0 until count) {
            val dot = View(this)
            val lp = LinearLayout.LayoutParams(size, size)
            lp.setMargins(margin, 0, margin, 0)
            dot.layoutParams = lp
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (i == selected) Color.WHITE else Color.parseColor("#66FFFFFF"))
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

        val preferred = listOf(
            "com.google.android.dialer", "com.android.dialer",
            "com.google.android.apps.messaging", "com.android.chrome",
            "com.android.camera", "com.google.android.GoogleCamera"
        )
        dockApps.clear()
        for (p in preferred) {
            if (dockApps.size >= 4) break
            allApps.firstOrNull { it.packageName == p }?.let { dockApps.add(it) }
        }
        for (a in allApps) {
            if (dockApps.size >= 4) break
            if (dockApps.none { it.packageName == a.packageName }) dockApps.add(a)
        }

        rebuildHome()
    }

    private fun launchApp(app: AppModel) {
        recentAppsHistory.removeAll { it.packageName == app.packageName }
        recentAppsHistory.add(0, app)
        if (recentAppsHistory.size > 10) recentAppsHistory.removeAt(recentAppsHistory.lastIndex)
        packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            startActivity(it)
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBarsKeepCustomStatusBar()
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
        if (::settingsOverlay.isInitialized) settingsOverlay.dismiss()
        if (::editSheets.isInitialized) editSheets.dismiss()
        if (::spotlight.isInitialized && spotlight.isShowing) spotlight.hide(false)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(showPillRunnable)
        super.onDestroy()
    }
}
