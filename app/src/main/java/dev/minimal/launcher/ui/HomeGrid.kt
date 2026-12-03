package dev.minimal.launcher.ui

import android.widget.FrameLayout
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import dev.minimal.launcher.data.AppEntry
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Grid
import dev.minimal.launcher.data.HomeItem
import dev.minimal.launcher.data.ItemType
import dev.minimal.launcher.widgets.WidgetHost
import java.time.LocalDateTime
import kotlin.math.roundToInt

val Tile = Color(0xB3141414)
private val TileShape = RoundedCornerShape(22.dp)

/** Pixel size of one grid cell, reported up so new widgets can be given a fitting size. */
data class CellSize(val widthPx: Int, val heightPx: Int, val widthDp: Float, val heightDp: Float)

/** How small and large a widget may be resized, in cells. */
data class SpanLimits(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeGrid(
    items: List<HomeItem>,
    editMode: Boolean,
    now: LocalDateTime,
    location: Pair<Double, Double>?,
    apps: Apps,
    appsByKey: Map<String, AppEntry>,
    widgetHost: WidgetHost,
    onEnterEdit: () -> Unit,
    onExitEdit: () -> Unit,
    onMove: (HomeItem, Int, Int) -> Unit,
    onRemove: (HomeItem) -> Unit,
    onResize: (HomeItem, Int, Int) -> Unit,
    limitsOf: (HomeItem) -> SpanLimits?,
    onOpen: (HomeItem) -> Unit,
    /** A tap on an item in edit mode (the clock opens its style picker). */
    onEditTap: (HomeItem) -> Unit = {},
    onCellSize: (CellSize) -> Unit,
    refresh: Int = 0,
    iconStyle: String = "original",
    weatherForce: Int = 0,
    placeName: String? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .pointerInput(editMode) {
                detectTapGestures(
                    onTap = { if (editMode) onExitEdit() },
                    onLongPress = {
                        if (!editMode) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEnterEdit()
                        }
                    },
                )
            },
    ) {
        val cellW = constraints.maxWidth / Grid.COLS
        val cellH = constraints.maxHeight / Grid.ROWS
        val cellWDp = with(density) { cellW.toDp() }
        val cellHDp = with(density) { cellH.toDp() }
        LaunchedEffect(cellW, cellH) {
            onCellSize(CellSize(cellW, cellH, cellWDp.value, cellHDp.value))
        }

        var dragId by remember { mutableStateOf<String?>(null) }
        var dragOffset by remember { mutableStateOf(Offset.Zero) }
        var resizeId by remember { mutableStateOf<String?>(null) }
        var resizeDelta by remember { mutableStateOf(Offset.Zero) }
        val editNow by rememberUpdatedState(editMode)

        val jiggle = rememberInfiniteTransition(label = "jiggle")
        val angle by jiggle.animateFloat(
            initialValue = -1.3f, targetValue = 1.3f,
            animationSpec = infiniteRepeatable(tween(130), RepeatMode.Reverse), label = "angle",
        )

        // While dragging: where it would land, and where everything else would move to make room.
        val dragged = items.firstOrNull { it.id == dragId }
        val target = dragged?.let { targetCell(it, dragOffset, cellW, cellH) }
        val plan = if (dragged != null && target != null) {
            Grid.planMove(items, dragged, target.first, target.second)
        } else null
        if (dragged != null && target != null) {
            Box(
                Modifier
                    .offset { IntOffset(target.first * cellW, target.second * cellH) }
                    .size(cellWDp * dragged.spanX, cellHDp * dragged.spanY)
                    .padding(6.dp)
                    .border(
                        2.dp,
                        if (plan != null) Color(0x88FFFFFF) else Color(0xCCFF5252),
                        TileShape,
                    ),
            )
        }

        for (item in items) {
            androidx.compose.runtime.key(item.id) {
                val current by rememberUpdatedState(item)
                val isDragging = dragId == item.id
                val limits = if (editMode) limitsOf(item) else null
                val limitsNow by rememberUpdatedState(limits)
                val (spanX, spanY) = if (resizeId == item.id && limits != null) {
                    resizedSpans(item, resizeDelta, cellW, cellH, limits)
                } else item.spanX to item.spanY
                val phase = if (item.id.hashCode() % 2 == 0) 1f else -1f

                // Others slide smoothly to the spot the plan gives them.
                val planned = plan?.firstOrNull { it.id == item.id } ?: item
                val slide by animateIntOffsetAsState(
                    IntOffset(planned.col * cellW, planned.row * cellH), label = "slide",
                )

                Box(
                    Modifier
                        .offset {
                            if (isDragging) IntOffset(
                                (item.col * cellW + dragOffset.x).roundToInt(),
                                (item.row * cellH + dragOffset.y).roundToInt(),
                            ) else slide
                        }
                        .size(cellWDp * spanX, cellHDp * spanY)
                        .zIndex(if (isDragging || resizeId == item.id) 1f else 0f)
                        .graphicsLayer {
                            rotationZ = if (editMode && !isDragging && resizeId != item.id) angle * phase / item.spanX else 0f
                            val s = if (isDragging) 1.06f else 1f
                            scaleX = s; scaleY = s
                        }
                        // One gesture for everything, like iOS: hold to start editing, then keep
                        // your finger down and drag. In edit mode, just drag.
                        .pointerInput(item.id, cellW, cellH) {
                            val slop = viewConfiguration.touchSlop
                            val holdMs = viewConfiguration.longPressTimeoutMillis
                            val corner = 40.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val p = down.position
                                if (editNow) {
                                    // Leave the − badge and the resize handle to themselves.
                                    if (p.x < corner && p.y < corner) return@awaitEachGesture
                                    if (limitsNow != null && p.x > size.width - corner && p.y > size.height - corner) {
                                        return@awaitEachGesture
                                    }
                                }
                                var held = false
                                if (!editNow) {
                                    var moved = Offset.Zero
                                    val ended = withTimeoutOrNull(holdMs) {
                                        while (true) {
                                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!ch.pressed) break
                                            moved += ch.positionChange()
                                            if (moved.getDistance() > slop) break // a swipe or scroll, not ours
                                        }
                                        true
                                    }
                                    if (ended != null) return@awaitEachGesture
                                    held = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onEnterEdit()
                                }
                                var dragging = false
                                var total = Offset.Zero
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) {
                                        if (held || dragging) ch.consume() // no click after a hold
                                        break
                                    }
                                    val d = ch.positionChange()
                                    if (!dragging) {
                                        total += d
                                        if (total.getDistance() > slop) {
                                            dragging = true
                                            dragId = current.id
                                            dragOffset = total
                                        }
                                    } else {
                                        dragOffset += d
                                    }
                                    if (held || dragging) ev.changes.forEach { it.consume() }
                                }
                                if (dragging) {
                                    val (c, r) = targetCell(current, dragOffset, cellW, cellH)
                                    onMove(current, c, r)
                                }
                                dragId = null
                                dragOffset = Offset.Zero
                            }
                        }
                        .padding(6.dp),
                ) {
                    val open = Modifier.clickable { onOpen(item) }
                    when (item.type) {
                        ItemType.APP -> {
                            val app = appsByKey["${item.packageName}/${item.className}"]
                            AppIcon(
                                label = app?.label ?: "?",
                                // [app] is a new entry whenever the app list reloads (e.g. an app
                                // updated), so its new icon shows without restarting the launcher.
                                icon = remember(item.packageName, item.className, iconStyle, app) {
                                    apps.icon(item.packageName ?: "", item.className ?: "")
                                },
                                modifier = if (editMode) Modifier else open,
                            )
                        }
                        ItemType.CLOCK -> Box(
                            Modifier.fillMaxSize().clip(TileShape).background(Tile)
                                .then(if (editMode) Modifier else open),
                        ) { ClockWidget(now, location, ClockStyle.of(item.style)) }
                        ItemType.DATE -> Box(
                            Modifier.fillMaxSize().clip(TileShape).background(Tile)
                                .then(if (editMode) Modifier else open),
                        ) { DateWidget(now) }
                        ItemType.WEATHER -> Box(
                            Modifier.fillMaxSize().clip(TileShape).background(Tile)
                                .then(if (editMode) Modifier else open),
                        ) { WeatherWidget(location, placeName, refresh, weatherForce) }
                        ItemType.WIDGET -> {
                            LaunchedEffect(item.widgetId, item.spanX, item.spanY, cellW, cellH) {
                                widgetHost.updateSize(
                                    item.widgetId,
                                    (cellWDp.value * item.spanX).toInt() - 12,
                                    (cellHDp.value * item.spanY).toInt() - 12,
                                )
                            }
                            AndroidView(
                                factory = { ctx -> widgetHost.view(item.widgetId) ?: FrameLayout(ctx) },
                                modifier = Modifier.fillMaxSize().clip(TileShape),
                            )
                        }
                    }

                    if (editMode) {
                        // Swallows touches in edit mode, so widgets don't react while you move them.
                        // A plain tap (no drag) is passed on, e.g. to open the clock's style picker.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        var tap = true
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == down.id }
                                            // The item's own handler consumes once it becomes a drag.
                                            if (ch == null || ch.isConsumed) tap = false
                                            ev.changes.forEach { it.consume() }
                                            if (ch == null || !ch.pressed) break
                                        }
                                        if (tap) onEditTap(current)
                                    }
                                },
                        )
                        if (limits != null) {
                            ResizeHandle(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(HandleOverhang, HandleOverhang)
                                    .pointerInput(item.id, cellW, cellH) {
                                        detectDragGestures(
                                            onDragStart = {
                                                resizeId = current.id
                                                resizeDelta = Offset.Zero
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                resizeDelta += amount
                                            },
                                            onDragEnd = {
                                                val l = limitsNow
                                                if (l != null) {
                                                    val (x, y) = resizedSpans(current, resizeDelta, cellW, cellH, l)
                                                    onResize(current, x, y)
                                                }
                                                resizeId = null
                                                resizeDelta = Offset.Zero
                                            },
                                            onDragCancel = {
                                                resizeId = null
                                                resizeDelta = Offset.Zero
                                            },
                                        )
                                    },
                            )
                        }
                        RemoveBadge(
                            onClick = { onRemove(item) },
                            modifier = Modifier.align(Alignment.TopStart).offset((-6).dp, (-6).dp),
                        )
                    }
                }
            }
        }
    }
}

