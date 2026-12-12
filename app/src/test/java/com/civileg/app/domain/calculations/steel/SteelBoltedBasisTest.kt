package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.calculations.ecp.SteelConnectionDesign
import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bolted card and its report name the reference their numbers follow, not the selected code.
 *
 * Every assertion here failed on the state this patch found: the card printed
 * "ECP 205-2007: Chapter 10 (Bolted Connections) (clause not verified)" as its first code note for all three
 * selections, and the report printed "Code: ECP 205" over numbers computed with the AISC J3 form.
 */
class SteelBoltedBasisTest {

    private val designer = SteelConnectionDesign()

    @Test
    fun `an AISC selection states the AISC basis and nothing else`() {
        assertEquals("AISC 360 J3", SteelCodeEdition.boltedBasisOf(DesignCode.ACI))
        assertEquals("AISC 360 J3", SteelCodeEdition.boltedBasisArOf(DesignCode.ACI))
    }

    @Test
    fun `an ECP selection names the AISC basis and says the ECP chapter is not implemented`() {
        val basis = SteelCodeEdition.boltedBasisOf(DesignCode.ECP)
        assertTrue("the basis is the AISC J3 form: $basis", basis.startsWith("AISC 360 J3"))
        assertTrue("the missing ECP chapter is named: $basis", basis.contains("ECP 205 chapter 8 is not implemented"))
        assertFalse("no ECP 205 is claimed as the basis: $basis", basis.startsWith("ECP"))
        assertFalse("no decree year dressed as an edition: $basis", basis.contains("2007"))
    }

    @Test
    fun `an SBC selection names the AISC basis and says the SBC rules are not on this card`() {
        val basis = SteelCodeEdition.boltedBasisOf(DesignCode.SBC)
        assertTrue("the basis is the AISC J3 form: $basis", basis.startsWith("AISC 360 J3"))
        assertTrue("the missing SBC rules are named: $basis", basis.contains("SBC 306 J3 is not wired to this card"))
    }

    @Test
    fun `the page's Arabic basis says the same thing in Arabic`() {
        val ar = SteelCodeEdition.boltedBasisArOf(DesignCode.ECP)
        assertTrue("the AISC basis survives translation: $ar", ar.contains("AISC 360 J3"))
        assertTrue("the Arabic sentence is Arabic: $ar", ar.any { it in '\u0600'..'\u06FF' })
        assertFalse("no Latin code sentence left in the Arabic half: $ar", ar.contains("is not implemented"))
    }

    @Test
    fun `the member and weld paths still name the selected code`() {
        // Those paths are the selected code: ECP 205 has a member engine and, since 082cfaf82, a weld path.
        assertEquals("ECP 205", SteelCodeEdition.of(DesignCode.ECP))
        assertEquals("AISC 360", SteelCodeEdition.of(DesignCode.ACI))
        assertEquals("SBC 306", SteelCodeEdition.of(DesignCode.SBC))
    }

    @Test
    fun `no bolted note prints an edition year`() {
        // Every string this engine returns is printed on the card and in the report. The 7 Dec rule is that no
        // sheet prints a year or an edition date, and AISC prints its edition as a two-digit suffix, so a
        // four-digit search would pass over "AISC 360-16" - which is what it did for months.
        val result = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.GRID,
            boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 100.0
        )
        val printed = result.codeNotes + result.codeNotesEn + result.warnings + result.warningsEn
        val dated = printed.filter { Regex("-\\d{2,4}").containsMatchIn(it) }
        assertTrue("no note carries an edition suffix: $dated", dated.isEmpty())
    }

    @Test
    fun `the bolted engine cites no code it does not compute with`() {
        val result = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.GRID,
            boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 100.0
        )
        val citedEcp = (result.codeNotes + result.codeNotesEn).filter { it.contains("ECP") }
        assertTrue("no ECP citation on an AISC computation: $citedEcp", citedEcp.isEmpty())
        assertTrue(
            "the AISC notes still name their clauses",
            result.codeNotesEn.any { it.contains("AISC 360") }
        )
        assertEquals(
            "the Arabic and English note lists stay index-parallel",
            result.codeNotes.size,
            result.codeNotesEn.size
        )
    }
}
