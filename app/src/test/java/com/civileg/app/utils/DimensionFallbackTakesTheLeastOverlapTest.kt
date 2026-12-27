// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When no candidate position is clear, the dimension string goes to the one that overlaps least - not to the first
 * candidate, which is what the fallback used to return.
 *
 * `writeDimension` tries sixteen positions: the drafting anchor, the same anchor lifted 0.6 x t, four positions along
 * the span, and twelve further pushes. If none cleared it returned `midAnchor to 0.0` - the first candidate, chosen
 * after it had just been found to collide. That is a deliberate placement into a known overlap, and on a sheet with
 * nine overlapping pairs it is the likeliest place several of them come from. Sixteen candidates is not many on a
 * sheet as dense as that.
 *
 * The fixture makes every candidate collide, so the fallback is the only thing under test: four wide strings stacked
 * above the dimension line, 300 apart and 212.5 tall, covering x -900..1580 - the whole band every candidate can
 * reach. The least-overlap answer is then compared against the box the old fallback would have returned.
 */
class DimensionFallbackTakesTheLeastOverlapTest {

    private fun draw(block: DxfExporter.() -> Unit): String =
        DxfExporter().renderToString(DxfDrawable { ex -> ex.block() })

    private fun boxes(dxf: String): List<Pair<String, DoubleArray>> {
        val lines = dxf.split("\n")
        val out = ArrayList<Pair<String, DoubleArray>>()
        var entity = ""; var x = 0.0; var y = 0.0; var h = 0.0; var text = ""; var rotation = 0.0
        fun flush() {
            if (entity == "TEXT" && h > 0.0 && text.isNotEmpty()) {
                val box = if (kotlin.math.abs(rotation - 90.0) < 1.0)
                    doubleArrayOf(x - h, y, x, y + text.length * h * 0.62)
                else doubleArrayOf(x, y, x + text.length * h * 0.62, y + h)
                out.add(text to box)
            }
            text = ""; rotation = 0.0
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim(); i += 2
            when (code) {
                "0" -> { flush(); entity = v }
                "10" -> x = v.toDoubleOrNull() ?: x
                "20" -> y = v.toDoubleOrNull() ?: y
                "40" -> h = v.toDoubleOrNull() ?: h
                "50" -> rotation = v.toDoubleOrNull() ?: rotation
                "1" -> text = v
            }
        }
        flush()
        return out
    }

    private fun shared(a: DoubleArray, b: DoubleArray): Double {
        val ix = minOf(a[2], b[2]) - maxOf(a[0], b[0])
        val iy = minOf(a[3], b[3]) - maxOf(a[1], b[1])
        return if (ix > 0.0 && iy > 0.0) ix * iy else 0.0
    }

    @Test
    fun `a string with no clear position lands on the least overlap, not on the first candidate`() {
        val band = listOf(1100.0, 1400.0, 1700.0, 2000.0)
        val filler = "X".repeat(20)
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            for (y in band) addText(-900.0, y, filler, 212.5, "DIMENSIONS")
            addDimensionH(0.0, 600.0, 1000.0, "1896.3")
            flushDimensionText(212.5, 100)
        }
        val s = boxes(dxf)
        val placed = s.filter { it.first == filler }.map { it.second }
        assertTrue("the four band strings are all written: $placed", placed.size == 4)
        val actual = s.first { it.first == "1896.3" }.second

        // The old fallback, to the digit: the mid anchor, no push. mid = 300, midAnchor = mid - 6 x t x 0.3 at t 212.5.
        val t = 212.5
        val oldFallback = doubleArrayOf(
            300.0 - 6 * t * 0.3, 1000.0 + 0.5 * t, 300.0 - 6 * t * 0.3 + 6 * t * 0.62, 1000.0 + 0.5 * t + t
        )
        val oldShare = placed.sumOf { shared(oldFallback, it) }
        val newShare = placed.sumOf { shared(actual, it) }

        assertTrue(
            "the string must overlap less than the old fallback did: ${actual.toList()} shares $newShare, " +
                "the fallback ${oldFallback.toList()} shares $oldShare",
            newShare < oldShare - 1e-6
        )
        assertTrue(
            "and it must not be sitting on the fallback position it was moved off: ${actual.toList()}",
            actual[1] != oldFallback[1] || actual[0] != oldFallback[0]
        )
    }

    @Test
    fun `a string with a clear position still takes the drafting position`() {
        val dxf = draw {
            addLine2D(0.0, 0.0, 3000.0, 0.0, "DIMENSIONS")
            addDimensionH(0.0, 600.0, 1000.0, "1896.3")
            flushDimensionText(212.5, 100)
        }
        val s = boxes(dxf)
        val actual = s.first { it.first == "1896.3" }.second
        assertTrue(
            "an unblocked string keeps the drafting position, one gap above its line: ${actual.toList()}",
            kotlin.math.abs(actual[1] - (1000.0 + 0.5 * 212.5)) < 1e-6
        )
    }
}
