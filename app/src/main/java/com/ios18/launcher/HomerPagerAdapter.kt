package com.ios18.launcher

import android.view.ViewGroup
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Adapter untuk ViewPager2 homescreen: satu halaman = satu RecyclerView grid.
 */
class HomePagerAdapter(
    private var pages: List<List<AppModel>>,
    private val prefs: LauncherPrefs,
    private val spanCount: () -> Int,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel) -> Unit
) : RecyclerView.Adapter<HomePagerAdapter.PageHolder>() {

    class PageHolder(val recycler: RecyclerView) : RecyclerView.ViewHolder(recycler)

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
        holder.recycler.layoutManager = GridLayoutManager(holder.recycler.context, spanCount())
        holder.recycler.adapter = AppAdapter(pages[position], prefs, onAppClick, onAppLongClick)
    }

    override fun getItemCount(): Int = pages.size

    fun submit(newPages: List<List<AppModel>>) {
        pages = newPages
        notifyDataSetChanged()
    }
}
