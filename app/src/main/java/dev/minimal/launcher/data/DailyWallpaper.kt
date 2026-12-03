package dev.minimal.launcher.data

import android.app.WallpaperManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Sets Bing's photo of the day as the wallpaper, once a day.
 * The launcher checks whenever you return to the home screen, so no background service is needed.
 */
class DailyWallpaper(private val context: Context) {
    private val sp = context.getSharedPreferences("daily_wallpaper", Context.MODE_PRIVATE)

    enum class Mode { OFF, HOME, HOME_AND_LOCK }

    var mode: Mode
        get() = runCatching { Mode.valueOf(sp.getString("mode", Mode.OFF.name)!!) }.getOrDefault(Mode.OFF)
        set(v) = sp.edit().putString("mode", v.name).apply()

    /** The caption of the photo currently set, e.g. "Autumn in the Alps (© photographer)". */
    val title: String? get() = sp.getString("title", null)

    /** Runs at most once a day (and at most every 15 minutes after a failure). */
    suspend fun updateIfDue(): Boolean {
        if (mode == Mode.OFF) return false
        val today = LocalDate.now().toString()
        if (sp.getString("date", null) == today) return false
        val lastTry = sp.getLong("last_try", 0)
        if (System.currentTimeMillis() - lastTry < 15 * 60 * 1000L) return false
        return update()
    }

    /** Downloads today's photo and sets it now. */
    suspend fun update(): Boolean = withContext(Dispatchers.IO) {
        sp.edit().putLong("last_try", System.currentTimeMillis()).apply()
        runCatching {
            val info = JSONObject(
                get("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=en-US").bufferedReader().use { it.readText() },
            ).getJSONArray("images").getJSONObject(0)
            // Bing serves a portrait version made for phones.
            val imageUrl = "https://www.bing.com" + info.getString("urlbase") + "_1080x1920.jpg"
            val which = when (mode) {
                Mode.HOME_AND_LOCK -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                else -> WallpaperManager.FLAG_SYSTEM
            }
            get(imageUrl).use { stream ->
                WallpaperManager.getInstance(context).setStream(stream, null, true, which)
            }
            sp.edit()
                .putString("date", LocalDate.now().toString())
                .putString("title", info.optString("copyright").ifEmpty { info.optString("title") })
                .apply()
            true
        }.getOrDefault(false)
    }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
    }.inputStream
}
