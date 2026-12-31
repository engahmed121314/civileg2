package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the ECP wind page holds before any screen exists: nothing defaulted, two heights as two fields, the
 * structural inputs asked for only when Annex 7-A needs them, and the 30/H estimate of item A-2b refused where the
 * code allows it only in preliminary calculations for ordinary buildings.
 */
class EcpWindPageTest {

    private fun full() = EcpWindPage.Inputs(
        location = EcpWindTable71.byName("Cairo"),
        topography = EcpWindPressure.Topography.FLAT,
        exposure = EcpWindPressure.Exposure.OPEN,
        externalHeightText = "10",
        internalHeightText = "10",
        openings = EcpWindPressure.Openings.MOST_WINDWARD,
        buildingHeightText = "40",
        leastPlanDimensionText = "10"
    )

    @Test
    fun `anEmptyPageAsksForEveryInputAndCalculatesNothing`() {
        val s = EcpWindPage.evaluate(EcpWindPage.Inputs())
        assertNull(s.result)
        assertFalse(s.ready)
        val all = s.missingEn.joinToString(" | ")
        assertTrue(all.contains("basic wind speed"))
        assertTrue(all.contains("Table 7-2"))
        assertTrue(all.contains("exposure area"))
        assertTrue(all.contains("7-5-4"))
        assertTrue(all.contains("7-5-5"))
        assertTrue(all.contains("Table 7-4"))
        assertTrue(all.contains("building height"))
        assertTrue(all.contains("least plan dimension"))
        assertEquals("every missing field is named in both languages", s.missingEn.size, s.missingAr.size)
    }

    @Test
    fun `aBuildingUnder60mIsNotAskedForDampingOrFrequency`() {
        val s = EcpWindPage.evaluate(full())
        assertTrue(s.missingEn.isEmpty())
        assertNotNull(s.result)
        assertFalse("Annex 7-A does not need them under 60 m", s.needsStructuralInputs)
        assertEquals(1.0, s.result!!.structuralFactor.cs, 1e-9)
        assertEquals(EcpWindPressure.CsBasis.UNDER_60_M, s.result!!.structuralFactor.basis)
    }

    @Test
    fun `aBuildingOutsideA2IsAskedForTheStructuralTerms`() {
        val tall = full().copy(buildingHeightText = "80")
        assertTrue(EcpWindPage.needsStructuralInputs(tall))
        val s = EcpWindPage.evaluate(tall)
        assertNull("no result until the terms are given", s.result)
        val all = s.missingEn.joinToString(" | ")
        assertTrue(all.contains("damping ratio"))
        assertTrue(all.contains("natural frequency"))
        assertTrue(all.contains("Figure A-7 (Annex 7-A)"))
    }

    @Test
    fun `theSecondHeightIsItsOwnFieldAndItsAbsenceIsNamed`() {
        val s = EcpWindPage.evaluate(full().copy(internalHeightText = ""))
        assertNull(s.result)
        assertTrue(s.missingEn.any { it.contains("7-5-5") })
        assertFalse("the external height alone is not enough", s.missingEn.isEmpty())
    }

    @Test
    fun `theThirtyOverHEstimateIsRefusedBecauseItemA2bAllowsItOnlyInPreliminaryWork`() {
        val tall = full().copy(
            buildingHeightText = "80",
            dampingText = "0.02",
            naturalFrequencyEstimated = true,
            zrText = "48"
        )
        val s = EcpWindPage.evaluate(tall)
        assertNull("30/H is an estimate for preliminary work, not a design frequency", s.result)
        assertTrue(
            "the refusal names the item and its condition",
            s.missingEn.any { it.contains("A-2b") && it.contains("30/H") && it.contains("preliminary") }
        )
        assertTrue("and in Arabic", s.missingAr.any { it.contains("أ-2ب") && it.contains("30/H") })
        assertEquals("every missing field is named in both languages", s.missingEn.size, s.missingAr.size)
    }

    @Test
    fun `theSameBuildingWithAFrequencyFromAnalysisIsCalculatedAndNoEstimateLineAppears`() {
        val typed = full().copy(
            buildingHeightText = "80",
            dampingText = "0.02",
            naturalFrequencyText = "1.2",
            zrText = "48"
        )
        val s = EcpWindPage.evaluate(typed)
        assertNotNull(s.result)
        assertFalse(s.naturalFrequencyWasEstimated)
        assertEquals(EcpWindPressure.CsBasis.EQUATION_A_1, s.result!!.structuralFactor.basis)
        assertTrue("no 30/H line may reach a design result", s.basisEn.none { it.contains("30/H") })
        // The hand numbers for this building: V = 33 m/s (Table 7-1, Cairo), C_t = 1.00 (Table 7-2, flat),
        // k = 1.60 at zr = 48 m (Table 7-3, open exposure, 30-50 m band), beta = 0.02, n1 = 1.2 Hz, H = 80 m,
        // b = 10 m, z0 = 0.05 m. Eq A-1 to A-5 give I_zr = 0.14563, L_t = 142.79 m, B^2 = 0.59776,
        // Vm(zr) = 0.67 x 33 x sqrt(1.60) = 27.967 m/s, f_L = 6.1268, S_L = 0.041228, R_h = 0.061326,
        // R_b = 0.380781, R^2 = 0.037807, nu = 0.29268, g = 3.8918, so C_s = 0.9427 before A-1's floor.
        // The floor of item A-1 raises it to 1.00, and q = 0.5 x 10^-3 x 1.25 x 33^2 x 1.00 x 1.00 = 0.680625.
        assertEquals("C_s is the 1.00 floor of item A-1 on this building", 1.0, s.result!!.structuralFactor.cs, 1e-12)
        assertEquals("q = 0.5e-3 rho V^2 C_t C_s", 0.680625, s.result!!.qKnM2, 1e-9)
    }

