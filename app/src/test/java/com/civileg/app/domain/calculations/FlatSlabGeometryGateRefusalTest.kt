// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.utils.FlatSlabBarLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A panel whose column is as wide as the span is refused, and nothing that draws or prints bars is allowed to carry
 * a bar for it.
 *
 * The gate returned a result with four zero RebarResults and set no refusal field, so the card printed "phi0@0 mm" for
 * every strip and the drawing labelled every strip "0phi0@0 mm". A drawing that labels bars that were never designed
 * reads as a design, which is worse than no drawing at all.
 */
class FlatSlabGeometryGateRefusalTest {

    private fun panelAsWideAsItsSpan() = FlatSlabInput(
        panelType = PanelType.INTERIOR, lx = 4000.0, ly = 5000.0, slabThickness = 250.0,
        liveLoad = 5.0, columnWidth = 4000.0, columnDepth = 300.0
    )

    private fun assertRefused(r: FlatSlabResult, where: String) {
        val reason = r.notAssessedReason
        assertNotNull("$where: the gate did not state a refusal", reason)
        assertTrue("$where: the refusal does not carry the numbers: $reason", reason!!.contains("4000"))
        assertTrue("$where: the English mirror is missing", r.notAssessedReasonEn != null)
        // The absence the defect was about: no strip may offer a bar label on this path.
        assertNull("$where: the column strip top still offers a bar label", r.columnStripTopBarLabel)
        assertNull("$where: the column strip bottom still offers a bar label", r.columnStripBotBarLabel)
        assertNull("$where: the middle strip top still offers a bar label", r.middleStripTopBarLabel)
        assertNull("$where: the middle strip bottom still offers a bar label", r.middleStripBotBarLabel)
    }

    @Test
    fun `the ECP gate refuses in words and produces no bar label`() {
        assertRefused(ECPFlatSlab().design(panelAsWideAsItsSpan()), "ECP")
    }

    @Test
    fun `the shared ACI and SBC core carries the same refusal`() {
        // FlatSlab318Core is internal with a seven-argument constructor, so it is pinned at the source here: the gate
        // that ACI and SBC both route through sets the same two fields the ECP gate sets.
        val src = java.io.File("src/main/java/com/civileg/app/domain/calculations/FlatSlab318Core.kt").readText()
        assertTrue("the shared core gate does not set a refusal", src.contains("notAssessedReason = fsT("))
        assertTrue("the shared core gate has no English mirror", src.contains("notAssessedReasonEn = String.format("))
        assertTrue("the shared core gate lost its geometry test", src.contains("input.lx <= input.columnWidth || input.ly <= input.columnDepth"))
    }

    @Test
    fun `a zero bar produces no drawing label at all`() {
        // The exact string the drawing printed on this path.
        assertEquals("", FlatSlabBarLabel.of(RebarResult(0, 0, 0, 0.0, 0.0, 0.0)))
        // A designed bar still labels itself, count and all.
        assertEquals("6\u03c612@150 mm", FlatSlabBarLabel.of(RebarResult(6, 12, 150, 0.0, 0.0, 0.0)))
    }

    @Test
    fun `a designed panel still offers its labels`() {
        val r = ECPFlatSlab().design(
            FlatSlabInput(
                panelType = PanelType.INTERIOR, lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
                liveLoad = 3.0, columnWidth = 400.0, columnDepth = 400.0
            )
        )
        assertNull("a designed panel is not a refusal", r.notAssessedReason)
        assertTrue("a designed panel still prints its bars", r.columnStripTopBarLabel != null)
    }
}
