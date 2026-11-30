package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun compressionBarDisplacesConcreteHandCalc() {
        // Closed form (not the solver): one 1000 mm2 bar at x = 100 inside the block, Pu = 2.0e6 N, Lw 1000, bw 200.
        // Bar yields in compression (eps = 0.003 x (c - 100)/c = 0.00261 > 0.001739), net steel force = (347.826 - 13.4) x 1000
        // = 334 426 N (the 13.4 MPa of displaced concrete is deducted). 2144 c + 334 426 = 2.0e6 -> c = 776.85, a = 621.48.
        // M = 13.4 x 200 x a x (500 - a/2) + 334 426 x (500 - 100) = 448.99 kN.m
        // Without the deduction c would be 770.60, so this distinguishes it.
        val r = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, listOf(Pair(100.0, 1000.0)), 2.0e6)!!
        assertEquals(776.85, r.c, 0.1)
        assertEquals(448.99, r.mn, 0.2)
    }

    @Test
    fun axialEquilibriumResidualIsSmall() {
        val layers = listOf(Pair(100.0, 800.0), Pair(500.0, 1200.0), Pair(900.0, 800.0))
        for (pu in listOf(0.0, 1.0e5, 5.0e5, 1.5e6, 3.0e6)) {
            val r = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, layers, pu)!!
            val p = engine.sectionForces(1000.0, 200.0, 30.0, 400.0, layers, r.c).first
            assertEquals("residual at Pu=$pu", pu, p, 1.0)
        }
    }

    @Test
    fun forceRangeBounds() {
        val layers = listOf(Pair(100.0, 800.0), Pair(900.0, 800.0))
        val pMaxN = engine.sectionForces(1000.0, 200.0, 30.0, 400.0, layers, 1000.0 / 0.8).first
        assertNull(engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, layers, pMaxN + 1.0))
        val top = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, layers, pMaxN - 1.0)!!
        assertEquals(1250.0, top.c, 1.0)
        val zero = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, emptyList(), 0.0)!!
        assertTrue(zero.mn >= 0.0)
    }

    @Test
    fun reversedMomentDirectionGivesSameCapacityForSymmetricSection() {
        val a = listOf(Pair(100.0, 800.0), Pair(900.0, 800.0))
        val mirrored = a.map { Pair(1000.0 - it.first, it.second) }
        val m1 = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, a, 4.0e5)!!.mn
        val m2 = engine.solveFlexure(1000.0, 200.0, 30.0, 400.0, mirrored, 4.0e5)!!.mn
        assertEquals(m1, m2, 1e-6)
    }

    @Test
    fun engineLayersAreSymmetric() {
        val input = ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0)
        val xs = engine.layersFor(input, 500.0).map { it.first }.sorted()
        for (i in xs.indices) assertEquals(4000.0 - xs[xs.size - 1 - i], xs[i], 1e-6)
    }

    @Test
    fun endZoneBarsDoNotDoubleCountDistributedBars() {
        val input = ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0)
        // 10 mm @ 200 -> 20 positions per curtain at x = 25 + i x 3950/19 (see ShearWallLayoutTest); two curtains = 157.08 mm2
        val all = engine.layersFor(input, 0.0)
        assertEquals(20, all.size)
        val withZones = engine.layersFor(input, 500.0)
        // positions inside [500, 3500]: i = 3..16 -> 14; plus two end-zone layers
        assertEquals(16, withZones.size)
        assertTrue(withZones.filter { it.second < 1000.0 }.all { it.first >= 500.0 && it.first <= 3500.0 })
        val be = engine.designBoundaryElements(input).second!!.providedArea
        assertEquals(14 * 2 * Math.PI * 100.0 / 4.0 + 2 * be, withZones.sumOf { it.second }, 1e-6)
        // concentrated steel acts at the middle of the entered end zone (documented assumption)
        assertTrue(withZones.any { it.first == 250.0 && it.second == be })
        assertTrue(withZones.any { it.first == 3750.0 && it.second == be })
    }

    @Test
    fun ductileFlexureNotAssessedWithoutEndZoneLength() {
        val base = ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0)
        val none = engine.designWall(base.copy(endZoneLength = 0.0))
        assertTrue(none.unassessed.any { it.startsWith("Flexure") })
        assertTrue(none.safetyChecks.none { it.name.startsWith("Flexure") })
        assertTrue(none.neutralAxisDepth.isNaN())
        val tooLong = engine.designWall(base.copy(endZoneLength = 2500.0))
        assertTrue(tooLong.unassessed.any { it.startsWith("Flexure") })
        val ok = engine.designWall(base.copy(endZoneLength = 600.0))
        assertTrue(ok.unassessed.none { it.startsWith("Flexure") })
        assertTrue(ok.safetyChecks.any { it.name.startsWith("Flexure") })
    }

    @Test
    fun ordinaryFlexureNeedsNoEndZone() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0))
        assertTrue(r.safetyChecks.any { it.name.startsWith("Flexure") })
    }
}
