package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingCoverRule
import com.civileg.app.domain.calculations.base.FootingCoverRow
import com.civileg.app.domain.calculations.base.FootingElement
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
 * The cover comes from the rows of SBC 304-CR-18 Table 20.6.1.3.1, in the table's own terms, and the hand figures
 * below are that table's numbers: 75 mm cast against ground for all members and all bars; 50 mm exposed to weather
 * for Dia 18 through Dia 50 and 40 mm for Dia 16 and smaller; 40 mm for a beam not exposed.
 *
 * The app used to carry a "corrosive / normal" axis of its own, which is not in the table at all. These tests exist
 * partly to keep that axis from coming back.
 */
class FootingCoverRuleTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun design(
        code: DesignCode, cover: Double,
        row: FootingCoverRow? = null, bar: Int = 0, corrosive: Boolean = false
    ) = engine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16,
        cover = cover, coverRow = row, barDiameterMm = bar, corrosiveEnvironment = corrosive
    )

    @Test fun castAgainstGroundIsTheSameCoverForEveryBar() {
        for (bar in listOf(10, 16, 20, 32, 50)) {
            val c = FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, FootingCoverRow.CAST_AGAINST_GROUND, bar)
            assertEquals("bar $bar", 75.0, c!!.coverMm, 1e-9)
            assertEquals(FootingCoverRule.SBC_COVER_TABLE, c.codeTable)
        }
    }

    @Test fun exposedToWeatherSplitsOnTheBarDiameterAsTheTableDoes() {
        fun mm(bar: Int) = FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, FootingCoverRow.EXPOSED, bar)?.coverMm
        assertEquals(50.0, mm(18)!!, 1e-9)   // Dia 18 through Dia 50
        assertEquals(50.0, mm(50)!!, 1e-9)
        assertEquals(40.0, mm(16)!!, 1e-9)   // Dia 16 and smaller
        assertEquals(40.0, mm(10)!!, 1e-9)
        assertNull("17 mm is not a size the row states", mm(17))
        assertNull("above Dia 50 the row states nothing", mm(60))
    }

    @Test fun notExposedStatesABeamAndNothingForAPad() {
        val beam = FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_BEAM, FootingCoverRow.NOT_EXPOSED, 16)
        assertEquals(40.0, beam!!.coverMm, 1e-9)
        // The row names slabs, joists, walls, beams, columns, pedestals and tension ties. Not a footing pad.
        assertNull(FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, FootingCoverRow.NOT_EXPOSED, 16))
    }

    @Test fun anUnstatedRowIsNotTheCastAgainstGroundRow() {
        assertNull(FootingCoverRule.forElement(DesignCode.SBC, FootingElement.STRAP_PAD, null, 16))
    }

    @Test fun ecpAndAciOfferNoDerivationRatherThanARememberedNumber() {
        for (c in listOf(DesignCode.ECP, DesignCode.ACI)) {
            assertNull(c.name, FootingCoverRule.forElement(c, FootingElement.STRAP_PAD, FootingCoverRow.CAST_AGAINST_GROUND, 16))
            assertFalse(c.name, FootingCoverRule.requiresRow(c))
        }
        assertTrue(FootingCoverRule.requiresRow(DesignCode.SBC))
    }

    @Test fun theDesignRunsOnTheRowValueAndTheSheetPrintsTheRow() {
        val r = design(DesignCode.SBC, cover = 75.0, row = FootingCoverRow.CAST_AGAINST_GROUND, bar = 16)
        assertEquals(75.0, r.coverMm, 1e-9)
        assertTrue(r.coverBasis!!.contains(FootingCoverRule.SBC_COVER_TABLE))
        assertTrue("the row must be named, not a class", r.coverBasis!!.contains("cast against"))
        val exposed = design(DesignCode.SBC, cover = 40.0, row = FootingCoverRow.EXPOSED, bar = 16)
        assertEquals(40.0, exposed.coverMm, 1e-9)
        assertTrue(exposed.coverBasis!!.contains("Dia 16"))
    }

    @Test fun aCorrosiveSiteAsksForTheNumberAndMayNotGoBelowTheTable() {
        // 20.6.1.4.1 gives no number, so the design's own value is used above the table value...
        val r = design(DesignCode.SBC, cover = 90.0, row = FootingCoverRow.CAST_AGAINST_GROUND, bar = 16, corrosive = true)
        assertEquals(90.0, r.coverMm, 1e-9)
        assertTrue("the clause must be recorded beside the number", r.coverBasis!!.contains("20.6.1.4.1"))
        // ...and a value below the table's is refused rather than designed on.
        try {
            design(DesignCode.SBC, cover = 60.0, row = FootingCoverRow.CAST_AGAINST_GROUND, bar = 16, corrosive = true)
            fail("60 mm is below the table's 75 mm for cast against ground")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("60") && e.message!!.contains("75"))
        }
    }

    @Test fun ecpKeepsTheTypedCoverAndTheSheetSaysItIsNotVerified() {
        val r = design(DesignCode.ECP, cover = 60.0, row = FootingCoverRow.CAST_AGAINST_GROUND, bar = 16)
        assertEquals(60.0, r.coverMm, 1e-9)
        assertNull("no table was read for ECP, so no basis may be printed", r.coverBasis)
    }

    @Test fun theCodeNoteQuotesTheTablesOwnNumbers() {
        val note = FootingCoverRule.sbcTableSummary()
        listOf("75", "50", "40", "cast against and permanently in contact with ground").forEach {
            assertTrue("$it missing from: $note", note.contains(it))
        }
        assertNotNull(FootingCoverRule.CORROSIVE_ENVIRONMENT_NOTE.contains("no number"))
    }
}
