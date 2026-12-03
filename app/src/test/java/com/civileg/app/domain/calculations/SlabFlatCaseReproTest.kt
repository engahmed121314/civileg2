package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA repro package for Ahmed's Dec 3, 2026 device finding: the Flat Slab case in
 * the slabs page (SlabScreen) does not work with the Egyptian code.
 *
 * Root cause (verified on master f1ef60d): CalculatorEngine.designSlab branches
 * only HOLLOW_BLOCK and WAFFLE. SlabType.FLAT (and SlabType.POST_TENSION) fall
 * through to the solid-slab engine, so a "flat slab" result is really a
 * simply-supported solid-strip design: no punching shear check, no column/middle
 * strips, no drop panel. dropPanelThickness, columnSize (outside WAFFLE),
 * openingWidth/Length and prestressForce are accepted by designSlab and never read.
 * The real flat-slab calc (ECPFlatSlab: punching Eq 4-44/4-46, Table 6-3/6-5
 * strips) is wired only into the dedicated FlatSlabScreen.
 *
 * Test groups:
 *  - repro*: pin the current wrong behavior (they PASS on the broken code and must
 *    be DELETED or inverted when the fix lands; they exist so anyone can execute
 *    the exact repro in CI).
 *  - acceptance*: the fixed behavior. They FAIL now and must PASS before the
 *    owner's patch is called done.
 */
class SlabFlatCaseReproTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun flat(code: DesignCode, live: Double, columnSize: Double = 500.0, drop: Double = 280.0) =
        engine.designSlab(
            lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = live,
            fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
            code = code, type = CalculatorEngine.SlabType.FLAT,
            dropPanelThickness = drop, columnSize = columnSize
        )

    // ── Repro 1: ECP + LL 3.0 -> a result comes back, but it is the solid-slab
    //    design under the flat-slab title: no punching check at all. ──
    @Test fun repro1_ecpNormalLoad_silentSolidResult_noPunchingCheck() {
        val res = flat(DesignCode.ECP, 3.0)
        assertTrue(
            "repro: on the broken code no punching check exists for the FLAT case; got: " +
                res.safetyChecks.joinToString { it.name },
            res.safetyChecks.none { it.name.contains("punching", ignoreCase = true) }
        )
    }

    // ── Repro 2: ECP + LL 10 -> loud bogus failure: the solid two-way path throws
    //    its Table 6-1 live-load limit, which should never gate a flat slab. ──
    @Test fun repro2_ecpHighLiveLoad_bogusTable61Failure() {
        val res = flat(DesignCode.ECP, 10.0)
        assertFalse(res.isSafe)
        assertTrue(
            "repro: expected the Table 6-1 live-load failure from the solid fall-through; got: " + res.suggestions,
            res.suggestions.any { it.contains("Table 6-1") || it.contains("6-1") }
        )
    }

    // ── Repro 3: SBC + LL 10 -> returns a "working" result (still a silent solid
    //    design: this is why the defect looked ECP-specific on device). ──
    @Test fun repro3_sbcHighLiveLoad_returnsResultWithoutPunching() {
        val res = flat(DesignCode.SBC, 10.0)
        assertTrue(res.safetyChecks.isNotEmpty())
        assertTrue(res.safetyChecks.none { it.name.contains("punching", ignoreCase = true) })
    }

    // ── Repro 4 (characterization): flat-specific inputs are silently ignored. ──
    @Test fun repro4_columnSizeAndDropPanelCurrentlyIgnored() {
        val a = flat(DesignCode.ECP, 3.0, columnSize = 400.0, drop = 0.0)
        val b = flat(DesignCode.ECP, 3.0, columnSize = 900.0, drop = 350.0)
        assertEquals(a.momentX, b.momentX, 1e-9)
        assertEquals(a.utilizationRatio, b.utilizationRatio, 1e-9)
        assertEquals(a.safetyChecks.map { it.name to it.isSafe }, b.safetyChecks.map { it.name to it.isSafe })
    }

    // ── Acceptance 1: the FLAT case must run a punching shear check
    //    (ECP 203 Eq 4-44/4-46 for ECP; the equivalent for SBC/ACI). ──
    @Test fun acceptance_flatCase_runsPunchingCheck() {
        listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI).forEach { code ->
            val res = flat(code, 3.0)
            assertTrue(
                "$code: flat slab case must include a punching shear check; got: " +
                    res.safetyChecks.joinToString { it.name },
                res.safetyChecks.any { it.name.contains("punching", ignoreCase = true) }
            )
        }
    }

    // ── Acceptance 2: flat-specific inputs must change the engineering answer. ──
    @Test fun acceptance_flatCase_columnSizeChangesResult() {
        val a = flat(DesignCode.ECP, 3.0, columnSize = 400.0)
        val b = flat(DesignCode.ECP, 3.0, columnSize = 900.0)
        assertNotEquals(
            "column size must feed the flat-slab design (punching perimeter/tributary); results were identical",
            a.safetyChecks.map { Triple(it.name, it.isSafe, it.value) }.toString(),
            b.safetyChecks.map { Triple(it.name, it.isSafe, it.value) }.toString()
        )
    }

    // ── Acceptance 3: ECP with LL > 5 kN/m2 must still design (Table 6-1 belongs
    //    to the solid coefficient method, not to flat slabs). ──
    @Test fun acceptance_ecpFlat_highLiveLoad_stillDesigns() {
        val res = flat(DesignCode.ECP, 10.0)
        assertFalse(
            "flat slab must not fail on the solid-slab Table 6-1 live-load limit",
            res.suggestions.any { it.contains("Table 6-1") }
        )
        assertTrue(res.safetyChecks.isNotEmpty())
    }

    // ── Same defect class, second case: POST_TENSION also falls through and its
    //    prestressForce is never read. Tracked here so the fix covers both. ──
    @Test fun repro_postTension_prestressIgnored() {
        fun pt(prestress: Double) = engine.designSlab(
            lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0,
            fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
            code = DesignCode.ECP, type = CalculatorEngine.SlabType.POST_TENSION,
            prestressForce = prestress
        )
        assertEquals(pt(0.0).utilizationRatio, pt(1500.0).utilizationRatio, 1e-9)
    }
}
