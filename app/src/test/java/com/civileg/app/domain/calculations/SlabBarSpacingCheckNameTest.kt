package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The solid slab's bar-spacing check names the text it was read from, and the code the design ran under first.
 *
 * The rule is the SBC text's for both non-ECP codes: the limits are SbcSolidSlab's crackSpacingLimit and
 * maxSpacingOneWay, used for ACI and SBC alike. The name used to be "Bar spacing (SBC 7.7.2.3, Table 24.3.2)" for
 * both, so an ACI 318 page printed a Saudi clause and a Saudi table number as its own. The register is the one the
 * shear wall already uses - "Flexure Mu <= phi Mn (ACI 318 via SBC 304 22.4)" - code first, the text that was read
 * named second.
 *
 * Why the name and not the rule: the same argument the section-classification branch already makes, in its own words
 * at QualityControlEngine.kt:134 - "A card that named SBC 306 over 0.38 and 3.76 sqrt(E/Fy) would be committing, one
 * code over, the same defect this branch removes from the ECP rows: the label and the arithmetic would come from
 * different codes." Here the arithmetic is SBC's and the label said SBC, so the label was right for SBC and wrong for
 * ACI.
 *
 * The name is also a lookup key: LocalizedCheckNames maps the exact English to a string resource, so the ACI wording
 * has its own key and its own Arabic string in the same commit. A rename without that would leave the Arabic card
 * printing English - a worse defect than the one being fixed.
 */
class SlabBarSpacingCheckNameTest {

    /** designSlab is an instance method on the injected engine, as every other engine test constructs it. */
    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** One-way, so the spacing check is emitted at all: 9.0 m > 2 x 4.0 m. */
    private fun spacingNames(code: DesignCode): List<String> =
        engine.designSlab(
            lxM = 4.0, lyM = 9.0,
            deadLoad = 4.0, liveLoad = 3.0,
            fcu = 30.0, fy = 400.0, ts = 160.0,
            preferredDiameter = 12, code = code, type = CalculatorEngine.SlabType.SOLID
        ).safetyChecks.map { it.name }.filter { it.startsWith("Bar spacing") }

    @Test
    fun theAciCheckDoesNotCiteTheSbcClauseAsItsOwn() {
        val aci = spacingNames(DesignCode.ACI)
        assertEquals("an ACI one-way solid slab emits one bar-spacing check", 1, aci.size)
        assertFalse(
            "an ACI 318 check must not read \"SBC 7.7.2.3\" as if the clause were its own: " + aci[0],
            aci[0].contains("SBC 7.7")
        )
        assertTrue(
            "the ACI name has to say which text was read, in the shear wall's register: " + aci[0],
            aci[0].startsWith("Bar spacing (ACI 318 via SBC 304 7.7.2.3, Table 24.3.2)")
        )
    }

    @Test
    fun theSbcCheckKeepsItsOwnClause() {
        val sbc = spacingNames(DesignCode.SBC)
        assertEquals("an SBC one-way solid slab emits one bar-spacing check", 1, sbc.size)
        assertTrue("the SBC name is right as it stands: " + sbc[0], sbc[0] == "Bar spacing (SBC 7.7.2.3, Table 24.3.2)")
        assertFalse("an SBC page must not be told the check came from ACI: " + sbc[0], sbc[0].contains("ACI"))
    }

    @Test
    fun theEcpCheckIsNotRenamedIntoTheFamily() {
        // ECP takes its own ceiling (SlabBarSpacingCeiling), so it emits no check in this family at all - and the
        // rename must not have added one to it.
        assertEquals("ECP emits no SBC/ACI bar-spacing check", 0, spacingNames(DesignCode.ECP).size)
    }
}
