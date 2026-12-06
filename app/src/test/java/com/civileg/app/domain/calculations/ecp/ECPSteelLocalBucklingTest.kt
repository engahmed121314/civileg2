package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * C-65/C-66 regression: ECP steel local buckling, shear kv, and full Lr (F2-6).
 * All values are hand-computed from the formulas written beside each assertion.
 * Strength: ECP 205 LRFD Table 1.1, St 37, thickness up to 40 mm: Fy = 2.40 t/cm2 x 98.0665 = 235.36 MPa.
 * Every section below has its thicker element at or under 40 mm, so the thin band applies to all of them.
 * E = 2100 t/cm2 x 98.0665 = 205,939 MPa, the value ECP 205 LRFD 1.3.2 prints (the code's number, not 200000).
 * Precision of the hand numbers: carried to 5 or 6 significant figures, so the stated tolerances (0.01 to 0.05 on values of 100 to 600) are
 * about 1e-4 relative, looser than the arithmetic needs; they are left as they were and are not tuned to any change.
 * The member formulas (local buckling limits, F3-1, F5, Lp, Lr, kv = 5.34) are the engine's adopted formulas, not read from the ECP
 * print: the numbers below pin the arithmetic of those formulas on the Table 1.1 strength, they do not certify the formulas.
 *
 * Hand calculations, Fy = 235.36 MPa, E = 205939 MPa:
 *   sqrt(E/Fy) = sqrt(875.00) = 29.5804
 *   lpf = 0.38 x 29.5804 = 11.241; lrf = 29.580
 *   lpw = 3.76 x 29.5804 = 111.22; lrw = 5.70 x 29.5804 = 168.61
 */
class ECPSteelLocalBucklingTest {
    private val engine = SteelDesignEngine()

    /** IPE300: compact flange (λf=6.68 < 10.97) and compact web (λw=39.2 < 108.54). */
    private val ipe300 = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )

    /** Built-up section, noncompact flange: λf = (600−8)/(2×20) = 14.80; web λw = 70 (compact). */
    private val noncompactFlange = SectionProperties(
        name = "BU600-NC", h = 600.0, b = 600.0, tw = 8.0, tf = 20.0,
        Ix = 1.0e9, Iy = 1.44e8, Zx = 2.0e6, Zy = 5.0e5,
        Sx = 1.7e6, Sy = 4.0e5, rx = 200.0, ry = 100.0,
        A = 28480.0, J = 2.0e6
    )

    /** Slender web: λw = (2000−50)/8 = 243.75 > 164.54; compact flange λf = 7.84. */
    private val slenderWeb = SectionProperties(
        name = "BU2000-SW", h = 2000.0, b = 400.0, tw = 8.0, tf = 25.0,
        Ix = 1.0e10, Iy = 2.7e7, Zx = 3.0e6, Zy = 3.0e5,
        Sx = 2.6e6, Sy = 2.5e5, rx = 600.0, ry = 70.0,
        A = 36000.0, J = 3.0e6
    )

    @Test
    fun `compact IPE300 keeps full plastic capacity`() {
        // Mp = 235.36 × 628000 / 1e6 = 147.81 kN.m
        val mn = engine.localBucklingMn(ipe300, SteelGrade.ST37)
        assertEquals(147.81, mn, 0.01)

        val result = engine.designBeam(
            Mu = 120.0, Vu = 50.0, w_LL = 10.0, span = 6000.0,
            section = ipe300, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Compact"))
        assertTrue(result.assessmentComplete)
        assertTrue(result.warnings.none { it.contains("NOT ASSESSED") })
    }

    @Test
    fun `noncompact flange uses F3-1 interpolation`() {
        // t = (14.80 − 11.241)/(29.580 − 11.241) = 3.559/18.339 = 0.19408
        // Mp = 235.36×2.0e6/1e6 = 470.72; 0.7FySx = 0.7×235.36×1.7e6/1e6 = 280.08
        // Mn = 470.72 − (470.72−280.08)×0.19408 = 433.72 kN.m
        val mn = engine.localBucklingMn(noncompactFlange, SteelGrade.ST37)
        assertEquals(433.72, mn, 0.05)

        val result = engine.designBeam(
            Mu = 300.0, Vu = 50.0, w_LL = 10.0, span = 8000.0,
            section = noncompactFlange, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Noncompact"))
        // φMn = 0.9 × 433.72 = 390.3 ≥ Mu 300 → safe; reduction implemented, so no NOT ASSESSED
        assertTrue(result.momentCheck.isSafe)
        assertTrue(result.assessmentComplete)
        assertTrue(result.codeNotes.any { it.contains("F3-1/F3-2") })
    }

    @Test
    fun `slender web uses F5 with Rpg - no flag`() {
        // λw = 243.75 > λrw = 168.61 → slender web; λf = 7.84 ≤ λpf → compact flange.
        // aw = (1950×8)/(400×25) = 1.56 ≤ 10
        // Rpg = 1 − (1.56/(1200 + 300×1.56))×(243.75 − 168.61) = 1 − 0.07028 = 0.92972 (F5-6)
        // Mn = Rpg×Fy×Sx = 0.92972×235.36×2.6e6/1e6 = 568.93 kN.m (F5-1)
        val rpg = engine.webRpg(slenderWeb, SteelGrade.ST37)
        assertEquals(0.92972, rpg, 1e-4)
        val mn = engine.localBucklingMn(slenderWeb, SteelGrade.ST37)
        assertEquals(568.93, mn, 0.05)

        val result = engine.designBeam(
            Mu = 100.0, Vu = 50.0, w_LL = 10.0, span = 10000.0,
            section = slenderWeb, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.assessmentComplete)
        assertTrue(result.warnings.none { it.contains("NOT ASSESSED") })
        assertTrue(result.codeNotes.any { it.contains("F5") })
    }

    @Test
    fun `full Lr per F2-6 and inelastic LTB per F2-2`() {
        // rts: Cw = Iy×h0²/4 = 6.038e6×289.3²/4 = 1.2634e11 mm⁶
        // rts² = √(Iy×Cw)/Sx = √(7.629e17)/557000 = 8.7344e8/557000 = 1568.12 → rts = 39.598 mm
        // Lp = 1.76×33.5×29.5804 = 1744.1 mm
        // J/(Sx×h0) = 201000/(557000×289.3) = 1.24736e-3; 0.7Fy/E = 0.7×235.36/205939 = 8.0000e-4
        // Lr = 1.95×39.598×(205939/(0.7×235.36))×√(1.24736e-3 + √(1.5559e-6 + 6.76×(8.0000e-4)²))
        //    = 5849.5 mm
        // Lb = 4000 mm: t = (4000−1744.1)/(5849.5−1744.1) = 0.54951
        // Mp = 147.81; 0.7FySx = 0.7×235.36×557000/1e6 = 91.77
        // Mn = 1.0×(147.81 − (147.81−91.77)×0.54951) = 117.01 kN.m
        // Exercised through the public checkBeamMoment (calculateLtbCapacity is private):
        // φMn = 0.85 × 117.01 = 99.46 (ECP 205-LRFD φb = 0.85, Al-Azhar CERM Table 5,
        // printed p.254; AISC's 0.90 would give 105.6); details carry "Mn = 117.4".
        val moment = engine.checkBeamMoment(
            Mu = 95.0, section = ipe300, grade = SteelGrade.ST37, Lb = 4000.0, Cb = 1.0
        )
        assertTrue(moment.details.contains("Mn = 117.0"))
        assertTrue(moment.isSafe) // φMn = 99.5 ≥ Mu = 95
    }

    @Test
    fun `shear uses kv 5_34`() {
        // web λw = 278.6/3.76 = 74.10; limit1 = 1.10×√(5.34×205939/235.36) = 1.10×68.357 = 75.19
        // 74.10 ≤ 75.19 → Cv = 1.000 (with the old k = 5.0 the limit is 1.10×√(5.0×205939/235.36) = 72.76 < 74.10 → Cv < 1)
        // tw = 3.76 on purpose, not a rounder number: it gives a web slenderness of 74.10, which sits between the k = 5.0 limit (72.76) and the
        // k = 5.34 limit (75.19). Any value outside that gap stops separating the two kv values; do not tidy it.
        val slenderShearWeb = ipe300.copy(tw = 3.76)
        val shear = engine.checkBeamShear(100.0, slenderShearWeb, SteelGrade.ST37)
        assertTrue(shear.details.contains("Cv = 1.000"))
    }
}
