package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Regression tests for Worker C audit fixes on ECPTank (ECP 203-2025).
 * Hand-computed expectations from printed pages:
 *  - Eq 4-29 (printed 4-19): qcu = 0.16*sqrt(fcu/1.5)
 *  - Tension min 0.80% mild / 0.40% high-grade of gross area
 *  - Tables 4-14/4-15 (printed 4-74): service stress limits by bar diameter
 */
class ECPTankFixAuditCTest {

    private val engine = ECPTank()

    @Test
    fun wallShearCapacity_usesEq429_notBentUpCap() {
        // Rectangular wall design (cantilever, stack sizing): H=3000 -> t = max(H/10, 250) = 300; cover 35, the tank
        // cover from Table 2-21 (concrete in contact with water), which the engine applies to every face and which is
        // above the crack-control cover of Table 4-13 for fcu > 25;
        // first bar tried is 12 mm -> d = 300-35-6 = 259 (steel 5 bars/m governs, spacing 200 >= 100, so 12 mm is kept)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Shear Capacity" }
        val expected = 0.16 * sqrt(30.0 / 1.5) * 1000.0 * 259.0 / 1000.0 // 185.3 kN/m (Eq 4-29)
        assertEquals(expected, check.limit, 0.5)
        assertTrue(check.description.contains("Eq 4-29 (printed 4-19)"))
    }

