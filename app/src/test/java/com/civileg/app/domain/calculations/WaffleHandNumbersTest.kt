// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand numbers for the ECP waffle page, worked from the printed clauses and the page's own input.
 *
 * Every assertion names the row it belongs to: [row] resolves a row by its name and fails with the list of rows
 * that do exist, so a number cannot pass by landing on some other row. The arithmetic sits beside each assertion
 * so a reader can check the multiplication without running anything.
 *
 * Input is the page's own defaults with the support case set to beams: lx 6000 mm, ly 7500 mm, rib spacing
 * 600 mm centre to centre, rib web 150 mm, rib height 300 mm, topping 50 mm, fcu 30 N/mm2, fy 400 N/mm2,
 * dead 3.0 kN/m2, live 3.0 kN/m2, cover 25 mm, centre-to-centre spans.
 */
class WaffleHandNumbersTest {

    private val page = WaffleSlabInput(supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS)
    private val ecp = ECPWaffleSlabDesign()

    private fun row(result: WaffleSlabDesign.WaffleSlabResult, name: String): SafetyCheckItem =
        result.safetyChecks.firstOrNull { it.name.startsWith(name) }
            ?: throw AssertionError(
                "no row named \"$name\"; the rows are: " + result.safetyChecks.joinToString(" | ") { it.name }
            )

    @Test
    fun `Rib flexure - both rib rows carry the hand-derived utilization`() {
        val result = ecp.design(page)

        // Load, ECP 203 Eq 3-1. Self weight envelope 25 (ts + h) = 25 x 0.350 = 8.75 kN/m2.
        // wu = 1.4 (3.0 + 8.75) + 1.6 x 3.0 = 16.45 + 4.80 = 21.25 kN/m2.
        // Two-way share, Table 6-2(a), r = 7500 / 6000 = 1.25. Linear between r 1.2 and r 1.3:
        //   alpha = 0.543 + 0.5 (0.606 - 0.543) = 0.5745 (ribs along the short span)
        //   beta  = 0.262 + 0.5 (0.212 - 0.262) = 0.2370 (ribs along the long span)

        // Rib along X. w = wu alpha s = 21.25 x 0.5745 x 0.6 = 7.3249 kN/m; Mu = w L^2 / 8 = 7.3249 x 36 / 8
        // = 32.96 kNm; Vu = w L / 2 = 21.97 kN.
        // Bars 4 dia 12 in two rows of two: bar centres at 25 + 6 = 31 mm and 25 + 25 + 12 + 6 = 68 mm, so the
        // centroid is (2 x 31 + 2 x 68) / 4 = 49.5 mm and d = 300 - 49.5 = 250.5 mm.
        // As = 4 x pi x 12^2 / 4 = 452.39 mm2; fyd = 400 / 1.15 = 347.83 N/mm2; fcd b = 0.67 x 30 / 1.5 x 150
        // = 2010 N/mm. x = As fyd = 157 352 N; z = 250.5 - 157 352 / 2010 / 2 = 211.36 mm, inside 0.95 d.
        // Capacity = 157 352 x 211.36 / 1e6 = 33.26 kNm. Utilization = 32.96 / 33.26 = 0.9911 under the old order.
        // The arrangement is now two dia 18 in one row: d 266, capacity 39.2926, utilization 32.9619 / 39.2926 = 0.8389.
        val x = row(result, "Ribs along X: flexure")
        assertEquals(0.8388837586274764, x.calculated, 5e-4)
        assertEquals(1.0, x.limit, 0.0)
        // The flexure row passes at 99.1 percent. The page is still not accepted, and the row that carries that is
        // the shear gate below, not this one: a row named for flexure must not fail on a shear it never computed.
        assertTrue(x.passed)
        assertEquals(266.0, result.ribDesign!!.ribEffectiveDepthMm, 0.05)
        assertEquals(508.93800988154646, result.ribDesign!!.flexureReinforcement.providedArea, 0.01)
        assertEquals(411.2836725903389, result.ribDesign!!.flexureReinforcement.requiredArea, 0.05)

        // Rib along Y. w = 21.25 x 0.2370 x 0.6 = 3.0218 kN/m; Mu = 3.0218 x 56.25 / 8 = 21.25 kNm.
        // Bars: two dia 16 in one row, the fewest that pass at the smallest diameter for that count: d = 300 - 25 - 8
        // = 267 mm; As = 402.12 mm2; x = 402.12 x 347.83 = 139 866 N; z = 267 - 139 866 / 2010 / 2 = 232.2 mm;
        // capacity = 139 866 x 232.2 / 1e6 = 32.48 kNm; 21.25 / 32.48 = 0.6542. It was 3 dia 12 at d 269 and 0.7513.
        val y = row(result, "Ribs along Y: flexure")
        assertEquals(0.6541756557783835, y.calculated, 5e-4)
        assertEquals(267.0, result.ribDesignY!!.ribEffectiveDepthMm, 0.05)
        assertEquals(402.1238596594935, result.ribDesignY!!.flexureReinforcement.providedArea, 0.01)

        // Single reinforcement is enough at this depth: Mu max = Rmax fcu b d^2 / gamma_c with Rmax = 0.189 for
        // fy 400 (Table 4-1) = 0.189 x 30 x 150 x 250.5^2 / 1.5 / 1e6 = 35.60 kNm, above Mu = 32.96 kNm.
        // So the 0.9911 is a real utilization, not a section pushed past Eq 4-4.
        assertTrue(result.warnings.none { it.contains("is past Mumax") })
    }

