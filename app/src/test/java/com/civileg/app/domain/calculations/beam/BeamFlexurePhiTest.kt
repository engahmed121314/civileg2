package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam capacity is phi x the nominal moment, and phi now comes from the tension strain the provided steel reaches
 * instead of a fixed 0.9. What the results expose is the consequence rather than the factor: a lower phi cannot need
 * less steel for the same section and the same load, so an ACI design never comes out lighter than an SBC one.
 *
 * The factor itself is pinned by nothing here, and that is deliberate. Two designs each sized to their own demand both
 * land just above it, so their printed capacities differ by whichever bar step each one landed on, not by phi; the
 * comparison only means something with the steel held fixed, which needs a manual-bars input on the beam path that
 * does not exist yet. These cases were first written to assert the factor through that comparison and the run showed
 * the premise could not hold.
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

    private fun steel(r: CalculatorEngine.BeamResult): Double = r.reinforcementBottom.area

    private fun bars(r: CalculatorEngine.BeamResult): String = r.reinforcementBottom.barString

    /** ACI never selects less steel than SBC for the same section and load: its phi is the lower of the two. */
    private fun assertAciNotLighter(aci: CalculatorEngine.BeamResult, sbc: CalculatorEngine.BeamResult, where: String) {
        assertTrue(
            "$where: the ACI design selected less steel than the SBC design - ${bars(aci)} (${steel(aci)} mm2) " +
                "against ${bars(sbc)} (${steel(sbc)} mm2). A lower phi cannot need less steel for the same load.",
            steel(aci) >= steel(sbc) - 1e-9
        )
    }

    @Test
    fun aHeavilyReinforcedAciBeamIsNotLighterThanTheSbcOne() {
        assertAciNotLighter(
            design(DesignCode.ACI, deadLoad = 25.0, liveLoad = 15.0),
            design(DesignCode.SBC, deadLoad = 25.0, liveLoad = 15.0),
            "Grade 420, past the tension-controlled limit"
        )
    }

    @Test
    fun aLightlyReinforcedAciBeamIsNotLighterThanTheSbcOne() {
        assertAciNotLighter(
            design(DesignCode.ACI, deadLoad = 4.0, liveLoad = 3.0),
            design(DesignCode.SBC, deadLoad = 4.0, liveLoad = 3.0),
            "Grade 420, tension-controlled"
        )
    }

    /**
     * ACI's tension-controlled limit moves with the steel grade and SBC's does not, so at Grade 550 the two codes
     * separate at least as much as they do at Grade 420. Stated in steel rather than in capacity, and as
     * greater-or-equal: both grades can land on the same bar step, in which case the excess is zero at both and
     * nothing about the rule has failed.
     */
    @Test
    fun grade550SeparatesTheCodesAtLeastAsMuchAsGrade420() {
        val aci550 = design(DesignCode.ACI, deadLoad = 30.0, liveLoad = 22.0, fy = 550.0)
        val sbc550 = design(DesignCode.SBC, deadLoad = 30.0, liveLoad = 22.0, fy = 550.0)
        val aci420 = design(DesignCode.ACI, deadLoad = 30.0, liveLoad = 22.0)
        val sbc420 = design(DesignCode.SBC, deadLoad = 30.0, liveLoad = 22.0)
        assertAciNotLighter(aci550, sbc550, "Grade 550")
        assertAciNotLighter(aci420, sbc420, "Grade 420")
        val excess550 = steel(aci550) - steel(sbc550)
        val excess420 = steel(aci420) - steel(sbc420)
        assertTrue(
            "Grade 550 must separate the codes at least as much as Grade 420: ACI ${bars(aci550)} against SBC " +
                "${bars(sbc550)} (${excess550} mm2 apart), and ACI ${bars(aci420)} against SBC ${bars(sbc420)} " +
                "(${excess420} mm2 apart).",
            excess550 >= excess420 - 1e-9
        )
    }
}
