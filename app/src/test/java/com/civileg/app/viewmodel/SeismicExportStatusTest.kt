package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeismicExportStatusTest {
    private fun r(drift: Double, allow: Double, ok: Boolean, warnings: List<String> = emptyList()) = SeismicBaseShearResult(
        baseShear = 500.0, zoneFactor = 0.15, soilFactor = 1.0, importanceFactor = 1.0, responseModification = 5.0,
        calculationFormula = "V", codeReference = "ref", warnings = warnings,
        maxStoryDrift = drift, allowableDrift = allow, driftIsSafe = ok
    )

    @Test fun neverComputedDriftIsNotAPass() {
        val x = r(0.0, 0.0, true)   // driftIsSafe defaults to true
        assertFalse(x.driftAssessed)
        assertTrue(SeismicExportStatus.assessmentPending(x))
        assertTrue(SeismicExportStatus.checks(x).isEmpty())
        assertFalse(SeismicExportStatus.archivedIsSafe(x))
    }

    @Test fun estimatedDriftIsNeverAPassOrAFailure() {
        for (x in listOf(r(12.0, 20.0, true), r(30.0, 20.0, false))) {
            assertTrue(x.driftAssessed)
            assertTrue(SeismicExportStatus.assessmentPending(x))
            assertFalse(SeismicExportStatus.driftFailed(x))
            // The estimate is printed, but only as a PRELIMINARY row: never a pass, never a failure.
            val driftRow = SeismicExportStatus.checks(x).single()
            assertTrue(driftRow.notAssessed)
            assertFalse(driftRow.passed)
            assertEquals(12.0, SeismicExportStatus.checks(r(12.0, 20.0, true)).single().calculated, 1e-9)
            assertFalse(SeismicExportStatus.archivedIsSafe(x))
        }
    }

    @Test fun driftEstimateIsPrintedInResults() {
        val x = r(12.0, 20.0, true)
        val results = SeismicExportStatus.results(x, 0.25)
        assertEquals("12.00 mm", results["Story drift estimate (average per storey)"])
        assertEquals("20.00 mm", results["Drift reference limit"])
        assertEquals("0.2500 g", results["Spectral acceleration Sa"])
        assertTrue(SeismicExportStatus.results(r(0.0, 0.0, true), null)
            .none { it.key.startsWith("Story drift") })
    }

    @Test fun nothingAssessedIsNeverSafe() {
        val x = r(12.0, 20.0, true)
        // ECP / ACI path: no SBC height limit -> nothing assessed -> not safe.
        assertFalse(SeismicExportStatus.isSafe(x, null))
        assertTrue(SeismicExportStatus.isSafe(x, true))
        assertFalse(SeismicExportStatus.isSafe(x, false))
    }
}
