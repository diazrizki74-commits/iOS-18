package com.ios18.launcher

import android.animation.ObjectAnimator
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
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
    private val onRemoveClick: ((AppModel) -> Unit)? = null,
    private val fillParent: Boolean = false,
    private val showLabels: Boolean = true
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
        val btnRemove: View = view.findViewById(R.id.btnRemove)
        var wiggle: ObjectAnimator? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        if (fillParent) {
            view.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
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
        holder.cardIcon.requestLayout()
        holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density

        holder.txtLabel.visibility =
            if (!showLabels || prefs.isLargeIcons || prefs.hideLabels) View.GONE else View.VISIBLE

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
            holder.btnRemove.setOnClickListener { onRemoveClick?.invoke(app) }
            holder.wiggle = ObjectAnimator.ofFloat(holder.itemView, "rotation", -1.6f, 1.6f).apply {
                duration = 135L + (position % 4) * 14L
                startDelay = (position % 5) * 28L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        } else {
            holder.btnRemove.animate().cancel()
            holder.btnRemove.scaleX = 1f
            holder.btnRemove.scaleY = 1f
            holder.btnRemove.alpha = 1f
            holder.btnRemove.visibility = View.GONE
            holder.btnRemove.setOnClickListener(null)

            holder.itemView.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        holder.cardIcon.animate().cancel()
                        holder.cardIcon.animate()
                            .scaleX(0.89f)
                            .scaleY(0.89f)
                            .setDuration(95)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        holder.cardIcon.animate().cancel()
                        holder.cardIcon.animate()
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

        holder.itemView.setOnClickListener { onAppClick(app, holder.cardIcon) }
        holder.itemView.setOnLongClickListener {
            onAppLongClick(app, holder.cardIcon)
            true
        }
    }

    override fun onViewRecycled(holder: AppViewHolder) {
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
        super.onViewRecycled(holder)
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
