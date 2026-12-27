// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A takeoff weighs what is drawn. An input it cannot weigh stops the quantity; it never becomes a
 * default that looks like a real number. A zero spacing used to be coerced to 50 mm, which is four
 * times the stirrup steel of a 200 mm beam.
 */
class BeamSteelTakeoffRefusalTest {

    private fun of(
        span: Double = 5000.0, width: Double = 250.0, depth: Double = 600.0,
        bottomDia: Double = 16.0, bottomCount: Int = 5,
        topDia: Double = 12.0, topCount: Int = 2,
        stirrupDia: Double = 10.0, legs: Int = 2,
        supportSpacing: Double = 200.0, midSpacing: Double? = null, zone: Double = 0.0
    ) = BeamSteelTakeoff.of(
        spanMm = span, widthMm = width, depthMm = depth, coverMm = 50.0,
        bottomDiaMm = bottomDia, bottomCount = bottomCount,
        topDiaMm = topDia, topCount = topCount,
        stirrupDiaMm = stirrupDia, stirrupLegs = legs,
        supportSpacingMm = supportSpacing, midSpacingMm = midSpacing, supportZoneMm = zone
    )

    private fun refuses(reason: BeamSteelTakeoff.Reason, block: () -> Unit) {
        try {
            block()
            fail("a takeoff was produced from an input it cannot weigh")
        } catch (e: BeamSteelTakeoff.TakeoffInputException) {
            assertEquals(reason, e.reason)
        }
    }

    @Test fun aBadSpacingIsRefusedAndNotTurnedIntoFifty() {
        refuses(BeamSteelTakeoff.Reason.STIRRUP_SPACING) { of(supportSpacing = 0.0) }
        refuses(BeamSteelTakeoff.Reason.STIRRUP_SPACING) { of(supportSpacing = -200.0) }
        refuses(BeamSteelTakeoff.Reason.STIRRUP_SPACING) { of(midSpacing = 0.0) }
        refuses(BeamSteelTakeoff.Reason.STIRRUP_SPACING) { of(supportSpacing = Double.NaN) }
    }

    @Test fun impossibleGeometryAndBarsAreRefused() {
        refuses(BeamSteelTakeoff.Reason.GEOMETRY) { of(span = 0.0) }
        refuses(BeamSteelTakeoff.Reason.GEOMETRY) { of(bottomCount = -1) }
        refuses(BeamSteelTakeoff.Reason.BAR) { of(bottomDia = 0.0) }
        refuses(BeamSteelTakeoff.Reason.BAR) { of(stirrupDia = 0.0) }
    }

    @Test fun validInputsStillWeighSoTheRefusalDoesNotCreep() {
        assertEquals(70.331553, of().totalKg, 0.05)
        // 25 from the station walk (27 under the axis formula); an omitted mid spacing means one spacing, not 50 mm.
        assertEquals(25, of().line("3")!!.count)
        // 37 stations from the walk (the axis formula gave 39), so the stirrup line is 37 x 1.490 m at
        // 0.6165 kg/m = 33.987645 kg. The two straight lines do not move: 5 x 4.900 m at 1.57824 = 38.666880
        // and 2 x 4.900 m at 0.88776 = 8.700048. The total is 81.354573, not the 83.2 that followed from 39.
        assertEquals(81.354573, of(supportSpacing = 100.0, midSpacing = 200.0, zone = 1250.0).totalKg, 1e-6)
        // a beam with no top set is valid: no line, not a refusal
        assertEquals(2, of(topDia = 0.0, topCount = 0).lines.size)
    }

    @Test fun aSavedDesignWithoutASpacingCannotBecomeAQuantity() {
        try {
            CalculateElementBoq().calculateBeamBoq(
                width = 250.0, depth = 600.0, span = 5.0,
                bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
                stirrupDiaMm = 10.0, stirrupLegs = 2, stirrupSpacingMm = 0.0,
                coverMm = 50.0,
                prices = MaterialPrices()
            )
            fail("a beam with no stirrup spacing produced quantities")
        } catch (e: BeamSteelTakeoff.TakeoffInputException) {
            assertEquals(BeamSteelTakeoff.Reason.STIRRUP_SPACING, e.reason)
            assertTrue(e.reason.message.contains("Stirrup spacing"))
        }
    }
}
