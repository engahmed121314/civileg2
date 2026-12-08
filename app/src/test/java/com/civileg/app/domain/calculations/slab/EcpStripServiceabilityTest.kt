package com.civileg.app.domain.calculations.slab

import com.civileg.app.domain.calculations.slab.EcpStripServiceability.AttachedElements
import com.civileg.app.domain.calculations.slab.EcpStripServiceability.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Independent hand checks (a separate Python calculation of ECP 203-2025 Eqs 4-70..4-80) for a 1 m strip,
 * h 200, d 170, As 1000, Ec 25000, Es 200000, fcu 30, span 6000: x 44.7636, Icr 1.55372e8, Mcr 21.9089 kN.m.
 */
class EcpStripServiceabilityTest {
    private fun input(
        dead: Double = 4.0, live: Double = 2.0, span: Double = 6000.0, steel: Double = 1000.0, fraction: Double = 0.5,
        horizon: Duration = Duration.FIVE_YEARS_OR_MORE, attached: AttachedElements = AttachedElements.NONE,
        finishes: Duration? = null, asc: Double = 0.0, dc: Double? = null
    ) = EcpStripServiceability.Input(span, 1000.0, 200.0, 170.0, steel, asc, dc, 25000.0, 200000.0, 30.0, 420.0, dead, live, fraction, horizon, attached, finishes)

    @Test fun sectionPropertiesMatchHand() {
        val r = EcpStripServiceability.calculate(input())
        assertEquals(44.7636, r.neutralAxisMm, 1e-3)
        assertEquals(1.55372e8, r.crackedInertiaMm4, 2e3)
        assertEquals(21.9089, r.crackingMomentKnm, 1e-3)
    }

    @Test fun immediateAndLongTermMatchHand() {
        val r = EcpStripServiceability.calculate(input())
        assertEquals(4.05, r.dead.deflectionMm, 1e-6)          // M 18 < Mcr, gross section
        assertEquals(4.2855e8, r.totalImmediate.effectiveInertiaMm4, 1e5)
        // total immediate = dead 4.05 + live-only 5.4005 = 9.4505 mm
        assertEquals(9.4505, r.totalImmediate.deflectionMm, 1e-3)
        assertEquals(5.3792, r.sustained.deflectionMm, 1e-3)
        assertEquals(2.0 * 5.3792, r.additionalLongTermMm, 2e-3)
        // 9.4505 + 2 x 5.3792 = 20.2089 mm: the long-term part is twice the sustained deflection
        assertEquals(20.2089, r.totalMm, 2e-3); assertTrue(r.passes)
        // 9.4505 - 4.05 = 5.4005 mm
        assertEquals(5.4005, r.liveOnlyMm, 1e-3)
    }

    @Test fun totalLimitIsSpanOver250() {
        val r = EcpStripServiceability.calculate(input())
        assertEquals(24.0, r.totalLimitMm, 1e-9)
        assertTrue(r.totalMm < r.totalLimitMm)
    }

    @Test fun loadChangeChangesDeflectionNonlinearly() {
        val a = EcpStripServiceability.calculate(input(live = 2.0)).totalImmediate.deflectionMm
        val b = EcpStripServiceability.calculate(input(live = 5.0)).totalImmediate.deflectionMm
        assertEquals(25.707, b, 5e-3) // q 9: M 40.5, Ie 2.3631e8
        assertTrue(b / a > 9.0 / 6.0)
    }

    @Test fun spanAndSteelAndHorizonChangeResult() {
        val base = EcpStripServiceability.calculate(input())
        assertTrue(EcpStripServiceability.calculate(input(span = 7000.0)).totalMm > base.totalMm)
        assertTrue(EcpStripServiceability.calculate(input(steel = 1500.0)).totalMm < base.totalMm)
        assertTrue(EcpStripServiceability.calculate(input(horizon = Duration.THREE_MONTHS)).totalMm < base.totalMm)
        assertTrue(EcpStripServiceability.calculate(input(fraction = 0.0)).totalMm < base.totalMm)
    }

    @Test fun compressionSteelReducesLongTerm() {
        val base = EcpStripServiceability.calculate(input())
        val r = EcpStripServiceability.calculate(input(asc = 500.0, dc = 30.0))
        assertEquals(2.0 / (1.0 + 50.0 * 500.0 / (1000.0 * 170.0)), r.alpha, 1e-9)
        assertTrue(r.additionalLongTermMm < base.additionalLongTermMm)
    }

    @Test fun incrementalDeflectionEq480() {
        val r = EcpStripServiceability.calculate(input(attached = AttachedElements.SENSITIVE, finishes = Duration.THREE_MONTHS))
        assertEquals(9.4505, r.incrementalMm!!, 2e-3) // (a1-a2)=1.0: S + live - (S - D) = 5.3792 + 5.4005 - (5.3792 - 4.05)
        assertEquals(12.5, r.incrementalLimitMm!!, 1e-9) // L/480
        val later = EcpStripServiceability.calculate(input(attached = AttachedElements.SENSITIVE, finishes = Duration.TWELVE_MONTHS))
        assertEquals(5.3792 * 0.6 + 5.4005 - (5.3792 - 4.05), later.incrementalMm!!, 3e-3)
        assertTrue(later.incrementalMm!! < r.incrementalMm!!)
        val ns = EcpStripServiceability.calculate(input(attached = AttachedElements.NOT_SENSITIVE, finishes = Duration.THREE_MONTHS))
        assertEquals(6000.0 / 240.0, ns.incrementalLimitMm!!, 1e-9)
        assertEquals(6000.0 / 360.0, ns.liveLimitMm!!, 1e-9)
    }

    @Test fun noAttachedElementsHasNoIncrementalCheck() {
        val r = EcpStripServiceability.calculate(input())
        assertNull(r.incrementalMm); assertNull(r.incrementalLimitMm); assertNull(r.liveLimitMm)
    }

    @Test fun failsWhenLimitExceeded() {
        assertFalse(EcpStripServiceability.calculate(input(live = 5.0)).passes) // 25.7 immediate alone exceeds 24
    }

    @Test fun refusesMissingOrInvalidInputs() {
        fun refused(f: () -> Unit) = try { f(); false } catch (e: IllegalArgumentException) { true }
        assertTrue(refused { EcpStripServiceability.calculate(input(attached = AttachedElements.SENSITIVE, finishes = null)) })
        assertTrue(refused { EcpStripServiceability.calculate(input(asc = 500.0, dc = null)) })
        assertTrue(refused { EcpStripServiceability.calculate(input(fraction = 1.5)) })
        assertTrue(refused { EcpStripServiceability.calculate(input(span = 0.0)) })
        assertTrue(refused { EcpStripServiceability.calculate(input(horizon = Duration.THREE_MONTHS, attached = AttachedElements.SENSITIVE, finishes = Duration.TWELVE_MONTHS)) })
    }
}
