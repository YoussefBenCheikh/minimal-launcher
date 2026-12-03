package dev.minimal.launcher.data

import android.content.Context

/** Everything the launcher remembers: the home layout and the settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun loadLayout(): List<HomeItem>? =
        sp.getString(KEY_LAYOUT, null)?.let { HomeItem.listFromJson(it) }

    fun saveLayout(items: List<HomeItem>) {
        sp.edit().putString(KEY_LAYOUT, HomeItem.listToJson(items)).apply()
    }

    /** Location for prayer times; null until the user sets it. */
    var location: Pair<Double, Double>?
        get() = if (sp.contains(KEY_LAT)) {
            sp.getFloat(KEY_LAT, 0f).toDouble() to sp.getFloat(KEY_LNG, 0f).toDouble()
        } else null
        set(value) {
            sp.edit().apply {
                if (value == null) remove(KEY_LAT).remove(KEY_LNG)
                else putFloat(KEY_LAT, value.first.toFloat()).putFloat(KEY_LNG, value.second.toFloat())
            }.apply()
        }

    /** Swipe actions store "package/class" of the app to open, or null for nothing. */
    var swipeLeft: String?
        get() = sp.getString(KEY_SWIPE_LEFT, null)
        set(v) = sp.edit().putString(KEY_SWIPE_LEFT, v).apply()

    var swipeRight: String?
        get() = sp.getString(KEY_SWIPE_RIGHT, null)
        set(v) = sp.edit().putString(KEY_SWIPE_RIGHT, v).apply()

    /** "package/class" of the weather app the weather widget opens; null = find one automatically. */
    var weatherApp: String?
        get() = sp.getString(KEY_WEATHER_APP, null)
        set(v) = sp.edit().putString(KEY_WEATHER_APP, v).apply()

    /** Show search suggestions from the web while typing. */
    var webSuggestions: Boolean
        get() = sp.getBoolean("web_suggestions", true)
        set(v) = sp.edit().putBoolean("web_suggestions", v).apply()

    /** An icon look id ("original", "mono", "tinted"…) or an icon pack's package name. */
    var iconStyle: String
        get() = sp.getString("icon_style", "original")!!
        set(v) = sp.edit().putString("icon_style", v).apply()

    /** An [IconShape] id. */
    var iconShape: String
        get() = sp.getString("icon_shape", "system")!!
        set(v) = sp.edit().putString("icon_shape", v).apply()

    /** A launcher theme id, e.g. "midnight". */
    var theme: String
        get() = sp.getString("theme", "midnight")!!
        set(v) = sp.edit().putString("theme", v).apply()

    /** The town name for [location], e.g. "Paris". */
    var placeName: String?
        get() = sp.getString("place_name", null)
        set(v) = sp.edit().putString("place_name", v).apply()

    /** The day the location was last updated (yyyy-mm-dd). */
    var locationDate: String?
        get() = sp.getString("location_date", null)
        set(v) = sp.edit().putString("location_date", v).apply()

    private companion object {
        const val KEY_WEATHER_APP = "weather_app"
        const val KEY_LAYOUT = "layout"
        const val KEY_LAT = "lat"
        const val KEY_LNG = "lng"
        const val KEY_SWIPE_LEFT = "swipe_left"
        const val KEY_SWIPE_RIGHT = "swipe_right"
    }
}
