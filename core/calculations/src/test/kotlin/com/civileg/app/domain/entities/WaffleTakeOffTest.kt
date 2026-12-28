package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A waffle slab's concrete is its own geometry: the topping over the plan, the ribs below it in both directions, less
 * the crossings the two directions count twice.
 *
 * The numbers here are hand values, worked from the entered dimensions rather than from the code, so the test says what
 * the member contains and not what the function happens to return. The last case pins the reason the row exists: the
 * two factors this replaces printed 5.4 m3 (ECP, 0.6 of the depth) and 4.95 m3 (ACI, 0.55) for the same 6.0 x 5.0 m
 * panel, and neither is the member.
 */
class WaffleTakeOffTest {

    private fun waffle(
        shortSpan: Double = 6.0,
        longSpan: Double = 5.0,
        spacing: Double = 600.0,
        ribWidth: Double = 150.0,
        totalThickness: Double = 300.0,
        ribDepth: Double = 250.0
    ) = SlabType.Waffle(
        totalThickness = totalThickness,
        ribWidth = ribWidth,
        ribDepth = ribDepth,
        ribSpacing = spacing,
        shortSpan = shortSpan,
        longSpan = longSpan,
        supportConditions = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
    )

    @Test
    fun `the volume is the topping plus both rib families less their crossings`() {
        // 6.0 x 5.0 m, ribs at 600, 150 wide, 250 deep under a 50 topping.
        // topping 50 x 6.0 x 5.0 / 1000 = 1.500
        // ribs along the short span: floor(5000/600) + 1 = 9, 9 x 6.0 x 0.15 x 0.25 = 2.025
        // ribs along the long span:  floor(6000/600) + 1 = 11, 11 x 5.0 x 0.15 x 0.25 = 2.0625
        // crossings counted twice:   9 x 11 x 0.15 x 0.15 x 0.25 = 0.556875
        assertEquals(5.030625, SlabTakeOff.waffleVolumeM3(waffle()), 1e-9)
    }

    @Test
    fun `a closer spacing adds a rib in each direction and moves the volume by the geometry`() {
        // ribs at 500: 11 across the long span and 13 across the short one.
        // 1.5 + 11 x 6.0 x 0.0375 + 13 x 5.0 x 0.0375 - 11 x 13 x 0.005625 = 5.608125
        assertEquals(5.608125, SlabTakeOff.waffleVolumeM3(waffle(spacing = 500.0)), 1e-9)
    }

    @Test
    fun `a plan that is not a whole number of spacings carries the truncated count`() {
        // 6.0 x 5.3 m at 600: 9 ribs one way, 11 the other.
        // 50 x 6.0 x 5.3 / 1000 = 1.59; 9 x 6.0 x 0.0375 = 2.025; 11 x 5.3 x 0.0375 = 2.184375;
        // crossings 9 x 11 x 0.005625 = 0.556875; total 5.2425
        assertEquals(5.2425, SlabTakeOff.waffleVolumeM3(waffle(longSpan = 5.3)), 1e-9)
    }

    @Test
    fun `no rib geometry gives zero rather than a plausible number`() {
        assertEquals(0.0, SlabTakeOff.waffleVolumeM3(waffle(spacing = 0.0)), 0.0)
        assertEquals(0.0, SlabTakeOff.waffleVolumeM3(waffle(ribDepth = 0.0)), 0.0)
        assertEquals(0.0, SlabTakeOff.waffleVolumeM3(waffle(shortSpan = 0.0)), 0.0)
    }

    @Test
    fun `the two factors this replaces are not the member and no longer stand in for it`() {
        val area = 6.0 * 5.0
        val ecpFactor = area * (300.0 * 0.6) / 1000.0
        val aciFactor = area * (300.0 * 0.55) / 1000.0
        val volume = SlabTakeOff.waffleVolumeM3(waffle())
        assertEquals("the ECP factor printed this for the same panel", 5.4, ecpFactor, 1e-9)
        assertEquals("the ACI factor printed this for the same panel", 4.95, aciFactor, 1e-9)
        assertNotEquals("the member is neither of the two factors", ecpFactor, volume, 1e-6)
        assertNotEquals("the member is neither of the two factors", aciFactor, volume, 1e-6)
        assertTrue("and it lies between them for this panel", volume > aciFactor && volume < ecpFactor)
    }

    /**
     * The rib layout is one arithmetic with two readers: the quantity and the plan. The plan used to round its pan
     * count while the take-off truncated, so a span that was not a whole number of spacings drew one pan more than the
     * concrete contained. 5.3 m at 600 mm is that case: 8.83 rounds to 9 pans and truncates to 8.
     */
    @Test
    fun `the rib and pan counts are the layout the quantity and the plan read`() {
        assertEquals("a whole number of spacings carries a rib on each edge", 11, SlabTakeOff.ribCount(6.0, 600.0))
        assertEquals(10, SlabTakeOff.panCount(6.0, 600.0))
        assertEquals("and truncates when the span is not a whole number", 9, SlabTakeOff.ribCount(5.3, 600.0))
        assertEquals(8, SlabTakeOff.panCount(5.3, 600.0))
        val planRound = Math.round(5.3 * 1000.0 / 600.0).toInt()
        assertEquals("the plan's old round showed this many pans", 9, planRound)
        assertNotEquals("and the one layout does not", planRound, SlabTakeOff.panCount(5.3, 600.0))
        assertEquals("no span, no pans", 0, SlabTakeOff.panCount(0.0, 600.0))
        assertEquals("no spacing, no ribs", 0, SlabTakeOff.ribCount(6.0, 0.0))
    }
}
