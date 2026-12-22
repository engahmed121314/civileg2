package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The counts the sheet prints, read by the mark each one belongs to.
 *
 * The exported sheet draws mark 1 as the bars running along the width and spaced across the length, and mark 2 as the
 * bars running along the length and spaced across the width (ElementDxfDrawings.footingSheet, at the leaders it draws).
 * The engine's fields are named the other way round: [FootingResult.barsX] is the count taken across the width, which
 * is mark 2's count, and [FootingResult.barsY] is taken across the length, which is mark 1's.
 *
 * These two properties are that reading, in one place, so the sheet, the schedule and the table cannot each choose for
 * themselves. The test fails the moment the two are exchanged: without it a swap is a green build that puts the wrong
 * count under both marks, and the sheet still looks right. The two counts are deliberately different, because a square
 * plan cannot show a swap at all.
 */
class FootingMarkCountsTest {

    private fun result(barsX: Int, barsY: Int) = FootingResult(
        type = FootingType.ISOLATED,
        width = 2000.0, length = 3100.0, thickness = 500.0,
        soilPressure = 100.0, allowablePressure = 150.0,
        reinforcementBottom = ReinforcementBar(numBars = barsX, diameter = 18, spacing = 111.0),
        isSafe = true, code = DesignCode.ECP,
        concreteVolume = 3.1, steelWeight = 200.0, cost = 0.0,
        barsX = barsX, barsY = barsY
    )

    @Test
    fun markOneCarriesTheCountTakenAcrossTheLength() {
        val r = result(barsX = 18, barsY = 28)
        assertEquals("mark 1 is the bars along the width, counted across the length", 28, r.barsSpacedAcrossLength)
        assertEquals("mark 2 is the bars along the length, counted across the width", 18, r.barsSpacedAcrossWidth)
    }
}
