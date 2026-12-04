package com.civileg.app.domain.site

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Expected volumes come from an independent Python integration: the mitred offset of the polygon computed by
 * half-plane clipping, integrated over the depth (not from the closed form used in the engine).
 */
class SiteEarthworksTest {

    private fun poly(vararg p: Pair<Double, Double>) = LandModel(LandSource.MAP_IMAGE, p.map { LandPoint(it.first, it.second) })

    private fun total(o: EarthworksOutcome): Double = (o as EarthworksOutcome.Ok).result.totalExcavationBankM3

    @Test fun rectangleMatchesGridEngine() {
        val land = poly(0.0 to 0.0, 8.0 to 0.0, 8.0 to 8.0, 0.0 to 8.0)
        val convex = EarthworksEngine.computeFlatConvex(land, 2.0, 1.0, 0.5, null, null, null)
        val grid = EarthworksEngine.compute(
            FlatGround(2.0),
            EarthworksInput(FootprintRect(4.0, 4.0, 8.0, 8.0), 0.0, 1.0, 0.5, 11.0, null, null, null)
        )
        assertEquals(242.6667, total(convex), 1e-3)
        assertEquals(total(grid), total(convex), 1e-6)
    }

    @Test fun triangleAndPentagon() {
        val tri = poly(0.0 to 0.0, 10.0 to 0.0, 3.0 to 7.0)
        assertEquals(177.7821, total(EarthworksEngine.computeFlatConvex(tri, 2.0, 1.0, 0.5, null, null, null)), 1e-3)
        val pent = poly(0.0 to 0.0, 8.0 to 0.0, 11.0 to 5.0, 4.0 to 9.0, -2.0 to 5.0)
        assertEquals(277.7078, total(EarthworksEngine.computeFlatConvex(pent, 2.0, 1.0, 0.5, null, null, null)), 1e-3)
        assertEquals(433.4129, total(EarthworksEngine.computeFlatConvex(pent, 2.5, 0.6, 1.25, null, null, null)), 1e-3)
    }

    @Test fun concavePolygonIsRefused() {
        val l = poly(0.0 to 0.0, 10.0 to 0.0, 10.0 to 4.0, 4.0 to 4.0, 4.0 to 10.0, 0.0 to 10.0)
        val o = EarthworksEngine.computeFlatConvex(l, 2.0, 0.0, 0.0, null, null, null)
        assertTrue(o is EarthworksOutcome.Failed && o.code == FailCode.POLYGON_NOT_CONVEX)
    }

    @Test fun scaleFromDistanceAndArea() {
        val d = MapScale.fromDistance(PixelPoint(0.0, 0.0), PixelPoint(100.0, 0.0), 50.0)
        assertEquals(0.5, d!!.metersPerPixel, 1e-12)
        val square = listOf(PixelPoint(0.0, 0.0), PixelPoint(100.0, 0.0), PixelPoint(100.0, 100.0), PixelPoint(0.0, 100.0))
        val a = MapScale.fromArea(square, 2500.0)
        assertEquals(0.5, a!!.metersPerPixel, 1e-12)
        assertEquals(2500.0, MapScale.toLand(square, a)!!.areaM2, 1e-6)
        assertNull(MapScale.fromDistance(PixelPoint(1.0, 1.0), PixelPoint(1.0, 1.0), 5.0))
        assertNull(MapScale.fromArea(square, 0.0))
    }

    @Test fun bowtieIsNotSimple() {
        val bow = listOf(PixelPoint(0.0, 0.0), PixelPoint(10.0, 10.0), PixelPoint(10.0, 0.0), PixelPoint(0.0, 10.0))
        assertFalse(MapScale.isSimple(bow))
        assertTrue(MapScale.isSimple(listOf(PixelPoint(0.0, 0.0), PixelPoint(10.0, 0.0), PixelPoint(10.0, 10.0))))
    }
}
