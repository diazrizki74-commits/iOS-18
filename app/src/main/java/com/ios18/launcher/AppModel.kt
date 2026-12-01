package com.ios18.launcher

import android.graphics.drawable.Drawable

/**
 * Satu item di homescreen. Kalau [folderApps] tidak null, item ini adalah folder
 * (packageName-nya "folder:<nama>") dan [icon] berisi preview 2x2 isi folder.
 */
data class AppModel(
    val label: String,
    val packageName: String,
    val icon: Drawable,
    val folderApps: List<AppModel>? = null
) {
    val isFolder: Boolean get() = folderApps != null
}
