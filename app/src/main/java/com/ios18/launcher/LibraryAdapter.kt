package com.ios18.launcher

import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

sealed class LibItem {
    data class FolderCard(val title: String, val apps: List<AppModel>) : LibItem()
    data class Entry(val app: AppModel) : LibItem()
}

class LibraryAdapter(
    private val prefs: LauncherPrefs,
    private val onAppClick: (AppModel, View) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onFolderOpen: (String, List<AppModel>) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<LibItem> = emptyList()

    class FolderHolder(val root: LinearLayout) : RecyclerView.ViewHolder(root)

    class GridHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardIcon: CardView = view.findViewById(R.id.cardIcon)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        val txtLabel: TextView = view.findViewById(R.id.txtLabel)
        val btnRemove: View? = view.findViewById(R.id.btnRemove)
    }

    fun submit(newItems: List<LibItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is LibItem.FolderCard -> TYPE_FOLDER
        is LibItem.Entry -> TYPE_GRID
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        if (viewType == TYPE_FOLDER) {
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            return FolderHolder(col)
        }
        val v = LayoutInflater.from(ctx).inflate(R.layout.item_app, parent, false)
        return GridHolder(v)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is LibItem.FolderCard -> bindFolder(holder as FolderHolder, item)
            is LibItem.Entry -> bindGrid(holder as GridHolder, item.app)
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

    private fun bindFolder(holder: FolderHolder, folder: LibItem.FolderCard) {
        val ctx = holder.root.context
        val dp = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        holder.root.removeAllViews()
        holder.root.setPadding(px(6), px(6), px(6), px(12))

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3DFFFFFF"))
                setStroke(px(1).coerceAtLeast(1), Color.parseColor("#4DFFFFFF"))
                cornerRadius = 26f * dp
            }
            setPadding(px(12), px(12), px(12), px(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onFolderOpen(folder.title, folder.apps) }
        }
        attachBounce(box, box, 0.94f)

        val apps = folder.apps
        val useMiniGrid = apps.size > 4

        val topRow = createFolderRow(ctx, px(8))
        topRow.addView(createSlot(ctx, apps.getOrNull(0), dp, px(54), px(14)))
        topRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(8), 1) })
        topRow.addView(createSlot(ctx, apps.getOrNull(1), dp, px(54), px(14)))

        val bottomRow = createFolderRow(ctx, 0)
        bottomRow.addView(createSlot(ctx, apps.getOrNull(2), dp, px(54), px(14)))
        bottomRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(8), 1) })
        if (useMiniGrid) {
            bottomRow.addView(createMiniCluster(ctx, apps.drop(3).take(4), folder, dp))
        } else {
            bottomRow.addView(createSlot(ctx, apps.getOrNull(3), dp, px(54), px(14)))
        }

        box.addView(topRow)
        box.addView(bottomRow)

        val title = TextView(ctx).apply {
            text = folder.title
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(px(4), px(6), px(4), 0)
        }

        holder.root.addView(box)
        holder.root.addView(title)
    }

    private fun createFolderRow(ctx: android.content.Context, bottomMarginPx: Int): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = bottomMarginPx }
        }

    private fun createSlot(
        ctx: android.content.Context,
        app: AppModel?,
        dp: Float,
        sizePx: Int,
        radiusPx: Int
    ): View {
        if (app == null) {
            return View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            }
        }
        val card = CardView(ctx).apply {
            radius = radiusPx.toFloat()
            cardElevation = 0f
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }
        val img = ImageView(ctx).apply {
            setImageDrawable(app.icon)
            setPadding((5 * dp).toInt(), (5 * dp).toInt(), (5 * dp).toInt(), (5 * dp).toInt())
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        applyCardTheme(card, img)
        card.addView(img)
        attachBounce(card, card, 0.89f)
        card.setOnClickListener { onAppClick(app, card) }
        card.setOnLongClickListener {
            onAppLongClick(app, card)
            true
        }
        return card
    }

    private fun createMiniCluster(
        ctx: android.content.Context,
        miniApps: List<AppModel>,
        folder: LibItem.FolderCard,
        dp: Float
    ): View {
        fun px(v: Int) = (v * dp).toInt()
        val cluster = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(54), px(54))
            setOnClickListener { onFolderOpen(folder.title, folder.apps) }
        }
        attachBounce(cluster, cluster, 0.89f)
        val r1 = createFolderRow(ctx, px(4))
        r1.addView(createMiniIcon(ctx, miniApps.getOrNull(0), dp))
        r1.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(4), 1) })
        r1.addView(createMiniIcon(ctx, miniApps.getOrNull(1), dp))

        val r2 = createFolderRow(ctx, 0)
        r2.addView(createMiniIcon(ctx, miniApps.getOrNull(2), dp))
        r2.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(4), 1) })
        r2.addView(createMiniIcon(ctx, miniApps.getOrNull(3), dp))

        cluster.addView(r1)
        cluster.addView(r2)
        return cluster
    }

    private fun createMiniIcon(ctx: android.content.Context, app: AppModel?, dp: Float): View {
        val size = (23 * dp).toInt()
        if (app == null) {
            return View(ctx).apply { layoutParams = LinearLayout.LayoutParams(size, size) }
        }
        val card = CardView(ctx).apply {
            radius = 6f * dp
            cardElevation = 0f
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
        val img = ImageView(ctx).apply {
            setImageDrawable(app.icon)
            setPadding((2 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt())
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        applyCardTheme(card, img)
        card.addView(img)
        return card
    }

    private fun bindGrid(holder: GridHolder, app: AppModel) {
        holder.txtLabel.text = app.label
        holder.imgIcon.setImageDrawable(app.icon)
        holder.btnRemove?.visibility = View.GONE

        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSizePx = ((if (prefs.isLargeIcons) 66 else 56) * density).toInt()
        holder.cardIcon.layoutParams.width = iconSizePx
        holder.cardIcon.layoutParams.height = iconSizePx
        holder.cardIcon.requestLayout()
        holder.cardIcon.radius = (if (prefs.isLargeIcons) 18 else 15) * density
        holder.txtLabel.visibility = if (prefs.isLargeIcons) View.GONE else View.VISIBLE

        holder.cardIcon.animate().cancel()
        holder.cardIcon.scaleX = 1f
        holder.cardIcon.scaleY = 1f

        applyCardTheme(holder.cardIcon, holder.imgIcon)
        attachBounce(holder.itemView, holder.cardIcon, 0.89f)
        holder.itemView.setOnClickListener { onAppClick(app, holder.cardIcon) }
        holder.itemView.setOnLongClickListener {
            onAppLongClick(app, holder.cardIcon)
            true
        }
    }

    private fun applyCardTheme(card: CardView, img: ImageView) {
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
                img.colorFilter = PorterDuffColorFilter(
                    prefs.tintColor, PorterDuff.Mode.SRC_ATOP
                )
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is GridHolder) {
            holder.itemView.setOnTouchListener(null)
            holder.cardIcon.animate().cancel()
            holder.cardIcon.scaleX = 1f
            holder.cardIcon.scaleY = 1f
        }
        super.onViewRecycled(holder)
    }

    companion object {
        private const val TYPE_FOLDER = 0
        private const val TYPE_GRID = 1
    }
}
