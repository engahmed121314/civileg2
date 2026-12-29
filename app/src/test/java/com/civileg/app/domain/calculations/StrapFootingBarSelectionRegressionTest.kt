package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.app.domain.calculations.sbc.SBCStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression for the bar selection: it must never provide less steel than the design requires.
 *
 * The engine used to overwrite the required count with ceil(width / minSpacing) whenever the required spacing came out below
 * the minimum. On the reported strap report that printed "As footing 1 = 6508 mm2/m -> 59D16@100" for a footing 5.9 m wide:
 * 59 x 201 = 11862 mm2 against 6508 x 5.9 m = 38397 mm2 required, a third of the steel, at a spacing that looks compliant.
 * Footing 2 looked right only because its requirement happened to fit at 100 mm.
 *
 * The fix keeps the required count as a floor and reports the sub-minimum spacing as its own failure, with the diameter that
 * would fit. These tests hold both halves: provided >= required everywhere, and a case that cannot fit its steel is flagged
 * rather than reduced.
 *
 * The ACI lane then took phi and f'c (ACIStrapFooting), which deepened this file's hand case from 300 to 425 mm for punching: at
 * that depth its steel fits at 141.7 mm, so the "cannot fit" half is carried by the heavy edge load, which is flagged on both the
 * old and the new code. The hand case and the medium case are pinned at their new numbers below, with the arithmetic, because the
 * medium case's verdict flips from unsafe to safe and a flip that nothing holds is how a number changes without anyone noticing.
 */
class StrapFootingBarSelectionRegressionTest {

    private val cases = listOf(
        // the per-code hand case: P1 500, P2 300, c-c 4.0 m, columns 300x500, SBC 150
        StrapFootingDesignEngine.Inputs(500.0, 300.0, 4000.0, 300.0, 500.0, 300.0, 500.0, 150.0, 25.0, 360.0, 400.0),
        // heavy edge load: footing 1 grows wide, so its whole-width steel cannot fit at 100 mm
        StrapFootingDesignEngine.Inputs(1200.0, 400.0, 5000.0, 300.0, 500.0, 300.0, 500.0, 150.0, 25.0, 360.0, 400.0),
        // light load: everything is minimum-steel governed and must stay unaffected
        StrapFootingDesignEngine.Inputs(300.0, 200.0, 3000.0, 300.0, 400.0, 300.0, 400.0, 200.0, 30.0, 400.0, 400.0)
    )

    private fun designs() = listOf(
        "ECP" to { i: StrapFootingDesignEngine.Inputs -> ECPStrapFooting().design(i) },
        "ACI" to { i: StrapFootingDesignEngine.Inputs -> ACIStrapFooting().design(i) },
        "SBC" to { i: StrapFootingDesignEngine.Inputs -> SBCStrapFooting().design(i) }
    )

    @Test
    fun everyFootingAndStrapSelectionProvidesAtLeastWhatItRequires() {
        for ((codeName, design) in designs()) {
            for ((index, input) in cases.withIndex()) {
                val r = design(input)
                val pairs = listOf(
                    "$codeName case $index footing 1" to r.footing1.reinforcement,
                    "$codeName case $index footing 2" to r.footing2.reinforcement,
                    "$codeName case $index strap top" to r.strapBeam.topReinforcement,
                    "$codeName case $index strap bottom" to r.strapBeam.bottomReinforcement
                )
                for ((label, bar) in pairs) {
                    assertTrue(
                        "$label: provided ${bar.areaProvided} < required ${bar.areaRequired}",
                        bar.areaProvided + 1e-6 >= bar.areaRequired
                    )
                }
            }
        }
    }

