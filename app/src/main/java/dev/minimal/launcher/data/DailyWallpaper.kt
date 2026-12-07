package dev.minimal.launcher.data

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Sets Bing's photo of the day as the wallpaper, once a day.
 *
 * The daily change waits until the screen turns off. A new wallpaper makes the phone work out new
 * system colours from it (Monet / HyperOS "colours from wallpaper"), and that rebuilds SystemUI and
 * every open app, the launcher included. Done while the home screen is in view, that looked like the
 * phone freezing and the launcher restarting; with the screen off nobody sees it.
 */
class DailyWallpaper(context: Context) {
    private val context = context.applicationContext
    private val sp = this.context.getSharedPreferences("daily_wallpaper", Context.MODE_PRIVATE)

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

    /**
     * Listens for the screen turning off and then updates if due. Returns the receiver, to pass to
     * [Context.unregisterReceiver] (the caller's context) when the caller goes away.
     */
    fun watchScreenOff(owner: Context): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = updateInBackground()
        }
        owner.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        return receiver
    }

    /**
     * Updates if due, in a scope that outlives the activity: the recolouring that follows recreates it.
     * A short wake lock keeps the CPU up for the download now that the screen is off.
     */
    fun updateInBackground() {
        if (mode == Mode.OFF) return
        processScope.launch {
            val wake = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "minimal:wallpaper")
            wake.acquire(60_000L)
            try { updateIfDue() } finally { if (wake.isHeld) wake.release() }
        }
    }

    /** Downloads today's photo and sets it now. */
    suspend fun update(): Boolean = running.withLock { withContext(Dispatchers.IO) {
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
            val bytes = get(imageUrl).use { it.readBytes() }
            // Count today as done before setting it: setting it recreates the activity, and a
            // fresh one must not see the day as still due and start over.
            sp.edit()
                .putString("date", LocalDate.now().toString())
                .putString("title", info.optString("copyright").ifEmpty { info.optString("title") })
                .commit()
            WallpaperManager.getInstance(context).setStream(bytes.inputStream(), null, true, which)
            true
        }.getOrDefault(false)
    } }

    private companion object {
        val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        /** One download at a time, whoever asks. */
        val running = Mutex()
    }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
    }.inputStream
}
