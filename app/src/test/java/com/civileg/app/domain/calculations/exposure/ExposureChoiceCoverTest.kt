package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exposure answer is a short plain choice, and every answer a code offers reaches that code's own table for the member
 * it is read for, with the table and the row that gave the number.
 *
 * Two things are pinned. No offered chip can come back refused at an ordinary bar size - a chip on a page that answers
 * "no row" is the unselected chip in a different shape. And a footing read off Table 20.6.1.3.1's not-exposed block says
 * which line it was read on, because that block names no footing; the rows that say "All members" need no member at all.
 */
class ExposureChoiceCoverTest {

    private val fcu = 30.0
    private val bar16 = 16.0
    private val bar20 = 20.0

    private fun cover(
        code: DesignCode,
        member: CoverMember,
        choice: ExposureChoice,
        bar: Double = bar20
    ): CoverOutcome = ExposureChoiceCover.cover(code, member, choice, bar, fcu)

    @Test
    fun everyAnswerACodeOffersReadsACoverForBothMembers() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            for (choice in ExposureChoice.choicesFor(code)) {
                for (member in CoverMember.entries) {
                    val outcome = cover(code, member, choice)
                    assertTrue(
                        "$code $member offers \"${choice.labelEn}\" but reads no cover for it: " +
                            ((outcome as? CoverOutcome.Refused)?.reasonEn ?: ""),
                        outcome is CoverOutcome.Cover
                    )
                    val read = outcome as CoverOutcome.Cover
                    assertTrue("$code $member \"${choice.labelEn}\" names no table", read.governingTable.isNotBlank())
                    assertTrue("$code $member \"${choice.labelEn}\" names no row", read.governingRow.isNotBlank())
                    assertTrue("$code $member \"${choice.labelEn}\" gives no cover", read.mm > 0.0)
                }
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
        // Derived, not counted: ECP's list is every answer but the blinding one, so adding or releasing an answer
        // cannot leave a stale number behind the sentence.
        assertEquals(
            "ECP asks every answer except the blinding one",
            ExposureChoice.entries.toSet() - ExposureChoice.CAST_AGAINST_SOIL,
            ecp.toSet()
        )
    }

    @Test
    fun theAciAndSbcListAsksTheBlindingQuestionAndNotTheChlorideOnes() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val list = ExposureChoice.choicesFor(code)
            assertTrue("$code keys a row on cast against ground", ExposureChoice.CAST_AGAINST_SOIL in list)
            assertFalse("$code has no chloride row", ExposureChoice.CHLORIDES_WET in list)
            assertFalse("$code has no sea water row", ExposureChoice.SEA_WATER_IMMERSED in list)
            // Derived: these codes ask every answer but the four chloride and sea-water ones.
            assertEquals(
                "$code asks every answer but the four chloride and sea-water ones",
                ExposureChoice.entries.toSet() - setOf(
                    ExposureChoice.SEA_WATER_AIR, ExposureChoice.SEA_WATER_IMMERSED,
                    ExposureChoice.CHLORIDES_AIR, ExposureChoice.CHLORIDES_WET
                ),
                list.toSet()
            )
        }
    }

    @Test
    fun theBlindingAnswerIsSeventyFiveOnSbcAndNoQuestionAtAllOnEcp() {
        val sbc = cover(DesignCode.SBC, CoverMember.FOOTING, ExposureChoice.CAST_AGAINST_SOIL) as CoverOutcome.Cover
        assertEquals(75.0, sbc.mm, 0.0)
        assertTrue("names the table: ${sbc.governingTable}", sbc.governingTable.contains("20.6.1.3.1"))
        assertTrue("names the block: ${sbc.governingRow}", sbc.governingRow.contains("cast against"))

        val ecp = cover(DesignCode.ECP, CoverMember.FOOTING, ExposureChoice.CAST_AGAINST_SOIL)
        assertTrue("ECP must not answer this with a number", ecp is CoverOutcome.Refused)
        assertTrue(
            "the refusal names the code, not another code's cover",
            (ecp as CoverOutcome.Refused).reasonEn.contains("ECP")
        )
    }

    @Test
    fun theBarBandDecidesTheNumberAndTheRowNamesIt() {
        val large = cover(DesignCode.SBC, CoverMember.FOOTING, ExposureChoice.BURIED_WET, bar20) as CoverOutcome.Cover
        assertEquals(50.0, large.mm, 0.0)
        assertTrue("names the band: ${large.governingRow}", large.governingRow.contains("Dia 18 through Dia 50"))

        val small = cover(DesignCode.SBC, CoverMember.FOOTING, ExposureChoice.BURIED_WET, bar16) as CoverOutcome.Cover
        assertEquals(40.0, small.mm, 0.0)
        assertTrue("names the band: ${small.governingRow}", small.governingRow.contains("Dia 16"))
    }

    @Test
    fun aFootingOnTheNotExposedBlockSaysWhichLineItReadBecauseThatBlockNamesNoFooting() {
        val footing = cover(DesignCode.ACI, CoverMember.FOOTING, ExposureChoice.INTERIOR_DRY) as CoverOutcome.Cover
        assertEquals(40.0, footing.mm, 0.0)
        assertTrue("says the block names no footing: ${footing.governingRow}", footing.governingRow.contains("names no footing"))
        assertTrue(
            "and says which line it read instead: ${footing.governingRow}",
            footing.governingRow.contains("beam, column, pedestal")
        )

        // The column reads that same block as its own row: the member is the only difference.
        val column = cover(DesignCode.ACI, CoverMember.COLUMN, ExposureChoice.INTERIOR_DRY) as CoverOutcome.Cover
        assertEquals(40.0, column.mm, 0.0)
        assertTrue(
            "the column row is the beam, column, pedestal and tension tie line: ${column.governingRow}",
            column.governingRow.contains("beams, columns, pedestals and tension ties")
        )
        assertFalse(
            "and the footing does not print the column row as its own: ${footing.governingRow}",
            footing.governingRow.contains("beams, columns, pedestals and tension ties")
        )
    }

    @Test
    fun theFourSeaAndChlorideAnswersAreOfferedAndSelectClassFour() {
        // Table 4-11 was read at folio 4-68: its class 4 row names sea water outright, and it is the clause about
        // factors with a certain harmful effect from corrosion of the steel. Chlorides are that effect at its most
        // certain; the table does not name them, so the app reads them under the same clause rather than under class 3's
        // "non-severe effect" chemical clause.
        val ecp = ExposureChoice.offeredOnPages(DesignCode.ECP)
        assertEquals(
            "every answer ECP asks is offered",
            ExposureChoice.choicesFor(DesignCode.ECP).toSet(),
            ecp.toSet()
        )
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

    @Test
    fun theEcpAnswersSelectTheRowThePrintGivesForThatCondition() {
        val dry = ExposureChoiceCover.ecpInputs(ExposureChoice.INTERIOR_DRY, fcu)
        assertNotNull(dry)
        assertEquals(EcpExposureClass.FIRST, dry!!.exposureClass)
        assertEquals(EcpDurabilityRow.CARBONATION_DRY, dry.durability)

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
}
