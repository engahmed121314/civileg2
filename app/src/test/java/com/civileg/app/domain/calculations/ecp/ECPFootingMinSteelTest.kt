package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.FootingDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1 (printed p.6-69, PDF 260): item 2 minimum steel and item 5 thickness. Hand numbers:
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

    // 6-7-1 item 5 (printed p.6-69) as sizing, not a warning: columns 700 x 700 with a requested thickness of 500 raise the thickness to 700 (>= smaller column dimension).
    @Test fun thicknessIsRaisedToTheSmallerColumnDimension() {
        val iso = ECPFooting().designIsolatedFooting(
            25.0, 360.0, 700.0, 700.0, 1500.0, 0.0, 0.0, 200.0, 500.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, com.civileg.app.domain.calculations.base.BoundaryConstraints()
        )
        assertEquals(700.0, iso.requiredThickness, 1e-9)
        assertTrue(iso.warnings.any { it.contains("raised from 500 to 700") })
        val comb = ECPCombinedFooting().design(1500.0, 1500.0, 700.0, 700.0, 700.0, 700.0, 4000.0, 200.0, 500.0, 25.0, 360.0)
        assertEquals(700.0, comb.footingThickness, 1e-9)
        assertEquals(700.0 - 75.0 - 10.0, comb.effectiveDepth, 1e-9)
    }
}
