package dev.minimal.launcher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

data class WeatherNow(
    val temp: Int,
    /** "Real feel": how warm it feels with wind and humidity. */
    val feelsLike: Int,
    val condition: String,
    val code: Int,
    val isDay: Boolean,
    val rainChance: Int,
    val windKmh: Int,
    val high: Int,
    val low: Int,
    val fetchedAt: Long,
)

/**
 * Current weather from Open-Meteo (free, no account or API key).
 * Sends only the saved latitude/longitude, and caches the answer for an hour.
 */
class Weather(context: Context) {
    private val sp = context.getSharedPreferences("weather", Context.MODE_PRIVATE)

    fun cached(): WeatherNow? = sp.getString("json", null)?.let { runCatching { parse(JSONObject(it), sp.getLong("at", 0)) }.getOrNull() }

    suspend fun get(lat: Double, lng: Double, force: Boolean = false): WeatherNow? {
        val cache = cached()
        val fresh = System.currentTimeMillis() - sp.getLong("at", 0) < 60 * 60 * 1000L &&
            sp.getString("json", "")!!.contains("apparent_temperature") // older saves lack newer fields
        if (cache != null && fresh && !force) return cache
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = URL(
                    String.format(
                        Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f" +
                            "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,is_day" +
                            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                            "&timezone=auto&forecast_days=1",
                        lat, lng,
                    ),
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val now = System.currentTimeMillis()
                val parsed = parse(JSONObject(body), now)
                sp.edit().putString("json", body).putLong("at", now).apply()
                parsed
            }.getOrNull() ?: cache
        }
    }

    private fun parse(o: JSONObject, at: Long): WeatherNow {
        val cur = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        return WeatherNow(
            temp = cur.getDouble("temperature_2m").roundToInt(),
            feelsLike = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")).roundToInt(),
            condition = describe(cur.getInt("weather_code")),
            code = cur.getInt("weather_code"),
            isDay = cur.optInt("is_day", 1) == 1,
            rainChance = daily.getJSONArray("precipitation_probability_max").optInt(0, 0),
            windKmh = cur.getDouble("wind_speed_10m").roundToInt(),
            high = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            low = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            fetchedAt = at,
        )
    }

    private fun describe(code: Int) = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> "—"
    }
}
