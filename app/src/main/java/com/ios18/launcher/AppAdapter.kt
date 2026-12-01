package com.ios18.launcher

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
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
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit = { _, _ -> },
    private val showLabels: Boolean = true,
    private val editMode: Boolean = false,
    private val onRemoveClick: (AppModel) -> Unit = {}
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
        val badge: TextView = view.findViewById(R.id.badgeRemove)
        var wiggle: ObjectAnimator? = null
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
        holder.txtLabel.visibility =
            if (prefs.isLargeIcons || !showLabels) View.GONE else View.VISIBLE

        // Folder pakai padding lebih kecil supaya preview 2x2 lebih lega.
        val padPx = ((if (app.isFolder) 4 else 6) * density).toInt()
        holder.imgIcon.setPadding(padPx, padPx, padPx, padPx)

        if (app.isFolder) {
            holder.cardIcon.setCardBackgroundColor(Color.parseColor("#99D1D1D6"))
            holder.imgIcon.clearColorFilter()
        } else {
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
        }

        // Mode edit: badge minus + ikon bergoyang (dimatikan di grafik Low supaya hemat baterai).
        stopWiggle(holder)
        if (editMode) {
            holder.badge.visibility = View.VISIBLE
            holder.badge.setOnClickListener { onRemoveClick(app) }
            if (prefs.graphicsQuality > 0) {
                holder.wiggle = ObjectAnimator.ofFloat(holder.itemView, View.ROTATION, -1.6f, 1.6f).apply {
                    duration = 110L + (position % 4) * 18L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    start()
                }
            }
        } else {
            holder.badge.visibility = View.GONE
            holder.badge.setOnClickListener(null)
        }

        holder.itemView.setOnClickListener { if (!editMode) onAppClick(app) }
        holder.itemView.setOnLongClickListener {
            if (!editMode) onAppLongClick(app, holder.itemView)
            true
        }
    }

    override fun onViewRecycled(holder: AppViewHolder) {
        stopWiggle(holder)
        super.onViewRecycled(holder)
    }

    private fun stopWiggle(holder: AppViewHolder) {
        holder.wiggle?.cancel()
        holder.wiggle = null
        holder.itemView.rotation = 0f
    }

    override fun getItemCount(): Int = apps.size

    fun updateData(newApps: List<AppModel>) {
        apps = newApps
        notifyDataSetChanged()
    }
}