private fun resizedSpans(item: HomeItem, delta: Offset, cellW: Int, cellH: Int, l: SpanLimits): Pair<Int, Int> {
    val x = ((item.spanX * cellW + delta.x) / cellW).roundToInt()
        .coerceIn(l.minX, minOf(l.maxX, Grid.COLS - item.col))
    val y = ((item.spanY * cellH + delta.y) / cellH).roundToInt()
        .coerceIn(l.minY, minOf(l.maxY, Grid.ROWS - item.row))
    return x to y
}

private val HandleOverhang = 8.dp

/**
 * The corner you drag to resize: a white bracket that hugs the widget's rounded corner,
 * with a soft shadow so it shows on light wallpapers. The touch area is bigger than what you see.
 */
@Composable
private fun ResizeHandle(modifier: Modifier = Modifier) {
    Canvas(modifier.size(48.dp)) {
        val o = HandleOverhang.toPx() // how far the box sticks out past the widget's corner
        val r = 22.dp.toPx() // the widget's corner radius
        val gap = 3.dp.toPx() // bracket sits just outside the edge
        val tail = 10.dp.toPx() // straight part on each side of the curve
        val cx = size.width - o
        val cy = size.height - o
        val radius = r + gap
        val bracket = Path().apply {
            moveTo(cx + gap, cy - r - tail)
            lineTo(cx + gap, cy - r)
            arcTo(
                rect = Rect(Offset(cx - r, cy - r), radius),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false,
            )
            lineTo(cx - r - tail, cy + gap)
        }
        drawPath(bracket, Color(0x66000000), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
        drawPath(bracket, Color.White, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
    }
}

private fun targetCell(item: HomeItem, offset: Offset, cellW: Int, cellH: Int): Pair<Int, Int> {
    val c = ((item.col * cellW + offset.x) / cellW).roundToInt().coerceIn(0, Grid.COLS - item.spanX)
    val r = ((item.row * cellH + offset.y) / cellH).roundToInt().coerceIn(0, Grid.ROWS - item.spanY)
    return c to r
}

@Composable
fun AppIcon(label: String, icon: android.graphics.Bitmap?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Image(icon.asImageBitmap(), contentDescription = label, modifier = Modifier.size(54.dp))
        } else {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(Tile))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label, color = Color.White, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RemoveBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(0xFF555555))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("−", color = Color.White, fontSize = 16.sp)
    }
}
