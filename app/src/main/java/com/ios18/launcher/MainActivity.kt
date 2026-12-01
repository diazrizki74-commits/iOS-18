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
    private lateinit var appAdapter: AppAdapter
    private lateinit var controlCenterOverlay: View
    private lateinit var recentAppsOverlay: View
    private lateinit var recentPager: ViewPager2
    private lateinit var txtClock: TextView
    private lateinit var txtBattery: TextView

    private val allApps = mutableListOf<AppModel>()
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Pastikan Custom Status Bar & Control Center tetap aktif di mode Landscape
        hideSystemBarsKeepCustomStatusBar()
        val spanCount = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) 6 else 4
        (recyclerApps.layoutManager as? GridLayoutManager)?.spanCount = spanCount
    }

    private fun initViews() {
        recyclerApps = findViewById(R.id.recyclerApps)
        controlCenterOverlay = findViewById(R.id.controlCenterOverlay)
        recentAppsOverlay = findViewById(R.id.recentAppsOverlay)
        recentPager = findViewById(R.id.recentPager)
        txtClock = findViewById(R.id.txtStatusClock)
        txtBattery = findViewById(R.id.txtStatusBattery)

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

        // Buka Control Center dari pojok kanan atas
        findViewById<View>(R.id.btnOpenControlCenter).setOnClickListener {
            toggleOverlay(controlCenterOverlay, true)
        }
        controlCenterOverlay.setOnClickListener {
            toggleOverlay(controlCenterOverlay, false)
        }

        // Kontrol di dalam Control Center iOS 18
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

        // Slider Kecerahan Layar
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

        // Recent Apps Tumpuk khas iOS (Ketuk Home Bar)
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
            0 -> 100L // Low-end optimal
            1 -> 220L // Medium
            else -> 320L // High
        }
        controlCenterOverlay.animate().duration = animDuration
        recentAppsOverlay.animate().duration = animDuration

        // Blur hanya diaktifkan jika grafik High & Android 12+
        if (prefs.graphicsQuality == 2 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#66000000"))
            recyclerApps.setRenderEffect(RenderEffect.createBlurEffect(25f, 25f, Shader.TileMode.CLAMP))
        } else {
            controlCenterOverlay.setBackgroundColor(Color.parseColor("#D90B0D14"))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                recyclerApps.setRenderEffect(null)
            }
        }
    }

    private fun toggleOverlay(target: View, show: Boolean) {
        if (prefs.graphicsQuality == 0) {
            // Tanpa animasi berat untuk HP Low-End
            target.visibility = if (show) View.VISIBLE else View.GONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) recyclerApps.setRenderEffect(null)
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
        registerReceiver(statusReceiver, filter)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(statusReceiver)
    }
}
