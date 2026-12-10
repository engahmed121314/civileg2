package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankCoverInputs
import com.civileg.app.domain.calculations.base.TankEnvironment
import com.civileg.app.domain.calculations.base.TankExposureClass
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The two cover tables and the rule that joins them. Every number here is read off the print, not derived:
 * Table 4-13 gives a wall minimum by exposure class at fcu <= 25 and fcu > 25, Table 2-21 gives a durability cover by
 * environmental condition on the normal-concrete column. The print requires both and does not rank them; the engine
 * taking the greater of the two is the app's rule.
 */
class ECPTankCoverTest {

    private val engine = ECPTank()

    @Test
    fun table413_wallColumn_byExposureClass() {
        // 20/20, 25/20, 30/25, 40/35 for classes one to four, the first value at fcu <= 25.
        assertEquals(20.0, engine.table413WallCover(TankExposureClass.ONE, 20.0), 1e-9)
        assertEquals(20.0, engine.table413WallCover(TankExposureClass.ONE, 30.0), 1e-9)
        assertEquals(25.0, engine.table413WallCover(TankExposureClass.TWO, 20.0), 1e-9)
        assertEquals(20.0, engine.table413WallCover(TankExposureClass.TWO, 30.0), 1e-9)
        assertEquals(30.0, engine.table413WallCover(TankExposureClass.THREE, 20.0), 1e-9)
        assertEquals(25.0, engine.table413WallCover(TankExposureClass.THREE, 30.0), 1e-9)
        assertEquals(40.0, engine.table413WallCover(TankExposureClass.FOUR, 20.0), 1e-9)
        assertEquals(35.0, engine.table413WallCover(TankExposureClass.FOUR, 30.0), 1e-9)
    }

    @Test
    fun table221_byEnvironmentalCondition_normalConcreteColumn() {
        assertEquals(20.0, engine.table221Cover(TankEnvironment.SEVERE_DRY), 1e-9)
        assertEquals(25.0, engine.table221Cover(TankEnvironment.DRY_OR_PERMANENTLY_WET), 1e-9)
        assertEquals(35.0, engine.table221Cover(TankEnvironment.NEAR_CONTINUOUS_WETTING), 1e-9)
        assertEquals(35.0, engine.table221Cover(TankEnvironment.MODERATE_HUMIDITY), 1e-9)
        assertEquals(40.0, engine.table221Cover(TankEnvironment.WETTING_DRYING_CYCLES), 1e-9)
    }

    @Test
    fun cover_isTheGreaterOfTheTwoTables_andSaysWhichGoverned() {
        // A water tank: class 3 of Table 4-11 gives 25 mm at fcu 30, the near-continuous wetting row of Table 2-21 gives
        // 35 mm, so the durability row governs and the selection says so.
        val tank = engine.coverSelection(30.0, TankCoverInputs(TankExposureClass.THREE, TankEnvironment.NEAR_CONTINUOUS_WETTING))
        assertEquals(25.0, tank.table413Mm, 1e-9)
        assertEquals(35.0, tank.table221Mm, 1e-9)
        assertEquals(35.0, tank.mm, 1e-9)
        assertEquals("Table 2-21", tank.governingTable)

        // A protected tank surface in a moderate climate: Table 4-13 gives 20, Table 2-21 gives 35, Table 2-21 governs.
        val protectedTank = engine.coverSelection(30.0, TankCoverInputs(TankExposureClass.ONE, TankEnvironment.MODERATE_HUMIDITY))
        assertEquals(35.0, protectedTank.mm, 1e-9)
        assertEquals("Table 2-21", protectedTank.governingTable)

        // Class 4 at a low grade: both tables print 40, so neither governs alone and the selection says both.
        val seaWater = engine.coverSelection(20.0, TankCoverInputs(TankExposureClass.FOUR, TankEnvironment.WETTING_DRYING_CYCLES))
        assertEquals(40.0, seaWater.mm, 1e-9)
        assertEquals("Tables 4-13 and 2-21 (equal)", seaWater.governingTable)

        // Class 4 at fcu 30: Table 4-13 gives 35 and Table 2-21 gives 40, so the durability row still governs.
        val seaWaterHigh = engine.coverSelection(30.0, TankCoverInputs(TankExposureClass.FOUR, TankEnvironment.WETTING_DRYING_CYCLES))
        assertEquals(40.0, seaWaterHigh.mm, 1e-9)
        assertEquals("Table 2-21", seaWaterHigh.governingTable)
    }

    @Test
    fun aBlankClassStopsTheDesign_insteadOfDefaultingTo35() {
        try {
            engine.calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND, null)
            fail("a tank with no cover conditions must not design")
        } catch (e: IllegalArgumentException) {
            val msg = e.message.orEmpty()
            assertTrue("the refusal names the exposure class: $msg", msg.contains("Table 4-11"))
            assertTrue("the refusal names the environmental condition: $msg", msg.contains("Table 2-21"))
        }
    }

    @Test
    fun theDesignedCoverReachesTheResultAndTheRows() {
        val r = engine.calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND,
            TankCoverInputs(TankExposureClass.THREE, TankEnvironment.NEAR_CONTINUOUS_WETTING)
        )
        assertEquals(35.0, r.coverMm, 1e-9)
        val coverRow = r.safetyChecks.first { it.name == "Concrete Cover" }
        assertTrue("the row names the governing table: ${coverRow.description}", coverRow.description.contains("Table 2-21"))
        assertTrue("the row names the class value: ${coverRow.description}", coverRow.description.contains("25"))
        assertTrue("a bar-diameter footnote row exists", r.safetyChecks.any { it.name == "Cover vs Largest Bar" })
    }
}
