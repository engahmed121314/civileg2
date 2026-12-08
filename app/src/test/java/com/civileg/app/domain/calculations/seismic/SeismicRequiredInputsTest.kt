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
                SeismicRequiredInputs.TOTAL_WEIGHT
            ),
            SeismicRequiredInputs.sbcMissing("", "", "")
        )
        assertTrue(SeismicRequiredInputs.sbcMissing("4", "3.2", "9000").isEmpty())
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
            SeismicRequiredInputs.RISK_CATEGORY
        )
        assertEquals("each refusal is its own sentence", messages.size, messages.toSet().size)
        messages.forEach { assertTrue("blank refusal", it.isNotBlank()) }
    }
}
