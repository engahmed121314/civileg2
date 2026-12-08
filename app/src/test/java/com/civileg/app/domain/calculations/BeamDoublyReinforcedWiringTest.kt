package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page prints compression steel only when the section needs it, and it prints the engine's own doubly
 * reinforced numbers.
 *
 * The flag that says "compression steel required" is set inside the flexure design (ECP K > K_bal, SBC and
 * ACI rho > rho_max,tc) and the doubly design is called from the advanced engine, so the two live in
 * different places and can drift apart. If they ever do, the page prints tension steel and a note for a
 * section that needed compression steel, which is the state this wiring exists to end. These tests pin the
 * agreement by recomputing the same call the engine makes and requiring the attached result to be equal to
 * it, for every section in the sweep rather than one chosen case.
 */
class BeamDoublyReinforcedWiringTest {

    private val span = 6.0
    private val width = 300.0
    private val fcu = 30.0
    private val fy = 420.0
    private val depths = listOf(300.0, 400.0, 500.0, 600.0, 700.0, 800.0, 900.0)

    private fun moment(code: DesignCode): Double {
        val total = (25.0 + 15.0) * LoadCombination.DEAD_LIVE.getFactorForCode(code)
        return BeamType.SimplySupported(span).getMaxMoment(total)
    }

    private fun ecp(depth: Double) = ECPAdvancedBeam().designBeam(
        BeamType.SimplySupported(span), BeamSectionType.RECTANGULAR, fcu, fy, 25.0, 15.0, width, depth,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(depth: Double) = SBCAdvancedBeam().designBeam(
        BeamType.SimplySupported(span), BeamSectionType.RECTANGULAR, fcu, fy, 25.0, 15.0, width, depth,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun aci(depth: Double) = ACIAdvancedBeam().designBeam(
        BeamType.SimplySupported(span), BeamSectionType.RECTANGULAR, fcu, fy, 25.0, 15.0, width, depth,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun assertAgrees(label: String, r: AdvancedBeamResult, direct: () -> Any?) {
        val flag = r.flexureResult.compressionSteelRequired
        assertEquals(
            "$label: the flag and the attached doubly result must agree, flag=$flag result=${r.doublyReinforced}",
            flag,
            r.doublyReinforced != null
        )
        if (flag) {
            assertEquals(
                "$label: the attached result must be the engine's own doubly design, not a different call",
                direct(),
                r.doublyReinforced
            )
        }
    }

    @Test
    fun ecpAttachesItsOwnDoublyDesignWhenTheSectionNeedsIt() {
        var needed = 0
        var notNeeded = 0
        for (depth in depths) {
            val r = ecp(depth)
            assertAgrees("ECP ${width.toInt()}x${depth.toInt()}", r) {
                ECPBeam().calculateDoublyReinforcedBeam(moment(DesignCode.ECP), width, depth, fcu, fy)
            }
            if (r.flexureResult.compressionSteelRequired) needed++ else notNeeded++
        }
        assertTrue("the sweep must contain a section that needs compression steel", needed > 0)
        assertTrue("the sweep must contain a section that does not", notNeeded > 0)
    }

    @Test
    fun sbcAttachesItsOwnDoublyDesignWhenTheSectionNeedsIt() {
        var needed = 0
        var notNeeded = 0
        for (depth in depths) {
            val r = sbc(depth)
            assertAgrees("SBC ${width.toInt()}x${depth.toInt()}", r) {
                SBCBeam().calculateDoublyReinforcedBeam(moment(DesignCode.SBC), width, depth, fcu, fy)
            }
            if (r.flexureResult.compressionSteelRequired) needed++ else notNeeded++
        }
        assertTrue("the sweep must contain a section that needs compression steel", needed > 0)
        assertTrue("the sweep must contain a section that does not", notNeeded > 0)
    }

    @Test
    fun aciAttachesItsOwnDoublyDesignWhenTheSectionNeedsIt() {
        var needed = 0
        var notNeeded = 0
        for (depth in depths) {
            val r = aci(depth)
            assertAgrees("ACI ${width.toInt()}x${depth.toInt()}", r) {
                ACIBeam().calculateDoublyReinforcedBeam(moment(DesignCode.ACI), width, depth, fcu, fy)
            }
            if (r.flexureResult.compressionSteelRequired) needed++ else notNeeded++
        }
        assertTrue("the sweep must contain a section that needs compression steel", needed > 0)
        assertTrue("the sweep must contain a section that does not", notNeeded > 0)
    }

    @Test
    fun aSectionThatDoesNotNeedCompressionSteelCarriesNoDoublyResult() {
        // 300 x 900 on a 6 m span is well under the single-reinforcement limit in all three codes.
        for ((label, r) in listOf("ECP" to ecp(900.0), "SBC" to sbc(900.0), "ACI" to aci(900.0))) {
            assertTrue("$label: this section must not need compression steel", !r.flexureResult.compressionSteelRequired)
            assertNull("$label: and nothing may be attached to it", r.doublyReinforced)
        }
    }

    @Test
    fun theTooSmallStateIsARefusalAndCarriesTheRatio() {
        // A section that is too small even with compression steel must say so and print no design: no steel
        // areas at all, the measured ratio, and no verdict.
        val r = ecp(300.0)
        val d = r.doublyReinforced
        assertNotNull("a 300 mm deep beam on a 6 m span needs compression steel", d)
        assertTrue("premise: this section is over the limit", r.flexureResult.compressionSteelRequired)
        if (d!!.tensionSteelArea <= 0.0) {
            assertEquals("the too-small state carries no tension steel", 0.0, d.tensionSteelArea, 0.0)
            assertEquals("and no compression steel", 0.0, d.compressionSteelArea, 0.0)
            assertTrue("and a ratio above 1", d.utilizationRatio > 1.0)
            assertTrue("and it is not safe", !d.isSafe)
        }
    }
}
