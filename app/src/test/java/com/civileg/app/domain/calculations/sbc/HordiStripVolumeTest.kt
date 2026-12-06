package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One-way hordi strip, SBC 304-CR-2018: the sheet prints a formwork area and a concrete volume for a 1 m wide strip.
 *
 * The strip here is 6 m clear span, 300 mm total depth. Formwork is the soffit of a 1 m wide strip: 6.0 m2.
 * Concrete is that same strip: a 150 x 200 rib at 600 c/c (50000 mm2/m) plus a 100 mm topping (100000 mm2/m)
 * is 0.15 m2 of section, so 6 m x 0.15 = 0.90 m3 per metre of width. The line used to carry an extra factor of
 * 1000 (span * 1000.0 * A / 1e9) and printed 900 m3 for this strip, which is why the bound below is the full
 * depth of the strip times its soffit area: nothing legitimate can exceed it.
 */
class HordiStripVolumeTest {
    private val engine = SBCAdvancedSlab()

    private fun run() = engine.designOneWayHordiSlab(
        fcu = 25.0, fy = 420.0, totalThickness = 300.0, ribWidth = 150.0, ribSpacing = 600.0,
        blockWidth = 400.0, blockHeight = 200.0, span = 6000.0,
        supportConditions = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        ),
        totalLoad = 10.0
    )

    @Test
    fun stripVolumeAndFormworkArePerMetreOfWidth() {
        val r = run()
        println("HORDI STRIP 6 m: formworkArea = ${r.formworkArea} m2, concreteVolume = ${r.concreteVolume} m3")
        // Soffit of a 1 m wide, 6 m strip.
        assertEquals(6.0, r.formworkArea, 1e-6)
        // Volume per metre of width cannot exceed soffit area x full depth, 6.0 x 0.300 = 1.80 m3.
        assertTrue("concrete volume per metre of width must be a strip volume, not 1000x it: ${r.concreteVolume} m3", r.concreteVolume > 0.05)
        assertTrue("concrete volume per metre of width must be a strip volume, not 1000x it: ${r.concreteVolume} m3", r.concreteVolume < 1.80)
    }
}
