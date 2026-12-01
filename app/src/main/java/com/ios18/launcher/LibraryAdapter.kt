package com.ios18.launcher

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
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
    }

    fun submit(newItems: List<LibItem>, rows: Boolean) {
        items = newItems
        asRows = rows
        notifyDataSetChanged()
    }

    fun isFullWidth(position: Int): Boolean =
        position in items.indices && (items[position] is LibItem.Header || asRows)

    override fun getItemViewType(position: Int): Int {
        return if (items[position] is LibItem.Header) 0 else if (asRows) 2 else 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        return when (viewType) {
            0 -> {
                val tv = TextView(ctx)
                tv.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                tv.setTextColor(Color.WHITE)
                tv.textSize = 15f
                tv.typeface = Typeface.DEFAULT_BOLD
                tv.setPadding((8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
                HeaderHolder(tv)
            }
            2 -> {
                val root = LinearLayout(ctx)
                root.orientation = LinearLayout.HORIZONTAL
                root.gravity = android.view.Gravity.CENTER_VERTICAL
                root.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                root.setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())

                val icon = ImageView(ctx)
                icon.layoutParams = LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt())

                val label = TextView(ctx)
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = (12 * d).toInt()
                label.layoutParams = lp
                label.setTextColor(Color.WHITE)
                label.textSize = 16f
                label.maxLines = 1

                root.addView(icon)
                root.addView(label)
                RowHolder(root, icon, label)
            }
            else -> GridHolder(LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]

        if (item is LibItem.Header && holder is HeaderHolder) {
            holder.title.text = item.title
            return
        }
        if (item !is LibItem.Entry) return
        val app = item.app

        if (holder is RowHolder) {
            holder.icon.setImageDrawable(app.icon)
            holder.label.text = app.label
            holder.root.setOnClickListener { onAppClick(app) }
            holder.root.setOnLongClickListener { v ->
                onAppLongClick(app, v)
                true
            }
        } else if (holder is GridHolder) {
            holder.imgIcon.setImageDrawable(app.icon)
            holder.txtLabel.text = app.label
            holder.txtLabel.visibility = View.VISIBLE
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
            holder.itemView.setOnClickListener { onAppClick(app) }
            holder.itemView.setOnLongClickListener { v ->
                onAppLongClick(app, v)
                true
            }
        }
    }

    override fun getItemCount(): Int = items.size
}package com.ios18.launcher

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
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
    }

    fun submit(newItems: List<LibItem>, rows: Boolean) {
        items = newItems
        asRows = rows
        notifyDataSetChanged()
    }

    fun isFullWidth(position: Int): Boolean =
        position in items.indices && (items[position] is LibItem.Header || asRows)

    override fun getItemViewType(position: Int): Int {
        return if (items[position] is LibItem.Header) 0 else if (asRows) 2 else 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        return when (viewType) {
            0 -> {
                val tv = TextView(ctx)
                tv.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                tv.setTextColor(Color.WHITE)
                tv.textSize = 15f
                tv.typeface = Typeface.DEFAULT_BOLD
                tv.setPadding((8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
                HeaderHolder(tv)
            }
            2 -> {
                val root = LinearLayout(ctx)
                root.orientation = LinearLayout.HORIZONTAL
                root.gravity = android.view.Gravity.CENTER_VERTICAL
                root.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                root.setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())

                val icon = ImageView(ctx)
                icon.layoutParams = LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt())

                val label = TextView(ctx)
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = (12 * d).toInt()
                label.layoutParams = lp
                label.setTextColor(Color.WHITE)
                label.textSize = 16f
                label.maxLines = 1

                root.addView(icon)
                root.addView(label)
                RowHolder(root, icon, label)
            }
            else -> GridHolder(LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]

        if (item is LibItem.Header && holder is HeaderHolder) {
            holder.title.text = item.title
            return
        }
        if (item !is LibItem.Entry) return
        val app = item.app

        if (holder is RowHolder) {
            holder.icon.setImageDrawable(app.icon)
            holder.label.text = app.label
            holder.root.setOnClickListener { onAppClick(app) }
            holder.root.setOnLongClickListener { v ->
                onAppLongClick(app, v)
                true
            }
        } else if (holder is GridHolder) {
            holder.imgIcon.setImageDrawable(app.icon)
            holder.txtLabel.text = app.label
            holder.txtLabel.visibility = View.VISIBLE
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
            holder.itemView.setOnClickListener { onAppClick(app) }
            holder.itemView.setOnLongClickListener { v ->
                onAppLongClick(app, v)
                true
            }
        }
    }

    override fun getItemCount(): Int = items.size
}
