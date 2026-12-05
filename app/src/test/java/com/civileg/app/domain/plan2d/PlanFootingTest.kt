package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanFootingTest {

    @Test
    fun `a designed footing draws at its designed size and names its kind`() {
        val d = PlanFooting.drawing(
            PlanFootingResult(
                FootingKind.ISOLATED, lengthMm = 2200.0, widthMm = 2200.0, thicknessMm = 400.0,
                status = FootingStatus.DESIGNED
            )
        ) as FootingDrawing.Outline
        assertEquals(2200.0, d.lengthMm, 1e-9)
        assertEquals(2200.0, d.widthMm, 1e-9)
        assertTrue(d.note.startsWith("ISOLATED"))
        assertTrue(d.note.contains("t 400"))
    }

    @Test
    fun `a footing with no designed size draws a no-result marker`() {
        // No verdict at all: the legend says there is no result.
        val none = PlanFooting.drawing(PlanFootingResult(FootingKind.STRIP, null, null))
            as FootingDrawing.Marker
        assertEquals(FootingStatus.NO_RESULT, none.status)
        assertEquals("NO RESULT", none.legend)
        // A design that passed but gave no plan dimensions is named as that, not as a missing result.
        val passed = PlanFooting.drawing(
            PlanFootingResult(FootingKind.STRIP, null, null, status = FootingStatus.DESIGNED)
        ) as FootingDrawing.Marker
        assertEquals("NO DIMENSIONS", passed.legend)
        // A zero size is not a size: it is the absence of a result written as zero.
        val z = PlanFooting.drawing(PlanFootingResult(FootingKind.STRIP, 0.0, 0.0, status = FootingStatus.DESIGNED))
        assertTrue(z is FootingDrawing.Marker)
    }

    @Test
    fun `an unsafe design draws a distinct marker even when it has a size`() {
        val d = PlanFooting.drawing(
            PlanFootingResult(
                FootingKind.ISOLATED, lengthMm = 2400.0, widthMm = 2400.0, thicknessMm = 500.0,
                status = FootingStatus.UNSAFE
            )
        ) as FootingDrawing.Marker
        assertEquals(FootingStatus.UNSAFE, d.status)
        assertEquals("UNSAFE", d.legend)
    }

    @Test
    fun `a pile cap names its pile count and diameter, and no pile symbols`() {
        val d = PlanFooting.drawing(
            PlanFootingResult(
                FootingKind.PILE_CAP, 2400.0, 2400.0, 900.0, piles = 4, pileDiameterMm = 600.0,
                status = FootingStatus.DESIGNED
            )
        ) as FootingDrawing.Outline
        assertTrue(d.note.contains("4 PILES"))
        assertTrue(d.note.contains("D600"))
    }

    @Test
    fun `a row without a verdict is not a pass`() {
        assertEquals(FootingStatus.NO_RESULT, PlanDesignLink.statusOf(null))
        assertEquals(FootingStatus.DESIGNED, PlanDesignLink.statusOf(true))
        assertEquals(FootingStatus.UNSAFE, PlanDesignLink.statusOf(false))
        val d = PlanFooting.drawing(
            PlanFootingResult(FootingKind.ISOLATED, 2000.0, 2000.0, status = PlanDesignLink.statusOf(null))
        )
        // It still draws at its size, but the legend never calls it passed: the marker path is for no size.
        assertTrue(d is FootingDrawing.Outline)
    }

    @Test
    fun `footing kinds come from the design type and the tag the save path writes`() {
        assertEquals(FootingKind.COMBINED, PlanDesignLink.footingKindOf("COMBINED_FOOTING", null))
        assertEquals(FootingKind.PILE_CAP, PlanDesignLink.footingKindOf("PILE_FOUNDATION", null))
        assertEquals(FootingKind.STRIP, PlanDesignLink.footingKindOf("FOOTING", "STRIP"))
        assertEquals(FootingKind.RAFT, PlanDesignLink.footingKindOf("FOOTING", " raft "))
        assertEquals(FootingKind.ISOLATED, PlanDesignLink.footingKindOf("FOOTING", null))
        assertEquals(FootingKind.COMBINED, PlanDesignLink.footingKindOf("FOOTING", null, isCombined = true))
        assertEquals(null, PlanDesignLink.footingKindOf("SLAB", null))
        assertEquals(null, PlanDesignLink.footingKindOf(null, "STRIP"))
    }

    @Test
    fun `a strip needs a drawn run as well as a designed width`() {
        assertEquals(null, PlanDesignLink.stripLengthMm(null))
        assertEquals(null, PlanDesignLink.stripLengthMm(0.0))
        assertEquals(6000.0, PlanDesignLink.stripLengthMm(6000.0)!!, 1e-9)
    }
}
