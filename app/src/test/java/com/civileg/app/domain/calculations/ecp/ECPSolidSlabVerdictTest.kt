package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/** Plumbing of the ECP solid-slab verdict, cover, exposure class and top mesh. Hand values: ECP 203-2025 Table 4-13 p.4-72, 4-3-2-4 p.4-72, Eq 4-82 p.4-66, 6-2-1-2-3 item 9 p.6-7. */
class ECPSolidSlabVerdictTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun solve(t: Double, exposure: Int = 1, confirmed: Boolean, fcu: Double = 25.0) = engine.designSlab(
        lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = 3.0, fcu = fcu, fy = 400.0, ts = t, preferredDiameter = 12,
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
}
