package com.ios18.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.toBitmap
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var homePager: ViewPager2
    private lateinit var pagerAdapter: HomePagerAdapter
    private lateinit var pageDots: LinearLayout
    private lateinit var dockRecycler: RecyclerView
    private lateinit var dockAdapter: AppAdapter
    private lateinit var controlCenterOverlay: View
    private lateinit var recentAppsOverlay: View
    private lateinit var recentPager: ViewPager2
    private lateinit var searchOverlay: View
    private lateinit var searchInput: EditText
    private lateinit var searchAdapter: AppAdapter
    private lateinit var txtClock: TextView
    private lateinit var txtBattery: TextView
    private lateinit var batteryRing: BatteryRingView
    private lateinit var txtWidgetBattery: TextView
    private lateinit var txtWidgetDay: TextView
    private lateinit var txtWidgetDate: TextView

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val searchResults = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()
    private var isTorchOn = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateStatusBar()
        }
    }

    // Refresh daftar app kalau ada yang di-install / di-uninstall / di-update.
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LauncherPrefs(this)
        hideSystemBarsKeepCustomStatusBar()
        initViews()
        applyGraphicsSettings()
        loadInstalledApps()
        updateStatusBar()

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    searchOverlay.visibility == View.VISIBLE -> closeSearch()
                    controlCenterOverlay.visibility == View.VISIBLE ->
                        toggleOverlay(controlCenterOverlay, false)
                    recentAppsOverlay.visibility == View.VISIBLE ->
                        toggleOverlay(recentAppsOverlay, false)
                    homePager.currentItem != 0 -> homePager.currentItem = 0
                    // Di halaman utama: launcher tidak perlu keluar.
                }
            }
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(packageReceiver)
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBarsKeepCustomStatusBar()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBarsKeepCustomStatusBar()
        rebuildHome()
    }

    private fun spanCount(): Int =
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 6 else 4

    private fun initViews() {
        homePager = findViewById(R.id.homePager)
        pageDots = findViewById(R.id.pageDots)
        dockRecycler = findViewById(R.id.dockRecycler)
        controlCenterOverlay = findViewById(R.id.controlCenterOverlay)
        recentAppsOverlay = findViewById(R.id.recentAppsOverlay)
        recentPager = findViewById(R.id.recentPager)
        searchOverlay = findViewById(R.id.searchOverlay)
        searchInput = findViewById(R.id.searchInput)
        txtClock = findViewById(R.id.txtStatusClock)
        txtBattery = findViewById(R.id.txtStatusBattery)
        batteryRing = findViewById(R.id.batteryRing)
        txtWidgetBattery = findViewById(R.id.txtWidgetBattery)
        txtWidgetDay = findViewById(R.id.txtWidgetDay)
        txtWidgetDate = findViewById(R.id.txtWidgetDate)

        // Homescreen multi-halaman
        pagerAdapter = HomePagerAdapter(
            pages = listOf(emptyList()),
            prefs = prefs,
            spanCount = { spanCount() },
            onAppClick = { app -> handleAppClick(app) },
            onAppLongClick = { app -> showAppMenu(app) }
        )
        homePager.adapter = pagerAdapter
        homePager.offscreenPageLimit = 1
        homePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateDots(pagerAdapter.itemCount, position)
            }
        })
        // Jumlah baris per halaman tergantung tinggi pager -> hitung ulang saat ukurannya berubah.
        homePager.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) rebuildHome()
        }

        // Dock
        dockRecycler.layoutManager = GridLayoutManager(this, 4)
        dockAdapter = AppAdapter(
            apps = dockApps,
            prefs = prefs,
            onAppClick = { app -> launchApp(app) },
            onAppLongClick = { app -> showAppMenu(app) },
            showLabels = false
        )
        dockRecycler.adapter = dockAdapter

        // Search
        findViewById<View>(R.id.btnSearch).setOnClickListener { openSearch() }
        val searchRecycler = findViewById<RecyclerView>(R.id.searchResults)
        searchRecycler.layoutManager = GridLayoutManager(this, 4)
        searchAdapter = AppAdapter(
            apps = searchResults,
            prefs = prefs,
            onAppClick = { app ->
                closeSearch()
                launchApp(app)
            },
            onAppLongClick = { app -> showAppMenu(app) }
        )
        searchRecycler.adapter = searchAdapter
        searchInput.doAfterTextChanged { filterSearch(it?.toString().orEmpty()) }

        // Control center
        findViewById<View>(R.id.btnOpenControlCenter).setOnClickListener {
            toggleOverlay(controlCenterOverlay, true)
        }
        controlCenterOverlay.setOnClickListener {
            toggleOverlay(controlCenterOverlay, false)
        }

        findViewById<View>(R.id.ccWifi).setOnClickListener {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        findViewById<View>(R.id.ccBluetooth).setOnClickListener {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
        findViewById<View>(R.id.ccFlashlight).setOnClickListener {
            toggleFlashlight()
        }
        findViewById<View>(R.id.ccSettings).setOnClickListener {
            toggleOverlay(controlCenterOverlay, false)
            showCustomizationDialog()
        }

        findViewById<SeekBar>(R.id.seekBrightness).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val lp = window.attributes
                    lp.screenBrightness = (progress.coerceAtLeast(5)) / 100f
                    window.attributes = lp
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        findViewById<View>(R.id.homeBar).setOnClickListener {
            openRecentAppsStack()
        }
        recentAppsOverlay.setOnClickListener {
            toggleOverlay(recentAppsOverlay, false)
        }

        recentPager.setPageTransformer(RecentStackTransformer())
        recentPager.offscreenPageLimit = 3
    }

    private fun applyGraphicsSettings() {
        val animDuration = when (prefs.graphicsQuality) {
            0 -> 100L
            1 -> 220L
            else -> 320L
        }
        controlCenterOverlay.animate().duration = animDuration
        recentAppsOverlay.animate().duration = animDuration
        searchOverlay.animate().duration = animDuration

        if (prefs.graphicsQuality == 2) {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#66000000"))
        } else {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#D90B0D14"))
        }
    }

    private fun toggleOverlay(target: View, show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blur = show && prefs.graphicsQuality == 2
            homePager.setRenderEffect(
                if (blur) RenderEffect.createBlurEffect(25f, 25f, Shader.TileMode.CLAMP) else null
            )
        }
        if (prefs.graphicsQuality == 0) {
            target.visibility = if (show) View.VISIBLE else View.GONE
            return
        }
        if (show) {
            target.alpha = 0f
            target.visibility = View.VISIBLE
            target.animate().alpha(1f).start()
        } else {
            target.animate().alpha(0f).withEndAction {
                target.visibility = View.GONE
            }.start()
        }
    }

    // ---------------------------------------------------------------------
    // Daftar app, halaman, dan folder
    // ---------------------------------------------------------------------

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
            allApps.add(
                AppModel(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    icon = info.loadIcon(pm)
                )
            )
        }
        allApps.sortBy { it.label.lowercase() }

        pruneFolders()
        rebuildHome()

        val picked = mutableListOf<AppModel>()
        for (key in listOf("dialer", "messag", "chrome", "camera")) {
            allApps.firstOrNull { it.packageName.contains(key, ignoreCase = true) && it !in picked }
                ?.let { picked.add(it) }
        }
        for (a in allApps) {
            if (picked.size >= 4) break
            if (a !in picked) picked.add(a)
        }
        dockApps.clear()
        dockApps.addAll(picked)
        dockAdapter.updateData(dockApps)

        if (searchOverlay.visibility == View.VISIBLE) {
            filterSearch(searchInput.text?.toString().orEmpty())
        }
    }

    /** Buang app yang sudah tidak ter-install dari folder, dan hapus folder yang kosong. */
    private fun pruneFolders() {
        if (allApps.isEmpty()) return
        val folders = prefs.loadFolders()
        val installed = allApps.map { it.packageName }.toSet()
        var changed = false
        val iter = folders.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.value.removeAll { it !in installed }) changed = true
            if (e.value.isEmpty()) {
                iter.remove()
                changed = true
            }
        }
        if (changed) prefs.saveFolders(folders)
    }

    private fun pageSize(): Int {
        val d = resources.displayMetrics.density
        val large = prefs.isLargeIcons
        // tinggi item = ikon + padding 16dp + label (kalau tampil)
        val itemH = ((if (large) 66 else 56) + 16 + (if (large) 0 else 18)) * d
        val h = homePager.height
        val rows = if (h <= 0) 4 else ((h - 8 * d) / itemH).toInt().coerceAtLeast(1)
        return spanCount() * rows
    }

    /** Susun ulang item homescreen (folder dulu, lalu app yang tidak ada di folder) dan bagi per halaman. */
    private fun rebuildHome() {
        val folders = prefs.loadFolders()
        val byPkg = allApps.associateBy { it.packageName }
        val inFolder = HashSet<String>()
        val items = mutableListOf<AppModel>()

        for ((name, pkgs) in folders) {
            val members = pkgs.mapNotNull { byPkg[it] }
            if (members.isEmpty()) continue
            inFolder.addAll(pkgs)
            items.add(AppModel(name, "folder:$name", makeFolderIcon(members), members))
        }
        items.addAll(allApps.filter { it.packageName !in inFolder })

        val pages = items.chunked(pageSize()).ifEmpty { listOf(emptyList()) }
        val keep = homePager.currentItem.coerceAtMost(pages.size - 1)
        pagerAdapter.submit(pages)
        homePager.setCurrentItem(keep, false)
        updateDots(pages.size, keep)
    }

    private fun updateDots(count: Int, current: Int) {
        pageDots.removeAllViews()
        if (count <= 1) return
        val d = resources.displayMetrics.density
        for (i in 0 until count) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (i == current) Color.WHITE else 0x66FFFFFF)
                }
                layoutParams = LinearLayout.LayoutParams((7 * d).toInt(), (7 * d).toInt()).apply {
                    marginStart = (4 * d).toInt()
                    marginEnd = (4 * d).toInt()
                }
            }
            pageDots.addView(dot)
        }
    }

    /** Ikon folder: preview 2x2 dari maksimal 4 app pertama. Latar abu-abu diberikan oleh AppAdapter. */
    private fun makeFolderIcon(members: List<AppModel>): Drawable {
        val size = (96 * resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val margin = size * 0.12f
        val gap = size * 0.06f
        val cell = (size - 2 * margin - gap) / 2f
        for ((i, app) in members.take(4).withIndex()) {
            val left = margin + (i % 2) * (cell + gap)
            val top = margin + (i / 2) * (cell + gap)
            val icon = app.icon.toBitmap(cell.toInt().coerceAtLeast(1), cell.toInt().coerceAtLeast(1))
            canvas.drawBitmap(icon, null, RectF(left, top, left + cell, top + cell), paint)
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun handleAppClick(app: AppModel) {
        if (app.isFolder) openFolder(app) else launchApp(app)
    }

    private fun launchApp(app: AppModel) {
        recentAppsHistory.removeAll { it.packageName == app.packageName }
        recentAppsHistory.add(0, app)
        // removeLast() crash di Android < 15 (NoSuchMethodError), pakai removeAt.
        if (recentAppsHistory.size > 10) recentAppsHistory.removeAt(recentAppsHistory.lastIndex)

        packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            startActivity(it)
        }
    }

    private fun openFolder(folder: AppModel) {
        val members = folder.folderApps ?: return
        val d = resources.displayMetrics.density

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * d).toInt()
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                setColor(0xEE1C1C1E.toInt())
                cornerRadius = 28 * d
            }
        }
        root.addView(TextView(this).apply {
            text = folder.label
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setPadding((8 * d).toInt(), 0, 0, (8 * d).toInt())
        })
        val rv = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(context, 4)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(rv)

        var dialogRef: AlertDialog? = null
        rv.adapter = AppAdapter(
            apps = members,
            prefs = prefs,
            onAppClick = { app ->
                dialogRef?.dismiss()
                launchApp(app)
            },
            onAppLongClick = { app ->
                dialogRef?.dismiss()
                showAppMenu(app, fromFolder = folder.label)
            }
        )
        val dialog = AlertDialog.Builder(this).setView(root).create()
        dialogRef = dialog
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    // ---------------------------------------------------------------------
    // Menu long-press
    // ---------------------------------------------------------------------

    private fun showAppMenu(app: AppModel, fromFolder: String? = null) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()

        if (app.isFolder) {
            actions.add("Ganti nama folder" to { renameFolder(app.label) })
            actions.add("Bubarkan folder" to { dissolveFolder(app.label) })
        } else {
            actions.add("Info aplikasi" to {
                try {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.packageName}"))
                    )
                } catch (e: Exception) {
                    Toast.makeText(this, "Tidak bisa membuka info aplikasi", Toast.LENGTH_SHORT).show()
                }
            })
            actions.add("Copot instalan" to {
                try {
                    startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
                } catch (e: Exception) {
                    Toast.makeText(this, "Tidak bisa mencopot aplikasi ini", Toast.LENGTH_SHORT).show()
                }
            })
            if (fromFolder != null) {
                actions.add("Keluarkan dari folder" to { removeFromFolders(app.packageName) })
            } else {
                actions.add("Masukkan ke folder" to { showAddToFolderDialog(app) })
            }
        }
        actions.add("Kustomisasi launcher" to { showCustomizationDialog() })

        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second.invoke()
            }
            .show()
    }

    private fun showAddToFolderDialog(app: AppModel) {
        val names = prefs.loadFolders().keys.toList()
        val options = names.toTypedArray() + "Folder baru…"
        AlertDialog.Builder(this)
            .setTitle("Masukkan ke folder")
            .setItems(options) { _, which ->
                if (which < names.size) {
                    moveToFolder(app.packageName, names[which])
                } else {
                    promptText("Nama folder baru", "") { name -> moveToFolder(app.packageName, name) }
                }
            }
            .show()
    }

    private fun moveToFolder(pkg: String, folderName: String) {
        val folders = prefs.loadFolders()
        for (list in folders.values) list.remove(pkg)
        folders.entries.removeAll { it.value.isEmpty() }
        folders.getOrPut(folderName) { mutableListOf() }.add(pkg)
        prefs.saveFolders(folders)
        rebuildHome()
    }

    private fun removeFromFolders(pkg: String) {
        val folders = prefs.loadFolders()
        for (list in folders.values) list.remove(pkg)
        folders.entries.removeAll { it.value.isEmpty() }
        prefs.saveFolders(folders)
        rebuildHome()
    }

    private fun renameFolder(oldName: String) {
        promptText("Ganti nama folder", oldName) { newName ->
            if (newName == oldName) return@promptText
            val folders = prefs.loadFolders()
            if (folders.containsKey(newName)) {
                Toast.makeText(this, "Nama folder sudah dipakai", Toast.LENGTH_SHORT).show()
                return@promptText
            }
            val renamed = LinkedHashMap<String, MutableList<String>>()
            for ((k, v) in folders) renamed[if (k == oldName) newName else k] = v
            prefs.saveFolders(renamed)
            rebuildHome()
        }
    }

    private fun dissolveFolder(name: String) {
        val folders = prefs.loadFolders()
        folders.remove(name)
        prefs.saveFolders(folders)
        rebuildHome()
    }

    private fun promptText(title: String, initial: String, onOk: (String) -> Unit) {
        val d = resources.displayMetrics.density
        val input = EditText(this).apply {
            setText(initial)
            setSingleLine()
            setSelection(text.length)
        }
        val container = FrameLayout(this).apply {
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("OK") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) onOk(text)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ---------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------

    private fun openSearch() {
        searchInput.setText("")
        filterSearch("")
        toggleOverlay(searchOverlay, true)
        searchInput.post {
            searchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun closeSearch() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
        toggleOverlay(searchOverlay, false)
    }

    private fun filterSearch(query: String) {
        val q = query.trim()
        searchResults.clear()
        searchResults.addAll(
            if (q.isEmpty()) allApps else allApps.filter { it.label.contains(q, ignoreCase = true) }
        )
        searchAdapter.updateData(searchResults)
    }

    // ---------------------------------------------------------------------
    // Recents, kustomisasi, status
    // ---------------------------------------------------------------------

    private fun openRecentAppsStack() {
        if (recentAppsHistory.isEmpty()) {
            Toast.makeText(this, "Belum ada aplikasi dibuka", Toast.LENGTH_SHORT).show()
            return
        }
        recentPager.adapter = AppAdapter(
            apps = recentAppsHistory,
            prefs = prefs,
            onAppClick = { app ->
                toggleOverlay(recentAppsOverlay, false)
                launchApp(app)
            }
        )
        toggleOverlay(recentAppsOverlay, true)
    }

    private fun showCustomizationDialog() {
        val options = arrayOf(
            "Grafik: Low (HP Kentang / Hemat RAM)",
            "Grafik: Medium (Seimbang)",
            "Grafik: High (Blur & Animasi Penuh)",
            "Ikon iOS 18: Mode Light",
            "Ikon iOS 18: Mode Dark",
            "Ikon iOS 18: Mode Tinted (Biru/Ungu/Hijau)",
            "Ukuran Ikon: Toggle Besar / Standar",
            "Ganti Wallpaper HP"
        )

        AlertDialog.Builder(this)
            .setTitle("Kustomisasi iOS 18 & Grafik")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> prefs.graphicsQuality = 0
                    1 -> prefs.graphicsQuality = 1
                    2 -> prefs.graphicsQuality = 2
                    3 -> prefs.iconThemeMode = 0
                    4 -> prefs.iconThemeMode = 1
                    5 -> {
                        prefs.iconThemeMode = 2
                        val colors = arrayOf("#38BDF8", "#A855F7", "#34D399", "#F43F5E", "#FBBF24")
                        prefs.tintColor = Color.parseColor(colors.random())
                    }
                    6 -> prefs.isLargeIcons = !prefs.isLargeIcons
                    7 -> startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                }
                applyGraphicsSettings()
                rebuildHome() // ukuran ikon bisa mengubah jumlah baris per halaman
                dockAdapter.notifyDataSetChanged()
                searchAdapter.notifyDataSetChanged()
            }
            .show()
    }

    private fun toggleFlashlight() {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList[0]
            isTorchOn = !isTorchOn
            camManager.setTorchMode(cameraId, isTorchOn)
        } catch (e: Exception) {
            Toast.makeText(this, "Senter tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateStatusBar() {
        val now = Date()
        txtClock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)

        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        txtBattery.text = "$level%"

        batteryRing.level = level
        txtWidgetBattery.text = "$level%"
        txtWidgetDay.text = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase()
        txtWidgetDate.text = SimpleDateFormat("d", Locale.getDefault()).format(now)
    }

    override fun onResume() {
        super.onResume()
        hideSystemBarsKeepCustomStatusBar()
        updateStatusBar()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        registerReceiver(statusReceiver, filter)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(statusReceiver)
    }
}
