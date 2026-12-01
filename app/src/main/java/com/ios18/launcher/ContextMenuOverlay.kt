package com.ios18.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView

class ContextMenuOverlay(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val blurTargets: List<View>,
    private val onEditHomeScreen: () -> Unit,
    private val onAppInfo: (AppModel) -> Unit,
    private val onToggleDock: (AppModel) -> Unit,
    private val onSetIconSize: (AppModel, Int) -> Unit,
    private val onRemoveFromHome: (AppModel) -> Unit,
    private val onDeleteApp: (AppModel) -> Unit,
    private val onAddToHome: (AppModel) -> Unit
) {

    private val dp = activity.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val iosSpring = PathInterpolator(0.32f, 0.72f, 0f, 1f)

    private var activeOverlay: View? = null
    private var activePreviewCard: View? = null
    private var activeMenuCard: View? = null
    private var activeSheetCard: View? = null

    val isShowing: Boolean
        get() = activeOverlay != null

    fun dismiss() {
        val v = activeOverlay ?: return
        val preview = activePreviewCard
        val menu = activeMenuCard
        val sheet = activeSheetCard
        activeOverlay = null
        activePreviewCard = null
        activeMenuCard = null
        activeSheetCard = null

        applyBlur(false)

        preview?.animate()?.cancel()
        preview?.animate()
            ?.scaleX(1f)
            ?.scaleY(1f)
            ?.alpha(0f)
            ?.setDuration(160)
            ?.setInterpolator(DecelerateInterpolator())
            ?.start()

        menu?.animate()?.cancel()
        menu?.animate()
            ?.scaleX(0.68f)
            ?.scaleY(0.68f)
            ?.alpha(0f)
            ?.setDuration(170)
            ?.setInterpolator(iosSpring)
            ?.start()

        sheet?.animate()?.cancel()
        sheet?.animate()
            ?.translationY(px(140).toFloat())
            ?.alpha(0f)
            ?.setDuration(190)
            ?.setInterpolator(iosSpring)
            ?.start()

        v.animate().cancel()
        v.animate()
            .alpha(0f)
            .setDuration(180)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                (v.parent as? ViewGroup)?.removeView(v)
            }
            .start()
    }

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun applyBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (target in blurTargets) {
                target.setRenderEffect(
                    if (on) RenderEffect.createBlurEffect(34f, 34f, Shader.TileMode.CLAMP) else null
                )
            }
        }
    }

    private fun roundBg(fillHex: String, radiusDp: Float, strokeHex: String? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = radiusDp * dp
            if (strokeHex != null) {
                setStroke(px(1).coerceAtLeast(1), Color.parseColor(strokeHex))
            }
        }

    // =====================================================================
    // 1. HAPTIC MENU HOME (Menu Putih + Ikon Mengambang + Blur)
    // =====================================================================

    fun showHomeMenu(app: AppModel, anchorView: View, isInDock: Boolean) {
        dismiss()
        applyBlur(true)

        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val screenW = activity.resources.displayMetrics.widthPixels
        val screenH = activity.resources.displayMetrics.heightPixels

        val loc = IntArray(2)
        anchorView.getLocationInWindow(loc)
        val anchorX = loc[0]
        val anchorY = loc[1]
        val anchorW = anchorView.width.coerceAtLeast(px(64))
        val anchorH = anchorView.height.coerceAtLeast(px(64))

        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#4D000000"))
            alpha = 0f
            isClickable = true
            setOnClickListener { dismiss() }
        }

        // Preview ikon mengambang
        val previewCard = CardView(activity).apply {
            radius = 16f * dp
            cardElevation = 12f * dp
            setCardBackgroundColor(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(px(62), px(62)).apply {
                leftMargin = (anchorX + (anchorW - px(62)) / 2).coerceIn(px(14), screenW - px(76))
                topMargin = anchorY.coerceIn(px(28), screenH - px(120))
            }
        }
        previewCard.addView(ImageView(activity).apply {
            setImageDrawable(app.icon)
            setPadding(px(6), px(6), px(6), px(6))
            scaleType = ImageView.ScaleType.CENTER_CROP
        })
        overlay.addView(previewCard)

        // Kartu menu putih melengkung ala iOS
        val menuW = px(252)
        val menuCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#EBEFF2F6", 18f, "#80FFFFFF")
            elevation = 12f * dp
            isClickable = true
            alpha = 0f
        }

        val currentSize = prefs.getIconSizeType(app.packageName)

        menuCard.addView(lightMenuRow("⊞", "Edit Home Screen", false) {
            dismiss()
            onEditHomeScreen()
        })
        menuCard.addView(lightDivider())
        menuCard.addView(lightMenuRow("ⓘ", "App Info", false) {
            dismiss()
            onAppInfo(app)
        })
        menuCard.addView(lightDivider())
        menuCard.addView(
            lightMenuRow(
                "📱",
                if (isInDock) "Remove from Dock" else "Add to Dock",
                false
            ) {
                dismiss()
                onToggleDock(app)
            }
        )
        menuCard.addView(lightDivider())
        menuCard.addView(
            lightMenuRow("▦", if (currentSize == 1) "Wide icon 2×1 ✓" else "Wide icon 2×1", false) {
                dismiss()
                onSetIconSize(app, if (currentSize == 1) 0 else 1)
            }
        )
        menuCard.addView(lightDivider())
        menuCard.addView(
            lightMenuRow("▦", if (currentSize == 2) "Tall icon 1×2 ✓" else "Tall icon 1×2", false) {
                dismiss()
                onSetIconSize(app, if (currentSize == 2) 0 else 2)
            }
        )
        menuCard.addView(lightDivider())
        menuCard.addView(
            lightMenuRow("▦", if (currentSize == 3) "Large icon 2×2 ✓" else "Large icon 2×2", false) {
                dismiss()
                onSetIconSize(app, if (currentSize == 3) 0 else 3)
            }
        )
        menuCard.addView(lightDivider())
        menuCard.addView(lightMenuRow("⊖", "Remove App", true) {
            dismiss()
            showIosRemoveDialog(app)
        })

        val showAbove = anchorY > screenH * 0.56f
        val menuLeft = (anchorX + anchorW / 2 - menuW / 2).coerceIn(px(16), screenW - menuW - px(16))
        val approxMenuH = px(348)
        val menuTop = if (showAbove) {
            (anchorY - approxMenuH - px(10)).coerceAtLeast(px(36))
        } else {
            (anchorY + anchorH + px(8)).coerceAtMost(screenH - approxMenuH - px(24))
        }

        overlay.addView(
            menuCard,
            FrameLayout.LayoutParams(menuW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = menuLeft
                topMargin = menuTop
            }
        )

        host.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        activeOverlay = overlay
        activePreviewCard = previewCard
        activeMenuCard = menuCard

        overlay.animate()
            .alpha(1f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .start()

        previewCard.animate()
            .scaleX(1.10f)
            .scaleY(1.10f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.6f))
            .start()

        menuCard.post {
            val pivotXPos = (anchorX + anchorW / 2f - menuLeft).coerceIn(0f, menuW.toFloat())
            val pivotYPos = if (showAbove) menuCard.height.toFloat() else 0f
            menuCard.pivotX = pivotXPos
            menuCard.pivotY = pivotYPos
            menuCard.scaleX = 0.45f
            menuCard.scaleY = 0.45f
            menuCard.alpha = 0f
            menuCard.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(290)
                .setInterpolator(OvershootInterpolator(1.18f))
                .start()
        }
    }

    private fun lightMenuRow(
        symbol: String,
        title: String,
        isDestructive: Boolean,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(16), px(13), px(16), px(13))
        setOnClickListener { onClick() }

        val textColor = if (isDestructive) Color.parseColor("#FF3B30") else Color.parseColor("#1C1C1E")
        addView(TextView(activity).apply {
            text = symbol
            textSize = 15f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(24), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        addView(TextView(activity).apply {
            text = title
            textSize = 15f
            setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                it.marginStart = px(12)
            }
        })
    }

    private fun lightDivider(): View = View(activity).apply {
        setBackgroundColor(Color.parseColor("#24000000"))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1).coerceAtLeast(1))
    }

    // =====================================================================
    // 2. DIALOG REMOVE APP ALA iOS
    // =====================================================================

    fun showIosRemoveDialog(app: AppModel) {
        dismiss()
        applyBlur(true)

        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            alpha = 0f
            isClickable = true
            setOnClickListener { dismiss() }
        }

        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
        }

        val topCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundBg("#EB2C2C2E", 16f, "#33FFFFFF")
        }

        topCard.addView(TextView(activity).apply {
            text = "Remove \"${app.label}\"?"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(px(20), px(18), px(20), px(6))
        })

        topCard.addView(TextView(activity).apply {
            text = "Removing from Home screen will keep the app in your App Library."
            setTextColor(Color.parseColor("#B3FFFFFF"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(px(20), 0, px(20), px(16))
        })

        topCard.addView(darkDivider())
        topCard.addView(TextView(activity).apply {
            text = "Remove from Home Screen"
            setTextColor(Color.parseColor("#0A84FF"))
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, px(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                dismiss()
                onRemoveFromHome(app)
            }
        })

        topCard.addView(darkDivider())
        topCard.addView(TextView(activity).apply {
            text = "Delete App"
            setTextColor(Color.parseColor("#FF453A"))
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, px(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                dismiss()
                onDeleteApp(app)
            }
        })

        val cancelCard = TextView(activity).apply {
            text = "Cancel"
            setTextColor(Color.parseColor("#0A84FF"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundBg("#EB2C2C2E", 16f, "#33FFFFFF")
            setPadding(0, px(14), 0, px(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = px(10) }
            setOnClickListener { dismiss() }
        }

        sheet.addView(topCard)
        sheet.addView(cancelCard)

        overlay.addView(
            sheet,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM
                marginStart = px(14)
                marginEnd = px(14)
                bottomMargin = px(22)
            }
        )

        host.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        activeOverlay = overlay
        activeSheetCard = sheet

        sheet.translationY = px(180).toFloat()
        sheet.alpha = 0.4f
        sheet.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(280)
            .setInterpolator(iosSpring)
            .start()
        overlay.animate()
            .alpha(1f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    // =====================================================================
    // 3. MENU GELAP APP LIBRARY + TOAST "added to Home"
    // =====================================================================

    fun showLibraryMenu(app: AppModel, anchorView: View) {
        dismiss()
        applyBlur(true)

        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val screenW = activity.resources.displayMetrics.widthPixels
        val screenH = activity.resources.displayMetrics.heightPixels

        val loc = IntArray(2)
        anchorView.getLocationInWindow(loc)
        val anchorX = loc[0]
        val anchorY = loc[1]
        val anchorW = anchorView.width.coerceAtLeast(px(64))
        val anchorH = anchorView.height.coerceAtLeast(px(64))

        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#66000000"))
            alpha = 0f
            isClickable = true
            setOnClickListener { dismiss() }
        }

        val previewCard = CardView(activity).apply {
            radius = 16f * dp
            cardElevation = 12f * dp
            setCardBackgroundColor(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(px(64), px(64)).apply {
                leftMargin = (anchorX + (anchorW - px(64)) / 2).coerceIn(px(16), screenW - px(80))
                topMargin = anchorY.coerceIn(px(32), screenH - px(140))
            }
        }
        previewCard.addView(ImageView(activity).apply {
            setImageDrawable(app.icon)
            setPadding(px(6), px(6), px(6), px(6))
            scaleType = ImageView.ScaleType.CENTER_CROP
        })
        overlay.addView(previewCard)

        val menuW = px(236)
        val menuCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#EB1C1C1E", 18f, "#33FFFFFF")
            elevation = 12f * dp
            isClickable = true
            alpha = 0f
        }

        menuCard.addView(darkMenuRow("App info", "ⓘ", false) {
            dismiss()
            onAppInfo(app)
        })
        menuCard.addView(darkDivider())
        menuCard.addView(darkMenuRow("Share", "↗", false) {
            dismiss()
            try {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "${app.label} — https://play.google.com/store/apps/details?id=${app.packageName}"
                    )
                }
                activity.startActivity(Intent.createChooser(share, "Share ${app.label}"))
            } catch (_: Exception) {
                // ignore
            }
        })
        menuCard.addView(darkDivider())
        menuCard.addView(darkMenuRow("Add to Home", "⊕", false) {
            dismiss()
            onAddToHome(app)
            showAddedToast(app)
        })
        menuCard.addView(darkDivider())
        menuCard.addView(darkMenuRow("Uninstall", "🗑", true) {
            dismiss()
            onDeleteApp(app)
        })

        val showAbove = anchorY > screenH * 0.56f
        val menuLeft = (anchorX + anchorW / 2 - menuW / 2).coerceIn(px(16), screenW - menuW - px(16))
        val approxMenuH = px(208)
        val menuTop = if (showAbove) {
            (anchorY - approxMenuH - px(10)).coerceAtLeast(px(36))
        } else {
            (anchorY + anchorH + px(8)).coerceAtMost(screenH - approxMenuH - px(24))
        }

        overlay.addView(
            menuCard,
            FrameLayout.LayoutParams(menuW, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = menuLeft
                topMargin = menuTop
            }
        )

        host.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        activeOverlay = overlay
        activePreviewCard = previewCard
        activeMenuCard = menuCard

        overlay.animate()
            .alpha(1f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator())
            .start()

        previewCard.animate()
            .scaleX(1.10f)
            .scaleY(1.10f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.6f))
            .start()

        menuCard.post {
            val pivotXPos = (anchorX + anchorW / 2f - menuLeft).coerceIn(0f, menuW.toFloat())
            val pivotYPos = if (showAbove) menuCard.height.toFloat() else 0f
            menuCard.pivotX = pivotXPos
            menuCard.pivotY = pivotYPos
            menuCard.scaleX = 0.45f
            menuCard.scaleY = 0.45f
            menuCard.alpha = 0f
            menuCard.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(290)
                .setInterpolator(OvershootInterpolator(1.18f))
                .start()
        }
    }

    fun showAddedToast(app: AppModel) {
        val host = activity.findViewById<ViewGroup>(android.R.id.content)
        val pill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg("#EB24262B", 18f, "#33FFFFFF")
            setPadding(px(12), px(10), px(16), px(10))
            alpha = 0f
            translationY = px(28).toFloat()
            scaleX = 0.88f
            scaleY = 0.88f
        }
        val icon = CardView(activity).apply {
            radius = 7f * dp
            cardElevation = 0f
            setCardBackgroundColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(px(24), px(24))
        }
        icon.addView(ImageView(activity).apply {
            setImageDrawable(app.icon)
            setPadding(px(2), px(2), px(2), px(2))
        })
        val label = TextView(activity).apply {
            text = "${app.label} added to Home"
            setTextColor(Color.WHITE)
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.marginStart = px(10) }
        }
        pill.addView(icon)
        pill.addView(label)

        host.addView(
            pill,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = px(112)
                marginStart = px(24)
                marginEnd = px(24)
            }
        )

        pill.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(280)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()

        handler.postDelayed({
            pill.animate()
                .alpha(0f)
                .translationY(px(18).toFloat())
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(220)
                .setInterpolator(iosSpring)
                .withEndAction {
                    (pill.parent as? ViewGroup)?.removeView(pill)
                }
                .start()
        }, 2100L)
    }

    private fun darkMenuRow(title: String, symbol: String, isDestructive: Boolean, onClick: () -> Unit): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), px(13), px(16), px(13))
            setOnClickListener { onClick() }

            val color = if (isDestructive) Color.parseColor("#FF453A") else Color.WHITE
            addView(TextView(activity).apply {
                text = title
                setTextColor(color)
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(activity).apply {
                text = symbol
                setTextColor(color)
                textSize = 16f
            })
        }

    private fun darkDivider(): View = View(activity).apply {
        setBackgroundColor(Color.parseColor("#22FFFFFF"))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1).coerceAtLeast(1))
    }
}