    @Test
    fun `Shear eligibility, topping and thickness rows at the page defaults`() {
        val result = ecp.design(page)

        // ECP 203 4-2-2-1-6(d)(2): concrete alone may carry the shear of a hollow-block rib only when the rib
        // depth does not exceed max(250 mm, 2.5 x flange thickness, half the stem width)
        // = max(250, 2.5 x 50 = 125, 150 / 2 = 75) = 250 mm. The rib is 300 mm, so the row fails at 300 against 250.
        val shear = row(result, "Rib shear: concrete-only design permitted")
        assertEquals(300.0, shear.calculated, 0.0)
        assertEquals(250.0, shear.limit, 0.0)
        assertFalse(shear.passed)
        // No shear capacity and no shear demand are reported for this rib, by design of that gate.
        assertFalse(result.ribDesign!!.shearReinforcement.concreteShearCapacity.isFinite())
        assertFalse(result.ribDesign!!.shearDemandKn.isFinite())

        // Topping, clear width e = 600 - 150 = 450 mm. The row applies max(50 mm, e / 10) = max(50, 45) = 50 mm,
        // and the entered topping is 50 mm, so it passes on the minimum thickness alone.
        val topping = row(result, "Topping ts")
        assertEquals(50.0, topping.calculated, 0.0)
        assertEquals(50.0, topping.limit, 0.0)
        assertTrue(topping.passed)

        // Thickness, ECP 203 Eq 6-6a for a simply supported slab: t >= a / 35 = 6000 / 35 = 171.43 mm.
        // The slab is 300 + 50 = 350 mm. This is a minimum-thickness rule, not a computed deflection.
        val thickness = row(result, "Thickness a/35")
        assertEquals(350.0, thickness.calculated, 0.0)
        assertEquals(171.43, thickness.limit, 0.01)
        assertTrue(thickness.passed)

        // Geometry card. e = 450 mm; nx = floor((6000 - 2 x 250 + 150) / (450 + 150)) = floor(9.42) = 9;
        // ny = floor((7500 - 500 + 150) / 600) = floor(11.92) = 11; solid X = (6000 - 9 x 450 - 8 x 150) / 2
        // = 375 mm; solid Y = (7500 - 11 x 450 - 10 x 150) / 2 = 525 mm;
        // concrete = (6000 x 7500 x 350 - 9 x 11 x 450 x 450 x 300) / 1e9 = 15.750 - 6.014 = 9.736 m3.
        assertEquals(9, result.voidsAlongX)
        assertEquals(11, result.voidsAlongY)
        assertEquals(450.0, result.voidSizeMm, 0.01)
        assertEquals(375.0, result.solidPartXMm, 0.01)
        assertEquals(525.0, result.solidPartYMm, 0.01)
        assertEquals(9.736, result.concreteVolume, 5e-4)
    }

