package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * C-62: ECP 203-2025 §4-3-1 flat-slab deflection (printed pp.4-60..4-66 of the scan).
 * Expected values hand-computed from the printed equations:
 *  Ie Eq 4-70 (p.4-60); Mcr = fctr·Ig/yt with fctr = 0.6√fcu, Eqs 4-71-a/b (p.4-61);
 *  long-term α = ξ/(1+50μ') = 2.0 (ξ = 2.0 ≥5yr, μ' = 0), Eq 4-73 (p.4-62);
 *  total limit L/250, Eq 4-74 (p.4-63); Ec = 4400√fcu (§4-1-1-1).
 * Per 1-m strip; all loads taken as sustained (conservative).
 *
 * Common case: fcu = 30 → Ec = 24099.79 MPa; t = 200 → Ig = 6.6667e8 mm4/m;
 * fctr = 3.2863 MPa → Mcr = 21.909 kN.m/m.
 */
class ECPFlatSlabDeflectionTest {

    private lateinit var slab: ECPFlatSlab

    @Before
    fun setup() {
        slab = ECPFlatSlab()
    }

    @Test
    fun `uncracked section uses gross inertia and passes L-250`() {
        // Ma = 15 < Mcr = 21.909 → Ie = Ig
        // immediate = 5·15e6·6000² / (48·24099.79·6.6667e8) = 3.501 mm
        // longTerm = (1+2.0)·3.501 = 10.503 mm; allowable = 6000/250 = 24 mm
        val r = slab.checkDeflection(
            span = 6000.0, slabThickness = 200.0, fcu = 30.0, fy = 420.0,
            serviceMoment = 15.0, effectiveDepth = 169.0, providedAs = 1000.0
        )
        assertEquals(3.5011, r.immediate, 0.01)
        assertEquals(10.5032, r.longTerm, 0.01)
        assertEquals(24.0, r.allowable, 1e-9)
        assertTrue(r.isSafe)
        assertEquals(0.4376, r.ratio, 0.001)
    }

    @Test
    fun `cracked section uses effective inertia Eq 4-70 and fails L-250`() {
        // Ma = 40 > Mcr: (Mcr/Ma)³ = 0.16432
        // n = 200000/24099.79 = 8.2988; n·As = 8298.8; cracked axis x = (-nAs + sqrt(nAs² + 2·1000·nAs·d))/1000 = 45.31 mm
        // Icr = 1000·x³/3 + nAs·(d - x)² = 1.5797e8 (below Ig)
        // Ie = 0.16432·6.6667e8 + 0.83568·1.5797e8 = 2.4156e8
        // immediate = 5·40e6·6000² / (48·24099.79·2.4156e8) = 25.766 mm; longTerm = 77.299 mm
        val r = slab.checkDeflection(
            span = 6000.0, slabThickness = 200.0, fcu = 30.0, fy = 420.0,
            serviceMoment = 40.0, effectiveDepth = 169.0, providedAs = 1000.0
        )
        assertEquals(25.7664, r.immediate, 0.01)
        assertEquals(77.2992, r.longTerm, 0.03)
        assertEquals(24.0, r.allowable, 1e-9)
        assertFalse(r.isSafe)
        assertEquals(3.2208, r.ratio, 0.001)
    }

    @Test
    fun `zero service moment gives zero deflection and passes`() {
        val r = slab.checkDeflection(
            span = 5000.0, slabThickness = 180.0, fcu = 25.0, fy = 400.0,
            serviceMoment = 0.0, effectiveDepth = 149.0, providedAs = 800.0
        )
        assertEquals(0.0, r.immediate, 1e-12)
        assertEquals(0.0, r.longTerm, 1e-12)
        assertEquals(20.0, r.allowable, 1e-9)
        assertTrue(r.isSafe)
    }

    @Test
    fun `long-term multiplier is 1 + alpha with xi 2-0 and no compression steel`() {
        // Eq 4-73 (printed p.4-62): α = ξ/(1+50μ') = 2.0/(1+0) → total = 3 × immediate
        val r = slab.checkDeflection(
            span = 6000.0, slabThickness = 200.0, fcu = 30.0, fy = 420.0,
            serviceMoment = 15.0, effectiveDepth = 169.0, providedAs = 1000.0
        )
        // Eq 4-73: alpha = xi/(1 + 50 mu') = 2.0/(1 + 0) = 2.0, so the long-term deflection is (1 + alpha) times
        // the immediate one, 3.0 x. The immediate term is the engine's number and is not pinned in this test.
        assertEquals(3.0, r.longTerm / r.immediate, 1e-9)
    }
}
