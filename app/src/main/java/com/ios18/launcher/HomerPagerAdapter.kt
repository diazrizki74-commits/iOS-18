package com.ios18.launcher

import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HomePagerAdapter(
    private var pages: List<List<AppModel>>,
    private val prefs: LauncherPrefs,
    private val spanCount: () -> Int,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onRemoveClick: (AppModel) -> Unit,
    private val onBackgroundLongClick: () -> Unit,
    private val onWidgetAction: (String) -> Unit,
    private val bindLibrary: (View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    class PageHolder(val recycler: RecyclerView) : RecyclerView.ViewHolder(recycler)
    class LibraryHolder(view: View) : RecyclerView.ViewHolder(view)

    var editMode: Boolean = false

    override fun getItemViewType(position: Int): Int =
        if (pages.size > 1 && position == pages.lastIndex) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 1) {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.page_library, parent, false)
            return LibraryHolder(v)
        }
        val density = parent.context.resources.displayMetrics.density
        val rv = RecyclerView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(
                (12 * density).toInt(),
                (6 * density).toInt(),
                (12 * density).toInt(),
                (165 * density).toInt()
            )
        }
        return PageHolder(rv)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is LibraryHolder) {
            bindLibrary(holder.itemView)
            return
        }
        if (holder !is PageHolder) return

        val rv = holder.recycler
        val cols = spanCount()
        val cells = buildCellsForPage(position, pages[position])

        val gridAdapter = HomePageGridAdapter(
            cells = cells,
            prefs = prefs,
            editMode = editMode,
            onAppClick = onAppClick,
            onAppLongClick = onAppLongClick,
            onRemoveClick = onRemoveClick,
            onBackgroundLongClick = onBackgroundLongClick,
            onWidgetAction = onWidgetAction
        )

        val gm = GridLayoutManager(rv.context, cols)
        gm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(pos: Int): Int {
                if (pos !in cells.indices) return 1
                return when (cells[pos]) {
                    is HomeCell.Weather -> if (prefs.showBatteryWidget) cols / 2 else cols
                    is HomeCell.Battery -> if (prefs.showWeatherWidget) cols - (cols / 2) else cols
                    is HomeCell.Music -> cols
                    is HomeCell.App -> 1
                }
            }
        }
        rv.layoutManager = gm
        rv.adapter = gridAdapter
        rv.setOnLongClickListener {
            onBackgroundLongClick()
            true
        }
    }

    private fun buildCellsForPage(position: Int, apps: List<AppModel>): List<HomeCell> {
        val list = mutableListOf<HomeCell>()
        if (position == 0) {
            if (prefs.showWeatherWidget) list.add(HomeCell.Weather)
            if (prefs.showBatteryWidget) list.add(HomeCell.Battery)
            if (prefs.showMusicWidget) list.add(HomeCell.Music)
        }
        apps.forEach { list.add(HomeCell.App(it)) }
        return list
    }

    override fun getItemCount(): Int = pages.size

    fun submit(newPages: List<List<AppModel>>) {
        pages = newPages
        notifyDataSetChanged()
    }

    fun refresh() {
        notifyDataSetChanged()
    }
}

private sealed class HomeCell {
    object Weather : HomeCell()
    object Battery : HomeCell()
    object Music : HomeCell()
    data class App(val app: AppModel) : HomeCell()
}

