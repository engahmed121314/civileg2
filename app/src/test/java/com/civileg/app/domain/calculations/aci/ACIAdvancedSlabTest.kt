package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ACIAdvancedSlabTest {

    private lateinit var engine: ACIAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = ACIAdvancedSlab()
    }

    @Test
    fun testSolidSlab_goldenVector() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
        assertTrue(result.flexureResult.providedReinforcement >= result.flexureResult.requiredReinforcement)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeDeadLoad_rejectedByInputGuard() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = -4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test
    fun testFlatPlate_goldenVector() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 6.0,
            panelWidth = 6.0,
            columnSize = 450.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
    }

    /**
     * The ACI deflection numbers are millimetres. The page builds one SlabType for both codes and every span on it
     * is metres, so a 4.0 m solid slab has an allowable of 4000 / 240 = 16.67 mm. Before this test the check
     * divided the metre span by 1000 and computed the allowable as span / 240 from the same metre value: the card
     * printed 0.02 mm allowed and a deflection a factor of 1e12 too small, with a pass on top.
     */
    @Test
    fun deflectionIsInMillimetres() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        val deflection = result.deflectionCheck
        assertTrue(result.deflectionAssessed)
        assertEquals(16.667, deflection.allowableDeflection, 0.01)
        assertTrue(
            "the calculated deflection must be a real millimetre value: ${deflection.calculatedDeflection}",
            deflection.calculatedDeflection > 0.01
        )
        assertEquals(
            deflection.calculatedDeflection / deflection.allowableDeflection,
            deflection.ratio,
            1e-9
        )
        assertTrue(deflection.message.contains("w = D+L = 7.0"))
    }

    /** No load at all is not a zero deflection: the check does not run and the reason names the service load. */
    @Test
    fun noServiceLoadMeansNoDeflectionCheck() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 0.0,
            liveLoad = 0.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertFalse(result.deflectionAssessed)
        assertTrue(result.deflectionCheck.message.contains("service load D+L 0.0"))
        assertTrue(result.warnings.none { it.contains("Deflection limit exceeded") })
    }
}
