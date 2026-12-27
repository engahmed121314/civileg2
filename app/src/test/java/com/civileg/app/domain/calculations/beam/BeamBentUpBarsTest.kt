// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * The bends are placed against the support case's own moment diagram (MomentDiagram.of), so the cases below differ only
 * in the diagram: simply supported M(x) = 120x - 20x^2, fixed-fixed M(x) = -120 + 120x - 20x^2,
 * propped cantilever M(x) = -180 + 150x - 20x^2, cantilever M(x) = -720 + 240x - 20x^2 (kN.m, x in m from the support
 * the bends are measured from).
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
    private fun input(
        code: DesignCode, bars: Int, dia: Double = 20.0, angle: Double = 45.0,
        case: BeamBentUpBars.SupportCase = BeamBentUpBars.SupportCase.SIMPLY_SUPPORTED,
        wu: Double = 40.0, span: Double = 6.0
    ) = BeamBentUpBars.Input(
        code = code, fcu = 25.0, fy = 360.0, b = 250.0, h = 600.0, d = 540.0, cover = 40.0, stirrupDia = 8.0,
        barDia = dia, bottomBars = bars, wu = wu, spanM = span,
        diagram = BeamBentUpBars.MomentDiagram.of(case, wu, span),
        developmentLengthMm = 800.0, angleDeg = angle,
        // The demand and the shear the concrete carries are passed in; the web shear the bars are placed for is Vu - Vc.
        // These cases set Vc to zero and the demand above the code ceiling, so the placement geometry is the geometry these
        // tests hand-derived.
        vuKn = 200.0, vcKn = 0.0
    )

    @Test fun concreteAloneCarryingTheShearGetsNoBentBar() {
        // Vu 50 kN against Vc 60: the concrete alone carries it, so the feature does not apply and the result says so
        // instead of coming back with an empty list that reads like a geometry failure.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 5).copy(vuKn = 50.0, vcKn = 60.0))
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, r.status)
        assertTrue(r.bentBars.isEmpty())
        assertEquals(-10.0, r.shortfallKn, 1e-9)
        assertTrue(r.reason.contains("concrete alone"))
    }

    @Test fun aLargerShortfallBendsAtLeastAsManyBars() {
        val small = BeamBentUpBars.design(input(DesignCode.ECP, 8).copy(vuKn = 30.0))
        val large = BeamBentUpBars.design(input(DesignCode.ECP, 8).copy(vuKn = 130.0))
        assertTrue(small.bentBars.isNotEmpty())
        assertTrue(large.bentBars.size >= small.bentBars.size)
        assertEquals(30.0, small.shortfallKn, 1e-9)
        assertEquals(130.0, large.shortfallKn, 1e-9)
    }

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

    @Test fun theCutoffSitsOnEachSupportCasesOwnDiagram() {
        // mcap 135 kN.m lies between the 3-bar capacity 143.73 and the 2-bar 99.28, so the crossing exists wherever the
        // diagram reaches it. wu 40 kN/m, span 6 m, and the distance is measured from the support the bends come from:
        //   simply supported    0 + 120x - 20x^2 = 135    ->  14400 - 80 x 135 = 3600, x = (120 - 60) / 40 = 1.5 m
        //   fixed-fixed      -120 + 120x - 20x^2 = 135    ->  14400 - 80 x 255 < 0: no crossing, so the distance is the
        //                       point of maximum sagging moment, V / w = 120 / 40 = 3 m
        //   propped cantilever -180 + 150x - 20x^2 = 135  ->  22500 - 80 x 315 < 0: 150 / 40 = 3.75 m = 5L/8
        //   cantilever       -720 + 240x - 20x^2 = 135    ->  57600 - 80 x 855 < 0: 240 / 40 = 6 m = the free end
        assertEquals(1.5, cut(BeamBentUpBars.SupportCase.SIMPLY_SUPPORTED, 40.0, 6.0, 135.0), 1e-9)
        assertEquals(3.0, cut(BeamBentUpBars.SupportCase.FIXED_FIXED, 40.0, 6.0, 135.0), 1e-9)
        assertEquals(3.75, cut(BeamBentUpBars.SupportCase.FIXED_HINGED, 40.0, 6.0, 135.0), 1e-9)
        assertEquals(6.0, cut(BeamBentUpBars.SupportCase.CANTILEVER, 40.0, 6.0, 135.0), 1e-9)
        // Span 12 m, the same load: the hogging moment at the support falls away faster than the sagging moment rises, so
        // the crossing does exist on the fixed-ended diagrams.
        //   fixed-fixed      -480 + 240x - 20x^2 = 135  ->  57600 - 80 x 615 = 8400, x = (240 - 91.6515) / 40 = 3.70871 m
        //   propped cantilever -720 + 300x - 20x^2 = 135 -> 90000 - 80 x 855 = 21600, x = (300 - 146.9694) / 40 = 3.82577 m
        assertEquals(3.708712, cut(BeamBentUpBars.SupportCase.FIXED_FIXED, 40.0, 12.0, 135.0), 1e-5)
        assertEquals(3.825765, cut(BeamBentUpBars.SupportCase.FIXED_HINGED, 40.0, 12.0, 135.0), 1e-5)
    }

    @Test fun theDiagramMovesWithTheSpanAndTheLoadAtEveryCase() {
        // Same section, mcap 135 kN.m, from span 6 m at 40 kN/m to span 7 m at 30 kN/m: R = 105 kN on a simply supported
        // span, 105 / 30 = 3.5 m is the peak of the fixed-fixed diagram and 5 x 7 / 8 = 4.375 m the peak of the propped
        // cantilever one, and the cantilever peak is its free end, 7 m.
        //   simply supported: 11025 - 60 x 135 = 2925, x = (105 - 54.0833) / 30 = 1.69722 m
        for (c in listOf(
            BeamBentUpBars.SupportCase.SIMPLY_SUPPORTED to 1.697223,
            BeamBentUpBars.SupportCase.FIXED_FIXED to 3.5,
            BeamBentUpBars.SupportCase.FIXED_HINGED to 4.375,
            BeamBentUpBars.SupportCase.CANTILEVER to 7.0
        )) {
            val short = cut(c.first, 40.0, 6.0, 135.0)
            val long = cut(c.first, 30.0, 7.0, 135.0)
            assertEquals(c.first.name, c.second, long, 1e-5)
            assertTrue(c.first.name, kotlin.math.abs(long - short) > 0.1)
        }
    }

    @Test fun aFixedEndedSpanBendsUpAtBothEnds() {
        // wu 40 kN/m over 6 m: support moment wL^2/12 = 120 kN.m hogging, end shear wL/2 = 120 kN at each end. The sagging
        // moment is wL^2/24 = 60 kN.m, under the 3-bar capacity 143.73, so the flexural cut-off does not bind and both
        // bends sit at the spacing limit: crossings d = 540 and 540 + 363 = 903 mm.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.FIXED_FIXED))
        assertEquals(BeamBentUpBars.Status.DESIGNED, r.status)
        assertEquals(BeamBentUpBars.BentEnds.BOTH, r.ends)
        assertEquals(-120.0, r.momentAtSupportKnM, 1e-9)
        assertEquals(120.0, r.shearAtSupportKn, 1e-9)
        assertEquals(listOf(540.0, 903.0), r.bentBars.map { it.midDepthMm })
    }

    @Test fun aProppedCantileverBendsUpAtTheFixedEndOnly() {
        // Support moment wL^2/8 = 180 kN.m hogging, fixed-end shear 5wL/8 = 150 kN, sagging peak 9wL^2/128 = 101.25 kN.m at
        // 5L/8 = 3.75 m, just above the 99.284 kN.m two bars carry: the cut-off with two bars left is the smaller root of
        // 20x^2 - 150x + 279.284 = 0, x = (150 - 12.541) / 40 = 3.43647 m, so the latest crossing is 3436.47 - 540 = 2896.47 mm,
        // still past the spacing limit: the crossings are 540 and 903 mm, at the fixed end only.
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.FIXED_HINGED))
        assertEquals(BeamBentUpBars.Status.DESIGNED, r.status)
        assertEquals(BeamBentUpBars.BentEnds.FIXED_ONLY, r.ends)
        assertEquals(-180.0, r.momentAtSupportKnM, 1e-9)
        assertEquals(150.0, r.shearAtSupportKn, 1e-9)
        assertEquals(2896.47, r.bentBars[0].latestStartForFlexureMm, 0.05)
        assertEquals(listOf(540.0, 903.0), r.bentBars.map { it.midDepthMm })
    }

    @Test fun aCantileverHasNothingToBendUp() {
        val r = BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.CANTILEVER))
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, r.status)
        assertTrue(r.bentBars.isEmpty())
        assertEquals(BeamBentUpBars.BentEnds.NONE, r.ends)
        assertTrue(r.reason.contains("hogging"))
    }

    @Test fun theSimplySupportedPositionsMoveWithTheSpanAndTheLoad() {
        // The pinned case above: span 6 m at 40 kN/m, one bar crossing at d = 540 mm.
        assertEquals(listOf(540.0), BeamBentUpBars.design(input(DesignCode.ECP, 4)).bentBars.map { it.midDepthMm })
        // Span 7 m at 30 kN/m: R = 105 kN. Two bars carry 99.284 kN.m, so 15x^2 - 105x + 99.284 = 0,
        // x = (105 - sqrt(11025 - 60 x 99.284)) / 30 = (105 - 71.190) / 30 = 1.12700 m, and the latest crossing is
        // 1127.0 - 540 - 242 = 345.0 mm; the second bar goes one spacing limit (363 mm) farther.
        val longer = BeamBentUpBars.design(input(DesignCode.ECP, 4, wu = 30.0, span = 7.0))
        assertEquals(2, longer.bentBars.size)
        assertEquals(345.0, longer.bentBars[0].midDepthMm, 0.1)
        assertEquals(708.0, longer.bentBars[1].midDepthMm, 0.1)
    }

    @Test fun everyBentUpRefusalTheCardShowsIsWordedInArabic() {
        // The card prints the engine's reason when the result is not DESIGNED, so each reason that can reach it has to be
        // worded in BeamNoteArabic; an unworded one would print English on an Arabic page.
        val reasons = listOf(
            BeamBentUpBars.design(input(DesignCode.ECP, 4, angle = 25.0)).reason,
            BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.CANTILEVER)).reason,
            BeamBentUpBars.design(input(DesignCode.ECP, 4, wu = 0.0)).reason
        )
        for (r in reasons) {
            assertTrue(r, r.isNotBlank())
            assertTrue(r, BeamNoteArabic.note(r) != r)
        }
    }

    @Test fun theBasisLineCarriesTheClauseAndTheLimitItUsed() {
        // A bent-up bar is the app's detailing choice, and the line says so; where the code gives the rule it names the
        // clause and the limit that was used (spacing at 45 degrees: min(d, 0.75 rise) = min(540, 363) = 363 mm).
        val ss = BeamBentUpBars.design(input(DesignCode.ECP, 4))
        val basis = BeamNoteArabic.bentBasis(ss)
        assertTrue(basis, basis.contains("4-2-2-1-6"))
        assertTrue(basis, basis.contains("363"))
        assertTrue(basis, basis.contains("\u0627\u062e\u062a\u064a\u0627\u0631 \u062a\u0641\u0635\u064a\u0644\u064a"))
        assertTrue(basis, basis.contains("\u0627\u0644\u0637\u0631\u0641\u0627\u0646"))
        val fh = BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.FIXED_HINGED))
        assertTrue(BeamNoteArabic.bentBasis(fh), BeamNoteArabic.bentBasis(fh).contains("\u0627\u0644\u0637\u0631\u0641 \u0627\u0644\u0645\u062b\u0628"))
        assertTrue(BeamNoteArabic.bentBasis(fh), BeamNoteArabic.bentBasis(fh).contains("، \u0648\u0627\u0644\u062a\u0628\u0627\u0639\u062f \u0627\u0644\u0645\u0633\u062a\u062e\u062f\u0645 363"))
    }

    @Test fun everyRefusalCarriesTheDiagramItWasDecidedOn() {
        // The drawing and the export read the moment and the shear off the result, so a refusal must not come back with a
        // zero diagram. wu 40 kN/m over 6 m: the cantilever diagram is -wL^2/2 = -720 kN.m with wL = 240 kN at the fixed
        // end, the simply supported one is 0 and 120 kN.
        val cant = BeamBentUpBars.design(input(DesignCode.ECP, 4, case = BeamBentUpBars.SupportCase.CANTILEVER))
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, cant.status)
        assertEquals(-720.0, cant.momentAtSupportKnM, 1e-9)
        assertEquals(240.0, cant.shearAtSupportKn, 1e-9)
        assertEquals(BeamBentUpBars.BentEnds.NONE, cant.ends)
        // The case decides before the bar count does: a cantilever with two bottom bars is still a cantilever, not a
        // bar-count refusal.
        assertEquals(
            BeamBentUpBars.Status.NOT_APPLICABLE,
            BeamBentUpBars.design(input(DesignCode.ECP, 2, case = BeamBentUpBars.SupportCase.CANTILEVER)).status
        )
        // The bar-count refusal keeps the diagram too.
        val few = BeamBentUpBars.design(input(DesignCode.ECP, 2))
        assertEquals(BeamBentUpBars.Status.NONE_POSSIBLE, few.status)
        assertEquals(0.0, few.momentAtSupportKnM, 1e-9)
        assertEquals(120.0, few.shearAtSupportKn, 1e-9)
    }

    private fun cut(c: BeamBentUpBars.SupportCase, wu: Double, span: Double, mcap: Double) =
        BeamBentUpBars.cutoffDistanceM(BeamBentUpBars.MomentDiagram.of(c, wu, span), wu, mcap)
}
