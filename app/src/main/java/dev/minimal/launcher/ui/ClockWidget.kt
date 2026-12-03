package dev.minimal.launcher.ui

import android.app.AlarmManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.minimal.launcher.data.PrayerTimes
import dev.minimal.launcher.data.TimeWords
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

internal val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val Soft = Color(0xFFCCCCCC)

/** How a clock widget looks. Saved by name on the home item, so names must not change. */
enum class ClockStyle(val label: String, val blurb: String) {
    THIN("Thin", "Light digital time"),
    BOLD("Bold", "Heavy digital time"),
    STACKED("Stacked", "Hours above minutes"),
    ANALOG("Analog", "Clock face with hands"),
    ANALOG_NUMBERS("Numbered", "Clock face with 1 to 12"),
    WORDS("Words", "The time written out");

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: THIN
    }
}

/** Clock in the chosen [style], with the next alarm and next prayer. */
@Composable
fun ClockWidget(now: LocalDateTime, location: Pair<Double, Double>?, style: ClockStyle = ClockStyle.THIN) {
    val context = LocalContext.current
    val alarm = remember(now) { nextAlarm(context, now) }
    val prayer = remember(now, location) {
        location?.let { (lat, lng) -> PrayerTimes.next(now, lat, lng) }
    }
    val info = listOfNotNull(
        alarm?.let { "Alarm $it" },
        prayer?.let { "${it.name} ${it.time.format(HM)}" } ?: "Set location for prayer times",
    )

    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
        val w = maxWidth
        val h = maxHeight
        // Wide and short: time on the left, details on the right (the stacked, analog and word styles).
        val wide = w > h * 1.4f
        // Alarm and prayer each get their own line, unless the widget is only one row tall.
        val lines = if (h >= 100.dp) info else listOf(info.joinToString("  ·  "))
        when (style) {
            ClockStyle.THIN -> Digital(now, lines, w, h, FontWeight.Thin)
            ClockStyle.BOLD -> Digital(now, lines, w, h, FontWeight.Bold)
            ClockStyle.STACKED -> Split(wide, info, lines, w, h) { bw, bh -> Stacked(now, bw, bh) }
            ClockStyle.ANALOG -> Split(wide, info, lines, w, h) { bw, bh -> Analog(now, minOf(bw, bh)) }
            ClockStyle.ANALOG_NUMBERS -> Split(wide, info, lines, w, h) { bw, bh -> Analog(now, minOf(bw, bh), numbers = true) }
            ClockStyle.WORDS -> Split(wide, info, lines, w, h) { bw, bh -> Words(now, bw, bh) }
        }
    }
}

/** Text lines under or beside the time. */
@Composable
private fun InfoLines(lines: List<String>, align: TextAlign) {
    for (line in lines) {
        Text(
            line, fontSize = 13.sp, color = Dim, textAlign = align,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun reserved(lines: List<String>): Dp = (20 * lines.size + 8).dp

/**
 * The font size at which [sample] lines, stacked, fill [w]×[h] (but no larger than [max]).
 * Fitting to a fixed sample, not the live text, keeps the size steady from minute to minute.
 */
@Composable
private fun fit(sample: List<String>, style: TextStyle, w: Dp, h: Dp, max: Float = 200f): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val (widest, tall) = remember(sample, style) {
        val sizes = sample.map {
            measurer.measure(it, style.copy(fontSize = 100.sp), softWrap = false).size
        }
        sizes.maxOf { it.width }.toFloat() to sizes.sumOf { it.height }.toFloat()
    }
    val scale = with(density) { minOf(w.toPx() / widest, h.toPx() / tall) }
    return (100f * scale).coerceIn(12f, max).sp
}

@Composable
private fun Digital(now: LocalDateTime, lines: List<String>, w: Dp, h: Dp, weight: FontWeight) {
    val size = fit(listOf("00:00"), TextStyle(fontWeight = weight), w * 0.94f, h - reserved(lines), 160f)
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(now.format(HM), fontSize = size, fontWeight = weight, color = Color.White, maxLines = 1, softWrap = false)
        InfoLines(lines, TextAlign.Center)
    }
}

/**
 * The time drawn by [time] in a box of the given size, with the details beside it when [wide],
 * otherwise underneath.
 */
@Composable
private fun Split(
    wide: Boolean, info: List<String>, lines: List<String>, w: Dp, h: Dp,
    time: @Composable (Dp, Dp) -> Unit,
) {
    if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            time(w * 0.5f, h)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                InfoLines(info, TextAlign.Start)
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            time(w, h - reserved(lines) - 4.dp)
            Spacer(Modifier.height(4.dp))
            InfoLines(lines, TextAlign.Center)
        }
    }
}

