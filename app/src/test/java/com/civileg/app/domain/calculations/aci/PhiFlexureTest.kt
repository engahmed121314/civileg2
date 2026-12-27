// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flexural resistance factor against hand figures, at the boundaries, inside the band, and on the grades where
 * the two codes differ.
 *
 * Every expected value is arithmetic done by hand from the two tables, not read out of the object: eps_ty = fy / Es;
 * the ACI tension-controlled limit is eps_ty + 0.003; the SBC limit is a fixed 0.005; phi runs linearly between the
 * yield strain and that limit.
 *
 * The tests on Grade 550 and Grade 280 are the ones that matter. At Grade 420 the two limits differ by 0.0001
 * (0.0051 against a fixed 0.005), so a Grade 420 suite separates them only if it happens to probe that one
 * hundredth of a thousandth; every other value passes under either rule. A suite that cannot tell the two codes
 * apart is how a shared rule goes wrong quietly, so the separating cases are written where the limits are far
 * apart: Grade 550, where ACI reaches 0.00575 and SBC stops at 0.005, and Grade 280, where ACI reaches 0.0044 and
 * SBC still needs 0.005.
 */
class PhiFlexureTest {

    private val tolerance = 1e-9
    private val aci = PhiFlexure.Code.ACI_318_19
    private val sbc = PhiFlexure.Code.SBC_304_CR_2018

    /** Grade 420: eps_ty = 0.0021. ACI limit 0.0051, SBC limit 0.005. */
    @Test
    fun grade420BothCodes() {
        assertEquals(0.0021, PhiFlexure.yieldStrain(420.0), tolerance)
        assertEquals(0.0051, PhiFlexure.tensionControlledStrain(420.0, aci), tolerance)
        assertEquals(0.005, PhiFlexure.tensionControlledStrain(420.0, sbc), tolerance)
        // Below the yield strain: compression-controlled on both.
        assertEquals(0.65, PhiFlexure.phi(0.0015, 420.0, aci), tolerance)
        assertEquals(0.65, PhiFlexure.phi(0.0015, 420.0, sbc), tolerance)
        // Exactly at the yield strain: still compression-controlled.
        assertEquals(0.65, PhiFlexure.phi(0.0021, 420.0, aci), tolerance)
        // ACI midway of 0.0021..0.0051 = 0.0036: 0.65 + 0.25 * 0.5 = 0.775.
        assertEquals(0.775, PhiFlexure.phi(0.0036, 420.0, aci), tolerance)
        // SBC midway of 0.0021..0.005 = 0.00355: 0.65 + 0.25 * (0.00145 / 0.0029) = 0.775.
        assertEquals(0.775, PhiFlexure.phi(0.00355, 420.0, sbc), tolerance)
        // ACI at 0.005 is still in the transition: 0.65 + 0.25 * (0.0029 / 0.003) = 0.891666...
        assertEquals(0.65 + 0.25 * (0.0029 / 0.003), PhiFlexure.phi(0.005, 420.0, aci), tolerance)
        // SBC at 0.005 is at its limit: 0.90.
        assertEquals(0.90, PhiFlexure.phi(0.005, 420.0, sbc), tolerance)
        assertEquals(0.90, PhiFlexure.phi(0.0055, 420.0, aci), tolerance)
    }

    /** Grade 550: eps_ty = 0.00275. ACI limit 0.00575, SBC limit 0.005. The codes part company here. */
    @Test
    fun grade550SeparatesTheTwoCodes() {
        assertEquals(0.00275, PhiFlexure.yieldStrain(550.0), tolerance)
        assertEquals(0.00575, PhiFlexure.tensionControlledStrain(550.0, aci), tolerance)
        assertEquals(0.005, PhiFlexure.tensionControlledStrain(550.0, sbc), tolerance)
        // At 0.0055: ACI is still in its transition, 0.65 + 0.25 * (0.00275 / 0.003) = 0.8791666...
        assertEquals(0.65 + 0.25 * (0.00275 / 0.003), PhiFlexure.phi(0.0055, 550.0, aci), tolerance)
        // At 0.0055: SBC has passed its fixed 0.005 limit: 0.90.
        assertEquals(0.90, PhiFlexure.phi(0.0055, 550.0, sbc), tolerance)
    }

    /** Grade 280: eps_ty = 0.0014. ACI limit 0.0044, SBC limit 0.005. The codes part company the other way. */
    @Test
    fun grade280SeparatesTheTwoCodes() {
        assertEquals(0.0014, PhiFlexure.yieldStrain(280.0), tolerance)
        assertEquals(0.0044, PhiFlexure.tensionControlledStrain(280.0, aci), tolerance)
        // At 0.0047 ACI is tension-controlled and SBC is still in its transition:
        // SBC 0.65 + 0.25 * (0.0047 - 0.0014) / (0.005 - 0.0014) = 0.65 + 0.25 * (0.0033 / 0.0036) = 0.879166...
        assertEquals(0.90, PhiFlexure.phi(0.0047, 280.0, aci), tolerance)
        assertEquals(0.65 + 0.25 * (0.0033 / 0.0036), PhiFlexure.phi(0.0047, 280.0, sbc), tolerance)
    }

    /** Spiral members take 0.75 at the compression-controlled end, and the same 0.90 at the top. */
    @Test
    fun spiralTakesTheHigherCompressionEnd() {
        assertEquals(0.75, PhiFlexure.phi(0.0015, 420.0, aci, spiral = true), tolerance)
        assertEquals(0.90, PhiFlexure.phi(0.0051, 420.0, aci, spiral = true), tolerance)
        // ACI midway: 0.75 + 0.15 * 0.5 = 0.825.
        assertEquals(0.825, PhiFlexure.phi(0.0036, 420.0, aci, spiral = true), tolerance)
    }

    /** The factor never falls as the strain rises, and never leaves the two limits, on either code. */
    @Test
    fun monotonicAndBounded() {
        for (code in listOf(aci, sbc)) {
            var previous = PhiFlexure.phi(0.0, 420.0, code)
            var strain = 0.0
            while (strain <= 0.012) {
                val phi = PhiFlexure.phi(strain, 420.0, code)
                assertTrue("phi must not fall as the strain rises on $code, at $strain", phi >= previous - tolerance)
                assertTrue("phi must stay within 0.65 and 0.90 on $code, at $strain", phi >= 0.65 - tolerance && phi <= 0.90 + tolerance)
                previous = phi
                strain += 0.0001
            }
        }
    }

    /** The predicates agree with the value they sit either side of. */
    @Test
    fun predicatesAgreeWithTheValue() {
        assertTrue(PhiFlexure.isTensionControlled(0.0055, 420.0, aci))
        assertFalse(PhiFlexure.isTensionControlled(0.005, 420.0, aci))
        assertTrue(PhiFlexure.isTensionControlled(0.005, 420.0, sbc))
        assertTrue(PhiFlexure.isCompressionControlled(0.0021, 420.0))
        assertFalse(PhiFlexure.isCompressionControlled(0.0022, 420.0))
        // A strain that is not a number is refused, not answered.
        var refused = false
        try { PhiFlexure.phi(Double.NaN, 420.0, aci) } catch (e: IllegalArgumentException) { refused = true }
        assertTrue("a NaN strain must be refused", refused)
    }
}
