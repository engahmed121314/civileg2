// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * d is the distance from the extreme compression fibre to the centroid of the longitudinal tension steel - ACI
 * 318M-14 defines it that way in its notation, and SBC 304-CR-18 prints the same definition. For a column that is
 * h less the cover, the tie and half the bar, not h less the cover alone: the cover reaches the outside of the tie,
 * not the steel.
 *
 * Hand figures, 300 x 300, fcu 30 so f'c = 0.8 fcu = 24 MPa, cover 50, Dia 16 bars, sqrt(24) = 4.898979:
 *   tie 10 mm:  d = 300 - 50 - 10 - 8 = 232 mm -> Vc = 0.17 x 4.898979 x 300 x 232 / 1000 = 57.96 kN
 *   no tie:     d = 300 - 50 - 8      = 242 mm -> Vc = 60.46 kN, which the note names as the overstatement
 *   cover only: d = 300 - 50          = 250 mm -> Vc = 62.46 kN, what this function used to compute
 * The gap between the first and the third is the defect: 7.2 per cent of Vc credited for depth that is cover.
 */
class AciColumnShearEffectiveDepthTest {

    private fun vc(tieDiaMm: Double?) = ACIColumn().calculateShearDesign(
        Vu = 50.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0, cover = 50.0,
        longitudinalBarDia = 16.0, tieDiaMm = tieDiaMm
    ).Vc

    @Test
    fun `d runs to the centroid of the bar, not to the cover`() {
        assertEquals("tie 10 and Dia 16: d = 232 mm", 57.96, vc(10.0), 0.05)
        assertEquals("no tie supplied: d = 242 mm, half the bar still deducted", 60.46, vc(null), 0.05)
    }

    @Test
    fun `the capacity is below the cover-only figure it used to report`() {
        assertTrue("232 mm is 7.2 per cent below the old 250 mm depth", vc(10.0) < 62.46)
        assertTrue("and the tie diameter is what closes the gap", vc(10.0) < vc(null))
    }

    @Test
    fun `a missing tie diameter is said, not assumed`() {
        val notes = ACIColumn().calculateShearDesign(
            Vu = 50.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0, cover = 50.0,
            longitudinalBarDia = 16.0
        ).codeNotes.joinToString(" ")
        assertTrue("the note says the tie was not supplied: $notes", notes.contains("tie diameter not supplied"))
    }
}
