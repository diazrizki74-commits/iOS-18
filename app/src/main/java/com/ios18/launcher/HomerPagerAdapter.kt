package com.ios18.launcher

import android.animation.ObjectAnimator
import android.app.ActivityManager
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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Locale

class HomePagerAdapter(
    private var pages: List<List<AppModel>>,
    private val prefs: LauncherPrefs,
    private val spanCount: () -> Int,
    private val onAppClick: (AppModel, View) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onRemoveClick: (AppModel) -> Unit,
    private val onBackgroundLongClick: () -> Unit,
    private val onWidgetAction: (String) -> Unit,
    private val onPageReordered: (Int, List<AppModel>) -> Unit,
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
                (prefs.gridMarginSides * density).toInt(),
                (prefs.gridMarginTop * density).toInt(),
                (prefs.gridMarginSides * density).toInt(),
                ((150 + prefs.gridMarginBottom + prefs.searchPillHeightOffset) * density).toInt()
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
        val density = rv.context.resources.displayMetrics.density
        val baseSide = (prefs.gridMarginSides * density).toInt()
        val baseTop = (prefs.gridMarginTop * density).toInt()
        val baseBottom = ((150 + prefs.gridMarginBottom + prefs.searchPillHeightOffset) * density).toInt()
        rv.setPadding(baseSide, baseTop, baseSide, baseBottom)

        val cols = spanCount()
        val cells = buildCellsForPage(position, pages[position], cols).toMutableList()

        val halfWidgets = cells.filter {
            it is HomeCell.Weather || it is HomeCell.Battery ||
                it is HomeCell.Clock || it is HomeCell.Calendar || it is HomeCell.Tools
        }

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
                val cell = cells[pos]
                if (cell is HomeCell.Music) return cols
                if (cell is HomeCell.EmptySlot) return 1
                if (cell is HomeCell.App) {
                    return when (cell.sizeType) {
                        1, 3 -> 2.coerceAtMost(cols)
                        else -> 1
                    }
                }
                val idx = halfWidgets.indexOf(cell)
                val isLastOdd = (idx == halfWidgets.lastIndex) && (halfWidgets.size % 2 == 1)
                return when {
                    isLastOdd -> cols
                    idx % 2 == 0 -> cols / 2
                    else -> cols - (cols / 2)
                }
            }
        }
        rv.layoutManager = gm
        rv.adapter = gridAdapter

        // Terapkan Vertical position (0 = Top, 1 = Center, 2 = Bottom)
        if (prefs.gridVerticalAlign != 0) {
            rv.post {
                val childCount = rv.childCount
                if (childCount > 0 && rv.height > 0) {
                    val contentBottom = rv.getChildAt(childCount - 1).bottom
                    val contentTop = rv.getChildAt(0).top
                    val contentHeight = (contentBottom - contentTop).coerceAtLeast(0)
                    val available = (rv.height - baseTop - baseBottom).coerceAtLeast(0)
                    val extra = (available - contentHeight).coerceAtLeast(0)
                    val topOffset = if (prefs.gridVerticalAlign == 1) extra / 2 else extra
                    rv.setPadding(baseSide, baseTop + topOffset, baseSide, baseBottom)
                }
            }
        }

        (rv.tag as? ItemTouchHelper)?.attachToRecyclerView(null)
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = editMode

            override fun getDragDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                if (!editMode) return 0
                val pos = viewHolder.bindingAdapterPosition
                if (pos !in cells.indices || cells[pos] !is HomeCell.App) return 0
                return super.getDragDirs(recyclerView, viewHolder)
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                    (viewHolder as? HomePageGridAdapter.AppHolder)?.wiggle?.cancel()
                    viewHolder.itemView.rotation = 0f
                    viewHolder.itemView.animate().cancel()
                    viewHolder.itemView.animate()
                        .scaleX(1.14f)
                        .scaleY(1.14f)
                        .alpha(0.92f)
                        .setDuration(150)
                        .setInterpolator(OvershootInterpolator(1.4f))
                        .start()
                }
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from !in cells.indices || to !in cells.indices) return false
                if (cells[from] !is HomeCell.App || cells[to] !is HomeCell.App) return false
                if (from < to) {
                    for (i in from until to) Collections.swap(cells, i, i + 1)
                } else {
                    for (i in from downTo to + 1) Collections.swap(cells, i, i - 1)
                }
                gridAdapter.notifyItemMoved(from, to)
                return true
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                rv.parent?.requestDisallowInterceptTouchEvent(false)
                viewHolder.itemView.animate().cancel()
                viewHolder.itemView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220)
                    .setInterpolator(OvershootInterpolator(1.3f))
                    .start()
                val reordered = cells.filterIsInstance<HomeCell.App>().map { it.app }
                onPageReordered(position, reordered)
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        helper.attachToRecyclerView(rv)
        rv.tag = helper

        rv.setOnLongClickListener {
            onBackgroundLongClick()
            true
        }
    }

    private fun buildCellsForPage(position: Int, apps: List<AppModel>, cols: Int): List<HomeCell> {
        val list = mutableListOf<HomeCell>()
        if (position == 0) {
            if (prefs.showWeatherWidget) list.add(HomeCell.Weather)
            if (prefs.showBatteryWidget) list.add(HomeCell.Battery)
            if (prefs.showClockWidget) list.add(HomeCell.Clock)
            if (prefs.showCalendarWidget) list.add(HomeCell.Calendar)
            if (prefs.showToolsWidget) list.add(HomeCell.Tools)
            if (prefs.showMusicWidget) list.add(HomeCell.Music)
        }
        apps.forEach { app ->
            list.add(HomeCell.App(app, prefs.getIconSizeType(app.packageName)))
        }
        if (editMode) {
            val hasWidget = position == 0 && (
                prefs.showWeatherWidget || prefs.showBatteryWidget ||
                    prefs.showClockWidget || prefs.showCalendarWidget ||
                    prefs.showToolsWidget || prefs.showMusicWidget
                )
            val widgetRows = if (hasWidget) (if (prefs.showMusicWidget) 3 else 2) else 0
            val targetAppSlots = cols * (prefs.gridRows - widgetRows).coerceAtLeast(1)
            var usedAppSlots = 0
            for (app in apps) {
                usedAppSlots += when (prefs.getIconSizeType(app.packageName)) {
                    1, 2 -> 2
                    3 -> 4
                    else -> 1
                }
            }
            val emptyCount = (targetAppSlots - usedAppSlots).coerceAtLeast(0)
            repeat(emptyCount) { list.add(HomeCell.EmptySlot) }
        }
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
    object Clock : HomeCell()
    object Calendar : HomeCell()
    object Tools : HomeCell()
    object Music : HomeCell()
    object EmptySlot : HomeCell()
    data class App(val app: AppModel, val sizeType: Int) : HomeCell()
}

