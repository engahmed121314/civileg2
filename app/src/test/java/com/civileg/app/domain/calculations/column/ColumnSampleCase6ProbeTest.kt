package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PROBE, not a correctness check.
 *
 * This is not a claim about 960 mm2. That figure was worked by hand - own weight 25 x 0.30 x 0.40 x 3.00 = 9.00 kN,
 * Pu 700 + 300 + 1.4 x 9.00 = 1012.6 kN, e = sqrt(40^2 + 30^2) / 1012.6 = 49.4 mm against the max(0.05t, 20) = 20 mm
 * limit, and the 0.8% floor 0.008 x 300 x 400 = 960 - and it belongs to ECPColumnAxialSteelTest and to the sample,
 * not here. A green on this test is not evidence that the number is right, and must not be quoted as one.
 *
 * Its only job is to answer, for the exact arguments the column page passes on its CASE 6 sample, whether the engine
 * throws, hangs, or returns. The page runs its design asynchronously, so a red on the page cannot say which of the
 * three happened; this can. The timeout turns a hang into a named failure instead of a stuck job.
 */
class ColumnSampleCase6ProbeTest {
    private val engine = testCalculatorEngine()

    @Test(timeout = 20_000L)
    fun `the arguments the column page passes for CASE 6 return from the engine`() {
        val r = engine.designColumn(
            width = 300.0, depth = 400.0, pu = 1000.0, mx = 40.0, my = 30.0,
            fcu = 25.0, fy = 400.0, code = DesignCode.ECP,
            isCircular = false, connectedSlab = "SOLID", hasCap = false,
            clearHeight = 3000.0, preferredDiameter = 16,
            autoOptimize = true, manualNumBars = null,
            autoIncludeSelfWeight = true, isSeismic = false,
            inclinationDeg = 0.0, leanAgainstH = false, horizontalKn = 0.0
        )
        println(
            "PROBE CASE 6: returned. astRequiredMm2=" + r.astRequiredMm2 +
                " axialAssessed=" + r.axialAssessed +
                " axialCapacity=" + r.axialCapacity +
                " bars=" + r.reinforcement.numBars + " dia=" + r.reinforcement.diameter +
                " eq412aNote=" + r.warnings.any { it.contains("Eq 4-12-a covers") } +
                " warnings=" + r.warnings.size
        )
        assertTrue("the engine returned a result for the page's CASE 6 arguments", r.width > 0.0)
    }
}
