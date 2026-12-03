package dev.minimal.launcher.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class PrayerTimesTest {
    @Test
    fun parisTimesAreOrderedAndPlausible() {
        val times = PrayerTimes.forDay(LocalDate.of(2026, 11, 24), 48.85, 2.35, ZoneId.of("Europe/Paris"))
        times.forEach { println("${it.name} ${it.time.toLocalTime()}") }
        assertTrue(times.size == 5)
        assertTrue(times.zipWithNext().all { (a, b) -> a.time.isBefore(b.time) })
        val dhuhr = times[1].time.toLocalTime()
        assertTrue(dhuhr.isAfter(LocalTime.of(12, 35)) && dhuhr.isBefore(LocalTime.of(13, 0)))
    }
}
