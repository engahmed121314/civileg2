package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Solid slab page input-change test: the numbers the page, the sheet and the PDF print follow the inputs,
 * on all three codes. Every expected value is the hand calculation below, not a number read from the run.
 *
 * One-way cases (long span > 2 x short span, so no two-way table applies): lx = 4 m, ly = 9 m, D = 2.5, L = 3.0 kN/m2.
 *   Factored load wu = fD D + fL L, with fD = 1.4 (ECP 203-2025 3-2-1-1) or 1.2 (ACI 318 / SBC 304 5.3.1), fL = 1.6.
 *   ECP:      wu = 1.4 x 2.5 + 1.6 x 3.0 = 3.5 + 4.8 = 8.3 kN/m2;   Mu = wu lx^2 / 8 = 8.3 x 16 / 8 = 16.6 kN.m/m
 *   SBC, ACI: wu = 1.2 x 2.5 + 1.6 x 3.0 = 3.0 + 4.8 = 7.8 kN/m2;   Mu = 7.8 x 16 / 8 = 15.6 kN.m/m
 * Live load 3.0 -> 5.0:
 *   ECP:      wu = 3.5 + 8.0 = 11.5;  Mu = 11.5 x 16 / 8 = 23.0
 *   SBC, ACI: wu = 3.0 + 8.0 = 11.0;  Mu = 11.0 x 16 / 8 = 22.0
 * Short span 4 m -> 5 m at L = 3.0 (ly = 12 m keeps it one-way, 12 > 10):
 *   ECP:      Mu = 8.3 x 25 / 8 = 25.9375;   SBC, ACI: Mu = 7.8 x 25 / 8 = 24.375;  wu does not move with the span
 * Thickness 150 -> 200 mm: concrete volume = lx x ly x t = 4 x 9 x 0.150 = 5.4 m3 -> 4 x 9 x 0.200 = 7.2 m3.
 * The moment and the load are exact; the steel weight is only asserted not to fall when the load rises, because
 * the bar spacing can sit on a code limit over part of the range.
 */
class SlabInputChangeTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val codes = listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)
    private fun fd(c: DesignCode) = if (c == DesignCode.ECP) 1.4 else 1.2

    private fun solve(c: DesignCode, lx: Double = 4.0, ly: Double = 9.0, live: Double = 3.0, t: Double = 150.0) =
        engine.designSlab(
            lx = lx, ly = ly, deadLoad = 2.5, liveLoad = live, fcu = 25.0, fy = 400.0, ts = t,
            preferredDiameter = 12, code = c, deflectionConditionsConfirmed = true
        )

    @Test fun baseCaseMatchesTheHandMoment() {
        for (c in codes) {
            val r = solve(c)
            val wu = fd(c) * 2.5 + 1.6 * 3.0
            assertEquals("wu $c", wu, r.totalLoad, 1e-9)
            assertEquals("Mu $c", wu * 16.0 / 8.0, r.momentX, 1e-9)
        }
        assertEquals(16.6, solve(DesignCode.ECP).momentX, 1e-9)
        assertEquals(15.6, solve(DesignCode.SBC).momentX, 1e-9)
        assertEquals(15.6, solve(DesignCode.ACI).momentX, 1e-9)
    }

    @Test fun moreLiveLoadRaisesTheLoadTheMomentAndNotTheSteelDown() {
        for (c in codes) {
            val a = solve(c, live = 3.0)
            val b = solve(c, live = 5.0)
            assertEquals("wu $c", fd(c) * 2.5 + 8.0, b.totalLoad, 1e-9)
            assertEquals("Mu $c", (fd(c) * 2.5 + 8.0) * 2.0, b.momentX, 1e-9)
            assertTrue("moment rises $c", b.momentX > a.momentX)
            assertTrue("steel does not fall $c", b.steelWeight >= a.steelWeight - 1e-9)
        }
    }

    @Test fun longerShortSpanRaisesTheMomentButNotTheFactoredLoad() {
        for (c in codes) {
            val a = solve(c, lx = 4.0, ly = 12.0)
            val b = solve(c, lx = 5.0, ly = 12.0)
            assertEquals("wu $c", a.totalLoad, b.totalLoad, 1e-9)
            assertEquals("Mu $c", (fd(c) * 2.5 + 4.8) * 25.0 / 8.0, b.momentX, 1e-9)
            assertTrue("moment rises $c", b.momentX > a.momentX)
        }
        assertEquals(25.9375, solve(DesignCode.ECP, lx = 5.0, ly = 12.0).momentX, 1e-9)
        assertEquals(24.375, solve(DesignCode.SBC, lx = 5.0, ly = 12.0).momentX, 1e-9)
    }

    @Test fun thickerSlabChangesTheConcreteQuantityByTheHandVolume() {
        for (c in codes) {
            assertEquals("5.4 m3 $c", 5.4, solve(c, t = 150.0).concreteVolume, 1e-9)
            assertEquals("7.2 m3 $c", 7.2, solve(c, t = 200.0).concreteVolume, 1e-9)
            assertEquals("t is carried $c", 200.0, solve(c, t = 200.0).thickness, 1e-9)
        }
    }
}
