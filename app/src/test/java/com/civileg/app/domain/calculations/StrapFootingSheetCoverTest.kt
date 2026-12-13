package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cover on the strap footing record is the cover the design ran on, and it is the one the page entered.
 *
 * It used to be neither: [CalculatorEngine.calculateStrapFooting] built its inputs without a cover, so the design
 * engine's own default stood behind every strap footing, while the page showed a cover field the design never read
 * and the sheet drew a third number. The cover is now a required argument, the design reads it, and the record carries
 * it back out.
 */
class StrapFootingSheetCoverTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun run(code: DesignCode, coverMm: Double = 60.0) = engine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16,
        coverMm = coverMm
    )

    @Test fun recordCoverIsTheCoverThePageEntered() {
        for (c in DesignCode.entries) assertEquals(c.name, 60.0, run(c).coverMm, 1e-9)
    }

    @Test fun aCoverOtherThanTheEngineDefaultReachesTheRecord() {
        // 60 is not the engine's old default of 75: a record still reading 75 here would mean the argument was dropped.
        assertEquals(60.0, run(DesignCode.ECP, 60.0).coverMm, 1e-9)
        assertEquals(75.0, run(DesignCode.ECP, 75.0).coverMm, 1e-9)
    }

    @Test fun padSteelInTheRecordEqualsThePadScheduleWeight() {
        val r = run(DesignCode.SBC)
        val sched = com.civileg.app.domain.calculations.utils.BbsGenerator
        val w1 = sched.generateFootingBbs("F1", r.footing1).sumOf { it.totalWeightKg }
        val w2 = sched.generateFootingBbs("F2", r.footing2).sumOf { it.totalWeightKg }
        assertEquals(r.footing1.steelWeight, w1, 1e-6)
        assertEquals(r.footing2.steelWeight, w2, 1e-6)
    }
}
