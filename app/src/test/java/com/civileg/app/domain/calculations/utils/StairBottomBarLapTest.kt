package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bottom bar's lap case: derived from the landing the page carries, decided against the anchorage
 * length, and never decided from a number the page does not have.
 */
class StairBottomBarLapTest {

    @Test
    fun `the overhang is the landing the page carries, less the cover`() {
        assertEquals(1175.0, StairBottomBarLapRule.overhangMm(1200.0, 25.0)!!, 1e-9)
        // No landing on the page: there is no overhang to compare, and none is invented.
        assertNull(StairBottomBarLapRule.overhangMm(null, 25.0))
        assertNull(StairBottomBarLapRule.overhangMm(0.0, 25.0))
        assertNull(StairBottomBarLapRule.overhangMm(-100.0, 25.0))
        // A landing shorter than its cover still cannot give a negative length.
        assertEquals(0.0, StairBottomBarLapRule.overhangMm(20.0, 25.0)!!, 1e-9)
    }

    @Test
    fun `the case follows the overhang against the anchorage length`() {
        assertEquals(StairBottomBarLap.ONE_LEG_ALTERNATING, StairBottomBarLapRule.decide(400.0, 400.0))
        assertEquals(StairBottomBarLap.ONE_LEG_ALTERNATING, StairBottomBarLapRule.decide(1175.0, 400.0))
        assertEquals(StairBottomBarLap.U_TWO_LEGS, StairBottomBarLapRule.decide(399.0, 400.0))
    }

    @Test
    fun `no case is decided from a missing overhang or a missing anchorage`() {
        assertEquals(StairBottomBarLap.NOT_DECIDED, StairBottomBarLapRule.decide(null, 400.0))
        assertEquals(StairBottomBarLap.NOT_DECIDED, StairBottomBarLapRule.decide(500.0, 0.0))
        assertEquals(StairBottomBarLap.NOT_DECIDED, StairBottomBarLapRule.decide(500.0, Double.NaN))
    }

    @Test
    fun `the sheet is told which case was taken, on which numbers`() {
        val one = StairBottomBarLapRule.basis(StairBottomBarLap.ONE_LEG_ALTERNATING, 1175.0, 400.0, 150.0)
        assertTrue(one.first().contains("alternating"))
        assertTrue(one.first().contains("1175"))
        assertTrue(one.first().contains("Ld = 400"))
        assertTrue(one.any { it.contains("leg = 150") })

        val u = StairBottomBarLapRule.basis(StairBottomBarLap.U_TWO_LEGS, 300.0, 400.0, 150.0)
        assertTrue(u.first().contains("U"))
        assertTrue(u.first().contains("falls short"))

        // Not decided: the sheet says so, and says why - it never picks one silently.
        val none = StairBottomBarLapRule.basis(StairBottomBarLap.NOT_DECIDED, null, 400.0, 150.0)
        assertTrue(none.first().contains("neither lap case is decided"))
        assertTrue(none.first().contains("no landing"))
    }
}
