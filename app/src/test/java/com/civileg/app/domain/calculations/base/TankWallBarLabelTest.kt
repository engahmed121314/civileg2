package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The two wall bar groups carry two labels, and on a circular tank they are not the same group.
 *
 * The page and the report printed wallReinforcement beside wallHorizontalBar; on a circular tank wallReinforcement is
 * the hoop, so both labels printed the hoop and the vertical bar appeared on no surface except the sheet. These tests
 * pin the shape branch that keeps the two rows distinct.
 */
class TankWallBarLabelTest {

    @Test
    fun `a circular tank's second group is the hoop`() {
        assertEquals(TankWallBarLabel.HOOP, TankWallBarLabel.secondGroup(TankType.CIRCULAR_GROUND))
        assertEquals(TankWallBarLabel.HOOP, TankWallBarLabel.secondGroup(TankType.CIRCULAR_UNDERGROUND))
    }

    @Test
    fun `a rectangular tank's second group is the horizontal bars`() {
        assertEquals(TankWallBarLabel.HORIZONTAL, TankWallBarLabel.secondGroup(TankType.RECTANGULAR_GROUND))
        assertEquals(TankWallBarLabel.HORIZONTAL, TankWallBarLabel.secondGroup(TankType.UNDERGROUND))
    }

    @Test
    fun `the two rows never carry the same label`() {
        TankType.values().forEach { type ->
            assertNotEquals("$type printed one bar set under two labels", TankWallBarLabel.VERTICAL, TankWallBarLabel.secondGroup(type))
        }
    }
}
