package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallQuantities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall's concrete volume, and the per-metre figure it comes from.
 *
 * The engine designs a one-metre strip, so the volume the page holds is cubic metres per metre run. The page printed that
 * number as "Concrete Volume" with no qualifier, which under-states the wall by its own length - ten times on the
 * page's default 10 m wall. The page now prints two rows: the per-metre figure with m3/m beside it, and the wall's own
 * volume from the length the engineer entered.
 */
class RetainingWallConcreteVolumeTest {

    private val heightM = 4.0
    private val wallLengthM = 10.0
    private val geometry = RetainingWallDerivedGeometry.forHeight(heightM)

    private fun perMetre() = RetainingWallQuantities.concreteVolumePerMetreM3(
        geometry.baseWidthM, geometry.baseThicknessM,
        geometry.stemBaseThicknessM, geometry.stemTopThicknessM, heightM
    )

    @Test
    fun thePerMetreFigureIsTheOneMetreStrip() {
        // The base slab plus the stem's trapezoid, in metres: the sum the page has always computed, and the number it
        // printed as the wall's volume.
        val expected = geometry.baseWidthM * geometry.baseThicknessM +
            (geometry.stemBaseThicknessM + geometry.stemTopThicknessM) / 2.0 * heightM
        assertEquals(expected, perMetre(), 1e-12)
        // It is not the wall's: a 10 m wall holds ten of them, which is the defect the two rows now separate.
        assertTrue(
            "the per-metre figure must not be read as the wall's (${perMetre()} vs " +
                "${RetainingWallQuantities.wallConcreteVolumeM3(perMetre(), wallLengthM)} m3)",
            RetainingWallQuantities.wallConcreteVolumeM3(perMetre(), wallLengthM) > perMetre() * 9.9
        )
    }

    @Test
    fun theWallsVolumeIsThePerMetreFigureTimesTheLength() {
        val per = perMetre()
        assertEquals("a 1 m wall is its own strip", per, RetainingWallQuantities.wallConcreteVolumeM3(per, 1.0), 1e-12)
        assertEquals("a 10 m wall is ten strips", 10.0 * per, RetainingWallQuantities.wallConcreteVolumeM3(per, wallLengthM), 1e-9)
        assertEquals(
            "the length scales it exactly once",
            3.0 * RetainingWallQuantities.wallConcreteVolumeM3(per, wallLengthM),
            RetainingWallQuantities.wallConcreteVolumeM3(per, 3.0 * wallLengthM), 1e-9
        )
    }
}
