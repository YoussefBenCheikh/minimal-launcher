package dev.minimal.launcher.data

/** The time written out in two parts, 12-hour: 21:47 is ("nine", "forty-seven"), 9:00 is ("nine", "o'clock"). */
object TimeWords {
    private val ONES = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty")

    fun of(hour: Int, minute: Int): Pair<String, String> {
        val h12 = (hour % 12).let { if (it == 0) 12 else it }
        return ONES[h12] to minutes(minute)
    }

    private fun minutes(m: Int): String = when {
        m == 0 -> "o'clock"
        m < 10 -> "oh ${ONES[m]}"
        m < 20 -> ONES[m]
        m % 10 == 0 -> TENS[m / 10]
        else -> "${TENS[m / 10]}-${ONES[m % 10]}"
    }
}
