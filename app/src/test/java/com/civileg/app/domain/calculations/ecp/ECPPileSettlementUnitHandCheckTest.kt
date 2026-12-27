// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-02 settlement hand check (replaces PILE-SETTLE-1, whose formula had no printed source).
 *
 * Single-pile settlement: s = qw x Is / (Es x D) (Newcastle open foundation text Eq 6.92), Is from the
 * digitized Fig 6.66 influence chart (friction pile, nu 0.5, bilinear log-log table); group settlement
 * = Rs x single with Rs = n^0.5 (Eq 6.96, exponent Phi = 0.5). Pile modulus Ec = 4400 x sqrt(fcu)
 * (ECP 203 4-1-1-1, the repo's ECP formula).
 *
 * Default page inputs with Es = 20 MPa, allowable 25 mm: qw = 2000/4 = 500 kN, D 0.6 m, L 15 m,
 *   Ep   = 4400 x sqrt(30) = 24099.79 MPa -> Kp = Ep/Es = 1204.99, L/D = 25
 *   Is   = 0.086483  (table: L/D 25 -> 0.0875 at Kp 1000 and 0.0744 at Kp 10000, log-log between curves)
 *   single = 500 x 0.086483 / (20000 x 0.6) x 1000 = 3.6034 mm
 *   group  = 3.6034 x sqrt(4)                        = 7.2069 mm  <= 25 mm -> passes
 * With Es not entered the row is not computed at all: the page asks for the value with a plain prompt
 * and the SAFE verdict stays out of reach (PILE-02).
 */
class ECPPileSettlementUnitHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun settlementFollowsTheEnteredSoilModulus() {
        val r = engine.calculateSettlement(PileInput(soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
        assertTrue(r.computed)
        assertEquals(3.6034, r.immediateSettlement, 1e-3)
        assertEquals(0.0, r.consolidationSettlement, 1e-9)
        assertEquals(7.2069, r.totalSettlement, 1e-3)
        assertEquals(25.0, r.allowableSettlement, 1e-9)
        assertTrue(r.isOk)
    }

    @Test
    fun missingModulusIsNotComputed() {
        val r = engine.calculateSettlement(PileInput())
        assertFalse(r.computed)
        assertEquals(0.0, r.totalSettlement, 1e-9)
        assertFalse(r.isOk)
    }
}
