package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECP2025FootingRules
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max

/**
 * The number of bars on the footing sheet, the schedule and the weight is one count, and it has to carry the steel the
 * design sized. n bars at a spacing s over a span W deliver n * A / W per metre, and the design's density is A / s per
 * metre, so the count cannot be below W / s: a count below it is less steel than the engine's own minimum requires, on a
 * sheet a reader prices from.
 */
class FootingBarCountDensityTest {

    private val engine = testCalculatorEngine()

    private val cases = listOf(
        Triple(1200.0, 800.0, 300.0 to 500.0),
        Triple(1200.0, 800.0, 400.0 to 400.0),
        Triple(800.0, 600.0, 250.0 to 250.0),
        Triple(2000.0, 1300.0, 300.0 to 600.0),
        Triple(1500.0, 1000.0, 300.0 to 400.0),
        Triple(3000.0, 2000.0, 500.0 to 700.0)
    )

    private fun designs() = cases.map { (p, ps, cols) ->
        engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = p, ps = ps, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = cols.first, colT = cols.second, code = DesignCode.ECP
        )
    }

    @Test fun theCountOverEachSideIsAtLeastTheSpanOverItsOwnSpacing() {
        for (r in designs()) {
            // Bars running along L are spaced across the width and bars along B across the length, and each direction
            // has its own designed spacing: one spacing cannot size both counts.
            val sx = r.reinforcementBottom.spacing
            val sy = r.spacingY ?: sx
            assertTrue(
                "barsX ${r.barsX} for a ${r.width} mm side at $sx mm",
                r.barsX >= max(5, ceil(r.width / sx).toInt())
            )
            assertTrue(
                "barsY ${r.barsY} for a ${r.length} mm side at $sy mm",
                r.barsY >= max(5, ceil(r.length / sy).toInt())
            )
        }
    }

    @Test fun theCountDeliversTheDensityTheDesignSizedAndTheEnginesOwnMinimum() {
        for (r in designs()) {
            // The per-direction requirements are on the result now (steelRequiredX and steelRequiredY, mm2 per metre).
            // The provided-against-required row still carries the governing direction's pair, and it is the fallback
            // for a result from an engine that designs one direction only.
            val row = r.safetyChecks.firstOrNull { it.name == "Reinforcement Provided vs Required" }
            assertTrue("the footing result must carry the provided-against-required row", row != null)
            assertEquals("the row compares areas, in mm2 per metre", "mm\u00B2", row!!.unit)
            val governingPerM = row.limit
            val minimumPerM = ECP2025FootingRules.minSteelMm2(25.0, 360.0, 1000.0, r.thickness)
            // Each direction carries its own selection now, so each side is checked against the steel its own design
            // asked for rather than against the governing direction's requirement.
            val sides = listOf(
                Triple(r.barsX, r.width, r.barDiameter) to (r.steelRequiredX ?: governingPerM),
                Triple(r.barsY, r.length, r.barDiameterY ?: r.barDiameter) to (r.steelRequiredY ?: governingPerM)
            )
            for ((side, requiredPerM) in sides) {
                val (bars, span, dia) = side
                val areaSide = PI / 4.0 * dia * dia
                val deliveredPerM = bars * areaSide / (span / 1000.0)
                assertTrue(
                    "a ${span.toInt()} mm side at $dia mm: $bars bars deliver " +
                        "${"%.1f".format(deliveredPerM)} mm2/m against ${"%.1f".format(requiredPerM)} required",
                    deliveredPerM >= requiredPerM - 1e-6
                )
                assertTrue(
                    "a ${span.toInt()} mm side at $dia mm: $bars bars deliver " +
                        "${"%.1f".format(deliveredPerM)} mm2/m against the ${"%.1f".format(minimumPerM)} mm2/m minimum",
                    deliveredPerM >= minimumPerM - 1e-6
                )
            }
        }
    }

    @Test fun theWeightPricesEachDirectionWithItsOwnBarArea() {
        for (r in designs()) {
            val diaX = r.barDiameter
            val diaY = r.barDiameterY ?: diaX
            val expected = (r.barsX * (r.length / 1000.0) * PI / 4.0 * diaX * diaX +
                r.barsY * (r.width / 1000.0) * PI / 4.0 * diaY * diaY) * 7850.0 / 1e6
            assertEquals(
                "weight of ${r.barsX}O$diaX along L and ${r.barsY}O$diaY along B",
                expected, r.steelWeight, 1e-6
            )
        }
    }

    @Test fun theOldFormulaWasShortExactlyWhereTheSpanIsNotAMultipleOfTheSpacing() {
        // The count used to be ceil((span - 100) / spacing). The claim behind the fix, stated so it can fail: that count
        // is below span / spacing exactly when it delivers less than one bar per spacing of width, which is the density
        // the design sized. No engine call is needed to state it; the sweep covers the spans and spacings the page meets.
        var short = 0
        for (spacing in listOf(100, 125, 150, 175, 200, 250)) {
            for (span in 1000..3200 step 50) {
                val before = max(5, ceil((span - 100.0) / spacing).toInt())
                // span and spacing are both Int here, so span / spacing would floor before the ceil and the count
                // asserted would be the floored one. The Double division is the point of the test, not a formality.
                val now = max(5, ceil(span.toDouble() / spacing).toInt())
                assertTrue("the count may not fall: $span at $spacing", now >= before)
                val wasShort = before.toDouble() / span < 1.0 / spacing
                if (now > before) {
                    short++
                    assertTrue("$span mm at $spacing mm: the extra bar is only justified where the old count was short", wasShort)
                }
            }
        }
        assertTrue("no span in this sweep shows the defect, so the sweep proves nothing", short > 0)
    }
}
