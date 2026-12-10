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
        prices = MaterialPrices()
    )

    // A saved beam carries one stirrup spacing and no zone, so the page prices one zone over the span, which is what the
    // card prints for a beam whose face spacing is the code maximum: ceil(5000 / 200) = 25 stirrups. A quarter span was a
    // length nobody computed and made the page print 27 for a beam whose card said 25.
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0,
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

    @Test fun stirrupLineIsTheTakeoffStirrups() {
        val stir = beamItems().first { it.itemId == "BEAM_STIR_001" }
        assertEquals((takeoff.kg("3") + takeoff.kg("4")) * 1.10 / 1000.0, stir.quantity, 1e-9)
        assertTrue(stir.description.contains("25 sets"))
        // No zone in the record: the line says the one spacing covers the span, so it can be reconciled with the card.
        assertTrue(stir.description, stir.description.contains("@ 200mm over the span"))
    }
}