    @Test
    fun `A rib row is named for what it carries and shows the number it has`() {
        val defaults = ecp.design(page)
        // No shear capacity is computed at the page defaults, so there is no shear row to show; the gate row above
        // carries the failure. A row named "flexure and shear" promised a check it did not make.
        assertNull(defaults.safetyChecks.firstOrNull { it.name.startsWith("Rib X: shear") })
        assertNull(defaults.safetyChecks.firstOrNull { it.name.startsWith("Rib Y: shear") })

        // Utilization rows carry no unit and a limit of 1.0, and used to print one decimal of both sides, so the
        // 99.1 percent that made the row meaningful came out as "1.0 / 1.0". The text keeps the value now.
        assertEquals("99.1% / 100%", WaffleSlabDesign.checkRowText(0.9911, 1.0, ""))
        assertEquals("300.0 / 250.0 mm", WaffleSlabDesign.checkRowText(300.0, 250.0, "mm"))
        assertEquals("71.4 / 41.0 kN.m", WaffleSlabDesign.checkRowText(71.35, 41.03, "kN.m"))

        // With a 250 mm rib the gate opens, and the shear row exists for the rib that has a capacity:
        // wu = 1.4 (3.0 + 25 x 0.300 = 7.50) + 1.6 x 3.0 = 19.50 kN/m2; w = 19.50 x 0.2370 x 0.6 = 2.7722 kN/m;
        // Vu = 2.7722 x 7.5 / 2 = 10.396 kN; Vc = 0.16 sqrt(30 / 1.5) x 150 x 219 / 1000 = 23.506 kN;
        // utilization = 10.396 / 23.506 = 0.4423.
        val open = ecp.design(page.copy(ribHeight = 250.0))
        val shear = row(open, "Rib Y: shear (ECP 203 Eq 4-29)")
        // The row is the Y rib's shear utilisation, and it moved because the Y rib's bars moved, not because a flexure ratio did.
        assertEquals(0.44645686166540655, shear.calculated, 1e-3)
        assertEquals(1.0, shear.limit, 0.0)
        assertTrue(shear.passed)
        // The gate row disappears when the gate is open; it is a row about the gate, not about the rib.
        assertNull(open.safetyChecks.firstOrNull { it.name.startsWith("Rib shear: concrete-only") })
        assertEquals("44.6% / 100%", WaffleSlabDesign.checkRowText(shear.calculated, shear.limit, ""))
    }

    @Test
    fun `Rib geometry rows appear only when the printed limits fail`() {
        val defaults = ecp.design(page)
        // ECP 203 6-2-3 item 1 allows the spacing between rib axes up to 1500 mm, and item 3 asks for a web
        // of at least max(t / 4, 100 mm) = max(350 / 4 = 87.5, 100) = 100 mm. At the page defaults both hold
        // (600 <= 1500, 150 >= 100), and the engine adds a row only when the limit fails.
        assertNull(defaults.safetyChecks.firstOrNull { it.name.startsWith("Rib spacing") })
        assertNull(defaults.safetyChecks.firstOrNull { it.name.startsWith("Rib width") })

        val failing = ecp.design(page.copy(ribSpacing = 1600.0, ribWidth = 90.0))
        val spacing = row(failing, "Rib spacing <= 1500 mm")
        assertEquals(1600.0, spacing.calculated, 0.0)
        assertEquals(1500.0, spacing.limit, 0.0)
        assertFalse(spacing.passed)
        val width = row(failing, "Rib width >= max(t/4, 100 mm)")
        assertEquals(90.0, width.calculated, 0.0)
        assertEquals(100.0, width.limit, 0.0)
        assertFalse(width.passed)
    }

