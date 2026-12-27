// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

/**
 * Change an input, the number moves.
 *
 * The page's own artifact run changes the dead load from 350 to 450 kN on a device and checks that the result responds.
 * These are the same moves on the calculation, one input at a time, with the number that has to follow it - so a change
 * that stops reaching the engine shows up here and not only in a screenshot.
 */
class ColumnInputChangeTest {

    private fun design(
        width: Double = 400.0,
        pu: Double = 1000.0,
        mx: Double = 0.0,
        inclinationDeg: Double = 0.0,
        circular: Boolean = false,
        code: DesignCode = DesignCode.ECP
    ): CalculatorEngine.ColumnResult = testCalculatorEngine().designColumn(
        width = width, depth = width, pu = pu, mx = mx, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code, isCircular = circular,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
        inclinationDeg = inclinationDeg, autoIncludeSelfWeight = false
    )

    @Test
    fun `a heavier axial load raises the axial capacity ratio`() {
        val light = design(pu = 350.0)
        val heavy = design(pu = 450.0)
        assertEquals("the applied load is the one entered", 350.0, light.appliedAxial, 1e-9)
        assertEquals("and it follows the field", 450.0, heavy.appliedAxial, 1e-9)
        assertTrue(
            "the demand grows and the section did not: ${light.axialCapacity} against ${heavy.axialCapacity}",
            heavy.appliedAxial / heavy.axialCapacity > light.appliedAxial / light.axialCapacity
        )
    }

    @Test
    fun `the design Pu is the entered combination plus the column's own weight`() {
        // What the sheet now prints as Pu. 400 x 400 x 3.0 m is 0.48 m3, at 25 kN/m3 and the ECP dead factor 1.4:
        // 16.8 kN of factored self-weight on top of the 350 kN entered. The sheet printed the 350 and the results printed
        // the 366.8; it prints the 366.8 in both places now.
        val r = testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 350.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )
        assertEquals(16.8, 1.4 * 25.0 * 0.4 * 0.4 * 3.0, 1e-9)
        assertEquals(350.0 + 16.8, r.appliedAxial, 1e-6)
    }

    @Test
    fun `a wider section carries more axial load`() {
        val narrow = design(width = 400.0)
        val wide = design(width = 500.0)
        assertTrue(
            "500 x 500 carries more than 400 x 400: ${narrow.axialCapacity} against ${wide.axialCapacity}",
            wide.axialCapacity > narrow.axialCapacity
        )
        // The volume follows the section: 0.48 m3 against 0.75 m3 on a 3.0 m member.
        assertEquals(0.48, narrow.concreteVolume, 1e-6)
        assertEquals(0.75, wide.concreteVolume, 1e-6)
    }

    @Test
    fun `a moment turns a uniaxial column into one with a moment verdict`() {
        val axial = design()
        val bending = design(mx = 120.0)
        assertTrue(
            "the design moment reaches the review",
            bending.safetyChecks.any { it.name == "Biaxial Moment" && !it.notAssessed }
        )
        // The result carries the DESIGN moment, which is the entered moment or the code's minimum eccentricity
        // whichever is larger: the axial-only design therefore carries a fraction of a kN.m and not a zero.
        assertEquals("the entered moment is the design moment", 120.0, bending.mx, 1e-6)
        assertTrue("no moment entered leaves only the minimum eccentricity: ${axial.mx}", axial.mx < 1.0)
    }

    @Test
    fun `the inclination moves the volume and the formwork together`() {
        val vertical = design(inclinationDeg = 0.0)
        val leaning = design(inclinationDeg = 30.0)
        val memberM = 3000.0 / cos(Math.toRadians(30.0)) / 1000.0
        assertEquals("the member is longer than the storey", 0.4 * 0.4 * memberM, leaning.concreteVolume, 1e-6)
        val verticalFormwork = BoqEstimator.columnRows(vertical, 3.0, "C1").first { it.unit == "m2" }.quantity
        val leaningFormwork = BoqEstimator.columnRows(leaning, 3.0, "C1").first { it.unit == "m2" }.quantity
        assertEquals("the formwork follows the same member", 2 * 0.8 * memberM, leaningFormwork, 1e-6)
        assertTrue("and both are larger than the vertical column's", leaningFormwork > verticalFormwork)
    }

    @Test
    fun `the shape changes the section the design runs on`() {
        val square = design()
        val round = design(circular = true)
        assertEquals("RECTANGULAR", square.columnType)
        assertEquals("CIRCULAR", round.columnType)
        assertTrue("the circle is the smaller section", round.concreteVolume < square.concreteVolume)
    }
}
