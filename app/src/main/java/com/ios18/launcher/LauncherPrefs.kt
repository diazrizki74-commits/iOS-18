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

    var hideLabels: Boolean
        get() = prefs.getBoolean("hide_labels", true)
        set(value) = prefs.edit().putBoolean("hide_labels", value).apply()

    var gridColumns: Int
        get() = prefs.getInt("grid_columns", 4)
        set(value) = prefs.edit().putInt("grid_columns", value).apply()

    var gridRows: Int
        get() = prefs.getInt("grid_rows", 6)
        set(value) = prefs.edit().putInt("grid_rows", value.coerceIn(4, 8)).apply()

    var gridMarginSides: Int
        get() = prefs.getInt("grid_margin_sides", 12)
        set(value) = prefs.edit().putInt("grid_margin_sides", value.coerceIn(0, 64)).apply()

    var gridMarginTop: Int
        get() = prefs.getInt("grid_margin_top", 48)
        set(value) = prefs.edit().putInt("grid_margin_top", value.coerceIn(0, 96)).apply()

    var gridMarginBottom: Int
        get() = prefs.getInt("grid_margin_bottom", 0)
        set(value) = prefs.edit().putInt("grid_margin_bottom", value.coerceIn(0, 64)).apply()

    // 0 = Top, 1 = Center, 2 = Bottom
    var gridVerticalAlign: Int
        get() = prefs.getInt("grid_vertical_align", 0)
        set(value) = prefs.edit().putInt("grid_vertical_align", value.coerceIn(0, 2)).apply()

    // Search Pill Customization
    var searchPillHeightOffset: Int
        get() = prefs.getInt("search_pill_height_offset", 6)
        set(value) = prefs.edit().putInt("search_pill_height_offset", value.coerceIn(0, 48)).apply()

    // 0 = Kecil, 1 = Sedang, 2 = Besar
    var searchPillSize: Int
        get() = prefs.getInt("search_pill_size", 1)
        set(value) = prefs.edit().putInt("search_pill_size", value.coerceIn(0, 2)).apply()

    var searchPillWidthScale: Int
        get() = prefs.getInt("search_pill_width_scale", 100)
        set(value) = prefs.edit().putInt("search_pill_width_scale", value.coerceIn(70, 160)).apply()

    var searchPillHeightDp: Int
        get() = prefs.getInt("search_pill_height_dp", 28)
        set(value) = prefs.edit().putInt("search_pill_height_dp", value.coerceIn(22, 42)).apply()

    // Settings tambahan
    var showDynamicIsland: Boolean
        get() = prefs.getBoolean("show_dynamic_island", true)
        set(value) = prefs.edit().putBoolean("show_dynamic_island", value).apply()

    var showStatusBar: Boolean
        get() = prefs.getBoolean("show_status_bar", true)
        set(value) = prefs.edit().putBoolean("show_status_bar", value).apply()

    var dynamicColors: Boolean
        get() = prefs.getBoolean("dynamic_colors", false)
        set(value) = prefs.edit().putBoolean("dynamic_colors", value).apply()

    var appLanguage: String
        get() = prefs.getString("app_language", "id") ?: "id"
        set(value) = prefs.edit().putString("app_language", value).apply()

    var wallpaperPreset: Int
        get() = prefs.getInt("wallpaper_preset", 0)
        set(value) = prefs.edit().putInt("wallpaper_preset", value).apply()

    // Status tampil/sembunyi widget di Home
    var showWeatherWidget: Boolean
        get() = prefs.getBoolean("show_weather_widget", true)
        set(value) = prefs.edit().putBoolean("show_weather_widget", value).apply()

    var showBatteryWidget: Boolean
        get() = prefs.getBoolean("show_battery_widget", true)
        set(value) = prefs.edit().putBoolean("show_battery_widget", value).apply()

    var showMusicWidget: Boolean
        get() = prefs.getBoolean("show_music_widget", true)
        set(value) = prefs.edit().putBoolean("show_music_widget", value).apply()

    var showClockWidget: Boolean
        get() = prefs.getBoolean("show_clock_widget", false)
        set(value) = prefs.edit().putBoolean("show_clock_widget", value).apply()

    var showCalendarWidget: Boolean
        get() = prefs.getBoolean("show_calendar_widget", false)
        set(value) = prefs.edit().putBoolean("show_calendar_widget", value).apply()

    var showToolsWidget: Boolean
        get() = prefs.getBoolean("show_tools_widget", false)
        set(value) = prefs.edit().putBoolean("show_tools_widget", value).apply()

    // Gaya kaca widget (0 = Kaca Terang, 1 = Kaca Gelap, 2 = Kaca Biru)
    var weatherStyle: Int
        get() = prefs.getInt("weather_style", 0)
        set(value) = prefs.edit().putInt("weather_style", value).apply()

    var batteryStyle: Int
        get() = prefs.getInt("battery_style", 0)
        set(value) = prefs.edit().putInt("battery_style", value).apply()

    var musicStyle: Int
        get() = prefs.getInt("music_style", 0)
        set(value) = prefs.edit().putInt("music_style", value).apply()

    var clockStyle: Int
        get() = prefs.getInt("clock_style", 0)
        set(value) = prefs.edit().putInt("clock_style", value).apply()

    var calendarStyle: Int
        get() = prefs.getInt("calendar_style", 0)
        set(value) = prefs.edit().putInt("calendar_style", value).apply()

    var toolsStyle: Int
        get() = prefs.getInt("tools_style", 0)
        set(value) = prefs.edit().putInt("tools_style", value).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit().putBoolean("onboarding_done", value).apply()

    // Ukuran ikon per aplikasi: 0 = 1x1, 1 = Wide 2x1, 2 = Tall 1x2, 3 = Large 2x2
    fun getIconSizeType(pkg: String): Int = prefs.getInt("icon_size_$pkg", 0)

    fun setIconSizeType(pkg: String, type: Int) {
        prefs.edit().putInt("icon_size_$pkg", type).apply()
    }

    // Urutan ikon Home & daftar Dock permanen
    fun loadHomeOrder(): List<String> = loadStringList("home_order")

    fun saveHomeOrder(order: List<String>) = saveStringList("home_order", order)

    fun loadDockPackages(): List<String> = loadStringList("dock_packages")

    fun saveDockPackages(pkgs: List<String>) = saveStringList("dock_packages", pkgs)

    private fun loadStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveStringList(key: String, list: List<String>) {
        prefs.edit().putString(key, JSONArray(list).toString()).apply()
    }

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
