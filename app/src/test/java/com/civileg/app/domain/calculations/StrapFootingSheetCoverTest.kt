// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/** The cover on the strap footing record is the cover the design ran on, so the sheet and the design agree. */
class StrapFootingSheetCoverTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun run(code: DesignCode, coverMm: Double? = null) = engine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16, coverMm = coverMm
    )

    @Test fun recordCoverIsTheCoverTheEngineUsed() {
        // SBC 304 and ACI 318 print a cast-against-ground cover, so a strap with none typed runs on that clause value.
        // ECP prints none, so an ECP strap has to be given one, exactly as the page gives the cover the user typed;
        // there is no ECP default left to fall back on. Either way the record carries the cover the design ran on.
        for (c in DesignCode.entries) {
            val given = if (c == DesignCode.ECP) 50.0 else FootingCover.defaultMm(c)
            // What the engine is given when the user types no cover: the code's own default.
            val designCover = StrapFootingDesignEngine.Inputs(
                column1Load = 800.0, column2Load = 1200.0, distanceBetweenColumns = 5000.0,
                column1Width = 400.0, column1Depth = 400.0, column2Width = 400.0, column2Depth = 400.0,
                soilBearingCapacity = 200.0, fcu = 30.0, fy = 420.0,
                cover = given
            ).cover
            assertEquals(c.name, given, designCover, 1e-9)
            // And the record carries the cover the design ran on, not a second guess.
            assertEquals(c.name, designCover, run(c, given).coverMm, 1e-9)
        }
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
