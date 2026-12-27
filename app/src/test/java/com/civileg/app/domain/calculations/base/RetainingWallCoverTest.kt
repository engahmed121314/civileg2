package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cover the design runs on, per code, in one place.
 *
 * The number decides the effective depth every steel area is computed from, and it was previously carried twice: by the
 * engine and by the screen's drawing, which disagreed on SBC - 75 mm designed, 65 mm drawn, against a note citing the
 * table for 75.
 */
class RetainingWallCoverTest {

    @Test
    fun aciAndSbcTakeTheCastAgainstGroundValueFromTheTable() {
        // ACI 318 Table 20.6.1.3.1, printed by SBC 304-CR-18 as its own Table 20.6.1.3.1: cast against and permanently
        // in contact with ground, all members, all reinforcement - 75 mm.
        assertEquals("ACI, earth face", 75.0, RetainingWallCover.mmFor(DesignCode.ACI), 0.001)
        assertEquals("SBC, earth face", 75.0, RetainingWallCover.mmFor(DesignCode.SBC), 0.001)
    }

    @Test
    fun ecpKeepsTheAppsOwnValue() {
        // No ECP clause is verified for this number; the drawing's note says so rather than implying one.
        assertEquals("ECP, earth face", 50.0, RetainingWallCover.mmFor(DesignCode.ECP), 0.001)
    }

    @Test
    fun theTwoCodeFamiliesThatShareATableShareTheNumber() {
        // A future edit that moves one of these without the other is the defect this object exists to prevent.
        assertEquals("ACI and SBC cite the same table, so they carry the same cover",
            RetainingWallCover.mmFor(DesignCode.ACI), RetainingWallCover.mmFor(DesignCode.SBC), 0.0)
    }
}
