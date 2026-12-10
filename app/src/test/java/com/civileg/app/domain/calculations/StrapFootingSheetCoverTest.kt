package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover on the strap footing record is the cover the caller supplied, and the bars are cut to it.
 *
 * This test used to read its expected value out of the thing it tested: it took `Inputs().cover`, the engine's
 * default, and asserted the record matched it. That passed while the page threw the typed cover away, which is
 * exactly the defect it was supposed to catch. The expected values here are the supplied cover and hand figures.
 */
class StrapFootingSheetCoverTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun run(code: DesignCode, cover: Double) = engine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16, cover = cover
    )

    @Test fun recordCoverIsTheCoverTheCallerSupplied() {
        for (c in DesignCode.entries) {
            assertEquals("${c.name} at 60 mm", 60.0, run(c, 60.0).coverMm, 1e-9)
            assertEquals("${c.name} at 75 mm", 75.0, run(c, 75.0).coverMm, 1e-9)
        }
    }

    @Test fun aThinnerCoverLengthensEveryPadBarByTheDifferencePerEnd() {
        // Pad bars are straight from cover to cover: length - 2*cover. Going 75 -> 60 mm adds 2*(75-60) = 30 mm.
        for (c in DesignCode.entries) {
            val wide = run(c, 75.0)
            val thin = run(c, 60.0)
            for ((a, b, pad) in listOf(
                Triple(wide.footing1, thin.footing1, "F1"),
                Triple(wide.footing2, thin.footing2, "F2")
            )) {
                assertEquals("$c $pad length must not change with the cover", a.length, b.length, 0.0)
                val barsA = com.civileg.app.domain.calculations.utils.BbsGenerator.generateFootingBbs(pad, a)
                val barsB = com.civileg.app.domain.calculations.utils.BbsGenerator.generateFootingBbs(pad, b)
                assertEquals("$c $pad bar count", barsA.size, barsB.size)
                for (i in barsA.indices) {
                    // Two directions, two dimensions: entry 01 runs along the plan length and 02 along the width, so
                    // each is cut cover to cover across its own dimension. Asserting the length formula for both was
                    // this test's own error - on the 1.5 x 3.0 m pad it expected 1350 mm for a bar that is 2850 mm,
                    // which is the width direction measured correctly. What must be identical in both directions is
                    // the growth: twice the cover difference, 2 x (75 - 60) = 30 mm.
                    val dim = if (i == 0) a.length else a.width
                    assertEquals("$c $pad bar ${i + 1} before", dim - 2 * 75.0, barsA[i].lengthA, 1e-9)
                    assertEquals("$c $pad bar ${i + 1} after", dim - 2 * 60.0, barsB[i].lengthA, 1e-9)
                    assertEquals(
                        "$c $pad bar ${i + 1} must grow by twice the cover difference",
                        2 * (75.0 - 60.0), barsB[i].lengthA - barsA[i].lengthA, 1e-9
                    )
                }
            }
        }
    }

    @Test fun theRecordAndTheBarScheduleCarryTheSameCover() {
        val r = run(DesignCode.SBC, 60.0)
        val e = com.civileg.app.domain.calculations.utils.BbsGenerator.generateFootingBbs("F1", r.footing1)
        assertEquals(r.coverMm, r.footing1.coverMm, 1e-9)
        assertEquals(r.footing1.length - 2 * 60.0, e[0].lengthA, 1e-9)
        assertTrue("the cover the design ran on must reach the record", r.coverMm == 60.0)
    }

    @Test fun padSteelInTheRecordEqualsThePadScheduleWeight() {
        val r = run(DesignCode.SBC, 75.0)
        val sched = com.civileg.app.domain.calculations.utils.BbsGenerator
        val w1 = sched.generateFootingBbs("F1", r.footing1).sumOf { it.totalWeightKg }
        val w2 = sched.generateFootingBbs("F2", r.footing2).sumOf { it.totalWeightKg }
        assertEquals(r.footing1.steelWeight, w1, 1e-6)
        assertEquals(r.footing2.steelWeight, w2, 1e-6)
    }
}
