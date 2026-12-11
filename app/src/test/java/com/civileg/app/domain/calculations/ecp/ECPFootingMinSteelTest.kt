package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1 (printed): item 2 minimum steel and item 5 thickness. Hand numbers:
 *  - 5 bars of 12 mm per metre: 5 * pi * 12^2 / 4 = 565.49 mm2/m.
 *  - section ratio on b*t: mild steel (fy 240) 0.0025; high grade fcu <= 30 0.0015, fcu >= 40 0.0018, linear between: fcu 35 -> 0.00165.
 *  - minimum thickness = max(300, smaller column dimension), rounded up to 50 mm when raised: column 400 -> 400 stays (>= 300 and >= 400);
 *    column 650 and requested 500 -> 650 -> 650 (already a 50 multiple); column 620 and requested 500 -> 650.
 * Steel case 1: fcu 25, fy 360, d 216, t 600, tiny moment. Eq 4-9 rule: 0.225*5/360 = 0.003125 -> 0.003125*1000*216 = 675 mm2/m.
 *   Section floor 0.0015*1000*600 = 900 mm2/m governs -> at least 900.
 * Steel case 2: fcu 20, fy 520, d 216, no thickness given: Eq rule 0.002115*216000 = 456.9 -> 5 phi 12 floor 565.49 governs.
 * Steel case 3: mild fy 240, fcu 25, d 216, t 300: Eq rule 0.0046875*216000 = 1012.5; section floor 0.0025*300000 = 750 -> 1012.5 governs.
 */
class ECPFootingMinSteelTest {
    private val e = ECPFooting()
    private fun provided(fcu: Double, fy: Double, d: Double, t: Double?) =
        e.calculateFootingReinforcement(fcu, fy, 2000.0, 2000.0, d, 0.001, FootingDirection.SHORT, t).astProvided

    @Test fun sectionAreaFloorGovernsWhenItIsLarger() {
        assertTrue(provided(25.0, 360.0, 216.0, 600.0) >= 900.0)
    }

    @Test fun fiveBarsOf12PerMetreFloorGoverns() {
        assertTrue(provided(20.0, 520.0, 216.0, null) >= 565.49)
    }

    @Test fun equationRuleGovernsWhenItIsLarger() {
        assertTrue(provided(25.0, 240.0, 216.0, 300.0) >= 1012.5)
    }

    @Test fun ratiosAndThickness() {
        assertEquals(0.0025, ECP2025FootingRules.minSteelSectionRatio(25.0, 240.0), 1e-12)
        assertEquals(0.0015, ECP2025FootingRules.minSteelSectionRatio(30.0, 360.0), 1e-12)
        assertEquals(0.00165, ECP2025FootingRules.minSteelSectionRatio(35.0, 360.0), 1e-12)
        assertEquals(0.0018, ECP2025FootingRules.minSteelSectionRatio(40.0, 400.0), 1e-12)
        assertEquals(400.0, ECP2025FootingRules.sizedThickness(400.0, 400.0), 1e-9)
        assertEquals(650.0, ECP2025FootingRules.sizedThickness(500.0, 620.0), 1e-9)
        assertEquals(300.0, ECP2025FootingRules.sizedThickness(250.0, 200.0), 1e-9)
    }

    // 6-7-1 item 5 as sizing, not a warning: columns 700 x 700 with a requested thickness of 500 raise the thickness to 700 (>= smaller column dimension).
    @Test fun thicknessIsRaisedToTheSmallerColumnDimension() {
        val iso = ECPFooting().designIsolatedFooting(
            25.0, 360.0, 700.0, 700.0, 1500.0, 0.0, 0.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, com.civileg.app.domain.calculations.base.BoundaryConstraints(),
            1500.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        )
        assertEquals(700.0, iso.requiredThickness, 1e-9)
        assertTrue(iso.warnings.any { it.contains("raised from 500 to 700") })
        val comb = ECPCombinedFooting().design(1500.0, 1500.0, 700.0, 700.0, 700.0, 700.0, 4000.0, 200.0, 500.0, 25.0, 360.0)
        assertEquals(700.0, comb.footingThickness, 1e-9)
        assertEquals(700.0 - 75.0 - 10.0, comb.effectiveDepth, 1e-9)
    }

