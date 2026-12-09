package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI and SBC combined footing: bar selection, counts and steel weight, by hand.
 * Same case as ACICombinedFootingHandCheckTest / SBCCombinedFootingHandCheckTest: P1u 1500, P2u 1000 kN, c-c 3000 mm, columns 400x400,
 * SBC 200 kPa, t = 600, fcu 30 (f'c = 0.8 fcu = 24), fy 400, DEAD_LIVE factor: ACI 1.4, SBC 1.55 (SBC 304-CR-18 Table 5.3.1b average of 1.4D + 1.7L, LoadCombination fix). The formulas are the same, but the SBC
 * working load is smaller (2500/1.55 = 1612.9 kN), so its plan is narrower and its numbers differ from the ACI ones below; the SBC values are listed under SBC LANE.
 *
 * GEOMETRY (see the twin tests): L = 4300, B = 2100, q = 197.75 kPa, qu = 2500/9.03 = 276.85 kPa, w = 581.4 kN/m, d = 600 - 75 - 10 = 515.
 *
 * BOTTOM (sagging at the col 1 face, M+ = 163.5 kNm -> 77.9 kNm/m): Rn = 0.326 MPa, rho = 0.00082 < rho_min.
 *   As,min = 0.0020 x 1000 x 600 = 1200 mm2/m (fy 400 < 420; SBC 304-CR-18 Table 8.6.1.1, printed).
 *   Bars: smallest diameter with spacing >= 100 mm (the app's own selection rule, NOT a code clause):
 *   phi12: ceil(1200/113.1) = 11 -> floor(1000/11) = 90 < 100, rejected. phi14: ceil(1200/153.94) = 8 -> 125 mm. Provided 8 x 153.94 = 1231.5 mm2/m.
 *   Whole width: ceil(2100/125) = 17 bars (derivation, not a clause: edge distance is not deducted).
 *
 * TOP (hogging at zero shear x = 2.58 m, M- = 510.0 kNm -> 242.9 kNm/m): Rn = 1.017, rho = 0.002610, As = 1344.3 mm2/m (> As,min).
 *   phi12: ceil(1344.3/113.1) = 12 -> floor(83.3) = 83 < 100, rejected. phi14: ceil(1344.3/153.94) = 9 -> spacing floor(1000/9) = 111 mm.
 *   Bars per metre ceil(1000/111) = 10 (the engine floors the spacing, then rounds the count up: provided 1539 mm2/m, conservative). Whole width ceil(2100/111) = 19.
 *
 * TRANSVERSE STRIPS (the engine designs them; classic strip method, SBC 13.2.6.2 "any procedure satisfying equilibrium"):
 *   strip width = c + d = 400 + 515 = 915 mm, cantilever (2100 - 400)/2 = 850 mm.
 *   col 1: pLine = 1500/2.1 = 714.3 kN/m, Mu = 714.3 x 0.85^2 / 2 = 258.0 kNm -> 282.0 kNm/m, Rn = 1.181, rho = 0.003044, As = 1567.9 -> phi16 @ 125 (phi14 would need 1568 > 1231 -> 11 bars, 90 mm).
 *   col 2: pLine = 1000/2.1 = 476.2 kN/m, Mu = 172.0 kNm -> 188.0 kNm/m, Rn = 0.788, rho = 0.002009 < rho_min -> 1200 mm2/m -> phi14 @ 125.
 *
 * SCREEN COUNTS AND WEIGHT (CalculatorEngine.calculateFooting, COMBINED): bottom 17 phi14 x 4.30 m, transverse = the GOVERNING designed strip (col 1, largest provided,
 *   phi16 @ 125) over the full length: max(5, ceil((4300-100)/125)) = 34 phi16 x 2.10 m,
 *   top 19 phi14 x (4300 - 2 x 75 = 4150 + hook 12 x 14 = 168) = 4.318 m (CombinedTopBar: the design reference; hook ECP 203-2025 Table 4-7, fits: 168 <= 600 - 150).
 *   weights at 7850 kg/m3, A(phi14) = 153.94 mm2: bottom 17 x 4.15 (L - 2 cover) = 70.55 m -> 85.25 kg; transverse 34 x 1.95 (B - 2 cover) = 66.3 m x A(phi16) 201.06 mm2 -> 104.64 kg; top 19 x 4.318 = 82.04 m -> 99.14 kg.
 *   total 85.25 + 104.64 + 99.14 = 289.04 kg (300.17 with full L and B, 273.76 before delta10 with phi14 transverse, which under-reinforced the col 1 strip: 1231 provided vs 1568 required).
 *
 * SBC LANE (factor 1.55): working load 1612.9 kN, A = 8.065 m2, L = 4300 (xR is unchanged), B = ceil(8.065e6/4300/50)*50 = 1900 mm, A = 8.17 m2, q = 197.4 kPa,
 *   qu = 2500/8.17 = 306.0 kPa, w = 581.4 kN/m (same, qu*B), M+ = 163.5, M- = 510.0 kNm, so per metre: bottom 86.1 kNm/m (As,min 1200 governs, 8 phi14 @ 125, 1231.5),
 *   top 268.4 kNm/m -> rho 0.00290, As = 1490.1 mm2/m -> phi14: ceil(1490.1/153.94) = 10 -> spacing floor(1000/10) = 100 mm (the minimum, allowed), 10 bars, 1539.4 mm2/m.
 *   Transverse: col 1 pLine = 1500/1.9 = 789.5 kN/m, Mu = 789.5 x 0.85^2/2 = 222.0 kNm -> 242.7 kNm/m, As = 1343.2 -> phi14 @ 111; col 2 Mu = 148.0 -> 161.8 kNm/m -> As,min 1200 -> phi14 @ 125.
 *   Screen: bottom ceil(1900/125) = 16, transverse governing strip phi14 @ 111 -> max(5, ceil(4200/111)) = 38 phi14 x 1.75 m, top ceil(1900/100) = 19 phi14 x 4.318 m;
 *   weights 80.24 + 80.36 + 99.14 = 259.74 kg.
 *
 * NOT SOURCED (stated, not filled in): (a) the whole-width counts (ceil(width/spacing), 34 transverse bars at the bottom spacing) are the app's own derivation;
 * (b) the governing strip applied over the full length is a conservative layout choice, no strip zoning is drawn (the layout of bars outside the strips is not in the references used);
 * (c) the 100 mm minimum spacing used to choose the diameter, and the max-spacing rule min(450, 3d) (SBC 7.7.2.3 gives 3h/450 for one-way slabs; not binding here, 125 << 450).
 * Flexural phi = 0.90: SBC 304-CR-18 Table 21.2.2.
 */
class CombinedFootingAciSbcBarCountHandCheckTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode) = when (code) {
        DesignCode.ACI -> ACIFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0,
            // ACI's own average, the mean of its pair 1.2 and 1.6: 1500 / 1.4 = 1071.4 and 1000 / 1.4 = 714.3 kN.
            serviceAxialLoad1 = 1500.0 / 1.4,
            serviceAxialLoad2 = 1000.0 / 1.4
        )
        else -> SBCFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0,
            // SBC's own averaged factor is 1.55, the average of its pair 1.4 and 1.7, and it is the factor this
            // class's SBC lane derivation uses: (1500 + 1000) / 1.55 = 1612.9 kN working load. The / 1.4 that stood
            // here was ACI's average applied to an SBC case, which is the mistake this sweep exists to remove.
            serviceAxialLoad1 = 1500.0 / 1.55,
            serviceAxialLoad2 = 1000.0 / 1.55
        )
    }

    private fun checkSbcEngine() {
        val r = design(DesignCode.SBC)
        assertEquals(1900.0, r.requiredWidth, 0.1)
        assertEquals(14.0, r.reinforcement.barDiameter, 1e-9)
        assertEquals(125.0, r.reinforcement.spacing, 1e-9)
        assertEquals(8, r.reinforcement.numberOfBars)
        assertEquals(1231.5, r.reinforcement.astProvided, 0.5)
        val top = r.topReinforcement!!
        assertEquals(1490.1, top.astRequired, 2.0)
        assertEquals(14.0, top.barDiameter, 1e-9)
        assertEquals(100.0, top.spacing, 1e-9)
        assertEquals(10, top.numberOfBars)
        assertEquals(1539.4, top.astProvided, 0.5)
        assertEquals(2, r.transverseReinforcement.size)
        assertEquals(1343.2, r.transverseReinforcement[0].astRequired, 2.0)
        assertEquals(14.0, r.transverseReinforcement[0].barDiameter, 1e-9)
        assertEquals(111.0, r.transverseReinforcement[0].spacing, 1e-9)
        assertEquals(1200.0, r.transverseReinforcement[1].astRequired, 0.5)
        assertEquals(14.0, r.transverseReinforcement[1].barDiameter, 1e-9)
    }

    private fun checkEngine(code: DesignCode) {
        if (code == DesignCode.SBC) return checkSbcEngine()
        val r = design(code)
        assertEquals(14.0, r.reinforcement.barDiameter, 1e-9)
        assertEquals(125.0, r.reinforcement.spacing, 1e-9)
        assertEquals(8, r.reinforcement.numberOfBars)
        assertEquals(1231.5, r.reinforcement.astProvided, 0.5)
        val top = r.topReinforcement!!
        assertEquals(14.0, top.barDiameter, 1e-9)
        assertEquals(111.0, top.spacing, 1e-9)
        assertEquals(10, top.numberOfBars)
        assertEquals(1539.4, top.astProvided, 0.5)
        assertEquals(2, r.transverseReinforcement.size)
        assertEquals(1567.9, r.transverseReinforcement[0].astRequired, 2.0)
        assertEquals(16.0, r.transverseReinforcement[0].barDiameter, 1e-9)
        assertEquals(125.0, r.transverseReinforcement[0].spacing, 1e-9)
        assertEquals(1200.0, r.transverseReinforcement[1].astRequired, 0.5)
        assertEquals(14.0, r.transverseReinforcement[1].barDiameter, 1e-9)
    }

    private fun checkScreen(code: DesignCode) {
        // The service loads are the code's own, typed beside the factored ones: SBC's average is 1.55 and ACI's
        // is 1.4, the mean of each code's pair. The engine no longer divides to recover them.
        val serviceFactor = if (code == DesignCode.SBC) 1.55 else 1.4
        val s = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 30.0, 400.0, 200.0, 400.0, 400.0, code,
            p2 = 1000.0, distance = 3000.0,
            service1 = 1500.0 / serviceFactor, service2 = 1000.0 / serviceFactor
        )
        val sbc = code == DesignCode.SBC  // factor 1.55: B = 1900, see SBC LANE above
        assertEquals(if (sbc) 16 else 17, s.barsX)
        assertEquals(if (sbc) 38 else 34, s.barsY)
        assertEquals(14, s.barDiameter)
        assertEquals(if (sbc) 14 else 16, s.transverseBarDiameter)
        assertEquals(19, s.reinforcementTopX)
        assertEquals(14, s.topBarDiameter)
        assertEquals(4150.0, s.topBarLength, 1e-6)
        assertEquals(168.0, s.topBarHookLength, 1e-6)
        assertTrue(s.topLengthSource.contains("the design reference"))
        assertEquals(if (sbc) 259.74 else 289.04, s.steelWeight, 1.0)
    }

    @Test fun aciEngineBarSelection() = checkEngine(DesignCode.ACI)
    @Test fun sbcEngineBarSelection() = checkEngine(DesignCode.SBC)
    @Test fun aciScreenCountsAndWeight() = checkScreen(DesignCode.ACI)
    @Test fun sbcScreenCountsAndWeight() = checkScreen(DesignCode.SBC)
}
