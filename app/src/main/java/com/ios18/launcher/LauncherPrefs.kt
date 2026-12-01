// Grid Rows, Margins, Vertical Position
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
