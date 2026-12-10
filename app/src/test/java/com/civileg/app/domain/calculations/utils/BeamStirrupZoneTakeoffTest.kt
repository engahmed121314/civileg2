package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A beam with a real support zone and a tighter support spacing: span 5000, zone 1250, support 100,
 * mid 200, 250x600, 5Ø16 / 2Ø12 / Ø10, 2 legs. The schedule, the result card and the quantities page must
 * all carry one count and one total.
 *
 * The count is the elevation's own walk: the first stirrup at the cover, then a step of 100 while the position is in
 * a support length and of 200 between them, to the last position inside the far cover. That is 20 stations in the two
 * support lengths and 17 in the middle, 37 in all. The closed form this replaced, 2 x ceil(1250/100) + ceil(2500/200)
 * = 26 + 13 = 39, counted from the axis and charged the boundary stirrup to both runs, so it priced two bars the
 * drawing never showed. A test on the sample beam proves nothing here: its two spacings are equal, which is exactly
 * the case where the branches collapse, so the pair below holds both ends.
 */
class BeamStirrupZoneTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        zones = BeamSteelTakeoff.zones(5000.0, 100.0, 200.0, 1250.0, 2, 10.0)
    )

    @Test fun theZoneAndTheTighterSupportSpacingCount37() {
        assertEquals(37, takeoff.line("3")!!.count)
    }

    @Test fun theQuantitiesPageCarriesTheSameCountAndTheSameTotal() {
        val items = CalculateElementBoq().calculateBeamBoq(
            width = 250.0, depth = 600.0, span = 5.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, stirrupSpacingMm = 200.0,
            prices = MaterialPrices(),
            supportSpacingMm = 100.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
        )
        val steel = items.filter { it.category == BoqCategory.REINFORCEMENT }
        val tons = steel.fold(0.0) { acc, item -> acc + item.quantity }
        assertEquals(takeoff.totalKg * 1.10 / 1000.0, tons, 1e-9)
        assertTrue(steel.first { it.itemId == "BEAM_STIR_001" }.description.contains("37 sets"))
    }

    @Test fun oneSpacingOverThreeLengthsCostsWhatOneSpacingOverOneLengthCosts() {
        // The invariant the zone work must not break: when the design gives one spacing, splitting the span into
        // three lengths changes neither the count nor the weight. A zone that moved either number would be inventing
        // steel, and this is the pair that proves it: the same beam, once as one length and once as three.
        val oneLength = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2,
            zones = BeamSteelTakeoff.zones(5000.0, 200.0, 200.0, 0.0, 2, 10.0)
        )
        val threeLengths = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2,
            zones = BeamSteelTakeoff.zones(5000.0, 200.0, 200.0, 1250.0, 2, 10.0)
        )
        assertEquals(oneLength.line("3")!!.count, threeLengths.line("3")!!.count)
        assertEquals(oneLength.totalKg, threeLengths.totalKg, 1e-9)
        // And the tighter support spacing is still counted as the tighter spacing, so the assertion above can fail.
        assertEquals(37, takeoff.line("3")!!.count)
        assertTrue(takeoff.totalKg > threeLengths.totalKg)
    }
}
