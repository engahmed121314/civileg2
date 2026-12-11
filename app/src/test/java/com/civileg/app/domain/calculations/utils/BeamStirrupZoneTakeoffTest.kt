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
 * a support length and of 200 between them, to the last position inside the far cover, with a station placed on a
 * boundary the step would otherwise overshoot into the tighter zone. That is 38 stations. The closed form this
 * replaced, 2 x ceil(1250/100) + ceil(2500/200) = 26 + 13 = 39, counted from the axis and charged the boundary
 * stirrup to both runs, so it priced bars the drawing never showed; the unclamped walk then counted 37 and left
 * 175 mm of a 100 mm zone with no stirrup in it. A test on the sample beam proves nothing here: its two spacings are
 * equal, which is exactly the case where the branches collapse, so the tests below hold both ends.
 */
class BeamStirrupZoneTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        zones = BeamSteelTakeoff.zones(5000.0, 100.0, 200.0, 1250.0, 2, 10.0)
    )

    @Test fun theZoneAndTheTighterSupportSpacingCount38() {
        assertEquals(38, takeoff.line("3")!!.count)
    }

    @Test fun theFirstStationIsTheCoverAndNotACoverPlusAConstant() {
        // The position rule is the cover, so a sheet at cover 25 and a sheet at cover 50 differ by the cover and by
        // nothing else. A first stirrup held back from the face by a fixed distance would move every station on every
        // sheet whose cover is not that distance, and no printed rule has been read for such a distance.
        val zones = BeamSteelTakeoff.zones(5000.0, 200.0, 200.0, 0.0, 2, 10.0)
        val at25 = BeamSteelTakeoff.stirrupStations(5000.0, zones, 25.0)
        val at50 = BeamSteelTakeoff.stirrupStations(5000.0, zones, 50.0)
        assertEquals(25.0, at25.first(), 1e-9)
        assertEquals(4825.0, at25.last(), 1e-9)
        assertEquals(50.0, at50.first(), 1e-9)
        assertEquals(4850.0, at50.last(), 1e-9)
    }

    /**
     * The transition draws one stirrup at the boundary, not two a few millimetres apart. At cover 25 the step lands on
     * 3725 and the boundary is 3750, so the station before the boundary is re-spaced to the midpoint of 3525 and 3750,
     * which is 3637.5: the pair is gone, the boundary keeps its own station so the 100 mm zone still opens where it
     * starts, and the count does not move - 39 stations either way.
     */
    @Test fun theStationBeforeABoundaryIsRespacedSoTheTransitionIsNotATightPair() {
        val zones = BeamSteelTakeoff.zones(5000.0, 100.0, 200.0, 1250.0, 2, 10.0)
        val stations = BeamSteelTakeoff.stirrupStations(5000.0, zones, 25.0)
        assertEquals(39, stations.size)
        assertTrue("the boundary carries its own station", stations.contains(3750.0))
        assertTrue("the station before it is the midpoint of 3525 and 3750", stations.contains(3637.5))
        assertTrue("no station sits 25 mm before the boundary", !stations.contains(3725.0))
        val gaps = stations.zipWithNext { a, b -> b - a }
        assertEquals("the tightest gap is a design spacing, not a leftover", 100.0, gaps.min(), 1e-9)
    }

    @Test fun noGapInsideAZoneIsWiderThanThatZonesSpacing() {
        // The assertion the count follows from, so it holds for any span and any set of spacings: between two
        // consecutive stations, every zone the gap crosses allows at least that gap. A step taken inside the wider
        // middle length and landing past the boundary used to leave 175 mm of a 100 mm zone with no stirrup in it,
        // which a count cannot see: the drawing and the schedule agreed on 37 and both were wrong.
        val zones = BeamSteelTakeoff.zones(5000.0, 100.0, 200.0, 1250.0, 2, 10.0)
        val stations = BeamSteelTakeoff.stirrupStations(5000.0, zones)
        assertTrue(stations.size > 2)
        for ((a, b) in stations.zipWithNext()) {
            val allowed = zones.filter { it.endLocation > a && it.startLocation < b }.minOf { it.spacing }
            assertTrue("gap $a to $b is ${b - a} mm in a zone that allows $allowed mm", b - a <= allowed + 1e-9)
        }
        // The boundary at 3750 carries a station of its own, which is what closes the gap.
        assertTrue(stations.contains(3750.0))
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
        assertTrue(steel.first { it.itemId == "BEAM_STIR_001" }.description.contains("38 sets"))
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
        assertEquals(38, takeoff.line("3")!!.count)
        assertTrue(takeoff.totalKg > threeLengths.totalKg)
    }
}
