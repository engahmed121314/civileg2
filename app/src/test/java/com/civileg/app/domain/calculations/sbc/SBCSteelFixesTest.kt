// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-69 regression: SBC steel fixes — AISC 360-16 adopted basis (SBC 306 text not
 * available; SBC 306 adopts AISC 360).
 *  - F3-1 noncompact flange interpolation
 *  - F3-2 slender flange (0.9E·kc·Sx/λ²)
 *  - F2-6 full Lr with rts per F2-7
 *  - F2-2 inelastic LTB
 *  - J3-6a/6c bearing = min(2.4·d·t·Fu, 1.2·Lc·t·Fu)
 *  - D2-1/D2-2 tension: rupture on Ae = An·U with REAL holes
 * All values hand-computed (no compiler in the fix environment).
 */
class SBCSteelFixesTest {

    private val engine = SBCSteelDesignEngine()

    /** h=300, bf=150, tf=10, tw=7, S355. Ag = 4960 mm², zx = 572200 mm³, sx = 506067 mm³. */
    private val iS355 = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.0, tw = 7.0, grade = SteelGrade.S355
    )

    /** Noncompact flange: λf = (600−8)/40 = 14.80 vs λpf = 9.020, λrf = 23.736 (S355). */
    private val noncompact = SteelSectionType.ISection(
        h = 600.0, bf = 600.0, tf = 20.0, tw = 8.0, grade = SteelGrade.S355
    )

    @Test
    fun `tension rupture uses real holes and shear lag U`() {
        // An = 4960 − 4×18×10 = 4240 mm²; Ae = 0.85×4240 = 3604 mm²
        // φtFuAe = 0.75×510×3604/1000 = 1378.5 kN < φtFyAg = 0.9×355×4960/1000 = 1584.7 kN
        val r = engine.designBracing(
            section = iS355, grade = SteelGrade.S355,
            axialLoad = -600.0, unbracedLength = 3000.0,
            connectionType = ConnectionType.Welded(
                weldType = WeldType.FILLET,
                weldSize = 5.0, weldLength = 1100.0,
                electrodeType = ElectrodeType.E70XX
            ),
            holesPerRow = 4, holeDiameter = 18.0, shearLagU = 0.85
        )
        assertTrue(r.isTension)
        assertEquals(1378.5, r.phiPn, 0.5)
        assertTrue(r.codeNotes.any { it.contains("φFuAe") })
    }

    @Test
    fun `tension without hole data checks rupture on gross area`() {
        // Old behavior: An = 0.85×Ag → φFuAn = 1611.9 (still > yield, no visible change);
        // new: Ae = Ag×1.0 → φFuAe = 1897.2, yield governs at 1584.7.
        val r = engine.designBracing(
            section = iS355, grade = SteelGrade.S355,
            axialLoad = -600.0, unbracedLength = 3000.0,
            connectionType = ConnectionType.Welded(
                weldType = WeldType.FILLET,
                weldSize = 5.0, weldLength = 1100.0,
                electrodeType = ElectrodeType.E70XX
            )
        )
        assertEquals(1584.7, r.phiPn, 0.5)
    }

    @Test
    fun `noncompact flange uses F3-1 interpolation`() {
        // √(E/fy) = √563.380 = 23.7364; λpf = 9.020, λrf = 23.736
        // zx = 600×20×580 + 8×560²/4 = 7 587 200 mm³; ix = 2.1363e9 → sx = 7.121e6 mm³
        // Mp = 355×7.5872e6/1e6 = 2693.5; 0.7FySx = 1769.6
        // t = (14.80−9.020)/(23.736−9.020) = 0.39277
        // Mn = 2693.5 − (2693.5−1769.6)×0.39277 = 2330.6 kN.m
        assertEquals(
            SBCSteelDesignEngine.SectionClassification.NONCOMPACT,
            engine.classifySection(noncompact, SteelGrade.S355)
        )
        val r = engine.designBeam(
            section = noncompact, grade = SteelGrade.S355,
            Mu = 1500.0, Vu = 100.0, w_LL = 10.0, span = 8000.0, Lb = 0.0
        )
        assertEquals(2330.6, r.Mn_nominal, 1.0)
    }

    @Test
    fun `full Lr per F2-6 and inelastic branch per F2-2`() {
        // iy = 5.633e6 → ry = 33.70; Lp = 1.76×33.70×23.7364 = 1406.6 mm
        // Iyf = 150³×10/6 = 5.625e6; Cw = Iyf×290²/4 = 1.1828e11
        // rts² = √(Iyf×Cw)/sx = 8.1568e8/506067 = 1611.8 → rts = 40.15 mm
        // J = (2×150×10³ + 280×7³)/3 = 132 013 mm⁴; J/(Sx·h0) = 8.9955e-4
        // Lr = 1.95×40.15×804.83×√(8.9955e-4 + √(8.0911e-7 + 1.0436e-5)) = 4108.8 mm
        // Lb = 3000: t = 0.58966; Mp = 203.13; 0.7FySx = 125.76
        // Mn = 203.13 − (203.13−125.76)×0.58966 = 157.50 kN.m
        val r = engine.designBeam(
            section = iS355, grade = SteelGrade.S355,
            Mu = 100.0, Vu = 50.0, w_LL = 10.0, span = 6000.0, Lb = 3000.0, Cb = 1.0
        )
        val ltb = r.ltbCheck!!
        assertEquals(1407.8, ltb.Lp, 0.5)
        assertEquals(4108.8, ltb.Lr, 2.0)
        assertEquals(157.50, ltb.Mn_lt, 0.15)
    }
}
