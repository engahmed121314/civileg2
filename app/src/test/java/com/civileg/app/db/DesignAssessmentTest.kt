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
        val d = wall("{}").copy(type = DesignType.BEAM)
        assertEquals(DesignAssessment.NOT_TRACKED, d.assessment())
        assertFalse(d.quantitiesProvisional())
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
        assertEquals(DesignAssessment.NOT_TRACKED, withInput(DesignType.STAIRCASE, """{"codeAcceptanceComplete":false}""").assessment())
        assertEquals(DesignAssessment.NOT_TRACKED, withInput(DesignType.STAIRCASE, "not json").assessment())
    }
}