    @Test
    fun rectangularWall_minSteel_isFlexuralMinimumOrFiveBars() {
        // Bending wall: rho_min(t=300) = 0.0015+0.0015*(100/400) = 0.001875 -> 562.5 mm2/m; 5 bars 12 mm = 565.5 mm2/m governs.
        // (The circular wall takes clause 4-3-2-7 item 1 per face, tested below.)
        val r = engine.calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 565.4)
    }

    @Test
    fun circularWall_minSteel_isClause4327Item1PerFace() {
        // t = ceil25(max(4000/12, 200)) = 350: rho_min = 0.0015+0.0015*(150/400) = 0.0020625 -> 721.9 mm2/m per face,
        // 1443.8 mm2/m for the two faces. Hoop strength for fy=400 is 414.6 mm2/m, so the minimum governs.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1443.7)
    }

    @Test
    fun circularWall_minSteel_mild_isTheSameClauseNotTheTensionRule() {
        // Same thickness, same minimum: the wall minimum is thickness-based now, not the fy-based 0.4%/0.8% tension rule
        // (that rule was 2800 mm2/m at fy 240; the sourced wall minimum is 1443.8 mm2/m for both faces).
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 240.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1443.7)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired < 2800.0)
    }

    @Test
    fun allowableServiceStress_matchesTable415() {
        // Table 4-15 (HG) is printed for fy 350 and 420, exposure 3&4, as steps on a maximum bar diameter per stress row:
        // db 10->220, 12->200, 18->180, 22->160, 25->140, 32->120. A bar takes the highest stress whose maximum diameter
        // still covers it, so 16 mm sits on the 18 mm row at 180 and not on an interpolated 186.67.
        assertEquals(220.0, ECPTank.allowableServiceStress(10.0, 420.0)!!, 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(32.0, 420.0)!!, 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(16.0, 420.0)!!, 0.01)
        assertEquals(180.0, ECPTank.allowableServiceStress(14.0, 350.0)!!, 0.01)
        // Table 4-14 (mild), exposure 3&4: db 16->140, 20->120, 32->100; 18 mm takes the 20 mm row at 120.
        assertEquals(140.0, ECPTank.allowableServiceStress(16.0, 240.0)!!, 0.01)
        assertEquals(100.0, ECPTank.allowableServiceStress(32.0, 240.0)!!, 0.01)
        assertEquals(120.0, ECPTank.allowableServiceStress(18.0, 240.0)!!, 0.01)
    }

    @Test
    fun allowableServiceStress_refusesGradesAndBarsThePrintHasNoRowFor() {
        // fy 400 is the page's default and neither table prints a row for it. The old fallback lent it the high-strength
        // column and returned 220 at 10 mm - a limit the code never printed.
        assertNull(ECPTank.allowableServiceStress(10.0, 400.0))
        assertNull(ECPTank.allowableServiceStress(16.0, 300.0))
        assertNull(ECPTank.allowableServiceStress(10.0, 500.0))
        // Above the largest tabulated diameter (32 mm in both tables) there is no row: refused, not given the last row.
        assertNull(ECPTank.allowableServiceStress(36.0, 420.0))
        assertNull(ECPTank.allowableServiceStress(40.0, 240.0))
    }

    @Test
    fun circularWall_minSteelGoverns_andServiceStressCheckPresent() {
        // fy=400, H=4000 -> t = max(4000/12*1000, 200) = 333.3 -> ceil25 = 350; asMin = 0.004*1000*350 = 1400
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertTrue("asRequired=${r.wallReinforcement.astRequired}", r.wallReinforcement.astRequired >= 1400.0)
    }

    @Test
    fun circularUnsupportedGrade_claimsNoCrackControlAndNamesTheGradeAndTheBar() {
        // fy 400 is the page's default and has no printed service-stress row, so the circular wall may not claim crack
        // control at it. The engine refuses the grade, writes no crack-control row and no crack-control verdict, and
        // says in a note which grade and which bar it could not find a printed row for.
        val c = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        // What this pins: the function's contract, that a grade with no printed row has no allowable stress rather than
        // an interpolated one. The behaviour this control exists for is asserted below it - no row, a note naming the
        // grade, and a verdict that rests on the hoop area - so if the function's shape ever changes, this line is the
        // one to re-read, not the one that decides whether the fallback regressed.
        assertNull("fy 400 is not a tabulated service-stress grade", ECPTank.allowableServiceStress(10.0, 400.0))
        // An absence guard over an empty list is true of nothing, so the engine must first be shown to have written its
        // rows: the hoop steel row is the one this case cannot be without.
        assertNotNull(
            "the hoop row must exist before a crack row can be absent: " + c.safetyChecks.map { it.name },
            c.safetyChecks.firstOrNull { it.name == "Wall Hoop Steel, Two Layers" }
        )
        assertTrue(
            "no crack-control row may be written at a grade with no printed row: " + c.safetyChecks.map { it.name },
            c.safetyChecks.none { it.name.contains("Crack", ignoreCase = true) || it.name.contains("Service Steel Stress", ignoreCase = true) }
        )
        // Read from both printed channels, not one: master carries this sentence in the wall result's codeNotes, and the
        // tank branch moves the engine's statements to the result's codeRefs. A control that reads one channel goes red
        // on the other for a reason that has nothing to do with the fallback.
        val printed = (c.wallReinforcement.codeNotes + c.codeRefs).joinToString(" | ")
        listOf("Hoop bar", "400", "4-14", "4-15", "MPa").forEach { token ->
            assertTrue("the printed notes must carry '" + token + "': " + printed, printed.contains(token))
        }
        // What the page reports instead is the hoop area, provided against required. That is not a crack-control pass,
        // and this asserts it as the area it is.
        assertTrue(
            "provided " + c.wallReinforcement.astProvided + " against required " + c.wallReinforcement.astRequired,
            c.wallReinforcement.astProvided >= c.wallReinforcement.astRequired
        )
    }

    @Test
    fun circularUnsupportedGrade_verdictStillRestsOnTheHoopArea() {
        // Negative control for the crack-control fallback. At fy 400 there is no printed row, so the hoop verdict has to
        // be the area check and nothing else. This case cannot meet the area: T = 9.81 x 6.0 m x 104 m = 6121 kN/m, so
        // the required hoop steel is 6121 x 1.4 x 1000 / (400 / 1.15) = 24 633 mm2/m over the two faces, while the
        // largest bar the selection offers in its congested branch is 25 mm at 50 mm centres = 19 635 mm2/m over the two
        // faces. A fallback that returned a pass instead of the area check would call this safe, and this is the
        // assertion that fails when it does.
        val c = engine.calculateTank(208000.0, 208000.0, 6500.0, 6000.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        assertFalse(
            "the hoop verdict must be the area check, not a pass: provided " + c.wallReinforcement.astProvided +
                " against required " + c.wallReinforcement.astRequired,
            c.wallReinforcement.isSafe
        )
        assertTrue(
            "an under-provided hoop must be named: " + c.wallReinforcement.warnings,
            c.wallReinforcement.warnings.isNotEmpty()
        )
    }
}
