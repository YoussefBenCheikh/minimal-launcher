package dev.minimal.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridTest {
    private fun app(id: String, col: Int, row: Int) = HomeItem(id = id, type = ItemType.APP, col = col, row = row, spanX = 1, spanY = 1)

    @Test
    fun droppingOnAnIconSwapsThem() {
        val items = listOf(app("a", 0, 4), app("b", 1, 4))
        val plan = Grid.planMove(items, items[0], 1, 4)!!
        assertEquals(1 to 4, plan[0].col to plan[0].row)
        assertEquals(0 to 4, plan[1].col to plan[1].row)
    }

    @Test
    fun widgetPushesIconsToNearestFreeSpots() {
        val clock = HomeItem(id = "c", type = ItemType.CLOCK, col = 0, row = 0, spanX = 2, spanY = 2)
        val items = listOf(clock, app("a", 2, 0), app("b", 3, 0))
        val plan = Grid.planMove(items, clock, 2, 0)!!
        assertEquals(2 to 0, plan[0].col to plan[0].row)
        // icons no longer overlap the clock
        plan.drop(1).forEach { assert(!it.overlaps(plan[0])) }
    }

    @Test
    fun refusesWhenTheWidgetHasNowhereToGo() {
        // A 2x2 widget at the top-left, icons everywhere else: dropping an icon on the
        // widget would need a new 2x2 space for it, and there is none.
        val big = HomeItem(id = "w", type = ItemType.WEATHER, col = 0, row = 0, spanX = 2, spanY = 2)
        val icons = (0 until Grid.COLS * Grid.ROWS).map { app("i$it", it % Grid.COLS, it / Grid.COLS) }
            .filter { !it.overlaps(big) }
        val items = listOf(big) + icons
        val icon = icons.first { it.col == 2 && it.row == 0 }
        assertNull(Grid.planMove(items, icon, 1, 1))
    }
}
