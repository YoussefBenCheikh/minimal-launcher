package dev.minimal.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.cos
import kotlin.math.sin

/** Thin line icons for Open-Meteo weather codes, drawn to match the clock's thin type. */
@Composable
fun WeatherIcon(code: Int, isDay: Boolean, modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier) {
        val stroke = Stroke(width = size.minDimension * 0.06f, cap = StrokeCap.Round)
        val s = size.minDimension
        when (code) {
            0, 1 -> if (isDay) sun(center, s * 0.5f, color, stroke) else moon(center, s * 0.36f, color, stroke)
            2 -> {
                // Sun or moon peeking out behind a cloud.
                val cloud = cloudPath(Rect(Offset(s * 0.22f, s * 0.38f), Size(s * 0.78f, s * 0.5f)))
                clipPath(cloud, ClipOp.Difference) {
                    val c = Offset(s * 0.36f, s * 0.36f)
                    if (isDay) sun(c, s * 0.34f, color, stroke) else moon(c, s * 0.24f, color, stroke)
                }
                drawPath(cloud, color, style = stroke)
            }
            3 -> drawPath(cloudPath(Rect(Offset(s * 0.05f, s * 0.2f), Size(s * 0.9f, s * 0.6f))), color, style = stroke)
            45, 48 -> {
                drawPath(cloudPath(Rect(Offset(s * 0.12f, s * 0.08f), Size(s * 0.76f, s * 0.48f))), color, style = stroke)
                for (i in 0..1) {
                    val y = s * (0.72f + i * 0.16f)
                    drawLine(color, Offset(s * (0.12f + i * 0.1f), y), Offset(s * (0.88f - i * 0.1f), y), stroke.width, StrokeCap.Round)
                }
            }
            in 51..67, in 80..82 -> {
                topCloud(color, stroke)
                for (i in 0..2) {
                    val x = s * (0.3f + i * 0.2f)
                    drawLine(color, Offset(x, s * 0.7f), Offset(x - s * 0.07f, s * 0.92f), stroke.width, StrokeCap.Round)
                }
            }
            in 71..77, 85, 86 -> {
                topCloud(color, stroke)
                for (i in 0..2) {
                    val c = Offset(s * (0.3f + i * 0.2f), s * (if (i == 1) 0.88f else 0.78f))
                    drawCircle(color, radius = stroke.width * 0.9f, center = c)
                }
            }
            in 95..99 -> {
                topCloud(color, stroke)
                val bolt = Path().apply {
                    moveTo(s * 0.55f, s * 0.62f)
                    lineTo(s * 0.42f, s * 0.8f)
                    lineTo(s * 0.56f, s * 0.8f)
                    lineTo(s * 0.45f, s * 0.97f)
                }
                drawPath(bolt, color, style = stroke)
            }
            else -> drawPath(cloudPath(Rect(Offset(s * 0.05f, s * 0.2f), Size(s * 0.9f, s * 0.6f))), color, style = stroke)
        }
    }
}

private fun DrawScope.topCloud(color: Color, stroke: Stroke) {
    val s = size.minDimension
    drawPath(cloudPath(Rect(Offset(s * 0.08f, s * 0.04f), Size(s * 0.84f, s * 0.56f))), color, style = stroke)
}

/** A cloud: two bumps on top of a rounded base, merged into one outline. */
private fun cloudPath(r: Rect): Path {
    val w = r.width
    val h = r.height
    val base = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = r.left, top = r.top + h * 0.45f, right = r.right, bottom = r.bottom,
                radiusX = h * 0.275f, radiusY = h * 0.275f,
            ),
        )
    }
    val small = Path().apply { addOval(Rect(Offset(r.left + w * 0.12f, r.top + h * 0.28f), Size(w * 0.38f, w * 0.38f))) }
    val big = Path().apply { addOval(Rect(Offset(r.left + w * 0.34f, r.top), Size(w * 0.5f, w * 0.5f))) }
    val bumps = Path().apply { op(small, big, PathOperation.Union) }
    return Path().apply { op(base, bumps, PathOperation.Union) }
}

private fun DrawScope.sun(c: Offset, size: Float, color: Color, stroke: Stroke) {
    val r = size * 0.42f
    drawCircle(color, radius = r * 0.62f, center = c, style = stroke)
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        val from = Offset(c.x + (r * 0.95f * cos(a)).toFloat(), c.y + (r * 0.95f * sin(a)).toFloat())
        val to = Offset(c.x + (r * 1.3f * cos(a)).toFloat(), c.y + (r * 1.3f * sin(a)).toFloat())
        drawLine(color, from, to, stroke.width, StrokeCap.Round)
    }
}

private fun DrawScope.moon(c: Offset, r: Float, color: Color, stroke: Stroke) {
    val outer = Path().apply { addOval(Rect(c, r)) }
    val cut = Path().apply { addOval(Rect(Offset(c.x + r * 0.55f, c.y - r * 0.35f), r * 0.85f)) }
    drawPath(Path().apply { op(outer, cut, PathOperation.Difference) }, color, style = stroke)
}
