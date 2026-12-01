package com.ios18.launcher

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Adapter untuk ViewPager2 homescreen: satu halaman = satu RecyclerView grid.
 * Halaman terakhir sengaja kosong: menggesernya membuka App Library.
 */
class HomePagerAdapter(
    private var pages: List<List<AppModel>>,
    private val prefs: LauncherPrefs,
    private val spanCount: () -> Int,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onRemoveClick: (AppModel) -> Unit,
    private val onBackgroundLongClick: () -> Unit
) : RecyclerView.Adapter<HomePagerAdapter.PageHolder>() {

    class PageHolder(val recycler: RecyclerView) : RecyclerView.ViewHolder(recycler)

    /** true = tampilkan badge minus + ikon bergoyang. Setelah diubah, panggil [refresh]. */
    var editMode: Boolean = false

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val density = parent.context.resources.displayMetrics.density
        val rv = RecyclerView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), 0)
        }
        return PageHolder(rv)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        val rv = holder.recycler
        rv.layoutManager = GridLayoutManager(rv.context, spanCount())
        rv.adapter = AppAdapter(
            apps = pages[position],
            prefs = prefs,
            onAppClick = onAppClick,
            onAppLongClick = onAppLongClick,
            editMode = editMode,
            onRemoveClick = onRemoveClick
        )
        // Tahan lama di area kosong -> mode edit layar utama.
        rv.setOnLongClickListener {
            onBackgroundLongClick()
            true
        }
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
