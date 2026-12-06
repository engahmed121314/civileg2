package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/** The cover on the strap footing record is the cover the design ran on, so the sheet and the design agree. */
class StrapFootingSheetCoverTest {
    private fun run(code: DesignCode) = CalculatorEngine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = code, preferredDiameter = 16
    )

    @Test fun recordCoverIsTheCoverTheEngineUsed() {
        val designCover = StrapFootingDesignEngine.Inputs(
            column1Load = 800.0, column2Load = 1200.0, distanceBetweenColumns = 5000.0,
            column1Width = 400.0, column1Depth = 400.0, column2Width = 400.0, column2Depth = 400.0,
            soilBearingCapacity = 200.0, fcu = 30.0, fy = 420.0
        ).cover
        for (c in DesignCode.entries) assertEquals(c.name, designCover, run(c).coverMm, 1e-9)
    }
}
