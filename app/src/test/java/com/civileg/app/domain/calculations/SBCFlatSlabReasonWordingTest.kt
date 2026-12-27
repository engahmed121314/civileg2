// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.sbc.SBCFlatSlab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An edge or corner panel whose moment transfer cannot be formed says which check did not run and why, in both
 * languages, and carries no status word in front of it or inside it. "Not assessed" told a reader nothing about
 * which check or what would change it, and the Arabic twin of it was user-facing text on the card and in the report.
 */
class SBCFlatSlabReasonWordingTest {

    private val engine = SBCFlatSlab()

    private fun edgePanel(drop: Boolean) = FlatSlabInput(
        panelType = PanelType.EDGE,
        lx = 6000.0, ly = 6000.0, slabThickness = 250.0,
        dropThickness = if (drop) 100.0 else 0.0,
        dropSizeX = if (drop) 2400.0 else 0.0,
        dropSizeY = if (drop) 2400.0 else 0.0,
        columnWidth = 500.0, columnDepth = 500.0,
        fcu = 30.0, fy = 420.0, liveLoad = 3.0, floorFinish = 2.0
    )

    @Test
    fun `the edge-panel note names the check that was not made, with no verdict word`() {
        listOf(false, true).forEach { drop ->
            val r = engine.design(edgePanel(drop))
            val printed = r.codeNotes.joinToString("\n")
            // The word the app forbids, in either language, anywhere on the card or in the report.
            assertFalse("no English status word, drop=$drop: $printed", printed.contains("NOT ASSESSED"))
            assertFalse("no Arabic status word, drop=$drop: $printed", printed.contains("غير مُقيَّم"))
            assertFalse("no lowercase status word either, drop=$drop: $printed",
                printed.contains("not assessed", ignoreCase = true))
            // And the row that replaces it names the check and the reason.
            assertTrue("the moment-transfer check is named, drop=$drop: $printed",
                printed.contains("moment-transfer"))
        }
    }

    @Test
    fun `the reason sentence carries no status word in front of it`() {
        val r = engine.design(edgePanel(false))
        val reason = r.notAssessedReason
        assertNotNull("an edge panel that cannot form the punching check carries a reason", reason)
        assertFalse("no English prefix: $reason", reason!!.startsWith("Not assessed"))
        assertFalse("no Arabic prefix: $reason", reason.startsWith("غير مُقيَّم"))
        assertFalse("no status word inside: $reason", reason.contains("not assessed", ignoreCase = true))
        assertFalse("no Arabic status word inside: $reason", reason.contains("غير مُقيَّم"))
        // It still says what did not run and why, which is the whole point of replacing the word.
        assertTrue("names the check: $reason", reason.contains("moment-transfer"))
    }
}
