package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The development-length row the column sheet prints: the number, the clause that gives it, and the one case it is.
 * The row must never print an edition year, and must never read as covering a case the app does not compute.
 */
class ColumnDevelopmentLengthTest {

    private val noYear = Regex("(19|20)\\d\\d")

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

    @Test fun theEcpRowPrintsTheNumberTheHelperGaveAndTheClauseThatGaveIt() {
        val ld = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 400.0, dbMm = 16.0)
        assertEquals(852.0, ld.length, 0.05)
        val stamped = ColumnDevelopmentLength.of(DesignCode.ECP, ld)
        assertEquals(852.0, stamped.lengthMm, 0.01)
        assertEquals(640.0, stamped.minimumMm, 0.001)
        assertEquals("852.0 mm (ECP 203 4-2-5-1 Eq. 4-66)", stamped.value())
        assertEquals("straight deformed bar in tension, uncoated, normalweight; code minimum 640.0 mm", stamped.caseRow())
    }

    @Test fun theSbcRowSaysTheSpacingAndCoverRowWasNotChecked() {
        val ld = RcDevelopmentLength.aciSbcTension(fcPrimeMpa = 20.0, fyMpa = 400.0, dbMm = 16.0, smallBarLimitMm = 20.0)
        assertEquals(1022.2, ld.length, 0.05)
        val stamped = ColumnDevelopmentLength.of(DesignCode.SBC, ld)
        assertEquals("1022.2 mm (SBC 304 25.4.2 with Table 25.4.2.2)", stamped.value())
        assertEquals(
            "straight deformed bar in tension, uncoated, normalweight, spacing and cover not checked; code minimum 300.0 mm",
            stamped.caseRow()
        )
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
            val stamped = ColumnDevelopmentLength.of(code, RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0))
            assertFalse("$code value: ${stamped.value()}", noYear.containsMatchIn(stamped.value()))
            assertFalse("$code case: ${stamped.caseRow()}", noYear.containsMatchIn(stamped.caseRow()))
        }
    }
}
