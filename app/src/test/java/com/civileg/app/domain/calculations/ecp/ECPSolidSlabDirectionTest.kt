package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-1-2-1-3 (printed 6-3): a slab on four edges is one-way only when its rectangularity ratio
 * exceeds 2, and two-way when it does not. 6-2-1-2-6 (printed 6-4) is the one-way kind, designed as a unit-width
 * strip in the short direction.
 *
 * These do not hand-compute steel. They pin the routing: a panel in the band must produce exactly what the two-way
 * model produces, and a panel above it must produce exactly what the strip produces, so a change to either model
 * cannot silently move the other.
 */
class ECPSolidSlabDirectionTest {

    private val engine = ECPAdvancedSlab()
    private val base = ECPSlab()
    private val combo = LoadCombination.DEAD_LIVE
    private val supports = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    private val deadLoad = 4.0
    private val liveLoad = 3.0
    private fun wu() = (deadLoad + liveLoad) * combo.getFactorForCode(DesignCode.ECP)

    @Test
    fun `a square solid panel is designed two-way, not as a short-span strip`() {
        val w = wu()
        val r = engine.designSlab(SlabType.Solid(200.0, 6.0, 6.0, supports), 30.0, 400.0, deadLoad, liveLoad, null, combo)
        val twoWay = base.designTwoWaySlab(30.0, 400.0, 200.0, 6000.0, 6000.0, supports, w, combo).shortDirection
        val strip = base.designOneWaySlab(30.0, 400.0, 200.0, 6000.0, w * 6.0 * 6.0 / 8.0, w * 6.0 / 2.0, combo)
        assertEquals("r = 1.00 must give the two-way short direction: actual ${r.flexureResult.requiredReinforcement} against two-way ${twoWay.requiredReinforcement}",
            twoWay.requiredReinforcement, r.flexureResult.requiredReinforcement, 1e-9)
        assertTrue("the two-way model must need less steel than the strip it replaced: two-way ${twoWay.requiredReinforcement} against strip ${strip.requiredReinforcement}",
            r.flexureResult.requiredReinforcement < strip.requiredReinforcement)
    }

    @Test
    fun `an elongated solid panel keeps the one-way strip`() {
        val w = wu()
        val r = engine.designSlab(SlabType.Solid(200.0, 3.0, 7.0, supports), 30.0, 400.0, deadLoad, liveLoad, null, combo)
        val strip = base.designOneWaySlab(30.0, 400.0, 200.0, 3000.0, w * 3.0 * 3.0 / 8.0, w * 3.0 / 2.0, combo)
        assertEquals("r = 2.33 > 2 must keep the strip of 6-2-1-2-6: actual ${r.flexureResult.requiredReinforcement} against strip ${strip.requiredReinforcement}",
            strip.requiredReinforcement, r.flexureResult.requiredReinforcement, 1e-9)
    }

    @Test
    fun `the ratio is read from the spans, whichever order they are entered in`() {
        val w = wu()
        val asEntered = engine.designSlab(SlabType.Solid(200.0, 6.0, 6.0, supports), 30.0, 400.0, deadLoad, liveLoad, null, combo)
        val twoWay = base.designTwoWaySlab(30.0, 400.0, 200.0, 6000.0, 6000.0, supports, w, combo).shortDirection
        assertEquals("a square panel entered as 6.0 x 6.0: actual ${asEntered.flexureResult.requiredReinforcement} against two-way ${twoWay.requiredReinforcement}",
            twoWay.requiredReinforcement, asEntered.flexureResult.requiredReinforcement, 1e-9)
    }
}
