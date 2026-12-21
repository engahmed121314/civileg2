package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the ECP wind page holds before any screen exists: nothing defaulted, two heights as two fields, the
 * structural inputs asked for only when Annex 7-1 needs them, and the print's 30/H estimate named as an estimate.
 */
class EcpWindPageTest {

    private fun full() = EcpWindPage.Inputs(
        basicWindSpeedText = "33",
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
        assertTrue(all.contains("Table 2-7"))
        assertTrue(all.contains("exposure area"))
        assertTrue(all.contains("7-5-4"))
        assertTrue(all.contains("7-5-5"))
        assertTrue(all.contains("Table 4-7"))
        assertTrue(all.contains("building height"))
        assertTrue(all.contains("least plan dimension"))
        assertEquals("every missing field is named in both languages", s.missingEn.size, s.missingAr.size)
    }

    @Test
    fun `aBuildingUnder60mIsNotAskedForDampingOrFrequency`() {
        val s = EcpWindPage.evaluate(full())
        assertTrue(s.missingEn.isEmpty())
        assertNotNull(s.result)
        assertFalse("Annex 7-1 does not need them under 60 m", s.needsStructuralInputs)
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
        assertTrue(s.missingEn.any { it.contains("Table 3-7") })
        assertTrue(s.missingAr.any { it.contains("7-3") })
    }

    @Test
    fun `thePageCarriesTheSheetBasisBlockWhenItHasAResult`() {
        val s = EcpWindPage.evaluate(full())
        assertTrue(s.ready)
        assertTrue(s.basisEn.first().startsWith("ECP 201 - wind pressure"))
        assertEquals(s.basisEn.size, s.basisAr.size)
    }
}
