package dev.minimal.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeWordsTest {
    @Test fun evening() = assertEquals("nine" to "forty-seven", TimeWords.of(21, 47))
    @Test fun onTheHour() = assertEquals("nine" to "o'clock", TimeWords.of(9, 0))
    @Test fun midnight() = assertEquals("twelve" to "o'clock", TimeWords.of(0, 0))
    @Test fun noon() = assertEquals("twelve" to "thirty", TimeWords.of(12, 30))
    @Test fun singleDigit() = assertEquals("seven" to "oh five", TimeWords.of(19, 5))
    @Test fun teen() = assertEquals("eleven" to "fifteen", TimeWords.of(23, 15))
}
