package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * As = T / (fy / gamma_s), with the expected numbers worked out by hand from the clause rather than taken from the
 * engine: 300 kN at fy = 400 MPa and gamma_s = 1.15 is fs = 347.826 MPa and As = 862.5 mm2.
 */
class TensionMemberDesignTest {

    @Test
    fun `the steel is the tension over the design stress`() {
        val r = TensionMemberDesign.steelArea(designTensionKn = 300.0, fyMpa = 400.0)
        assertNotNull(r)
        assertEquals(400.0 / 1.15, r!!.fsMpa, 1e-9)
        assertEquals(862.5, r.asRequiredMm2, 1e-9)
    }

    @Test
    fun `a different material factor moves the steel and nothing else`() {
        val r = TensionMemberDesign.steelArea(300.0, 400.0, gammaS = 1.0)!!
        assertEquals(400.0, r.fsMpa, 1e-9)
        assertEquals(750.0, r.asRequiredMm2, 1e-9)
    }

    @Test
    fun `a stronger bar needs less steel`() {
        val a = TensionMemberDesign.steelArea(300.0, 400.0)!!
        val b = TensionMemberDesign.steelArea(300.0, 500.0)!!
        assertEquals(true, b.asRequiredMm2 < a.asRequiredMm2)
        assertEquals(300.0 * 1000.0 / (500.0 / 1.15), b.asRequiredMm2, 1e-9)
    }

    /** A refusal is not a zero: a member that is not in tension must not come back with a bar area. */
    @Test
    fun `no tension is refused rather than designed as zero`() {
        assertNull(TensionMemberDesign.steelArea(0.0, 400.0))
        assertNull(TensionMemberDesign.steelArea(-120.0, 400.0))
    }

    // ── The concrete beside the steel ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the concrete bracket is twenty to fifty times the steel`() {
        val r = TensionMemberDesign.concreteAreaRange(862.5)!!
        assertEquals(17250.0, r.minMm2, 1e-9)
        assertEquals(43125.0, r.maxMm2, 1e-9)
    }

    @Test
    fun `a section is placed against the bracket and not against a chosen value`() {
        assertEquals(
            TensionMemberDesign.ConcreteAreaVerdict.Below,
            TensionMemberDesign.concreteAreaVerdict(acMm2 = 17000.0, asMm2 = 862.5)
        )
        assertEquals(
            TensionMemberDesign.ConcreteAreaVerdict.InRange,
            TensionMemberDesign.concreteAreaVerdict(acMm2 = 30000.0, asMm2 = 862.5)
        )
        assertEquals(
            TensionMemberDesign.ConcreteAreaVerdict.Above,
            TensionMemberDesign.concreteAreaVerdict(acMm2 = 50000.0, asMm2 = 862.5)
        )
        // The bounds themselves are inside the bracket, not outside it.
        assertEquals(
            TensionMemberDesign.ConcreteAreaVerdict.InRange,
            TensionMemberDesign.concreteAreaVerdict(acMm2 = 17250.0, asMm2 = 862.5)
        )
        assertEquals(
            TensionMemberDesign.ConcreteAreaVerdict.InRange,
            TensionMemberDesign.concreteAreaVerdict(acMm2 = 43125.0, asMm2 = 862.5)
        )
    }

    @Test
    fun `a bracket needs steel to be built from`() {
        assertNull(TensionMemberDesign.concreteAreaRange(0.0))
        assertNull(TensionMemberDesign.concreteAreaRange(-5.0))
        assertNull(TensionMemberDesign.concreteAreaVerdict(30000.0, 0.0))
        assertNull(TensionMemberDesign.concreteAreaVerdict(0.0, 862.5))
    }

    @Test
    fun `an input that cannot produce a stress is refused`() {
        assertNull(TensionMemberDesign.steelArea(300.0, 0.0))
        assertNull(TensionMemberDesign.steelArea(300.0, 400.0, gammaS = 0.0))
        assertNull(TensionMemberDesign.steelArea(Double.NaN, 400.0))
    }
}
