package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Hand-derived pins. Beam b 250, h 600, d 540, cover 40, stirrup 8, bars O20 (A = 314.159 mm2), fcu 25, fy 360,
 * wu 40 kN/m, span 6 m: R = 120 kN, Mmax = 40 x 36 / 8 = 180 kN.m.
 *
 * Geometry: rise = 600 - 2 (40 + 8) - 20 = 484 mm, run at 45 degrees = 484, half run 242.
 * Extension past the flexural cut-off: max(d, 0.3 d + 10 db) = max(540, 362) = 540 mm.
 * Spacing limit at 45 degrees: min(d, 0.75 rise) = min(540, 363) = 363 mm.
 *
 * ECP flexure (as CalculatorEngine.capacityOf): fs = 360/1.15 = 313.043; a = As fs / (0.67 fcu/1.5 b), z = d - a/2.
 *   3 bars: As 942.48, a = 105.7, M = 942.48 x 313.043 x 487.2 / 1e6 = 143.73 kN.m
 *   2 bars: As 628.32, a = 70.5,  M = 99.28 kN.m
 *   Cut-off x0 = (R - sqrt(R^2 - 2 w M)) / w: 3 bars (14400 - 11498.3)^0.5 = 53.87, x0 = 1.6533 m; 2 bars x0 = 0.9911 m.
 */
class BeamBentUpBarsTest {
    private fun input(code: DesignCode, bars: Int, dia: Double = 20.0, angle: Double = 45.0) = BeamBentUpBars.Input(
        code = code, fcu = 25.0, fy = 360.0, b = 250.0, h = 600.0, d = 540.0, cover = 40.0, stirrupDia = 8.0,
        barDia = dia, bottomBars = bars, wu = 40.0, spanM = 6.0, developmentLengthMm = 800.0, angleDeg = angle
    )

    @Test fun cutoffDistanceFromMomentCurve() {
        // M = 135 = 0.75 Mmax: 4 xi (1 - xi) = 0.75, xi = 0.25, x = 1.5 m. Check (120 - sqrt(14400 - 10800)) / 40 = (120 - 60) / 40.
        assertEquals(1.5, BeamBentUpBars.cutoffDistanceM(40.0, 6.0, 135.0), 1e-9)
        // Capacity above Mmax: the bar is not needed anywhere, so the distance is midspan.
        assertEquals(3.0, BeamBentUpBars.cutoffDistanceM(40.0, 6.0, 200.0), 1e-9)
    }

    @Test fun ecpMomentCapacityOfThreeAndTwoBars() {
        assertEquals(143.73, BeamBentUpBars.momentCapacityKnM(input(DesignCode.ECP, 4), 3), 0.05)
        assertEquals(99.28, BeamBentUpBars.momentCapacityKnM(input(DesignCode.ECP, 4), 2), 0.05)
    }

    @Test fun ecpFourBarsOneBendsAtTheSpacingLimitFromTheSupport() {
        // Free bars: 4 - max(ceil(4/3) = 2, 2) = 2. Two bent: the nearest would have to cross mid-depth by
        // x0(2 bars) - 540 - 242 = 991.1 - 782 = 209 mm < half run 242, the incline would pass the support axis: not possible.
        // One bent (3 left): latest crossing 1653.3 - 782 = 871.3 mm; first crossing is limited to d = 540 mm, so 540.
        // Start 540 + 242 = 782, end 540 - 242 = 298 mm. Vb = 314.159 x 313.043 x sin 45 / 1000 = 69.54 kN.
        // Eq 4-39 limit 0.24 sqrt(25/1.5) x 250 x 540 / 1000 = 132.27 kN, not governing. q_sub = 69541 / 135000 = 0.515 MPa.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 4))
        assertEquals(BeamBentUpBars.Status.DESIGNED, r.status)
        assertEquals(1, r.bentBars.size)
        assertEquals(540.0, r.bentBars[0].midDepthMm, 1e-6)
        assertEquals(782.0, r.bentBars[0].startMm, 1e-6)
        assertEquals(298.0, r.bentBars[0].endMm, 1e-6)
        assertEquals(3, r.straightBars)
        assertEquals(69.54, r.shearKn, 0.01)
        assertEquals(0.515, r.shearStressMpa, 0.001)
        assertFalse(r.capGoverned)
        assertEquals(132.27, r.shearCapKn, 0.01)
        assertFalse(r.stirrupsReduced)
        // Anchorage: Ld 800 mm against 540 mm from the crossing to the axis leaves 260 mm to find past the axis.
        assertEquals(260.0, r.anchorageBeyondAxisMm, 1e-6)
    }

