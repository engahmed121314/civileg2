// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA acceptance tests for the slabs-page flat-slab routing fix (PR 228).
 *
 * Contract under test (post-fix): the slabs page designs only the types its engine
 * implements. FLAT and POST_TENSION are refused loudly, naming the dedicated page,
 * so a stale selection, a saved project or a direct call can never come back as a
 * solid-slab design under a flat/post-tensioned title (Ahmed's Dec 3 device
 * finding: "flat slab does not work with the Egyptian code").
 *
 * Replaces the pre-fix repro version of this file (which pinned the broken
 * fall-through; the three acceptance tests there failed by design).
 */
class SlabFlatCaseReproTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(type: CalculatorEngine.SlabType, code: DesignCode = DesignCode.ECP, live: Double = 3.0) =
        engine.designSlab(
            lxM = 6.0, lyM = 6.0, deadLoad = 4.0, liveLoad = live,
            fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
            code = code, type = type,
            dropPanelThickness = 280.0, columnSize = 500.0, prestressForce = 1500.0
        )

    @Test fun flatIsRefusedNamingTheFlatSlabPage() {
        val e = assertThrows(IllegalArgumentException::class.java) { slab(CalculatorEngine.SlabType.FLAT) }
        assertTrue(e.message, e.message!!.contains("not designed on this page"))
        assertTrue(e.message, e.message!!.contains("Flat Slab page"))
    }

    @Test fun postTensionIsRefusedNamingThePostTensionedPage() {
        val e = assertThrows(IllegalArgumentException::class.java) { slab(CalculatorEngine.SlabType.POST_TENSION) }
        assertTrue(e.message, e.message!!.contains("not designed on this page"))
        assertTrue(e.message, e.message!!.contains("Post-Tensioned page"))
    }

    @Test fun refusalIsLoudForEveryCodeAndLoad() {
        // The pre-fix defect hid behind normal-looking results (ECP LL<=5, SBC any) and behind
        // a bogus Table 6-1 failure (ECP LL>5): every one of those must now be the loud refusal.
        listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI).forEach { code ->
            listOf(3.0, 10.0).forEach { live ->
                assertThrows("$code LL=$live", IllegalArgumentException::class.java) {
                    slab(CalculatorEngine.SlabType.FLAT, code, live)
                }
            }
        }
    }

    @Test fun designedTypesAreExactlySolidHordiWaffle() {
        val designed = CalculatorEngine.SlabType.values().filter { it.designedBySlabEngine }.toSet()
        assertTrue(designed == setOf(
            CalculatorEngine.SlabType.SOLID,
            CalculatorEngine.SlabType.HOLLOW_BLOCK,
            CalculatorEngine.SlabType.WAFFLE
        ))
    }

    @Test
    fun `a waffle the page refuses stamps no head rather than a floor`() {
        // The slabs page carries its waffle on columns. The ECP waffle engine refuses that case - the design
        // reference covers a waffle on beams, so a head here would describe a member nobody designed - and the
        // stamp is therefore 0.0: not the 400 floor the drawing call sites used to pass, and not the 500 column
        // the page happened to hold. A drawing that reads 0.0 falls back on its own rule instead of inventing a
        // head, which is the defect this row was opened for.
        val r = slab(CalculatorEngine.SlabType.WAFFLE)
        assertEquals(0.0, r.solidHeadSizeMm, 0.0)
        assertEquals(0.0, r.columnWidthMm, 0.0)
        assertTrue(
            "the refusal has to reach the page: ${r.warnings}",
            r.warnings.any { it.startsWith("Not designed:") }
        )
    }

    @Test
    fun `a designed waffle stamps the head and column it ran with`() {
        // The case the reference covers, through the class the factory hands the engine for ECP: the stamp is
        // the head and column the design ran with, not a floor and not a literal, which is what the two drawing
        // call sites read.
        val input = WaffleSlabDesign.WaffleSlabInput(
            lx = 6000.0, ly = 6000.0, ribSpacing = 600.0, ribWidth = 150.0,
            ribHeight = 220.0 - 50.0, toppingThickness = 50.0,
            solidHeadSize = 500.0, columnWidth = 500.0,
            fcu = 30.0, fy = 360.0, liveLoad = 3.0, deadLoad = 4.0,
            designCode = DesignCode.ECP,
            supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
        )
        val r = CalculationFactory.getWaffleSlabDesign(DesignCode.ECP).design(input)
        assertEquals(500.0, r.solidHeadSizeMm, 0.0)
        assertEquals(500.0, r.columnWidthMm, 0.0)
    }

    @Test
    fun `the slabs page draws the stamped head instead of recomputing it`() {
        // The drawing call sites used to pass sol.columnSize.coerceAtLeast(400.0), which is a head nobody designed:
        // a design that stamped 0.0 has to reach the drawing's own fallback, and a silent 400 hides the refusal.
        val src = java.io.File("src/main/java/com/civileg/app/ui/compose/screens/SlabScreen.kt").readText()
        assertFalse("the slabs page still floors the head at 400", src.contains("coerceAtLeast(400"))
        assertEquals("both waffle drawing call sites read the stamped head", 2, Regex("""solidHeadSize = res\.solidHeadSizeMm""").findAll(src).count())
        assertEquals("both waffle drawing call sites read the stamped column", 2, Regex("""columnWidth = res\.columnWidthMm""").findAll(src).count())
    }

    @Test fun solidStillDesigns() {
        val r = slab(CalculatorEngine.SlabType.SOLID)
        assertTrue(r.safetyChecks.isNotEmpty())
    }
}
