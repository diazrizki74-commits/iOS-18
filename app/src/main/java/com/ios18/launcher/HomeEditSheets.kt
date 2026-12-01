package com.ios18.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    private val onRefreshAppearance: () -> Unit
) {

    private val dp = activity.resources.displayMetrics.density
    private var activeOverlay: View? = null

    val isShowing: Boolean
        get() = activeOverlay != null

    fun dismiss() {
        val v = activeOverlay ?: return
        activeOverlay = null
        v.animate().alpha(0f).setDuration(150).withEndAction {
            (v.parent as? ViewGroup)?.removeView(v)
        }.start()
    }

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun glass(fillHex: String, radiusDp: Float, strokeHex: String = "#59FFFFFF"): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke(px(1).coerceAtLeast(1), Color.parseColor(strokeHex))
            cornerRadius = radiusDp * dp
        }

    private fun attachOverlay(backdropColor: String = "#33000000"): FrameLayout {
        dismiss()
        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor(backdropColor))
            alpha = 0f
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
        overlay.animate().alpha(1f).setDuration(170).start()
        return overlay
    }

    // =====================================================================
    // 1. POPUP KACA "HOME" (Grid, Icon look, Add app) - seperti menit 00:08
    // =====================================================================

    fun showHomeFloatingMenu() {
        val overlay = attachOverlay("#26000000")

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glass("#B33D587A", 32f, "#73FFFFFF")
            setPadding(px(12), px(14), px(12), px(14))
            isClickable = true
        }

        card.addView(homePopupItem("Grid", android.R.drawable.ic_dialog_dialer) {
            showGridSubmenu()
        })
        card.addView(homePopupItem("Icon look", android.R.drawable.ic_menu_edit) {
            showIconLookSubmenu()
        })
        card.addView(homePopupItem("Add app", android.R.drawable.ic_input_add) {
            showAddAppSubmenu()
        })

        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            marginStart = px(18)
            marginEnd = px(18)
            bottomMargin = px(112)
        }
        overlay.addView(card, lp)

        card.translationY = px(18).toFloat()
        card.animate().translationY(0f).setDuration(180).start()
    }

    private fun homePopupItem(label: String, iconRes: Int, onClick: () -> Unit): LinearLayout {
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(px(6), px(4), px(6), px(4))
            setOnClickListener { onClick() }
        }
        val badge = FrameLayout(activity).apply {
            background = glass("#47FFFFFF", 14f, "#59FFFFFF")
            layoutParams = LinearLayout.LayoutParams(px(46), px(46))
        }
        val iv = ImageView(activity).apply {
            setImageResource(iconRes)
            setColorFilter(Color.WHITE)
            setPadding(px(11), px(11), px(11), px(11))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        badge.addView(iv)

        val tv = TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, px(6), 0, 0)
        }
        col.addView(badge)
        col.addView(tv)
        return col
    }

    // ---------- Submenu: Grid ----------

    private fun showGridSubmenu() {
        val overlay = attachOverlay("#59000000")
        val sheet = createBottomSheetContainer(overlay, "Grid & Tata Letak", "Atur jumlah kolom dan label aplikasi")

        val colsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, px(14))
        }
        for (cols in listOf(4, 5, 6)) {
            val active = prefs.gridColumns == cols
            val btn = TextView(activity).apply {
                text = "$cols Kolom"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = glass(if (active) "#FF0A84FF" else "#33FFFFFF", 16f)
                setPadding(0, px(14), 0, px(14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                    it.marginEnd = if (cols != 6) px(8) else 0
                }
                setOnClickListener {
                    prefs.gridColumns = cols
                    onRebuildHome()
                    showGridSubmenu()
                }
            }
            colsRow.addView(btn)
        }
        sheet.addView(colsRow)

        sheet.addView(
            actionRow(
                title = "Nama Aplikasi di Home",
                status = if (prefs.hideLabels) "Disembunyikan" else "Ditampilkan",
                onClick = {
                    prefs.hideLabels = !prefs.hideLabels
                    onRefreshAppearance()
                    showGridSubmenu()
                }
            )
        )
    }

    // ---------- Submenu: Icon look ----------

    private fun showIconLookSubmenu() {
        val overlay = attachOverlay("#59000000")
        val sheet = createBottomSheetContainer(overlay, "Icon Look", "Pilih gaya ikon iOS 18 di Home")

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
                    showIconLookSubmenu()
                }
            }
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
                        showIconLookSubmenu()
                    }
                }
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
                    showIconLookSubmenu()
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
                        renderApps((searchBox.getTag() as? EditText)?.text?.toString() ?: "")
                    }
                }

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

        val input = searchBox.getTag() as EditText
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
    // 2. BOTTOM SHEET "WIDGET" (Search Widgets + Kategori) - menit 00:10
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

        // Handle bar atas
        sheet.addView(View(activity).apply {
            background = glass("#66FFFFFF", 3f, "#00000000")
            layoutParams = LinearLayout.LayoutParams(px(42), px(5)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.bottomMargin = px(14)
            }
        })

        // Search Widgets
        val searchWrap = createSearchInput("Search Widgets")
        sheet.addView(searchWrap)

        // Judul "Widget"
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
            WidgetItem(
                key = "weather",
                title = "Weather",
                subtitle = "1 widget • Cuaca & lokasi",
                iconColor = "#0A84FF",
                symbol = "☀",
                isActive = { prefs.showWeatherWidget },
                toggle = { prefs.showWeatherWidget = !prefs.showWeatherWidget }
            ),
            WidgetItem(
                key = "clock",
                title = "Clock",
                subtitle = "1 widget • Jam digital iOS",
                iconColor = "#2C2C2E",
                symbol = "🕒",
                isActive = { prefs.showClockWidget },
                toggle = { prefs.showClockWidget = !prefs.showClockWidget }
            ),
            WidgetItem(
                key = "calendar",
                title = "Calendar",
                subtitle = "1 widget • Tanggal & hari ini",
                iconColor = "#FF3B30",
                symbol = "📅",
                isActive = { prefs.showCalendarWidget },
                toggle = { prefs.showCalendarWidget = !prefs.showCalendarWidget }
            ),
            WidgetItem(
                key = "music",
                title = "Music",
                subtitle = "1 widget • Now Playing bar",
                iconColor = "#FF2D55",
                symbol = "♫",
                isActive = { prefs.showMusicWidget },
                toggle = { prefs.showMusicWidget = !prefs.showMusicWidget }
            ),
            WidgetItem(
                key = "tools",
                title = "Tools",
                subtitle = "1 widget • Info RAM perangkat",
                iconColor = "#5856D6",
                symbol = "⚙",
                isActive = { prefs.showToolsWidget },
                toggle = { prefs.showToolsWidget = !prefs.showToolsWidget }
            ),
            WidgetItem(
                key = "battery",
                title = "Battery",
                subtitle = "1 widget • Persentase baterai real-time",
                iconColor = "#34C759",
                symbol = "⚡",
                isActive = { prefs.showBatteryWidget },
                toggle = { prefs.showBatteryWidget = !prefs.showBatteryWidget }
            )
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
                        renderList((searchWrap.getTag() as? EditText)?.text?.toString() ?: "")
                    }
                }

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

        val input = searchWrap.getTag() as EditText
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

        sheet.translationY = px(260).toFloat()
        sheet.animate().translationY(0f).setDuration(220).start()
    }

    // ---------- Komponen bantu sheet ----------

    private fun createBottomSheetContainer(overlay: FrameLayout, title: String, subtitle: String): LinearLayout {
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

        sheet.translationY = px(220).toFloat()
        sheet.animate().translationY(0f).setDuration(200).start()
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
