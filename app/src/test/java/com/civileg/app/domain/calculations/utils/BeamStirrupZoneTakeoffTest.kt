// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A beam with a real support zone and a tighter support spacing: span 5000, zone 1250, support 100,
 * mid 200, 250x600, 5Ø16 / 2Ø12 / Ø10, 2 legs.
 *
 * The count is the station walk's (BeamStirrupStations), which the elevation draws and the takeoff counts: from one
 * cover in, 50 mm, stepping at 100 inside the 1250 zones and at 200 between them, to the far cover - 37 stations.
 * The axis formula this replaced gave 2 x ceil(1250/100) + ceil(2500/200) = 26 + 13 = 39, counting the bar at each
 * zone boundary twice and never subtracting the cover. That figure is kept here as the historical note; the test
 * exists to prove the schedule, the result card and the quantities page carry ONE count, whichever it is.
 * A test on the sample beam proves nothing here: its two spacings are equal, which is exactly the case
 * where the branches collapse.
 */
class BeamStirrupZoneTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        supportSpacingMm = 100.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
    )

    @Test fun theZoneAndTheTighterSupportSpacingCountTheWalksStations() {
        // 37 from the walk; the axis formula gave 39. Two bars fewer is the boundary the formula double-counted.
        assertEquals(37, takeoff.line("3")!!.count)
    }

    @Test fun theQuantitiesPageCarriesTheSameCountAndTheSameTotal() {
        val items = CalculateElementBoq().calculateBeamBoq(
            width = 250.0, depth = 600.0, span = 5.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, stirrupSpacingMm = 200.0,
            coverMm = 50.0,
            prices = MaterialPrices(),
            supportSpacingMm = 100.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
        )
        val steel = items.filter { it.category == BoqCategory.REINFORCEMENT }
        val tons = steel.fold(0.0) { acc, item -> acc + item.quantity }
        assertEquals(takeoff.totalKg * 1.10 / 1000.0, tons, 1e-9)
        // The page must carry the takeoff's count, not a number of its own: 37 from the walk (39 under the
        // axis formula, which counted each zone boundary twice).
        assertTrue(steel.first { it.itemId == "BEAM_STIR_001" }.description.contains("37 sets"))
    }

    @Test fun uniformSpacingGivesADifferentCountSoTheTestCanFail() {
        val uniform = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2,
            supportSpacingMm = 200.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
        )
        // 25 from the walk, where the axis formula gave ceil(5000-2500 / 200) + 2 x ceil(1250/200) = 13 + 14 = 27.
        // The point of the assertion is that it differs from the zoned count above, so the zoned case can fail.
        assertEquals(25, uniform.line("3")!!.count)
        assertTrue(takeoff.totalKg > uniform.totalKg)
    }
}
