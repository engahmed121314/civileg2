// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignAssessmentTest {
    private fun wall(json: String) = Design(
        projectId = 1, type = DesignType.SHEAR_WALL, name = "w", inputData = "{}",
        results = json, isSafe = false, codeUsed = "ECP", steelWeight = 100.0
    )

    @Test fun incompleteIsDistinctFromFailed() {
        val d = wall("""{"verdict":"INCOMPLETE","unassessed":["x"]}""")
        assertEquals(DesignAssessment.INCOMPLETE, d.assessment())
        assertTrue(d.quantitiesProvisional())
    }

    @Test fun failedWithUnassessedKeepsFail() {
        val d = wall("""{"verdict":"FAIL","unassessed":["x"]}""")
        assertEquals(DesignAssessment.FAIL, d.assessment())
        assertTrue(d.quantitiesProvisional())
    }

    @Test fun legacyRowWithoutVerdictIsIncomplete() {
        assertEquals(DesignAssessment.INCOMPLETE, wall("""{"isSafe":true}""").assessment())
    }

    @Test fun otherTypesUntouched() {
        // COLUMN, not BEAM: a beam row is tracked now (its stored crack result decides), and a column is still a
        // concrete member whose row carries no verdict key at all, so NOT_TRACKED keeps its meaning here.
        val d = wall("{}").copy(type = DesignType.COLUMN)
        assertEquals(DesignAssessment.NOT_TRACKED, d.assessment())
        assertFalse(d.quantitiesProvisional())
    }

    private fun beam(results: String, isSafe: Boolean = true) = Design(
        projectId = 1, type = DesignType.BEAM, name = "b", inputData = "{}",
        results = results, isSafe = isSafe, codeUsed = "ECP", steelWeight = 100.0
    )

    @Test fun aBeamSavedBeforeTheCrackCheckIsIncomplete() {
        // The row a save made before the crack field existed left behind: no crackWidthCheck key, isSafe true.
        val legacy = beam("""{"width":250.0,"depth":600.0,"mu":0.12,"isSafe":true}""")
        assertEquals(DesignAssessment.INCOMPLETE, legacy.assessment())
    }

    @Test fun aBeamWhoseCrackCheckDidNotRunIsIncompleteEvenWhenTheRowSaysSafe() {
        val row = beam(
            """{"crackWidthCheck":{"calculatedWidth":null,"allowableWidth":0.2,"notComputed":"EXPOSURE_CLASS_NOT_ENTERED"},"isSafe":true}"""
        )
        assertEquals(DesignAssessment.INCOMPLETE, row.assessment())
    }

    @Test fun aBeamWithACalculatedWidthKeepsItsStoredVerdict() {
        assertEquals(
            DesignAssessment.PASS,
            beam("""{"crackWidthCheck":{"calculatedWidth":0.2853,"allowableWidth":0.3},"isSafe":true}""").assessment()
        )
        assertEquals(
            DesignAssessment.FAIL,
            beam("""{"crackWidthCheck":{"calculatedWidth":0.2853,"allowableWidth":0.2},"isSafe":false}""", isSafe = false).assessment()
        )
    }

    @Test fun aBeamUnderAciOrSbcCarriesASpacingInsteadOfAWidth() {
        // 24.3.2 limits the bar spacing, not a width: calculatedWidth is null and the spacing pair carries the
        // result. That is a check that ran, so it keeps the stored verdict rather than reading as incomplete.
        assertEquals(
            DesignAssessment.PASS,
            beam("""{"crackWidthCheck":{"calculatedWidth":null,"spacingProvidedMm":150.0,"spacingMaxMm":230.0},"isSafe":true}""").assessment()
        )
        assertEquals(
            DesignAssessment.INCOMPLETE,
            beam("""{"crackWidthCheck":{"notComputed":"NO_PROVIDED_STEEL"},"isSafe":true}""").assessment()
        )
    }

    @Test fun theSummaryPredicatesMoveTheBeamOutOfNeitherCount() {
        // The two expressions ProjectViewModel.exportProjectSummaryToPdf runs over each saved row.
        fun failedCount(d: Design) = !d.isSafe &&
            d.assessment() != DesignAssessment.INCOMPLETE &&
            d.assessment() != DesignAssessment.NOT_ATTEMPTED
        fun incompleteCount(d: Design) = d.assessment() == DesignAssessment.INCOMPLETE
        val legacy = beam("""{"isSafe":true}""")
        assertFalse("a legacy beam was never counted as failed", failedCount(legacy))
        assertTrue("it is counted as incomplete instead of nowhere", incompleteCount(legacy))
    }

    private fun withInput(type: DesignType, input: String) = Design(
        projectId = 1, type = type, name = "x", inputData = input,
        results = "{}", isSafe = false, codeUsed = "ECP", steelWeight = 0.0
    )

    @Test fun slabStatesMapFromInputData() {
        assertEquals(DesignAssessment.PASS, withInput(DesignType.SLAB, """{"assessment":"COMPLETE"}""").assessment())
        assertEquals(DesignAssessment.FAIL, withInput(DesignType.SLAB, """{"assessment":"FAIL"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.SLAB, """{"assessment":"INCOMPLETE"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.SLAB, "{}").assessment())
        assertFalse(withInput(DesignType.SLAB, "{}").quantitiesProvisional())
    }

    @Test fun seismicIsNeverPassAndOnlyExplicitFailIsFail() {
        assertEquals(DesignAssessment.FAIL, withInput(DesignType.SEISMIC, """{"status":"FAIL"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.SEISMIC, """{"status":"INCOMPLETE"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.SEISMIC, "{}").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.SEISMIC, "not json").assessment())
    }

    @Test fun hordiAndWaffleUseTheSameInputDataContract() {
        for (t in listOf(DesignType.HORDI_SLAB, DesignType.WAFFLE_SLAB)) {
            assertEquals(DesignAssessment.PASS, withInput(t, """{"assessment":"COMPLETE"}""").assessment())
            assertEquals(DesignAssessment.FAIL, withInput(t, """{"assessment":"FAIL"}""").assessment())
            assertEquals(DesignAssessment.INCOMPLETE, withInput(t, """{"assessment":"INCOMPLETE"}""").assessment())
            assertEquals(DesignAssessment.INCOMPLETE, withInput(t, "{}").assessment())
            assertEquals(DesignAssessment.INCOMPLETE, withInput(t, "[[").assessment())
        }
    }

    @Test fun tankVerdictMapsFromInputData() {
        assertEquals(DesignAssessment.PASS, withInput(DesignType.WATER_TANK, """{"verdict":"SAFE"}""").assessment())
        assertEquals(DesignAssessment.FAIL, withInput(DesignType.WATER_TANK, """{"verdict":"UNSAFE"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.WATER_TANK, """{"verdict":"NOT ASSESSED"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.WATER_TANK, "{}").assessment())
    }

    @Test fun footingAssessmentMapsFromInputData() {
        assertEquals(DesignAssessment.PASS, withInput(DesignType.FOOTING, """{"assessment":"COMPLETE"}""").assessment())
        assertEquals(DesignAssessment.FAIL, withInput(DesignType.FOOTING, """{"assessment":"FAIL"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.FOOTING, """{"assessment":"INCOMPLETE"}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.FOOTING, "{}").assessment())
    }

    @Test fun stairIncompleteIsNotFailedAndFailureStaysFail() {
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.STAIRCASE, """{"codeAcceptanceComplete":false,"listedChecksFailed":false}""").assessment())
        assertEquals(DesignAssessment.FAIL, withInput(DesignType.STAIRCASE, """{"codeAcceptanceComplete":false,"listedChecksFailed":true}""").assessment())
        assertEquals(DesignAssessment.PASS, withInput(DesignType.STAIRCASE, """{"codeAcceptanceComplete":true,"listedChecksFailed":false}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.STAIRCASE, """{"codeAcceptanceComplete":false}""").assessment())
        assertEquals(DesignAssessment.INCOMPLETE, withInput(DesignType.STAIRCASE, "not json").assessment())
    }
}