    @Test
    fun `Over-reinforced rib issues no layout and says which clause it is past`() {
        // Defaults with rib spacing 1200 mm and a 100 mm topping.
        // wu = 1.4 (3.0 + 25 x 0.400 = 10.00) + 1.6 x 3.0 = 23.00 kN/m2.
        // Rib X: w = 23.00 x 0.5745 x 1.2 = 15.856 kN/m; Mu = 15.856 x 36 / 8 = 71.35 kNm.
        // The deepest section the rib can have is one row of the smallest allowed bar, dia 12:
        // d = 300 - 25 - 6 = 269 mm, and Eq 4-4 with Rmax 0.189 (Table 4-1, fy 400) gives
        // Mumax = 0.189 x 30 x 150 x 269^2 / 1.5 / 1e6 = 41.03 kNm. Mu is past the largest moment the rib can
        // carry in single reinforcement, so no arrangement exists and the rib must issue no layout at all.
        val result = ecp.design(page.copy(ribSpacing = 1200.0, toppingThickness = 100.0))
        val rib = result.ribDesign!!
        assertEquals(0, rib.flexureReinforcement.bars)
        assertEquals(0, rib.flexureReinforcement.diameter)
        assertEquals(0.0, rib.ribEffectiveDepthMm, 0.0)
        assertFalse(rib.flexureReinforcement.requiredArea.isFinite())
        assertFalse(rib.flexureIsSafe)
        assertFalse(rib.isSafe)
        // Nothing for the rib card to print as a bar schedule.
        assertEquals("no bars", WaffleSlabDesign.ribBarText(rib))
        // The row that carries the refusal names the clause, and it carries the pair that decided it.
        val limit = row(result, "Rib X: Mu <= Mumax, web alone, flange not counted (ECP 203 Eq 4-4, Table 4-1)")
        assertEquals(71.35, limit.calculated, 0.02)
        assertEquals(41.03, limit.limit, 0.02)
        assertFalse(limit.passed)
        // The rib along Y at the same input has an arrangement inside the web, so it issues bars. Its Mu is still past
        // Eq 4-4 for the web alone, so its flexure row fails and its own Mumax row says why (hand numbers in the next test).
        assertTrue(result.ribDesignY!!.flexureReinforcement.bars > 0)
        assertFalse(result.ribDesignY!!.flexureIsSafe)
    }

