package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section that cannot carry the moment with tension steel alone must not report the minimum steel as
 * the required steel.
 *
 * The Rn-rho discriminant goes negative when the moment is past the singly reinforced capacity, and the
 * design used to fall through to rho = 0, which sent the 9.6.1.2 minimum into the "As required" field.
 * 238 mm2 for a 279 kNm moment is a correct minimum in the wrong field, and it is the field an engineer
 * reads when writing a bar schedule.
 *
 * These tests pin the replacement: the demand and the capacity at the maximum permitted reinforcement
 * ratio are carried together, the section is flagged as needing compression steel, the advanced engine
 * attaches the doubly reinforced design, and the required area cannot be the minimum.
 */
class BeamMinimumSteelBeyondSectionTest {

    private val span = 6.0
    private val width = 300.0
    private val fcu = 30.0
    private val fy = 420.0

    /** The 9.6.1.2 / 9.6.1.1 minimum, taken over the full depth so the bound cannot be too small:
     *  max(0.25 sqrt(f'c)/fy, 1.4/fy) x b x h, with f'c = 0.8 fcu. */
    private fun minSteelUpperBound(depth: Double): Double {
        val fc = 0.8 * fcu
        val rhoMin = maxOf(0.25 * Math.sqrt(fc) / fy, 1.4 / fy)
        return rhoMin * width * depth
    }

    private fun sbc(depth: Double): AdvancedBeamResult = SBCAdvancedBeam().designBeam(
        BeamType.SimplySupported(span), BeamSectionType.RECTANGULAR, fcu, fy, 25.0, 15.0, width, depth,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun aci(depth: Double): AdvancedBeamResult = ACIAdvancedBeam().designBeam(
        BeamType.SimplySupported(span), BeamSectionType.RECTANGULAR, fcu, fy, 25.0, 15.0, width, depth,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun assertRefusesInsteadOfPrintingMinimum(label: String, r: AdvancedBeamResult, depth: Double) {
        val f = r.flexureResult
        val demand = f.momentDemandKnM
        val cap = f.capacityAtLimitKnM
        assertNotNull("$label: the demand must be carried when the section is past its capacity", demand)
        assertNotNull("$label: and so must the capacity at the reinforcement limit", cap)
        assertTrue(
            "$label: the capacity at the limit must be below the demand, was $cap against $demand",
            cap!! < demand!!
        )
        assertTrue("$label: the section must be flagged as needing compression steel", f.compressionSteelRequired)
        assertNotNull("$label: the engine must attach the doubly reinforced design", r.doublyReinforced)
        val bound = 2.0 * minSteelUpperBound(depth)
        assertTrue(
            "$label: the required area must not be the minimum steel - it is ${f.astRequired} mm2 against a minimum of at most " +
                "${minSteelUpperBound(depth)} mm2 for this section",
            f.astRequired > bound
        )
        assertTrue("$label: a section past its capacity is not safe", !f.isSafe)
    }

    @Test
    fun sbcRefusesInsteadOfPrintingTheMinimumSteel() {
        assertRefusesInsteadOfPrintingMinimum("SBC 300x300", sbc(300.0), 300.0)
    }

    @Test
    fun aciRefusesInsteadOfPrintingTheMinimumSteel() {
        assertRefusesInsteadOfPrintingMinimum("ACI 300x300", aci(300.0), 300.0)
    }

    @Test
    fun aSectionThatCanCarryTheMomentCarriesNeitherNumber() {
        for ((label, r) in listOf("SBC 300x900" to sbc(900.0), "ACI 300x900" to aci(900.0))) {
            assertNull("$label: no demand pair on a section that carries its moment", r.flexureResult.momentDemandKnM)
            assertNull("$label: and no capped capacity either", r.flexureResult.capacityAtLimitKnM)
            assertTrue("$label: and no compression steel flag", !r.flexureResult.compressionSteelRequired)
        }
    }

    @Test
    fun theCompressionSteelDesignForThisSectionIsNotSafeEither() {
        // The doubly design exists for this section and does not rescue it: the card must show a real
        // compression steel area and a failing utilization, not a refusal and not a pass.
        val d = sbc(300.0).doublyReinforced
        assertNotNull(d)
        assertTrue("the card must carry a compression steel area", d!!.compressionSteelArea > 0.0)
        assertTrue("and a tension steel area", d.tensionSteelArea > 0.0)
        assertTrue("the compression steel design does not rescue this section, so it is not safe", !d.isSafe)
        assertTrue("and it carries the ratio it measured, was ${d.utilizationRatio}", d.utilizationRatio > 0.0)
    }
}
