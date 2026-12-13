package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The strap result carries the strengths its design ran on.
 *
 * The sheet computes its ECP laps (1.3 x lb) and its split cut lengths from fy and fcu. Those used to come from
 * StrapFootingViewModel fields, so a lap length on a signed drawing followed whatever strengths last passed through
 * the view model rather than the ones the design used. The record now carries them, required, and the engine stamps
 * them from its own arguments.
 *
 * What this does not prove: that the sheet prints the lap from the record. That is the next test, and it reads the
 * sheet through DxfDrawable.exportToDxf (utils/DxfExporter.kt) with strengths that differ from any view model's.
 */
class StrapResultStrengthsTest {

    private val engine = CalculatorEngine(mockk<SettingsManager>(relaxed = true))

    @Test
    fun `the result carries the strengths the design ran on`() {
        val fy = 400.0
        val fcu = 30.0
        val r = engine.calculateStrapFooting(
            col1Load = 800.0, col2Load = 1000.0, distance = 5000.0,
            col1W = 300.0, col1D = 600.0, col2W = 300.0, col2D = 600.0,
            soil = 150.0, fcu = fcu, fy = fy,
            code = DesignCode.ECP, preferredDiameter = 16, strapWidth = 400.0,
            // The engine's own default until this branch; the test's two assertions read fyMpa and fcuMpa off the record.
            coverMm = 75.0
        )
        assertEquals("the record must carry fy", fy, r.fyMpa, 0.0)
        assertEquals("the record must carry fcu", fcu, r.fcuMpa, 0.0)
    }
}