    @Test
    fun aFootingThatCannotFitItsSteelIsFlaggedNotReduced() {
        // ACI lane, heavy edge load. The width direction is the row that cannot be placed: it needs 7742 mm2 over the pad's
        // 1500 mm length, which at phi 16 is 39 bars at 38.5 mm - below the 100 mm minimum, and 19.1 mm clear against the
        // 26.7 mm the code asks for. (The old reading of this row took the same rate over the 5950 mm width and got 153 bars
        // at 38.9 mm; the spacing failure is the same, the count was over the dimension the bars do not span.) The length
        // direction fits at 32 bars, so reading `reinforcement` here would pass on the row that is fine.
        val r = ACIStrapFooting().design(cases[1])
        val bar = r.footing1.reinforcementAcross
        assertTrue("provided ${bar.areaProvided} must cover ${bar.areaRequired}", bar.areaProvided >= bar.areaRequired)
        assertTrue("spacing ${bar.spacing} is expected well below the 100 mm minimum, not just below it", bar.spacing < 50.0)
        assertFalse("a spacing below the minimum is not a pass", bar.isSafe)
        assertTrue("the other direction still fits", r.footing1.reinforcement.isSafe)
        assertFalse(r.isSafe)
        // One refusal for the pad, naming both directions' requirements, the widest set that fits and what it carries.
        val refusal = r.warnings.firstOrNull { it.contains("Footing 1 cannot be placed as designed") }
            ?: throw AssertionError("the pad must be refused once, by name: ${r.warnings}")
        assertTrue("both directions' areas are named: $refusal", refusal.contains("6248 mm² over 5950 mm"))
        assertTrue("both directions' areas are named: $refusal", refusal.contains("7742 mm² over 1500 mm"))
        assertTrue("the failing row is named: $refusal", refusal.contains("39Ø16 at 38.5 mm across the width"))
        assertTrue("the minimum it misses is named: $refusal", refusal.contains("below the 100 mm minimum"))
        // The remedy is computed from the requirement: phi 20 and phi 25 both still fall under the minimum at this width, so
        // the set that fits is phi 32, 10 bars over 1500 mm carrying 8042 mm2 against the 7742 required.
        assertTrue("the set that fits is named: $refusal", refusal.contains("Ø32 at 10 bars over 1500 mm"))
        assertTrue("what it carries is stated against the requirement: $refusal",
            refusal.contains("carrying 8042 mm² against the 7742 mm² required"))
    }

    @Test
    fun theHandCaseFitsOncePunchingDeepensTheFooting() {
        // Pinned at what the patched ACI lane produces, with the arithmetic rather than the bare number.
        // Footing 1, f'c = 20, phi 0.75, 3-sided edge perimeter (beta 1.67, alpha_s 30): qcup = 1.107 MPa. d = 320 fails
        // (vu 702.2 against vc 687.1 kN) and d = 330 holds (699.9 against 715.9), so h = 330 + 75 = 405 -> 425.
        // At d = 350, length direction: rn = 126.98e6/(0.90*1000*350^2) = 1.152 MPa, rho = 0.003328, As = 1089.9 mm2/m;
        // over 2550 mm that is 2779 mm2 -> 14 bars at 182.1 mm, above the 100 mm minimum. (The width direction is the
        // other row: 1392.5 mm2/m over 1500 mm = 2089 mm2 -> 11 bars at 136.4 mm.)
        // The pin sits 10 mm of depth from moving: the step below misses capacity by 15 kN. If this moves, the punching search moved.
        val r = ACIStrapFooting().design(cases[0])
        assertEquals(425.0, r.footing1.thickness, 1e-9)
        assertEquals(14, r.footing1.reinforcement.numberOfBars)
        assertEquals(2779.1, r.footing1.reinforcement.areaRequired, 20.0)
        assertEquals(182.1, r.footing1.reinforcement.spacing, 0.1)
        assertEquals(11, r.footing1.reinforcementAcross.numberOfBars)
        assertEquals(2088.8, r.footing1.reinforcementAcross.areaRequired, 20.0)
        assertTrue(r.footing1.reinforcement.isSafe)
        assertTrue(
            "no spacing warning once the footing is deep enough: ${r.warnings}",
            r.warnings.none { it.contains("below the 100 mm minimum") }
        )
    }

    @Test
    fun theMediumCaseFootingDesignIsWhatThePhiAndUnitFixesProduce() {
        // 600 and 900 kN over 4.0 m, columns 350x450 and 400x500, soil 180, fcu 28, fy 420.
        // This pins the part of the case the two fixes earned, and only that part: punching at phi 0.75 needs footing 1
        // 450 deep and footing 2 425 (d = 340 fails at 1294.2 against 1258.5, d = 350 holds at 1290.5 against 1311.9),
        // and with the strap beam's steel counted over its whole width footing 1's length-direction row is 15 bars at 173.3 mm
        // rather than the 30 bars at 86.7 mm the unit error demanded; its width-direction row is 10 bars at 150.0 mm. Values
        // are the engine's own output for this fixture.
        val medium = StrapFootingDesignEngine.Inputs(600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, 400.0)
        val r = ACIStrapFooting().design(medium)
        assertEquals(450.0, r.footing1.thickness, 1e-9)
        assertEquals(425.0, r.footing2.thickness, 1e-9)
        assertEquals(15, r.footing1.reinforcement.numberOfBars)
        assertEquals(2964.3, r.footing1.reinforcement.areaRequired, 20.0)
        assertEquals(173.3, r.footing1.reinforcement.spacing, 0.1)
        assertEquals(10, r.footing1.reinforcementAcross.numberOfBars)
        assertEquals(1973.8, r.footing1.reinforcementAcross.areaRequired, 20.0)
        assertEquals(1290.5, r.punchingShear2, 5.0)
        assertEquals(1311.9, r.punchingCapacity2, 5.0)
        assertEquals(177.1, r.soilPressure1, 0.5)
        assertEquals(146.6, r.soilPressure2, 0.5)
        assertTrue(r.footing1.reinforcement.isSafe)
        assertTrue(r.footing2.reinforcement.isSafe)
        // Neither footing may carry a sub-minimum spacing warning any more: that was the reported defect.
        assertTrue(
            "no footing spacing warning on this case: ${r.warningsEn}",
            r.warningsEn.none { it.startsWith("Footing 1") || it.startsWith("Footing 2") }
        )
    }

