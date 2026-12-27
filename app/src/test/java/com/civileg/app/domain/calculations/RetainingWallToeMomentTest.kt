// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The toe's cantilever moment, and the peak bearing pressure it is computed from.
 *
 * The engines computed `maxBP*toe^2/2 - minBP*toe^2/6`. Two things were wrong with it. The trapezoid's small-
 * pressure term is added, not subtracted: integrating a linear pressure over the cantilever gives
 * `maxBP*toe^2/3 + minBP*toe^2/6`. Under uniform pressure, which is what a toe under a concentric wall is closest
 * to, the old form gave `q*toe^2/3` against a true `q*toe^2/2` - a third of the moment missing.
 *
 * Separately, past e = B/6 the peak was still computed with the linear expression while the small side was clamped
 * to zero, so the peak itself was understated - by a quarter at e = B/3.
 */
class RetainingWallToeMomentTest {

    // ── the two forms, each pinned against resultant x centroid computed independently ──
    //
    // A linear pressure from minBP at the stem face to maxBP at the toe edge over L:
    //   R = (maxBP + minBP)/2 * L, and the centroid measured from the face is
    //     L*(2*maxBP + minBP) / (3*(maxBP + minBP))   when the peak is at the toe edge,
    //     L*(maxBP + 2*minBP) / (3*(maxBP + minBP))   when the peak is at the stem face.
    // The moment about the face is R times that centroid.

    @Test
    fun peakAtTheToeEdge_isResultantTimesCentroid() {
        // max 200 at the toe edge, min 50 at the face, L 0.6: R = (200+50)/2*0.6 = 75 kN/m, and the centroid
        // measured from the face is 0.6*(2*200 + 50)/(3*(200 + 50)) = 0.36 m, so M = 75*0.36 = 27.0 kN.m/m.
        assertEquals(27.0, RetainingWallDesign.toeCantileverMoment(200.0, 50.0, 0.6, true), 1e-9)
    }

    @Test
    fun peakAtTheStemFace_isResultantTimesCentroid() {
        // the same distribution the other way round: centroid = 0.6*(200 + 2*50)/(3*(200 + 50)) = 0.24 m,
        // so M = 75*0.24 = 18.0 kN.m/m.
        assertEquals(18.0, RetainingWallDesign.toeCantileverMoment(200.0, 50.0, 0.6, false), 1e-9)
    }

    @Test
    fun triangularPressure_isMaxL2over6AtTheFaceAndMaxL2over3AtTheEdge() {
        // min 0, max 200, L 0.6: R = 60
        //   peak at the face -> centroid L/3 = 0.2 -> 12.0 = max*L^2/6
        //   peak at the edge -> centroid 2L/3 = 0.4 -> 24.0 = max*L^2/3
        assertEquals(12.0, RetainingWallDesign.toeCantileverMoment(200.0, 0.0, 0.6, false), 1e-9)
        assertEquals(24.0, RetainingWallDesign.toeCantileverMoment(200.0, 0.0, 0.6, true), 1e-9)
        // The expression this replaced gave 36.0 kN.m/m on this same triangle - three times the face-peak value.
        // Recorded in prose, not asserted: an assertion of it here would compare the old formula to itself.
    }

    @Test
    fun uniformPressureIsTheSameNumberEitherWay() {
        // which is why a uniform case cannot tell the two forms apart
        assertEquals(27.0, RetainingWallDesign.toeCantileverMoment(150.0, 150.0, 0.6, true), 1e-9)
        assertEquals(27.0, RetainingWallDesign.toeCantileverMoment(150.0, 150.0, 0.6, false), 1e-9)
        // The old expression read 18.0 on the same uniform case - a third low. Recorded in prose rather than
        // asserted, because asserting it would compare that expression to itself and could not fail.
    }

    @Test
    fun pastTheKernThePeakIsTheTriangularOneNotTheLinearOne() {
        // H 4 m, stem 0.4/0.25, B 2.0, tF 0.4, toe 0.5, heel 1.5, gamma 18, phi 30 (ka 1/3), q 20, dry.
        //   Mr = 160.9625, W = 146.45, Mo = 117.3333 -> resultant at (Mr - Mo)/W = 0.2979 m from the toe edge,
        //   which is toe-ward of B/2 = 1.0, so the peak is at the toe edge
        //   e = |1.0 - 0.2979| = 0.7021 > B/6 -> triangular peak 2*146.45/(3*(1 - 0.7021)) = 327.72 kPa
        //   toe moment = 1.6 * (327.72*0.25/3 + 0) = 43.70 kN.m/m
        val r = ACIRetainingWall().designRetainingWall(
            RetainingWallInput(
                wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25, baseWidth = 2.0,
                baseThickness = 0.4, toeLength = 0.5, heelLength = 1.5, soilDensity = 18.0,
                frictionAngle = 30.0, surchargeLoad = 20.0, waterTableDepth = 5.0, fcu = 25.0, fy = 400.0
            )
        )
        assertEquals(327.72, r.maxBearingPressure, 0.05)
        assertEquals(0.0, r.minBearingPressure, 1e-9)
        assertTrue("the linear expression's 227.46 must not come back", r.maxBearingPressure > 300.0)
        assertEquals(43.70, r.toeMoment, 0.05)
    }

    @Test
    fun sbcUsesTheSameTwoForms() {
        val r = SBCRetainingWall().designRetainingWall(
            RetainingWallInput(
                wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25, baseWidth = 2.0,
                baseThickness = 0.4, toeLength = 0.5, heelLength = 1.5, soilDensity = 18.0,
                frictionAngle = 30.0, surchargeLoad = 20.0, waterTableDepth = 5.0, fcu = 25.0, fy = 400.0
            )
        )
        assertEquals(327.72, r.maxBearingPressure, 0.05)
        assertEquals(43.70, r.toeMoment, 0.05)
    }
}
