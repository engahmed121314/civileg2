package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * The tank's concrete is the wall ring - the outer envelope minus the void - plus the base slab, and nothing else.
 *
 * The ring used to be billed as perimeter x height x thickness, which counts each of the four corner blocks twice, once
 * in each wall run. On a 4 x 3 m tank with 250 mm walls and 2.5 m high that is 8.75 m3 billed where 8.13 m3 is built.
 * The page models an open-top tank only, so there is no roof slab to add; a solid block of the footprint is not this
 * figure either, and the last assertion here is what keeps anyone from reading it as one.
 */
class TankConcreteTakeoffTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The takeoff by hand: the exact ring and the base slab, from the result's own geometry. */
    private fun handTakeoff(res: CalculatorEngine.TankResult, isCircular: Boolean): Pair<Double, Double> {
        val tw = res.wallThickness / 1000.0
        val tb = res.baseThickness / 1000.0
        val ring: Double
        val base: Double
        if (isCircular) {
            val radius = min(res.length, res.width) / 2.0
            val innerRadius = max(radius - tw, 0.0)
            ring = PI * (radius * radius - innerRadius * innerRadius) * res.height
            base = PI * radius * radius * tb
        } else {
            val innerL = max(res.length - 2 * tw, 0.0)
            val innerB = max(res.width - 2 * tw, 0.0)
            ring = (res.length * res.width - innerL * innerB) * res.height
            base = res.length * res.width * tb
        }
        return ring to base
    }

    /** The form the engine used to bill: the perimeter run, which carries each corner block twice. */
    private fun perimeterRing(res: CalculatorEngine.TankResult, isCircular: Boolean): Double {
        val tw = res.wallThickness / 1000.0
        return if (isCircular) {
            2 * PI * (min(res.length, res.width) / 2.0) * res.height * tw
        } else {
            2 * (res.length + res.width) * res.height * tw
        }
    }

    @Test
    fun `the rectangular tank's concrete counts each corner once`() {
        val res = engine.designTank(
            CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0
        )
        val (ring, base) = handTakeoff(res, isCircular = false)

        assertEquals("the concrete is the wall ring plus the base slab", ring + base, res.concreteVolume, 1e-6)
        assertNotEquals(
            "the four corner blocks are counted once, not once per wall run",
            perimeterRing(res, isCircular = false) + base,
            res.concreteVolume,
            1e-6
        )
        assertTrue(
            "and the tank is not billed as a solid block of its footprint",
            res.concreteVolume < res.length * res.width * res.height
        )
        assertEquals(
            "the concrete row takes the figure over unchanged",
            res.concreteVolume,
            BoqEstimator.tankRows(res, "T1")[0].quantity,
            1e-9
        )
    }

    @Test
    fun `the circular tank's concrete is its ring and its base, not the mean-radius cylinder`() {
        val res = engine.designTank(
            CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0
        )
        val (ring, base) = handTakeoff(res, isCircular = true)

        assertEquals("the concrete is the wall ring plus the base slab", ring + base, res.concreteVolume, 1e-6)
        assertNotEquals(
            "the ring is the envelope minus the void, not the mean radius swept round",
            perimeterRing(res, isCircular = true) + base,
            res.concreteVolume,
            1e-6
        )
        val radius = min(res.length, res.width) / 2.0
        assertTrue(
            "and the tank is not billed as a solid cylinder",
            res.concreteVolume < PI * radius * radius * res.height
        )
    }
}
