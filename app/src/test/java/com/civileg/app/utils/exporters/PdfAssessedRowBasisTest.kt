package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A PASS row used to print a dash in the Reason column, so a reader could not tell a computed pass from a column nobody
 * filled in. A row that ran now prints what it compared; a clause is named only where one was read.
 */
class PdfAssessedRowBasisTest {

    private fun row(passed: Boolean, basis: String?) =
        SafetyCheck("c", 1.0, 2.0, "kPa", passed, null, false, false, null,
            com.civileg.app.domain.entities.CheckDirection.CAPACITY, basis)

    @Test fun aRowThatRanPrintsWhatItCompared() {
        assertEquals("a against b", ProfessionalEnglishPdfReporter.safetyReasonLabel(row(true, "a against b")))
        assertEquals("a against b", ProfessionalEnglishPdfReporter.safetyReasonLabel(row(false, "a against b")))
    }

    @Test fun aRowThatRanWithNoBasisStillPrintsADash() {
        assertEquals("---", ProfessionalEnglishPdfReporter.safetyReasonLabel(row(true, null)))
        assertEquals("---", ProfessionalEnglishPdfReporter.safetyReasonLabel(row(true, "  ")))
    }

    @Test fun aRowThatDidNotRunPrintsItsReasonNotABasis() {
        val c = SafetyCheck("c", 0.0, 0.0, "kPa", false, null, true, false, "the geometry was not read",
            com.civileg.app.domain.entities.CheckDirection.CAPACITY, "a against b")
        assertEquals("the geometry was not read", ProfessionalEnglishPdfReporter.safetyReasonLabel(c))
    }

    @Test fun theIsolatedFootingRowsCarryAComparisonAndOnlyPunchingNamesAClause() {
        val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))
        val checks = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        ).safetyChecks.associateBy { it.name }

        val soil = checks.getValue("Soil Bearing").basis.orEmpty()
        assertTrue(soil, soil.contains("against the entered allowable 150.00 kPa"))
        assertFalse(soil, soil.contains("Eq") || soil.contains("Table"))

        // The steel row names both requirements and which one governs, and still cites no clause: the clause for the
        // minimum lives on the drawing note and in the engine's notes, not on a row that only compares numbers.
        val flexure = checks.getValue("Reinforcement Provided vs Required").basis.orEmpty()
        assertTrue(flexure, flexure.startsWith("Bending required") && flexure.contains("the minimum steel required") && flexure.contains("Provided"))
        assertTrue(flexure, flexure.contains("governs"))
        assertFalse(flexure, flexure.contains("Eq") || flexure.contains("Table"))

        val punching = checks.getValue("Punching Shear")
        if (!punching.notAssessed) assertTrue(punching.basis.orEmpty(), punching.basis.orEmpty().startsWith("ECP 203 Eq 4-44 / 4-46"))
    }
}
