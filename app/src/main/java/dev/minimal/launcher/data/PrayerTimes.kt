package dev.minimal.launcher.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prayer times from the sun's position (the standard astronomical method).
 * Defaults: Muslim World League angles (Fajr 18°, Isha 17°), Shafi'i Asr.
 */
object PrayerTimes {
    data class Prayer(val name: String, val time: LocalDateTime)

    fun forDay(
        date: LocalDate,
        lat: Double,
        lng: Double,
        zone: ZoneId = ZoneId.systemDefault(),
        fajrAngle: Double = 18.0,
        ishaAngle: Double = 17.0,
        asrFactor: Double = 1.0,
    ): List<Prayer> {
        val tz = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15 * 24)

        fun sun(t: Double): Pair<Double, Double> { // (declination, equation of time)
            val d = jd + t - 2451545.0
            val g = fixAngle(357.529 + 0.98560028 * d)
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
            val e = 23.439 - 0.00000036 * d
            val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
            val eqt = q / 15 - fixHour(ra)
            val decl = darcsin(dsin(e) * dsin(l))
            return decl to eqt
        }

        fun midDay(t: Double) = fixHour(12 - sun(t).second)

        fun sunAngleTime(angle: Double, t: Double, beforeNoon: Boolean): Double {
            val decl = sun(t).first
            val noon = midDay(t)
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val span = darccos(x.coerceIn(-1.0, 1.0)) / 15
            return noon + if (beforeNoon) -span else span
        }

        fun asrTime(t: Double): Double {
            val decl = sun(t).first
            val angle = -darccot(asrFactor + dtan(abs(lat - decl)))
            return sunAngleTime(angle, t, beforeNoon = false)
        }

        val raw = listOf(
            "Fajr" to sunAngleTime(fajrAngle, 5.0 / 24, beforeNoon = true),
            "Dhuhr" to midDay(12.0 / 24),
            "Asr" to asrTime(13.0 / 24),
            "Maghrib" to sunAngleTime(0.833, 18.0 / 24, beforeNoon = false),
            "Isha" to sunAngleTime(ishaAngle, 18.0 / 24, beforeNoon = false),
        )
        return raw.mapNotNull { (name, hours) ->
            val local = hours + tz - lng / 15
            if (local.isNaN()) return@mapNotNull null
            val h = fixHour(local)
            val minutes = (h * 60).toInt().coerceIn(0, 24 * 60 - 1)
            Prayer(name, date.atTime(LocalTime.of(minutes / 60, minutes % 60)))
        }
    }

    /** The next prayer after [now], looking into tomorrow if today's are over. */
    fun next(now: LocalDateTime, lat: Double, lng: Double): Prayer? {
        val today = forDay(now.toLocalDate(), lat, lng)
        return today.firstOrNull { it.time.isAfter(now) }
            ?: forDay(now.toLocalDate().plusDays(1), lat, lng).firstOrNull()
    }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun dsin(d: Double) = sin(rad(d))
    private fun dcos(d: Double) = cos(rad(d))
    private fun dtan(d: Double) = tan(rad(d))
    private fun darcsin(x: Double) = deg(asin(x))
    private fun darccos(x: Double) = deg(acos(x))
    private fun darctan2(y: Double, x: Double) = deg(atan2(y, x))
    private fun darccot(x: Double) = deg(atan(1 / x))
    private fun fixAngle(a: Double) = a - 360 * floor(a / 360)
    private fun fixHour(h: Double) = h - 24 * floor(h / 24)
}
