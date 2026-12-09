package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA acceptance tests for the slabs-page flat-slab routing fix (PR 228).
 *
 * Contract under test (post-fix): the slabs page designs only the types its engine
 * implements. FLAT, POST_TENSION and WAFFLE are refused loudly, naming the dedicated page,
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
            lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = live,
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

    @Test fun designedTypesAreExactlySolidAndHordi() {
        val designed = CalculatorEngine.SlabType.values().filter { it.designedBySlabEngine }.toSet()
        assertTrue(designed == setOf(
            CalculatorEngine.SlabType.SOLID,
            CalculatorEngine.SlabType.HOLLOW_BLOCK
        ))
    }

    @Test fun waffleIsRefusedNamingTheWaffleSlabPage() {
        // The waffle type left this page: it designed the same member from a subset of the inputs the
        // waffle page collects. The refusal has to name that page, because a saved design that still
        // carries the type would otherwise read as a page that broke.
        val e = assertThrows(IllegalArgumentException::class.java) { slab(CalculatorEngine.SlabType.WAFFLE) }
        assertTrue(e.message, e.message!!.contains("not designed on this page"))
        assertTrue(e.message, e.message!!.contains("Waffle Slab page"))
    }

    @Test fun solidStillDesigns() {
        val r = slab(CalculatorEngine.SlabType.SOLID)
        assertTrue(r.safetyChecks.isNotEmpty())
    }
}
