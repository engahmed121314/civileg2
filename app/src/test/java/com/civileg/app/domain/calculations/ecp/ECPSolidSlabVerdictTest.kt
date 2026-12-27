// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/** Plumbing of the ECP solid-slab verdict, cover, exposure class and top mesh. Hand values: ECP 203-2025 Table 4-13, Eq 4-82 item 9. */
class ECPSolidSlabVerdictTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun solve(t: Double, exposure: Int = 1, confirmed: Boolean, fcu: Double = 25.0) = engine.designSlab(
        lxM = 4.0, lyM = 5.0, deadLoad = 2.5, liveLoad = 3.0, fcu = fcu, fy = 400.0, ts = t, preferredDiameter = 12,
        code = DesignCode.ECP, exposureClass = exposure, deflectionConditionsConfirmed = confirmed
    )

    // t = 150 >= 125.71 (Eq 4-82), class 1, t <= 160: both checks exempt once the conditions are confirmed.
    @Test fun confirmed_thin_slab_is_assessed() {
        val r = solve(150.0, confirmed = true)
        assertTrue(r.suggestions.toString(), r.serviceabilityAssessed)
        assertEquals(20.0, r.coverMm, 0.0)
        assertEquals(1, r.exposureClass)
        assertTrue(r.deflectionConditionsConfirmed)
        assertEquals(0.0, r.topMeshRequired, 0.0)
    }

    @Test fun unconfirmed_is_incomplete_with_not_assessed_check() {
        val r = solve(150.0, confirmed = false)
        assertFalse(r.serviceabilityAssessed)
        assertFalse(r.verdictComplete)
        assertTrue(r.safetyChecks.any { it.notAssessed && it.name.startsWith("Deflection") })
    }

    // t = 200 > 160: crack check required (NOT ASSESSED) and a top mesh is required: max(0.2 As, 5 x 50.27 = 251.3 mm2/m).
    @Test fun thick_slab_needs_top_mesh_and_crack_check() {
        val r = solve(200.0, confirmed = true)
        assertFalse(r.serviceabilityAssessed)
        assertTrue(r.safetyChecks.any { it.notAssessed && it.name.startsWith("Cracking") })
        assertTrue(r.topMeshRequired >= 251.3 - 0.1)
        assertTrue(r.topMeshBar.spacing in 50.0..200.0)
        assertTrue(r.safetyChecks.any { it.name.startsWith("Top mesh") })
    }

    // Class 3, fcu 25 -> 30 mm; class 3, fcu 30 -> 25 mm; class 3 also needs the crack-width check (not implemented).
    @Test fun exposure_class_sets_cover() {
        assertEquals(30.0, solve(150.0, 3, true, 25.0).coverMm, 0.0)
        assertEquals(25.0, solve(150.0, 3, true, 30.0).coverMm, 0.0)
        assertFalse(solve(150.0, 3, true).serviceabilityAssessed)
    }

    @Test fun incomplete_is_not_complete_but_fail_stays_fail() {
        // verdictComplete needs isSafe AND serviceabilityAssessed
        assertFalse(CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = false).verdictComplete)
        assertFalse(CalculatorEngine.SlabResult(isSafe = false, serviceabilityAssessed = true).verdictComplete)
        assertTrue(CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = true).verdictComplete)
    }

    @Test fun assessment_three_states() {
        assertEquals(CalculatorEngine.SlabAssessment.FAIL, CalculatorEngine.SlabResult(isSafe = false, serviceabilityAssessed = false).assessment)
        assertEquals(CalculatorEngine.SlabAssessment.FAIL, CalculatorEngine.SlabResult(isSafe = false, serviceabilityAssessed = true).assessment)
        assertEquals(CalculatorEngine.SlabAssessment.INCOMPLETE, CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = false).assessment)
        assertEquals(CalculatorEngine.SlabAssessment.COMPLETE, CalculatorEngine.SlabResult(isSafe = true, serviceabilityAssessed = true).assessment)
    }

    // Long-span layer: d = t - cover - db - db/2 (one bar diameter below the short layer). Square slab t = 200, cover 20, db 12 (defaults):
    // d_short = 200 - 20 - 6 = 174, d_long = 162. Same Mu in both directions, so As_long / As_short = z_short / z_long, and each As follows
    // z = d (0.5 + sqrt(0.25 - K/0.893)), K = Mu/(fcu b d^2), As = Mu / (fy/1.15 z)  (ECP 203-2025 K method, 4-2-1; the same formula as the engine, with the hand d).
    @Test fun long_layer_uses_lower_depth() {
        val slab = ECPSlab()
        val fcu = 25.0; val fy = 360.0; val load = 40.0; val a = 5000.0
        val r = slab.designTwoWaySlab(fcu, fy, 200.0, a, a, SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED),
            load, LoadCombination.DEAD_LIVE)
        val mu = r.momentCoefficients.positiveShort * load * a * a / 1e6 * 1e6   // N.mm/m
        fun asFor(d: Double): Double {
            val k = mu / (fcu * 1000.0 * d * d)
            val z = minOf(0.95 * d, d * (0.5 + Math.sqrt(0.25 - k / 0.893)))
            return mu / (fy / 1.15 * z)
        }
        val expShort = maxOf(asFor(174.0), 0.0)
        val expLong = asFor(162.0)
        assertTrue("steel must exceed the minimum for this test to bite", expShort > 0.6 / fy * 1000 * 200)
        assertEquals(expShort, r.shortDirection.requiredReinforcement, expShort * 0.005)
        assertEquals(expLong, r.longDirection.requiredReinforcement, expLong * 0.005)
        assertTrue(r.longDirection.requiredReinforcement > r.shortDirection.requiredReinforcement)
    }
}