    @Test
    fun theMediumCaseOverallVerdictStaysUnsafeOnTheStrapBeamTopSpacing() {
        // The same case is NOT safe, and this test exists so nobody reads the footing improvement as a safe verdict.
        // The strap beam top mat needs 3607 mm2 over a 400 mm wide beam; the engine selects 12 dia20 at 33.3 mm, which
        // leaves no clear gap inside the usable width, so the row is refused and isSafe is false. The 60 mm floor this
        // assertion used to compare that pitch with is not any code's rule: the refusal now names the clear spacing the
        // code requires, the aggregate it assumed, and the width each diameter would need in this section.
        val medium = StrapFootingDesignEngine.Inputs(600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, 400.0)
        val r = ACIStrapFooting().design(medium)
        assertFalse("the medium case is not a safe design: ${r.warningsEn}", r.isSafe)
        assertFalse(r.strapBeam.topReinforcement.isSafe)
        assertEquals(12, r.strapBeam.topReinforcement.numberOfBars)
        assertEquals(20.0, r.strapBeam.topReinforcement.barDiameter, 1e-9)
        assertEquals(33.3, r.strapBeam.topReinforcement.spacing, 0.1)
        assertTrue(
            "the failure is the strap beam top and it is named: ${r.warningsEn}",
            r.warningsEn.any {
                it.startsWith("Strap beam top") &&
                    it.contains("cannot be placed in a 400 mm section") &&
                    it.contains("ACI 318 25.2.1") &&
                    it.contains("20 mm nominal maximum aggregate assumed")
            }
        )
        // What the refusal says, not just that it refuses: the clear spacing that decides it, and the width each
        // diameter would need in this section. Both are pinned so a later change cannot quietly drop them.
        val topRefusal = r.warningsEn.first { it.startsWith("Strap beam top") }
        assertTrue(
            "the clear spacing that decides the row is named with its value: $topRefusal",
            topRefusal.contains("26.7 mm minimum clear spacing")
        )
        assertTrue(
            "the width the row would need is named: $topRefusal",
            topRefusal.contains("8 bars need 553 mm") && topRefusal.contains("12 bars need 699 mm")
        )
    }

    @Test
    fun aFootingThatFitsKeepsItsSelectionUnchanged() {
        // ECP lane, same hand case, length direction: 1358.9 mm2/m over 2550 mm = 3465 mm2 -> 18 bars at 141.7 mm, comfortably
        // above the minimum.
        val r = ECPStrapFooting().design(cases[0])
        val bar = r.footing1.reinforcement
        assertEquals(18, bar.numberOfBars)
        assertTrue(bar.spacing >= 100.0)
        assertTrue(bar.isSafe)
        assertTrue("no spacing warning on a fitting section: ${r.warnings}", r.warnings.none { it.contains("below the 100 mm minimum") })
    }

    @Test
    fun theStrapBeamIsSizedForTheWholeSteelItsMomentNeeds() {
        // The strap beam's steel is computed for its whole width, so the bar selection must be sized for that total.
        // It used to be multiplied by widthMm/1000 again: 40 per cent at 400 mm wide, 50 at 500, correct only at
        // 1000. Both sides of that unit boundary are pinned here, so a compensating factor at the call site would
        // pass the narrow case and fail the wide one.
        for (width in doubleArrayOf(400.0, 500.0, 1000.0)) {
            val input = StrapFootingDesignEngine.Inputs(
                900.0, 1600.0, 4500.0, 400.0, 400.0, 500.0, 500.0, 200.0, 30.0, 420.0, width
            )
            for ((codeName, design) in designs()) {
                val r = design(input)
                val top = r.strapBeam.topReinforcement
                assertEquals(
                    "$codeName at ${width.toInt()} mm wide: the top steel must be sized for the whole required area",
                    r.strapAsRequired, top.areaRequired, 1e-6
                )
                val bottom = r.strapBeam.bottomReinforcement
                assertTrue(
                    "$codeName at ${width.toInt()} mm wide: bottom steel ${bottom.areaRequired} is below a fifth of the top requirement",
                    bottom.areaRequired + 1e-6 >= 0.2 * r.strapAsRequired
                )
                assertTrue(
                    "$codeName at ${width.toInt()} mm wide: bottom provided ${bottom.areaProvided} < required ${bottom.areaRequired}",
                    bottom.areaProvided + 1e-6 >= bottom.areaRequired
                )
            }
        }
    }
}
