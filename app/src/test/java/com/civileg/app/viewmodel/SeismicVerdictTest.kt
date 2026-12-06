package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One verdict for the seismic screen and the seismic sheet. FAIL when the height limit failed; INCOMPLETE when
 * something the page needs was not established, whether the engine recorded it or the page does not run it; PASS
 * only when neither. The page used to read the height limit alone and drop the engine's list of what it had not
 * established, so a design with unassessed items read as a pass.
 */
class SeismicVerdictTest {
    private val item = "SBC 301 12.8.4.1: the vertical distribution is applied without the 12.8.3 story-force check"

    @Test fun `a height-limit failure is FAIL even when items are unassessed`() {
        assertEquals(
            SeismicExportStatus.Verdict.FAIL,
            SeismicExportStatus.verdict(heightLimitOk = false, notAssessed = listOf(item))
        )
    }

    @Test fun `an unassessed item makes it INCOMPLETE, not a pass`() {
        assertEquals(
            SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(heightLimitOk = true, notAssessed = listOf(item))
        )
        assertEquals(
            SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(heightLimitOk = null, notAssessed = listOf(item))
        )
    }

    @Test fun `no unassessed item still leaves it INCOMPLETE while the page runs no drift or member check`() {
        assertEquals(
            SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(heightLimitOk = true, notAssessed = emptyList())
        )
    }

    @Test fun `PASS needs both an empty list and a page with no missing required check`() {
        assertEquals(
            SeismicExportStatus.Verdict.PASS,
            SeismicExportStatus.verdict(heightLimitOk = true, notAssessed = emptyList(), missingRequiredChecks = emptyList())
        )
        assertEquals(
            SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(heightLimitOk = true, notAssessed = listOf(item), missingRequiredChecks = emptyList())
        )
    }

    @Test fun `the page's own missing checks join the engine's list, and every item is a report row`() {
        assertEquals(
            listOf(item) + SeismicExportStatus.MISSING_REQUIRED_CHECKS,
            SeismicExportStatus.unestablishedItems(listOf(item))
        )
        val rows = SeismicExportStatus.unassessedRows(SeismicExportStatus.unestablishedItems(listOf(item)))
        assertEquals(1 + SeismicExportStatus.MISSING_REQUIRED_CHECKS.size, rows.size)
        assertEquals(true, rows.all { it.notAssessed })
        assertEquals(true, rows.all { !it.passed })
    }

    @Test fun `a pending assessment follows the verdict, not the height limit alone`() {
        assertEquals(false, SeismicExportStatus.assessmentPending(SeismicExportStatus.Verdict.PASS))
        assertEquals(true, SeismicExportStatus.assessmentPending(SeismicExportStatus.Verdict.INCOMPLETE))
        assertEquals(true, SeismicExportStatus.assessmentPending(SeismicExportStatus.Verdict.FAIL))
    }
}
