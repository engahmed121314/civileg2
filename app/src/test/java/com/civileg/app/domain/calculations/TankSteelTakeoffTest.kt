package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.utils.TankSteelTakeoff
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.floor

/**
 * The circular tank issues no bar schedule, so its BOQ steel row is a take-off of the designed wall bars and nothing
 * else. This pins that the arithmetic follows the result's own geometry and the schedule's own kilogram constant, and
 * that a rectangular tank cannot be put through it.
 */
class TankSteelTakeoffTest {
    private val circular = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)

    @Test
    fun `the circular take-off is the designed wall bars at the schedule's own constant`() {
        val kg = TankSteelTakeoff.circularWallKg(circular)
        val perimeterMm = PI * (circular.length * 1000.0 - 2.0 * circular.coverMm)
        val heightMm = circular.height * 1000.0
        fun barsKg(dia: Double, spacing: Double): Double {
            val perFace = floor(perimeterMm / spacing).toInt() + 1
            return perFace * 2 * (heightMm + 40.0 * dia) / 1000.0 * (dia * dia / 162.0)
        }
        val expected = barsKg(circular.wallReinforcement.barDiameter, circular.wallReinforcement.spacing) +
            barsKg(circular.wallReinforcement.tiesDiameter, circular.wallReinforcement.tiesSpacing)
        assertTrue("take-off is not positive", kg > 0.0)
        assertTrue("take-off $kg is not the designed wall bars ($expected)", Math.abs(kg - expected) < 0.5)
    }

    @Test
    fun `the take-off refuses a rectangular tank rather than counting the wrong bars`() {
        val rect = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        var refused = false
        try {
            TankSteelTakeoff.circularWallKg(rect)
        } catch (e: IllegalArgumentException) {
            refused = true
        }
        assertTrue("a rectangular tank was taken off as circular", refused)
    }
}