private class HomePageGridAdapter(
    private val cells: MutableList<HomeCell>,
    private val prefs: LauncherPrefs,
    private val editMode: Boolean,
    private val onAppClick: (AppModel, View) -> Unit,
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

    class EmptyHolder(val box: FrameLayout) : RecyclerView.ViewHolder(box)

    class WidgetHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container) {
        var wiggle: ObjectAnimator? = null
    }

    override fun getItemViewType(position: Int): Int = when (cells[position]) {
        is HomeCell.App -> 0
        is HomeCell.EmptySlot -> 7
        is HomeCell.Weather -> 1
        is HomeCell.Battery -> 2
        is HomeCell.Clock -> 3
        is HomeCell.Calendar -> 4
        is HomeCell.Tools -> 5
        is HomeCell.Music -> 6
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        if (viewType == 0) {
            return AppHolder(LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false))
        }
        if (viewType == 7) {
            val dp = ctx.resources.displayMetrics.density
            val box = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (74 * dp).toInt()
                )
                setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
            }
            box.addView(View(ctx).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#12FFFFFF"))
                    setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#47FFFFFF"))
                    cornerRadius = 16f * dp
                }
                layoutParams = FrameLayout.LayoutParams(
                    (58 * dp).toInt(),
                    (58 * dp).toInt()
                ).apply { gravity = Gravity.CENTER }
            })
            return EmptyHolder(box)
        }
        return WidgetHolder(FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clipChildren = false
            clipToPadding = false
        })
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val cell = cells[position]
        if (holder is AppHolder && cell is HomeCell.App) {
            bindApp(holder, cell.app, cell.sizeType, position)
        } else if (holder is WidgetHolder) {
            bindWidget(holder, cell, position)
        }
    }

    private fun attachBounce(touchView: View, animTarget: View, pressedScale: Float = 0.89f) {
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
                        .setDuration(250)
                        .setInterpolator(OvershootInterpolator(1.45f))
                        .start()
                }
            }
            false
        }
    }

    private fun bindApp(holder: AppHolder, app: AppModel, sizeType: Int, position: Int) {
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)

        val density = holder.itemView.context.resources.displayMetrics.density
        val baseSize = if (prefs.isLargeIcons) 66 else 56
        val lp = holder.cardIcon.layoutParams
        when (sizeType) {
            1 -> {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = (62 * density).toInt()
                holder.cardIcon.radius = 18f * density
            }
            2 -> {
                lp.width = (62 * density).toInt()
                lp.height = (138 * density).toInt()
                holder.cardIcon.radius = 18f * density
            }
            3 -> {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = (138 * density).toInt()
                holder.cardIcon.radius = 24f * density
            }
            else -> {
                lp.width = (baseSize * density).toInt()
                lp.height = (baseSize * density).toInt()
                holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density
            }
        }
        holder.cardIcon.layoutParams = lp
        holder.cardIcon.requestLayout()
        holder.txtLabel.visibility =
            if (prefs.isLargeIcons || prefs.hideLabels || sizeType != 0) View.GONE else View.VISIBLE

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
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        holder.cardIcon.animate().cancel()
        holder.cardIcon.scaleX = 1f
        holder.cardIcon.scaleY = 1f

        if (editMode) {
            holder.itemView.setOnTouchListener(null)
            holder.itemView.background = GradientDrawable().apply {
                setColor(Color.parseColor("#12FFFFFF"))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.parseColor("#47FFFFFF"))
                cornerRadius = 18f * density
            }
            holder.btnRemove.animate().cancel()
            holder.btnRemove.visibility = View.VISIBLE
            (holder.btnRemove as? CardView)?.setCardBackgroundColor(Color.parseColor("#CC48484C"))
            holder.btnRemove.translationX = -24f * density
            holder.btnRemove.scaleX = 0.5f
            holder.btnRemove.scaleY = 0.5f
            holder.btnRemove.alpha = 0f
            holder.btnRemove.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(OvershootInterpolator(1.8f))
                .start()
            holder.btnRemove.setOnClickListener { onRemoveClick(app) }
            holder.wiggle = ObjectAnimator.ofFloat(holder.itemView, "rotation", -1.6f, 1.6f).apply {
                duration = 135L + (position % 4) * 14L
                startDelay = (position % 5) * 28L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        } else {
            holder.itemView.background = null
            holder.btnRemove.animate().cancel()
            holder.btnRemove.scaleX = 1f
            holder.btnRemove.scaleY = 1f
            holder.btnRemove.alpha = 1f
            holder.btnRemove.visibility = View.GONE
            holder.btnRemove.setOnClickListener(null)
            attachBounce(holder.itemView, holder.cardIcon, 0.89f)
        }

        holder.itemView.setOnClickListener { onAppClick(app, holder.cardIcon) }
        holder.itemView.setOnLongClickListener {
            if (!editMode) onAppLongClick(app, holder.cardIcon)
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
        holder.container.scaleX = 1f
        holder.container.scaleY = 1f

        val (widgetKey, style, heightDp) = when (cell) {
            is HomeCell.Weather -> Triple("weather", prefs.weatherStyle, 148)
            is HomeCell.Battery -> Triple("battery", prefs.batteryStyle, 148)
            is HomeCell.Clock -> Triple("clock", prefs.clockStyle, 148)
            is HomeCell.Calendar -> Triple("calendar", prefs.calendarStyle, 148)
            is HomeCell.Tools -> Triple("tools", prefs.toolsStyle, 148)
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
            ).also { it.setMargins(px(5), px(5), px(5), px(7)) }
            setOnClickListener { if (!editMode) handleWidgetClick(ctx, widgetKey) }
            setOnLongClickListener { onBackgroundLongClick(); true }
        }

        if (!editMode) {
            attachBounce(card, card, 0.96f)
        } else {
            card.setOnTouchListener(null)
        }

        when (cell) {
            is HomeCell.Weather -> {
                card.addView(ImageView(ctx).apply {
                    setImageResource(android.R.drawable.ic_menu_mylocation)
                    setColorFilter(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(22), px(22))
                })
                card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
                card.addView(TextView(ctx).apply {
                    text = "Weather"
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(ctx).apply {
                    text = "Ketuk untuk info lokasi"
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                })
            }
            is HomeCell.Battery -> {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
                val ringWrap = FrameLayout(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(48), px(48)) }
                ringWrap.addView(BatteryRingView(ctx).apply { level = pct })
                ringWrap.addView(TextView(ctx).apply {
                    text = "⚡"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                })
                card.addView(ringWrap)
                card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
                card.addView(TextView(ctx).apply {
                    text = "$pct%"
                    setTextColor(Color.WHITE)
                    textSize = 30f
                    typeface = Typeface.DEFAULT_BOLD
                })
            }
            is HomeCell.Clock -> {
                card.addView(TextView(ctx).apply {
                    text = "CLOCK"
                    setTextColor(Color.parseColor("#B3FFFFFF"))
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
                card.addView(TextClock(ctx).apply {
                    format12Hour = "HH:mm"
                    format24Hour = "HH:mm"
                    setTextColor(Color.WHITE)
                    textSize = 34f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(ctx).apply {
                    text = SimpleDateFormat("EEE, d MMM", Locale("id", "ID")).format(Calendar.getInstance().time)
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                })
            }
            is HomeCell.Calendar -> {
                val cal = Calendar.getInstance()
                card.addView(TextView(ctx).apply {
                    text = SimpleDateFormat("EEEE", Locale("id", "ID")).format(cal.time).uppercase()
                    setTextColor(Color.parseColor("#FFFF453A"))
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(ctx).apply {
                    text = cal.get(Calendar.DAY_OF_MONTH).toString()
                    setTextColor(Color.WHITE)
                    textSize = 38f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
                card.addView(TextView(ctx).apply {
                    text = SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(cal.time)
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                })
            }
            is HomeCell.Tools -> {
                val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mem = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mem)
                val availGb = mem.availMem / (1024.0 * 1024.0 * 1024.0)
                val totalGb = mem.totalMem / (1024.0 * 1024.0 * 1024.0)
                card.addView(TextView(ctx).apply {
                    text = "TOOLS"
                    setTextColor(Color.parseColor("#B3FFFFFF"))
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
                card.addView(TextView(ctx).apply {
                    text = String.format(Locale.US, "%.1f GB", availGb)
                    setTextColor(Color.WHITE)
                    textSize = 26f
                    typeface = Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(ctx).apply {
                    text = String.format(Locale.US, "RAM bebas dari %.1f GB", totalGb)
                    setTextColor(Color.parseColor("#CCFFFFFF"))
                    textSize = 12f
                })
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
                art.addView(TextView(ctx).apply {
                    text = "♫"
                    textSize = 20f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                })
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
                scaleX = 0.5f
                scaleY = 0.5f
                alpha = 0f
                setOnClickListener { onWidgetAction("remove:$widgetKey") }
            }
            holder.container.addView(removeBtn)
            removeBtn.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(OvershootInterpolator(1.8f))
                .start()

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
                scaleX = 0.7f
                scaleY = 0.7f
                alpha = 0f
            }
            arrows.addView(TextView(ctx).apply {
                text = "‹"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { onWidgetAction("prev:$widgetKey") }
            })
            arrows.addView(TextView(ctx).apply {
                text = "›"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { onWidgetAction("next:$widgetKey") }
            })
            holder.container.addView(arrows)
            arrows.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(OvershootInterpolator(1.5f))
                .start()

            holder.wiggle = ObjectAnimator.ofFloat(holder.container, "rotation", -0.9f, 0.9f).apply {
                duration = 145L + (position % 3) * 15L
                startDelay = (position % 3) * 32L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        }
    }

    private fun handleWidgetClick(ctx: Context, widgetKey: String) {
        if (widgetKey == "music") {
            try {
                ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
            } catch (_: Exception) {
                onWidgetAction("open:music")
            }
        } else {
            onWidgetAction("open:$widgetKey")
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
            holder.itemView.setOnTouchListener(null)
            holder.itemView.animate().cancel()
            holder.cardIcon.animate().cancel()
            holder.btnRemove.animate().cancel()
            holder.itemView.rotation = 0f
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
            holder.cardIcon.scaleX = 1f
            holder.cardIcon.scaleY = 1f
        } else if (holder is WidgetHolder) {
            holder.wiggle?.cancel()
            holder.wiggle = null
            holder.container.animate().cancel()
            holder.container.rotation = 0f
            holder.container.scaleX = 1f
            holder.container.scaleY = 1f
        }
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = cells.size
}
