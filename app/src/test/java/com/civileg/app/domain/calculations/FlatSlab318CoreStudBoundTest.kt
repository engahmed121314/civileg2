package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 22.6.4.2 puts a critical section d/2 beyond the outermost stud line and sets no limit on the number of lines, so the
 * layout is bounded by the panel: off(k) = d + (k-1) s is the offset of the k-th line from the column face, a line fits
 * while off(k) <= halfSpan, and the count is floor((halfSpan - d) / s) + 1.
 *
 * The bound is pure arithmetic on three numbers, so it is pinned here by hand at its edges. This does not exercise the
 * design path (which needs a full FlatSlabInput to reach the stud branch); it pins the arithmetic that the design path
 * calls, which is where a hand-written bound goes wrong silently.
 */
class FlatSlab318CoreStudBoundTest {

    /** halfSpan 700, d 200, s 100: (700 - 200) / 100 = 5, so 6 lines, and off(6) = 200 + 5 x 100 = 700 sits on the limit. */
    @Test
    fun `exactly enough room keeps the last line that sits on the limit`() {
        assertEquals(6, FlatSlab318Core.studLinesThatFit(halfSpanMm = 700.0, d = 200.0, s = 100.0))
    }

    /** halfSpan 699: (699 - 200) / 100 = 4.99, so 5 lines; off(6) = 200 + 5 x 100 = 700 passes the limit by 1 mm. */
    @Test
    fun `one millimetre short drops the line that would cross the limit`() {
        assertEquals(5, FlatSlab318Core.studLinesThatFit(halfSpanMm = 699.0, d = 200.0, s = 100.0))
    }

    /** d equal to halfSpan: off(1) = d sits on the limit, nothing beyond it fits, so one line. */
    @Test
    fun `depth equal to the half span keeps one line`() {
        assertEquals(1, FlatSlab318Core.studLinesThatFit(halfSpanMm = 200.0, d = 200.0, s = 100.0))
    }

    /** Spacing larger than the room: (2800 - 213) / 3000 = 0.86, so the first line only. */
    @Test
    fun `spacing larger than the room keeps one line`() {
        assertEquals(1, FlatSlab318Core.studLinesThatFit(halfSpanMm = 2800.0, d = 213.0, s = 3000.0))
    }

    /** No room at all: halfSpan 150 < d 200, so even off(1) = 200 does not fit and no line can be placed. */
    @Test
    fun `half span less than the depth keeps no line`() {
        assertEquals(0, FlatSlab318Core.studLinesThatFit(halfSpanMm = 150.0, d = 200.0, s = 100.0))
    }
}
