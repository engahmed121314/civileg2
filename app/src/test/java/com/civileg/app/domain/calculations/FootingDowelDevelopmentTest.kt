// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingDowelDevelopment
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dowel length is a bar in compression, and the number must be the compression bond length.
 *
 * Hand check, fcu 25 MPa, fy 360 MPa, 16 mm ribbed dowel:
 *   fbu = 0.30 * sqrt(25 / 1.5) = 1.2247 MPa
 *   Ld,formula = beta * (fy / gammaS) / (4 * fbu) * phi = 0.45 * (360 / 1.15) / (4 * 1.2247) * 16 = 460.1 mm
 *   item (c) minimum for a ribbed bar = max(40 phi, 300) = 640 mm
 * so the minimum governs and the answer is 640 mm. The tension reading of the same bar would give
 * 0.75 * 313.04 / 4.8989 * 16 = 766.7 mm and a different answer, which is why the test pins the coefficient.
 */
class FootingDowelDevelopmentTest {

    @Test
    fun ecpDowelTakesTheCompressionCoefficientAndTheMinimumGoverns() {
        val r = FootingDowelDevelopment.forDowel(
            code = DesignCode.ECP, fcuMpa = 25.0, fyMpa = 360.0, dowelDiaMm = 16.0
        )
        assertNotNull(r)
        assertEquals(640.0, r!!.lengthMm, 0.5)
        assertTrue("clause must name the equation the number came from", r.clause.contains("4-66"))
    }

    @Test
    fun aTwentyMillimetreDowelAtFcuFortyStillTakesTheFortyPhiMinimum() {
        // fbu = 0.30 * sqrt(40 / 1.5) = 1.5492 MPa; 0.45 * (420 / 1.15) / (4 * 1.5492) * 20 = 530.4 mm,
        // and the minimum max(40 phi, 300) = 800 mm governs.
        val r = FootingDowelDevelopment.forDowel(DesignCode.ECP, 40.0, 420.0, 20.0)!!
        assertEquals(800.0, r.lengthMm, 0.5)
    }

    @Test
    fun codesWithNoCompressionEquationPrintNothingRatherThanTheTensionValue() {
        assertNull(FootingDowelDevelopment.forDowel(DesignCode.ACI, 30.0, 420.0, 16.0))
        assertNull(FootingDowelDevelopment.forDowel(DesignCode.SBC, 30.0, 420.0, 16.0))
    }

    @Test
    fun anUndefinedDowelHasNoLength() {
        assertNull(FootingDowelDevelopment.forDowel(DesignCode.ECP, 25.0, 360.0, 0.0))
    }
}
