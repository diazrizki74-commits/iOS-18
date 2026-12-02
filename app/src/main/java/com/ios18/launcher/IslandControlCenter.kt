package com.ios18.launcher

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArrayList

data class IslandMediaState(
    val isPlaying: Boolean = false,
    val title: String = "Not Playing",
    val artist: String = "",
    val albumArt: Bitmap? = null,
    val packageName: String? = null
)

data class IslandNotificationAlert(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val icon: Drawable?,
    val contentIntent: PendingIntent?,
    val timestamp: Long = System.currentTimeMillis()
)

data class IslandBatteryState(
    val level: Int = 100,
    val isCharging: Boolean = false
)

object IslandStateBus {
    interface Listener {
        fun onIslandStateChanged()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()

    @Volatile var mediaState = IslandMediaState()
        private set
    @Volatile var activeAlert: IslandNotificationAlert? = null
        private set
    @Volatile var batteryState = IslandBatteryState()
        private set
    @Volatile var activeMediaController: MediaController? = null
        private set
    @Volatile var isDynamicIslandEnabled: Boolean = true
        private set

    fun addListener(listener: Listener) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun setDynamicIslandEnabled(enabled: Boolean) {
        isDynamicIslandEnabled = enabled
        notifyAllListeners()
    }

    fun updateMedia(state: IslandMediaState, controller: MediaController?) {
        mediaState = state
        activeMediaController = controller
        notifyAllListeners()
    }

    fun pushAlert(alert: IslandNotificationAlert) {
        activeAlert = alert
        notifyAllListeners()
    }

    fun clearAlert() {
        activeAlert = null
        notifyAllListeners()
    }

    fun updateBattery(level: Int, isCharging: Boolean) {
        batteryState = IslandBatteryState(level, isCharging)
        notifyAllListeners()
    }

    fun togglePlayPause() {
        val controller = activeMediaController ?: return
        val controls = controller.transportControls
        if (mediaState.isPlaying) controls.pause() else controls.play()
    }

    fun skipNext() {
        activeMediaController?.transportControls?.skipToNext()
    }

    fun skipPrevious() {
        activeMediaController?.transportControls?.skipToPrevious()
    }

    fun openMediaApp(context: Context) {
        val pkg = mediaState.packageName ?: return
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }
    }

    private fun notifyAllListeners() {
        mainHandler.post {
            for (l in listeners) l.onIslandStateChanged()
        }
    }
}

class IslandNotificationListener : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private var currentController: MediaController? = null

    private val sessionCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = syncMedia()
        override fun onMetadataChanged(metadata: MediaMetadata?) = syncMedia()
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachToPrimaryController(controllers)
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        mediaSessionManager = mgr
        val component = ComponentName(this, IslandNotificationListener::class.java)
        runCatching {
            mgr?.addOnActiveSessionsChangedListener(activeSessionsListener, component)
            attachToPrimaryController(mgr?.getActiveSessions(component))
        }
    }

    override fun onListenerDisconnected() {
        detachController()
        runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener) }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        detachController()
        runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener) }
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val pm = packageManager
        val appName = runCatching {
            val ai = pm.getApplicationInfo(sbn.packageName, 0)
            pm.getApplicationLabel(ai).toString()
        }.getOrDefault(sbn.packageName)

        val icon = runCatching {
            notif.smallIcon?.loadDrawable(this) ?: pm.getApplicationIcon(sbn.packageName)
        }.getOrNull()

        IslandStateBus.pushAlert(
            IslandNotificationAlert(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                title = if (title.isNotEmpty()) title else appName,
                text = text,
                icon = icon,
                contentIntent = notif.contentIntent
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null && IslandStateBus.activeAlert?.key == sbn.key) {
            IslandStateBus.clearAlert()
        }
    }

    private fun attachToPrimaryController(controllers: List<MediaController>?) {
        val chosen = controllers?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers?.firstOrNull()

        if (chosen?.sessionToken == currentController?.sessionToken) {
            syncMedia()
            return
        }
        detachController()
        currentController = chosen
        currentController?.registerCallback(sessionCallback)
        syncMedia()
    }

    private fun detachController() {
        runCatching { currentController?.unregisterCallback(sessionCallback) }
        currentController = null
    }

    private fun syncMedia() {
        val c = currentController
        if (c == null) {
            IslandStateBus.updateMedia(IslandMediaState(), null)
            return
        }
        val meta = c.metadata
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Not Playing"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)

        IslandStateBus.updateMedia(
            IslandMediaState(playing, title, artist, art, c.packageName),
            c
        )
    }
}

