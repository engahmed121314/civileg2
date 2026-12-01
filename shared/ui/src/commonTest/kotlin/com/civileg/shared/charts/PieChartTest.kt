package com.civileg.shared.charts

import kotlin.test.*

class PieChartTest {
    @Test fun sweepsSumTo360() {
        val s = pieSweeps(listOf(60.0, 25.0, 15.0))
        assertEquals(360f, s.sum(), 0.01f)
        assertEquals(216f, s[0], 0.01f)
    }
    @Test fun badValuesAreZero() {
        assertEquals(listOf(0f, 360f), pieSweeps(listOf(Double.NaN, 5.0)))
        assertEquals(listOf(0f, 0f), pieSweeps(listOf(0.0, -1.0)))
        assertEquals(emptyList(), pieSweeps(emptyList()))
    }
    @Test fun percent() {
        assertEquals("60.0%", piePercent(60.0, 100.0))
        assertEquals("33.3%", piePercent(1.0, 3.0))
        assertEquals("0.0%", piePercent(1.0, 0.0))
    }
}
