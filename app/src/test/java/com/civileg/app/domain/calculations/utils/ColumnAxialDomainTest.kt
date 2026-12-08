package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ECP 203-2025 Eq. 4-12-a is valid for e <= max(0.05t, 20 mm). 300x300: limit 20 mm. */
class ColumnAxialDomainTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `ECP column with e above the Eq 4-12-a limit derives no axial capacity`() {
        // Pu 600 kN, Mx 90 kN.m -> e = 150 mm (> 20 mm limit for a 300 mm side). ECP 203-2025 Eq 4-11/4-12-a
        // (printed p.4-11): the axial-only formula applies only for e <= max(0.05t, 20 mm); outside that
        // domain no axial capacity is printed (printing the concentric number would overstate it) and the
        // warning states the clause limit as a plain fact. It must not be worded as "NOT ASSESSED".
        val r = engine.designColumn(width = 300.0, depth = 300.0, pu = 600.0, mx = 90.0, my = 0.0,
            fcu = 25.0, fy = 420.0, code = DesignCode.ECP, autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        assertFalse(r.axialAssessed)
        assertEquals(0.0, r.axialCapacity, 1e-9)
        assertFalse(r.confirmedSafe)
        assertTrue(r.warnings.any { it.contains("Eq 4-12-a covers") && it.contains("no axial capacity is derived") })
        assertTrue("no NOT ASSESSED wording on the page", r.warnings.none { it.contains("NOT ASSESSED") })
        assertTrue("no 'not assessed' wording on the page", r.warnings.none { it.contains("not assessed", ignoreCase = true) })
    }

    @Test
    fun `ECP column with small e keeps the Eq 4-12-a axial capacity`() {
        // Pu 300 kN, Mx 3 kN.m -> e = 10 mm (<= 20 mm)
        val r = engine.designColumn(width = 300.0, depth = 300.0, pu = 300.0, mx = 3.0, my = 0.0,
            fcu = 25.0, fy = 420.0, code = DesignCode.ECP, autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0)
        assertTrue(r.axialAssessed)
        assertTrue(r.axialCapacity > 0.0)
        assertEquals(r.isSafe && r.assessmentComplete, r.confirmedSafe)
    }
}
