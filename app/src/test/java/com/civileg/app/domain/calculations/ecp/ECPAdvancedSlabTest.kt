package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ECPAdvancedSlabTest {

    private lateinit var engine: ECPAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = ECPAdvancedSlab()
    }

    @Test
    fun testSolidSlab_goldenVector() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 25.0,
            fy = 400.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
        assertTrue(result.flexureResult.providedReinforcement >= result.flexureResult.requiredReinforcement)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeFcu_rejectedByInputGuard() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        engine.designSlab(
            slabType = slabType,
            fcu = -25.0,
            fy = 400.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test
    fun testFlatSlab_goldenVector() {
        val slabType = SlabType.FlatSlab(
            thickness = 220.0,
            dropPanelThickness = 80.0,
            dropPanelSize = 2000.0,
            panelLength = 6.0,
            panelWidth = 6.0,
            columnSize = 400.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 5.0,
            liveLoad = 4.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
    }

    /**
     * The deflection numbers on this page are millimetres. Every span the page builds is in metres, so a 5.196 m
     * waffle over 350 mm has an allowable of 5196 / 250 = 20.78 mm. Before this test the engine divided the metre
     * span by 1000 as if it were millimetres: the same slab printed 0.02 mm allowed and 0.00 mm calculated - both a
     * thousandth of their value - and the card put a pass verdict on top of them.
     */
    @Test
    fun waffleDeflectionIsInMillimetres() {
        val slabType = SlabType.Waffle(
            totalThickness = 350.0,
            ribWidth = 120.0,
            ribDepth = 250.0,
            ribSpacing = 600.0,
            shortSpan = 5.196,
            longSpan = 5.196,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 6.0,
            liveLoad = 5.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        val deflection = result.deflectionCheck
        assertEquals(20.784, deflection.allowableDeflection, 0.01)
        assertTrue(
            "the calculated deflection must be a real millimetre value, not a thousandth of one: ${deflection.calculatedDeflection}",
            deflection.calculatedDeflection > 1.0
        )
        assertEquals(
            deflection.calculatedDeflection / deflection.allowableDeflection,
            deflection.ratio,
            1e-9
        )
    }

    /**
     * A span of zero is refused instead of divided. The result says the check did not run and names the two inputs
     * that produced that, and no "limit exceeded" warning is raised for a limit nothing was compared against.
     */
    @Test
    fun zeroSpanIsRefusedInsteadOfDivided() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 0.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 25.0,
            fy = 400.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertFalse(result.deflectionAssessed)
        assertTrue(result.deflectionCheck.message.contains("the span is 0.0 m"))
        assertTrue(
            "a check that did not run cannot report a limit exceeded: ${result.warnings}",
            result.warnings.none { it.contains("Deflection limit exceeded") }
        )
    }

    private fun waffleSlab() = SlabType.Waffle(
        totalThickness = 350.0,
        ribWidth = 120.0,
        ribDepth = 250.0,
        ribSpacing = 600.0,
        shortSpan = 5.196,
        longSpan = 5.196,
        supportConditions = supportConditions
    )

    /**
     * The deflection follows the load the engineer entered. Before this test the check carried a hard-coded
     * 5.0 kN/m2 and a hard-coded reinforcement ratio, so the number on the card was the same whatever the page said.
     */
    @Test
    fun deflectionFollowsTheEnteredServiceLoad() {
        val at5 = engine.designSlab(
            slabType = waffleSlab(), fcu = 30.0, fy = 400.0, deadLoad = 6.0, liveLoad = 5.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )
        val at10 = engine.designSlab(
            slabType = waffleSlab(), fcu = 30.0, fy = 400.0, deadLoad = 6.0, liveLoad = 10.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue(at5.deflectionAssessed && at10.deflectionAssessed)
        // The service load is D + L: 11.0 kN/m2 against 16.0 kN/m2, so the deflection must rise with it. Not an
        // exact 16/11, because rho follows the load through the As the flexure result chooses and Icr moves with it
        // wherever the 0.5 Ig floor does not govern. What must hold is that the number responds to the load.
        assertTrue(at5.deflectionCheck.message.contains("w = D+L = 11.0"))
        assertTrue(
            "the deflection did not follow the entered load: D+L 11 -> ${at5.deflectionCheck.calculatedDeflection} mm, " +
                "D+L 16 -> ${at10.deflectionCheck.calculatedDeflection} mm",
            at10.deflectionCheck.calculatedDeflection > at5.deflectionCheck.calculatedDeflection * 1.4
        )
    }

    /**
     * A live load of zero still deflects under the dead load: the check runs on D + L, so zero live is not a zero
     * deflection and not a reason to skip the check.
     */
    @Test
    fun zeroLiveLoadStillDeflectsUnderDeadLoad() {
        val result = engine.designSlab(
            slabType = waffleSlab(), fcu = 30.0, fy = 400.0, deadLoad = 6.0, liveLoad = 0.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue(result.deflectionAssessed)
        assertTrue(result.deflectionCheck.message.contains("w = D+L = 6.0"))
        assertTrue(result.deflectionCheck.calculatedDeflection > 0.0)
    }

    /**
     * No load at all is not a deflection of zero: the check does not run, and the reason names the service load
     * with the other three inputs. Nothing falls back to a default.
     */
    @Test
    fun noServiceLoadMeansNoDeflectionCheck() {
        val result = engine.designSlab(
            slabType = waffleSlab(), fcu = 30.0, fy = 400.0, deadLoad = 0.0, liveLoad = 0.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )

        assertFalse(result.deflectionAssessed)
        assertTrue(result.deflectionCheck.message.contains("service load D+L 0.0"))
        assertTrue(result.warnings.none { it.contains("Deflection limit exceeded") })
    }
}
