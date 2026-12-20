package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PanelType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-5-7-2, hand-checked against the clause text (interior: both of live load <= 4 kN/m2 and adjacent
 * spans within 20%; edge: either of an edge beam >= 3 t deep or a cantilever >= span/4; nothing printed for corner).
 */
class EcpMomentTransferWaiverTest {
    private fun w(p: PanelType, live: Double = 3.0, diff: Double? = null, beam: Double? = null, cant: Double? = null, t: Double = 250.0, span: Double = 6000.0) =
        EcpMomentTransferWaiver.evaluate(p, live, diff, beam, cant, t, span)

    @Test
    fun `interior row - both conditions at their limits waive`() {
        // 4.0 <= 4 and 20 <= 20: neither is "above", so both hold.
        assertTrue(w(PanelType.INTERIOR, live = 4.0, diff = 20.0).applies)
    }

    @Test
    fun `interior row - either condition failing means no waiver`() {
        // Live 4.01 is above 4 although the spans are equal (0%).
        assertFalse(w(PanelType.INTERIOR, live = 4.01, diff = 0.0).applies)
        // Spans 7500 and 6000: (7500 - 6000) / 6000 = 25% is above 20%, with live 3 within 4.
        assertFalse(w(PanelType.INTERIOR, live = 3.0, diff = 25.0).applies)
    }

    @Test
    fun `interior row - an adjacent span that is not entered cannot satisfy the condition`() {
        val r = w(PanelType.INTERIOR, live = 3.0, diff = null)
        assertFalse(r.applies)
        assertTrue(r.basis.contains("adjacent-span condition is not taken"))
        assertTrue(r.basis.contains("live load 3 kN/m2 is within 4"))
    }

    @Test
    fun `edge row - the edge beam at exactly three slab thicknesses waives, one mm less does not`() {
        // 3 x 250 = 750 mm.
        assertTrue(w(PanelType.EDGE, beam = 750.0).applies)
        assertFalse(w(PanelType.EDGE, beam = 749.0).applies)
    }

    @Test
    fun `edge row - the cantilever at exactly a quarter of the span waives, one mm less does not`() {
        // 6000 / 4 = 1500 mm.
        assertTrue(w(PanelType.EDGE, cant = 1500.0).applies)
        assertFalse(w(PanelType.EDGE, cant = 1499.0).applies)
    }

    @Test
    fun `edge row - either alone is enough, neither entered is no waiver`() {
        assertTrue(w(PanelType.EDGE, beam = 100.0, cant = 1500.0).applies)
        assertTrue(w(PanelType.EDGE, beam = 750.0, cant = 0.0).applies)
        assertFalse(w(PanelType.EDGE).applies)
    }

    @Test
    fun `corner row - nothing is printed, so every condition met still gives no waiver`() {
        val r = w(PanelType.CORNER, live = 1.0, diff = 0.0, beam = 5000.0, cant = 5000.0)
        assertFalse(r.applies)
        assertTrue(r.basis.contains("prints no waiver"))
    }

    @Test
    fun `an unanswered condition is reported as unanswered, so the page prints no row for it`() {
        // The row is written only once the answer is there. An engineer who has not entered the adjacent-span
        // difference has not been refused a waiver, and the row must not stand in for a prompt to fill the field.
        assertFalse(w(PanelType.INTERIOR, live = 1.0).answered)
        assertTrue(w(PanelType.INTERIOR, live = 1.0, diff = 0.0).answered)
        assertFalse(w(PanelType.EDGE).answered)
        assertTrue(w(PanelType.EDGE, beam = 750.0).answered)
        assertTrue(w(PanelType.EDGE, cant = 1500.0).answered)
        // A corner column has no waiver and needs no answer, so it is never a row waiting on a field.
        assertTrue(w(PanelType.CORNER).answered)
    }
}
