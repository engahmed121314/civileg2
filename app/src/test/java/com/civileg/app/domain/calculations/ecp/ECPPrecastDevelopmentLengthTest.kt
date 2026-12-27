// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The precast path carried its own bond length, max(12 phi, fs phi / 3.5 sqrt(fcu)), citing a clause number that is
 * not the bond section, beside the shared object that implements ECP 203 Eq 4-66 with Eq 4-67's fbu. Two formulas for
 * the same bar means a slab and a beam can disagree about the same bar, and the inline one came out 2.7 times shorter.
 * These tests pin the shared object as the only formula and the number it produces on a defined fixture.
 */
class ECPPrecastDevelopmentLengthTest {

    private fun notes(
        thickness: Double = 200.0,
        width: Double = 0.6,
        length: Double = 6.0,
        topping: Double = 50.0
    ): List<String> {
        val slab = SlabType.Precast(
            thickness = thickness,
            width = width,
            length = length,
            toppingThickness = topping,
            prestressType = PrestressType.values().first()
        )
        return ECPAdvancedSlab()
            .designSlab(slab, 30.0, 400.0, 2.0, 3.0, null, LoadCombination.DEAD_LIVE)
            .flexureResult.codeNotes
    }

    @Test
    fun theBondLengthIsTheClauseLengthAndTheNoteSaysWhichEquation() {
        val n = notes()
        assertTrue(
            "the bond length must be the Eq 4-66 value, 583 mm at phi 12, fcu 30, fy 400: ${n.filter { it.contains("Ld") }}",
            n.any { it.contains("Ld = 583 mm") }
        )
        assertTrue(
            "the note must name the equation and the fbu it used: ${n.filter { it.contains("Ld basis") }}",
            n.any { it.contains("Eq. 4-66") && it.contains("fbu=0.30") }
        )
    }

    @Test
    fun theInlineCopyItReplacedWasMuchShorterOnTheSameBar() {
        // The old line was max(12 phi, fs phi / (3.5 sqrt(fcu))) with fs = fy / 1.15: at phi 12, fcu 30 and fy 400
        // that is max(144, 217.7) = 217.7 mm, against the clause's 583 mm on the same bar.
        val fs = 400.0 / 1.15
        val inline = maxOf(12.0 * 12.0, fs * 12.0 / (3.5 * Math.sqrt(30.0)))
        assertEquals(
            "the replaced inline form gives 217.7 mm at phi 12: expected 217.7, actual $inline",
            217.7, inline, 0.2
        )
        assertTrue(
            "the clause length must be longer than the copy it replaced: 583 mm against $inline mm",
            583.0 > inline
        )
    }
}
