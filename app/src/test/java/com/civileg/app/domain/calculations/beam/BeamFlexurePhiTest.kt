package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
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

    private fun design(code: DesignCode, deadLoad: Double, liveLoad: Double): CalculatorEngine.BeamResult =
        CalculatorEngine().designBeam(
            width = 300.0, height = 500.0, span = 6.0, fcu = 28.0, fy = 420.0,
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
}
