// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SlabBarSpacingCeiling
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The solid-slab page's bar selection, held to the three ceilings of ECP 203 6-2-1-2-6.
 *
 * Before this the page clamped every bar of the panel to one number, `min(3t, 200)`: right for the main bars, wrong
 * for the distribution bars - item 4's 200 mm is written for main bars in moment regions, and item 7 gives the
 * distribution bars five times the main pitch with at least four bars per metre, which is 250 mm - and cited nowhere.
 *
 * The case that fails on the old selection is [the one-way distribution bar takes item 7's ceiling, not the main-bar
 * 200 mm]: the old page returns 200.0 mm there, a number no item prints for a distribution bar, where item 7's own
 * ceiling is 250.0 mm.
 */
class SlabBarSpacingWiringTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** 3.0 x 8.0 m, one-way (ly/lx = 2.67 > 2). */
    private fun oneWay(ts: Double = 150.0, dia: Int = 12) = engine.designSlab(
        lxM = 3.0, lyM = 8.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = 30.0, fy = 420.0, ts = ts, preferredDiameter = dia,
        code = DesignCode.ECP, type = CalculatorEngine.SlabType.SOLID
    )

    /** 4.0 x 5.0 m, two-way (ly/lx = 1.25 <= 2). */
    private fun twoWay(ts: Double = 150.0, dia: Int = 12) = engine.designSlab(
        lxM = 4.0, lyM = 5.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = 30.0, fy = 420.0, ts = ts, preferredDiameter = dia,
        code = DesignCode.ECP, type = CalculatorEngine.SlabType.SOLID
    )

    @Test
    fun `no ECP solid panel places a main bar above item 4 or item 5`() {
        listOf(60.0, 80.0, 100.0, 150.0, 220.0, 300.0).forEach { ts ->
            listOf(8, 10, 12, 14, 16, 20, 25).forEach { dia ->
                listOf(true, false).forEach { isTwoWay ->
                    val r = if (isTwoWay) twoWay(ts, dia) else oneWay(ts, dia)
                    val ceiling = SlabBarSpacingCeiling.mainBarsMomentRegion(ts)
                    assertTrue(
                        "t=$ts dia=$dia twoWay=$isTwoWay: main bar at ${r.reinforcementMain.spacing} mm, above " +
                            "${ceiling.limitMm} mm (${ceiling.clause})",
                        r.reinforcementMain.spacing <= ceiling.limitMm + 1e-9
                    )
                }
            }
        }
    }

    @Test
    fun `the one-way distribution bar takes item 7's ceiling, not the main-bar 200 mm`() {
        // 3.0 x 8.0 one-way panel, 150 mm, DL 6 + LL 3, fcu 30, fy 420, Ø12:
        // main As about 345 mm2/m, so Ø12 wants 328 mm and item 4 holds it at 200 mm.
        // distribution As = 0.2 x 565.5 = 113 mm2/m, so Ø12 wants 1000 mm; item 7 allows five times the
        // main pitch (1000 mm) and four bars per metre (250 mm), so 250 mm is the ceiling that decides.
        // This is the case that fails on the old selection: it returned 200.0 mm here.
        val r = oneWay()
        assertEquals("main bar at item 4's 200 mm", 200.0, r.reinforcementMain.spacing, 1e-9)
        assertEquals("distribution bar at item 7's 250 mm", 250.0, r.reinforcementSecondary.spacing, 1e-9)
        assertTrue(
            "the main-bar note must cite the item that decided: ${r.suggestions}",
            r.suggestions.any { it.contains("6-2-1-2-6 item 4") }
        )
        assertTrue(
            "the distribution note must cite the item that decided: ${r.suggestions}",
            r.suggestions.any { it.contains("6-2-1-2-6 item 7") }
        )
        assertTrue(
            "the distribution note must name the term that decided it: ${r.suggestions}",
            r.suggestions.any { it.contains("6-2-1-2-6 item 7") && it.contains("the term that decided it is four bars per metre") }
        )
    }

    @Test
    fun `the page, not only the engine, sits on item 7's ceiling for distribution bars`() {
        // The page was the surface that overrode the engine, so the ceiling is pinned here too, across thicknesses and
        // diameters: no one-way panel's distribution pitch is above item 7's ceiling for its own main pitch, and at
        // least one panel sits exactly on 250 mm, which is what a ceiling that binds looks like rather than a number
        // that happened to fall below it.
        var sittingOnTheCeiling = 0
        listOf(80.0, 100.0, 150.0, 220.0).forEach { ts ->
            listOf(8, 10, 12, 14, 16).forEach { dia ->
                val r = oneWay(ts, dia)
                val ceiling = SlabBarSpacingCeiling.distribution(r.reinforcementMain.spacing)
                assertTrue(
                    "t=$ts dia=$dia: distribution bar at ${r.reinforcementSecondary.spacing} mm, above " +
                        "${ceiling.limitMm} mm (${ceiling.clause})",
                    r.reinforcementSecondary.spacing <= ceiling.limitMm + 1e-9
                )
                if (Math.abs(r.reinforcementSecondary.spacing - SlabBarSpacingCeiling.DISTRIBUTION_FROM_COUNT_MM) < 1e-9) {
                    sittingOnTheCeiling++
                }
            }
        }
        assertTrue(
            "no panel sat on the 250 mm ceiling, so the grid proves nothing about the page",
            sittingOnTheCeiling > 0
        )
    }

    @Test
    fun `a two-way panel's long-direction bars are main bars and stay at the main ceiling`() {
        // The long direction of a two-way panel is main steel in a moment region, so item 4 holds it at 200 mm; item 7
        // is written for distribution bars and does not reach it.
        val r = twoWay()
        assertTrue(
            "long-direction bar at ${r.reinforcementSecondary.spacing} mm, above 200 mm",
            r.reinforcementSecondary.spacing <= 200.0 + 1e-9
        )
    }

    @Test
    fun `a slab thinner than 66-point-7 mm gets item 5's 3t from the engine, not the flat 200 mm`() {
        // t = 60, fcu 25, fy 400, span 2000, M = 2.7 kN.m/m: the strip needs 259 mm2/m, so Ø8 wants 194 mm.
        // Item 4 allows 200 mm and the engine used to stop there; item 5 holds a bottom bar at 3t = 180 mm, which is
        // the tighter of the two. This is the engine case that fails on the old selection: 194.0 mm there, 180.0 mm
        // here, because 194 is a pitch the 60 mm slab's own clause does not allow.
        val r = ECPSlab().designOneWaySlab(25.0, 400.0, 60.0, 2000.0, 2.7, 2.0, LoadCombination.DEAD_LIVE)
        assertEquals("main bar at item 5's 3t = 180 mm", 180.0, r.barSpacing, 1e-9)
    }

    @Test
    fun `the page and the engine both read the ceilings from the one helper`() {
        // What went wrong before was not arithmetic: the page carried its own expression, `min(3t, 200)`, and applied
        // it to every bar of the panel including the distribution ones. So the guard is that both call sites read the
        // shared object, and that the old expression is gone from the page.
        val page = File(mainRoot(), "domain/calculations/utils/CalculatorEngine.kt").readText()
        assertTrue(
            "CalculatorEngine.designSlab must take the main ceiling from SlabBarSpacingCeiling",
            page.contains("SlabBarSpacingCeiling.mainBarsMomentRegion(ts)")
        )
        assertTrue(
            "CalculatorEngine.designSlab must take the distribution ceiling from SlabBarSpacingCeiling",
            page.contains("SlabBarSpacingCeiling.distribution(mainSpacing)")
        )
        assertFalse(
            "the one app number that held every slab bar is back in the page",
            page.contains("minOf(3.0 * ts, slabEngine.getMaxBarSpacing())")
        )
        val engine = File(mainRoot(), "domain/calculations/ecp/ECPSlab.kt").readText()
        assertTrue(
            "ECPSlab must take the main ceiling from SlabBarSpacingCeiling",
            engine.contains("SlabBarSpacingCeiling.mainBarsMomentRegion(slabThickness)")
        )
        assertTrue(
            "ECPSlab must take the distribution ceiling from SlabBarSpacingCeiling",
            engine.contains("SlabBarSpacingCeiling.distribution(barSpacing)")
        )
        assertFalse("the engine still carries the app's flat 250 mm for distribution", engine.contains("min(250.0"))
    }

    private fun mainRoot(): File = firstDirectory(
        "src/main/java/com/civileg/app",
        "app/src/main/java/com/civileg/app",
        "../app/src/main/java/com/civileg/app"
    )

    private fun firstDirectory(vararg candidates: String): File {
        val paths = candidates.map { File(it) }
        return paths.firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "source tree not found from " + File(".").absolutePath +
                    "; looked in " + paths.joinToString { it.absolutePath }
            )
    }

    @Test
    fun `the ECP slab engine holds its own selection at the same ceilings`() {
        // ECPSlab designs the bars the advanced-slab page shows. Below 66.7 mm item 5's 3t is the ceiling, and the
        // engine used to answer up to the flat 200 mm there.
        listOf(60.0, 100.0, 150.0, 250.0).forEach { ts ->
            val r = ECPSlab().designOneWaySlab(25.0, 400.0, ts, 3000.0, 12.0, 5.0, LoadCombination.DEAD_LIVE)
            val ceiling = SlabBarSpacingCeiling.mainBarsMomentRegion(ts)
            assertTrue(
                "t=$ts: main bar at ${r.barSpacing} mm, above ${ceiling.limitMm} mm (${ceiling.clause})",
                r.barSpacing <= ceiling.limitMm + 1e-9
            )
            if (r.secondaryBarSpacing > 0.0) {
                val dist = SlabBarSpacingCeiling.distribution(r.barSpacing)
                assertTrue(
                    "t=$ts: distribution bar at ${r.secondaryBarSpacing} mm, above ${dist.limitMm} mm (${dist.clause})",
                    r.secondaryBarSpacing <= dist.limitMm + 1e-9
                )
            }
        }
    }
}
