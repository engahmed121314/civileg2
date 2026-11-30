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
}
