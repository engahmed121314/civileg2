package com.civileg.app.domain.usecases

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.MaterialPrices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quantities page reads the same takeoff as the beam sheet: the steel lines are the takeoff lines
 * plus the 10 % lap/waste the page has always carried, written on the line, and both bar sets are in it.
 */
class CalculateElementBoqBeamSteelTest {
    private val useCase = CalculateElementBoq()

    private fun beamItems() = useCase.calculateBeamBoq(
        width = 250.0, depth = 600.0, span = 5.0,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2, stirrupSpacingMm = 200.0,
        coverMm = 50.0,
        prices = MaterialPrices()
    )

    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
        bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 200.0, midSpacingMm = 200.0,
        supportZoneMm = 0.0
    )

    @Test fun quantitiesSteelIsTheTakeoffTimesTheStatedWaste() {
        val steel = beamItems().filter { it.category == BoqCategory.REINFORCEMENT }
        assertEquals(2, steel.size)
        val tons = steel.fold(0.0) { acc, item -> acc + item.quantity }
        assertEquals(takeoff.totalKg * 1.10 / 1000.0, tons, 1e-9)
    }

    @Test fun topSteelIsInTheQuantitiesPage() {
        val main = beamItems().first { it.itemId == "BEAM_REINF_001" }
        assertEquals((takeoff.kg("1") + takeoff.kg("2")) * 1.10 / 1000.0, main.quantity, 1e-9)
        // more than the bottom set alone: the top bars are in the number, not only in the description
        assertTrue(main.quantity > takeoff.kg("1") * 1.10 / 1000.0)
        assertTrue(main.description.contains("2Ø12mm"))
        assertTrue(main.description.contains("10%"))
    }

    /**
     * Side bars are weighed with the main bars and named in the same sentence. The two assertions are the two halves
     * of the decision: the number includes mark 6, and the words say so, so a surveyor reconciling the line against
     * the take-off finds the difference explained on the line itself.
     */
    @Test fun sideBarsAreInTheMainLineAndNamedInItsWords() {
        val items = useCase.calculateBeamBoq(
            width = 250.0, depth = 700.0, span = 5.0,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, stirrupSpacingMm = 200.0,
            coverMm = 50.0,
            prices = MaterialPrices(),
            sideBarsPerFace = 2, sideBarDiaMm = 10.0
        )
        val withBars = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 700.0, coverMm = 50.0,
            bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 200.0, midSpacingMm = 200.0,
            supportZoneMm = 0.0, sideBarsPerFace = 2, sideBarDiaMm = 10.0
        )
        val main = items.first { it.itemId == "BEAM_REINF_001" }
        assertEquals((withBars.kg("1") + withBars.kg("2") + withBars.kg("6")) * 1.10 / 1000.0, main.quantity, 1e-9)
        assertTrue("mark 6 must be named on the line: " + main.description, main.description.contains("mark 6"))
        assertTrue(main.description.contains("4Ø10mm"))
        // The breakdown still exists behind the total.
        assertTrue(withBars.kg("6") > 0.0)
        assertEquals(4, withBars.line("6")!!.count)
    }

    @Test fun aBeamWithNoSideBarsIsPricedExactlyAsBefore() {
        val main = beamItems().first { it.itemId == "BEAM_REINF_001" }
        assertTrue("a beam with no side bars must not name mark 6: " + main.description,
            !main.description.contains("mark 6"))
        assertEquals((takeoff.kg("1") + takeoff.kg("2")) * 1.10 / 1000.0, main.quantity, 1e-9)
    }

    @Test fun stirrupLineIsTheTakeoffStirrups() {
        val stir = beamItems().first { it.itemId == "BEAM_STIR_001" }
        assertEquals((takeoff.kg("3") + takeoff.kg("4")) * 1.10 / 1000.0, stir.quantity, 1e-9)
        // The description carries the takeoff's own count rather than a number of its own: 25 from the station
        // walk, where the axis formula this replaced gave 2 x ceil(1250 / 200) + ceil(2500 / 200) = 27. Both are
        // asserted - the count itself, and that the page's sentence is built from it - so a page printing a stale
        // number fails on the second line instead of passing because the first line agreed with it.
        val sets = takeoff.line("3")!!.count
        assertEquals(25, sets)
        assertTrue("the quantities page must carry the takeoff's own count ($sets), not one of its own: " +
            stir.description, stir.description.contains("$sets sets"))
    }
}
