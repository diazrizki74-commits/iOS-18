package com.ios18.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
    private var activeView: View? = null

    val isShowing: Boolean
        get() = activeView != null

    fun dismiss() {
        val v = activeView ?: return
        activeView = null
        v.animate().alpha(0f).setDuration(150).withEndAction {
            (v.parent as? ViewGroup)?.removeView(v)
        }.start()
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

    private fun attachGlassOverlay(bgHex: String = "#A6090B10"): FrameLayout {
        dismiss()
        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor(bgHex))
            alpha = 0f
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
        root.animate().alpha(1f).setDuration(180).start()
        return root
    }

    private fun iosSwitch(checked: Boolean): FrameLayout {
        val wrap = FrameLayout(activity).apply {
            background = roundBg(if (checked) "#FF34C759" else "#40FFFFFF", 14f)
            layoutParams = LinearLayout.LayoutParams(px(46), px(27))
            setPadding(px(2), px(2), px(2), px(2))
        }
        val thumb = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            layoutParams = FrameLayout.LayoutParams(px(23), px(23)).apply {
                gravity = if (checked) Gravity.END else Gravity.START
            }
        }
        wrap.addView(thumb)
        return wrap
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
    // 1. HALAMAN PENGATURAN (Frosted Glass iOS Style)
    // =====================================================================

    private data class GlassRow(
        val iconBg: String,
        val symbol: String,
        val title: String,
        val valueText: String? = null,
        val toggle: Boolean? = null,
        val onClick: () -> Unit
    )

    fun showSettings() {
        val root = attachGlassOverlay("#B30B0D14")
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(26), px(16), px(18))
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), 0, 0, px(14))
        }
        header.addView(TextView(activity).apply {
            text = "Pengaturan"
            setTextColor(Color.WHITE)
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(activity).apply {
            text = "‹"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2EFFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(36), px(36))
            setOnClickListener { dismiss() }
        })
        page.addView(header)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        page.addView(scroll)
        root.addView(page)

        // Hero Card
        val hero = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg("#22FFFFFF", 22f, "#26FFFFFF")
            setPadding(px(14), px(14), px(16), px(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = px(14) }
            setOnClickListener { showWallpaperCarousel() }
        }
        hero.addView(TextView(activity).apply {
            text = "iOS\n18"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#4F46E5"))
            ).apply { cornerRadius = 15f * dp }
            layoutParams = LinearLayout.LayoutParams(px(54), px(54))
        })
        val heroTxt = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = px(14) }
        }
        heroTxt.addView(TextView(activity).apply {
            text = "iOS 18 Launcher"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        heroTxt.addView(TextView(activity).apply {
            text = "iOS 18 adalah layar utama Anda"
            setTextColor(Color.parseColor("#A6FFFFFF"))
            textSize = 13f
        })
        hero.addView(heroTxt)
        hero.addView(TextView(activity).apply {
            text = "›"
            textSize = 20f
            setTextColor(Color.parseColor("#66FFFFFF"))
        })
        content.addView(hero)

        val pillLabel = when (prefs.searchPillSize) {
            0 -> "Kecil"
            2 -> "Besar"
            else -> "Sedang"
        }

        val group1 = listOf(
            GlassRow("#8E8E93", "⚙", "Umum", if (getLibMode() == 0) "Kategori" else "A-Z") {
                onToggleLibMode()
                showSettings()
            },
            GlassRow("#5856D6", "✦", "Dynamic Island", toggle = prefs.showDynamicIsland) {
                prefs.showDynamicIsland = !prefs.showDynamicIsland
                onRefreshAll()
                showSettings()
            },
            GlassRow("#0A84FF", "📱", "Bilah Status", toggle = prefs.showStatusBar) {
                prefs.showStatusBar = !prefs.showStatusBar
                onRefreshAll()
                showSettings()
            },
            GlassRow("#34C759", "☁", "Backup and Restore") {
                Toast.makeText(activity, "Konfigurasi tersimpan di perangkat", Toast.LENGTH_SHORT).show()
            },
            GlassRow("#007AFF", "🌐", "Bahasa", if (prefs.appLanguage == "en") "English" else "Indonesia") {
                prefs.appLanguage = if (prefs.appLanguage == "id") "en" else "id"
                onRefreshAll()
                showSettings()
            },
            GlassRow("#5E5CE6", "⊞", "Kisi layar", "${prefs.gridColumns}×${prefs.gridRows}") {
                dismiss()
                onOpenGridSettings()
            },
            GlassRow("#38BDF8", "☀", "Weather", toggle = prefs.showWeatherWidget) {
                prefs.showWeatherWidget = !prefs.showWeatherWidget
                onRefreshAll()
                showSettings()
            }
        )

        val group2 = listOf(
            GlassRow("#FF2D55", "🎨", "Warna dinamis", toggle = prefs.dynamicColors) {
                prefs.dynamicColors = !prefs.dynamicColors
                prefs.iconThemeMode = if (prefs.dynamicColors) 2 else 0
                if (prefs.dynamicColors) {
                    val colors = arrayOf("#38BDF8", "#A855F7", "#34D399", "#F43F5E", "#FBBF24")
                    prefs.tintColor = Color.parseColor(colors.random())
                }
                onRefreshAll()
                showSettings()
            },
            GlassRow("#5856D6", "🖼", "Kaca & Buram", presets.getOrNull(prefs.wallpaperPreset)?.name ?: "Wallpaper") {
                showWallpaperCarousel()
            },
            GlassRow("#FF375F", "✦", "Ikon", when (prefs.iconThemeMode) { 1 -> "Dark"; 2 -> "Tinted"; else -> "Light" }) {
                dismiss()
                onOpenHomeMenu()
            },
            GlassRow("#30B0C7", "🔍", "Search Pill", "${prefs.searchPillHeightOffset}dp • $pillLabel") {
                dismiss()
                onOpenSearchPillSettings()
            },
            GlassRow("#FF9500", "◫", "Widget") {
                dismiss()
                onOpenWidgets()
            },
            GlassRow("#30B0C7", "★", "Library Suggestions", toggle = getLibSuggest()) {
                onToggleLibSuggest()
                showSettings()
            },
            GlassRow("#64D2FF", "✦", "Newly Added Apps", toggle = getLibNew()) {
                onToggleLibNew()
                showSettings()
            },
            GlassRow("#8E8E93", "↺", "Reset Hidden Apps") {
                onResetHiddenApps()
                Toast.makeText(activity, "Semua aplikasi ditampilkan kembali", Toast.LENGTH_SHORT).show()
            }
        )

        for (rows in listOf(group1, group2)) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg("#22FFFFFF", 22f, "#26FFFFFF")
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(14) }
            }
            rows.forEachIndexed { idx, r ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(px(14), px(12), px(14), px(12))
                    setOnClickListener { r.onClick() }
                }
                row.addView(TextView(activity).apply {
                    text = r.symbol
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = roundBg(r.iconBg, 9f)
                    layoutParams = LinearLayout.LayoutParams(px(32), px(32))
                })
                row.addView(TextView(activity).apply {
                    text = r.title
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginStart = px(14) }
                })
                if (r.toggle != null) {
                    row.addView(iosSwitch(r.toggle))
                } else {
                    if (r.valueText != null) {
                        row.addView(TextView(activity).apply {
                            text = r.valueText
                            setTextColor(Color.parseColor("#99FFFFFF"))
                            textSize = 14f
                            setPadding(0, 0, px(6), 0)
                        })
                    }
                    row.addView(TextView(activity).apply {
                        text = "›"
                        textSize = 20f
                        setTextColor(Color.parseColor("#66FFFFFF"))
                    })
                }
                card.addView(row)
                if (idx < rows.lastIndex) {
                    card.addView(View(activity).apply {
                        setBackgroundColor(Color.parseColor("#18FFFFFF"))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            px(1).coerceAtLeast(1)
                        ).apply { marginStart = px(60) }
                    })
                }
            }
            content.addView(card)
        }
    }

    // =====================================================================
    // 2. GALERI WALLPAPER CAROUSEL
    // =====================================================================

    fun showWallpaperCarousel() {
        val root = attachGlassOverlay("#EB121316")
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
        val sysBtn = TextView(activity).apply {
            text = "🖼"
            textSize = 16f
            gravity = Gravity.CENTER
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

        val applyBtn = TextView(activity).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(140), px(42)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.topMargin = px(10)
            }
        }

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
                bottomIcons.addView(TextView(activity).apply {
                    text = "🔦"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#4D000000"))
                    }
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                })
                bottomIcons.addView(View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
                bottomIcons.addView(TextView(activity).apply {
                    text = "📷"
                    textSize = 14f
                    gravity = Gravity.CENTER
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
