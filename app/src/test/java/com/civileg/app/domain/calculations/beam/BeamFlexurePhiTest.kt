package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 *
 * The beam capacity is phi x the nominal moment, and phi comes from the tension strain the provided steel reaches.
 * The same section, steel and moment designed under ACI and under SBC differ in phi alone, because SBC keeps the
 * tension-controlled 0.9 for now. That difference is what these tests read: they need no effective depth, which the
 * result does not expose, and they cannot be satisfied by a capacity read out of the thing under test.
 */
class BeamFlexurePhiTest {

    private fun design(
        code: DesignCode,
        deadLoad: Double,
        liveLoad: Double,
        fy: Double = 420.0
    ): CalculatorEngine.BeamResult =
        CalculatorEngine(mockk(relaxed = true)).designBeam(
            width = 300.0, height = 500.0, span = 6.0, fcu = 28.0, fy = fy,
            deadLoad = deadLoad, liveLoad = liveLoad, preferredDiameter = 16, code = code
        )

    private fun capacity(r: CalculatorEngine.BeamResult, name: String): Double =
        r.safetyChecks.first { it.name == name }.limit

    private fun flexure(r: CalculatorEngine.BeamResult): Double =
        maxOf(capacity(r, "Flexure - Top"), capacity(r, "Flexure - Bottom"))

    /** phi's compression-controlled floor over its tension-controlled value: 0.65 / 0.90. */
    private val phiFloorRatio = 0.65 / 0.90

    @Test
    fun aHeavilyReinforcedAciBeamIsNotPrintedAtTheFullTensionControlledPhi() {
        val aci = design(DesignCode.ACI, deadLoad = 25.0, liveLoad = 15.0)
        val sbc = design(DesignCode.SBC, deadLoad = 25.0, liveLoad = 15.0)
        val aciCapacity = flexure(aci)
        val sbcCapacity = flexure(sbc)
        assertTrue("the two codes must design the same steel here: ${aci.reinforcementBottom.barString} vs ${sbc.reinforcementBottom.barString}",
            aci.reinforcementBottom.numBars == sbc.reinforcementBottom.numBars &&
                aci.reinforcementBottom.diameter == sbc.reinforcementBottom.diameter)
        // SBC keeps 0.9. ACI's phi on the same steel is at or below it, and never below phi's floor.
        assertTrue("ACI $aciCapacity must not exceed SBC $sbcCapacity", aciCapacity <= sbcCapacity + 1e-6)
        assertTrue("ACI $aciCapacity must not fall below phi's floor of SBC $sbcCapacity",
            aciCapacity >= phiFloorRatio * sbcCapacity - 1e-6)
        // The section is past the tension-controlled limit, so the ACI number is strictly below the 0.9 one: this is
        // the assertion the fixed 0.9 could not pass.
        assertTrue("a heavily reinforced section must be below the tension-controlled capacity: ACI $aciCapacity vs SBC $sbcCapacity",
            aciCapacity < sbcCapacity - 1e-6)
    }

    @Test
    fun aLightlyReinforcedAciBeamKeepsTheTensionControlledPhi() {
        val aci = design(DesignCode.ACI, deadLoad = 4.0, liveLoad = 3.0)
        val sbc = design(DesignCode.SBC, deadLoad = 4.0, liveLoad = 3.0)
        assertEquals(aci.reinforcementBottom.barString, sbc.reinforcementBottom.barString)
        // Tension-controlled on both: phi is 0.90 in ACI and the SBC branch keeps 0.90, so the two agree exactly.
        assertEquals(flexure(sbc), flexure(aci), 1e-9)
    }

    /**
     * The two codes separate only where their tension-controlled limits differ, and at Grade 420 those limits are
     * 0.0051 (ACI) and 0.0050 (SBC): close enough that a mistake in either rule hides. At Grade 550 they are 0.00575
     * and 0.005, and the ratio of the two phi values in the transition region is fixed by the limits alone:
     * (0.005 - 0.00275) / (0.00575 - 0.00275) = 0.75. A section in transition at 550 must therefore sit closer to
     * 0.75 of the SBC capacity than the same section at 420, where the same ratio is (0.005 - 0.0021) /
     * (0.0051 - 0.0021) = 0.9667. A single fixed 0.9 in the SBC branch cannot produce that.
     */
    @Test
    fun theCodesSeparateAtGrade550WhereTheirLimitsDiffer() {
        val aci550 = design(DesignCode.ACI, deadLoad = 30.0, liveLoad = 22.0, fy = 550.0)
        val sbc550 = design(DesignCode.SBC, deadLoad = 30.0, liveLoad = 22.0, fy = 550.0)
        assertEquals(aci550.reinforcementBottom.barString, sbc550.reinforcementBottom.barString)
        val ratio550 = flexure(aci550) / flexure(sbc550)
        assertTrue("the ACI capacity must not exceed the SBC one: ratio $ratio550", ratio550 <= 1.0 + 1e-9)
        assertTrue("the section must be past the tension-controlled limit, or the two codes cannot separate: ratio $ratio550",
            ratio550 < 1.0 - 1e-6)
        assertTrue("phi's floor is 0.65 of 0.90: ratio $ratio550", ratio550 >= phiFloorRatio - 1e-9)

        val aci420 = design(DesignCode.ACI, deadLoad = 30.0, liveLoad = 22.0)
        val sbc420 = design(DesignCode.SBC, deadLoad = 30.0, liveLoad = 22.0)
        val ratio420 = flexure(aci420) / flexure(sbc420)
        // The gap between the codes is wider at 550 than at 420, because ACI's limit moves with the grade and SBC's
        // does not. Equal ratios would mean one of the two is not reading the grade.
        assertTrue("Grade 550 must separate the codes more than Grade 420: $ratio550 vs $ratio420",
            ratio550 < ratio420 - 1e-6)
    }
}
