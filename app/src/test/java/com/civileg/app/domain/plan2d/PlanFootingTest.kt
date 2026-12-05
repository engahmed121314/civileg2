package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanFootingTest {

    @Test
    fun `a designed footing draws at its designed size and names its kind`() {
        val o = PlanFooting.outline(
            PlanFootingResult(FootingKind.ISOLATED, lengthMm = 2200.0, widthMm = 2200.0, thicknessMm = 400.0),
            "F1"
        )
        assertEquals(2200.0, o!!.lengthMm, 1e-9)
        assertEquals(2200.0, o.widthMm, 1e-9)
        assertTrue(o.note.startsWith("ISOLATED"))
        assertTrue(o.note.contains("t 400"))
    }

    @Test
    fun `a footing with no designed size draws nothing but a marker`() {
        assertNull(PlanFooting.outline(PlanFootingResult(FootingKind.STRIP, null, null), "F2"))
        // A zero size is not a size: it is the absence of a result written as zero.
        assertNull(PlanFooting.outline(PlanFootingResult(FootingKind.STRIP, 0.0, 0.0), "F2"))
    }

    @Test
    fun `a pile cap names its pile count and diameter, and no pile symbols`() {
        val o = PlanFooting.outline(
            PlanFootingResult(FootingKind.PILE_CAP, 2400.0, 2400.0, 900.0, piles = 4, pileDiameterMm = 600.0),
            "F3"
        )
        assertTrue(o!!.note.contains("4 PILES"))
        assertTrue(o.note.contains("D600"))
    }
}
