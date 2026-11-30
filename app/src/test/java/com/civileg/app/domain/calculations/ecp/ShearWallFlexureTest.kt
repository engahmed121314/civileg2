package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** ECP 203-2025 4-2-1-1: stress 0.67 fcu/1.5 over a = 0.8c, ecu = 0.003, Es = 200000, fy/1.15 (printed pp.4-2 to 4-4). */
class ShearWallFlexureTest {
    private val engine = ECPShearWall()

    @Test
    fun singleTensionLayerHandCalc() {
        // Lw 1000, bw 200, fcu 30, fy 400, As 1000 mm2 at x = 900 from the compression face, Pu = 0.
        // fc = 0.67 x 30 / 1.5 = 13.4; fyd = 400 / 1.15 = 347.826; T = 347 826 N (steel yields: eps_s >> 0.001739)
        // C = 13.4 x 200 x 0.8c = 2144 c = T -> c = 162.23, a = 129.78
        // M about Lw/2 = C (500 - a/2) + T (900 - 500) = 347 826 x 435.11 + 347 826 x 400 = 290.47 kN.m
        val r = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, listOf(Pair(900.0, 1000.0)), 0.0)
        assertNotNull(r)
        assertEquals(162.23, r!!.c, 0.05)
        assertEquals(290.47, r.mn, 0.2)
    }

    @Test
    fun axialAbovePureBlockRangeIsNotAssessed() {
        // a = Lw: C = 13.4 x 200 x 1000 = 2.68e6 N; with no steel Pu = 3e6 N exceeds it -> null (not assessed)
        assertNull(engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, emptyList(), 3.0e6))
    }

    @Test
    fun axialLoadRaisesCapacityBelowBalance() {
        val layers = listOf(Pair(900.0, 1000.0))
        val m0 = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, layers, 0.0)!!.mn
        val m1 = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, layers, 300e3)!!.mn
        assert(m1 > m0)
    }
}
