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
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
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
    private val onAppClick: (AppModel) -> Unit,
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

        // Pasang ItemTouchHelper untuk Drag & Drop ikon saat Edit Mode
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
                    viewHolder.itemView.animate().scaleX(1.13f).scaleY(1.13f).alpha(0.92f).setDuration(120).start()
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
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start()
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

        // Saat Edit Mode, tampilkan slot grid kosong seperti di video (menit 00:22-00:25)
        if (editMode) {
            val hasWidget = position == 0 && (
                prefs.showWeatherWidget || prefs.showBatteryWidget ||
                    prefs.showClockWidget || prefs.showCalendarWidget ||
                    prefs.showToolsWidget || prefs.showMusicWidget
                )
            val targetAppSlots = if (hasWidget) cols * 3 else cols * 5
            val usedAppSlots = apps.sumOf {
                when (prefs.getIconSizeType(it.packageName)) {
                    1 -> 2
                    2 -> 2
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
            val v = LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false)
            return AppHolder(v)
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
            val slot = View(ctx).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#12FFFFFF"))
                    setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#47FFFFFF"))
                    cornerRadius = 16f * dp
                }
                layoutParams = FrameLayout.LayoutParams(
                    (58 * dp).toInt(),
                    (58 * dp).toInt()
                ).apply { gravity = Gravity.CENTER }
            }
            box.addView(slot)
            return EmptyHolder(box)
        }
        val container = FrameLayout(ctx).apply {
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
            bindApp(holder, cell.app, cell.sizeType, position)
            return
        }
        if (holder is WidgetHolder) {
            bindWidget(holder, cell, position)
        }
    }

    private fun bindApp(holder: AppHolder, app: AppModel, sizeType: Int, position: Int) {
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)

        val density = holder.itemView.context.resources.displayMetrics.density
        val baseSize = if (prefs.isLargeIcons) 66 else 56
        val lp = holder.cardIcon.layoutParams
        when (sizeType) {
            1 -> { // Wide 2x1
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = (62 * density).toInt()
                holder.cardIcon.radius = 18f * density
            }
            2 -> { // Tall 1x2
                lp.width = (62 * density).toInt()
                lp.height = (138 * density).toInt()
                holder.cardIcon.radius = 18f * density
            }
            3 -> { // Large 2x2
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = (138 * density).toInt()
                holder.cardIcon.radius = 24f * density
            }
            else -> { // 1x1 standar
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

        if (editMode) {
            holder.itemView.background = GradientDrawable().apply {
                setColor(Color.parseColor("#12FFFFFF"))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.parseColor("#47FFFFFF"))
                cornerRadius = 18f * density
            }
            holder.btnRemove.visibility = View.VISIBLE
            (holder.btnRemove as? CardView)?.setCardBackgroundColor(Color.parseColor("#CC48484C"))
            holder.btnRemove.translationX = -24f * density
            holder.btnRemove.setOnClickListener { onRemoveClick(app) }
            holder.wiggle = ObjectAnimator.ofFloat(holder.itemView, "rotation", -1.4f, 1.4f).apply {
                duration = 115L + (position % 4) * 12L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = LinearInterpolator()
                start()
            }
        } else {
            holder.itemView.background = null
            holder.btnRemove.visibility = View.GONE
            holder.btnRemove.setOnClickListener(null)
        }

        holder.itemView.setOnClickListener { onAppClick(app) }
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
                card.addView(ImageView(ctx).apply {
                    setImageResource(android.R.drawable.ic_menu_mylocation)
                    setColorFilter(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(px(22), px(22))
                })
                card.addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
                })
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
                    setPadding(0, px(2), 0, 0)
                })
            }

            is HomeCell.Battery -> {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

                val ringWrap = FrameLayout(ctx).
