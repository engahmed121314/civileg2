package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing's steel figure is the schedule's cut-length total, and the same number is what the BOQ prices.
 *
 * The page, the report and the BOQ all read FootingResult.steelWeight, so the figure cannot differ between them; what
 * they read used to be the engine's net straight take-off, a smaller number than the schedule the drawing prints
 * beside it. The straight take-off is kept on the result as the named comparison.
 */
class FootingSteelWeightBasisTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun footing() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
        soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
    )

    @Test
    fun thePricedFigureIsTheScheduleTotalAndTheStraightTakeoffIsKept() {
        val res = footing()
        assertTrue("the straight take-off is kept", res.steelWeightStraightTakeoff > 0.0)
        assertTrue(
            "the priced figure is heavier than the straight take-off: ${res.steelWeight} vs ${res.steelWeightStraightTakeoff}",
            res.steelWeight > res.steelWeightStraightTakeoff
        )
        val scheduleKg = BbsGenerator.generateFootingBbs("Footing", res).sumOf { it.totalWeightKg }
        assertEquals("the priced figure is the schedule's own total", scheduleKg, res.steelWeight, 1e-6)
    }

    @Test
    fun theBoqPricesTheSameFieldThePagePrints() {
        val res = footing()
        val steelRow = BoqEstimator.footingRows(res).first { it.description.contains("Reinforcement steel") }
        assertEquals("the BOQ row prices the figure the page prints", res.steelWeight, steelRow.quantity, 1e-9)
    }
}
