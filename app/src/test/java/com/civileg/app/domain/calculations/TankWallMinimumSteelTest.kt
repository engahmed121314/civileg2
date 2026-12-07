package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank wall minimum is one rule with several floors, not one number: the water-retaining band, 0.50% of A_c,req as
 * clause 6-2-5-6-1 prints it, the app's own 0.50% of b.t, and Table 6-14's row for the stress state the direction is
 * actually in. The greatest governs. Every expected value here is recomputed from the engine's own thickness, cover and
 * bar diameter, so nothing is pinned to today's output.
 */
class TankWallMinimumSteelTest {
    private val b = 1000.0
    private val engine = ECPTank()
    private val rect = engine.calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_ELEVATED, floorSupportConfirmed = true)
    private val circ = engine.calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)

    @Test
    fun `the rectangular wall vertical takes the greatest floor, and the band is not it`() {
        val t = rect.wallThickness
        val d = t - rect.coverMm - rect.wallReinforcement.barDiameter / 2.0
        val band = engine.rhoMinSection3(t) * b * t
        val floor = maxOf(
            band,
            0.005 * b * d,                                             // clause 6-2-5-6-1, 0.50% of A_c,req = b.d
            0.005 * b * t,                                             // the app's conservative addition
            maxOf(engine.rho614BendingTensionFace(420.0), 0.0040) * b * t  // Table 6-14 bending row, 0.40% total
        )
        assertTrue("the floor is above the band in this case, so this test is about the floor", floor > band)
        assertTrue("required ${rect.wallReinforcement.astRequired} is under the governing floor $floor", rect.wallReinforcement.astRequired >= floor - 0.5)
        assertTrue("provided ${rect.wallReinforcement.astProvided} is under the governing floor $floor", rect.wallReinforcement.astProvided >= floor - 0.5)
    }

    @Test
    fun `the rectangular wall horizontal takes clause 6-2-5-6-2 over the band`() {
        val t = rect.wallThickness
        val band = engine.rhoMinSection3(t) * b * t
        val floor = maxOf(band, 0.0025 * b * t)   // fy 420 -> 0.25%
        val provided = (1000.0 / rect.wallReinforcement.tiesSpacing) * (Math.PI * rect.wallReinforcement.tiesDiameter * rect.wallReinforcement.tiesDiameter / 4.0)
        assertTrue("the horizontal floor is above the band in this case", floor > band)
        assertTrue("horizontal provided $provided is under the floor $floor", provided >= floor - 0.5)
    }

    @Test
    fun `the circular hoop takes the wholly-in-tension row, which is 0_45 at fy 420`() {
        val t = circ.wallThickness
        val floor = engine.tankWallHoopMin(t, 420.0)
        assertEquals("Table 6-14 wholly in tension is 0.45% at fy >= 350", 0.0045 * b * t, engine.rho614WhollyInTension(420.0) * b * t, 1e-9)
        assertTrue("hoop required ${circ.wallReinforcement.astRequired} is under the hoop floor ${floor.area} (${floor.rule})",
            circ.wallReinforcement.astRequired >= floor.area - 0.5)
    }

    @Test
    fun `the circular vertical takes the same vertical floor as the rectangular wall`() {
        val floor = engine.tankWallVerticalMin(circ.wallThickness - 50.0 - 8.0, circ.wallThickness, 420.0)
        assertTrue("the circular vertical floor is 0.50% of b.t at this thickness, not 0.6 of the hoop", floor.area >= 0.005 * b * circ.wallThickness - 0.5)
        assertTrue("the vertical floor never collapses below the band", floor.area >= engine.rhoMinSection3(circ.wallThickness) * b * circ.wallThickness - 0.5)
    }

    @Test
    fun `a mild-steel wall gets the 0_80 tension row and the 0_30 horizontal ratio`() {
        assertEquals(0.0080, engine.rho614WhollyInTension(240.0), 1e-9)
        assertEquals(0.0025, engine.rho614BendingTensionFace(240.0), 1e-9)
        assertEquals(0.0030 * b * 300.0, engine.tankWallHorizontalMin(300.0, 240.0).area, 1e-6)
    }
}
