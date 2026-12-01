package com.ios18.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.cardview.widget.CardView

class GridSettingsOverlay(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val blurTargets: List<View>,
    private val homeApps: () -> List<AppModel>,
    private val dockApps: () -> List<AppModel>,
    private val hasWidget: () -> Boolean,
    private val onApplied: () -> Unit
) {
    private val dp = activity.resources.displayMetrics.density
    private val iosSpring = PathInterpolator(0.32f, 0.72f, 0f, 1f)
    private var activeView: View? = null
    private var activePage: View? = null

    val isShowing: Boolean get() = activeView != null

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun applyBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (v in blurTargets) {
                v.setRenderEffect(
                    if (on) RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP) else null
                )
            }
        }
    }

    private fun roundBg(fillHex: String, radiusDp: Float, strokeHex: String? = null, strokeDp: Int = 1) =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = radiusDp * dp
            if (strokeHex != null) setStroke(px(strokeDp).coerceAtLeast(1), Color.parseColor(strokeHex))
        }

    private fun attachBounce(target: View, pressedScale: Float = 0.94f) {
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
                        .setDuration(230)
                        .setInterpolator(OvershootInterpolator(1.35f))
                        .start()
                }
            }
            false
        }
    }

    fun dismiss() {
        val v = activeView ?: return
        val p = activePage
        activeView = null
        activePage = null
        applyBlur(false)

        p?.animate()?.cancel()
        p?.animate()
            ?.translationY(activity.resources.displayMetrics.heightPixels * 0.14f)
            ?.alpha(0f)
            ?.setDuration(220)
            ?.setInterpolator(iosSpring)
            ?.start()

        v.animate().cancel()
        v.animate()
            .alpha(0f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                (v.parent as? ViewGroup)?.removeView(v)
            }
            .start()
    }

    fun show() {
        dismiss()
        applyBlur(true)

        var draftCols = prefs.gridColumns
        var draftRows = prefs.gridRows
        var draftSides = prefs.gridMarginSides
        var draftTop = prefs.gridMarginTop
        var draftBottom = prefs.gridMarginBottom
        var draftAlign = prefs.gridVerticalAlign

        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#990A0C12"))
            alpha = 0f
            isClickable = true
        }

        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(24), 0, px(16))
        }

        // Top Bar
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), 0, px(16), px(10))
        }
        val backBtn = TextView(activity).apply {
            text = "‹"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2EFFFFFF"))
                setStroke(px(1), Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
            setOnClickListener { dismiss() }
        }
        attachBounce(backBtn, 0.90f)

        val title = TextView(activity).apply {
            text = "Kisi layar"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resetBtn = TextView(activity).apply {
            text = "↺"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2EFFFFFF"))
                setStroke(px(1), Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
        }
        attachBounce(resetBtn, 0.90f)

        topBar.addView(backBtn)
        topBar.addView(title)
        topBar.addView(resetBtn)
        page.addView(topBar)

        // Live Mini Phone Preview
        val previewShell = FrameLayout(activity).apply {
            background = wallpaperPreviewDrawable()
            layoutParams = LinearLayout.LayoutParams(px(210), px(330)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = px(12)
            }
        }
        val previewContentWrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val previewDockWrap = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM
                bottomMargin = px(8)
                marginStart = px(8)
                marginEnd = px(8)
            }
        }
        previewShell.addView(previewContentWrap)
        previewShell.addView(previewDockWrap)
        page.addView(previewShell)

        fun bouncePreview() {
            previewShell.animate().cancel()
            previewShell.scaleX = 0.965f
            previewShell.scaleY = 0.965f
            previewShell.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(OvershootInterpolator(1.35f))
                .start()
        }

        fun renderPreview() {
            previewContentWrap.removeAllViews()
            previewDockWrap.removeAllViews()

            val scale = 0.54f
            previewContentWrap.setPadding(
                (draftSides * dp * scale).toInt(),
                (draftTop * dp * scale * 0.55f).toInt(),
                (draftSides * dp * scale).toInt(),
                (draftBottom * dp * scale * 0.55f + px(58)).toInt()
            )
            previewContentWrap.gravity = when (draftAlign) {
                1 -> Gravity.CENTER_VERTICAL
                2 -> Gravity.BOTTOM
                else -> Gravity.TOP
            }

            if (hasWidget()) {
                val wRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        px(64)
                    ).apply { bottomMargin = px(6) }
                }
                repeat(2) { idx ->
                    wRow.addView(TextView(activity).apply {
                        text = if (idx == 0) "KALENDER" else "98%"
                        textSize = if (idx == 0) 9f else 14f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = roundBg("#73000000", 12f, "#33FFFFFF")
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                            if (idx == 0) marginEnd = px(4)
                        }
                    })
                }
                previewContentWrap.addView(wRow)
            }

            val widgetRows = if (hasWidget()) 2 else 0
            val appRows = (draftRows - widgetRows).coerceAtLeast(1)
            val apps = homeApps().take(draftCols * appRows)

            val grid = GridLayout(activity).apply {
                columnCount = draftCols
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val iconPx = when (draftCols) {
                6 -> px(22)
                5 -> px(26)
                else -> px(32)
            }
            for (app in apps) {
                val cell = FrameLayout(activity).apply {
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        setMargins(px(2), px(2), px(2), px(3))
                    }
                }
                val card = CardView(activity).apply {
                    radius = 8f * dp
                    cardElevation = 0f
                    setCardBackgroundColor(Color.WHITE)
                    layoutParams = FrameLayout.LayoutParams(iconPx, iconPx).apply {
                        gravity = Gravity.CENTER
                    }
                }
                card.addView(ImageView(activity).apply {
                    setImageDrawable(app.icon)
                    setPadding(px(2), px(2), px(2), px(2))
                })
                cell.addView(card)
                grid.addView(cell)
            }
            previewContentWrap.addView(grid)

            // Mini Search Pill + Dock
            previewDockWrap.addView(TextView(activity).apply {
                text = "Cari"
                textSize = 8f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = roundBg("#47FFFFFF", 10f, "#4DFFFFFF")
                setPadding(px(10), px(2), px(10), px(2))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(4) }
            })

            val dockRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = roundBg("#47FFFFFF", 16f, "#4DFFFFFF")
                setPadding(px(6), px(4), px(6), px(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for (dApp in dockApps().take(4)) {
                val card = CardView(activity).apply {
                    radius = 8f * dp
                    cardElevation = 0f
                    setCardBackgroundColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(28), px(28)).apply {
                        setMargins(px(4), 0, px(4), 0)
                    }
                }
                card.addView(ImageView(activity).apply {
                    setImageDrawable(dApp.icon)
                    setPadding(px(2), px(2), px(2), px(2))
                })
                dockRow.addView(card)
            }
            previewDockWrap.addView(dockRow)
        }

        // Scrollable Controls
        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val controls = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), 0, px(16), px(12))
        }
        scroll.addView(controls)
        page.addView(scroll)

        fun buildControls() {
            controls.removeAllViews()

            // Card 1: Columns & Rows
            val card1 = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg("#24FFFFFF", 24f, "#2EFFFFFF")
                setPadding(px(16), px(14), px(16), px(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(12) }
            }
            card1.addView(sectionLabel("Columns"))
            card1.addView(segmentedRow(listOf(4, 5, 6), draftCols, { "$it" }) { v ->
                draftCols = v
                renderPreview()
                bouncePreview()
                buildControls()
            })
            card1.addView(sectionLabel("Rows", topPad = 12))
            card1.addView(segmentedRow(listOf(4, 5, 6, 7, 8), draftRows, { "$it" }) { v ->
                draftRows = v
                renderPreview()
                bouncePreview()
                buildControls()
            })
            controls.addView(card1)

            // Card 2: Margins & Vertical position
            val card2 = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg("#24FFFFFF", 24f, "#2EFFFFFF")
                setPadding(px(16), px(14), px(16), px(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(14) }
            }
            card2.addView(TextView(activity).apply {
                text = "Margins"
                setTextColor(Color.parseColor("#B3FFFFFF"))
                textSize = 13f
                setPadding(0, 0, 0, px(10))
            })
            card2.addView(sliderControl("Sides", 0, 64, draftSides) {
                draftSides = it
                renderPreview()
            })
            card2.addView(sliderControl("Top", 0, 96, draftTop) {
                draftTop = it
                renderPreview()
            })
            card2.addView(sliderControl("Bottom", 0, 64, draftBottom) {
                draftBottom = it
                renderPreview()
            })
            card2.addView(sectionLabel("Vertical position", topPad = 12))
            card2.addView(
                segmentedRow(
                    listOf(0, 1, 2),
                    draftAlign,
                    { when (it) { 1 -> "Center"; 2 -> "Bottom"; else -> "Top" } }
                ) { v ->
                    draftAlign = v
                    renderPreview()
                    bouncePreview()
                    buildControls()
                }
            )
            controls.addView(card2)

            // Apply & Batal
            val applyBtn = TextView(activity).apply {
                text = "Apply"
                setTextColor(Color.WHITE)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = roundBg("#FF0A84FF", 22f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    px(48)
                ).apply { bottomMargin = px(8) }
                setOnClickListener {
                    prefs.gridColumns = draftCols
                    prefs.gridRows = draftRows
                    prefs.gridMarginSides = draftSides
                    prefs.gridMarginTop = draftTop
                    prefs.gridMarginBottom = draftBottom
                    prefs.gridVerticalAlign = draftAlign
                    dismiss()
                    onApplied()
                }
            }
            attachBounce(applyBtn, 0.96f)
            controls.addView(applyBtn)

            val cancelBtn = TextView(activity).apply {
                text = "Batal"
                setTextColor(Color.parseColor("#FF0A84FF"))
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, px(8), 0, px(8))
                setOnClickListener { dismiss() }
            }
            attachBounce(cancelBtn, 0.94f)
            controls.addView(cancelBtn)
        }

        resetBtn.setOnClickListener {
            draftCols = 4
            draftRows = 6
            draftSides = 12
            draftTop = 48
            draftBottom = 0
            draftAlign = 0
            renderPreview()
            bouncePreview()
            buildControls()
        }

        renderPreview()
        buildControls()

        root.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        host.addView(root, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        activeView = root
        activePage = page

        val travel = activity.resources.displayMetrics.heightPixels * 0.16f
        page.translationY = travel
        page.alpha = 0f

        root.animate()
            .alpha(1f)
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator())
            .start()
        page.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(320)
            .setInterpolator(iosSpring)
            .start()
    }

    private fun wallpaperPreviewDrawable(): GradientDrawable {
        val colors = when (prefs.wallpaperPreset) {
            1 -> intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#38BDF8"))
            2 -> intArrayOf(Color.parseColor("#7C2D12"), Color.parseColor("#EC4899"))
            3 -> intArrayOf(Color.parseColor("#090D16"), Color.parseColor("#312E81"))
            4 -> intArrayOf(Color.parseColor("#065F46"), Color.parseColor("#0284C7"))
            else -> intArrayOf(Color.parseColor("#1F2937"), Color.parseColor("#0F172A"))
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
            cornerRadius = 26f * dp
            setStroke(px(2), Color.parseColor("#4DFFFFFF"))
        }
    }

    private fun sectionLabel(text: String, topPad: Int = 0): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, px(topPad), 0, px(8))
    }

    private fun <T> segmentedRow(
        options: List<T>,
        selected: T,
        labelOf: (T) -> String,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val wrap = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundBg("#47000000", 18f)
            setPadding(px(4), px(4), px(4), px(4))
        }
        for (opt in options) {
            val active = opt == selected
            val btn = TextView(activity).apply {
                text = labelOf(opt)
                setTextColor(if (active) Color.WHITE else Color.parseColor("#99FFFFFF"))
                textSize = 14f
                typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                gravity = Gravity.CENTER
                if (active) background = roundBg("#47FFFFFF", 14f)
                setPadding(0, px(9), 0, px(9))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onSelect(opt) }
            }
            attachBounce(btn, 0.94f)
            wrap.addView(btn)
        }
        return wrap
    }

    private fun sliderControl(
        label: String,
        minVal: Int,
        maxVal: Int,
        initial: Int,
        onChange: (Int) -> Unit
    ): LinearLayout {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, px(10))
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val titleTv = TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueTv = TextView(activity).apply {
            text = "$initial dp"
            setTextColor(Color.parseColor("#BFFFFFFF"))
            textSize = 13f
        }
        header.addView(titleTv)
        header.addView(valueTv)

        val seek = SeekBar(activity).apply {
            max = (maxVal - minVal).coerceAtLeast(1)
            progress = (initial - minVal).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minVal + p
                    valueTv.text = "$v dp"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        container.addView(header)
        container.addView(seek)
        return container
    }
}