    @Test
    fun `Rib with bars still gets its Mumax row when Mu is past the web-only ceiling`() {
        // Defaults, rib spacing 1200 mm, topping 100 mm, rib along Y (long span 7500 mm).
        // r = 7500 / 6000 = 1.25; beta (ribs along the long span) = 0.262 + 0.5 (0.212 - 0.262) = 0.2370.
        // wu = 1.4 (3.0 + 25 x 0.400 = 10.00) + 1.6 x 3.0 = 23.00 kN/m2.
        // w = 23.00 x 0.2370 x 1.2 = 6.5412 kN/m; Mu = 6.5412 x 7.5^2 / 8 = 45.99 kNm.
        // Bars: the fewest that pass, then the smallest diameter at that count - two dia 20 in one row, centroid
        // 25 + 10 = 35 mm from the soffit, d = 300 - 35 = 265 mm, provided 628.32 mm2 against the 627.57 that d
        // requires. It sits on its capacity: utilisation 0.99912, so a millimetre anywhere in this path moves it
        // across 1.0. A red here is that sensitivity, not a broken engine.
        // Mumax = 0.189 x 30 x 150 x 265^2 / 1.5 / 1e6 = 39.82 kNm (Eq 4-4, Table 4-1), web alone.
        // Mu 45.99 > 39.82, so the row is emitted although bars exist, and it fails.
        val result = ecp.design(page.copy(ribSpacing = 1200.0, toppingThickness = 100.0))
        val rib = result.ribDesignY!!
        assertEquals(2, rib.flexureReinforcement.bars)
        assertEquals(20, rib.flexureReinforcement.diameter)
        assertEquals(265.0, rib.ribEffectiveDepthMm, 0.05)
        assertEquals(628.3185307179587, rib.flexureReinforcement.providedArea, 0.01)
        val limit = row(result, "Rib Y: Mu <= Mumax, web alone, flange not counted (ECP 203 Eq 4-4, Table 4-1)")
        assertEquals(45.99, limit.calculated, 0.02)
        assertEquals(39.817575, limit.limit, 0.02)
        assertFalse(limit.passed)
        assertTrue(result.warnings.any { it.contains("web alone") && it.contains("topping flange is not counted") })
        assertTrue(result.warnings.none { it.contains("approximate") })
        // A rib inside the ceiling has no such row: defaults, Rib Y Mu = 0.2370 x 21.25 x 0.6 x 56.25 / 8 = 21.25 kNm.
        val defaults = ecp.design(page)
        assertNull(defaults.safetyChecks.firstOrNull { it.name.contains("Mumax") })
    }

    @Test
    fun `a waffle with no head entered stamps the head and column the design ran with`() {
        // The waffle page enters neither the head nor the column, so the engine stamps what the design actually ran
        // with: the solid part its trial layout produced, and the support width the page did give. A drawing then
        // reads a member instead of a literal, and its own fallback covers a refusal and nothing else.
        val entered = ecp.design(page)
        assertEquals("an entered head wins", 1000.0, entered.solidHeadSizeMm, 1e-9)
        assertEquals("an entered column wins", 400.0, entered.columnWidthMm, 1e-9)

        val derived = ecp.design(page.copy(solidHeadSize = 0.0, columnWidth = 0.0, supportWidthMm = 300.0))
        assertTrue("the engine must stamp a head, not zero", derived.solidHeadSizeMm > 0.0)
        assertEquals("the stamped head is the solid part the layout produced", derived.solidPartXMm, derived.solidHeadSizeMm, 1e-9)
        assertEquals("the stamped column is the support width the page gave", 300.0, derived.columnWidthMm, 1e-9)
    }

    @Test
    fun `Topping row applies the waffle clause, and names it`() {
        // ECP 203 6-2-3 item 2 asks for a topping of at least max(e / 12, 50 mm) on a waffle. At rib spacing
        // 1200 mm and web 150 mm the clear width is 1050 mm, so the requirement is 87.5 mm and a 100 mm topping
        // passes. The hollow-block divisor e / 10 would have demanded 105 mm and failed it.
        val result = ecp.design(page.copy(ribSpacing = 1200.0, toppingThickness = 100.0))
        val topping = row(result, "Topping ts")
        assertEquals(100.0, topping.calculated, 0.0)
        assertEquals(87.5, topping.limit, 0.01)
        assertTrue(topping.passed)
        // The row names the clause that governs it, so a reader can see whether the app or the code is asking.
        assertTrue(topping.name.contains("6-2-3 item 2"))

        // At the page defaults e = 450 mm and e / 12 = 37.5 mm, so the 50 mm floor governs and 50 mm passes on it.
        val defaults = row(ecp.design(page), "Topping ts")
        assertEquals(50.0, defaults.limit, 0.0)

        // 80 mm at the same 1050 mm clear width is below 87.5 mm and fails.
        val thin = row(ecp.design(page.copy(ribSpacing = 1200.0, toppingThickness = 80.0)), "Topping ts")
        assertEquals(87.5, thin.limit, 0.01)
        assertFalse(thin.passed)
    }
}
