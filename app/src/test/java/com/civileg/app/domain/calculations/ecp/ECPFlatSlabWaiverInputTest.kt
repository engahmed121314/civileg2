// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-5-7-2: the waiver of the negative-moment transfer requirements is taken on the answers the page
 * collects, and a condition left blank stays unmet instead of becoming a zero that satisfies it.
 *
 * The panel is 6 x 7.5 m, 250 mm, 400 mm column, fcu 30, fy 400, live load 3 kN/m2: wu = 16.35 kN/m2, Q = 735.75 kN,
 * and Eq 6-25's beta for an interior column is 1.15, so Vu = 846.1 kN when the waiver is not taken.
 */
class ECPFlatSlabWaiverInputTest {
    private val engine = ECPFlatSlab()

    private fun input(panel: PanelType = PanelType.INTERIOR, adjacentSpan: Double? = null, beam: Double? = null, cant: Double? = null) =
        FlatSlabInput(
            panelType = panel, lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, floorFinish = 2.0, clearCover = 25.0,
            adjacentSpanMm = adjacentSpan, edgeBeamDepthMm = beam, cantileverBeyondColumnMm = cant
        )

    @Test
    fun `interior panel with an adjacent span equal to this one and a light live load takes the waiver`() {
        val r = engine.design(input(adjacentSpan = 7500.0))
        // Taken - but the waiver names 6-2-5-7-1 only, and beta comes from Eq 6-25 in 6-2-5-7-3, which 7-2 does not
        // dispense with. So the amplification stays and Vu is still 1.15 x Q = 846.1 kN.
        assertEquals(846.1, r.punchingShearVu, 1.0)
        assertTrue(
            "the note says the waiver is taken and that beta survives it: ${r.codeNotes}",
            r.codeNotes.any { it.contains("6-2-5-7-2") && it.contains("are waived") && it.contains("6-2-5-7-3") }
        )
    }

    @Test
    fun `interior panel with the adjacent-span answer left blank keeps the waiver untaken`() {
        val r = engine.design(input(adjacentSpan = null))
        // Not taken: beta = 1.15 is applied, and the note says the condition is not taken on this page.
        assertEquals(846.1, r.punchingShearVu, 1.0)
        assertTrue(
            "the note names the missing condition: ${r.codeNotes}",
            r.codeNotes.any { it.contains("6-2-5-7-2") && it.contains("not taken on this page") }
        )
    }

    @Test
    fun `interior panel with an adjacent span above a 120 percent ratio keeps the waiver untaken`() {
        val r = engine.design(input(adjacentSpan = 9375.0))
        assertEquals(846.1, r.punchingShearVu, 1.0)
    }

    @Test
    fun `edge panel with a rigid edge beam takes the waiver on either condition`() {
        // 3 x 250 mm = 750 mm, so an 800 mm beam satisfies 6-2-5-7-2(b) item 1 on its own. Edge column: Q = 367.9 kN,
        // and beta = 1.30 from 6-2-5-7-3 still applies, so Vu = 478.2 kN.
        val r = engine.design(input(panel = PanelType.EDGE, beam = 800.0))
        assertEquals(478.2, r.punchingShearVu, 1.0)
        assertTrue(
            "the edge waiver is recorded as taken: ${r.codeNotes}",
            r.codeNotes.any { it.contains("6-2-5-7-2") && it.contains("are waived") }
        )
    }

    @Test
    fun `edge panel with no answer on either condition keeps the waiver untaken`() {
        val r = engine.design(input(panel = PanelType.EDGE))
        assertEquals(478.2, r.punchingShearVu, 1.0)
    }
}
