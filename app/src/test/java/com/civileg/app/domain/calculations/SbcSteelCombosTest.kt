// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SBCSteelDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D finding #13/#19 (SBC steel page): wind combos used 1.6W and a non-code
 * 1.2D+1.6L+0.5W; the ACI gravity pair was the unlabelled default.
 * Source: SBC 301-CR-18 (the load code) §2.3.2, Equation (2-1),
 * read off the page image:
 *   1.  1.4D
 *   2*. 1.4D + 1.7L + 0.5(Lr or R)
 *   3.  1.2D + 1.6(Lr or R) + (L or 0.5W)
 *   4.  1.2D + 1.0W + L + 0.5(Lr or R)
 *   5.  1.2D + 1.0E + L
 *   6.  0.9D + 1.0W
 *   7.  0.9D + 1.0E
 * Exception 1: "In Combination 2* of Equation (2-1), the load factor on D and L
 * may be reduced to 1.2D and 1.6L respectively, when special inspection
 * professional is employed and approved by the Building Official."
 *
 * So the gravity pair in the edition this engine cites is 1.4D + 1.7L, and
 * 1.2D + 1.6L exists only behind a condition the app cannot verify and does not
 * offer. The 2007 edition of SBC 301 carries the ASCE 7-05 set instead (1.2D+1.6L,
 * 1.6W), so the two editions differ - the engine follows the 2018 edition it cites.
 */
class SbcSteelCombosTest {
    private val combos = SBCSteelDesignEngine().getSBCDesignLoads(
        deadLoad = 100.0, liveLoad = 50.0, windLoad = 30.0, seismicLoad = 20.0)

    @Test fun defaultGravityIs14D17L() {
        assertEquals(1.4 * 100 + 1.7 * 50, combos[0].Pu, 1e-9)
        assertEquals(1.4, combos[0].factorD, 1e-9)
        assertEquals(1.7, combos[0].factorL, 1e-9)
    }
    /** The exception pair is not offered: its condition cannot be verified or offered here. */
    @Test fun specialInspectionPairIsNotOffered() {
        assertFalse(combos.any { it.factorD == 1.2 && it.factorL == 1.6 })
    }
    @Test fun noComboUses16W() {
        assertFalse(combos.any { it.factorW == 1.6 })
        assertTrue(combos.any { it.factorD == 0.9 && it.factorW == 1.0 })
        assertTrue(combos.any { it.factorD == 1.2 && it.factorL == 1.0 && it.factorW == 1.0 })
    }

}
