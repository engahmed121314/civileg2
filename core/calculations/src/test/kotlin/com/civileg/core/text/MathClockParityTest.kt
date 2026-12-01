package com.civileg.core.text

import com.civileg.core.time.Clock
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import com.civileg.core.text.Math as M

class MathClockParityTest {
    private val specials = listOf(0.0, -0.0, 0.5, -0.5, 1.5, -1.5, 2.5, -2.5, 0.49999999999999994, -0.49999999999999994, 4.5e15, -4.5e15, 1e19, -1e19, 1e300,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.05 * 10, 1.005 * 100, 2.675 * 100, 99.995 * 100)

    @Test fun roundMatchesJava() {
        for (v in specials) assertEquals("v=$v", java.lang.Math.round(v), M.round(v))
        val r = Random(3)
        repeat(300_000) {
            val v = when (it % 3) { 0 -> (r.nextInt(-2_000_000, 2_000_000)) / 2.0; 1 -> (r.nextDouble() - 0.5) * 1e6; else -> r.nextInt(-100000, 100000) / 10.0 + 0.05 }
            assertEquals("v=$v", java.lang.Math.round(v), M.round(v))
        }
    }

    @Test fun trigAndRest() {
        val r = Random(5)
        repeat(100_000) {
            val v = (r.nextDouble() - 0.5) * 1000
            assertEquals(java.lang.Math.toRadians(v), M.toRadians(v), 1e-15 * (1 + kotlin.math.abs(v)))
            assertEquals(java.lang.Math.toDegrees(v), M.toDegrees(v), 1e-12 * (1 + kotlin.math.abs(v)))
            assertEquals(java.lang.Math.floor(v), M.floor(v), 0.0)
            assertEquals(java.lang.Math.ceil(v), M.ceil(v), 0.0)
        }
    }

    @Test fun utcDate() {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val r = Random(9)
        for (t in listOf(0L, -1L, 951782400000L, 1709164800000L, 4102444800000L, -2208988800000L)) assertEquals(f.format(java.util.Date(t)), Clock.utcDate(t))
        repeat(20_000) { val t = r.nextLong(-5_000_000_000_000L, 8_000_000_000_000L); assertEquals(f.format(java.util.Date(t)), Clock.utcDate(t)) }
    }
}
