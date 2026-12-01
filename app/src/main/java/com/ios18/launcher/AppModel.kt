package com.ios18.launcher

import android.graphics.drawable.Drawable

/**
 * Satu item di homescreen. Kalau [folderApps] tidak null, item ini adalah folder
 * (packageName-nya "folder:<nama>") dan [icon] berisi preview 2x2 isi folder.
 *
 * [category] = ApplicationInfo.category (-1 kalau tidak diketahui), dipakai App Library.
 * [installTime] = waktu pertama kali dipasang (ms), dipakai untuk "Baru Ditambahkan".
 */
data class AppModel(
    val label: String,
    val packageName: String,
    val icon: Drawable,
    val folderApps: List<AppModel>? = null,
    val category: Int = -1,
    val installTime: Long = 0L
) {
    val isFolder: Boolean get() = folderApps != null
}
