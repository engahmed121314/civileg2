// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 8.10.4 does not give one moment split for every span. 8.10.4.1 gives an interior span 0.65 Mo to negative
 * moment and 0.35 Mo to positive; 8.10.4.2 gives an end span the shares of Table 8.10.4.2, which turn on the edge
 * restraint - for a slab without beams the negative share is 0.70 in every row and the positive share is 0.57, 0.52
 * or 0.50, falling to 0.35 only when the exterior edge is fully restrained.
 *
 * The advanced slab page states neither the span position nor the edge restraint, so it designs for the governing
 * shares of that table and prints which shares it used and why. The interior-span pair it used to apply everywhere
 * understates an end span's positive moment by 39%.
 */
class ACIAdvancedSlabMomentSplitTest {
    private val engine = ACIAdvancedSlab()

    @Test
    fun theSharesAreTheGoverningOnesOfTable81042AndNotTheInteriorSpanPair() {
        val shares = engine.flatPlateMomentShares()
        assertEquals("negative share", 0.70, shares.negative, 1e-9)
        assertEquals("positive share", 0.57, shares.positive, 1e-9)
        assertTrue("the basis names the clause: ${shares.basis}", shares.basis.contains("8.10.4.2"))
        assertTrue("the basis says why the table governs: ${shares.basis}", shares.basis.contains("not inputs"))
        assertFalse("the interior-span negative share is not used", shares.negative == 0.65 && shares.positive == 0.35)
    }

    @Test
    fun thePagePrintsTheSharesItUsedAndTheClauseBehindThem() {
        val r = engine.designSlab(
            SlabType.FlatPlate(200.0, 6.0, 6.0, 400.0), 30.0, 420.0, 5.0, 3.0, null, LoadCombination.DEAD_LIVE
        )
        val note = r.flexureResult.codeNotes.single { it.startsWith("M- = ") }
        assertTrue("the printed split is the one applied: $note", note.contains("M- = 0.70×Mo"))
        assertTrue("the printed split is the one applied: $note", note.contains("M+ = 0.57×Mo"))
        assertTrue("the note names the clause: $note", note.contains("8.10.4.2"))
    }
}
