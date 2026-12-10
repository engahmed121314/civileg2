package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingCoverRule
import com.civileg.app.domain.calculations.base.FootingElement
import com.civileg.app.domain.calculations.base.FootingExposure
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * One place decides a footing cover, and it says where the number came from.
 *
 * The hand figures are the ones the app already carried for the SBC cast-against-ground case (75 mm corrosive,
 * 50 mm normal). The point of the test is not those two numbers: it is that a code with no located value returns
 * null instead of a remembered number, and that the design runs on the number the rule gave.
 */
class FootingCoverRuleTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun design(code: DesignCode, cover: Double, exposure: FootingExposure? = null) =
        engine.calculateStrapFooting(
            col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
            col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
            soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16,
            cover = cover, exposure = exposure
        )

    @Test fun sbcStatesTheCastAgainstGroundCoverByExposureClass() {
        val corrosive = FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, FootingExposure.CORROSIVE)
        val normal = FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, FootingExposure.NORMAL)
        assertNotNull(corrosive); assertNotNull(normal)
        assertEquals(75.0, corrosive!!.coverMm, 1e-9)
        assertEquals(50.0, normal!!.coverMm, 1e-9)
        assertEquals(FootingCoverRule.SBC_COVER_TABLE, corrosive.codeTable)
        assertTrue("the table must be named in the printed basis", corrosive.basis.contains(FootingCoverRule.SBC_COVER_TABLE))
        assertTrue(corrosive.isCodeValue)
    }

    @Test fun everyPadElementReadsTheSameRow() {
        for (e in listOf(FootingElement.STRAP_PAD, FootingElement.ISOLATED_PAD, FootingElement.COMBINED_PAD)) {
            assertEquals(e.name, 75.0, FootingCoverRule.forElement(DesignCode.SBC, e, FootingExposure.CORROSIVE)!!.coverMm, 1e-9)
            assertTrue(e.name, FootingCoverRule.requiresExposure(DesignCode.SBC, e))
        }
    }

    @Test fun theStrapBeamIsNotAMemberCastAgainstGround() {
        assertNull(FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_BEAM, FootingExposure.CORROSIVE))
        assertFalse(FootingCoverRule.requiresExposure(DesignCode.SBC, FootingElement.STRAP_BEAM))
    }

    @Test fun anUnstatedExposureIsNotTheNormalClass() {
        assertNull(FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, null))
    }

    @Test fun ecpAndAciOfferNoDerivationRatherThanARememberedNumber() {
        for (c in listOf(DesignCode.ECP, DesignCode.ACI)) {
            assertNull(c.name, FootingCoverRule.forElement(c, FootingElement.STRAP_PAD, FootingExposure.CORROSIVE))
            assertFalse(c.name, FootingCoverRule.requiresExposure(c, FootingElement.STRAP_PAD))
        }
    }

    @Test fun theDesignRunsOnTheDerivedCoverAndNamesTheTable() {
        val r = design(DesignCode.SBC, cover = 75.0, exposure = FootingExposure.CORROSIVE)
        assertEquals(75.0, r.coverMm, 1e-9)
        assertTrue("the sheet needs the table name", r.coverBasis!!.contains(FootingCoverRule.SBC_COVER_TABLE))
        val normal = design(DesignCode.SBC, cover = 50.0, exposure = FootingExposure.NORMAL)
        assertEquals(50.0, normal.coverMm, 1e-9)
    }

    @Test fun aTypedCoverThatContradictsTheTableIsRefused() {
        try {
            design(DesignCode.SBC, cover = 60.0, exposure = FootingExposure.CORROSIVE)
            fail("60 mm with the corrosive class must not design silently on either number")
        } catch (e: IllegalArgumentException) {
            assertTrue("the refusal must name both numbers", e.message!!.contains("60") && e.message!!.contains("75"))
        }
    }

    @Test fun ecpKeepsTheTypedCoverAndTheSheetSaysItIsNotVerified() {
        val r = design(DesignCode.ECP, cover = 60.0, exposure = FootingExposure.CORROSIVE)
        assertEquals(60.0, r.coverMm, 1e-9)
        assertNull("no table was read for ECP, so no basis may be printed", r.coverBasis)
    }
}
