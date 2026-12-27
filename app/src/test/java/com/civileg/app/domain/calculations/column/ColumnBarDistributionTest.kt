// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar distribution behind the frames card's two axes. Every expected number is read off the placement rule and the
 * section, not off the object: bars sit at cover + tie + bar/2 from the faces, the four corner bars belong to both faces,
 * and the extra pairs go to the horizontal faces when (x1-x0)/(a+1) >= (y1-y0)/(b+1), otherwise to the vertical faces.
 *
 * Areas are a bar of 16 mm unless a case says otherwise: pi x 16^2 / 4 = 201.0619 mm2, so 4 bars = 804.2477 and
 * 8 bars = 1608.4954.
 */
class ColumnBarDistributionTest {

    private val bar16 = 201.06192982974676

    @Test
    fun `a 300 by 700 section gives the extra pairs to the vertical faces and the minor axis carries the whole area`() {
        val s = ColumnBarDistribution.of(300.0, 700.0, 40.0, 8.0, 16.0, 8)
        assertTrue(s.placed)
        // (244-56)/1 = 188 against (644-56)/1 = 588: the pairs go to the vertical faces, twice.
        assertEquals(0, s.aPrime)
        assertEquals(2, s.bPrime)
        assertEquals(2, s.topBars)
        assertEquals(2, s.bottomBars)
        assertEquals(4, s.leftBars)
        assertEquals(4, s.rightBars)
        assertEquals(56.0, s.aboutX!!.dPrimeMm, 1e-9)
        assertEquals(588.0, s.aboutX!!.leverArmMm, 1e-9)
        assertEquals(188.0, s.aboutY!!.leverArmMm, 1e-9)
        // About x the extreme layers are the two corners only: four bars in total against a total of eight.
        assertEquals(4 * bar16, s.aboutX!!.twoLayerTotalMm2, 1e-6)
        assertEquals(8 * bar16, s.aboutY!!.twoLayerTotalMm2, 1e-6)
        assertEquals(8 * bar16, s.symmetricTotalMm2, 1e-6)
        assertFalse(s.matchesSymmetric)
    }

    @Test
    fun `a 700 by 300 section gives them to the horizontal faces and the rich axis is the other one`() {
        val s = ColumnBarDistribution.of(700.0, 300.0, 40.0, 8.0, 16.0, 8)
        assertEquals(2, s.aPrime)
        assertEquals(0, s.bPrime)
        assertEquals(4, s.topBars)
        assertEquals(4, s.bottomBars)
        assertEquals(2, s.leftBars)
        assertEquals(2, s.rightBars)
        assertEquals(8 * bar16, s.aboutX!!.twoLayerTotalMm2, 1e-6)
        assertEquals(4 * bar16, s.aboutY!!.twoLayerTotalMm2, 1e-6)
        assertEquals(188.0, s.aboutX!!.leverArmMm, 1e-9)
        assertEquals(588.0, s.aboutY!!.leverArmMm, 1e-9)
    }

    @Test
    fun `a square section ends up with one pair on each face pair and neither axis at the total area`() {
        // b = h = 400, eight bars, bar centres 288 mm apart in both directions.
        // Pair 1: 288/1 against 288/1 - not less, so it goes to the horizontal faces, and a becomes 1.
        // Pair 2: 288/2 = 144 against 288/1 = 288 - less, so it goes to the vertical faces and b becomes 1.
        // The second pair is compared against the vertical faces' still-empty denominator, which is why the two axes
        // come out equal here rather than one running away with both pairs.
        val s = ColumnBarDistribution.of(400.0, 400.0, 40.0, 8.0, 16.0, 8)
        assertEquals(1, s.aPrime)
        assertEquals(1, s.bPrime)
        assertEquals(3, s.topBars)
        assertEquals(3, s.bottomBars)
        assertEquals(3, s.leftBars)
        assertEquals(3, s.rightBars)
        assertEquals(6 * bar16, s.aboutX!!.twoLayerTotalMm2, 1e-6)
        assertEquals(6 * bar16, s.aboutY!!.twoLayerTotalMm2, 1e-6)
        assertEquals(288.0, s.aboutX!!.leverArmMm, 1e-9)
        assertEquals(288.0, s.aboutY!!.leverArmMm, 1e-9)
        // Three bars per extreme layer against the four a symmetric split would assume: still not the total.
        assertEquals(8 * bar16, s.symmetricTotalMm2, 1e-6)
        assertFalse(s.matchesSymmetric)
    }

