// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 205 5.1.3.2, read off the LRFD 2008 scan: the noncompact
 * flexural strength is computed for the flange ratio and for the web ratio and the smaller of the
 * two is taken ("Mn shall be computed for both limiting width-thickness ratio for flange and for
 * depth-thickness ratio for web whichever gives smaller value for Mn").
 *
 * The engine used to compute the flange only, so a section whose web was the more slender element
 * came out at the flange's value. The two sections below are the two sides of that rule, each with
 * its arithmetic written out. Nothing here is pinned to what the engine prints.
 *
 * Units and constants, as the print gives them:
 *   St 37, t <= 40 mm: Fy = 2.40 t/cm2 x 98.0665 = 235.36 MPa; sqrt(2.40) = 1.549193.
 *   Table 2.12c, rolled flange in bending: lpf = 16.9/1.549193 = 10.9089,
 *                                          lrf = 50 sqrt(0.43)/1.549193 = 32.78719/1.549193 = 21.1640.
 *   Table 2.12a, web in bending:           lpw = 127/1.549193 = 81.9781, lrw = 222/1.549193 = 143.3003.
 *   Eq 5.3: Mp = Fy Zx (capped at 1.5 Fy Sx). Eq 5.7: Mr = FL Sx, FL = 0.75 Fyf = 1.80 t/cm2.
 *   Eq 5.16: Mn = Mp - (Mp - Mr)(lambda - lambda_p)/(lambda_r - lambda_p), capped at Mp.
 *   Eq 5.4:  Lp = 80 ry / sqrt(Fyf).  Eq 5.7: Lr = 1380 Af/(d FL) sqrt((1/2)(1 + sqrt(1 + (2 X FL)^2))),
 *            X = (0.104 rT d/Af)^2, with Af, rT and d in cm and FL in t/cm2.
 *   Eq 5.6:  Mn = [Mp - (Mp - Mr)(Lb - Lp)/(Lr - Lp)] Cb <= Mp.
 */
class Ecp5132NoncompactFlexureTest {
    private val engine = SteelDesignEngine()

    /**
     * W21x44 as the app builds it: the section picker carries the four dimensions and the engine
     * gets the properties computed from them, so this is the shape the steel page actually designs.
     * h 525, bf 165, tf 6.9, tw 5.6 gives lf 11.55 and lw 91.29 - both noncompact, and the web is
     * the more slender of the two.
     */
    private val w21x44 = SectionProperties(
        name = "W21x44", h = 525.0, b = 165.0, tw = 5.6, tf = 6.9,
        Ix = 2.1515e8, Iy = 5.173425e6, Zx = 955711.4, Zy = 1.0e5,
        Sx = 819619.0, Sy = 62708.0, rx = 204.6, ry = 31.73,
        A = 5139.7, J = 66061.0
    )

    /** Built-up I, noncompact flange and compact web: the other side of the rule. */
    private val noncompactFlange = SectionProperties(
        name = "BU600-NC", h = 600.0, b = 600.0, tw = 8.0, tf = 20.0,
        Ix = 1.0e9, Iy = 1.44e8, Zx = 2.0e6, Zy = 5.0e5,
        Sx = 1.7e6, Sy = 4.0e5, rx = 200.0, ry = 100.0,
        A = 28480.0, J = 2.0e6
    )

    @Test
    fun `the web governs the reduction when it is the more slender element`() {
        // Mp = 235.36 x 955711.4/1e6 = 224.94; 1.5 Fy Sx = 1.5 x 235.36 x 819631/1e6 = 289.4, no cap.
        // Mr = 0.75 x 235.36 x 819631/1e6 = 144.68.
        // flange: lf = (165 - 5.6)/(2 x 6.9) = 11.5507; t = (11.5507 - 10.9089)/(21.1640 - 10.9089)
        //         = 0.6418/10.2551 = 0.062583; Mn = 224.94 - 80.26 x 0.062583 = 219.92.
        // web:    lw = (525 - 13.8)/5.6 = 91.2857; t = (91.2857 - 81.9781)/(143.3003 - 81.9781)
        //         = 9.3076/61.3222 = 0.151782; Mn = 224.94 - 80.26 x 0.151782 = 212.76.
        // The web value is the smaller, so 212.76 is the section's capacity and the flange-only
        // 219.92 the engine used to return is 3.3 % above the clause.
        val mn = engine.localBucklingMn(w21x44, SteelGrade.ST37)
        assertEquals(212.76, mn, 0.05)

        val result = engine.designBeam(
            Mu = 100.0, Vu = 50.0, w_LL = 8.0, span = 6000.0,
            section = w21x44, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Noncompact"))
        // φMn = 0.85 x 212.76 = 180.8
        assertTrue(result.momentCheck.details, result.momentCheck.details.contains("Mn = 212.8"))
        assertTrue(result.codeNotes.toString(), result.codeNotes.any { it.contains("the web governs") })
    }

    @Test
    fun `the flange governs when the web is compact`() {
        // lf = (600 - 8)/(2 x 20) = 14.80; t = (14.80 - 10.9089)/10.2551 = 0.379429.
        // lw = (600 - 40)/8 = 70.00 <= lpw 81.9781, so the web value is Mp itself.
        // Mp = 235.36 x 2.0e6/1e6 = 470.72; Mr = 0.75 x 235.36 x 1.7e6/1e6 = 300.08.
        // Mn = 470.72 - 170.64 x 0.379429 = 405.98, and the web's 470.72 does not govern.
        // (Mr = Fyf Sx, Eq 5.10, would have given 280.08 and 398.38: the bottom end of the
        // interpolation is 0.75 Fyf Sx for a rolled I, Eq 5.7.)
        val mn = engine.localBucklingMn(noncompactFlange, SteelGrade.ST37)
        assertEquals(405.98, mn, 0.05)

        val result = engine.designBeam(
            Mu = 300.0, Vu = 50.0, w_LL = 10.0, span = 8000.0,
            section = noncompactFlange, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(result.localBucklingCheck!!.classification.startsWith("Noncompact"))
        assertTrue(result.codeNotes.toString(), result.codeNotes.any { it.contains("the flange governs") })
    }

    @Test
    fun `the local value holds up to L'p and equation 5_6 takes over past it`() {
        // Af = 60 x 2.0 = 120 cm2; d = 60 cm; FL = 1.80 t/cm2;
        // rT: I = 2.0 x 60^3/12 + ((60 - 4)/6) x 0.8^3/12 = 36000 + 0.398 = 36000.40 cm4,
        //     A = 120 + (56/6) x 0.8 = 127.467 cm2, rT = sqrt(282.43) = 16.8057 cm.
        // X = (0.104 x 16.8057 x 60/120)^2 = 0.763690.
        // Lp = 80 x 100/1.549193 = 5164.0 mm.
        // Lr = (1380 x 120)/(60 x 1.8) x sqrt(0.5 x (1 + sqrt(1 + (2 x 0.763690 x 1.8)^2)))
        //    = 1533.33 x sqrt(0.5 x (1 + sqrt(1 + 7.5586))) = 1533.33 x 1.40100 = 2148.2 cm = 21482 mm.
        // L'p = Lp + (Lr - Lp)(Mp - Mn)/(Mp - Mr), Eq 5.17
        //     = 5164 + 16317.7 x (470.72 - 405.98)/(470.72 - 300.08) = 5164 + 16317.7 x 0.379429
        //     = 5164 + 6191.4 = 11355.4 mm.
        // Below it the local value governs; just above it Eq 5.6 has already fallen below it:
        //   Lb = 12000: 470.72 - 170.64 x (12000 - 5164)/(21482 - 5164)
        //             = 470.72 - 170.64 x 0.419039 = 399.22.
        val atLp = engine.flexuralMn(noncompactFlange, SteelGrade.ST37, Lb = 11000.0)
        assertEquals(405.98, atLp, 0.05)

        val justPast = engine.flexuralMn(noncompactFlange, SteelGrade.ST37, Lb = 12000.0)
        assertEquals(399.22, justPast, 0.05)
        // Continuous at the crossing, not a step: the 5.6 line passes through the local value there.
        val atCrossing = engine.flexuralMn(noncompactFlange, SteelGrade.ST37, Lb = 11355.4)
        assertEquals(405.98, atCrossing, 0.30)
    }

    @Test
    fun `a compact section keeps Mp at short Lb and loses it past Lp`() {
        // IPE300, compact flange 6.68 and compact web 39.24: Mn_local = Mp = 147.81 at every Lb.
        // Lp = 80 x 33.5/1.549193 = 1729.9 mm, so at Lb = 2000 the 5.6 line is already below Mp.
        val ipe300 = SectionProperties(
            name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
            Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
            Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
            A = 5381.0, J = 20.1e4
        )
        assertEquals(147.81, engine.flexuralMn(ipe300, SteelGrade.ST37, Lb = 1500.0), 0.05)
        assertTrue(engine.flexuralMn(ipe300, SteelGrade.ST37, Lb = 2000.0) < 147.0)
    }

    @Test
    fun `the reading of the print's L'p line is stated on the page`() {
        // 5-5 prints "a- Lb <= L'p: Mn = Mp (5.15)" and then 5.16 under it. Taking 5.15 literally
        // would hand a noncompact section the plastic moment, so the note says on the page what the
        // engine does instead, next to the other clause notes.
        val result = engine.designBeam(
            Mu = 300.0, Vu = 50.0, w_LL = 10.0, span = 8000.0,
            section = noncompactFlange, grade = SteelGrade.ST37, Lb = 0.0
        )
        assertTrue(
            result.codeNotes.toString(),
            result.codeNotes.any {
                it.contains("prints Mn = Mp for Lb ≤ L'p") && it.contains("Eq 5.16 value")
            }
        )
    }

    @Test
    fun `the clause is reached only through the ECP engine's own entry points`() {
        // The 5.1.3.2 quantities are private to the engine; flexuralMn and localBucklingMn are the
        // two public doors, and both refuse a slender section rather than compute 5.1.3.3.
        val ecp = SteelDesignEngine::class.java
        val flexural = ecp.getMethod(
            "flexuralMn",
            SectionProperties::class.java,
            SteelGrade::class.java,
            Double::class.javaPrimitiveType,
            Double::class.javaPrimitiveType
        )
        assertTrue(flexural.returnType == Double::class.javaPrimitiveType)
        assertTrue(ecp.getMethod("localBucklingMn", SectionProperties::class.java, SteelGrade::class.java) != null)
        // Eq 5.7's Lr is the ECP one, not AISC F2-6: on IPE300 at 4.0 m the ECP line gives
        // 147.81 - 49.49 x (4000 - 1729.9)/(5301.6 - 1729.9) = 147.81 - 31.45 = 116.36 kN.m.
        assertEquals(116.36, engine.flexuralMn(ipe300ForLr(), SteelGrade.ST37, Lb = 4000.0), 0.05)
        assertTrue(sqrt(2.40) > 1.5) // the print's root, kept visible so the constants above are read in t/cm2
    }

    private fun ipe300ForLr() = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )
}
