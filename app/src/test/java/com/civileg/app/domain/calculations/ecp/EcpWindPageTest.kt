// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the ECP wind page holds before any screen exists: nothing defaulted, two heights as two fields, the
 * structural inputs asked for only when Annex 7-A needs them, and the print's 30/H estimate named as an estimate.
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
    fun `thePrintEstimateOfN1IsNamedAsAnEstimateWhenItIsUsed`() {
        val tall = full().copy(
            buildingHeightText = "80",
            dampingText = "0.02",
            naturalFrequencyEstimated = true,
            zrText = "48"
        )
        val s = EcpWindPage.evaluate(tall)
        assertNotNull(s.result)
        assertTrue(s.naturalFrequencyWasEstimated)
        assertEquals(EcpWindPressure.CsBasis.EQUATION_A_1, s.result!!.structuralFactor.basis)
        assertTrue("the estimate must be stated where the number is read",
            s.basisEn.any { it.contains("estimated") && it.contains("30/H") })
        assertTrue("and in Arabic too", s.basisAr.any { it.contains("تقديراً") })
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
