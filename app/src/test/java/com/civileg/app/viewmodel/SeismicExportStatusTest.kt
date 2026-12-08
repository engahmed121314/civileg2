package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter as Reporter
import org.junit.Test

class SeismicExportStatusTest {
    @Test fun heightFailure_isFail_outranksPending() {
        assertEquals(SeismicExportStatus.Verdict.FAIL, SeismicExportStatus.verdict(false))
        assertEquals("FAIL", SeismicExportStatus.statusLabel(false))
    }

    @Test fun noFailure_isIncomplete_neverPass() {
        assertEquals("INCOMPLETE", SeismicExportStatus.statusLabel(true))
        assertEquals("INCOMPLETE", SeismicExportStatus.statusLabel(null))
    }

    @Test fun heightFailure_isListedAsAssessedFailedCheck() {
        val c = SeismicExportStatus.checks(60.0, 48.8, false)
        assertEquals(1, c.size)
        assertFalse(c[0].passed)
        assertFalse("must read as FAIL, not NOT ASSESSED", c[0].notAssessed)
        assertTrue(SeismicExportStatus.checks(30.0, 48.8, true).isEmpty())
        // This line used to assert that a null limit printed no row at all, which was the defect: SDC A has no
        // Table 12-1 limit, and the page said nothing about it. The row now carries the clause statement.
        assertEquals(1, SeismicExportStatus.checks(30.0, null, null).size)
    }

    @Test fun heightLimitState_mapsTheNullableOnce() {
        assertEquals(SeismicExportStatus.HeightLimitState.PASS, SeismicExportStatus.heightLimitState(true))
        assertEquals(SeismicExportStatus.HeightLimitState.FAIL, SeismicExportStatus.heightLimitState(false))
        assertEquals(SeismicExportStatus.HeightLimitState.NOT_APPLICABLE, SeismicExportStatus.heightLimitState(null))
    }

    @Test fun aLimitThatDoesNotApplyIsNeitherAPassNorAFailure() {
        // Verdict stays INCOMPLETE: nothing was checked, so nothing can have passed.
        assertEquals(SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(SeismicExportStatus.HeightLimitState.NOT_APPLICABLE))
        assertEquals(SeismicExportStatus.Verdict.FAIL,
            SeismicExportStatus.verdict(SeismicExportStatus.HeightLimitState.FAIL))
        assertEquals(SeismicExportStatus.Verdict.INCOMPLETE,
            SeismicExportStatus.verdict(SeismicExportStatus.HeightLimitState.PASS))
        // The drawing keeps its one flag: only a real failure turns its posture word to REVIEW.
        assertTrue(SeismicExportStatus.drawingIsSafe(SeismicExportStatus.HeightLimitState.NOT_APPLICABLE))
        assertFalse(SeismicExportStatus.drawingIsSafe(SeismicExportStatus.HeightLimitState.FAIL))
        // The report flag is never a pass for a limit that was not compared.
        assertFalse(SeismicExportStatus.reportIsSafe(SeismicExportStatus.HeightLimitState.NOT_APPLICABLE))
        assertTrue(SeismicExportStatus.reportIsSafe(SeismicExportStatus.HeightLimitState.PASS))
    }

    @Test fun sdcA_rowCarriesTheClauseStatement_andNoNumber() {
        val c = SeismicExportStatus.checks(30.0, null, null)
        assertEquals(1, c.size)
        val row = c[0]
        assertTrue("must be a not-assessed row, not a verdict", row.notAssessed)
        assertTrue("the row must name the table", row.reference!!.contains("Table 12-1"))
        assertTrue("no limit may be printed", row.limit.isNaN())
        assertTrue("the reason is the clause statement", row.reason == SeismicExportStatus.SDC_A_NO_HEIGHT_LIMIT)
        assertTrue("the reason names SDC A and Table 12-1",
            row.reason!!.contains("SDC A") && row.reason!!.contains("Table 12-1"))
        // The status column and the reason column, as the PDF prints them.
        val printed = Reporter.SafetyCheck(row.name, row.calculated, row.limit, row.unit, row.passed,
            row.reference, row.notAssessed, reason = row.reason)
        assertEquals("DID NOT RUN", Reporter.safetyStatusLabel(printed))
        assertEquals(SeismicExportStatus.SDC_A_NO_HEIGHT_LIMIT, Reporter.safetyReasonLabel(printed))
        assertEquals("PRELIMINARY", Reporter.statusBannerKind(listOf(printed), isSafe = false, assessmentPending = true))
    }