    @Test
    fun `ten bars on a 400 by 500 section split three and four`() {
        val s = ColumnBarDistribution.of(400.0, 500.0, 40.0, 8.0, 16.0, 10)
        assertEquals(1, s.aPrime)
        assertEquals(2, s.bPrime)
        assertEquals(3, s.topBars)
        assertEquals(3, s.bottomBars)
        assertEquals(4, s.leftBars)
        assertEquals(4, s.rightBars)
        assertEquals(6 * bar16, s.aboutX!!.twoLayerTotalMm2, 1e-6)
        assertEquals(8 * bar16, s.aboutY!!.twoLayerTotalMm2, 1e-6)
        assertEquals(388.0, s.aboutX!!.leverArmMm, 1e-9)
        assertEquals(288.0, s.aboutY!!.leverArmMm, 1e-9)
    }

    @Test
    fun `an odd bar count puts the extra bar on the bottom face and the equivalent takes the smaller layer`() {
        val s = ColumnBarDistribution.of(400.0, 500.0, 40.0, 8.0, 16.0, 9)
        assertEquals(3, s.topBars)
        assertEquals(4, s.bottomBars)
        assertEquals(3, s.leftBars)
        assertEquals(3, s.rightBars)
        assertEquals(9 * bar16, s.totalAreaMm2, 1e-6)
        // Top 3 against bottom 4: the two-layer model takes 3 in each layer, so six bars, not seven.
        assertEquals(6 * bar16, s.aboutX!!.twoLayerTotalMm2, 1e-6)
        assertEquals(6 * bar16, s.aboutY!!.twoLayerTotalMm2, 1e-6)
        assertEquals(9 * bar16, s.symmetricTotalMm2, 1e-6)
        assertFalse(s.matchesSymmetric)
    }

    @Test
    fun `the four face counts account for every bar exactly once`() {
        val cases = listOf(
            Triple(300.0, 700.0, 8), Triple(700.0, 300.0, 8), Triple(400.0, 400.0, 8),
            Triple(400.0, 500.0, 10), Triple(400.0, 500.0, 9), Triple(400.0, 500.0, 12)
        )
        for ((w, d, n) in cases) {
            val s = ColumnBarDistribution.of(w, d, 40.0, 8.0, 16.0, n)
            assertTrue("not placed for $w x $d with $n bars: ${s.reason}", s.placed)
            assertEquals("placed bar count for $w x $d with $n bars", n, s.totalBars)
            // Every corner bar sits on two faces, so the four face counts over-count by exactly the four corners.
            assertEquals(
                "face counts for $w x $d with $n bars",
                n,
                s.topBars + s.bottomBars + s.leftBars + s.rightBars - 4
            )
        }
    }

    @Test
    fun `the centroid distance is cover plus tie plus half a bar`() {
        val s = ColumnBarDistribution.of(500.0, 500.0, 40.0, 10.0, 20.0, 8)
        assertEquals(60.0, s.aboutX!!.dPrimeMm, 1e-9)
        assertEquals(60.0, s.aboutY!!.dPrimeMm, 1e-9)
        assertEquals(380.0, s.aboutX!!.leverArmMm, 1e-9)
    }

    @Test
    fun `neither axis is ever given more steel than the section holds`() {
        val cases = listOf(
            Triple(300.0, 700.0, 8), Triple(700.0, 300.0, 8), Triple(400.0, 400.0, 8),
            Triple(400.0, 500.0, 10), Triple(400.0, 500.0, 9), Triple(400.0, 500.0, 12)
        )
        for ((w, d, n) in cases) {
            val s = ColumnBarDistribution.of(w, d, 40.0, 8.0, 16.0, n)
            assertTrue("about x for $w x $d with $n bars", s.aboutX!!.twoLayerTotalMm2 <= s.totalAreaMm2 + 1e-6)
            assertTrue("about y for $w x $d with $n bars", s.aboutY!!.twoLayerTotalMm2 <= s.totalAreaMm2 + 1e-6)
        }
    }

    @Test
    fun `fewer than four bars is refused with the rule that refuses it`() {
        val s = ColumnBarDistribution.of(400.0, 400.0, 40.0, 8.0, 16.0, 3)
        assertFalse(s.placed)
        assertNull(s.aboutX)
        assertNull(s.aboutY)
        assertNotNull(s.reason)
        assertTrue(s.reason!!.contains("at least four corner bars"))
    }

    @Test
    fun `bars that do not fit inside the cover are refused rather than placed`() {
        // inset = 40 + 8 + 12.5 = 60.5 mm on a 100 mm section: the bar centres have nowhere to sit.
        val s = ColumnBarDistribution.of(100.0, 100.0, 40.0, 8.0, 25.0, 8)
        assertFalse(s.placed)
        assertTrue(s.reason!!.contains("do not fit inside"))
        assertNull(s.aboutX)
    }
}
