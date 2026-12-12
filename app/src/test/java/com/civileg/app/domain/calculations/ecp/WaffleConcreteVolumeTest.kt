package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle concrete volume is the section the page collects: the topping plus the rib webs' share of the depth.
 *
 * Hand values, from totalThickness, ribDepth, ribWidth, ribSpacing and the two plan dimensions:
 *   350 mm total, 300 mm ribs, 150 mm webs at 600 mm centres, 6.0 x 7.5 m:
 *     topping 350 - 300 = 50 mm; rib fraction 300 x 150 / 600 = 75 mm; equivalent thickness 125 mm
 *     volume = 6.0 x 7.5 x 0.125 = 5.625 m3
 *     the factor this replaces, 0.6 x 350 = 210 mm, printed 6.0 x 7.5 x 0.210 = 9.45 m3 on the same section.
 *   400 mm total, 300 mm ribs, 200 mm webs at 500 mm centres, 6.0 x 6.0 m:
 *     topping 100 mm; rib fraction 300 x 200 / 500 = 120 mm; equivalent 220 mm
 *     volume = 6.0 x 6.0 x 0.220 = 7.92 m3
 */
class WaffleConcreteVolumeTest {
    private val engine = ECPAdvancedSlab()

    private fun supports() = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun volume(
        totalThickness: Double, ribWidth: Double, ribDepth: Double, ribSpacing: Double,
        shortSpan: Double, longSpan: Double
    ) = engine.designSlab(
        SlabType.Waffle(totalThickness, ribWidth, ribDepth, ribSpacing, shortSpan, longSpan, supports()),
        30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun `the volume is topping plus rib web fraction, not a factor on the total depth`() {
        val r = volume(350.0, 150.0, 300.0, 600.0, 6.0, 7.5)
        assertEquals(
            "350 mm total, 300 mm ribs, 150 mm webs at 600 mm centres over 6.0 x 7.5 m: actual ${r.concreteVolume} m3, expected 5.625 (the removed 0.6 factor printed 9.45)",
            5.625, r.concreteVolume, 1e-9
        )
    }

    @Test
    fun `a different section reads its own geometry`() {
        val r = volume(400.0, 200.0, 300.0, 500.0, 6.0, 6.0)
        assertEquals(
            "400 mm total, 300 mm ribs, 200 mm webs at 500 mm centres over 6.0 x 6.0 m: actual ${r.concreteVolume} m3, expected 7.92",
            7.92, r.concreteVolume, 1e-9
        )
    }

    @Test
    fun `a rib as deep as the slab issues no volume and names the input`() {
        val r = volume(300.0, 150.0, 300.0, 600.0, 6.0, 7.5)
        assertEquals(
            "rib depth equal to the total thickness leaves no topping, so no volume is issued: actual ${r.concreteVolume}",
            0.0, r.concreteVolume, 0.0
        )
        assertTrue(
            "the note must name the input that is wrong, got ${r.codeNotes}",
            r.codeNotes.any { it.contains("no topping") && it.contains("300") }
        )
    }

    @Test
    fun `webs wider than their spacing issue no volume and name the input`() {
        val r = volume(350.0, 700.0, 300.0, 600.0, 6.0, 7.5)
        assertEquals(
            "a 700 mm web at 600 mm centres is not a section, so no volume is issued: actual ${r.concreteVolume}",
            0.0, r.concreteVolume, 0.0
        )
        assertTrue(
            "the note must name the input that is wrong, got ${r.codeNotes}",
            r.codeNotes.any { it.contains("wider than the rib spacing") }
        )
    }
}
