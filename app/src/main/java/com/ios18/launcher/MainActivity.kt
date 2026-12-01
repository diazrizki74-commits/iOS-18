package com.ios18.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var recyclerApps: RecyclerView
    private lateinit var dockRecycler: RecyclerView
    private lateinit var appAdapter: AppAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var controlCenterOverlay: View
    private lateinit var recentAppsOverlay: View
    private lateinit var recentPager: ViewPager2
    private lateinit var txtClock: TextView
    private lateinit var txtBattery: TextView
    private lateinit var batteryRing: BatteryRingView
    private lateinit var txtWidgetBattery: TextView
    private lateinit var txtWidgetDay: TextView
    private lateinit var txtWidgetDate: TextView

    private val allApps = mutableListOf<AppModel>()
    private val dockApps = mutableListOf<AppModel>()
    private val recentAppsHistory = mutableListOf<AppModel>()
    private var isTorchOn = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateStatusBar()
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
        val spanCount = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) 6 else 4
        (recyclerApps.layoutManager as? GridLayoutManager)?.spanCount = spanCount
    }

    private fun initViews() {
        recyclerApps = findViewById(R.id.recyclerApps)
        dockRecycler = findViewById(R.id.dockRecycler)
        controlCenterOverlay = findViewById(R.id.controlCenterOverlay)
        recentAppsOverlay = findViewById(R.id.recentAppsOverlay)
        recentPager = findViewById(R.id.recentPager)
        txtClock = findViewById(R.id.txtStatusClock)
        txtBattery = findViewById(R.id.txtStatusBattery)
        batteryRing = findViewById(R.id.batteryRing)
        txtWidgetBattery = findViewById(R.id.txtWidgetBattery)
        txtWidgetDay = findViewById(R.id.txtWidgetDay)
        txtWidgetDate = findViewById(R.id.txtWidgetDate)

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        recyclerApps.layoutManager = GridLayoutManager(this, if (isLandscape) 6 else 4)
        recyclerApps.setHasFixedSize(true)
        recyclerApps.setItemViewCacheSize(24)

        appAdapter = AppAdapter(
            apps = allApps,
            prefs = prefs,
            onAppClick = { app -> launchApp(app) },
            onAppLongClick = { showCustomizationDialog() }
        )
        recyclerApps.adapter = appAdapter

        dockRecycler.layoutManager = GridLayoutManager(this, 4)
        dockAdapter = AppAdapter(
            apps = dockApps,
            prefs = prefs,
            onAppClick = { app -> launchApp(app) },
            onAppLongClick = { showCustomizationDialog() },
            showLabels = false
        )
        dockRecycler.adapter = dockAdapter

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

        if (prefs.graphicsQuality == 2) {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#66000000"))
        } else {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#D90B0D14"))
        }
    }

    private fun toggleOverlay(target: View, show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blur = show && prefs.graphicsQuality == 2
            recyclerApps.setRenderEffect(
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
        appAdapter.updateData(allApps)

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
    }

    private fun launchApp(app: AppModel) {
        recentAppsHistory.removeAll { it.packageName == app.packageName }
        recentAppsHistory.add(0, app)
        if (recentAppsHistory.size > 10) recentAppsHistory.removeLast()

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
            onAppClick = { app ->
                toggleOverlay(recentAppsOverlay, false)
                launchApp(app)
            },
            onAppLongClick = {}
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
                appAdapter.notifyDataSetChanged()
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
