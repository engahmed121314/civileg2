// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP steel page's labels carry a basis, and the numbers behind them are hand-derivable.
 *
 * Hand case, IPE 300, St 37 (ECP 205 LRFD Table 1.1: Fy = 2.40 t/cm2 for t <= 40 mm, x 98.0665 = 235.36 MPa; E = 2100 t/cm2 = 205,939 MPa, the value ECP 205 LRFD 1.3.2 prints; this is the code's number, not 200000), section values as the other steel tests use them:
 *   Zx = 628000 mm3, Ix = 8.356e7 mm4, h = 300 mm, tw = 7.1 mm, tf = 10.7 mm.
 *
 * 1. Shear (ECP 205 5.2.2): hw = 300 - 2 x 10.7 = 278.6 mm, Aw = 278.6 x 7.1 = 1978.06 mm2, h/tw = 39.24.
 *    112/sqrt(2.40) = 72.30 > 39.24, so Vn = 0.6 x Fyw x Aw = 0.6 x 2.40 x 19.7806 = 28.484 t.
 *    phiVn = 0.85 x 28.484 x 9.80665 = 237.43 kN.
 *    Vu = 200 -> 200 / 237.43 = 0.8423. Vu = 300 -> 1.2635.
 *
 * 2. Moment: compact flange and compact web, so Mn = Fy Zx = 235.36 x 628000 / 1e6 = 147.81 kN.m;
 *    phiMn = 0.85 x 147.81 = 125.63 kN.m. Mu = 50 -> 0.3980; 80 -> 0.6368; 140 -> 1.1143.
 *
 * 3. Deflection (live load only): delta = 5 w L^4 / (384 E I), w = 10 kN/m, L = 6 m,
 *    I = 8.356e7 mm4 = 8.356e-5 m4, E = 2.05939e8 kN/m2.
 *    delta = 5 x 10 x 1296 / (384 x 2.05939e8 x 8.356e-5) = 64800 / 6607984 = 0.0098063 m = 9.8063 mm.
 *    The default allowance is the app's L/360 = 6000 / 360 = 16.667 mm, so the ratio is 0.5884.
 *    An explicit allowance of 10 mm gives 9.8063 / 10 = 0.9806, which pins delta without the default.
 *    With E = 200000 this beam read 10.0975 mm, 1.0098, Exceeds limit; with the code's E it is 0.9806, Within limit.
 *    Precision: delta is hand-computed to 5 significant figures, so the ratios carry a relative 1e-4.
 */
class SteelDesignLabelBasisTest {
    private val engine = SteelDesignEngine()

    private val ipe300 = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )

    @Test
    fun `shear ratio and label follow the hand capacity`() {
        val passing = engine.checkBeamShear(200.0, ipe300, SteelGrade.ST37)
        assertEquals(0.8423, passing.utilizationRatio, 0.0005)
        assertEquals("Within limit", passing.classification)
        assertTrue(passing.isSafe)

        val failing = engine.checkBeamShear(300.0, ipe300, SteelGrade.ST37)
        assertEquals(1.2635, failing.utilizationRatio, 0.0005)
        assertEquals("Exceeds limit", failing.classification)
        assertFalse(failing.isSafe)
    }

    @Test
    fun `moment bands are stated as utilisation bands, not judgements`() {
        val low = engine.checkBeamMoment(50.0, ipe300, SteelGrade.ST37)
        assertEquals(0.3980, low.utilizationRatio, 0.0005)
        assertEquals("Utilisation under 0.50", low.classification)

        val mid = engine.checkBeamMoment(80.0, ipe300, SteelGrade.ST37)
        assertEquals(0.6368, mid.utilizationRatio, 0.0005)
        assertEquals("Utilisation 0.50 to 0.85", mid.classification)

        val over = engine.checkBeamMoment(140.0, ipe300, SteelGrade.ST37)
        assertEquals(1.1143, over.utilizationRatio, 0.0005)
        assertEquals("Unsafe", over.classification)
        assertFalse(over.isSafe)
    }

    @Test
    fun `deflection allowance is labelled as the app default and the ratio follows the hand value`() {
        val onDefault = engine.checkBeamDeflection(10.0, 6000.0, ipe300)
        assertEquals(0.5884, onDefault.utilizationRatio, 0.5884 * 1e-3)
        assertEquals("Within limit", onDefault.classification)
        assertTrue(onDefault.isSafe)
        assertTrue(
            "the default allowance must name its basis where the number is shown",
            onDefault.details.contains("L/360 app default, not a code value")
        )
    }

    @Test
    fun `an explicit allowance pins the computed deflection`() {
        val strict = engine.checkBeamDeflection(10.0, 6000.0, ipe300, maxDeflection = 10.0)
        // IPE 300, 6 m simply supported, 10 kN/m live load, allowance 10 mm: 9.8063 / 10. With E = 200000 this case read 1.0098 and failed.
        assertEquals(0.9806, strict.utilizationRatio, 0.9806 * 1e-3)
        assertEquals("Within limit", strict.classification)
        assertTrue(strict.isSafe)
    }

    @Test
    fun `a doubled live load doubles the deflection ratio`() {
        val doubled = engine.checkBeamDeflection(20.0, 6000.0, ipe300)
        assertEquals(1.1768, doubled.utilizationRatio, 1.1768 * 1e-3)
        assertEquals("Exceeds limit", doubled.classification)
    }

    @Test
    fun `no steel label calls a member economic or adequate`() {
        val labels = listOf(
            engine.checkBeamShear(200.0, ipe300, SteelGrade.ST37).classification,
            engine.checkBeamMoment(80.0, ipe300, SteelGrade.ST37).classification,
            engine.checkBeamDeflection(10.0, 6000.0, ipe300).classification
        )
        labels.forEach { label ->
            assertFalse(label, label.contains("Economic", ignoreCase = true))
            assertFalse(label, label.contains("Adequate", ignoreCase = true))
            assertFalse(label, label.contains("Optimized", ignoreCase = true))
        }
    }
}
