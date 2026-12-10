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
        // ACI lane, hand case: footing 1 needs 2268.7 mm2/m over 2550 mm = 5785 mm2. At phi 16 that is 29 bars, 87.9 mm apart.
        val r = ACIStrapFooting().design(cases[0])
        val bar = r.footing1.reinforcement
        assertEquals(29, bar.numberOfBars)
        assertEquals(5785.0, bar.areaRequired, 30.0)
        assertTrue("provided ${bar.areaProvided} must cover ${bar.areaRequired}", bar.areaProvided >= bar.areaRequired)
        assertTrue("spacing ${bar.spacing} is expected below 100 mm", bar.spacing < 100.0)
        assertFalse("a spacing below the minimum is not a pass", bar.isSafe)
        assertFalse(r.isSafe)
        assertTrue(
            "the report must say why: ${r.warnings}",
            r.warnings.any { it.contains("below the 100 mm minimum") }
        )
        // The remedy is computed from the requirement, not guessed: phi 20 at 2550 mm carries 5785 mm2 in 19 bars at 134 mm.
        assertTrue("the warning must name the diameter that fits: ${r.warnings}", r.warnings.any { it.contains("Ø20") })
    }

    @Test
    fun aFootingThatFitsKeepsItsSelectionUnchanged() {
        // ECP lane, same hand case: 1754.5 mm2/m over 2550 mm = 4474 mm2 -> 23 bars at 110.9 mm, comfortably above the minimum.
        val r = ECPStrapFooting().design(cases[0])
        val bar = r.footing1.reinforcement
        assertEquals(23, bar.numberOfBars)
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
