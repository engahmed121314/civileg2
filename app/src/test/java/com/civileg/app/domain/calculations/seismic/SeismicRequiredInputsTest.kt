// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.seismic

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeismicRequiredInputsTest {

    private val nothingEntered = SeismicRequiredInputs.ecpMissing(
        zone = null,
        soil = null,
        ct = null,
        numFloors = "",
        avgFloorHeight = "",
        totalWeight = "",
        importanceFactor = "",
        responseModificationFactor = ""
    )

    @Test
    fun `a fresh ECP page refuses every input that decides the base shear, in page order`() {
        assertEquals(
            listOf(
                SeismicRequiredInputs.ZONE,
                SeismicRequiredInputs.SOIL,
                SeismicRequiredInputs.CT,
                SeismicRequiredInputs.NUM_FLOORS,
                SeismicRequiredInputs.AVG_FLOOR_HEIGHT,
                SeismicRequiredInputs.TOTAL_WEIGHT,
                SeismicRequiredInputs.IMPORTANCE_FACTOR,
                SeismicRequiredInputs.RESPONSE_MODIFICATION
            ),
            nothingEntered
        )
    }

    @Test
    fun `each entered input removes its own refusal and no other`() {
        assertEquals(
            nothingEntered - SeismicRequiredInputs.ZONE,
            SeismicRequiredInputs.ecpMissing(SeismicZone.ZONE_5B, null, null, "", "", "", "", "")
        )
        assertEquals(
            nothingEntered - SeismicRequiredInputs.CT,
            SeismicRequiredInputs.ecpMissing(null, null, 0.050, "", "", "", "", "")
        )
        assertEquals(
            nothingEntered - SeismicRequiredInputs.TOTAL_WEIGHT,
            SeismicRequiredInputs.ecpMissing(null, null, null, "", "", "8000", "", "")
        )
        assertEquals(
            nothingEntered - SeismicRequiredInputs.RESPONSE_MODIFICATION,
            SeismicRequiredInputs.ecpMissing(null, null, null, "", "", "", "", "3.0")
        )
    }

    @Test
    fun `whitespace is not an entry`() {
        assertEquals(
            nothingEntered - SeismicRequiredInputs.ZONE - SeismicRequiredInputs.SOIL,
            SeismicRequiredInputs.ecpMissing(SeismicZone.ZONE_2, SoilType.B, null, "   ", "\t", " ", "", "")
        )
    }

    @Test
    fun `a complete ECP set is accepted`() {
        assertTrue(
            SeismicRequiredInputs.ecpMissing(SeismicZone.ZONE_3, SoilType.C, 0.075, "5", "3.0", "5000", "1.0", "5.0")
                .isEmpty()
        )
    }

    @Test
    fun `the SBC page refuses its building data until it is entered`() {
        assertEquals(
            listOf(
                SeismicRequiredInputs.NUM_FLOORS,
                SeismicRequiredInputs.AVG_FLOOR_HEIGHT,
                SeismicRequiredInputs.TOTAL_WEIGHT,
                SeismicRequiredInputs.SYSTEM
            ),
            SeismicRequiredInputs.sbcMissing("", "", "", null)
        )
        assertTrue(SeismicRequiredInputs.sbcMissing("4", "3.2", "9000", "C4").isEmpty())
    }

    @Test
    fun `the SBC page refuses the structural system until the engineer chooses it`() {
        // The row of Table 12-1 that supplies R. The page used to open on C4 (R = 6.5, the second-highest of the
        // fourteen rows), so an untouched page computed almost the smallest base shear it can for a system nobody
        // stated. Blank and null are the same refusal, and neither falls back to a row of the table.
        assertEquals(
            listOf(SeismicRequiredInputs.SYSTEM),
            SeismicRequiredInputs.sbcMissing("4", "3.2", "9000", null)
        )
        assertEquals(
            listOf(SeismicRequiredInputs.SYSTEM),
            SeismicRequiredInputs.sbcMissing("4", "3.2", "9000", "   ")
        )
        assertTrue(SeismicRequiredInputs.sbcMissing("4", "3.2", "9000", "C6").isEmpty())
    }

    @Test
    fun `every refusal names the input the user has to enter`() {
        val messages = listOf(
            SeismicRequiredInputs.ZONE,
            SeismicRequiredInputs.SOIL,
            SeismicRequiredInputs.CT,
            SeismicRequiredInputs.NUM_FLOORS,
            SeismicRequiredInputs.AVG_FLOOR_HEIGHT,
            SeismicRequiredInputs.TOTAL_WEIGHT,
            SeismicRequiredInputs.IMPORTANCE_FACTOR,
            SeismicRequiredInputs.RESPONSE_MODIFICATION,
            SeismicRequiredInputs.RISK_CATEGORY,
            SeismicRequiredInputs.SYSTEM
        )
        assertEquals("each refusal is its own sentence", messages.size, messages.toSet().size)
        messages.forEach { assertTrue("blank refusal", it.isNotBlank()) }
    }
}
