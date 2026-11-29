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
 * All values hand-computed (no compiler in the fix environment).
 * Basis: AISC 360-16, adopted basis (ECP 205 text not available).
 *  - Table B4.1b case 10 (flange, flexure): λp = 0.38√(E/Fy), λr = 1.0√(E/Fy), printed p.16.1-18
 *  - Table B4.1b case 15 (web, flexure):    λp = 3.76√(E/Fy), λr = 5.70√(E/Fy), printed p.16.1-19
 *  - F3-1 noncompact flange interpolation, printed p.16.1-49
 *  - F2-5 Lp, F2-6 full Lr with rts per F2-7, printed p.16.1-48
 *  - F2-2 inelastic LTB, printed p.16.1-47
 *  - kv = 5.34 (G2.1(b)(2)(i)), printed p.16.1-71
 *
 * Hand calculations, fy = 240 MPa, E = 200000 MPa:
 *   √(E/fy) = √833.3333 = 28.8675
 *   λpf = 0.38×28.8675 = 10.970; λrf = 28.868
 *   λpw = 3.76×28.8675 = 108.54; λrw = 5.70×28.8675 = 164.54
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
        // Mp = 240 × 628000 / 1e6 = 150.72 kN.m
        val mn = engine.localBucklingMn(ipe300, SteelGrade.ST37)
        assertEquals(150.72, mn, 0.01)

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
        // t = (14.80 − 10.970)/(28.868 − 10.970) = 3.830/17.898 = 0.21399
        // Mp = 240×2.0e6/1e6 = 480.0; 0.7FySx = 0.7×240×1.7e6/1e6 = 285.6
        // Mn = 480 − (480−285.6)×0.21399 = 438.41 kN.m
        val mn = engine.localBucklingMn(noncompactFlange, SteelGrade.ST37)
        assertEquals(438.41, mn, 0.05)

        val result = engine.designBeam(
            Mu = 300.0, Vu = 50.0, w_LL = 10.0, span = 8000.0,
            section = noncompactFlange, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Noncompact"))
        // φMn = 0.9 × 438.41 = 394.6 ≥ Mu 300 → safe; reduction implemented, so no NOT ASSESSED
        assertTrue(result.momentCheck.isSafe)
        assertTrue(result.assessmentComplete)
        assertTrue(result.codeNotes.any { it.contains("F3-1/F3-2") })
    }

    @Test
    fun `slender web uses F5 with Rpg - no flag`() {
        // λw = 243.75 > λrw = 164.54 → slender web; λf = 7.84 ≤ λpf → compact flange.
        // aw = (1950×8)/(400×25) = 1.56 ≤ 10
        // Rpg = 1 − (1.56/(1200 + 300×1.56))×(243.75 − 164.545) = 1 − 0.07407 = 0.92593 (F5-6)
        // Mn = Rpg×Fy×Sx = 0.92593×240×2.6e6/1e6 = 577.78 kN.m (F5-1)
        val rpg = engine.webRpg(slenderWeb, SteelGrade.ST37)
        assertEquals(0.92593, rpg, 1e-4)
        val mn = engine.localBucklingMn(slenderWeb, SteelGrade.ST37)
        assertEquals(577.78, mn, 0.05)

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
        // rts² = √(Iy×Cw)/Sx = √(7.629e17)/557000 = 8.7344e8/557000 = 1568.12 → rts = 39.600 mm
        // Lp = 1.76×33.5×28.8675 = 1702.0 mm
        // J/(Sx×h0) = 201000/(557000×289.3) = 1.24736e-3; 0.7Fy/E = 8.4e-4
        // Lr = 1.95×39.600×1190.476×√(1.24736e-3 + √(1.5559e-6 + 4.7699e-6))
        //    = 91928.6 × 0.061339 = 5639.6 mm
        // Lb = 4000 mm: t = (4000−1702.0)/(5639.6−1702.0) = 0.58360
        // Mn = 1.0×(150.72 − (150.72−93.576)×0.58360) = 117.37 kN.m
        // Exercised through the public checkBeamMoment (calculateLtbCapacity is private):
        // φMn = 0.85 × 117.37 = 99.77 (ECP 205-LRFD φb = 0.85, Al-Azhar CERM Table 5,
        // printed p.254; AISC's 0.90 would give 105.6); details carry "Mn = 117.4".
        val moment = engine.checkBeamMoment(
            Mu = 95.0, section = ipe300, grade = SteelGrade.ST37, Lb = 4000.0, Cb = 1.0
        )
        assertTrue(moment.details.contains("Mn = 117.4"))
        assertTrue(moment.isSafe) // φMn = 99.8 ≥ Mu = 95
    }

    @Test
    fun `shear uses kv 5_34`() {
        // web λw = 278.6/3.87 = 72.0; limit1 = 1.10×√(5.34×200000/240) = 1.10×66.708 = 73.379
        // 72.0 ≤ 73.379 → Cv = 1.000 (with the old k = 5.0 the limit was 71.00 → Cv = 0.986)
        val slenderShearWeb = ipe300.copy(tw = 3.87)
        val shear = engine.checkBeamShear(100.0, slenderShearWeb, SteelGrade.ST37)
        assertTrue(shear.details.contains("Cv = 1.000"))
    }
}
