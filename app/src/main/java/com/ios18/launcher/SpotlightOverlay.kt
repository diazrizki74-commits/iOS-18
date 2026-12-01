package com.ios18.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * Pencarian ala Spotlight iOS: geser turun di Home -> background blur,
 * kartu "Saran", kolom "Cari" di atas keyboard.
 */
class SpotlightOverlay(
    private val activity: Activity,
    private val prefs: LauncherPrefs,
    private val blurTargets: List<View>,
    private val allApps: () -> List<AppModel>,
    private val suggestions: () -> List<AppModel>,
    private val onLaunch: (AppModel, View?) -> Unit
) {

    private val dp = activity.resources.displayMetrics.density
    private val iosSpring = PathInterpolator(0.32f, 0.72f, 0f, 1f)

    private val root = FrameLayout(activity)
    private val content = LinearLayout(activity)
    private val searchBar = LinearLayout(activity)
    private val searchField = EditText(activity)
    private val clearBtn = TextView(activity)

    private var expanded = false
    private var query = ""
    private var currentPad = 0
    var isShowing = false
        private set

    private val detector = GestureDetector(
        activity,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                hide()
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (velocityY < -800f) {
                    hide()
                    return true
                }
                return false
            }
        }
    )

    // Geser kolom pencarian naik mengikuti keyboard
    private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
        val frame = Rect()
        root.getWindowVisibleDisplayFrame(frame)
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        val rootBottom = loc[1] + root.height
        val overlap = (rootBottom - frame.bottom).coerceAtLeast(0)
        val target = if (overlap > px(100)) overlap else 0
        if (target != currentPad) {
            currentPad = target
            root.setPadding(0, 0, 0, target)
        }
    }

    init {
        root.setBackgroundColor(Color.parseColor("#66000000"))
        root.visibility = View.GONE
        root.setOnTouchListener { _, ev -> detector.onTouchEvent(ev) }

        content.orientation = LinearLayout.VERTICAL
        content.setPadding(0, px(48), 0, 0)
        root.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))

        // Kolom pencarian
        searchBar.orientation = LinearLayout.HORIZONTAL
        searchBar.gravity = Gravity.CENTER_VERTICAL
        searchBar.background = pill(Color.parseColor("#47FFFFFF"), 24)
        searchBar.isClickable = true

        val icon = ImageView(activity).apply {
            setImageResource(android.R.drawable.ic_menu_search)
            setColorFilter(Color.WHITE)
        }
        searchBar.addView(
            icon,
            LinearLayout.LayoutParams(px(20), px(20)).also { it.marginStart = px(14) }
        )

        searchField.hint = "Cari"
        searchField.setHintTextColor(Color.parseColor("#CCFFFFFF"))
        searchField.setTextColor(Color.WHITE)
        searchField.textSize = 16f
        searchField.isSingleLine = true
        searchField.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchField.setBackgroundColor(Color.TRANSPARENT)
        searchField.setPadding(0, 0, 0, 0)
        searchBar.addView(
            searchField,
            LinearLayout.LayoutParams(0, MATCH, 1f).also { it.marginStart = px(8) }
        )

        clearBtn.text = "\u2715"
        clearBtn.setTextColor(Color.WHITE)
        clearBtn.textSize = 15f
        clearBtn.setPadding(px(14), px(10), px(14), px(10))
        clearBtn.visibility = View.GONE
        clearBtn.setOnClickListener { searchField.setText("") }
        searchBar.addView(clearBtn, LinearLayout.LayoutParams(WRAP, WRAP))

        root.addView(
            searchBar,
            FrameLayout.LayoutParams(MATCH, px(48)).also {
                it.gravity = Gravity.BOTTOM
                it.setMargins(px(16), 0, px(16), px(16))
            }
        )

        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                clearBtn.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                render()
            }
        })

        // Tombol "Cari" di keyboard: buka hasil teratas, atau cari di web
        searchField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = query.trim()
                if (q.isNotEmpty()) {
                    val top = allApps().firstOrNull { it.label.contains(q, ignoreCase = true) }
                    if (top != null) launch(top) else openWeb(q)
                }
                true
            } else {
                false
            }
        }

        activity.addContentView(root, ViewGroup.LayoutParams(MATCH, MATCH))
    }

    // ---------- Tampil / sembunyi ----------

    fun show() {
        if (isShowing) return
        isShowing = true
        query = ""
        expanded = false
        searchField.setText("")
        render()
        applyBlur(true)

        root.animate().cancel()
        content.animate().cancel()
        searchBar.animate().cancel()

        root.visibility = View.VISIBLE
        root.alpha = 0f

        content.translationY = -px(48).toFloat()
        content.scaleX = 0.94f
        content.scaleY = 0.94f
        content.alpha = 0f

        searchBar.translationY = px(32).toFloat()
        searchBar.scaleX = 0.95f
        searchBar.scaleY = 0.95f
        searchBar.alpha = 0f

        root.animate()
            .alpha(1f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .start()

        content.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(300)
            .setInterpolator(iosSpring)
            .start()

        searchBar.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(300)
            .setInterpolator(iosSpring)
            .start()

        root.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        root.post {
            searchField.requestFocus()
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hide(animate: Boolean = true) {
        if (!isShowing) return
        isShowing = false
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
        if (root.viewTreeObserver.isAlive) {
            root.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
        }
        currentPad = 0
        root.setPadding(0, 0, 0, 0)
        applyBlur(false)

        root.animate().cancel()
        content.animate().cancel()
        searchBar.animate().cancel()

        if (animate) {
            content.animate()
                .translationY(-px(36).toFloat())
                .scaleX(0.95f)
                .scaleY(0.95f)
                .alpha(0f)
                .setDuration(190)
                .setInterpolator(iosSpring)
                .start()

            searchBar.animate()
                .translationY(px(28).toFloat())
                .alpha(0f)
                .setDuration(190)
                .setInterpolator(iosSpring)
                .start()

            root.animate()
                .alpha(0f)
                .setDuration(200)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    root.visibility = View.GONE
                    content.translationY = 0f
                    content.scaleX = 1f
                    content.scaleY = 1f
                    content.alpha = 1f
                    searchBar.translationY = 0f
                    searchBar.scaleX = 1f
                    searchBar.scaleY = 1f
                    searchBar.alpha = 1f
                }
                .start()
        } else {
            root.alpha = 0f
            root.visibility = View.GONE
            content.translationY = 0f
            content.scaleX = 1f
            content.scaleY = 1f
            content.alpha = 1f
            searchBar.translationY = 0f
            searchBar.scaleX = 1f
            searchBar.scaleY = 1f
            searchBar.alpha = 1f
        }
    }

    private fun applyBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (v in blurTargets) {
                v.setRenderEffect(
                    if (on) RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP) else null
                )
            }
        }
    }

    // ---------- Isi ----------

    private fun render() {
        content.removeAllViews()
        val q = query.trim()
        if (q.isEmpty()) {
            val list = suggestions().ifEmpty { allApps() }
            content.addView(appCard("Saran", list, true))
        } else {
            content.addView(webCard(q))
            val matches = allApps()
                .filter { it.label.contains(q, ignoreCase = true) }
                .take(8)
            if (matches.isNotEmpty()) {
                content.addView(appCard("Aplikasi", matches, false))
            }
        }
    }

    private fun attachBounce(touchView: View, animTarget: View, pressedScale: Float = 0.90f) {
        touchView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    animTarget.animate().cancel()
                    animTarget.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(95)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animTarget.animate().cancel()
                    animTarget.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240)
                        .setInterpolator(OvershootInterpolator(1.45f))
                        .start()
                }
            }
            false
        }
    }

    private fun cardParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH, WRAP).also {
            it.setMargins(px(16), 0, px(16), px(14))
        }

    private fun appCard(title: String, apps: List<AppModel>, withToggle: Boolean): View {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = pill(Color.parseColor("#3DFFFFFF"), 22)
            setPadding(px(12), px(10), px(12), px(8))
            layoutParams = cardParams()
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(4), 0, px(4), px(6))
        }
        header.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        })
        if (withToggle && apps.size > 4) {
            header.addView(TextView(activity).apply {
                text = if (expanded) "Tampilkan lebih sedikit" else "Lihat lainnya"
                setTextColor(Color.WHITE)
                textSize = 13f
                setOnClickListener {
                    expanded = !expanded
                    render()
                }
            })
        }
        card.addView(header)

        val shown = if (withToggle && !expanded) apps.take(4) else apps.take(8)
        for (rowApps in shown.chunked(4)) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
            }
            for (a in rowApps) row.addView(appCell(a))
            repeat(4 - rowApps.size) {
                row.addView(View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            card.addView(row)
        }
        return card
    }

    private fun appCell(app: AppModel): View {
        val v = LayoutInflater.from(activity).inflate(R.layout.item_app, null, false)
        v.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        val card = v.findViewById<CardView>(R.id.cardIcon)
        val img = v.findViewById<ImageView>(R.id.imgIcon)
        val label = v.findViewById<TextView>(R.id.txtLabel)
        v.findViewById<View>(R.id.btnRemove).visibility = View.GONE
        label.text = app.label
        label.visibility = View.VISIBLE
        img.setImageDrawable(app.icon)

        when (prefs.iconThemeMode) {
            0 -> {
                card.setCardBackgroundColor(Color.WHITE)
                img.clearColorFilter()
            }
            1 -> {
                card.setCardBackgroundColor(Color.parseColor("#1C1C1E"))
                img.colorFilter = PorterDuffColorFilter(
                    Color.parseColor("#E5E5EA"), PorterDuff.Mode.MULTIPLY
                )
            }
            2 -> {
                card.setCardBackgroundColor(Color.parseColor("#141416"))
                img.colorFilter = PorterDuffColorFilter(prefs.tintColor, PorterDuff.Mode.SRC_ATOP)
            }
        }

        attachBounce(v, card, 0.89f)
        v.setOnClickListener { launch(app, card) }
        return v
    }

    private fun webCard(q: String): View {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            background = pill(Color.parseColor("#47FFFFFF"), 22)
            setPadding(px(14), px(12), px(16), px(12))
            layoutParams = cardParams()
            setOnClickListener { openWeb(q) }
        }
        val badge = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2EFFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(px(30), px(30))
        }
        badge.addView(ImageView(activity).apply {
            setImageResource(android.R.drawable.ic_menu_search)
            setColorFilter(Color.WHITE)
            setPadding(px(6), px(6), px(6), px(6))
        })
        card.addView(badge)
        card.addView(TextView(activity).apply {
            text = "Cari \"$q\" di web"
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 1
            setPadding(px(12), 0, 0, 0)
        })
        attachBounce(card, card, 0.96f)
        return card
    }

    // ---------- Aksi ----------

    private fun launch(app: AppModel, sourceView: View? = null) {
        onLaunch(app, sourceView)
        hide(false)
    }

    private fun openWeb(q: String) {
        hide(false)
        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))
            )
        } catch (e: Exception) {
            // tidak ada browser
        }
    }

    // ---------- Helper ----------

    private fun px(v: Int): Int = (v * dp).toInt()

    private fun pill(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            setStroke(px(1).coerceAtLeast(1), Color.parseColor("#2EFFFFFF"))
            cornerRadius = radiusDp * dp
        }
}