/** Tight lines, so two big numbers sit close together. */
private fun tight(size: TextUnit, weight: FontWeight) = TextStyle(
    fontSize = size,
    fontWeight = weight,
    lineHeight = 0.92.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
private fun Stacked(now: LocalDateTime, w: Dp, h: Dp) {
    val size = fit(listOf("00", "00"), tight(100.sp, FontWeight.Bold), w, h, 140f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("%02d".format(now.hour), style = tight(size, FontWeight.Bold), color = Color.White)
        Text("%02d".format(now.minute), style = tight(size, FontWeight.Bold), color = Dim)
    }
}

@Composable
private fun Words(now: LocalDateTime, w: Dp, h: Dp) {
    val (hour, minutes) = TimeWords.of(now.hour, now.minute)
    // "twenty-seven" is about the longest minute; "eleven" sits on its own line.
    val size = fit(listOf("eleven", "twenty-seven"), tight(100.sp, FontWeight.Medium), w, h, 48f)
    Column {
        Text(hour, style = tight(size, FontWeight.Medium), color = Color.White, maxLines = 1, softWrap = false)
        Text(minutes, style = tight(size, FontWeight.Light), color = Soft, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Analog(now: LocalDateTime, d: Dp, numbers: Boolean = false) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.size(d.coerceAtLeast(24.dp))) {
        val r = size.minDimension / 2f
        val c = center
        fun at(deg: Float, len: Float): Offset {
            val a = Math.toRadians(deg.toDouble())
            return Offset(c.x + (sin(a) * len).toFloat(), c.y - (cos(a) * len).toFloat())
        }
        drawCircle(Color.White.copy(alpha = 0.06f), r)
        if (numbers) {
            // 1 to 12 in a ring, with a dot for every minute between them.
            val numStyle = TextStyle(color = Color.White, fontSize = (r * 0.2f).toSp(), fontWeight = FontWeight.Light)
            for (i in 1..12) {
                val text = measurer.measure(i.toString(), numStyle)
                val p = at(i * 30f, r * 0.74f)
                drawText(text, topLeft = Offset(p.x - text.size.width / 2f, p.y - text.size.height / 2f))
            }
            for (m in 0 until 60) {
                if (m % 5 != 0) drawCircle(Dim, r * 0.012f, at(m * 6f, r * 0.93f))
            }
        } else {
            for (i in 0 until 12) {
                val major = i % 3 == 0
                drawLine(
                    if (major) Color.White else Dim,
                    at(i * 30f, r * (if (major) 0.80f else 0.86f)), at(i * 30f, r * 0.94f),
                    strokeWidth = r * (if (major) 0.035f else 0.02f), cap = StrokeCap.Round,
                )
            }
        }
        val hourDeg = (now.hour % 12 + now.minute / 60f) * 30f
        drawLine(Color.White, c, at(hourDeg, r * 0.5f), strokeWidth = r * 0.07f, cap = StrokeCap.Round)
        drawLine(Color.White, c, at(now.minute * 6f, r * 0.76f), strokeWidth = r * 0.04f, cap = StrokeCap.Round)
        drawCircle(Color.White, r * 0.06f, c)
    }
}

private fun nextAlarm(context: Context, now: LocalDateTime): String? {
    val trigger = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
        ?: return null
    val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(trigger), ZoneId.systemDefault())
    return when (t.toLocalDate()) {
        now.toLocalDate(), now.toLocalDate().plusDays(1) -> t.format(HM)
        else -> t.format(DateTimeFormatter.ofPattern("EEE HH:mm"))
    }
}
