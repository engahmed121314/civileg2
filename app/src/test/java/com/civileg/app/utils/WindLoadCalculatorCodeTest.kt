package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which code's wind lane the calculator runs, and what it says when it has none.
 *
 * The page used to take no code at all and printed SBC 301 numbers whatever the app's code setting was, so an
 * ECP user's sheet carried American pressures with nothing on it saying so.
 */
class WindLoadCalculatorCodeTest {

    private fun input() = WindLoadInput(
        basicWindSpeed = 45.0,
        terrainCategory = TerrainCategory.SUBURBAN,
        buildingHeight = 20.0,
        buildingWidth = 15.0,
        buildingDepth = 10.0,
        roofType = RoofType.FLAT,
        roofSlope = 0.0,
        topographyFactor = 1.0,
        numberOfFloors = 5,
        openingsInWindward = false,
        isFlexibleStructure = false,
        naturalFrequency = 0.0,
        dampingRatio = 0.0
    )

    /**
     * Under ECP the calculator stops before any number exists: one line saying the page does not implement the ECP
     * 201-2012 wind procedure. It must not return a result, because a result is a set of American pressures.
     */
    @Test
    fun ecpRefusesInsteadOfReturningSbcNumbers() {
        var thrown: IllegalArgumentException? = null
        try {
            WindLoadCalculator().calculate(input(), DesignCode.ECP)
        } catch (e: IllegalArgumentException) {
            thrown = e
        }
        val message = thrown?.message
        assertTrue("ECP must refuse", message != null)
        assertTrue("the refusal names ECP 201", message!!.contains("ECP 201"))
        assertTrue("the refusal names the procedure the page does apply",
            message.contains("SBC 301"))
        // One line, no numbers: no pressure, speed or coefficient may appear in the refusal.
        assertTrue("the refusal carries no unit", !message.contains("kN") && !message.contains("m/s"))
        assertTrue("the refusal is one line", !message.contains("\n"))
    }

    @Test
    fun sbcRunsTheSbcLaneAndLabelsItSbc() {
        val result = WindLoadCalculator().calculate(input(), DesignCode.SBC)
        assertEquals("SBC 301", result.codeBasis)
        assertTrue(result.totalBaseShear > 0.0)
        assertTrue(result.exposureLabel.contains("SBC 301"))
        assertTrue(result.kzBasis.contains("SBC 301 Table 26-2"))
        assertTrue(result.cpBasis.contains("SBC 301"))
    }

    /**
     * The ACI setting runs the ASCE 7 lane: ACI 318 has no wind chapter, and the same MWFRS procedure with the
     * same table and figure numbers is ASCE 7. Every basis line then names ASCE, not SBC, so the sheet cannot be
     * read as a Saudi code result.
     */
    @Test
    fun aciRunsTheAsceLaneAndLabelsItAsce() {
        val result = WindLoadCalculator().calculate(input(), DesignCode.ACI)
        assertEquals("ASCE 7", result.codeBasis)
        assertTrue(result.totalBaseShear > 0.0)
        assertTrue(result.exposureLabel.contains("ASCE 7"))
        assertTrue(result.kzBasis.contains("ASCE 7 Table 26-2"))
        assertTrue(result.cpBasis.contains("ASCE 7"))
        assertTrue(result.roofCpBasis.contains("ASCE 7 Figure 27-2"))
        assertTrue(result.gustFactorBasis.contains("ASCE 7"))
    }

    /** The two American lanes are the same procedure, so the same input gives the same numbers. */
    @Test
    fun sbcAndAciProduceTheSamePressuresUnderDifferentLabels() {
        val sbc = WindLoadCalculator().calculate(input(), DesignCode.SBC)
        val aci = WindLoadCalculator().calculate(input(), DesignCode.ACI)
        assertEquals(sbc.totalBaseShear, aci.totalBaseShear, 1e-9)
        assertEquals(sbc.designWindPressure, aci.designWindPressure, 1e-9)
        assertEquals(sbc.overturningMoment, aci.overturningMoment, 1e-9)
    }
}
