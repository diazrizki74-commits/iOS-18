package com.ios18.launcher

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

sealed class LibItem {
    data class Header(val title: String) : LibItem()
    data class Entry(val app: AppModel) : LibItem()
}

class LibraryAdapter(
    private val prefs: LauncherPrefs,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<LibItem> = emptyList()
    private var asRows = false

    class HeaderHolder(val title: TextView) : RecyclerView.ViewHolder(title)

    class RowHolder(
        val root: LinearLayout,
        val icon: ImageView,
        val label: TextView
    ) : RecyclerView.ViewHolder(root)

    class GridHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
        val btnRemove: View? = view.findViewById(R.id.btnRemove)
    }

    fun submit(newItems: List<LibItem>, rows: Boolean) {
        items = newItems
        asRows = rows
        notifyDataSetChanged()
    }

    fun isFullWidth(position: Int): Boolean =
        items.getOrNull(position) is LibItem.Header

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when {
        items[position] is LibItem.Header -> TYPE_HEADER
        asRows -> TYPE_ROW
        else -> TYPE_GRID
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        val dp = ctx.resources.displayMetrics.density
        return when (viewType) {
            TYPE_HEADER -> {
                val tv = TextView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    setPadding((16 * dp).toInt(), (16 * dp).toInt(), (16 * dp).toInt(), (6 * dp).toInt())
                    setTextColor(Color.WHITE)
                    textSize = 18f
                    typeface = Typeface.DEFAULT_BOLD
                }
                HeaderHolder(tv)
            }
            TYPE_ROW -> {
                val root = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (60 * dp).toInt()
                    )
                    setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
                }
                val icon = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams((44 * dp).toInt(), (44 * dp).toInt())
                }
                val label = TextView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).also { it.marginStart = (14 * dp).toInt() }
                    setTextColor(Color.WHITE)
                    textSize = 16f
                }
                root.addView(icon)
                root.addView(label)
                RowHolder(root, icon, label)
            }
            else -> {
                val v = LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false)
                GridHolder(v)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is LibItem.Header -> (holder as HeaderHolder).title.text = item.title
            is LibItem.Entry -> {
                val app = item.app
                when (holder) {
                    is RowHolder -> bindRow(holder, app)
                    is GridHolder -> bindGrid(holder, app)
                }
            }
        }
    }

    private fun bindRow(holder: RowHolder, app: AppModel) {
        holder.icon.setImageDrawable(app.icon)
        holder.label.text = app.label
        applyIconFilter(holder.icon)
        holder.root.setOnClickListener { onAppClick(app) }
        holder.root.setOnLongClickListener { onAppLongClick(app, it); true }
    }

    private fun bindGrid(holder: GridHolder, app: AppModel) {
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)
        holder.btnRemove?.visibility = View.GONE

        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSizePx = ((if (prefs.isLargeIcons) 66 else 56) * density).toInt()
        holder.cardIcon.layoutParams.width = iconSizePx
        holder.cardIcon.layoutParams.height = iconSizePx
        holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density
        holder.txtLabel.visibility = if (prefs.isLargeIcons) View.GONE else View.VISIBLE

        when (prefs.iconThemeMode) {
            0 -> holder.cardIcon.setCardBackgroundColor(Color.WHITE)
            1 -> holder.cardIcon.setCardBackgroundColor(Color.parseColor("#1C1C1E"))
            2 -> holder.cardIcon.setCardBackgroundColor(Color.parseColor("#141416"))
        }
        applyIconFilter(holder.imgIcon)

        holder.itemView.setOnClickListener { onAppClick(app) }
        holder.itemView.setOnLongClickListener { onAppLongClick(app, it); true }
    }

    private fun applyIconFilter(img: ImageView) {
        when (prefs.iconThemeMode) {
            0 -> img.clearColorFilter()
            1 -> img.colorFilter = PorterDuffColorFilter(
                Color.parseColor("#E5E5EA"), PorterDuff.Mode.MULTIPLY
            )
            2 -> img.colorFilter = PorterDuffColorFilter(
                prefs.tintColor, PorterDuff.Mode.SRC_ATOP
            )
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ROW = 1
        private const val TYPE_GRID = 2
    }
}