    // Footing minimum steel ratio per ECP 203-2025 clause 4-2-1-2-4-ح, Eq 4-9, with the absolute floors:
    // 0.25% for ordinary mild steel; high grade 0.15% for fcu <= 30, 0.18% for fcu >= 40, linear between.
    // The floor switches at fy <= 240, the plain-bar grade of clause 2-5-2-1. The print distinguishes the steel
    // type rather than fy, so the app approximates steel type by grade: a ribbed 280 MPa bar takes the high-grade
    // floor, which is the one place this comment and the function could be read as disagreeing.
    //   fcu=25, fy=360: max(0.225*5/360 = 0.003125, 1.1/360 = 0.0030556, floor 0.0015) = 0.003125
    //   fcu=25, fy=400: max(0.0028125, 0.00275, 0.0015) = 0.0028125
    //   fcu=40, fy=400: max(0.225*6.32456/400 = 0.00355756, 0.00275, 0.0018) = 0.00355756
    //   fcu=30, fy=500: max(0.225*5.47723/500 = 0.00246475, 0.0022, 0.0015) = 0.00246475
    //   fcu=35, fy=360: max(0.225*5.91608/360 = 0.00369755, 0.0030556, 0.00165) = 0.00369755
    //   fcu=25, fy=240 (mild): max(0.0046875, 0.00458333, 0.0025) = 0.0046875
    @Test fun muMinFollowsEq49WithFloors() {
        assertEquals(0.003125, ECPFooting.minFootingSteelRatio(25.0, 360.0), 1e-9)
        assertEquals(0.0028125, ECPFooting.minFootingSteelRatio(25.0, 400.0), 1e-9)
        assertEquals(0.00355756, ECPFooting.minFootingSteelRatio(40.0, 400.0), 1e-6)
        assertEquals(0.00246475, ECPFooting.minFootingSteelRatio(30.0, 500.0), 1e-6)
        assertEquals(0.00369755, ECPFooting.minFootingSteelRatio(35.0, 360.0), 1e-6)
        assertEquals(0.0046875, ECPFooting.minFootingSteelRatio(25.0, 240.0), 1e-9)
    }

    @Test fun floorGovernsForHighFyAndLowFcu() {
        // The floor still governs here, and now it governs where the print measures it, on Ac: 0.0015 x 1000 x 600 =
        // 900 mm2/m, against the Eq 4-9 area 0.001125 x 1000 x 216 = 243. At fcu 45 the floor is 0.18 per cent:
        // 0.0018 x 1000 x 600 = 1080.
        assertEquals(900.0, EcpMinSteel.governingSteel(25.0, 1000.0, 1000.0, 600.0, 216.0, 0.0), 1e-9)
        assertEquals(1080.0, EcpMinSteel.governingSteel(45.0, 1000.0, 1000.0, 600.0, 216.0, 0.0), 1e-9)
    }

    @Test fun theRatioCarriesNoFloor() {
        // The ratio itself is the equation: fcu 25, fy 1000 gives max(0.001125, 0.0011) = 0.001125, and fcu 45 gives
        // max(0.225*6.708204/1000 = 0.0015093, 0.0011) = 0.0015093. Neither carries the floor, which the caller no
        // longer multiplies by b x d.
        assertEquals(0.001125, ECPFooting.minFootingSteelRatio(25.0, 1000.0), 1e-12)
        assertEquals(0.0015093, ECPFooting.minFootingSteelRatio(45.0, 1000.0), 1e-6)
    }

    // The requirement the card prints and the verdict compares is the governing one, As = max(As,flexure, As,min).
    // It used to be the raw flexural demand: on this section the row printed a fraction of a mm2/m while the 900 mm2/m
    // section floor is what sized the bars.
    @Test fun reportedRequirementIsTheGoverningMinimum() {
        val r = e.calculateFootingReinforcement(25.0, 360.0, 2000.0, 2000.0, 216.0, 0.001, FootingDirection.SHORT, 600.0)
        assertEquals(900.0, r.astRequired, 1.0)
        assertTrue(r.astProvided >= r.astRequired - 1e-6)
        assertTrue(r.isSafe)
    }

    // Flexure still governs when it is the larger of the two: 80 kN.m/m on the same section needs over 1000 mm2/m
    // (Mu / (fy/1.15 * z) with z < d = 216 gives at least 1183), so the row must report the flexural demand there.
    @Test fun flexuralDemandStillGovernsWhenItIsLarger() {
        val r = e.calculateFootingReinforcement(25.0, 360.0, 2000.0, 2000.0, 216.0, 80.0, FootingDirection.SHORT, 600.0)
        assertTrue("flexure ${r.astRequired} mm2/m must exceed the 900 mm2/m minimum", r.astRequired > 1000.0)
    }

    // The one drawn layout serves both directions, so it must come from the direction whose governing requirement is
    // larger. Literals from the ECP footing capture, whose inputs are fcu 37, fy 360, t 600, cover 50: the short
    // direction, the lower bar layer at d = 600 - 50 - 8 = 542, requires 0.003801728 * 1000 * 542 = 2060.5 mm2/m; the
    // long direction, the upper layer at d = 600 - 50 - 24 = 526, requires 1999.7. The mesh drawn there was 16 mm at
    // 100 mm, 2010.6 mm2/m, the long direction's own selection applied to both.
    @Test fun theDrawnLayoutComesFromTheDirectionWithTheGoverningRequirement() {
        val short = ReinforcementResult(
            astRequired = 2060.5, astProvided = 2544.7, barDiameter = 18.0, numberOfBars = 10,
            tiesDiameter = 0.0, tiesSpacing = 0.0, isSafe = true, utilizationRatio = 0.81
        )
        val long = ReinforcementResult(
            astRequired = 1999.7, astProvided = 2010.62, barDiameter = 16.0, numberOfBars = 10,
            tiesDiameter = 0.0, tiesSpacing = 0.0, isSafe = true, utilizationRatio = 0.51
        )
        val chosen = ECPFooting.governingReinforcement(short, long)
        assertEquals(18.0, chosen.barDiameter, 1e-9)
        assertTrue("the drawn mesh must meet the short direction's 2060.5 mm2/m", chosen.astProvided >= 2060.5)
        assertEquals(18.0, ECPFooting.governingReinforcement(long, short).barDiameter, 1e-9)
    }
}
