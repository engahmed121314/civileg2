// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.compositebeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A partially connected composite beam keeps a moment above the steel section's own plastic moment.
 *
 * The moment comes from the plastic stress distribution on the composite section (AISC 360 Section I3.2a, Commentary
 * Eqs C-I3-6 to C-I3-10): the slab carries the connection force C, the steel carries tension below the plastic neutral
 * axis and compression above it, and the two steel forces differ by C. The axis therefore sits where the steel area
 * above it carries (As Fy - C)/2, and as C falls the axis falls and the moment falls to Fy Zx - the steel section
 * alone - never below it.
 *
 * The section, and every number below is worked from these dimensions, none is a table value:
 *   steel 500 deep, 200 flange width, 16 flange, 10.2 web -> A = 11 173.6 mm2, Zx = 2 107 311 mm3, Fy 355 MPa
 *   slab 150 thick, effective width 2500 mm (span/4 of a 10 m span), fc' 30 MPa, SBC: 0.85 fc' = 25.5, phi = 0.90
 *   As Fy = 3966.63 kN,  0.85 fc' Ac = 9562.5 kN,  Cf = 3966.63 kN,  Fy Zx = 748.1 kN.m
 *
 * The ratio-0.4 row by hand:
 *   C = 0.4 x 3966.63 = 1586.65 kN
 *   block depth a = 1586.65 x 1000 / (25.5 x 2500) = 24.89 mm
 *   steel compression = (3966.63 - 1586.65)/2 = 1189.99 kN, so the area above the axis is 1189.99 x 1000/355 = 3352 mm2
 *   the top flange is 200 x 16 = 3200 mm2, so the axis sits 152/10.2 = 14.9 mm into the web, at 30.9 mm from the top
 *   first moment below the axis  200 x 16 x 492 + 10.2 x 453.1 x 257.5 = 2 764 300 mm3
 *   first moment above the axis  200 x 16 x 8 + 10.2 x 14.9 x 23.5    =    29 200 mm3
 *   steel  = 355 x (2 764 300 - 29 200)/1000 = 970 960 kN.mm
 *   slab   = 1586.65 x (150 - 12.45)          = 218 270 kN.mm
 *   Mn = (970 960 + 218 270)/1000 = 1189.2 kN.m
 * The expression this replaced gave 1586.65 x (250 + 150 - 12.45)/1000 = 614.9 kN.m for the same section, below the
 * 748.1 kN.m the bare steel carries with no slab at all.
 */
class CompositeBeamPartialShearMomentTest {

    private fun section(
        ratio: Double = 1.0,
        flangeThicknessMm: Double? = 16.0,
        webThicknessMm: Double? = 10.2
    ) = CompositeBeamInput(
        code = CompositeDesignCode.SBC,
        spanM = 10.0,
        beamSpacingM = 3.0,
        slabThicknessMm = 150.0,
        steelBeamDepthMm = 500.0,
        steelBeamAreaMm2 = 11173.6,
        steelBeamInertiaMm4 = 482_000_000.0,
        steelYieldStrengthMPa = 355.0,
        concreteStrengthMPa = 30.0,
        steelFlangeWidthMm = 200.0,
        liveLoadKPa = 5.0,
        superimposedDeadLoadKPa = 2.0,
        steelSelfWeightKNPerM = 0.0,
        partialShearConnectionRatio = ratio,
        steelFlangeThicknessMm = flangeThicknessMm,
        steelWebThicknessMm = webThicknessMm
    )

    /** Fy Zx for the section in the comment, from its own dimensions. */
    private val steelPlasticMomentKNm =
        355.0 * (200.0 * 16.0 * (500.0 - 16.0) + 10.2 * (500.0 - 32.0) * (500.0 - 32.0) / 4.0) / 1e6

    @Test
    fun noConnectionLeavesTheSteelSectionsOwnPlasticMoment() {
        assertEquals(748.1, steelPlasticMomentKNm, 0.1)
        val moment = CompositeBeamDesign.plasticMomentKNm(section(), 0.0, 16.0, 10.2)
        assertEquals("with no connection the slab carries nothing and the steel alone carries Fy Zx", 748.1, moment, 0.2)
    }

    @Test
    fun theMomentFollowsThePlasticStressDistributionAtEveryRatio() {
        // Hand values from the working in the class comment, and the same shape at the other ratios.
        val expected = listOf(1.0 to 1463.25, 0.9 to 1426.64, 0.8 to 1386.46, 0.6 to 1295.36, 0.4 to 1189.20)
        for ((ratio, moment) in expected) {
            assertEquals(
                "nominal moment at ratio $ratio",
                moment,
                CompositeBeamDesign.design(section(ratio)).nominalFlexuralCapacityKNm,
                0.1
            )
        }
    }

