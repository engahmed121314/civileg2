package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rectangular wall either carries its moment with single reinforcement or it is not designed at all.
 * Over K' (ECP 203-2025 Table 4-1) the page must show a refusal, not a bar call beside a warning.
 *
 * The case is forced through the concrete grade: the app sizes the wall at H/10, which keeps K far below K' at any
 * normal grade, so fcu 5 with fy 700 is the only way to reach the limit through the public entry point. That makes
 * the refusal a guard rather than a case a designer meets, which is why it has its own test.
 */
class ECPTankSectionRefusalTest {

    private fun design(fcu: Double, fy: Double) =
        ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, fcu, fy, TankType.RECTANGULAR_UNDERGROUND, true)

    @Test fun overTheSingleReinforcementLimitTheWallIsNotDesigned() {
        val r = design(fcu = 5.0, fy = 700.0)
        val w = r.wallReinforcement
        // No bars, no areas, nothing the page could print as a design.
        assertEquals(0, w.numberOfBars)
        assertEquals(0.0, w.astRequired, 0.0)
        assertEquals(0.0, w.astProvided, 0.0)
        assertEquals("", w.barString)
        assertFalse(w.isSafe)
        // The refusal is a failed row, so the page cannot read as a designed tank.
        val row = r.safetyChecks.first { it.name == "Wall Flexure Section Capacity (K <= K')" }
        assertTrue(row.value > row.limit)
        assertFalse(row.isSafe)
        assertFalse(row.notAssessed)
        assertTrue(r.hasFailedCheck)
        assertFalse(r.isSafe)
        // Arabic and English, and it names the input that has to change.
        assertTrue(r.warnings.any { it.contains("غير مصمم") && it.contains("سمك الجدار") })
        assertTrue(r.warningsEn.orEmpty().any { it.contains("not designed") && it.contains("wall thickness") })
    }

    @Test fun aNormalGradeStillDesigns() {
        val r = design(fcu = 30.0, fy = 420.0)
        assertTrue(r.wallReinforcement.numberOfBars > 0)
        assertTrue(r.wallReinforcement.astProvided > 0.0)
        assertTrue(r.safetyChecks.none { it.name == "Wall Flexure Section Capacity (K <= K')" })
    }
}
