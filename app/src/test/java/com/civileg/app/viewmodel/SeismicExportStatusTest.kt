// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
        assertTrue(SeismicExportStatus.checks(30.0, null, null).isEmpty())
        // An SBC design in SDC A is the third state: a not-assessed row that states the clause, never a verdict word.
        val sdcA = SeismicExportStatus.checks(30.0, null, null, sbcDesign = true)
        assertEquals(1, sdcA.size)
        assertTrue("must not read as a failure", sdcA[0].notAssessed)
        assertFalse(sdcA[0].passed)
        assertTrue("the clause statement is on the row", sdcA[0].name.contains("Structural height limit"))
        val reason = sdcA[0].reason
        assertTrue("the row carries its reason", reason != null && reason.contains("SDC B to F"))
        assertTrue("and names the section SDC A falls under", reason!!.contains("11.7.1"))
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

    @Test fun savedStoryDrift_ecpKeepsItsLegacyZero_everyOtherCodeKeepsTheResultsOwnValue() {
        val withDrift = r(12.5, 20.0, true)
        assertEquals("ECP lane stored 0.0 before the comparison existed", 0.0, SeismicExportStatus.archivedStoryDrift(withDrift, DesignCode.ECP), 0.0)
        assertEquals(12.5, SeismicExportStatus.archivedStoryDrift(withDrift, DesignCode.ACI), 0.0)
        assertEquals(12.5, SeismicExportStatus.archivedStoryDrift(withDrift, DesignCode.SBC), 0.0)
        val none = r(0.0, 0.0, false)
        for (code in DesignCode.values()) {
            assertEquals("a result with no drift stores 0.0 under $code, as before", 0.0, SeismicExportStatus.archivedStoryDrift(none, code), 0.0)
        }
    }

    @Test fun savedStoryDrift_realEcpAssessmentDoesNotLeakIntoTheColumn() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0)
        val res = engine.assessStoreyDrift(raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 },
            com.civileg.app.domain.calculations.ecp.ECPStoreyDrift.NonStructuralElements.BRITTLE_MASONRY)
        assertTrue("the engine now reports a drift", res.maxStoryDrift > 0.0)
        assertEquals(0.0, SeismicExportStatus.archivedStoryDrift(res, DesignCode.ECP), 0.0)
    }

    @Test fun printedCodeNameCarriesNoEditionYear() {
        for (code in DesignCode.values()) {
            val name = SeismicExportStatus.codeName(code)
            assertFalse("$code: $name", Regex("(19|20)\\d\\d").containsMatchIn(name))
        }
        assertEquals("ECP 201", SeismicExportStatus.codeName(DesignCode.ECP))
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
            Reporter.SafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, it.reference, it.notAssessed)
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
