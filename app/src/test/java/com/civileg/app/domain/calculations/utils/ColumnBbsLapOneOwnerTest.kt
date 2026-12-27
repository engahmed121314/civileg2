// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.column.ColumnLap
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column schedule issues the lap the engine formed, not a lap of its own.
 *
 * `columnLapMm` used to call `SlabBarDetailing.lapLengthMm` - the slab and flat-slab rule, a Class B TENSION lap - on a
 * column designed in COMPRESSION, and it passed fcu straight in as f-prime-c with no 0.8 cube-to-cylinder conversion.
 * The sheet beside the schedule printed its own number from `Detailing.lsc`, so one column could carry two laps.
 *
 * The engine's `ColumnLap` is the only rule that knows the branch (compression for an ordinary column, a tension lap
 * under 18.7.4.3 for a special moment frame) and the 25.5.5.1 factors, and the result carries its answer. The schedule
 * reads that answer and nothing else.
 *
 * Numbers: a Dia 20 bar at fy 420 has a compression lap of 0.071 x 420 x 20 = 596.4 mm (25.5.5.1, fy at or below 420).
 * The slab rule on the same bar gave 1424.1 mm - ld 1095.4 with the cube taken as the cylinder, times the Class B 1.3 -
 * so the two numbers are 2.4 times apart and only one of them is a column lap.
 */
class ColumnBbsLapOneOwnerTest {

    private fun column(lap: ColumnLap.Result?) = CalculatorEngine.ColumnResult(
        width = 400.0, depth = 400.0, pu = 1200.0,
        reinforcement = CalculatorEngine.ReinforcementBar(numBars = 8, diameter = 20, type = "Main"),
        stirrups = CalculatorEngine.StirrupReinforcement(diameter = 10, spacing = 200.0),
        isSafe = true, concreteVolume = 0.48, code = DesignCode.SBC,
        columnLap = lap
    )

    private fun lapResult(lengthMm: Double) = ColumnLap.Result(
        assessed = true, lengthMm = lengthMm, branch = ColumnLap.Branch.COMPRESSION,
        spliceClass = "", clause = "SBC 304-CR-18 25.5.5.1 with 10.7.5.2.1",
        note = "Compression lap lsc = 596.4 mm"
    )

    @Test
    fun `the main bar carries the lap the engine formed`() {
        val rows = BbsGenerator.generateColumnBbs("C1", column(lapResult(596.4)), storyHeight_mm = 3000.0, fcuMpa = 30.0, fyMpa = 420.0)
        val main = rows.first { it.barMark == "01" }
        // 3000 mm of member plus the 596.4 mm lap, and not 3000 + 1424.1.
        assertEquals(3596.4, main.totalLengthPerBar, 1e-6)
    }

    @Test
    fun `no lap on the result issues no lap, rather than a second rule's number`() {
        val rows = BbsGenerator.generateColumnBbs("C1", column(null), storyHeight_mm = 3000.0, fcuMpa = 30.0, fyMpa = 420.0)
        val main = rows.first { it.barMark == "01" }
        assertEquals("one storey height, no splice", 3000.0, main.totalLengthPerBar, 1e-6)
    }
}