    @Test
    fun everyRatioKeepsTheMomentAboveTheSteelAlone() {
        // The old expression fell with the connection and went below Fy Zx from the first ratio below full composite.
        val full = CompositeBeamDesign.design(section(1.0)).nominalFlexuralCapacityKNm
        val four = CompositeBeamDesign.design(section(0.4)).nominalFlexuralCapacityKNm
        val six = CompositeBeamDesign.design(section(0.6)).nominalFlexuralCapacityKNm
        val eight = CompositeBeamDesign.design(section(0.8)).nominalFlexuralCapacityKNm
        assertTrue("40 per cent connection still carries more than the bare steel", four > steelPlasticMomentKNm)
        assertTrue(four < six)
        assertTrue(six < eight)
        assertTrue(eight < full)
        // 1189.20 - 614.92 = 574.28 kN.m is the gap the old expression opened at the app's own floor of 0.4.
        assertEquals(574.3, four - 614.92, 0.2)
    }

    @Test
    fun aSectionTheCodeAllowsIsNotFailedAtHalfItsCapacity() {
        // Span 10 m, spacing 3 m: D = 24 x 0.15 x 3 + 2 x 3 = 16.8 kN/m, L = 5 x 3 = 15 kN/m,
        // SBC pair 1.4D + 1.7L = 49.02 kN/m, Mu = 49.02 x 100/8 = 612.75 kN.m.
        val result = CompositeBeamDesign.design(section(0.4))
        assertEquals(612.75, result.designMomentKNm, 0.01)
        assertEquals(1070.28, result.flexuralCapacityKNm, 0.2)
        assertEquals(0.5725, result.momentUtilization, 0.002)
        assertTrue("the section passes on the code's moment", result.flexureOk)
        assertFalse(
            "it must not be reported as failing",
            result.warnings.any { it.contains("exceeds capacity") }
        )
    }

    @Test
    fun theDerivationRecoversAFilletFreeSection() {
        // bf 200, tf 16, tw 10, d 500 -> A = 11 080 mm2, I = 460 365 493 mm4, both from the dimensions.
        val tf = 16.0
        val tw = 10.0
        val d = 500.0
        val bf = 200.0
        val area = 2.0 * bf * tf + tw * (d - 2.0 * tf)
        val inertia = (bf * d * d * d - (bf - tw) * (d - 2.0 * tf) * (d - 2.0 * tf) * (d - 2.0 * tf)) / 12.0
        val derived = CompositeBeamDesign.sectionThicknesses(
            section(flangeThicknessMm = null, webThicknessMm = null).copy(
                steelBeamAreaMm2 = area,
                steelBeamInertiaMm4 = inertia
            )
        )
        assertTrue("a fillet-free section must derive", derived != null && derived.derived)
        val fit = derived!!
        assertEquals(tf, fit.flangeMm, 0.05)
        assertEquals(tw, fit.webMm, 0.05)
        assertTrue("the note says the values were derived", fit.note.contains("derived"))
    }

    @Test
    fun theDerivedShapeReproducesTheAreaExactly() {
        val input = section(flangeThicknessMm = null, webThicknessMm = null)
        val derived = CompositeBeamDesign.sectionThicknesses(input)!!
        val area = 2.0 * input.steelFlangeWidthMm * derived.flangeMm +
            derived.webMm * (input.steelBeamDepthMm - 2.0 * derived.flangeMm)
        assertEquals("the web comes from the area, so the area is exact", input.steelBeamAreaMm2, area, 1e-6)
        assertTrue("the note says where the numbers came from", derived.note.contains("inertia"))
    }

    @Test
    fun anEnteredThicknessIsUsedAndSaidSo() {
        val entered = CompositeBeamDesign.sectionThicknesses(section())!!
        assertFalse(entered.derived)
        assertTrue(entered.note.contains("entered"))
        assertEquals(16.0, entered.flangeMm, 1e-9)
        assertEquals(10.2, entered.webMm, 1e-9)
        // And it is the value the moment uses: the fit for these properties gives a different shape, a 17.4 mm flange
        // on a 9.0 mm web, so the two moments are not the same number.
        val fitted = CompositeBeamDesign.sectionThicknesses(section(flangeThicknessMm = null, webThicknessMm = null))!!
        assertTrue("the fit is a different shape", kotlin.math.abs(fitted.flangeMm - 16.0) > 1.0)
        assertTrue(
            "the entered thicknesses must change the moment, or they are not being read",
            kotlin.math.abs(
                CompositeBeamDesign.plasticMomentKNm(section(0.4), 1586.65, entered.flangeMm, entered.webMm) -
                    CompositeBeamDesign.plasticMomentKNm(section(0.4), 1586.65, fitted.flangeMm, fitted.webMm)
            ) > 0.5
        )
    }
}
