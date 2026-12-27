// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
    private fun w(p: PanelType, live: Double = 3.0, adjacent: Double? = null, beam: Double? = null, cant: Double? = null, t: Double = 250.0, span: Double = 6000.0) =
        EcpMomentTransferWaiver.evaluate(p, live, adjacent, beam, cant, t, span)

    @Test
    fun `interior row - both conditions at their limits waive`() {
        // 4.0 <= 4, and a 7200 mm adjacent span against 6000 mm is a ratio of exactly 1.20, which is the clause's 20%
        // formed on the shorter span. Neither is "above", so both hold.
        assertTrue(w(PanelType.INTERIOR, live = 4.0, adjacent = 7200.0).applies)
    }

    @Test
    fun `interior row - the span, the ratio and the percentage all print, with the base named`() {
        // The clause prints no base for its 20%, so the app forms it on the shorter span and says so: a reader who
        // wants the difference on the longer span can see the ratio and form it himself.
        val r = w(PanelType.INTERIOR, live = 3.0, adjacent = 7200.0)
        assertTrue("the adjacent span prints: ${r.basis}", r.basis.contains("adjacent span 7200 mm"))
        assertTrue("the span it is compared against prints: ${r.basis}", r.basis.contains("against this span 6000 mm"))
        assertTrue("the ratio prints: ${r.basis}", r.basis.contains("ratio 1.20"))
        assertTrue("the percentage prints: ${r.basis}", r.basis.contains("= 20% of the shorter span"))
        assertTrue("and the base is named as the app's: ${r.basis}", r.basis.contains("base: the shorter span, which the clause does not print"))
        assertTrue("the Arabic row carries the same base: ${r.basisAr}", r.basisAr.contains("الأساس: البحر الأقصر"))
    }

    @Test
    fun `interior row - either condition failing means no waiver`() {
        // Live 4.01 is above 4 although the spans are equal (ratio 1.00, 0%).
        assertFalse(w(PanelType.INTERIOR, live = 4.01, adjacent = 6000.0).applies)
        // Spans 7500 and 6000: (7500 - 6000) / 6000 = 25% on the shorter span, above 20%, with live 3 within 4.
        assertFalse(w(PanelType.INTERIOR, live = 3.0, adjacent = 7500.0).applies)
    }

    @Test
    fun `interior row - an adjacent span that is not entered cannot satisfy the condition`() {
        val r = w(PanelType.INTERIOR, live = 3.0, adjacent = null)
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
        val r = w(PanelType.CORNER, live = 1.0, adjacent = 6000.0, beam = 5000.0, cant = 5000.0)
        assertFalse(r.applies)
        assertTrue(r.basis.contains("prints no waiver"))
    }
}