    @Test fun archivedFlagIsNeverPass_butStatusIsExplicit() {
        val r = ECPSeismic().calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 20.0)
        assertFalse(SeismicExportStatus.archivedIsSafe(r))
        assertTrue(SeismicExportStatus.assessmentPending(r))
        val s = CalculatorEngine.SeismicResult(1.0, 0.0, isSafe = false, code = DesignCode.ECP)
        assertEquals("default status is INCOMPLETE, not a failure", "INCOMPLETE", s.status)
    }

    @Test fun ecpLambdaFallbackIsLabelledUnreduced() {
        val r = ECPSeismic().calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 8.0)
        assertTrue(r.calculationFormula.contains("unreduced fallback"))
        assertTrue(r.governingWarningsEn.orEmpty().any { it.contains("unreduced fallback") })
        val reduced = ECPSeismic(storeys = 3).calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 8.0)
        assertFalse(reduced.calculationFormula.contains("unreduced fallback"))
    }

    @Test fun nonEcpLiveCalculationIsWithheld() {
        val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))
        val input = CalculatorEngine.SeismicInput(0.2, 1.0, "C", 15.0, 5000.0, "Frames", 5.0)
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            try { engine.calculateSeismicLoads(input, code); fail("$code must be withheld") }
            catch (e: UnsupportedOperationException) { }
        }
    }

    private fun r(drift: Double, allow: Double, ok: Boolean) = SeismicBaseShearResult(
        baseShear = 500.0, zoneFactor = 0.15, soilFactor = 1.0, importanceFactor = 1.0, responseModification = 5.0,
        calculationFormula = "V", codeReference = "ref",
        maxStoryDrift = drift, allowableDrift = allow, driftIsSafe = ok
    )

    @Test fun neverComputedDriftIsNotAPass() {
        val x = r(0.0, 0.0, true)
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
            assertTrue(SeismicExportStatus.checks(x).isEmpty())
            assertFalse(SeismicExportStatus.archivedIsSafe(x))
        }
    }

    private fun toReporter(heightOk: Boolean?, limit: Double?) =
        SeismicExportStatus.checks(60.0, limit, heightOk).map {
            Reporter.SafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, it.reference, it.notAssessed, reason = it.reason)
        }

    @Test fun pdfStatus_failedHeight_isFailNotPreliminary() {
        val checks = toReporter(false, 48.8)
        val text = Reporter.statusBannerText(checks, isSafe = false, assessmentPending = true)
        assertTrue(text, text.startsWith("STATUS: FAIL"))
        assertFalse(text.contains("PRELIMINARY"))
    }

    @Test fun pdfStatus_noFailure_isPreliminary_neverSafe() {
        for (ok in listOf<Boolean?>(true, null)) {
            val text = Reporter.statusBannerText(toReporter(ok, 48.8), isSafe = true, assessmentPending = true)
            assertTrue(text, text.startsWith("STATUS: PRELIMINARY"))
        }
    }

    @Test fun pdfStatus_notAssessedRowIsNotAFailure() {
        val na = listOf(Reporter.SafetyCheck("x", 0.0, 0.0, "m", false, null, true))
        assertEquals("PENDING", Reporter.statusBannerKind(na, true, true))
    }

    @Test fun notPermittedSystem_isListedFailWithoutNegativeLimit() {
        // Table 12-1 stores NP as -1.0; the report must not print "Limit -1.00 m".
        val c = SeismicExportStatus.checks(20.0, -1.0, false)
        assertEquals(1, c.size)
        assertEquals(0.0, c[0].limit, 0.0)
        assertTrue(c[0].name.contains("not permitted", ignoreCase = true))
        assertFalse(c[0].passed); assertFalse(c[0].notAssessed)
        assertTrue(c[0].reference!!.contains("Table 12-1"))
    }

    @Test fun heightExceeded_B4_inSdcD_54mOver50m() {
        // Harness case (SBC option): Ss=1.0, S1=0.4, TL=6, site D, risk II, system B4, 18 floors x 3.0 m, W=50000 kN
        // -> Table 12-1 row B4 limit 50 m in SDC D (see SBC301SeismicElf), hn = 54 m: FAIL.
        val c = SeismicExportStatus.checks(54.0, 50.0, false)
        assertEquals(54.0, c[0].calculated, 0.0); assertEquals(50.0, c[0].limit, 0.0)
    }
}
