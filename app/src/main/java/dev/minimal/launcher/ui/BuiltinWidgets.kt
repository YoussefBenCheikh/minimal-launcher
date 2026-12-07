package dev.minimal.launcher.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter


/** The current time, updated at the start of every minute. [refresh] forces an update (e.g. on resume). */
@Composable
fun rememberNow(refresh: Int): State<LocalDateTime> {
    val now = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(refresh) {
        while (true) {
            val t = LocalDateTime.now()
            now.value = t
            delay(60_000L - t.second * 1000L - t.nano / 1_000_000L + 20)
        }
    }
    return now
}

/** Today's date and, if calendar access is allowed, the next event. */
@Composable
fun DateWidget(now: LocalDateTime) {
    val context = LocalContext.current
    val event = remember(now) { nextEvent(context) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
    val small = maxHeight < 110.dp
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        if (small) {
            Text(
                now.format(DateTimeFormatter.ofPattern("EEE d MMM")),
                fontSize = 18.sp, fontWeight = FontWeight.Light, color = Ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(event ?: "No events", fontSize = 13.sp, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            return@Column
        }
        Text(now.format(DateTimeFormatter.ofPattern("EEEE")), fontSize = 14.sp, color = Dim)
        Text(
            now.format(DateTimeFormatter.ofPattern("d MMMM")),
            fontSize = 22.sp, fontWeight = FontWeight.Light, color = Ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            event ?: "No events",
            fontSize = 13.sp, color = Dim, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
    }
}

private fun nextEvent(context: Context): String? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
        PackageManager.PERMISSION_GRANTED
    ) return "Tap ⚙ in edit mode to show events"

    val start = System.currentTimeMillis()
    val end = start + 24 * 60 * 60 * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, start)
        ContentUris.appendId(it, end)
    }.build()
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
            "${CalendarContract.Instances.END} >= ?",
            arrayOf(start.toString()),
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            val title = c.getString(0) ?: "Event"
            val allDay = c.getInt(2) == 1
            if (allDay) title
            else {
                val begin = LocalDateTime.ofInstant(Instant.ofEpochMilli(c.getLong(1)), ZoneId.systemDefault())
                "${begin.format(HM)}  $title"
            }
        }
    }.getOrNull()
}

/** Small grey weather details, laid out like words: a detail that doesn't fit goes to the next line, never cut. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WeatherFacts(facts: List<String>, maxLines: Int) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        maxLines = maxLines,
    ) {
        facts.forEach { Text(it, fontSize = 12.sp, color = Dim, maxLines = 1, softWrap = false) }
    }
}

/** Place, temperature, real feel, sky, rain chance and wind. Updates every hour; tap opens the weather app. */
@Composable
fun WeatherWidget(location: Pair<Double, Double>?, placeName: String?, refresh: Int, force: Int) {
    val context = LocalContext.current
    val weather = remember { dev.minimal.launcher.data.Weather(context) }
    val state = remember { mutableStateOf(weather.cached()) }
    LaunchedEffect(location, refresh, force) {
        val (lat, lng) = location ?: return@LaunchedEffect
        state.value = weather.get(lat, lng, force = force > 0)
        // Keep it current while the home screen stays open: check every 10 minutes,
        // and the hour-long cache means a real update happens once an hour.
        while (true) {
            delay(10 * 60 * 1000L)
            state.value = weather.get(lat, lng)
        }
    }
    val w = state.value
    BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
    val small = maxHeight < 110.dp
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            small && w != null && location != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeatherIcon(w.code, w.isDay, Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${w.temp}°", fontSize = 18.sp, fontWeight = FontWeight.Light, color = Ink)
                    Text(
                        "  ${w.condition}", fontSize = 18.sp, fontWeight = FontWeight.Light, color = Ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                // One line only: details that don't fit are left out whole, never cut mid-word.
                WeatherFacts(
                    listOf("Feels ${w.feelsLike}°", "Rain ${w.rainChance}%", "Wind ${w.windKmh} km/h") + listOfNotNull(placeName),
                    maxLines = 1,
                )
            }
            location == null -> {
                Text("Weather", fontSize = 14.sp, color = Dim)
                Spacer(Modifier.height(6.dp))
                Text("Set your location in ⚙", fontSize = 13.sp, color = Dim)
            }
            w == null -> Text("Loading weather…", fontSize = 13.sp, color = Dim)
            else -> {
                placeName?.let {
                    Text("⌖ $it", fontSize = 12.sp, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${w.temp}°", fontSize = 40.sp, fontWeight = FontWeight.Light, color = Ink)
                    Spacer(Modifier.weight(1f))
                    WeatherIcon(w.code, w.isDay, Modifier.size(40.dp))
                }
                Text(w.condition, fontSize = 14.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                // Each detail stays whole: one that doesn't fit moves to the next line.
                WeatherFacts(
                    listOf("Feels ${w.feelsLike}°", "H ${w.high}°  L ${w.low}°", "Rain ${w.rainChance}%", "Wind ${w.windKmh} km/h"),
                    maxLines = 3,
                )
            }
        }
    }
    }
}
