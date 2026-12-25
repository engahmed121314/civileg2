package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exposure answer is a short plain choice, and every answer a code offers reaches that code's own table.
 *
 * Two things are pinned here. First, no offered chip can come back refused at an ordinary bar size: a chip on a page
 * that answers "no row" is the unselected chip in a different shape, and an unanswered exposure is what makes a whole
 * record unestablished. Second, a chip a code does not ask is not offered and, if called anyway, refuses in words rather
 * than borrowing another code's number.
 */
class ExposureChoiceCoverTest {

    private val fcu = 30.0
    private val bar16 = 16.0
    private val bar20 = 20.0

    @Test
    fun everyAnswerACodeOffersReachesThatCodesTable() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            for (choice in ExposureChoice.choicesFor(code)) {
                val outcome = ExposureChoiceCover.cover(code, choice, bar20, fcu)
                assertTrue(
                    "$code offers \"${choice.labelEn}\" but reads no cover for it: " +
                        ((outcome as? CoverOutcome.Refused)?.reasonEn ?: ""),
                    outcome is CoverOutcome.Cover
                )
                val cover = outcome as CoverOutcome.Cover
                assertTrue("$code \"${choice.labelEn}\" names no table", cover.governingTable.isNotBlank())
                assertTrue("$code \"${choice.labelEn}\" names no row", cover.governingRow.isNotBlank())
                assertTrue("$code \"${choice.labelEn}\" gives no cover", cover.mm > 0.0)
            }
        }
    }

    @Test
    fun theEcpListIsAskedWhatEcpKeysOnAndNotWhatItDoesNot() {
        val ecp = ExposureChoice.choicesFor(DesignCode.ECP)
        assertFalse(
            "ECP does not key cover on how the concrete was cast, so it does not ask the blinding question",
            ExposureChoice.CAST_AGAINST_SOIL in ecp
        )
        assertTrue("the two humidity axes it does key on are both asked", ExposureChoice.BURIED_DRY in ecp && ExposureChoice.BURIED_WET in ecp)
        assertTrue("Tables 2-22 and 2-23 are reachable", ExposureChoice.CHLORIDES_WET in ecp && ExposureChoice.SEA_WATER_IMMERSED in ecp)
        assertEquals("seven answers on ECP", 7, ecp.size)
    }

    @Test
    fun theAciAndSbcListAsksTheBlindingQuestionAndNotTheChlorideOnes() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val list = ExposureChoice.choicesFor(code)
            assertTrue("$code keys a row on cast against ground", ExposureChoice.CAST_AGAINST_SOIL in list)
            assertFalse("$code has no chloride row", ExposureChoice.CHLORIDES_WET in list)
            assertFalse("$code has no sea water row", ExposureChoice.SEA_WATER_IMMERSED in list)
            assertEquals("six answers on $code", 6, list.size)
        }
    }

    @Test
    fun theBlindingAnswerIsSeventyFiveMillimetresOnSbcAndNoQuestionAtAllOnEcp() {
        val sbc = ExposureChoiceCover.cover(DesignCode.SBC, ExposureChoice.CAST_AGAINST_SOIL, bar20, fcu)
        assertTrue(sbc is CoverOutcome.Cover)
        assertEquals(75.0, (sbc as CoverOutcome.Cover).mm, 0.0)
        assertTrue("names the table: ${sbc.governingTable}", sbc.governingTable.contains("20.6.1.3.1"))

        // Not offered on ECP, and asked anyway it refuses in words instead of inventing the dry/wet the ECP tables need.
        val ecp = ExposureChoiceCover.cover(DesignCode.ECP, ExposureChoice.CAST_AGAINST_SOIL, bar20, fcu)
        assertTrue("ECP must not answer this with a number", ecp is CoverOutcome.Refused)
        assertTrue(
            "the refusal names the code, not another code's cover",
            (ecp as CoverOutcome.Refused).reasonEn.contains("ECP")
        )
    }

    @Test
    fun theEcpsAnswersSelectTheRowThePrintGivesForThatCondition() {
        // Dry interior: class 1 of Table 4-11 and Table 2-21's dry row (25 mm), which is above Table 4-13's class 1
        // value at fcu 30, so the durability floor governs.
        val dry = ExposureChoiceCover.ecpInputs(ExposureChoice.INTERIOR_DRY, fcu)
        assertNotNull(dry)
        assertEquals(EcpExposureClass.FIRST, dry!!.exposureClass)
        assertEquals(EcpDurabilityRow.CARBONATION_DRY, dry.durability)

        // Weather: class 2 and the wetting-and-drying row.
        val weather = ExposureChoiceCover.ecpInputs(ExposureChoice.EXTERIOR_WEATHER, fcu)
        assertEquals(EcpExposureClass.SECOND, weather!!.exposureClass)
        assertEquals(EcpDurabilityRow.CARBONATION_WET_DRY, weather.durability)

        // Immersed in sea water takes Table 2-23's harshest row, which covers the immersed and the tidal rows rather
        // than selecting one and under-covering the other.
        val sea = ExposureChoiceCover.ecpInputs(ExposureChoice.SEA_WATER_IMMERSED, fcu)
        assertEquals(EcpDurabilityRow.SEA_WATER_TIDAL, sea!!.durability)
        assertEquals(60.0, sea.durability.coverMm, 0.0)

        // The dry/wet split is the whole point of the two ground answers: same class question, different rows.
        assertEquals(
            EcpDurabilityRow.CARBONATION_DRY,
            ExposureChoiceCover.ecpInputs(ExposureChoice.BURIED_DRY, fcu)!!.durability
        )
        assertEquals(
            EcpDurabilityRow.CARBONATION_HUMID,
            ExposureChoiceCover.ecpInputs(ExposureChoice.BURIED_WET, fcu)!!.durability
        )
        assertNull("the blinding question has no ECP answer", ExposureChoiceCover.ecpInputs(ExposureChoice.CAST_AGAINST_SOIL, fcu))
    }

    @Test
    fun theSbcBarSizeStillDecidesTheRowInsideAnAnswer() {
        val small = ExposureChoiceCover.cover(DesignCode.SBC, ExposureChoice.EXTERIOR_WEATHER, bar16, fcu) as CoverOutcome.Cover
        val large = ExposureChoiceCover.cover(DesignCode.SBC, ExposureChoice.EXTERIOR_WEATHER, bar20, fcu) as CoverOutcome.Cover
        assertEquals(40.0, small.mm, 0.0)
        assertEquals(50.0, large.mm, 0.0)
        val interior = ExposureChoiceCover.cover(DesignCode.ACI, ExposureChoice.INTERIOR_DRY, bar20, fcu) as CoverOutcome.Cover
        assertEquals(40.0, interior.mm, 0.0)
    }

    @Test
    fun theFourSeaAndChlorideAnswersAreOfferedAndSelectClassFour() {
        // Table 4-11 was read at folio 4-68: its class 4 row names sea water outright, and it is the clause about
        // factors with a certain harmful effect from corrosion of the steel. Chlorides are that effect at its most
        // certain; the table does not name them, so the app reads them under the same clause rather than under class 3's
        // "non-severe effect" chemical clause.
        val ecp = ExposureChoice.offeredOnPages(DesignCode.ECP)
        assertEquals("seven answers offered on ECP", 7, ecp.size)
        for (choice in listOf(ExposureChoice.SEA_WATER_AIR, ExposureChoice.SEA_WATER_IMMERSED,
                              ExposureChoice.CHLORIDES_AIR, ExposureChoice.CHLORIDES_WET)) {
            assertTrue("$choice is offered", choice in ecp)
            assertEquals("$choice selects class 4", EcpExposureClass.FOURTH, ExposureChoiceCover.ecpClass(choice))
        }
        assertEquals("class 4 allows 0.10 mm", 0.10, EcpExposureClass.FOURTH.crackWidthLimitMm, 0.0)
        assertEquals(
            "and the durability row still comes from its own table",
            EcpDurabilityRow.SEA_WATER_TIDAL,
            ExposureChoiceCover.ecpInputs(ExposureChoice.SEA_WATER_IMMERSED, fcu)!!.durability
        )
    }

    @Test
    fun theAnswerSelectsTheClassTheCrackWidthLimitIsKeyedOn() {
        assertEquals(EcpExposureClass.FIRST, ExposureChoiceCover.ecpClass(ExposureChoice.INTERIOR_DRY))
        assertEquals(EcpExposureClass.FIRST, ExposureChoiceCover.ecpClass(ExposureChoice.BURIED_DRY))
        assertEquals(EcpExposureClass.SECOND, ExposureChoiceCover.ecpClass(ExposureChoice.EXTERIOR_WEATHER))
        assertEquals(EcpExposureClass.SECOND, ExposureChoiceCover.ecpClass(ExposureChoice.BURIED_WET))
        assertEquals(EcpExposureClass.THIRD, ExposureChoiceCover.ecpClass(ExposureChoice.INTERIOR_HUMID))
        assertNull("the blinding question has no ECP class", ExposureChoiceCover.ecpClass(ExposureChoice.CAST_AGAINST_SOIL))
        // The class carries the crack-width limit of Table 4-12: 0.30 mm for class 1, 0.20 for class 2.
        assertEquals(0.30, ExposureChoiceCover.ecpClass(ExposureChoice.INTERIOR_DRY)!!.crackWidthLimitMm, 0.0)
        assertEquals(0.20, ExposureChoiceCover.ecpClass(ExposureChoice.EXTERIOR_WEATHER)!!.crackWidthLimitMm, 0.0)
    }
}
