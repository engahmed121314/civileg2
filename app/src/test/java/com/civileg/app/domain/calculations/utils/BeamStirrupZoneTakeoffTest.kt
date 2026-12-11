package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A beam with a real support zone and a tighter support spacing: span 5000, zone 1250, support 100,
 * mid 200, 250x600, 5Ø16 / 2Ø12 / Ø10, 2 legs. 2 x ceil(1250/100) + ceil(2500/200) = 26 + 13 = 39 stirrups.
 * The schedule, the result card and the quantities page must all carry that one count and one total.
 * A test on the sample beam proves nothing here: its two spacings are equal, which is exactly the case
 * where the branches collapse.
 */
class BeamStirrupZoneTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        supportSpacingMm = 100.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
    )

    @Test fun theZoneAndTheTighterSupportSpacingCount39() {
        assertEquals(39, takeoff.line("3")!!.count)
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
        assertTrue(steel.first { it.itemId == "BEAM_STIR_001" }.description.contains("39 sets"))
        // The line names both runs, so a reader can reconcile it with the card: the tighter spacing over the zone and
        // the wider one over the middle, not one number for two spacings.
        val line = steel.first { it.itemId == "BEAM_STIR_001" }.description
        assertTrue(line, line.contains("@ 100mm over 1250mm at each end"))
        assertTrue(line, line.contains("@ 200mm over the middle"))
    }

    @Test fun uniformSpacingGivesADifferentCountSoTheTestCanFail() {
        val uniform = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2,
            supportSpacingMm = 200.0, midSpacingMm = 200.0, supportZoneMm = 1250.0
        )
        assertEquals(27, uniform.line("3")!!.count)
        assertTrue(takeoff.totalKg > uniform.totalKg)
    }
}