    @Test
    fun `aHeightOutsideTable73IsRefusedWithItsReason`() {
        val s = EcpWindPage.evaluate(full().copy(externalHeightText = "300"))
        assertNull(s.result)
        assertTrue(s.missingEn.any { it.contains("Table 7-3") })
        assertTrue(s.missingAr.any { it.contains("7-3") })
    }

    @Test
    fun `thePageCarriesTheSheetBasisBlockWhenItHasAResult`() {
        val s = EcpWindPage.evaluate(full())
        assertTrue(s.ready)
        assertTrue(s.basisEn.first().startsWith("ECP 201 - wind pressure"))
        assertEquals(s.basisEn.size, s.basisAr.size)
    }

    @Test
    fun `theTableRowReachesTheEngineAsTheSameNumberTypedBefore`() {
        val fromTable = EcpWindPage.evaluate(full())
        val typed = EcpWindPage.evaluate(
            full().copy(location = null, locationNotInTable = true, basicWindSpeedText = "33")
        )
        assertNotNull(fromTable.result)
        assertNotNull(typed.result)
        assertEquals(EcpWindPage.SpeedRoute.TABLE_7_1, fromTable.speedRoute)
        assertEquals(EcpWindPage.SpeedRoute.TYPED_NOT_IN_TABLE, typed.speedRoute)
        assertEquals(
            "Cairo's Table 7-1 value of 33 and a typed 33 are the same calculation: the route changed, the arithmetic did not",
            typed.result!!.qKnM2, fromTable.result!!.qKnM2, 1e-12
        )
        assertTrue(fromTable.basisEn.any { it.contains("Table 7-1") && it.contains("Cairo") })
        assertTrue(fromTable.basisAr.any { it.contains("7-1") && it.contains("القاهرة") })
    }

    @Test
    fun `theSheetCarriesTheRouteSentenceThePagePrints`() {
        // The sheet is the thing that leaves the app, so it has to carry the route in the page's own words: a sheet
        // that prints V with no provenance is the same defect as the caption that promised 7-4-2 and did not do it.
        val s = EcpWindPage.evaluate(full())
        val r = requireNotNull(s.result) { "the Cairo row must produce a result" }
        assertTrue("the page has no route sentence to carry", s.speedBasisEn.isNotEmpty())
        val sheet = EcpWindSheet.summaryLines(r, s.speedBasisEn)
        assertTrue(
            "the exported sheet lost the route sentence: $sheet",
            s.speedBasisEn.all { line -> sheet.contains(line) }
        )
        // The Arabic line stays on the page: the sheet's glyph map is WinAnsi, so an Arabic line would be replaced
        // whole by the withheld marker rather than printed.
        assertTrue("the Arabic route sentence is the page's", s.speedBasisAr.isNotEmpty())
        assertFalse("an Arabic line reached the sheet and would print as a withheld marker",
            EcpWindSheet.summaryLines(r, s.speedBasisEn).any { line -> s.speedBasisAr.contains(line) })
    }

    @Test
    fun `noLocationAndNoStatementAsksForOneRatherThanGuessing`() {
        val s = EcpWindPage.evaluate(full().copy(location = null))
        assertNull(s.result)
        assertNull(s.speedRoute)
        assertTrue(s.missingEn.any { it.contains("choose the location from ECP 201 Table 7-1") })
        assertTrue(s.missingAr.any { it.contains("جدول 7-1") })
    }

    @Test
    fun `aSiteNotInTheTableTakesTheTypedNumberAndTheBasisSaysItIsTheEngineers`() {
        val typed = full().copy(location = null, locationNotInTable = true, basicWindSpeedText = "27")
        val s = EcpWindPage.evaluate(typed)
        assertNotNull(s.result)
        assertEquals(EcpWindPage.SpeedRoute.TYPED_NOT_IN_TABLE, s.speedRoute)
        assertTrue(s.basisEn.any { it.contains("entered for a site") && it.contains("not the table's") })
        assertTrue(s.basisEn.any { it.contains("7-4-2") && it.contains("does not apply") })
        assertTrue(s.basisAr.any { it.contains("7-4-2") })
    }

    @Test
    fun `theStatementWithoutANumberIsNotASpeed`() {
        val s = EcpWindPage.evaluate(full().copy(location = null, locationNotInTable = true, basicWindSpeedText = ""))
        assertNull(s.result)
        assertTrue(s.missingEn.any { it.contains("does not name") })
        assertTrue(s.missingAr.any { it.contains("غير المذكور") })
    }

    @Test
    fun `aSelectedRowWinsOverATypedNumberAndTheBasisSaysTheTypedOneWasNotUsed`() {
        val s = EcpWindPage.evaluate(full().copy(basicWindSpeedText = "50"))
        assertNotNull(s.result)
        assertEquals(EcpWindPage.SpeedRoute.TABLE_7_1, s.speedRoute)
        assertTrue(s.basisEn.any { it.contains("also typed and is not") })
        assertTrue(s.basisAr.any { it.contains("لم تُستخدم") })
    }
}
