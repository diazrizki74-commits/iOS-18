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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.cardview.widget.CardView

class SearchPillSettingsOverlay(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val blurTargets: List<View>,
    private val dockApps: () -> List<AppModel>,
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

    private fun roundBg(fillHex: String, radiusDp: Float, strokeHex: String? = null) =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = radiusDp * dp
            if (strokeHex != null) setStroke(px(1).coerceAtLeast(1), Color.parseColor(strokeHex))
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

        var draftSize = prefs.searchPillSize
        var draftOffset = prefs.searchPillHeightOffset
        var draftHeightDp = prefs.searchPillHeightDp
        var draftWidthScale = prefs.searchPillWidthScale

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

        // Header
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
                setColor(Color.parseColor("#2EFFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
            setOnClickListener { dismiss() }
        }
        attachBounce(backBtn, 0.90f)

        val title = TextView(activity).apply {
            text = "Search Pill"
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
            }
            layoutParams = LinearLayout.LayoutParams(px(40), px(40))
        }
        attachBounce(resetBtn, 0.90f)

        topBar.addView(backBtn)
        topBar.addView(title)
        topBar.addView(resetBtn)
        page.addView(topBar)

        // Preview frame
        val previewBox = FrameLayout(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#38BDF8"))
            ).apply {
                cornerRadius = 26f * dp
                setStroke(px(2), Color.parseColor("#4DFFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(220), px(230)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = px(14)
            }
        }
        val previewBottom = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM
                bottomMargin = px(10)
                marginStart = px(10)
                marginEnd = px(10)
            }
        }
        previewBox.addView(previewBottom)
        page.addView(previewBox)

        fun bouncePreview() {
            previewBox.animate().cancel()
            previewBox.scaleX = 0.965f
            previewBox.scaleY = 0.965f
            previewBox.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(OvershootInterpolator(1.35f))
                .start()
        }

        fun renderPreview() {
            previewBottom.removeAllViews()
            val scale = 0.65f
            val pillH = (draftHeightDp * dp * scale).toInt().coerceAtLeast(px(16))
            val pillW = (92 * dp * (draftWidthScale / 100f) * scale).toInt()
            val offsetPx = (draftOffset * dp * scale).toInt()

            val pillRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = offsetPx }
            }
            pillRow.addView(TextView(activity).apply {
                text = "Cari"
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = roundBg("#4DFFFFFF", 20f, "#59FFFFFF")
                layoutParams = LinearLayout.LayoutParams(pillW, pillH)
            })
            pillRow.addView(TextView(activity).apply {
                text = "+"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#4DFFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(pillH, pillH).apply { marginStart = px(6) }
            })
            previewBottom.addView(pillRow)

            val dockRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = roundBg("#47FFFFFF", 18f, "#4DFFFFFF")
                setPadding(px(6), px(5), px(6), px(5))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for (dApp in dockApps().take(4)) {
                val card = CardView(activity).apply {
                    radius = 9f * dp
                    cardElevation = 0f
                    setCardBackgroundColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(32), px(32)).apply {
                        setMargins(px(5), 0, px(5), 0)
                    }
                }
                card.addView(ImageView(activity).apply {
                    setImageDrawable(dApp.icon)
                    setPadding(px(3), px(3), px(3), px(3))
                })
                dockRow.addView(card)
            }
            previewBottom.addView(dockRow)
        }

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
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg("#24FFFFFF", 24f, "#2EFFFFFF")
                setPadding(px(16), px(14), px(16), px(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(14) }
            }

            card.addView(TextView(activity).apply {
                text = "Ukuran Pill"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, px(8))
            })

            val presetWrap = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                background = roundBg("#47000000", 18f)
                setPadding(px(4), px(4), px(4), px(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(14) }
            }
            listOf("Kecil", "Sedang", "Besar").forEachIndexed { idx, label ->
                val active = draftSize == idx
                val segBtn = TextView(activity).apply {
                    text = label
                    setTextColor(if (active) Color.WHITE else Color.parseColor("#99FFFFFF"))
                    textSize = 14f
                    typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    gravity = Gravity.CENTER
                    if (active) background = roundBg("#47FFFFFF", 14f)
                    setPadding(0, px(9), 0, px(9))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        draftSize = idx
                        when (idx) {
                            0 -> { draftWidthScale = 82; draftHeightDp = 24 }
                            2 -> { draftWidthScale = 132; draftHeightDp = 36 }
                            else -> { draftWidthScale = 100; draftHeightDp = 28 }
                        }
                        renderPreview()
                        bouncePreview()
                        buildControls()
                    }
                }
                attachBounce(segBtn, 0.94f)
                presetWrap.addView(segBtn)
            }
            card.addView(presetWrap)

            card.addView(sliderRow("Ketinggian Posisi (dari Dock)", 0, 48, draftOffset, "dp") {
                draftOffset = it
                renderPreview()
            })
            card.addView(sliderRow("Tinggi Pill", 22, 42, draftHeightDp, "dp") {
                draftHeightDp = it
                renderPreview()
            })
            card.addView(sliderRow("Lebar Pill", 70, 160, draftWidthScale, "%") {
                draftWidthScale = it
                renderPreview()
            })

            controls.addView(card)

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
                    prefs.searchPillSize = draftSize
                    prefs.searchPillHeightOffset = draftOffset
                    prefs.searchPillHeightDp = draftHeightDp
                    prefs.searchPillWidthScale = draftWidthScale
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
            draftSize = 1
            draftOffset = 6
            draftHeightDp = 28
            draftWidthScale = 100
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

    private fun sliderRow(
        label: String,
        minVal: Int,
        maxVal: Int,
        initial: Int,
        unit: String,
        onChange: (Int) -> Unit
    ): LinearLayout {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, px(10))
        }
        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(activity).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valTv = TextView(activity).apply {
            text = "$initial $unit"
            setTextColor(Color.parseColor("#BFFFFFFF"))
            textSize = 13f
        }
        top.addView(valTv)

        val seek = SeekBar(activity).apply {
            max = (maxVal - minVal).coerceAtLeast(1)
            progress = (initial - minVal).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minVal + p
                    valTv.text = "$v $unit"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        box.addView(top)
        box.addView(seek)
        return box
    }
}