class ControlCenterController(
    private val service: AccessibilityService,
    private val onRequestClosePanel: () -> Unit,
    private val onTorchStateChanged: (Boolean) -> Unit
) {
    private val cameraManager = service.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager =
        service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val connectivityManager =
        service.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        service.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val bluetoothAdapter =
        (service.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var backCameraId: String? = null
    var isTorchOn: Boolean = false
        private set

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == backCameraId) {
                isTorchOn = enabled
                onTorchStateChanged(enabled)
            }
        }
    }

    init {
        backCameraId = runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        runCatching { cameraManager.registerTorchCallback(torchCallback, null) }
    }

    fun release() {
        runCatching { cameraManager.unregisterTorchCallback(torchCallback) }
    }

    fun toggleTorch() {
        val id = backCameraId ?: return
        runCatching { cameraManager.setTorchMode(id, !isTorchOn) }
            .onFailure { Toast.makeText(service, "Senter tidak tersedia", Toast.LENGTH_SHORT).show() }
    }

    fun getBrightnessPercent(): Int {
        val raw = runCatching {
            Settings.System.getInt(service.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return ((raw / 255f) * 100f).toInt().coerceIn(2, 100)
    }

    fun setBrightnessPercent(percent: Int) {
        if (!Settings.System.canWrite(service)) {
            openWriteSettingsPermission()
            return
        }
        val value = ((percent.coerceIn(2, 100) / 100f) * 255f).toInt().coerceIn(5, 255)
        runCatching {
            Settings.System.putInt(
                service.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(service.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        }
    }

    fun getVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur.toFloat() / max) * 100f).toInt().coerceIn(0, 100)
    }

    fun setVolumePercent(percent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
    }

    fun isSilentMode(): Boolean = audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL

    fun toggleSilentMode(): Boolean {
        val next = if (audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            AudioManager.RINGER_MODE_VIBRATE
        } else {
            AudioManager.RINGER_MODE_NORMAL
        }
        runCatching { audioManager.ringerMode = next }
        return isSilentMode()
    }

    fun isDndEnabled(): Boolean =
        notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

    fun toggleDnd(filterMode: Int? = null): Boolean {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            openDndPermission()
            return false
        }
        val target = filterMode ?: if (isDndEnabled()) {
            NotificationManager.INTERRUPTION_FILTER_ALL
        } else {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }
        runCatching { notificationManager.setInterruptionFilter(target) }
        return isDndEnabled()
    }

    fun isRotationLocked(): Boolean {
        return runCatching {
            Settings.System.getInt(service.contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 0
        }.getOrDefault(false)
    }

    fun toggleRotationLock(): Boolean {
        if (!Settings.System.canWrite(service)) {
            openWriteSettingsPermission()
            return isRotationLocked()
        }
        val next = if (isRotationLocked()) 1 else 0
        runCatching {
            Settings.System.putInt(service.contentResolver, Settings.System.ACCELEROMETER_ROTATION, next)
        }
        return isRotationLocked()
    }

    fun isWifiEnabled(): Boolean = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)
    fun isBluetoothEnabled(): Boolean = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    fun isAirplaneEnabled(): Boolean {
        return runCatching {
            Settings.Global.getInt(service.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
    }

    fun isCellularConnected(): Boolean {
        return runCatching {
            val net = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        }.getOrDefault(false)
    }

    fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(service, IslandNotificationListener::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            service.contentResolver, "enabled_notification_listeners"
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun canWriteSettings(): Boolean = Settings.System.canWrite(service)
    fun isDndPolicyGranted(): Boolean = notificationManager.isNotificationPolicyAccessGranted

    fun openNotificationListenerPermission() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openWriteSettingsPermission() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${service.packageName}")))
    }

    fun openDndPermission() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    fun openWifiPanel() {
        onRequestClosePanel()
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_WIFI
        } else {
            Settings.ACTION_WIFI_SETTINGS
        }
        launchIntent(Intent(action))
    }

    fun openInternetPanel() {
        onRequestClosePanel()
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        } else {
            Settings.ACTION_DATA_ROAMING_SETTINGS
        }
        launchIntent(Intent(action))
    }

    fun openBluetoothSettings() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    fun openAirplaneSettings() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
    }

    fun openHotspotSettings() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    fun openCamera() {
        onRequestClosePanel()
        launchIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    }

    fun openCalculator() {
        onRequestClosePanel()
        launchIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
    }

    fun openTimer() {
        onRequestClosePanel()
        val intent = Intent(AlarmClock.ACTION_SHOW_TIMERS)
        if (intent.resolveActivity(service.packageManager) != null) {
            launchIntent(intent)
        } else {
            launchIntent(Intent(AlarmClock.ACTION_SET_TIMER))
        }
    }

    fun openSystemSettings() {
        onRequestClosePanel()
        launchIntent(Intent(Settings.ACTION_SETTINGS))
    }

    fun openSystemQuickSettings() {
        onRequestClosePanel()
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
    }

    fun lockScreen() {
        onRequestClosePanel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            Toast.makeText(service, "Lock screen butuh Android 9+", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchIntent(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
    }
}

class IslandControlAccessibilityService : AccessibilityService(), IslandStateBus.Listener {

    private lateinit var wm: WindowManager
    private lateinit var controller: ControlCenterController
    private lateinit var rawPrefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "show_dynamic_island") {
            IslandStateBus.setDynamicIslandEnabled(sp.getBoolean("show_dynamic_island", true))
        }
    }

    private var islandContainer: FrameLayout? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private var isIslandExpanded = false
    private val autoCollapseRunnable = Runnable { setIslandExpanded(false) }

    private var swipeHandle: View? = null
    private var ccOverlay: FrameLayout? = null
    private var ccRootContainer: LinearLayout? = null
    private var isCcOpen = false
    private var isConnectivityExpanded = false
    private var isFocusExpanded = false
    private var isPermissionsExpanded = false

    private var torchBtn: LinearLayout? = null
    private var dndBtn: LinearLayout? = null
    private var rotateBtn: LinearLayout? = null
    private var silentBtn: LinearLayout? = null
    private var wifiDot: View? = null
    private var btDot: View? = null
    private var cellDot: View? = null
    private var airplaneDot: View? = null
    private var mediaTitleTv: TextView? = null
    private var mediaArtistTv: TextView? = null
    private var mediaPlayBtn: TextView? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0) IslandStateBus.updateBattery((level * 100) / scale, charging)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        rawPrefs = getSharedPreferences("ios18_prefs", Context.MODE_PRIVATE)
        rawPrefs.registerOnSharedPreferenceChangeListener(prefListener)

        IslandStateBus.setDynamicIslandEnabled(rawPrefs.getBoolean("show_dynamic_island", true))
        IslandStateBus.addListener(this)

        controller = ControlCenterController(
            service = this,
            onRequestClosePanel = { closeControlCenter() },
            onTorchStateChanged = { handler.post { refreshControlCenterToggles() } }
        )

        ContextCompat.registerReceiver(
            this,
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )

        setupDynamicIslandWindow()
        setupTopRightSwipeHandle()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        IslandStateBus.removeListener(this)
        runCatching { rawPrefs.unregisterOnSharedPreferenceChangeListener(prefListener) }
        runCatching { unregisterReceiver(batteryReceiver) }
        controller.release()
        islandContainer?.let { runCatching { wm.removeView(it) } }
        swipeHandle?.let { runCatching { wm.removeView(it) } }
        ccOverlay?.let { runCatching { wm.removeView(it) } }
        super.onDestroy()
    }

    override fun onIslandStateChanged() {
        val enabled = IslandStateBus.isDynamicIslandEnabled
        islandContainer?.visibility = if (enabled) View.VISIBLE else View.GONE
        if (enabled) {
            if (IslandStateBus.activeAlert != null && !isIslandExpanded && !isCcOpen) {
                setIslandExpanded(true)
                handler.removeCallbacks(autoCollapseRunnable)
                handler.postDelayed(autoCollapseRunnable, 4200)
            } else {
                renderIslandContent()
            }
        }
        if (isCcOpen) refreshControlCenterMedia()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun overlayType(): Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    private fun setupDynamicIslandWindow() {
        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            elevation = dp(10).toFloat()
            visibility = if (IslandStateBus.isDynamicIslandEnabled) View.VISIBLE else View.GONE
            setOnClickListener {
                handler.removeCallbacks(autoCollapseRunnable)
                setIslandExpanded(!isIslandExpanded)
            }
            setOnLongClickListener {
                openControlCenter()
                true
            }
        }

        val params = WindowManager.LayoutParams(
            dp(128),
            dp(34),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        islandContainer = container
        islandParams = params
        runCatching { wm.addView(container, params) }
        renderIslandContent()
    }

    private fun setIslandExpanded(expand: Boolean) {
        isIslandExpanded = expand
        val container = islandContainer ?: return
        val params = islandParams ?: return

        val screenW = resources.displayMetrics.widthPixels
        params.width = if (expand) (screenW - dp(24)).coerceAtMost(dp(370)) else dp(132)
        params.height = if (expand) {
            if (IslandStateBus.activeAlert != null || IslandStateBus.mediaState.packageName != null) dp(138) else dp(86)
        } else {
            dp(34)
        }
        (container.background as? GradientDrawable)?.cornerRadius =
            if (expand) dp(30).toFloat() else dp(24).toFloat()

        runCatching { wm.updateViewLayout(container, params) }
        container.scaleX = 0.92f
        container.scaleY = 0.92f
        container.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.1f))
            .start()

        renderIslandContent()
    }

    private fun renderIslandContent() {
        val container = islandContainer ?: return
        container.removeAllViews()
        val alert = IslandStateBus.activeAlert
        val media = IslandStateBus.mediaState
        val bat = IslandStateBus.batteryState

        if (!isIslandExpanded) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(12), 0)
            }
            val leftLabel = TextView(this).apply {
                textSize = 11f
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = when {
                    alert != null -> alert.appName
                    media.isPlaying -> "♫ ${media.title}"
                    else -> ""
                }
            }
            val rightBadge = TextView(this).apply {
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (bat.isCharging) Color.parseColor("#30D158") else Color.parseColor("#AEAEB2"))
                text = if (bat.isCharging) "⚡${bat.level}%" else if (media.isPlaying) "●" else ""
            }
            row.addView(leftLabel)
            row.addView(rightBadge)
            container.addView(row, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }

        if (alert != null) {
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val iconIv = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                setImageDrawable(alert.icon)
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                }
            }
            texts.addView(TextView(this).apply {
                text = alert.title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            texts.addView(TextView(this).apply {
                text = alert.text
                textSize = 12f
                setTextColor(Color.parseColor("#C7C7CC"))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            top.addView(iconIv)
            top.addView(texts)
            root.addView(top)

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(10), 0, 0)
            }
            actions.addView(pillButton("Tutup", "#2C2C2E") {
                IslandStateBus.clearAlert()
                setIslandExpanded(false)
            })
            actions.addView(pillButton("Buka", "#0A84FF") {
                runCatching { alert.contentIntent?.send() }
                IslandStateBus.clearAlert()
                setIslandExpanded(false)
            })
            root.addView(actions)
        } else if (media.packageName != null) {
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val artIv = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2C2C2E"))
                    cornerRadius = dp(10).toFloat()
                }
                media.albumArt?.let { setImageBitmap(it) }
                setOnClickListener {
                    setIslandExpanded(false)
                    IslandStateBus.openMediaApp(this@IslandControlAccessibilityService)
                }
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                }
            }
            info.addView(TextView(this).apply {
                text = media.title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            info.addView(TextView(this).apply {
                text = if (media.artist.isNotEmpty()) media.artist else "Media"
                textSize = 12f
                setTextColor(Color.parseColor("#AEAEB2"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            top.addView(artIv)
            top.addView(info)
            root.addView(top)

            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, 0)
            }
            controls.addView(pillButton("⏮", "#1C1C1E") { IslandStateBus.skipPrevious() })
            controls.addView(pillButton(if (media.isPlaying) "⏸" else "▶", "#0A84FF") {
                IslandStateBus.togglePlayPause()
            })
            controls.addView(pillButton("⏭", "#1C1C1E") { IslandStateBus.skipNext() })
            root.addView(controls)
        } else {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = "Baterai ${bat.level}% ${if (bat.isCharging) "⚡ Mengisi" else ""}"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(pillButton("Control Center", "#0A84FF") {
                setIslandExpanded(false)
                openControlCenter()
            })
            root.addView(row)
        }

        container.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private fun pillButton(label: String, bgHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTopRightSwipeHandle() {
        var downY = 0f
        var triggered = false
        val handle = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = ev.rawY
                        triggered = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!triggered && (ev.rawY - downY) > dp(34)) {
                            triggered = true
                            openControlCenter()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        val params = WindowManager.LayoutParams(
            dp(96),
            dp(28),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        swipeHandle = handle
        runCatching { wm.addView(handle, params) }
    }

    private fun openControlCenter() {
        if (isCcOpen) return
        isCcOpen = true
        isConnectivityExpanded = false
        isFocusExpanded = false
        isPermissionsExpanded = false

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#B80A0C12"))
            setOnClickListener { closeControlCenter() }
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(36))
            setOnClickListener { }
        }
        ccRootContainer = content
        scroll.addView(content)
        overlay.addView(scroll)
        buildControlCenterContent()

        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blurBehindRadius = dp(28)
        }

        ccOverlay = overlay
        runCatching { wm.addView(overlay, params) }

        content.alpha = 0f
        content.translationY = -dp(26).toFloat()
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun closeControlCenter() {
        if (!isCcOpen) return
        isCcOpen = false
        val overlay = ccOverlay ?: return
        ccOverlay = null
        ccRootContainer = null
        overlay.animate()
            .alpha(0f)
            .setDuration(170)
            .withEndAction { runCatching { wm.removeView(overlay) } }
            .start()
    }

    private fun glassCard(radiusDp: Int = 26, fillHex: String = "#522A2D36"): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
    }

    private fun buildControlCenterContent() {
        val root = ccRootContainer ?: return
        root.removeAllViews()

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(14))
        }
        val bat = IslandStateBus.batteryState
        topBar.addView(TextView(this).apply {
            text = "Control Center  •  ${bat.level}%${if (bat.isCharging) " ⚡" else ""}"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#E5E5EA"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(pillButton("🔑 Izin", "#3A3A3C") {
            isPermissionsExpanded = true
            buildControlCenterContent()
        })
        topBar.addView(pillButton("⏻ Lock", "#3A3A3C") { controller.lockScreen() })
        root.addView(topBar)

        if (isPermissionsExpanded) {
            buildExpandedPermissions(root)
            return
        }
        if (isConnectivityExpanded) {
            buildExpandedConnectivity(root)
            return
        }
        if (isFocusExpanded) {
            buildExpandedFocus(root)
            return
        }

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(156)
            ).apply { bottomMargin = dp(14) }
        }
        row1.addView(buildConnectivityCard(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginEnd = dp(7)
        })
        row1.addView(buildMediaCard(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(7)
        })
        root.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(156)
            ).apply { bottomMargin = dp(14) }
        }
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = dp(7)
            }
        }
        dndBtn = buildWideToggle("🌙  Focus / DND") {
            isFocusExpanded = true
            buildControlCenterContent()
        }
        leftCol.addView(dndBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { bottomMargin = dp(7) })

        val qsBtn = buildWideToggle("⚙  Quick Settings") { controller.openSystemQuickSettings() }
        leftCol.addView(qsBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(7) })

        val slidersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(7)
            }
        }
        slidersRow.addView(
            buildVerticalSlider("☀", controller.getBrightnessPercent()) { controller.setBrightnessPercent(it) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(7) }
        )
        slidersRow.addView(
            buildVerticalSlider("🔊", controller.getVolumePercent()) { controller.setVolumePercent(it) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(7) }
        )

        row2.addView(leftCol)
        row2.addView(slidersRow)
        root.addView(row2)

        val grid1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(74)
            ).apply { bottomMargin = dp(12) }
        }
        torchBtn = buildCircleTile("🔦") { controller.toggleTorch() }
        grid1.addView(torchBtn)
        grid1.addView(buildCircleTile("⏱") { controller.openTimer() })
        grid1.addView(buildCircleTile("🧮") { controller.openCalculator() })
        grid1.addView(buildCircleTile("📷") { controller.openCamera() })
        root.addView(grid1)

        val grid2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(74)
            ).apply { bottomMargin = dp(18) }
        }
        rotateBtn = buildCircleTile("🔒") {
            controller.toggleRotationLock()
            refreshControlCenterToggles()
        }
        silentBtn = buildCircleTile("🔔") {
            controller.toggleSilentMode()
            refreshControlCenterToggles()
        }
        grid2.addView(rotateBtn)
        grid2.addView(silentBtn)
        grid2.addView(buildCircleTile("📡") { controller.openInternetPanel() })
        grid2.addView(buildCircleTile("⚙") { controller.openSystemSettings() })
        root.addView(grid2)

        root.addView(TextView(this).apply {
            text = "Ketuk area kosong untuk menutup"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#8E8E93"))
            setOnClickListener { closeControlCenter() }
        })

        refreshControlCenterToggles()
        refreshControlCenterMedia()
    }

    private fun buildExpandedPermissions(root: LinearLayout) {
        root.addView(pillButton("← Kembali", "#3A3A3C") {
            isPermissionsExpanded = false
            buildControlCenterContent()
        })
        val items = listOf(
            Triple(
                "🔔  Akses Notifikasi & Musik",
                if (controller.isNotificationListenerEnabled()) "✅ Aktif" else "❌ Ketuk untuk aktifkan"
            ) { controller.openNotificationListenerPermission() },
            Triple(
                "☀  Ubah Pengaturan Sistem (Brightness & Rotasi)",
                if (controller.canWriteSettings()) "✅ Aktif" else "❌ Ketuk untuk aktifkan"
            ) { controller.openWriteSettingsPermission() },
            Triple(
                "🌙  Izin Jangan Ganggu (Focus / DND)",
                if (controller.isDndPolicyGranted()) "✅ Aktif" else "❌ Ketuk untuk aktifkan"
            ) { controller.openDndPermission() }
        )
        for ((title, sub, action) in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = glassCard(20)
                setPadding(dp(18), dp(14), dp(18), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
                setOnClickListener { action() }
            }
            row.addView(TextView(this).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            row.addView(TextView(this).apply {
                text = sub
                textSize = 12f
                setTextColor(Color.parseColor("#AEAEB2"))
            })
            root.addView(row)
        }
    }

    private fun buildConnectivityCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener {
                isConnectivityExpanded = true
                buildControlCenterContent()
            }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val botRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        airplaneDot = miniConnCircle("✈") { controller.openAirplaneSettings() }
        wifiDot = miniConnCircle("📶") { controller.openWifiPanel() }
        cellDot = miniConnCircle("📡") { controller.openInternetPanel() }
        btDot = miniConnCircle("ᛒ") { controller.openBluetoothSettings() }

        topRow.addView(airplaneDot)
        topRow.addView(wifiDot)
        botRow.addView(cellDot)
        botRow.addView(btDot)
        card.addView(topRow)
        card.addView(botRow)
        return card
    }

    private fun miniConnCircle(symbol: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3A3A3C"))
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun buildExpandedConnectivity(root: LinearLayout) {
        root.addView(pillButton("← Kembali", "#3A3A3C") {
            isConnectivityExpanded = false
            buildControlCenterContent()
        })
        val items = listOf(
            Triple("✈  Airplane Mode", if (controller.isAirplaneEnabled()) "On" else "Off") {
                controller.openAirplaneSettings()
            },
            Triple("📶  Wi-Fi", if (controller.isWifiEnabled()) "On" else "Off") {
                controller.openWifiPanel()
            },
            Triple("📡  Cellular Data", if (controller.isCellularConnected()) "Connected" else "Tap untuk atur") {
                controller.openInternetPanel()
            },
            Triple("ᛒ  Bluetooth", if (controller.isBluetoothEnabled()) "On" else "Off") {
                controller.openBluetoothSettings()
            },
            Triple("🔗  Personal Hotspot", "Tap untuk buka") {
                controller.openHotspotSettings()
            }
        )
        for ((title, sub, action) in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = glassCard(20)
                setPadding(dp(18), dp(14), dp(18), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
                setOnClickListener { action() }
            }
            row.addView(TextView(this).apply {
                text = title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            row.addView(TextView(this).apply {
                text = sub
                textSize = 12f
                setTextColor(Color.parseColor("#AEAEB2"))
            })
            root.addView(row)
        }
    }

    private fun buildExpandedFocus(root: LinearLayout) {
        root.addView(pillButton("← Kembali", "#3A3A3C") {
            isFocusExpanded = false
            buildControlCenterContent()
        })
        val modes = listOf(
            "🌙  Do Not Disturb" to NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            "🔕  Total Silence" to NotificationManager.INTERRUPTION_FILTER_NONE,
            "🔔  Matikan Focus (Normal)" to NotificationManager.INTERRUPTION_FILTER_ALL
        )
        for ((label, filter) in modes) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = glassCard(20)
                setPadding(dp(18), dp(16), dp(18), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
                setOnClickListener {
                    controller.toggleDnd(filter)
                    isFocusExpanded = false
                    buildControlCenterContent()
                }
            }
            row.addView(TextView(this).apply {
                text = label
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            root.addView(row)
        }
    }

    private fun buildMediaCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            setPadding(dp(14), dp(14), dp(14), dp(12))
            setOnClickListener {
                closeControlCenter()
                IslandStateBus.openMediaApp(this@IslandControlAccessibilityService)
            }
        }
        mediaTitleTv = TextView(this).apply {
            text = "Not Playing"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaArtistTv = TextView(this).apply {
            text = ""
            textSize = 12f
            setTextColor(Color.parseColor("#AEAEB2"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(4) }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controls.addView(TextView(this).apply {
            text = "⏮"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { IslandStateBus.skipPrevious() }
        })
        mediaPlayBtn = TextView(this).apply {
            text = "▶"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { IslandStateBus.togglePlayPause() }
        }
        controls.addView(mediaPlayBtn)
        controls.addView(TextView(this).apply {
            text = "⏭"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { IslandStateBus.skipNext() }
        })

        card.addView(mediaTitleTv)
        card.addView(mediaArtistTv)
        card.addView(controls)
        return card
    }

    private fun buildWideToggle(label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(22)
            setPadding(dp(14), 0, dp(14), 0)
            addView(TextView(this@IslandControlAccessibilityService).apply {
                text = label
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildVerticalSlider(
        icon: String,
        initialPercent: Int,
        onPercentChange: (Int) -> Unit
    ): FrameLayout {
        var currentPct = initialPercent.coerceIn(0, 100)
        val container = FrameLayout(this).apply {
            background = glassCard(24, "#4020222A")
            clipToOutline = true
        }
        val fillView = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6FFFFFF"))
                cornerRadius = dp(20).toFloat()
            }
        }
        val iconTv = TextView(this).apply {
            text = icon
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#1C1C1E"))
        }

        fun updateFill(heightPx: Int) {
            if (heightPx <= 0) return
            val fillH = ((currentPct / 100f) * heightPx).toInt().coerceIn(dp(10), heightPx)
            fillView.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, fillH, Gravity.BOTTOM
            )
            iconTv.setTextColor(if (currentPct > 28) Color.parseColor("#1C1C1E") else Color.WHITE)
        }

        container.addView(fillView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(40), Gravity.BOTTOM
        ))
        container.addView(iconTv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44), Gravity.BOTTOM
        ))
        container.post { updateFill(container.height) }

        var startY = 0f
        var startPct = currentPct
        container.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = ev.y
                    startPct = currentPct
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val h = v.height.coerceAtLeast(1)
                    val deltaPct = (((startY - ev.y) / h) * 100f).toInt()
                    currentPct = (startPct + deltaPct).coerceIn(0, 100)
                    updateFill(h)
                    onPercentChange(currentPct)
                    true
                }
                else -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    true
                }
            }
        }
        return container
    }

    private fun buildCircleTile(icon: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            addView(TextView(this@IslandControlAccessibilityService).apply {
                text = icon
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#522A2D36"))
                    setStroke(dp(1), Color.parseColor("#33FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            })
            setOnClickListener { onClick() }
        }
    }

    private fun refreshControlCenterToggles() {
        fun setCircleActive(container: LinearLayout?, active: Boolean, activeColor: String) {
            val tv = container?.getChildAt(0) ?: return
            tv.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (active) activeColor else "#522A2D36"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }
        setCircleActive(torchBtn, controller.isTorchOn, "#0A84FF")
        setCircleActive(rotateBtn, controller.isRotationLocked(), "#FF3B30")
        setCircleActive(silentBtn, controller.isSilentMode(), "#FF9F0A")
        dndBtn?.background = glassCard(22, if (controller.isDndEnabled()) "#995E5CE6" else "#522A2D36")

        fun colorDot(v: View?, active: Boolean, hex: String) {
            (v?.background as? GradientDrawable)?.setColor(
                Color.parseColor(if (active) hex else "#3A3A3C")
            )
        }
        colorDot(airplaneDot, controller.isAirplaneEnabled(), "#FF9F0A")
        colorDot(wifiDot, controller.isWifiEnabled(), "#0A84FF")
        colorDot(cellDot, controller.isCellularConnected(), "#30D158")
        colorDot(btDot, controller.isBluetoothEnabled(), "#0A84FF")
    }

    private fun refreshControlCenterMedia() {
        val m = IslandStateBus.mediaState
        mediaTitleTv?.text = m.title
        mediaArtistTv?.text = m.artist
        mediaPlayBtn?.text = if (m.isPlaying) "⏸" else "▶"
    }
}