    @Test fun ecpSixBarsTwoBendAndTheCodeLimitGoverns() {
        // 6 bars: free = 6 - max(2, 2) = 4. One bent gives 69.54 kN < 132.27, so a second is tried: crossings 540 and 540 + 363 = 903 mm
        // (the flexural limit with 5 bars left is far beyond). Eq 4-35: Vb = 314.159 x 313.043 x (0.70711 + 0.70711) x 540 / 363 / 1000 = 206.9 kN
        // which is above 132.27 kN, so the Eq 4-39 limit governs and no third bar is bent.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 6))
        assertEquals(2, r.bentBars.size)
        assertEquals(540.0, r.bentBars[0].midDepthMm, 1e-6)
        assertEquals(903.0, r.bentBars[1].midDepthMm, 1e-6)
        assertEquals(363.0, r.spacingUsedMm, 1e-6)
        assertTrue(r.capGoverned)
        assertEquals(132.27, r.shearKn, 0.01)
        assertEquals(0.24 * sqrt(25.0 / 1.5), r.shearStressMpa, 1e-6)
    }

    @Test fun aciFourBarsTwoBendNearestIsFlexureLimited() {
        // phi 0.75, fy 360 not above 420, f'c = 0.8 x 25 = 20. Capacity 0.9 As fy (d - a/2), a = As fy / (0.85 x 20 x 250).
        // 3 bars: As 942.48, a = 79.83, M = 152.71 kN.m, x0 = 1.8318 m. 2 bars: As 628.32, a = 53.22, M = 104.51 kN.m, x0 = 1.0572 m.
        // Two bent: the nearest has 2 bars left, latest crossing 1057.2 - 540 - 242 = 275.23 mm (above half run 242, so it fits),
        // so it sits there, not at d. The second has 3 left (latest 1049.8 mm) and goes 363 mm farther: 638.23 mm.
        val r = BeamBentUpBars.design(input(DesignCode.ACI, 4))
        assertEquals(BeamBentUpBars.Status.DESIGNED, r.status)
        assertEquals(2, r.bentBars.size)
        assertEquals(275.234, r.bentBars[0].midDepthMm, 0.01)
        assertEquals(638.234, r.bentBars[1].midDepthMm, 0.01)
        assertTrue(r.bentBars[0].startMm <= r.bentBars[0].latestStartForFlexureMm + 1e-9)
        // phi Vs = 0.75 x 314.159 x 360 x 1.41421 x 540 / 363 / 1000 = 178.4 kN; the limit 0.75 x 0.25 x sqrt(20) x 250 x 540 / 1000 = 113.2 kN governs.
        assertEquals(113.2, r.shearKn, 0.05)
        assertTrue(r.capGoverned)
    }

    @Test fun noBarFreeWithFewerThanThreeBottomBars() {
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 2))
        assertEquals(BeamBentUpBars.Status.NONE_POSSIBLE, r.status)
        assertTrue(r.bentBars.isEmpty())
        assertTrue(r.reason.isNotBlank())
    }

    @Test fun angleBelowThirtyDegreesIsRefused() {
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, BeamBentUpBars.design(input(DesignCode.ECP, 4, angle = 25.0)).status)
    }

    @Test fun steeperAngleUsesDAsSpacingLimit() {
        // 60 degrees: run = 484 / tan 60 = 279.4; the item z test is a 45-degree rule, so the limit is d = 540 mm.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 6, angle = 60.0))
        assertEquals(540.0, r.spacingLimitMm, 1e-9)
        assertEquals(484.0, r.riseMm, 1e-9)
    }
}
