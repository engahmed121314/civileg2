// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The solid kind used to return a flat plate on a fabricated 300 mm column. It must reach the same engine as the main slab page. */
class SBCSolidSlabKindTest {
    private val engine = SBCAdvancedSlab()

    private fun supports(e: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED) = SlabSupportConditions(e, e, e, e)

    private fun design(h: Double = 200.0, lx: Double = 5.0, ly: Double = 5.0, fc: Double = 30.0, dead: Double = 7.0, live: Double = 3.0) =
        engine.designSlab(SlabType.Solid(h, lx, ly, supports()), fc, 420.0, dead, live, null, LoadCombination.DEAD_LIVE, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)

    @Test
    fun agreesWithTheMainPageEngine() {
        val r = design()
        // The main page's SBC solid path: short strip carries the whole load, f'c as entered.
        val wu = 1.4 * 7.0 + 1.7 * 3.0
        val mainPage = SbcSolidSlab.strip(wu * 25.0 / 8.0, wu * 5.0 / 2.0, 30.0, 420.0, 200.0, 5000.0, 20.0, 10.0, "Short strip", "الشريط القصير")
        assertEquals(mainPage.requiredReinforcement, r.flexureResult.requiredReinforcement, 1e-6)
        assertEquals(mainPage.shearCapacity, r.shearCheck.shearCapacity, 1e-6)
        assertEquals(25.0, r.formworkArea, 1e-9)
    }

    @Test
    fun noFabricatedColumnOrPanel() {
        val r = design(lx = 4.0, ly = 9.0)
        assertEquals(36.0, r.formworkArea, 1e-9)
        assertEquals(4.0 * 9.0 * 200.0 / 1000.0, r.concreteVolume, 1e-9)
        assertTrue(r.codeNotes.any { it.contains("9.00 m") })
        assertFalse(r.codeNotes.any { it.contains("400") && it.contains("column") })
    }

    @Test
    fun longPanelIsDesignedOneWay() {
        val oneWay = design(lx = 3.0, ly = 8.0)
        assertTrue(oneWay.codeNotes.any { it.contains("One-way") })
        val twoWay = design(lx = 5.0, ly = 6.0)
        assertTrue(twoWay.codeNotes.any { it.contains("two-way") })
        assertTrue(twoWay.flexureResult.secondaryReinforcement > 0.0)
    }

    @Test
    fun spanSensitivity_momentGrowsWithSpanSquared() {
        val short = design(lx = 4.0, ly = 4.0)
        val long = design(lx = 6.0, ly = 6.0)
        assertTrue(long.flexureResult.requiredReinforcement > short.flexureResult.requiredReinforcement)
        assertTrue(long.shearCheck.appliedShear > short.shearCheck.appliedShear)
    }

    @Test
    fun inputChange_everyInputMovesTheResult() {
        val base = design()
        assertTrue(design(h = 250.0).flexureResult.requiredReinforcement != base.flexureResult.requiredReinforcement)
        assertTrue(design(fc = 40.0).flexureResult.requiredReinforcement != base.flexureResult.requiredReinforcement)
        assertTrue(design(dead = 9.0).shearCheck.appliedShear > base.shearCheck.appliedShear)
        assertTrue(design(ly = 8.0).formworkArea != base.formworkArea)
    }

    @Test
    fun overloadedSolidSlab_failsWithNamedReason() {
        val r = design(h = 120.0, lx = 8.0, ly = 8.0, dead = 9.0, live = 5.0)
        assertTrue(r.flexureResult.failedCheckReasons.orEmpty().isNotEmpty())
        assertFalse(r.flexureResult.isSafe)
    }

    @Test
    fun deflectionStaysNotAssessed() {
        val r = design(h = 150.0, lx = 7.0, ly = 7.0)
        // The state, not the verdict word: the note says the calculated deflection is required and names
        // the clause it is required under. "NOT ASSESSED" is the phrase Ahmed struck off the pages.
        assertTrue(r.deflectionCheck!!.message.contains("check required"))
        assertTrue(r.deflectionCheck!!.message.contains("24.2"))
        assertFalse(r.deflectionCheck!!.message.contains("NOT ASSESSED"))
        assertFalse(r.flexureResult.serviceabilityAssessed)
        // The "Deflection: 24.2 is not implemented" pair is written to the result's own warningsEn, not to the
        // strip's flexure result, which carries only the strip's flexure and shear findings.
        assertTrue(r.warningsEn.orEmpty().any { it.contains("24.2") })
    }
}
