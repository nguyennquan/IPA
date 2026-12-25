package com.nguyennquan.rr2autofarmer.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTextTest {
    @Test fun `durations always show hours minutes and seconds`() {
        assertEquals("0:00:00", DisplayText.duration(0))
        assertEquals("0:42:10", DisplayText.duration((42 * 60 + 10) * 1_000L + 999))
        assertEquals("27:00:05", DisplayText.duration((27 * 3600 + 5) * 1_000L))
        assertEquals("0:00:00", DisplayText.duration(-5))
    }

    @Test fun `numbers use Vietnamese grouping`() {
        assertEquals("1.234.567", DisplayText.number(1_234_567))
        assertEquals("chưa rõ", DisplayText.number(null))
    }

    @Test fun `rates and percentages have one decimal`() {
        assertEquals("66,7%", DisplayText.percent(66.666))
        assertEquals("chưa có", DisplayText.percent(null))
        assertEquals("12,5", DisplayText.rate(12.5))
    }
}
