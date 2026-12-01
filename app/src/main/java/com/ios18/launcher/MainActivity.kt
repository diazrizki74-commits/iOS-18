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
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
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
    private lateinit var searchPill: TextView
    private lateinit var spotlight: SpotlightOverlay
    private lateinit var btnDone: TextView
    private lateinit var btnSettings: TextView

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()   // dipakai untuk "Saran" di Pustaka
    private var editMode = false
    private var pendingReload = false

    // Gesture swipe turun -> pencarian
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var swipeHandled = false

    // Pil "Cari" <-> titik halaman
    private val uiHandler = Handler(Looper.getMainLooper())
    private val showPillRunnable = Runnable { setPillMode(true) }

    // App Library
    private var libMode = 0              // 0 = Kategori, 1 = Daftar A-Z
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
        loadInstalledApps()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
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

    // ---------- Swipe turun buka pencarian ----------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::spotlight.isInitialized && !spotlight.isShowing && !editMode) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = ev.x
                    touchStartY = ev.y
                    swipeHandled = false
                }
                MotionEvent.ACTION_MOVE -> {
                    // Hanya di halaman Home (bukan Pustaka, biar tidak bentrok dengan scroll daftar)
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

    // ---------- Pil "Cari" <-> titik halaman ----------

    private fun setupSearchPill() {
        val density = resources.displayMetrics.density
        searchPill.background = GradientDrawable().apply {
            setColor(Color.parseColor("#47FFFFFF"))
            setStroke((1 * density).toInt().coerceAtLeast(1), Color.parseColor("#2EFFFFFF"))
            cornerRadius = 13 * density
        }
        val icon = ContextCompat.getDrawable(this, android.R.drawable.ic_menu_search)?.mutate()
        icon?.let {
            it.setTint(Color.WHITE)
            val s = (16 * density).toInt()
            it.setBounds(0, 0, s, s)
            searchPill.setCompoundDrawablesRelative(it, null, null, null)
        }
        searchPill.setOnClickListener { spotlight.show() }

        // Awal: tampil pil, titik tersembunyi
        searchPill.alpha = 1f
        pageDots.alpha = 0f
    }

    private fun setPillMode(pill: Boolean) {
        searchPill.animate().cancel()
        pageDots.animate().cancel()
        searchPill.animate().alpha(if (pill) 1f else 0f).setDuration(160).start()
        pageDots.animate().alpha(if (pill) 0f else 1f).setDuration(160).start()
        searchPill.isClickable = pill
    }

    private fun initViews() {
        homePager = findViewById(R.id.homePager)
        dockArea = findViewById(R.id.dockArea)
        dockRecycler = findViewById(R.id.dockRecycler)
        pageDots = findViewById(R.id.pageDots)
        searchPill = findViewById(R.id.searchPill)
        btnDone = findViewById(R.id.btnDone)
        btnSettings = findViewById(R.id.btnSettings)

        // Pager full sampai bawah (padding bawah diatur di adapter) supaya App Library lega
        (homePager.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.bottomMargin = 0
            homePager.layoutParams = it
        }

        pagerAdapter = HomePagerAdapter(
            pages = listOf(emptyList()),
            prefs = prefs,
            spanCount = { if (isLandscape()) 6 else 4 },
            onAppClick = { app -> if (!editMode) launchApp(app) },
            onAppLongClick = { app, v -> if (!editMode) showAppMenu(app, v, true) },
            onRemoveClick = { app -> hideFromHome(app) },
            onBackgroundLongClick = { setEditMode(true) },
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

        btnDone.setOnClickListener { setEditMode(false) }
        btnSettings.setOnClickListener { showCustomizationDialog() }
        findViewById<View>(R.id.homeBar).setOnClickListener {
            if (editMode) setEditMode(false)
        }

        // Pencarian Spotlight (swipe turun / tap pil "Cari")
        spotlight = SpotlightOverlay(
            activity = this,
            prefs = prefs,
            blurTargets = listOf(homePager, dockArea),
            allApps = { allApps },
            suggestions = { recentAppsHistory },
            onLaunch = { app -> launchApp(app) }
        )

        setupSearchPill()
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

    /** p = 0 -> dock terlihat penuh, p = 1 -> dock tersembunyi (App Library). */
    private fun applyDockProgress(p: Float) {
        val travel = dockArea.height + 40 * resources.displayMetrics.density
        dockArea.translationY = travel * p
        dockArea.alpha = (1f - p).coerceIn(0f, 1f)
        dockArea.visibility = if (p >= 1f) View.INVISIBLE else View.VISIBLE
    }

    private fun syncDockToCurrentPage() {
        val last = pagerAdapter.itemCount - 1
        applyDockProgress(if (last > 0 && homePager.currentItem >= last) 1f else 0f)
    }

    // ---------- Home / edit mode ----------

    private fun setEditMode(on: Boolean) {
        editMode = on
        pagerAdapter.editMode = on
        pagerAdapter.refresh()
        btnDone.visibility = if (on) View.VISIBLE else View.GONE
        btnSettings.visibility = if (on) View.VISIBLE else View.GONE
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

        val pages = mutableListOf<List<AppModel>>()
        val chunks = homeApps.chunked(24)
        if (chunks.isEmpty()) pages.add(emptyList()) else pages.addAll(chunks)
        pages.add(emptyList()) // halaman terakhir = App Library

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

    private fun showCustomizationDialog() {
        val options = arrayOf(
            "Ikon iOS 18: Mode Light",
            "Ikon iOS 18: Mode Dark",
            "Ikon iOS 18: Mode Tinted (Biru/Ungu/Hijau)",
            "Ukuran Ikon: Toggle Besar / Standar",
            "Ganti Wallpaper HP",
            "Tampilkan lagi semua app di Home",
            "Pustaka: ganti tampilan (Kategori / Daftar A-Z)",
            "Pustaka: tampil/sembunyi \"Saran\"",
            "Pustaka: tampil/sembunyi \"Baru Ditambahkan\""
        )
        AlertDialog.Builder(this)
            .setTitle("Kustomisasi Launcher")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> prefs.iconThemeMode = 0
                    1 -> prefs.iconThemeMode = 1
                    2 -> {
                        prefs.iconThemeMode = 2
                        val colors = arrayOf("#38BDF8", "#A855F7", "#34D399", "#F43F5E", "#FBBF24")
                        prefs.tintColor = Color.parseColor(colors.random())
                    }
                    3 -> prefs.isLargeIcons = !prefs.isLargeIcons
                    4 -> startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                    5 -> {
                        layoutPrefs.edit().remove("hidden").apply()
                        rebuildHome()
                    }
                    6 -> {
                        libMode = if (libMode == 0) 1 else 0
                        saveLibPrefs()
                    }
                    7 -> {
                        libShowSuggest = !libShowSuggest
                        saveLibPrefs()
                    }
                    8 -> {
                        libShowNew = !libShowNew
                        saveLibPrefs()
                    }
                }
                pagerAdapter.refresh()
                dockAdapter.notifyDataSetChanged()
                refreshLibrary()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBarsKeepCustomStatusBar()
        if (pendingReload) {
            pendingReload = false
            loadInstalledApps()   // refresh setelah hapus aplikasi
        } else {
            refreshLibrary()      // update "Saran"
        }
    }

    override fun onPause() {
        super.onPause()
        if (::spotlight.isInitialized && spotlight.isShowing) spotlight.hide(false)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(showPillRunnable)
        super.onDestroy()
    }
}
