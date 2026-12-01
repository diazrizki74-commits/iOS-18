package com.ios18.launcher

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class SettingsAndWallpaperOverlay(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val getLibMode: () -> Int,
    private val getLibSuggest: () -> Boolean,
    private val getLibNew: () -> Boolean,
    private val onToggleLibMode: () -> Unit,
    private val onToggleLibSuggest: () -> Unit,
    private val onToggleLibNew: () -> Unit,
    private val onResetHiddenApps: () -> Unit,
    private val onOpenHomeMenu: () -> Unit,
    private val onOpenWidgets: () -> Unit,
    private val onOpenGridSettings: () -> Unit,
    private val onOpenSearchPillSettings: () -> Unit,
    private val onOpenSystemWallpaper: () -> Unit,
    private val onApplyWallpaper: () -> Unit,
    private val onRefreshAll: () -> Unit
) {

    private val dp = activity.resources.displayMetrics.density
    private val iosSpring = PathInterpolator(0.32f, 0.72f, 0f, 1f)
    private var activeView: View? = null

    val isShowing: Boolean
        get() = activeView != null

    fun dismiss() {
        val v = activeView ?: return
        activeView = null
        val travel = activity.resources.displayMetrics.heightPixels * 0.12f
        v.animate().cancel()
        v.animate()
            .translationY(travel)
            .alpha(0f)
            .setDuration(220)
            .setInterpolator(iosSpring)
            .withEndAction {
                (v.parent as? ViewGroup)?.removeView(v)
            }
            .start()
    }

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun roundBg(
        fillHex: String,
        radiusDp: Float,
        strokeHex: String? = null,
        strokeDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(fillHex))
        cornerRadius = radiusDp * dp
        if (strokeHex != null) {
            setStroke(px(strokeDp).coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun attachBounce(target: View, pressedScale: Float = 0.96f) {
        target.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(90)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220)
                        .setInterpolator(OvershootInterpolator(1.3f))
                        .start()
                }
            }
            false
        }
    }

    private fun attachOverlay(bgHex: String): FrameLayout {
        dismiss()
        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val travel = activity.resources.displayMetrics.heightPixels * 0.14f
        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor(bgHex))
            alpha = 0f
            translationY = travel
            isClickable = true
        }
        host.addView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        activeView = root
        root.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(320)
            .setInterpolator(iosSpring)
            .start()
        return root
    }

    private inner class IosSwitchView(initialChecked: Boolean) : FrameLayout(activity) {
        private var checked = initialChecked
        private var currentTrackColor = Color.parseColor(if (initialChecked) "#FF34C759" else "#FFE9E9EB")
        private val trackDrawable = GradientDrawable().apply {
            cornerRadius = 15f * dp
            setColor(currentTrackColor)
        }
        private val thumb = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            elevation = 2f * dp
            layoutParams = LayoutParams(px(26), px(26)).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            translationX = if (initialChecked) px(20).toFloat() else 0f
        }
        private var trackAnimator: ValueAnimator? = null

        init {
            background = trackDrawable
            layoutParams = LinearLayout.LayoutParams(px(50), px(30))
            setPadding(px(2), px(2), px(2), px(2))
            addView(thumb)
        }

        fun setChecked(newChecked: Boolean, animate: Boolean) {
            if (checked == newChecked) return
            checked = newChecked
            val targetX = if (newChecked) px(20).toFloat() else 0f
            val targetColor = Color.parseColor(if (newChecked) "#FF34C759" else "#FFE9E9EB")

            thumb.animate().cancel()
            trackAnimator?.cancel()

            if (animate) {
                thumb.animate()
                    .translationX(targetX)
                    .setDuration(240)
                    .setInterpolator(iosSpring)
                    .start()
                trackAnimator = ValueAnimator.ofObject(ArgbEvaluator(), currentTrackColor, targetColor).apply {
                    duration = 220
                    addUpdateListener { anim ->
                        val c = anim.animatedValue as Int
                        currentTrackColor = c
                        trackDrawable.setColor(c)
                    }
                    start()
                }
            } else {
                thumb.translationX = targetX
                currentTrackColor = targetColor
                trackDrawable.setColor(targetColor)
            }
        }
    }

    private data class WallpaperPreset(
        val id: Int,
        val name: String,
        val startColor: String,
        val endColor: String
    )

    private val presets = listOf(
        WallpaperPreset(0, "System Wallpaper", "#1F2937", "#0F172A"),
        WallpaperPreset(1, "iOS Blue", "#1D4ED8", "#38BDF8"),
        WallpaperPreset(2, "Sunset Glow", "#7C2D12", "#EC4899"),
        WallpaperPreset(3, "Midnight", "#090D16", "#312E81"),
        WallpaperPreset(4, "Aurora", "#065F46", "#0284C7")
    )

    // =====================================================================
    // 1. HALAMAN PENGATURAN (iOS 18 Solid Light UI + Vector Icons)
    // =====================================================================

    private data class SettingItem(
        val iconBg: String,
        val iconType: String,
        val title: String,
        val valueProvider: (() -> String)? = null,
        val toggleProvider: (() -> Boolean)? = null,
        val onClick: () -> Unit
    )

    fun showSettings() {
        val root = attachOverlay("#FFF2F2F7")
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(22), px(16), px(16))
        }

        // Top Bar "< Home"
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, px(4))
        }
        val backHome = TextView(activity).apply {
            text = "‹ Home"
            setTextColor(Color.parseColor("#FF007AFF"))
            textSize = 17f
            setPadding(0, px(4), px(12), px(4))
            setOnClickListener { dismiss() }
        }
        attachBounce(backHome, 0.92f)
        topBar.addView(backHome)
        page.addView(topBar)

        // Large Bold Title "Pengaturan"
        page.addView(TextView(activity).apply {
            text = "Pengaturan"
            setTextColor(Color.BLACK)
            textSize = 33f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, px(10))
        })

        // iOS Search Bar
        val searchBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg("#FFE3E3E8", 10f)
            setPadding(px(10), 0, px(10), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(36)
            ).apply { bottomMargin = px(14) }
        }
        searchBox.addView(ImageView(activity).apply {
            setImageDrawable(IosGlyphDrawable("search", Color.parseColor("#FF8E8E93")))
            layoutParams = LinearLayout.LayoutParams(px(16), px(16))
        })
        val searchInput = EditText(activity).apply {
            hint = "Search"
            setHintTextColor(Color.parseColor("#FF8E8E93"))
            setTextColor(Color.BLACK)
            textSize = 16f
            isSingleLine = true
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(px(8), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        searchBox.addView(searchInput)
        page.addView(searchBox)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        page.addView(scroll)
        root.addView(page)

        val groups: List<List<SettingItem>> = run {
            val group1 = listOf(
                SettingItem("#5856D6", "island", "Dynamic Island", toggleProvider = { prefs.showDynamicIsland }) {
                    prefs.showDynamicIsland = !prefs.showDynamicIsland
                    onRefreshAll()
                },
                SettingItem("#007AFF", "signal", "Bilah Status", toggleProvider = { prefs.showStatusBar }) {
                    prefs.showStatusBar = !prefs.showStatusBar
                    onRefreshAll()
                },
                SettingItem("#34C759", "cloud", "Backup & Restore") {
                    Toast.makeText(activity, "Konfigurasi tersimpan di perangkat", Toast.LENGTH_SHORT).show()
                },
                SettingItem(
                    "#007AFF",
                    "globe",
                    "Bahasa",
                    valueProvider = { if (prefs.appLanguage == "en") "English" else "Indonesia" }
                ) {
                    prefs.appLanguage = if (prefs.appLanguage == "id") "en" else "id"
                    onRefreshAll()
                },
                SettingItem("#32ADE6", "weather", "Weather Widget", toggleProvider = { prefs.showWeatherWidget }) {
                    prefs.showWeatherWidget = !prefs.showWeatherWidget
                    onRefreshAll()
                }
            )

            val group2 = listOf(
                SettingItem(
                    "#8E8E93",
                    "gear",
                    "Umum & App Library",
                    valueProvider = { if (getLibMode() == 0) "Kategori" else "A-Z" }
                ) {
                    onToggleLibMode()
                },
                SettingItem(
                    "#5856D6",
                    "grid",
                    "Kisi layar",
                    valueProvider = { "${prefs.gridColumns}×${prefs.gridRows}" }
                ) {
                    dismiss()
                    onOpenGridSettings()
                },
                SettingItem(
                    "#30B0C7",
                    "search",
                    "Search Pill",
                    valueProvider = {
                        val pillLabel = when (prefs.searchPillSize) {
                            0 -> "Kecil"
                            2 -> "Besar"
                            else -> "Sedang"
                        }
                        "${prefs.searchPillHeightOffset}dp • $pillLabel"
                    }
                ) {
                    dismiss()
                    onOpenSearchPillSettings()
                },
                SettingItem(
                    "#007AFF",
                    "brush",
                    "Ikon & Tampilan",
                    valueProvider = {
                        when (prefs.iconThemeMode) {
                            1 -> "Dark"
                            2 -> "Tinted"
                            else -> "Light"
                        }
                    }
                ) {
                    dismiss()
                    onOpenHomeMenu()
                },
                SettingItem("#FF2D55", "palette", "Warna dinamis", toggleProvider = { prefs.dynamicColors }) {
                    prefs.dynamicColors = !prefs.dynamicColors
                    prefs.iconThemeMode = if (prefs.dynamicColors) 2 else 0
                    if (prefs.dynamicColors) {
                        val colors = arrayOf("#38BDF8", "#A855F7", "#34D399", "#F43F5E", "#FBBF24")
                        prefs.tintColor = Color.parseColor(colors.random())
                    }
                    onRefreshAll()
                },
                SettingItem(
                    "#AF52DE",
                    "wallpaper",
                    "Wallpaper & Gaya",
                    valueProvider = { presets.getOrNull(prefs.wallpaperPreset)?.name ?: "Wallpaper" }
                ) {
                    showWallpaperCarousel()
                },
                SettingItem("#FF9500", "widget", "Widget") {
                    dismiss()
                    onOpenWidgets()
                },
                SettingItem("#5AC8FA", "sparkle", "Library Suggestions", toggleProvider = { getLibSuggest() }) {
                    onToggleLibSuggest()
                },
                SettingItem("#8E8E93", "reset", "Reset Hidden Apps") {
                    onResetHiddenApps()
                    Toast.makeText(activity, "Semua aplikasi ditampilkan kembali", Toast.LENGTH_SHORT).show()
                }
            )
            listOf(group1, group2)
        }

        val valueBinders = mutableListOf<Pair<TextView, () -> String>>()

        fun renderList(q: String) {
            content.removeAllViews()
            valueBinders.clear()
            val query = q.trim().lowercase()

            // Hero Card (tampil jika tidak sedang mencari)
            if (query.isEmpty()) {
                val hero = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundBg("#FFFFFFFF", 12f)
                    setPadding(px(16), px(12), px(14), px(12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = px(18) }
                    setOnClickListener { showWallpaperCarousel() }
                }
                attachBounce(hero, 0.97f)

                val emblem = FrameLayout(activity).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(Color.parseColor("#D1D1D6"), Color.parseColor("#8E8E93"))
                    ).apply { shape = GradientDrawable.OVAL }
                    layoutParams = LinearLayout.LayoutParams(px(54), px(54))
                    setPadding(px(3), px(3), px(3), px(3))
                }
                val emblemInner = FrameLayout(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#2C2C2E"))
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                emblemInner.addView(ImageView(activity).apply {
                    setImageDrawable(IosGlyphDrawable("gear", Color.parseColor("#E5E5EA")))
                    setPadding(px(11), px(11), px(11), px(11))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
                emblem.addView(emblemInner)
                hero.addView(emblem)

                val heroTxt = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginStart = px(14) }
                }
                heroTxt.addView(TextView(activity).apply {
                    text = "iOS 18 Launcher"
                    setTextColor(Color.BLACK)
                    textSize = 19f
                })
                heroTxt.addView(TextView(activity).apply {
                    text = "Home Layout, Kisi Layar, Wallpaper & Widget"
                    setTextColor(Color.parseColor("#FF8E8E93"))
                    textSize = 13f
                    maxLines = 1
                })
                hero.addView(heroTxt)
                hero.addView(TextView(activity).apply {
                    text = "›"
                    textSize = 20f
                    setTextColor(Color.parseColor("#FFC7C7CC"))
                })
                content.addView(hero)
            }

            for (group in groups) {
                val filtered = group.filter {
                    val vTxt = it.valueProvider?.invoke()
                    query.isEmpty() ||
                        it.title.lowercase().contains(query) ||
                        (vTxt?.lowercase()?.contains(query) == true)
                }
                if (filtered.isEmpty()) continue

                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundBg("#FFFFFFFF", 12f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = px(18) }
                }

                filtered.forEachIndexed { idx, item ->
                    val switchView = item.toggleProvider?.let { provider ->
                        IosSwitchView(provider())
                    }

                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(px(16), px(11), px(14), px(11))
                        setOnClickListener {
                            item.onClick()
                            if (activeView == root) {
                                switchView?.setChecked(item.toggleProvider?.invoke() == true, true)
                                for ((tv, vp) in valueBinders) {
                                    tv.text = vp()
                                }
                            }
                        }
                    }
                    attachBounce(row, 0.98f)

                    // iOS Rounded Square Badge + Custom Vector Drawable (NO EMOJI)
                    val iconBox = FrameLayout(activity).apply {
                        background = roundBg(item.iconBg, 7f)
                        layoutParams = LinearLayout.LayoutParams(px(30), px(30))
                    }
                    iconBox.addView(ImageView(activity).apply {
                        setImageDrawable(IosGlyphDrawable(item.iconType, Color.WHITE))
                        setPadding(px(6), px(6), px(6), px(6))
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    })
                    row.addView(iconBox)

                    row.addView(TextView(activity).apply {
                        text = item.title
                        setTextColor(Color.BLACK)
                        textSize = 16f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            .apply { marginStart = px(14) }
                    })

                    if (switchView != null) {
                        row.addView(switchView)
                    } else {
                        val valueProvider = item.valueProvider
                        if (valueProvider != null) {
                            val valView = TextView(activity).apply {
                                text = valueProvider()
                                setTextColor(Color.parseColor("#FF8E8E93"))
                                textSize = 15f
                                setPadding(0, 0, px(6), 0)
                            }
                            valueBinders.add(valView to valueProvider)
                            row.addView(valView)
                        }
                        row.addView(TextView(activity).apply {
                            text = "›"
                            textSize = 20f
                            setTextColor(Color.parseColor("#FFC7C7CC"))
                        })
                    }

                    card.addView(row)
                    if (idx < filtered.lastIndex) {
                        card.addView(View(activity).apply {
                            setBackgroundColor(Color.parseColor("#FFC6C6C8"))
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                (0.5f * dp).toInt().coerceAtLeast(1)
                            ).apply { marginStart = px(60) }
                        })
                    }
                }

                content.addView(card)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                renderList(s?.toString() ?: "")
            }
        })
        renderList("")
    }

    // =====================================================================
    // Custom SF-Style Vector Icon Drawable (Tanpa Emoji)
    // =====================================================================

    private class IosGlyphDrawable(
        private val type: String,
        private val tintColor: Int
    ) : Drawable() {

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = Paint.Style.FILL
        }

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = bounds.left + w / 2f
            val cy = bounds.top + h / 2f
            val u = minOf(w, h) / 24f
            strokePaint.strokeWidth = 2.0f * u

            when (type) {
                "gear" -> {
                    val outer = 9.2f * u
                    val inner = 6.2f * u
                    canvas.drawCircle(cx, cy, 3.0f * u, strokePaint)
                    canvas.drawCircle(cx, cy, inner, strokePaint)
                    for (i in 0 until 8) {
                        val a = Math.toRadians((i * 45).toDouble())
                        val x1 = cx + (inner * cos(a)).toFloat()
                        val y1 = cy + (inner * sin(a)).toFloat()
                        val x2 = cx + (outer * cos(a)).toFloat()
                        val y2 = cy + (outer * sin(a)).toFloat()
                        canvas.drawLine(x1, y1, x2, y2, strokePaint)
                    }
                }
                "island" -> {
                    val r = RectF(cx - 6.5f * u, cy - 10f * u, cx + 6.5f * u, cy + 10f * u)
                    canvas.drawRoundRect(r, 3f * u, 3f * u, strokePaint)
                    val pill = RectF(cx - 3.2f * u, cy - 7.5f * u, cx + 3.2f * u, cy - 5.5f * u)
                    canvas.drawRoundRect(pill, 1f * u, 1f * u, fillPaint)
                }
                "signal" -> {
                    for (i in 0 until 4) {
                        val bx = cx - 6.5f * u + i * 4.3f * u
                        val topY = cy + 6f * u - (i + 1) * 3.2f * u
                        val r = RectF(bx - 1.2f * u, topY, bx + 1.2f * u, cy + 7.5f * u)
                        canvas.drawRoundRect(r, 0.8f * u, 0.8f * u, fillPaint)
                    }
                }
                "cloud" -> {
                    canvas.drawCircle(cx - 3.5f * u, cy + 1f * u, 4.2f * u, fillPaint)
                    canvas.drawCircle(cx + 1.2f * u, cy - 1.8f * u, 5.2f * u, fillPaint)
                    canvas.drawCircle(cx + 5.2f * u, cy + 1.5f * u, 3.6f * u, fillPaint)
                    val base = RectF(cx - 5f * u, cy + 0.5f * u, cx + 6f * u, cy + 5.2f * u)
                    canvas.drawRoundRect(base, 2f * u, 2f * u, fillPaint)
                }
                "globe" -> {
                    val rad = 8.5f * u
                    canvas.drawCircle(cx, cy, rad, strokePaint)
                    canvas.drawOval(RectF(cx - 4.2f * u, cy - rad, cx + 4.2f * u, cy + rad), strokePaint)
                    canvas.drawLine(cx - rad, cy, cx + rad, cy, strokePaint)
                }
                "grid" -> {
                    val gap = 1.6f * u
                    val sz = 6.5f * u
                    canvas.drawRoundRect(RectF(cx - gap - sz, cy - gap - sz, cx - gap, cy - gap), 1.8f * u, 1.8f * u, fillPaint)
                    canvas.drawRoundRect(RectF(cx + gap, cy - gap - sz, cx + gap + sz, cy - gap), 1.8f * u, 1.8f * u, fillPaint)
                    canvas.drawRoundRect(RectF(cx - gap - sz, cy + gap, cx - gap, cy + gap + sz), 1.8f * u, 1.8f * u, fillPaint)
                    canvas.drawRoundRect(RectF(cx + gap, cy + gap, cx + gap + sz, cy + gap + sz), 1.8f * u, 1.8f * u, fillPaint)
                }
                "weather" -> {
                    canvas.drawCircle(cx - 3f * u, cy - 3.5f * u, 4f * u, fillPaint)
                    canvas.drawCircle(cx - 1.5f * u, cy + 3f * u, 3.5f * u, fillPaint)
                    canvas.drawCircle(cx + 2.8f * u, cy + 1.2f * u, 4.2f * u, fillPaint)
                    canvas.drawCircle(cx + 6f * u, cy + 3.2f * u, 3f * u, fillPaint)
                    canvas.drawRect(cx - 1.5f * u, cy + 2f * u, cx + 6f * u, cy + 6.5f * u, fillPaint)
                }
                "palette" -> {
                    canvas.drawCircle(cx, cy, 8.2f * u, strokePaint)
                    canvas.drawCircle(cx - 3f * u, cy - 2.5f * u, 1.5f * u, fillPaint)
                    canvas.drawCircle(cx + 3f * u, cy - 2.5f * u, 1.5f * u, fillPaint)
                    canvas.drawCircle(cx - 3.5f * u, cy + 2.5f * u, 1.5f * u, fillPaint)
                    canvas.drawCircle(cx + 2.5f * u, cy + 3f * u, 2f * u, fillPaint)
                }
                "wallpaper" -> {
                    for (i in 0 until 6) {
                        val a = Math.toRadians((i * 60).toDouble())
                        val px = cx + (4.2f * u * cos(a)).toFloat()
                        val py = cy + (4.2f * u * sin(a)).toFloat()
                        canvas.drawCircle(px, py, 3.2f * u, strokePaint)
                    }
                    canvas.drawCircle(cx, cy, 2f * u, fillPaint)
                }
                "brush" -> {
                    val p = Path().apply {
                        moveTo(cx - 6f * u, cy + 6f * u)
                        lineTo(cx + 5.5f * u, cy - 5.5f * u)
                        lineTo(cx + 7.5f * u, cy - 3.5f * u)
                        lineTo(cx - 4f * u, cy + 8f * u)
                        close()
                    }
                    canvas.drawPath(p, fillPaint)
                    canvas.drawCircle(cx - 6.5f * u, cy + 6.5f * u, 2.6f * u, fillPaint)
                }
                "search" -> {
                    canvas.drawCircle(cx - 1.8f * u, cy - 1.8f * u, 6.0f * u, strokePaint)
                    canvas.drawLine(cx + 2.6f * u, cy + 2.6f * u, cx + 7.8f * u, cy + 7.8f * u, strokePaint)
                }
                "widget" -> {
                    canvas.drawRoundRect(RectF(cx - 8.5f * u, cy - 8.5f * u, cx - 1f * u, cy + 0.5f * u), 2f * u, 2f * u, fillPaint)
                    canvas.drawRoundRect(RectF(cx + 1.5f * u, cy - 8.5f * u, cx + 8.5f * u, cy + 0.5f * u), 2f * u, 2f * u, strokePaint)
                    canvas.drawRoundRect(RectF(cx - 8.5f * u, cy + 2.8f * u, cx + 8.5f * u, cy + 8.5f * u), 2f * u, 2f * u, fillPaint)
                }
                "sparkle" -> {
                    val p = Path().apply {
                        moveTo(cx, cy - 8.5f * u)
                        lineTo(cx + 2.3f * u, cy - 2.3f * u)
                        lineTo(cx + 8.5f * u, cy)
                        lineTo(cx + 2.3f * u, cy + 2.3f * u)
                        lineTo(cx, cy + 8.5f * u)
                        lineTo(cx - 2.3f * u, cy + 2.3f * u)
                        lineTo(cx - 8.5f * u, cy)
                        lineTo(cx - 2.3f * u, cy - 2.3f * u)
                        close()
                    }
                    canvas.drawPath(p, fillPaint)
                }
                "reset" -> {
                    val r = RectF(cx - 7.2f * u, cy - 7.2f * u, cx + 7.2f * u, cy + 7.2f * u)
                    canvas.drawArc(r, -40f, 280f, false, strokePaint)
                    val ax = cx + 5.2f * u
                    val ay = cy - 5.2f * u
                    val arrow = Path().apply {
                        moveTo(ax + 3f * u, ay - 2f * u)
                        lineTo(ax - 2f * u, ay + 1f * u)
                        lineTo(ax + 3f * u, ay + 3f * u)
                        close()
                    }
                    canvas.drawPath(arrow, fillPaint)
                }
            }
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            fillPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    // =====================================================================
    // 2. GALERI WALLPAPER CAROUSEL
    // =====================================================================

    fun showWallpaperCarousel() {
        val root = attachOverlay("#FF121316")
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(22), 0, px(24))
        }

        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), 0, px(16), px(12))
        }
        val backBtn = TextView(activity).apply {
            text = "‹"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#24262C"))
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
            setOnClickListener { dismiss() }
        }
        attachBounce(backBtn, 0.90f)

        val headerTexts = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                it.marginStart = px(14)
            }
        }
        headerTexts.addView(TextView(activity).apply {
            text = "Wallpaper"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        })
        headerTexts.addView(TextView(activity).apply {
            text = "${presets.size} combinations"
            setTextColor(Color.parseColor("#8CFFFFFF"))
            textSize = 12f
        })
        val sysBtn = ImageView(activity).apply {
            setImageDrawable(IosGlyphDrawable("wallpaper", Color.WHITE))
            setPadding(px(9), px(9), px(9), px(9))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#24262C"))
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
            setOnClickListener {
                dismiss()
                onOpenSystemWallpaper()
            }
        }
        attachBounce(sysBtn, 0.90f)

        topBar.addView(backBtn)
        topBar.addView(headerTexts)
        topBar.addView(sysBtn)
        page.addView(topBar)

        val pager = ViewPager2(activity).apply {
            offscreenPageLimit = 3
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        (pager.getChildAt(0) as? RecyclerView)?.apply {
            clipToPadding = false
            clipChildren = false
            setPadding(px(52), px(8), px(52), px(8))
        }
        pager.setPageTransformer { p, pos ->
            val scale = 1f - 0.10f * abs(pos)
            p.scaleY = scale
            p.scaleX = scale
            p.alpha = 1f - 0.28f * abs(pos).coerceAtMost(1f)
        }

        var selectedPage = prefs.wallpaperPreset.coerceIn(0, presets.lastIndex)

        val customizeBtn = TextView(activity).apply {
            text = "Customize"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundBg("#1F2127", 24f, "#4DFFFFFF")
            layoutParams = LinearLayout.LayoutParams(px(210), px(46)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.topMargin = px(14)
            }
        }
        attachBounce(customizeBtn, 0.93f)

        val applyBtn = TextView(activity).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(140), px(42)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.topMargin = px(10)
            }
        }
        attachBounce(applyBtn, 0.93f)

        fun updateActionButtons(pos: Int) {
            if (pos >= presets.size) {
                customizeBtn.visibility = View.INVISIBLE
                applyBtn.text = "Add"
                applyBtn.setTextColor(Color.BLACK)
                applyBtn.background = roundBg("#FFFFFF", 21f)
            } else {
                customizeBtn.visibility = View.VISIBLE
                val inUse = (pos == prefs.wallpaperPreset)
                applyBtn.text = if (inUse) "✓ In use" else "Apply"
                applyBtn.setTextColor(if (inUse) Color.WHITE else Color.BLACK)
                applyBtn.background = if (inUse) {
                    roundBg("#24262C", 21f, "#40FFFFFF")
                } else {
                    roundBg("#FFFFFF", 21f)
                }
            }
        }

        pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount(): Int = presets.size + 1

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val frame = FrameLayout(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                return object : RecyclerView.ViewHolder(frame) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val box = holder.itemView as FrameLayout
                box.removeAllViews()

                if (position == presets.size) {
                    box.background = roundBg("#1E2025", 28f, "#FF0A84FF", 2)
                    val plus = TextView(activity).apply {
                        text = "+"
                        textSize = 28f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.parseColor("#FF0A84FF"))
                        }
                        layoutParams = FrameLayout.LayoutParams(px(58), px(58)).also {
                            it.gravity = Gravity.CENTER
                        }
                        setOnClickListener {
                            dismiss()
                            onOpenSystemWallpaper()
                        }
                    }
                    attachBounce(plus, 0.90f)
                    box.addView(plus)
                    return
                }

                val preset = presets[position]
                val isActive = position == prefs.wallpaperPreset
                box.background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        Color.parseColor(preset.startColor),
                        Color.parseColor(preset.endColor)
                    )
                ).apply {
                    cornerRadius = 28f * dp
                    setStroke(
                        px(if (isActive) 3 else 1).coerceAtLeast(1),
                        Color.parseColor(if (isActive) "#FF0A84FF" else "#4DFFFFFF")
                    )
                }

                val inner = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(px(16), px(28), px(16), px(20))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }

                val dateStr = SimpleDateFormat("EEE, MMM d", Locale.ENGLISH)
                    .format(Calendar.getInstance().time)
                inner.addView(TextView(activity).apply {
                    text = dateStr
                    setTextColor(Color.parseColor("#E6FFFFFF"))
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                })

                inner.addView(TextClock(activity).apply {
                    format12Hour = "HH:mm"
                    format24Hour = "HH:mm"
                    setTextColor(Color.parseColor("#D9FFFFFF"))
                    textSize = 62f
                    typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                })

                inner.addView(TextView(activity).apply {
                    text = preset.name
                    setTextColor(Color.parseColor("#B3FFFFFF"))
                    textSize = 12f
                    background = roundBg("#33000000", 12f)
                    setPadding(px(12), px(4), px(12), px(4))
                })

                inner.addView(View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
                })

                val bottomIcons = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                bottomIcons.addView(View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#4D000000"))
                    }
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                })
                bottomIcons.addView(View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
                bottomIcons.addView(View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#4D000000"))
                    }
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                })
                inner.addView(bottomIcons)
                box.addView(inner)
            }
        }

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                selectedPage = position
                updateActionButtons(position)
            }
        })

        pager.setCurrentItem(selectedPage, false)
        updateActionButtons(selectedPage)

        customizeBtn.setOnClickListener {
            dismiss()
            onOpenSystemWallpaper()
        }

        applyBtn.setOnClickListener {
            if (selectedPage >= presets.size) {
                dismiss()
                onOpenSystemWallpaper()
            } else {
                prefs.wallpaperPreset = selectedPage
                onApplyWallpaper()
                pager.adapter?.notifyDataSetChanged()
                updateActionButtons(selectedPage)
                Toast.makeText(
                    activity,
                    "Wallpaper \"${presets[selectedPage].name}\" dipasang",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        page.addView(pager)
        page.addView(customizeBtn)
        page.addView(applyBtn)
        root.addView(page)
    }
}
