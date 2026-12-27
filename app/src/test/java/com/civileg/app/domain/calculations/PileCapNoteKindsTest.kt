// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileWarningKind
import com.civileg.app.domain.calculations.base.PileCapResult
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every note a pile cap writes carries its kind, on both engines, and the kinds line up with the notes.
 *
 * The SBC cap wrote plain lines while the ECP cap recorded kinds, so on the SBC page every note read as BUILDING and
 * the explanation lines - "the strut-and-tie behaviour of a stocky cap is not checked", "column punching assumes an
 * interior column" - printed as if they changed how the cap is built. The ECP side recorded kinds but only for the two
 * flexure lines, written after a dozen unkinded ones, so the kinds landed on the wrong notes by position.
 *
 * Both are the same defect seen from two sides, and this pins the shape rather than the wording: one kind per note,
 * in the order the notes were written, and the explanation lines actually marked as explanations.
 */
class PileCapNoteKindsTest {

    private fun input() = PileCapInput(
        axialLoad = 2000.0, momentX = 50.0, numberOfPiles = 4, pileDiameter = 600.0,
        pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

    private fun assertOneKindPerNote(name: String, cap: PileCapResult) {
        assertEquals("$name: one kind per note, in the order they were written", cap.notes.size, cap.warningKinds.size)
        assertTrue("$name: the cap writes notes at all", cap.notes.isNotEmpty())
    }

    private fun kindOf(cap: PileCapResult, fragment: String): PileWarningKind? {
        val i = cap.notes.indexOfFirst { it.contains(fragment) }
        return if (i < 0) null else cap.warningKinds.getOrNull(i)
    }

    @Test
    fun `the SBC cap records a kind for every note it writes`() {
        val cap = SBCPileFoundation().designPileCap(input())
        assertOneKindPerNote("SBC", cap)
        assertEquals(
            "the strut-and-tie limitation is an explanation, not something that changes the cap",
            PileWarningKind.EXPLANATION, kindOf(cap, "strut-and-tie")
        )
        assertEquals(
            "the factored-load statement is an explanation",
            PileWarningKind.EXPLANATION, kindOf(cap, "Loads are service loads factored by")
        )
        assertEquals(
            "the second-layer assumption is an explanation",
            PileWarningKind.EXPLANATION, kindOf(cap, "Second reinforcement layer assumed")
        )
    }

    @Test
    fun `the ECP cap records a kind for every note it writes`() {
        val cap = ECPPileFoundation().designPileCap(input())
        assertOneKindPerNote("ECP", cap)
        assertEquals(
            "the strut-and-tie limitation is an explanation, not something that changes the cap",
            PileWarningKind.EXPLANATION, kindOf(cap, "strut-and-tie")
        )
        assertEquals(
            "the column-punching assumption is an explanation",
            PileWarningKind.EXPLANATION, kindOf(cap, "Column punching assumes an interior column")
        )
        assertEquals(
            "the second-layer assumption is an explanation",
            PileWarningKind.EXPLANATION, kindOf(cap, "Second reinforcement layer assumed")
        )
    }
}
