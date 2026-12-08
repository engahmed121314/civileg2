package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamBarEnd
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DevelopmentLengthCheckResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The development length row, per code, with the model named.
 *
 * ECP scales the bar's length by alpha from Table 4-7 and then applies the minimum of 4-2-5-1-ج; SBC uses a
 * separate hooked-bar length ldh from 25.4.3.1. The two answer the same question with different models, so a
 * row that prints a number without saying which model produced it invites a reader to think one of them is
 * wrong. These tests hold that: the model is stated, the hook is never better than a straight bar, the ECP
 * minimum governs at D20, the verdict turns on the support the engineer entered, and SBC refuses a hook on a
 * compression bar outright under 25.4.1.2.
 */
class BeamDevelopmentLengthRowTest {

    private fun ecp(support: Double?, end: BeamBarEnd): AdvancedBeamResult = ECPAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        supportC1Mm = support,
        barEnd = end
    )

    private fun sbc(support: Double?, end: BeamBarEnd): AdvancedBeamResult = SBCAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        supportC1Mm = support,
        barEnd = end
    )

    private fun dev(r: AdvancedBeamResult): DevelopmentLengthCheckResult {
        val d = r.developmentLengthCheck
        assertNotNull("the result must carry the development length state", d)
        return d!!
    }

    @Test
    fun ecpNamesItsModelAndTheEndShape() {
        val straight = dev(ecp(600.0, BeamBarEnd.STRAIGHT))
        val hooked = dev(ecp(600.0, BeamBarEnd.HOOK_90))
        assertTrue("ECP must say the length is alpha on the straight-bar length", straight.model.contains("alpha"))
        assertEquals("the end shape must be named on the row", BeamBarEnd.STRAIGHT.label, straight.endShape)
        assertEquals("a hook is its own row of Table 4-7", BeamBarEnd.HOOK_90.label, hooked.endShape)
    }

    @Test
    fun aHookNeverAsksForMoreLengthThanAStraightBar() {
        val straight = dev(ecp(600.0, BeamBarEnd.STRAIGHT))
        for (end in listOf(BeamBarEnd.HOOK_90, BeamBarEnd.HOOK_135, BeamBarEnd.HOOK_180, BeamBarEnd.LOOP)) {
            val hooked = dev(ecp(600.0, end))
            assertTrue(
                "${end.label}: a hook cannot require more than a straight bar, ${hooked.requiredLength} against ${straight.requiredLength}",
                hooked.requiredLength <= straight.requiredLength + 1e-9
            )
        }
    }

    @Test
    fun theEcpMinimumGovernsAtD20() {
        val r = ecp(600.0, BeamBarEnd.HOOK_90)
        val d = dev(r)
        val db = r.flexureResult.barDiameter
        assertTrue("premise: this section is designed with D20 or larger", db >= 20.0)
        val minimum = maxOf(40.0 * db, 300.0)
        assertTrue(
            "the hooked length must not fall below the greater of 40 phi and 300 mm, was ${d.requiredLength} against $minimum",
            d.requiredLength >= minimum - 1e-9
        )
    }

    @Test
    fun theVerdictTurnsOnTheSupportTheEngineerEntered() {
        val narrowEcp = dev(ecp(600.0, BeamBarEnd.HOOK_90))
        val wideEcp = dev(ecp(1600.0, BeamBarEnd.HOOK_90))
        assertEquals("a 600 mm support gives 550 mm of embedment", 550.0, narrowEcp.availableLength!!, 1e-9)
        assertTrue("550 mm is not enough for a hooked D20 in ECP", narrowEcp.isSafe == false)
        assertTrue("1600 mm of support is enough for a hooked D20 in ECP", wideEcp.isSafe == true)
    }

    @Test
    fun sbcUsesItsOwnHookedLengthAndCanPassOnAColumn() {
        val straight = dev(sbc(600.0, BeamBarEnd.STRAIGHT))
        val hooked = dev(sbc(600.0, BeamBarEnd.HOOK_90))
        assertTrue("SBC must say ldh is a separate length", hooked.model.contains("ldh"))
        assertTrue(
            "a hooked bar is shorter than a straight bar in SBC, ${hooked.requiredLength} against ${straight.requiredLength}",
            hooked.requiredLength < straight.requiredLength
        )
        assertEquals("the same support gives the same embedment in both codes", 550.0, hooked.availableLength!!, 1e-9)
        assertTrue("a 600 mm column can develop a hooked D20 in SBC", hooked.isSafe == true)
        assertTrue("a straight D20 needs far more than a 600 mm column in SBC", straight.isSafe == false)
    }

    @Test
    fun sbcRefusesAHookOnACompressionBar() {
        val r = sbc(600.0, BeamBarEnd.STRAIGHT)
        val result = SBCAdvancedBeam().checkDevelopmentLength(
            result = r.flexureResult,
            fcPrime = 24.0,
            fy = 400.0,
            availableLength = 550.0,
            end = BeamBarEnd.HOOK_90,
            isCompressionBar = true
        )
        assertEquals("a hook on a compression bar produces no length", 0.0, result.requiredLength, 0.0)
        assertNull("and no verdict", result.isSafe)
        assertTrue("and it must say which clause forbids it", result.model.contains("25.4.1.2"))
    }

    @Test
    fun withoutASupportThereIsNoVerdict() {
        val d = dev(ecp(null, BeamBarEnd.HOOK_90))
        assertNull("no support entered, no available anchorage", d.availableLength)
        assertNull("no support entered, no verdict", d.isSafe)
        assertTrue("the required length is still real", d.requiredLength > 0.0)
    }
}
