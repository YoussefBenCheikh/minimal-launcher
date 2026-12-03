package dev.minimal.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CalculatorTest {
    private fun calc(s: String) = Calculator(s).evaluate()

    @Test fun basics() {
        assertEquals(87.0, calc("12*7+3"), 1e-9)
        assertEquals(14.0, calc("2+3*4"), 1e-9)
        assertEquals(20.0, calc("(2+3)*4"), 1e-9)
        assertEquals(1024.0, calc("2^10"), 1e-9)
        assertEquals(15.0, calc("20% * 75"), 1e-9)
        assertEquals(2.5, calc("10 ÷ 4"), 1e-9)
        assertEquals(36.0, calc("6x6"), 1e-9)
        assertEquals(-3.0, calc("-5+2"), 1e-9)
    }
}
