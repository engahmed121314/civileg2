package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hordi plan draws the rib count the design states, and draws none when the design states none.
 *
 * The defect: the plan computed the count from the drawn width, which defaulted to a 4 m panel no caller passed, and
 * floored it at three - so a 500 mm spacing drew nine ribs on an invented panel and a two-rib panel was drawn as
 * three. The exported sheet already draws the stated count; the picture did not.
 */
class HordiPanelRibsTest {

    @Test
    fun `the stated count is the drawn count`() {
        assertEquals(14, HordiPanelRibs.drawn(14))
        assertEquals(9, HordiPanelRibs.drawn(9))
    }

    @Test
    fun `a two-rib panel is drawn as two ribs, not floored at three`() {
        assertEquals(2, HordiPanelRibs.drawn(2))
        assertEquals(1, HordiPanelRibs.drawn(1))
    }

    @Test
    fun `no stated count draws no ribs`() {
        assertNull(HordiPanelRibs.drawn(null))
        assertNull(HordiPanelRibs.drawn(0))
        assertNull(HordiPanelRibs.drawn(-3))
    }

    @Test
    fun `the plan reads that rule and computes no count from its own width`() {
        val src = java.io.File(
            "src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalHordiSlabDrawing.kt"
        ).readText()
        assertTrue(
            "the plan still derives a rib count from the drawn width",
            !src.contains("(safeWidthMm / ribSpacingMm).toInt() + 1")
        )
        assertTrue(
            "the plan still floors the rib count at three",
            !src.contains("coerceAtLeast(3)")
        )
        assertTrue("the plan does not read the rib rule", src.contains("HordiPanelRibs"))
    }
}
