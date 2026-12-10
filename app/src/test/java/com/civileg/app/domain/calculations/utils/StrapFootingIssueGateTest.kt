package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross-consumer regression: a blocked strap footing issues nothing - no strap rows, no pad rows, no priced steel -
 * and a rejected pad is not made issuable by the strap bars being the element at fault.
 *
 * NOT RUN. This file is app-layer (CalculatorEngine, BbsGenerator) and has never been compiled or executed; it records
 * the rule for integration to run. The engine-side halves of the same rule are covered and green in
 * StrapFootingIssuedTest and SBCStrapFootingClearSpacingTest.
 */
class StrapFootingIssueGateTest {

    private val engine = CalculatorEngine()

    // 600 and 900 kN over 4.0 m, 350x450 and 400x500 columns, soil 180, fcu 28, fy 420, 400 mm strap beam.
    private fun medium(maxAggregateMm: Double?) = engine.calculateStrapFooting(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0,
        180.0, 28.0, 420.0, DesignCode.SBC, 16, 400.0, maxAggregateMm
    )

    @Test
    fun aRejectedStrapMatWithholdsTheStrapRowsAndThePricedSteel() {
        val r = medium(20.0)
        assertTrue(r.issueBlocked)
        assertTrue(r.issueReasonEn.isNotEmpty())
        assertEquals(0.0, r.steelWeight, 1e-9)
        assertTrue(BbsGenerator.generateStrapFootingBbs("S1", r, 4000.0).isEmpty())
    }

    @Test
    fun aRejectedPadIsNotIssuedEvenWhenTheStrapSteelIsFine() {
        // 100 kPa re-sizes the pads and it is a pad's own mat that fails. Its steel must not stay in the issued totals
        // merely because it is not strap steel, and no pad row may appear in the issued BBS.
        val r = engine.calculateStrapFooting(
            600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0,
            100.0, 28.0, 420.0, DesignCode.SBC, 16, 800.0, 20.0
        )
        assertTrue(r.issueBlocked)
        assertEquals(0.0, r.steelWeight, 1e-9)
        assertEquals(0.0, r.footing1.steelWeight, 1e-9)
        assertEquals(0.0, r.footing2.steelWeight, 1e-9)
        assertTrue(BbsGenerator.generateStrapFootingBbs("S1", r, 4000.0).isEmpty())
    }

    @Test
    fun anIssuableDesignStillIssuesItsRowsAndItsSteel() {
        val r = medium(20.0)
        assertFalse(r.issueBlocked)
        assertTrue(r.steelWeight > 0.0)
        assertTrue(BbsGenerator.generateStrapFootingBbs("S1", r, 4000.0).isNotEmpty())
    }
}
