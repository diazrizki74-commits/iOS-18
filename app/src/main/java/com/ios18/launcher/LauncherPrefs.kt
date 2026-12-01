package com.ios18.launcher

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

class LauncherPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ios18_prefs", Context.MODE_PRIVATE)

    // 0 = Low (Low-End), 1 = Medium, 2 = High
    var graphicsQuality: Int
        get() = prefs.getInt("graphics_quality", 0)
        set(value) = prefs.edit().putInt("graphics_quality", value).apply()

    // 0 = Light, 1 = Dark, 2 = Tinted
    var iconThemeMode: Int
        get() = prefs.getInt("icon_theme_mode", 0)
        set(value) = prefs.edit().putInt("icon_theme_mode", value).apply()

    var tintColor: Int
        get() = prefs.getInt("tint_color", Color.parseColor("#38BDF8"))
        set(value) = prefs.edit().putInt("tint_color", value).apply()

    var isLargeIcons: Boolean
        get() = prefs.getBoolean("large_icons", false)
        set(value) = prefs.edit().putBoolean("large_icons", value).apply()

    // Sudah melewati setup awal (OnboardingActivity)?
    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit().putBoolean("onboarding_done", value).apply()

    /** Folder: nama folder -> daftar packageName. Urutan folder dipertahankan. */
    fun loadFolders(): LinkedHashMap<String, MutableList<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        val raw = prefs.getString("folders", null) ?: return out
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val arr = obj.getJSONArray(name)
                out[name] = MutableList(arr.length()) { arr.getString(it) }
            }
        } catch (_: Exception) {
            // data rusak -> mulai dari kosong
        }
        return out
    }

    fun saveFolders(folders: Map<String, List<String>>) {
        val obj = JSONObject()
        for ((name, pkgs) in folders) {
            obj.put(name, JSONArray(pkgs))
        }
        prefs.edit().putString("folders", obj.toString()).apply()
    }
}
