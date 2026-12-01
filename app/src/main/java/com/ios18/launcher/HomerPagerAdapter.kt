package com.ios18.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HomePagerAdapter(
    private var pages: List<List<AppModel>>,
    private val prefs: LauncherPrefs,
    private val spanCount: () -> Int,
    private val onAppClick: (AppModel) -> Unit,
    private val onAppLongClick: (AppModel, View) -> Unit,
    private val onRemoveClick: (AppModel) -> Unit,
    private val onBackgroundLongClick: () -> Unit,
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
                (8 * density).toInt(),
                (12 * density).toInt(),
                (160 * density).toInt()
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
        rv.layoutManager = GridLayoutManager(rv.context, spanCount())
        rv.adapter = AppAdapter(
            apps = pages[position],
            prefs = prefs,
            onAppClick = { app, _ -> onAppClick(app) },
            onAppLongClick = onAppLongClick,
            editMode = editMode,
            onRemoveClick = onRemoveClick
        )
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
