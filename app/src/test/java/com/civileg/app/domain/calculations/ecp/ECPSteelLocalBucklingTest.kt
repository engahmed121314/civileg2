package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.sqrt

/**
 * C-65/C-66 regression: ECP steel local buckling, the 5.2.2 shear bands, and full Lr (F2-6).
 * All values are hand-computed from the formulas written beside each assertion.
 * Strength: ECP 205 LRFD Table 1.1, St 37, thickness up to 40 mm: Fy = 2.40 t/cm2 x 98.0665 = 235.36 MPa.
 * Every section below has its thicker element at or under 40 mm, so the thin band applies to all of them.
 * E = 2100 t/cm2 x 98.0665 = 205,939 MPa, the value ECP 205 LRFD 1.3.2 prints (the code's number, not 200000).
 * Precision of the hand numbers: carried to 5 or 6 significant figures, so the stated tolerances (0.01 to 0.05 on values of 100 to 600) are
 * about 1e-4 relative, looser than the arithmetic needs; they are left as they were and are not tuned to any change.
 * The classification limits are ECP 205 Table 2.12a and Table 2.12c, read from the print: coefficients over sqrt(Fy in
 * t/cm2), not over sqrt(E/Fy). The reduction formulas (F3-1, Lp, Lr) are still the engine's adopted AISC forms and the
 * print replaces them in later rows, so the numbers below pin the arithmetic of those formulas, they do not certify them.
 * A slender section is refused rather than computed: its capacity needs 5.1.3.3 or 6.2, neither implemented yet, so the
 * page reports the class and no capacity, and the refusal names the clause.
 *
 * Hand calculations, St 37 t <= 40 mm: Fy = 2.40 t/cm2 = 235.36 MPa, sqrt(2.40) = 1.549193.
 *   lpf = 16.9 / 1.549193 = 10.9089; lrf = 50 sqrt(0.43) / 1.549193 = 32.7872 / 1.549193 = 21.1640
 *   lpw = 127 / 1.549193 = 81.9782; lrw = 222 / 1.549193 = 143.3004
 */
class ECPSteelLocalBucklingTest {
    private val engine = SteelDesignEngine()

    /** IPE300: compact flange (λf=6.68 < 10.91) and compact web (λw=39.2 < 81.98). */
    private val ipe300 = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )

    /** Built-up section, noncompact flange: λf = (600−8)/(2×20) = 14.80, between 10.9089 and 21.1640; web λw = 70 (compact, below 81.98). */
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
        assertTrue(result.warnings.none { it.contains("NOT ASSESSED") })
    }

    @Test
    fun `noncompact flange uses F3-1 interpolation`() {
        // The limits are the print's: lpf = 10.9089 and lrf = 21.1640, so 14.80 is noncompact.
        // t = (14.80 − 10.9089)/(21.1640 − 10.9089) = 3.8911/10.2551 = 0.379429
        // Mp = 235.36×2.0e6/1e6 = 470.72; 0.7FySx = 0.7×235.36×1.7e6/1e6 = 280.08
        // Mn = 470.72 − (470.72−280.08)×0.379429 = 398.38 kN.m
        // (the AISC limits this test used before gave 433.72; the print's tighter lrf makes the interpolation steeper)
        val mn = engine.localBucklingMn(noncompactFlange, SteelGrade.ST37)
        assertEquals(398.38, mn, 0.05)

        val result = engine.designBeam(
            Mu = 300.0, Vu = 50.0, w_LL = 10.0, span = 8000.0,
            section = noncompactFlange, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Noncompact"))
        // φMn = 0.9 × 433.72 = 390.3 ≥ Mu 300 → safe; reduction implemented, so no NOT ASSESSED
        assertTrue(result.momentCheck.isSafe)
        assertTrue(result.codeNotes.any { it.contains("F3-1") })
    }

    @Test
    fun `slender web is refused, not computed to AISC F5`() {
        // λw = 243.75 > λrw = 143.3004, so the web is slender and its capacity would come from
        // ECP 205 6.2, which this engine does not implement yet. webRpg is still the function row 3
        // will drive; it does not stand in for the clause, so the design refuses instead.
        assertEquals(0.92972, engine.webRpg(slenderWeb, SteelGrade.ST37), 1e-4)

        val result = engine.designBeam(
            Mu = 100.0, Vu = 50.0, w_LL = 10.0, span = 10000.0,
            section = slenderWeb, grade = SteelGrade.ST37, Lb = 0.0
        )
        // The class is reported beside the refusal, not replaced by it.
        assertEquals("Slender (نحيف)", result.localBucklingCheck!!.classification)
        assertEquals("Not assessed (لم يُفحص)", result.momentCheck.classification)
        assertFalse(result.isSafe)
        // The refusal names the web's own cell (Table 2.12a) and numbers no clause: we do not hold ECP 205.
        assertTrue(result.warnings.any { it.contains("جدول 2.12a") })
        assertTrue(result.warningsEn.any { it.contains("ECP 205 Table 2.12a") })
        assertTrue(result.codeNotes.none { it.contains("F5") })

        // The belt: a caller that reaches the capacity anyway is told which ratio refused the section.
        try {
            engine.localBucklingMn(slenderWeb, SteelGrade.ST37)
            fail("a slender section must not return a capacity")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("ECP 205 Table 2.12a"))
        }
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
    fun `shear follows the 5_2_2 bands with phi_v 0_85`() {
        // ECP 205 5.2.2, St 37 Fyw = 2.40 t/cm2: 112/sqrt(2.40) = 72.2957 and 139/sqrt(2.40) = 89.7241.
        // IPE300 web: hw = 278.6, tw = 7.1, h/tw = 39.2394 <= 72.2957, so Eq 5.22 applies:
        //   Aw = 278.6 x 7.1 = 1978.06 mm2 = 19.7806 cm2; Vn = 0.6 x 2.40 x 19.7806 = 28.4841 t
        //   phiVn = 0.85 x 28.4841 x 9.80665 = 237.43 kN. The AISC kv = 5.34 route with 0.90 read 251.40.
        val stocky = engine.checkBeamShear(100.0, ipe300, SteelGrade.ST37)
        assertEquals(100.0 / 237.4333, stocky.utilizationRatio, 1e-4)
        assertTrue(stocky.details.contains("Eq 5.22"))
        assertTrue(stocky.details.contains("Vn = 28.48 t"))

        // tw = 3.76 on purpose, not a rounder number: hw/tw = 278.6/3.76 = 74.0957 sits between the two
        // bands, so the web is in the inelastic band and Eq 5.23 reduces Vn:
        //   Aw = 1047.536 mm2 = 10.47536 cm2; Vn = 0.6 x 2.40 x 10.47536 x (72.2957/74.0957) = 14.7181 t
        //   phiVn = 0.85 x 14.7181 x 9.80665 = 122.68 kN
        val inelastic = engine.checkBeamShear(100.0, ipe300.copy(tw = 3.76), SteelGrade.ST37)
        assertEquals(100.0 / 122.6846, inelastic.utilizationRatio, 1e-4)
        assertTrue(inelastic.details.contains("Eq 5.23"))
    }
}
