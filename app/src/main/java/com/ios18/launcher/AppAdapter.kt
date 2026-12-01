package com.ios18.launcher

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private var apps: List<AppModel>,
    private val prefs: LauncherPrefs,
    private val onAppClick: (AppModel, View) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private var editMode: Boolean = false,
    private val onRemoveClick: ((AppModel) -> Unit)? = null
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = apps[position]
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)

        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSizePx = ((if (prefs.isLargeIcons) 66 else 56) * density).toInt()
        holder.cardIcon.layoutParams.width = iconSizePx
        holder.cardIcon.layoutParams.height = iconSizePx
        holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density
        holder.txtLabel.visibility = if (prefs.isLargeIcons) View.GONE else View.VISIBLE

        when (prefs.iconThemeMode) {
            0 -> {
                holder.cardIcon.setCardBackgroundColor(Color.WHITE)
                holder.imgIcon.clearColorFilter()
            }
            1 -> {
                holder.cardIcon.setCardBackgroundColor(Color.parseColor("#1C1C1E"))
                holder.imgIcon.colorFilter = PorterDuffColorFilter(Color.parseColor("#E5E5EA"), PorterDuff.Mode.MULTIPLY)
            }
            2 -> {
                holder.cardIcon.setCardBackgroundColor(Color.parseColor("#141416"))
                holder.imgIcon.colorFilter = PorterDuffColorFilter(prefs.tintColor, PorterDuff.Mode.SRC_ATOP)
            }
        }

        // Tombol hapus (opsional, hanya jika item_app.xml punya @+id/btnRemove)
        val btnId = holder.itemView.resources.getIdentifier(
            "btnRemove", "id", holder.itemView.context.packageName
        )
        if (btnId != 0) {
            val btn = holder.itemView.findViewById<View>(btnId)
            btn?.visibility = if (editMode) View.VISIBLE else View.GONE
            btn?.setOnClickListener { onRemoveClick?.invoke(app) }
        }

        holder.itemView.setOnClickListener { view -> onAppClick(app, view) }
        holder.itemView.setOnLongClickListener { view ->
            onAppLongClick(app, view)
            true
        }
    }

    override fun getItemCount(): Int = apps.size

    fun updateData(newApps: List<AppModel>) {
        apps = newApps
        notifyDataSetChanged()
    }

    fun setEditMode(enabled: Boolean) {
        editMode = enabled
        notifyDataSetChanged()
    }
}