private class HomePageGridAdapter(
    private val cells: List<HomeCell>,
    private val prefs: LauncherPrefs,
    private val editMode: Boolean,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onRemoveClick: (AppModel) -> Unit,
    private val onBackgroundLongClick: () -> Unit,
    private val onWidgetAction: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
        val btnRemove: View = view.findViewById(R.id.btnRemove)
        var wiggle: ObjectAnimator? = null
    }

    class WidgetHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container) {
        var wiggle: ObjectAnimator? = null
    }

    override fun getItemViewType(position: Int): Int = when (cells[position]) {
        is HomeCell.App -> 0
        is HomeCell.Weather -> 1
        is HomeCell.Battery -> 2
        is HomeCell.Music -> 3
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 0) {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            return AppHolder(v)
        }
        val container = FrameLayout(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clipChildren = false
            clipToPadding = false
        }
        return WidgetHolder(container)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val cell = cells[position]
        if (holder is AppHolder && cell is HomeCell.App) {
            bindApp(holder, cell.app, position)
            return
        }
        if (holder is WidgetHolder) {
            bindWidget(holder, cell, position)
        }
    }

    private fun bindApp(holder: AppHolder, app: AppModel, position: Int) {
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)

        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSizePx = ((if (prefs.isLargeIcons) 66 else 56) * density).toInt()
        holder.cardIcon.layoutParams.width = iconSizePx
        holder.cardIcon.layoutParams.height = iconSizePx
        holder.cardIcon.requestLayout()
        holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density
        holder.txtLabel.visibility =
            if (prefs.isLargeIcons || prefs.hideLabels) View.GONE else View.VISIBLE

        when (prefs.iconThemeMode) {
            0 -> {
                holder.cardIcon.setCardBackgroundColor(Color.WHITE)
                holder.imgIcon.clearColorFilter()
            }
            1 -> {
                holder.cardIcon.setCardBackgroundColor(Color.parseColor("#1C1C1E"))
                holder.imgIcon.colorFilter =
                    PorterDuffColorFilter(Color.parseColor("#E5E5EA"), PorterDuff.Mode.MULTIPLY)
            }
            2 -> {
                holder.cardIcon.setCardBackgroundColor(Color.parseColor("#141416"))
                holder.imgIcon.colorFilter =
                    PorterDuffColorFilter(prefs.tintColor, PorterDuff.Mode.SRC_ATOP)
            }
        }

        holder.wiggle?.cancel()
        holder.wiggle = null
        holder.itemView.rotation = 0f

        if (editMode) {
            holder.btnRemove.visibility = View.VISIBLE
            (holder.btnRemove as? CardView)?.setCardBackgroundColor(Color.parseColor("#CC48484C"))
            holder.btnRemove.translationX = -24f * density
            holder.btnRemove.setOnClickListener { onRemoveClick(app) }
            holder.wiggle = ObjectAnimator.ofFloat(holder.itemView, "rotation", -1.6f, 1.6f).apply {
                duration = 115L + (position % 4) * 12L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = LinearInterpolator()
                start()
            }
        } else {
            holder.btnRemove.visibility = View.GONE
            holder.btnRemove.setOnClickListener(null)
        }

        holder.itemView.setOnClickListener { onAppClick(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClick(app, holder.itemView)
            true
        }
    }

    private fun bindWidget(holder: WidgetHolder, cell: HomeCell, position: Int) {
        val ctx = holder.container.context
        val dp = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        holder.container.removeAllViews()
        holder.wiggle?.cancel()
        holder.wiggle = null
        holder.container.rotation = 0f

        val (widgetKey, style, heightDp) = when (cell) {
            is HomeCell.Weather -> Triple("weather", prefs.weatherStyle, 148)
            is HomeCell.Battery -> Triple("battery", prefs.batteryStyle, 148)
            is HomeCell.Music -> Triple("music", prefs.musicStyle, 76)
            else -> return
        }

        val card = LinearLayout(ctx).apply {
            orientation = if (cell is HomeCell.Music) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (cell is HomeCell.Music) Gravity.CENTER_VERTICAL else Gravity.TOP
            background = glassDrawable(style, dp, 24f)
            setPadding(px(16), px(14), px(16), px(14))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(heightDp)
            ).also {
                it.setMargins(px(5), px(5), px(5), px(7))
            }
            setOnClickListener {
                if (!editMode) handleWidgetClick(ctx, widgetKey)
            }
            setOnLongClickListener {
                onBackgroundLongClick()
                true
            }
        }

        when (cell) {
            is HomeCell.Weather -> {
                val icon = ImageView(ctx).apply {
                    setImageResource(android.R.drawable.ic_menu_mylocation)
                    setColorFilter(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(22), px(22))
                }
                val spacer = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
                }
                val title = TextView(ctx).apply {
                    text = "Weather"
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                }
                val sub = TextView(ctx).apply {
                    text = "Ketuk untuk info lokasi"
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                    setPadding(0, px(2), 0, 0)
                }
                card.addView(icon)
                card.addView(spacer)
                card.addView(title)
                card.addView(sub)
            }

            is HomeCell.Battery -> {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

                val ringWrap = FrameLayout(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(px(48), px(48))
                }
                val ring = BatteryRingView(ctx).apply {
                    level = pct
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                val bolt = TextView(ctx).apply {
                    text = "⚡"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                ringWrap.addView(ring)
                ringWrap.addView(bolt)

                val spacer = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
                }
                val pctText = TextView(ctx).apply {
                    text = "$pct%"
                    setTextColor(Color.WHITE)
                    textSize = 30f
                    typeface = Typeface.DEFAULT_BOLD
                }
                card.addView(ringWrap)
                card.addView(spacer)
                card.addView(pctText)
            }

            is HomeCell.Music -> {
                val art = FrameLayout(ctx).apply {
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#4DFFFFFF"))
                        setStroke(px(1).coerceAtLeast(1), Color.parseColor("#55FFFFFF"))
                        cornerRadius = 12f * dp
                    }
                    layoutParams = LinearLayout.LayoutParams(px(46), px(46))
                }
                val note = TextView(ctx).apply {
                    text = "♫"
                    textSize = 20f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                art.addView(note)

                val info = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .also { it.marginStart = px(12) }
                }
                info.addView(TextView(ctx).apply {
                    text = "Now Playing"
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                })
                info.addView(TextView(ctx).apply {
                    text = "Ketuk untuk putar musik di HP"
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                    maxLines = 1
                })
                card.addView(art)
                card.addView(info)
            }

            else -> Unit
        }

        holder.container.addView(card)

        if (editMode) {
            // Tombol hapus widget (-) di kiri atas
            val removeBtn = TextView(ctx).apply {
                text = "–"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#CC48484C"))
                    setStroke(px(1).coerceAtLeast(1), Color.parseColor("#4DFFFFFF"))
                }
                layoutParams = FrameLayout.LayoutParams(px(24), px(24)).also {
                    it.gravity = Gravity.TOP or Gravity.START
                }
                setOnClickListener { onWidgetAction("remove:$widgetKey") }
            }

            // Pil panah (< >) di kanan atas untuk ganti gaya widget
            val arrows = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#47FFFFFF"))
                    setStroke(px(1).coerceAtLeast(1), Color.parseColor("#4DFFFFFF"))
                    cornerRadius = 12f * dp
                }
                layoutParams = FrameLayout.LayoutParams(px(52), px(24)).also {
                    it.gravity = Gravity.TOP or Gravity.END
                    it.marginEnd = px(6)
                    it.topMargin = px(2)
                }
            }
            val prev = TextView(ctx).apply {
                text = "‹"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { onWidgetAction("prev:$widgetKey") }
            }
            val next = TextView(ctx).apply {
                text = "›"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { onWidgetAction("next:$widgetKey") }
            }
            arrows.addView(prev)
            arrows.addView(next)

            holder.container.addView(removeBtn)
            holder.container.addView(arrows)

            holder.wiggle = ObjectAnimator.ofFloat(holder.container, "rotation", -0.8f, 0.8f).apply {
                duration = 125L + (position % 3) * 14L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = LinearInterpolator()
                start()
            }
        }
    }

    private fun handleWidgetClick(ctx: Context, widgetKey: String) {
        when (widgetKey) {
            "weather" -> onWidgetAction("open:weather")
            "battery" -> onWidgetAction("open:battery")
            "music" -> {
                try {
                    val intent = Intent.makeMainSelectorActivity(
                        Intent.ACTION_MAIN,
                        Intent.CATEGORY_APP_MUSIC
                    )
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                    onWidgetAction("open:music")
                }
            }
        }
    }

    private fun glassDrawable(style: Int, dp: Float, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = radiusDp * dp
            setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#59FFFFFF"))
            when (style) {
                1 -> setColor(Color.parseColor("#801C1C22"))
                2 -> setColor(Color.parseColor("#592F6BE0"))
                else -> setColor(Color.parseColor("#38FFFFFF"))
            }
        }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is AppHolder) {
            holder.wiggle?.cancel()
            holder.wiggle = null
            holder.itemView.rotation = 0f
        } else if (holder is WidgetHolder) {
            holder.wiggle?.cancel()
            holder.wiggle = null
            holder.container.rotation = 0f
        }
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = cells.size
}
