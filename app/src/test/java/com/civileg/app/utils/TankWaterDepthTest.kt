package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The water depth the tank is designed for is the user's number, not the engine's.
 *
 * The engine used to subtract a 300 mm freeboard of its own inside [CalculatorEngine.designTank] and clamp the result
 * to 100 mm, so a number nobody entered set the hydrostatic pressure, the wall steel and the base thickness on every
 * run. The freeboard is now an input on the page, the derived depth is carried on the result and printed, and the sheet
 * reads it off the result instead of recomputing it.
 */
class TankWaterDepthTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        heightM: Double = 3.5,
        freeboardMm: Double = 300.0,
        capacity: Double = 50.0
    ) = engine.designTank(
        type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
        capacity = capacity,
        heightM = heightM,
        freeboardMm = freeboardMm,
        allowableBearingKpa = 150.0,
        fcu = 30.0,
        fy = 420.0,
        code = DesignCode.ECP
    )

    @Test
    fun theDepthTheDesignUsedIsOnTheResult() {
        val res = design(heightM = 3.5, freeboardMm = 300.0)
        assertEquals("3.5 m less a 300 mm freeboard is the depth the design ran for", 3200.0, res.waterDepthMm, 1e-9)
        assertEquals("the tank still holds the capacity asked for", 50.0, res.capacity, 1e-6)
        val geometry = res.calculationSteps.first { it.title == "Tank Geometry" }
        assertTrue(
            "the geometry step prints the depth behind the capacity: ${geometry.result}",
            geometry.result.contains("3.20 m")
        )
    }

    @Test
    fun theFreeboardMovesThePressureAndTheDesign() {
        // The pressure is the water depth, so a different freeboard must give a different pressure: this is the number
        // that used to be fixed at 300 mm whatever the user said.
        val shallow = design(heightM = 3.5, freeboardMm = 1000.0)
        val deep = design(heightM = 3.5, freeboardMm = 0.0)
        assertEquals(2500.0, shallow.waterDepthMm, 1e-9)
        assertEquals(3500.0, deep.waterDepthMm, 1e-9)
        assertEquals("p = gamma_w * 2.5 m", 9.81 * 2.5, shallow.waterPressure, 1e-6)
        assertEquals("p = gamma_w * 3.5 m", 9.81 * 3.5, deep.waterPressure, 1e-6)
        assertTrue(
            "a deeper tank must not design thinner walls than a shallower one",
            deep.wallThickness >= shallow.wallThickness
        )
    }

    @Test
    fun aFreeboardThatLeavesNoDepthStopsTheDesign() {
        val e = runCatching { design(heightM = 3.5, freeboardMm = 3500.0) }.exceptionOrNull()
        assertTrue("the design must stop, not clamp to a depth nobody entered: $e", e is IllegalArgumentException)
        assertTrue("the refusal names the freeboard and what it decides: ${e?.message}",
            e?.message.orEmpty().contains("Freeboard") && e?.message.orEmpty().contains("water depth"))
    }

    @Test
    fun aNegativeFreeboardStopsTheDesign() {
        val e = runCatching { design(freeboardMm = -50.0) }.exceptionOrNull()
        assertTrue("a negative freeboard is not a depth from the top down: $e", e is IllegalArgumentException)
    }

    @Test
    fun theSheetDrawsTheDepthTheDesignUsed() {
        val sheet = DxfExporter().renderToString(TankSheet.drawing(design(heightM = 3.5, freeboardMm = 500.0))!!)
        assertTrue("the sheet prints the design depth, not height - 300: $sheet", sheet.contains("WATER LEVEL h=3000"))
        assertTrue("the sheet prints the freeboard that goes with it: $sheet", sheet.contains("FREEBOARD 500"))
    }

    @Test
    fun aSavedDesignWithNoRecordedDepthDrawsNoWaterLevel() {
        // Designs saved before the field existed carry 0. The sheet says nothing about a water level rather than
        // filling in height - 300, which is what it used to do.
        val old = design().copy(waterDepthMm = 0.0)
        val drawing = TankSheet.drawing(old)
        assertNotNull("the geometry and the bars still print", drawing)
        assertFalse("no invented water level", DxfExporter().renderToString(drawing!!).contains("WATER LEVEL"))
    }
}
