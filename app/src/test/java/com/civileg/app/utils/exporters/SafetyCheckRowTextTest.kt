package com.civileg.app.utils.exporters

import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four strings a check row prints, pinned so a change to one row cannot move another.
 *
 * The defect this guards: a row that measured nothing printed two numbers. A check that did not run compared nothing,
 * and a row that carries a verdict without a measurement has no demand to show - both must print "---" and say why,
 * and a row that did measure must print exactly the string it printed before.
 */
class SafetyCheckRowTextTest {

    private fun row(
        calculated: Double = 75.0,
        limit: Double = 494.8,
        passed: Boolean = true,
        notAssessed: Boolean = false,
        informational: Boolean = false,
        reason: String? = null,
        direction: CheckDirection = CheckDirection.CAPACITY
    ) = SafetyCheck(
        name = "Axial capacity per pile",
        calculated = calculated,
        limit = limit,
        unit = "kN",
        passed = passed,
        notAssessed = notAssessed,
        informational = informational,
        reason = reason,
        direction = direction
    )

    @Test
    fun aMeasuredRowPrintsTheSameTwoNumbersAndTheSameStatusItAlwaysDid() {
        val r = row()
        assertEquals("75.00", ProfessionalEnglishPdfReporter.valueCellText(r))
        assertEquals("494.80", ProfessionalEnglishPdfReporter.limitCellText(r))
        assertEquals("PASS", ProfessionalEnglishPdfReporter.safetyStatusLabel(r))
        assertEquals("", ProfessionalEnglishPdfReporter.safetyReasonLabel(r))
    }

    @Test
    fun aFailedRowStillPrintsItsNumbersAndSaysFail() {
        val r = row(calculated = 600.0, limit = 494.8, passed = false, reason = "the demand exceeds the group capacity")
        assertEquals("600.00", ProfessionalEnglishPdfReporter.valueCellText(r))
        assertEquals("494.80", ProfessionalEnglishPdfReporter.limitCellText(r))
        assertEquals("FAIL", ProfessionalEnglishPdfReporter.safetyStatusLabel(r))
        assertTrue(ProfessionalEnglishPdfReporter.safetyReasonLabel(r).contains("exceeds"))
    }

    @Test
    fun aCheckThatDidNotRunPrintsNoNumbersAndSaysItsReason() {
        val r = row(calculated = 0.0, limit = 0.0, passed = false, notAssessed = true, reason = "the soil modulus Es is not entered")
        assertEquals("---", ProfessionalEnglishPdfReporter.valueCellText(r))
        assertEquals("---", ProfessionalEnglishPdfReporter.limitCellText(r))
        assertEquals("DID NOT RUN", ProfessionalEnglishPdfReporter.safetyStatusLabel(r))
        assertTrue(ProfessionalEnglishPdfReporter.safetyReasonLabel(r).contains("Es is not entered"))
    }

    @Test
    fun aVerdictWithNoMeasurementPrintsNoNumbersAndKeepsItsStatus() {
        // The pile page's steel row: the design's verdict on an arrangement, with no demand to compare.
        val r = row(calculated = Double.NaN, limit = Double.NaN, passed = true, reason = "the arrangement is in the schedule")
        assertEquals("---", ProfessionalEnglishPdfReporter.valueCellText(r))
        assertEquals("---", ProfessionalEnglishPdfReporter.limitCellText(r))
        assertEquals("PASS", ProfessionalEnglishPdfReporter.safetyStatusLabel(r))
        assertTrue(ProfessionalEnglishPdfReporter.safetyReasonLabel(r).contains("schedule"))
    }

    @Test
    fun aMinimumRowKeepsItsDirectionInTheLimitCell() {
        val r = row(calculated = 0.23, limit = 0.21, direction = CheckDirection.MINIMUM)
        assertEquals("0.23", ProfessionalEnglishPdfReporter.valueCellText(r))
        assertEquals(CheckDirection.MINIMUM.symbol + "0.21", ProfessionalEnglishPdfReporter.limitCellText(r))
        assertEquals("PASS", ProfessionalEnglishPdfReporter.safetyStatusLabel(r))
    }
}
