package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D finding #21: ECP steel pages used AISC phi = 0.90 for all member checks.
 * ECP 205-LRFD (2008): flexure 0.85, compression 0.80, tension yield 0.85,
 * fracture 0.70 (not AISC's 0.90).
 * Sources, read off the code text (ECP 205 LRFD, 1st edition 2008, decree 359/2007):
 * §5.1.2 printed 5-2 (phi_b = 0.85); §4.2.1 printed 4-1 (phi_c = 0.80); §3.1.1 printed
 * 3-1 (tension 0.85 yield / 0.70 fracture); §5.2.2 printed 5-7 (phi_v = 0.85). The
 * journal paper and the GitHub implementation this KDoc used to cite are no longer the
 * basis for any number here.
 * Effect of the bug: ECP capacities overstated ~6% (flexure) to 12.5% (compression).
 *
 * The factors are asserted through the engine's public checks rather than by
 * reflecting on the private `const` fields: a `const val` is inlined by the compiler
 * and emitted as a static field on SteelDesignEngine itself, not on the Companion, so
 * the previous `SteelDesignEngine.Companion::class.java.getDeclaredField(...)` lookup
 * threw NoSuchFieldException in CI instead of testing anything.
 */
class EcpSteelPhiTest {

    /** IPE300 — the section the other steel tests use. */
    private val ipe300 = SteelDesignEngine.SectionProperties(
        name = "IPE 300",
        h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6,
        Zx = 5.571e5, Zy = 8.05e4,
        Sx = 5.571e5, Sy = 8.05e4,
        rx = 124.9, ry = 33.5,
        A = 5380.0, J = 3.09e5
    )

    @Test
    fun bendingPhiIs085() {
        // checkBeamCapacity: Mn = Fy·Zx = 240 × 500 000 / 1e6 = 120.0 kN.m
        // φb = 0.85 → φMn = 102.0 kN.m (AISC's 0.90 would give 108.0)
        val r = SteelDesignEngine().checkBeamCapacity(mu = 85.0, fy = 240.0, zx = 500.0)
        assertEquals(85.0 / 102.0, r.utilizationRatio, 1e-9)
        assertTrue("φMn must be 0.85×120 = 102.0, got: ${r.details}", r.details.contains("φMn = 102.0"))
    }

    @Test
    fun compressionPhiIs080() {
        // λ = K·L/ry = 3000/33.5 = 89.552
        // St 37, thickest element 10.7 mm, so ECP 205 LRFD Table 1.1 gives Fy = 2.40 t/cm2 = 235.3596 MPa
        // E = 205,939 MPa (ECP 205 LRFD 1.3.2: 2100 t/cm2, the code's number)
        // Fe = π²E/λ² = 253.446 MPa; lambda_c = sqrt(235.3596/253.446) = 0.963659
        // Fcr = Fy (1 - 0.384 lambda_c²) = 151.4311 MPa   (ECP 205 LRFD §4.2.1, Eq. 4.2, printed 4-1)
        // φPn = 0.80 × 151.4311 × 5380/1000 = 651.7593 kN
        // This replaces AISC's 0.658^(Fy/Fe) Fy = 159.562 MPa, which gave 686.755 kN: the AISC
        // curve overstated an ECP column by 5.4 per cent at this slenderness, and by far more above it.
        val r = SteelDesignEngine().checkColumnCompression(
            Pu = 343.4, section = ipe300, grade = SteelDesignEngine.SteelGrade.ST37,
            K = 1.0, L = 3000.0
        )
        assertEquals(343.4 / 651.7593, r.axialCheck.utilizationRatio, (343.4 / 651.7593) * 1e-5)
        assertTrue("φPn must be 0.80 × 151.4311 × 5.38 = 651.8, got: ${r.axialCheck.details}",
            r.axialCheck.details.contains("φPn=651.8"))
    }

    @Test
    fun shearPhiIs085AndWebAreaIsTheOverallDepth() {
        // ECP 205 §5.2.1 (printed 5-7): Aw = overall depth d x tw = 300 x 7.1 = 2130 mm2.
        // ECP 205 §5.2.2 (printed 5-7): design shear strength of unstiffened webs is phi_v Vn with
        // phi_v = 0.85, and Vn = 0.6 Fyw Aw while h/tw is under the inelastic limit.
        // Fy = 235.36 MPa for St37 at tf = 10.7 mm (ECP 205 LRFD Table 1.1: 2.40 t/cm2).
        // h/tw = (300 - 2x10.7)/7.1 = 39.24 against a limit of 75.19, so Cv = 1.0.
        // Vn = 0.6 x 235.36 x 2130 / 1000 = 300.790 kN
        // phiVn = 0.85 x 300.790 = 255.672 kN
        // Before this correction the app gave 0.90 x 0.6 x 235.36 x 1978.06 / 1000 = 251.40 kN, so the
        // code-correct capacity is 1.7% higher: the phi was 5.9% high and the web area 7.1% low.
        val r = SteelDesignEngine().checkBeamShear(
            Vu = 200.0, section = ipe300, grade = SteelDesignEngine.SteelGrade.ST37
        )
        assertEquals(200.0 / 255.672, r.utilizationRatio, (200.0 / 255.672) * 1e-5)
        assertTrue("phiVn must be 0.85 x 300.79 = 255.7 kN, got: ${r.details}", r.details.contains("φVn = 255.7"))
        assertTrue("Aw must be d x tw = 2130 mm2, got: ${r.details}", r.details.contains("Aw = 2130"))
    }
}
