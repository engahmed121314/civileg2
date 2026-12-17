package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * The tap rule, tested on the drawing description itself: a footing under a column is the ordinary overlap on this
 * page, so the test starts from that pair rather than from a single element.
 */
class PlanHitTestTest {

    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("F1", "F1", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)

    private fun drawing(state: PlanState, colSizes: Map<String, Pair<Double, Double>>, ftgSizes: Map<String, Pair<Double, Double>>) =
        PlanDrawing.of(state, colSizes, ftgSizes)

    private fun base(): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0), listOf(4000.0)),
        columnTypes = listOf(col),
        footingTypes = listOf(ftg)
    ).place(PlanElementKind.COLUMN, "CT1", 0, 0)
        .place(PlanElementKind.FOOTING, "F1", 0, 0)

    @Test fun `a tap on a column standing on a footing means the column`() {
        val d = drawing(base(), mapOf("CT1" to (300.0 to 600.0)), mapOf("F1" to (1500.0 to 1500.0)))
        val hit = PlanHitTest.at(d, 0.0, 0.0)
        assertEquals(PlanElementKind.COLUMN, hit?.kind)
        assertEquals("C1", hit?.mark)
    }

    @Test fun `a tap on the footing's own edge means the footing`() {
        val d = drawing(base(), mapOf("CT1" to (300.0 to 600.0)), mapOf("F1" to (1500.0 to 1500.0)))
        // 600 mm out from the centre: outside the column, inside the footing.
        val hit = PlanHitTest.at(d, 600.0, 0.0)
        assertEquals(PlanElementKind.FOOTING, hit?.kind)
        assertEquals("F1", hit?.mark)
    }

    @Test fun `a tap on nothing means no member`() {
        val d = drawing(base(), mapOf("CT1" to (300.0 to 600.0)), mapOf("F1" to (1500.0 to 1500.0)))
        assertNull(PlanHitTest.at(d, 4000.0, 3000.0))
    }

    @Test fun `a member with no designed size is still tappable at its centre`() {
        val d = drawing(base(), emptyMap(), emptyMap())
        val hit = PlanHitTest.at(d, 0.0, 0.0)
        assertNotNull("an element with no size is drawn, so it can be pressed", hit)
        // Same centre and same (absent) size: the later element in the drawing wins, which is the one drawn on top.
        assertEquals(PlanElementKind.FOOTING, hit?.kind)
        assertNull(PlanHitTest.at(d, 4000.0, 3000.0))
    }

    @Test fun `the tolerance is the caller's, and a wider one reaches further`() {
        val d = drawing(base(), mapOf("CT1" to (300.0 to 600.0)), mapOf("F1" to (1500.0 to 1500.0)))
        // 760 mm from the centre is outside a 750 mm half-width; a 40 mm tolerance reaches it, none does not.
        assertNotNull(PlanHitTest.at(d, 760.0, 0.0, toleranceMm = 40.0))
        assertNull(PlanHitTest.at(d, 760.0, 0.0, toleranceMm = 0.0))
    }
}
