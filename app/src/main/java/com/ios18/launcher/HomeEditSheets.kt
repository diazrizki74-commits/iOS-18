package com.ios18.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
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
import android.widget.TextView
import androidx.cardview.widget.CardView

class HomeEditSheets(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val allApps: () -> List<AppModel>,
    private val hiddenPackages: () -> Set<String>,
    private val onToggleAppHidden: (String, Boolean) -> Unit,
    private val onRebuildHome: () -> Unit,
    private val onRefreshAppearance: () -> Unit,
    private val onOpenGridSettings: () -> Unit,
    private val onOpenSearchPillSettings: () -> Unit
) {

    private val dp = activity.resources.displayMetrics.density
    private val iosSpring = PathInterpolator(0.32f, 0.72f, 0f, 1f)
    private var activeOverlay: View? = null
    private var activeSheetView: View? = null
    private var activeFloatingCard: View? = null

    val isShowing: Boolean
        get() = activeOverlay != null

    fun dismiss() {
        val v = activeOverlay ?: return
        val sheet = activeSheetView
        val floating = activeFloatingCard
        activeOverlay = null
        activeSheetView = null
        activeFloatingCard = null

        sheet?.animate()?.cancel()
        sheet?.animate()
            ?.translationY(px(280).toFloat())
            ?.alpha(0f)
            ?.setDuration(200)
            ?.setInterpolator(iosSpring)
            ?.start()

        floating?.animate()?.cancel()
        floating?.animate()
            ?.translationY(px(22).toFloat())
            ?.scaleX(0.90f)
            ?.scaleY(0.90f)
            ?.alpha(0f)
            ?.setDuration(180)
            ?.setInterpolator(iosSpring)
            ?.start()

        v.animate().cancel()
        v.animate()
            .alpha(0f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                (v.parent as? ViewGroup)?.removeView(v)
            }
            .start()
    }

    private fun dismissImmediate() {
        val v = activeOverlay ?: return
        activeOverlay = null
        activeSheetView = null
        activeFloatingCard = null
        v.animate().cancel()
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun glass(fillHex: String, radiusDp: Float, strokeHex: String = "#59FFFFFF"): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke(px(1).coerceAtLeast(1), Color.parseColor(strokeHex))
            cornerRadius = radiusDp * dp
        }

    private fun attachBounce(target: View, pressedScale: Float = 0.93f) {
        target.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(95)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(230)
                        .setInterpolator(OvershootInterpolator(1.35f))
                        .start()
                }
            }
            false
        }
    }

    private fun attachOverlay(backdropColor: String = "#33000000", animateFade: Boolean = true): FrameLayout {
        if (animateFade) dismiss() else dismissImmediate()
        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor(backdropColor))
            alpha = if (animateFade) 0f else 1f
            isClickable = true
            setOnClickListener { dismiss() }
        }
        host.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        activeOverlay = overlay
        if (animateFade) {
            overlay.animate()
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        return overlay
    }

    // =====================================================================
    // 1. POPUP KACA "HOME" (Kisi layar, Icon look, Search Pill, Add app)
    // =====================================================================

    fun showHomeFloatingMenu() {
        val overlay = attachOverlay("#26000000")

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glass("#B33D587A", 32f, "#73FFFFFF")
            setPadding(px(10), px(14), px(10), px(14))
            isClickable = true
        }

        card.addView(homePopupItem("Kisi layar", android.R.drawable.ic_dialog_dialer) {
            dismiss()
            onOpenGridSettings()
        })
        card.addView(homePopupItem("Icon look", android.R.drawable.ic_menu_edit) {
            showIconLookSubmenu()
        })
        card.addView(homePopupItem("Search Pill", android.R.drawable.ic_menu_search) {
            dismiss()
            onOpenSearchPillSettings()
        })
        card.addView(homePopupItem("Add app", android.R.drawable.ic_input_add) {
            showAddAppSubmenu()
        })

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            marginStart = px(14)
            marginEnd = px(14)
            bottomMargin = px(112)
        }
        overlay.addView(card, lp)
        activeFloatingCard = card

        card.translationY = px(28).toFloat()
        card.scaleX = 0.88f
        card.scaleY = 0.88f
        card.alpha = 0f
        card.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(290)
            .setInterpolator(OvershootInterpolator(1.22f))
            .start()
    }

    private fun homePopupItem(label: String, iconRes: Int, onClick: () -> Unit): LinearLayout {
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(px(4), px(4), px(4), px(4))
            setOnClickListener { onClick() }
        }
        val badge = FrameLayout(activity).apply {
            background = glass("#47FFFFFF", 14f, "#59FFFFFF")
            layoutParams = LinearLayout.LayoutParams(px(44), px(44))
        }
        val iv = ImageView(activity).apply {
            setImageResource(iconRes)
            setColorFilter(Color.WHITE)
            setPadding(px(10), px(10), px(10), px(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        badge.addView(iv)

        val tv = TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, px(6), 0, 0)
        }
        col.addView(badge)
        col.addView(tv)
        attachBounce(col, 0.90f)
        return col
    }

    // ---------- Submenu: Icon look ----------

    private fun showIconLookSubmenu(animateEntrance: Boolean = true) {
        val overlay = attachOverlay("#59000000", animateEntrance)
        val sheet = createBottomSheetContainer(
            overlay,
            "Icon Look",
            "Pilih gaya ikon iOS 18 di Home",
            animateEntrance
        )

        val modes = listOf("Light", "Dark", "Tinted")
        val modeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, px(14))
        }
        modes.forEachIndexed { idx, name ->
            val active = prefs.iconThemeMode == idx
            val btn = TextView(activity).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = glass(if (active) "#FF0A84FF" else "#33FFFFFF", 16f)
                setPadding(0, px(14), 0, px(14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                    if (idx < 2) it.marginEnd = px(8)
                }
                setOnClickListener {
                    prefs.iconThemeMode = idx
                    onRefreshAppearance()
                    showIconLookSubmenu(false)
                }
            }
            attachBounce(btn, 0.94f)
            modeRow.addView(btn)
        }
        sheet.addView(modeRow)

        if (prefs.iconThemeMode == 2) {
            val colors = listOf("#38BDF8", "#0A84FF", "#A855F7", "#34D399", "#F43F5E", "#FBBF24")
            val colorRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, px(14))
            }
            for (hex in colors) {
                val c = Color.parseColor(hex)
                val dot = View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(c)
                        if (prefs.tintColor == c) {
                            setStroke(px(3), Color.WHITE)
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36)).also {
                        it.setMargins(px(6), 0, px(6), 0)
                    }
                    setOnClickListener {
                        prefs.tintColor = c
                        onRefreshAppearance()
                        showIconLookSubmenu(false)
                    }
                }
                attachBounce(dot, 0.88f)
                colorRow.addView(dot)
            }
            sheet.addView(colorRow)
        }

        sheet.addView(
            actionRow(
                title = "Ukuran Ikon",
                status = if (prefs.isLargeIcons) "Besar" else "Standar",
                onClick = {
                    prefs.isLargeIcons = !prefs.isLargeIcons
                    onRefreshAppearance()
                    showIconLookSubmenu(false)
                }
            )
        )
    }

    // ---------- Submenu: Add app ----------

    private fun showAddAppSubmenu() {
        val overlay = attachOverlay("#59000000")
        val sheet = createBottomSheetContainer(overlay, "Add App", "Tampilkan atau sembunyikan aplikasi di Home")

        val searchBox = createSearchInput("Cari aplikasi...")
        sheet.addView(searchBox)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(320)
            )
        }
        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(listContainer)
        sheet.addView(scroll)

        fun renderApps(q: String) {
            listContainer.removeAllViews()
            val hidden = hiddenPackages()
            val filtered = allApps().filter {
                q.isBlank() || it.label.contains(q.trim(), ignoreCase = true)
            }
            for (app in filtered) {
                val isHidden = app.packageName in hidden
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = glass("#24FFFFFF", 16f, "#2EFFFFFF")
                    setPadding(px(12), px(10), px(12), px(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).also { it.bottomMargin = px(8) }
                    setOnClickListener {
                        onToggleAppHidden(app.packageName, !isHidden)
                        renderApps((searchBox.tag as? EditText)?.text?.toString() ?: "")
                    }
                }
                attachBounce(row, 0.97f)

                val card = CardView(activity).apply {
                    radius = 10f * dp
                    cardElevation = 0f
                    setCardBackgroundColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                }
                val icon = ImageView(activity).apply {
                    setImageDrawable(app.icon)
                    setPadding(px(3), px(3), px(3), px(3))
                }
                card.addView(icon)

                val name = TextView(activity).apply {
                    text = app.label
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                        it.marginStart = px(12)
                    }
                }

                val badge = TextView(activity).apply {
                    text = if (isHidden) "+ Tambah" else "Di Home"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    background = glass(if (isHidden) "#FF0A84FF" else "#33FFFFFF", 12f)
                    setPadding(px(10), px(5), px(10), px(5))
                }

                row.addView(card)
                row.addView(name)
                row.addView(badge)
                listContainer.addView(row)
            }
        }

        val input = searchBox.tag as EditText
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                renderApps(s?.toString() ?: "")
            }
        })
        renderApps("")
    }

    // =====================================================================
    // 2. BOTTOM SHEET "WIDGET"
    // =====================================================================

    private data class WidgetItem(
        val key: String,
        val title: String,
        val subtitle: String,
        val iconColor: String,
        val symbol: String,
        val isActive: () -> Boolean,
        val toggle: () -> Unit
    )

    fun showWidgetBottomSheet() {
        val overlay = attachOverlay("#59000000")

        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C2434"))
                setStroke(px(1).coerceAtLeast(1), Color.parseColor("#4DFFFFFF"))
                cornerRadii = floatArrayOf(
                    32f * dp, 32f * dp,
                    32f * dp, 32f * dp,
                    0f, 0f,
                    0f, 0f
                )
            }
            setPadding(px(18), px(10), px(18), px(22))
            isClickable = true
        }

        sheet.addView(View(activity).apply {
            background = glass("#66FFFFFF", 3f, "#00000000")
            layoutParams = LinearLayout.LayoutParams(px(42), px(5)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.bottomMargin = px(14)
            }
        })

        val searchWrap = createSearchInput("Search Widgets")
        sheet.addView(searchWrap)

        sheet.addView(TextView(activity).apply {
            text = "Widget"
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(px(4), px(6), px(4), 0)
        })
        sheet.addView(TextView(activity).apply {
            text = "Weather, clocks and your apps"
            setTextColor(Color.parseColor("#A6FFFFFF"))
            textSize = 13f
            setPadding(px(4), px(2), px(4), px(14))
        })

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(360)
            )
        }
        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(listContainer)
        sheet.addView(scroll)

        val widgets = listOf(
            WidgetItem("weather", "Weather", "1 widget • Cuaca & lokasi", "#0A84FF", "☀", { prefs.showWeatherWidget }) {
                prefs.showWeatherWidget = !prefs.showWeatherWidget
            },
            WidgetItem("clock", "Clock", "1 widget • Jam digital iOS", "#2C2C2E", "◷", { prefs.showClockWidget }) {
                prefs.showClockWidget = !prefs.showClockWidget
            },
            WidgetItem("calendar", "Calendar", "1 widget • Tanggal & hari ini", "#FF3B30", "▤", { prefs.showCalendarWidget }) {
                prefs.showCalendarWidget = !prefs.showCalendarWidget
            },
            WidgetItem("music", "Music", "1 widget • Now Playing bar", "#FF2D55", "♫", { prefs.showMusicWidget }) {
                prefs.showMusicWidget = !prefs.showMusicWidget
            },
            WidgetItem("tools", "Tools", "1 widget • Info RAM perangkat", "#5856D6", "⚙", { prefs.showToolsWidget }) {
                prefs.showToolsWidget = !prefs.showToolsWidget
            },
            WidgetItem("battery", "Battery", "1 widget • Persentase baterai real-time", "#34C759", "⚡", { prefs.showBatteryWidget }) {
                prefs.showBatteryWidget = !prefs.showBatteryWidget
            }
        )

        fun renderList(q: String) {
            listContainer.removeAllViews()
            val query = q.trim().lowercase()
            val filtered = widgets.filter {
                query.isEmpty() ||
                    it.title.lowercase().contains(query) ||
                    it.subtitle.lowercase().contains(query)
            }
            for (w in filtered) {
                val active = w.isActive()
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = glass("#1FFFFFFF", 18f, "#26FFFFFF")
                    setPadding(px(12), px(12), px(14), px(12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).also { it.bottomMargin = px(10) }
                    setOnClickListener {
                        w.toggle()
                        onRebuildHome()
                        renderList((searchWrap.tag as? EditText)?.text?.toString() ?: "")
                    }
                }
                attachBounce(row, 0.97f)

                val iconBox = TextView(activity).apply {
                    text = w.symbol
                    textSize = 18f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = glass(w.iconColor, 12f, "#33FFFFFF")
                    layoutParams = LinearLayout.LayoutParams(px(42), px(42))
                }

                val info = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                        it.marginStart = px(14)
                    }
                }
                info.addView(TextView(activity).apply {
                    text = w.title
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                })
                info.addView(TextView(activity).apply {
                    text = w.subtitle
                    setTextColor(Color.parseColor("#99FFFFFF"))
                    textSize = 12f
                })

                val statusPill = TextView(activity).apply {
                    text = if (active) "✓ Terpasang" else "+ Pasang"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    background = glass(if (active) "#FF0A84FF" else "#33FFFFFF", 14f)
                    setPadding(px(12), px(6), px(12), px(6))
                }

                row.addView(iconBox)
                row.addView(info)
                row.addView(statusPill)
                listContainer.addView(row)
            }
        }

        val input = searchWrap.tag as EditText
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                renderList(s?.toString() ?: "")
            }
        })
        renderList("")

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM }
        overlay.addView(sheet, lp)
        activeSheetView = sheet

        sheet.translationY = px(320).toFloat()
        sheet.alpha = 0.35f
        sheet.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(320)
            .setInterpolator(iosSpring)
            .start()
    }

    // ---------- Komponen bantu ----------

    private fun createBottomSheetContainer(
        overlay: FrameLayout,
        title: String,
        subtitle: String,
        animateEntrance: Boolean = true
    ): LinearLayout {
        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C2434"))
                setStroke(px(1).coerceAtLeast(1), Color.parseColor("#4DFFFFFF"))
                cornerRadii = floatArrayOf(
                    32f * dp, 32f * dp,
                    32f * dp, 32f * dp,
                    0f, 0f,
                    0f, 0f
                )
            }
            setPadding(px(18), px(12), px(18), px(26))
            isClickable = true
        }
        sheet.addView(View(activity).apply {
            background = glass("#66FFFFFF", 3f, "#00000000")
            layoutParams = LinearLayout.LayoutParams(px(42), px(5)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.bottomMargin = px(14)
            }
        })
        sheet.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        })
        sheet.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.parseColor("#A6FFFFFF"))
            textSize = 13f
            setPadding(0, px(2), 0, px(12))
        })

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM }
        overlay.addView(sheet, lp)
        activeSheetView = sheet

        if (animateEntrance) {
            sheet.translationY = px(280).toFloat()
            sheet.alpha = 0.4f
            sheet.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(300)
                .setInterpolator(iosSpring)
                .start()
        }
        return sheet
    }

    private fun createSearchInput(hintText: String): LinearLayout {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glass("#2EFFFFFF", 22f, "#40FFFFFF")
            setPadding(px(14), px(0), px(14), px(0))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(44)
            ).also { it.bottomMargin = px(12) }
        }
        val icon = ImageView(activity).apply {
            setImageResource(android.R.drawable.ic_menu_search)
            setColorFilter(Color.parseColor("#CCFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(px(18), px(18))
        }
        val edit = EditText(activity).apply {
            hint = hintText
            setHintTextColor(Color.parseColor("#99FFFFFF"))
            setTextColor(Color.WHITE)
            textSize = 15f
            isSingleLine = true
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).also {
                it.marginStart = px(8)
            }
        }
        wrap.addView(icon)
        wrap.addView(edit)
        wrap.tag = edit
        return wrap
    }

    private fun actionRow(title: String, status: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glass("#24FFFFFF", 16f, "#2EFFFFFF")
            setPadding(px(14), px(14), px(14), px(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
            attachBounce(this, 0.96f)
            addView(TextView(activity).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(activity).apply {
                text = status
                setTextColor(Color.parseColor("#CCFFFFFF"))
                textSize = 13f
            })
        }
}
