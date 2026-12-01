package com.ios18.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var layoutPrefs: SharedPreferences
    private lateinit var homePager: ViewPager2
    private lateinit var pagerAdapter: HomePagerAdapter
    private lateinit var dockArea: View
    private lateinit var dockRecycler: RecyclerView
    private lateinit var dockAdapter: AppAdapter
    private lateinit var pageDots: LinearLayout
    private lateinit var btnDone: TextView
    private lateinit var controlCenterOverlay: View
    private lateinit var recentAppsOverlay: View
    private lateinit var recentPager: ViewPager2
    private lateinit var txtClock: TextView
    private lateinit var txtBattery: TextView

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()
    private var isTorchOn = false
    private var editMode = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateStatusBar()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LauncherPrefs(this)
        layoutPrefs = getSharedPreferences("home_layout", Context.MODE_PRIVATE)
        hideSystemBarsKeepCustomStatusBar()
        initViews()
        applyGraphicsSettings()
        loadInstalledApps()
        updateStatusBar()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (editMode) setEditMode(false)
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

    private fun initViews() {
        homePager = findViewById(R.id.homePager)
        dockArea = findViewById(R.id.dockArea)
        dockRecycler = findViewById(R.id.dockRecycler)
        pageDots = findViewById(R.id.pageDots)
        btnDone = findViewById(R.id.btnDone)
        controlCenterOverlay = findViewById(R.id.controlCenterOverlay)
        recentAppsOverlay = findViewById(R.id.recentAppsOverlay)
        recentPager = findViewById(R.id.recentPager)
        txtClock = findViewById(R.id.txtStatusClock)
        txtBattery = findViewById(R.id.txtStatusBattery)

        pagerAdapter = HomePagerAdapter(
            pages = listOf(emptyList()),
            prefs = prefs,
            spanCount = { if (isLandscape()) 6 else 4 },
            onAppClick = { app -> if (!editMode) launchApp(app) },
            onAppLongClick = { _, _ -> setEditMode(true) },
            onRemoveClick = { app -> hideFromHome(app) },
            onBackgroundLongClick = { setEditMode(true) }
        )
        homePager.adapter = pagerAdapter
        homePager.offscreenPageLimit = 2
        homePager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                buildDots(pagerAdapter.itemCount, position)
            }

            // Dock turun + memudar mengikuti gesekan jari menuju App Library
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
            onAppLongClick = { _, _ -> setEditMode(true) },
            showLabels = false
        )
        dockRecycler.layoutManager = GridLayoutManager(this, 4)
        dockRecycler.adapter = dockAdapter

        btnDone.setOnClickListener { setEditMode(false) }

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
            if (editMode) setEditMode(false) else openRecentAppsStack()
        }
        recentAppsOverlay.setOnClickListener {
            toggleOverlay(recentAppsOverlay, false)
        }

        recentPager.setPageTransformer(RecentStackTransformer())
        recentPager.offscreenPageLimit = 3
    }

    // ---------- Dock animation ----------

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
        pages.add(allApps.toList()) // halaman terakhir = App Library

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

    // ---------- Graphics / overlay ----------

    private fun applyGraphicsSettings() {
        val animDuration = when (prefs.graphicsQuality) {
            0 -> 100L
            1 -> 220L
            else -> 320L
        }
        controlCenterOverlay.animate().duration = animDuration
        recentAppsOverlay.animate().duration = animDuration

        if (prefs.graphicsQuality == 2 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#66000000"))
            homePager.setRenderEffect(RenderEffect.createBlurEffect(25f, 25f, Shader.TileMode.CLAMP))
        } else {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#D90B0D14"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                homePager.setRenderEffect(null)
            }
        }
    }

    private fun toggleOverlay(target: View, show: Boolean) {
        if (prefs.graphicsQuality == 0) {
            target.visibility = if (show) View.VISIBLE else View.GONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) homePager.setRenderEffect(null)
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
            allApps.add(
                AppModel(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    icon = info.loadIcon(pm)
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

    private fun openRecentAppsStack() {
        if (recentAppsHistory.isEmpty()) {
            Toast.makeText(this, "Belum ada aplikasi dibuka", Toast.LENGTH_SHORT).show()
            return
        }
        recentPager.adapter = AppAdapter(
            apps = recentAppsHistory,
            prefs = prefs,
            onAppClick = { app, _ ->
                toggleOverlay(recentAppsOverlay, false)
                launchApp(app)
            },
            onAppLongClick = { _, _ -> },
            fillParent = true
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
            "Ganti Wallpaper HP",
            "Tampilkan lagi semua app di Home"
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
                    8 -> {
                        layoutPrefs.edit().remove("hidden").apply()
                        rebuildHome()
                    }
                }
                applyGraphicsSettings()
                pagerAdapter.refresh()
                dockAdapter.notifyDataSetChanged()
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
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        txtClock.text = sdf.format(Date())

        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        txtBattery.text = "$level%"
    }

    override fun onResume() {
        super.onResume()
        hideSystemBarsKeepCustomStatusBar()
        updateStatusBar()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(statusReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(statusReceiver)
        } catch (e: Exception) {
        }
    }
}
