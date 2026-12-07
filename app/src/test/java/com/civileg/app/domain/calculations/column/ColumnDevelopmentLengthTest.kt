package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The development-length row the column sheet prints: the number, the clause that gives it, the code minimum that may
 * have governed it, and the one case it is. The row must never print an edition year, must never print a clause number
 * nobody has read, and must never read as covering a case the app does not compute.
 */
class ColumnDevelopmentLengthTest {

    private val noYear = Regex("(19|20)\\d\\d")
    private val ecpLd = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0)
    private val sbcLd = RcDevelopmentLength.aciSbcTension(fcPrimeMpa = 20.0, fyMpa = 400.0, dbMm = 16.0, smallBarLimitMm = 20.0)

    @Test fun everyClauseNamesItsCodeAndNoEditionYear() {
        DesignCode.values().forEach { code ->
            val clause = ColumnDevelopmentLength.clause(code)
            assertTrue(
                "$code must name its code: $clause",
                clause.contains("ECP 203") || clause.contains("SBC 304") || clause.contains("ACI 318")
            )
            assertFalse("$code must not print an edition year: $clause", noYear.containsMatchIn(clause))
        }
    }

    @Test fun theEcpRowPrintsTheClauseAndTheEquationNumberBothOnThePage() {
        // Clause (b) at printed 4-50 prints Eq. [4-66]; printed 4-51 prints Eq. [4-67].
        val clause = ColumnDevelopmentLength.clause(DesignCode.ECP)
        assertTrue(clause.contains("4-2-5-1"))
        assertTrue(clause.contains("Eq. 4-66"))
        assertEquals("852.0 mm (ECP 203 4-2-5-1 (Eq. 4-66))", ColumnDevelopmentLength.of(DesignCode.ECP, ecpLd).value())
    }

    @Test fun theSbcRowCitesTheAciClauseItFollows() {
        // No copy of SBC 304 is held, so an SBC clause number would be borrowed numbering printed as if it were read.
        val sbc = ColumnDevelopmentLength.clause(DesignCode.SBC)
        assertTrue(sbc.contains("ACI 318 25.4.2"))
        assertTrue(sbc.contains("SBC 304 follows this clause"))
        assertFalse(sbc.startsWith("SBC 304 25.4"))
        assertEquals(
            "1022.2 mm (ACI 318 25.4.2 with Table 25.4.2.2; SBC 304 follows this clause)",
            ColumnDevelopmentLength.of(DesignCode.SBC, sbcLd).value()
        )
    }

    @Test fun theEcpRowPrintsTheNumberTheHelperGaveAndTheCase() {
        assertEquals(852.0, ecpLd.length, 0.05)
        assertEquals(
            "straight deformed bar in tension, uncoated, normalweight; code minimum 640.0 mm (40 phi); " +
                "the As required / As provided reduction of 4-2-5-1 (ز) is not taken",
            ColumnDevelopmentLength.of(DesignCode.ECP, ecpLd).caseRow()
        )
    }

    @Test fun theSbcRowPrintsItsCaseAndItsMinimum() {
        assertEquals(
            "straight deformed bar in tension, uncoated, normalweight, spacing and cover not checked; " +
                "code minimum 300.0 mm (ACI 318 25.4.2)",
            ColumnDevelopmentLength.of(DesignCode.SBC, sbcLd).caseRow()
        )
    }

    @Test fun everyMinimumIsCited() {
        DesignCode.values().forEach { code ->
            val stamped = ColumnDevelopmentLength.of(code, ecpLd)
            val row = stamped.caseRow()
            assertTrue("$code minimum uncited: $row", row.contains("code minimum"))
            assertTrue("$code minimum uncited: $row", row.contains("(${stamped.minimumCitation})"))
            assertFalse("$code minimum citation must not carry a year", noYear.containsMatchIn(stamped.minimumCitation))
        }
    }

    @Test fun onlyTheEcpRowDeclaresTheReductionItDoesNotTake() {
        // 4-2-5-1 (ز) permits reducing Ld by As required / As provided. The page has no such input, so ECP takes the
        // unreduced length and says so; the SBC/ACI row makes no such declaration, so it must not carry the sentence.
        assertTrue(ColumnDevelopmentLength.of(DesignCode.ECP, ecpLd).caseRow().contains("reduction of 4-2-5-1 (ز) is not taken"))
        assertFalse(ColumnDevelopmentLength.of(DesignCode.SBC, sbcLd).caseRow().contains("is not taken"))
        assertFalse(ColumnDevelopmentLength.of(DesignCode.ACI, sbcLd).caseRow().contains("is not taken"))
    }

    @Test fun onlyTheCodesWithASpacingRowClaimThatTheRowWasNotChecked() {
        assertFalse(ColumnDevelopmentLength.caseWords(DesignCode.ECP).contains("spacing and cover"))
        assertTrue(ColumnDevelopmentLength.caseWords(DesignCode.SBC).contains("spacing and cover not checked"))
        assertTrue(ColumnDevelopmentLength.caseWords(DesignCode.ACI).contains("spacing and cover not checked"))
    }

    @Test fun everyCaseStopsAtTheDeformedBarInTension() {
        DesignCode.values().forEach { code ->
            assertTrue(
                "$code case: ${ColumnDevelopmentLength.caseWords(code)}",
                ColumnDevelopmentLength.caseWords(code).startsWith("straight deformed bar in tension, uncoated, normalweight")
            )
        }
    }

    @Test fun noRowPrintsAnEditionYear() {
        DesignCode.values().forEach { code ->
            val stamped = ColumnDevelopmentLength.of(code, ecpLd)
            assertFalse("$code value: ${stamped.value()}", noYear.containsMatchIn(stamped.value()))
            assertFalse("$code case: ${stamped.caseRow()}", noYear.containsMatchIn(stamped.caseRow()))
        }
    }
}
