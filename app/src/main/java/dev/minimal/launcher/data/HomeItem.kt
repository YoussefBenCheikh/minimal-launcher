package dev.minimal.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** What can sit on the home grid. */
enum class ItemType { APP, WIDGET, CLOCK, DATE, WEATHER }

/**
 * One thing on the home screen, placed on a grid of [Grid.COLS] x [Grid.ROWS] cells.
 * [col]/[row] is the top-left cell; [spanX]/[spanY] is how many cells it covers.
 */
data class HomeItem(
    val id: String = UUID.randomUUID().toString(),
    val type: ItemType,
    val col: Int,
    val row: Int,
    val spanX: Int,
    val spanY: Int,
    val packageName: String? = null,
    val className: String? = null,
    val widgetId: Int = -1,
    /** Look of a built-in widget, e.g. a clock style name. Null means the default. */
    val style: String? = null,
) {
    fun overlaps(other: HomeItem): Boolean =
        col < other.col + other.spanX && other.col < col + spanX &&
            row < other.row + other.spanY && other.row < row + spanY

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("col", col)
        put("row", row)
        put("spanX", spanX)
        put("spanY", spanY)
        packageName?.let { put("pkg", it) }
        className?.let { put("cls", it) }
        put("widgetId", widgetId)
        style?.let { put("style", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = HomeItem(
            id = o.getString("id"),
            type = ItemType.valueOf(o.getString("type")),
            col = o.getInt("col"),
            row = o.getInt("row"),
            spanX = o.getInt("spanX"),
            spanY = o.getInt("spanY"),
            packageName = o.optString("pkg").ifEmpty { null },
            className = o.optString("cls").ifEmpty { null },
            widgetId = o.optInt("widgetId", -1),
            style = o.optString("style").ifEmpty { null },
        )

        fun listToJson(items: List<HomeItem>): String =
            JSONArray().apply { items.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(s: String): List<HomeItem> {
            val arr = JSONArray(s)
            return (0 until arr.length()).mapNotNull {
                runCatching { fromJson(arr.getJSONObject(it)) }.getOrNull()
            }
        }
    }
}

object Grid {
    const val COLS = 4
    const val ROWS = 6

    fun fits(item: HomeItem): Boolean =
        item.col >= 0 && item.row >= 0 &&
            item.col + item.spanX <= COLS && item.row + item.spanY <= ROWS

    fun isFree(items: List<HomeItem>, candidate: HomeItem): Boolean =
        fits(candidate) && items.none { it.id != candidate.id && it.overlaps(candidate) }

    /**
     * The layout after moving [item] to (col,row). Whatever is in the way moves to [item]'s old
     * spot if it fits there, otherwise to the nearest free spot. Null if there is no room.
     */
    fun planMove(items: List<HomeItem>, item: HomeItem, col: Int, row: Int): List<HomeItem>? {
        val moved = item.copy(col = col, row = row)
        if (!fits(moved)) return null
        if (col == item.col && row == item.row) return items
        val placed = items.filter { it.id != item.id }.toMutableList()
        val bumped = placed.filter { it.overlaps(moved) }.sortedBy { it.row * COLS + it.col }
        placed.removeAll(bumped)
        placed.add(moved)
        for (b in bumped) {
            val home = b.copy(col = item.col, row = item.row)
            val spot = if (isFree(placed, home)) item.col to item.row
            else nearestSpot(placed, b.spanX, b.spanY, b.col, b.row) ?: return null
            placed.add(b.copy(col = spot.first, row = spot.second))
        }
        val byId = placed.associateBy { it.id }
        return items.map { byId.getValue(it.id) }
    }

    private fun nearestSpot(items: List<HomeItem>, spanX: Int, spanY: Int, nearCol: Int, nearRow: Int): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDist = Int.MAX_VALUE
        for (row in 0..ROWS - spanY) for (col in 0..COLS - spanX) {
            val probe = HomeItem(id = "probe", type = ItemType.APP, col = col, row = row, spanX = spanX, spanY = spanY)
            if (!isFree(items, probe)) continue
            val d = kotlin.math.abs(col - nearCol) + kotlin.math.abs(row - nearRow)
            if (d < bestDist) { bestDist = d; best = col to row }
        }
        return best
    }

    /** First free top-left cell for an item of this size, scanning row by row. */
    fun findSpot(items: List<HomeItem>, spanX: Int, spanY: Int): Pair<Int, Int>? {
        for (row in 0..ROWS - spanY) for (col in 0..COLS - spanX) {
            val probe = HomeItem(id = "probe", type = ItemType.APP, col = col, row = row, spanX = spanX, spanY = spanY)
            if (isFree(items, probe)) return col to row
        }
        return null
    }
}
