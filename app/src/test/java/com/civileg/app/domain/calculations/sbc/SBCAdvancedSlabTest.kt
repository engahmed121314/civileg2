package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SBCAdvancedSlabTest {

    private lateinit var engine: SBCAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = SBCAdvancedSlab()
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
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isCorrosiveEnvironment = false,
            hotClimateDeflectionFactor = 1.15
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
        assertTrue(result.flexureResult.providedReinforcement >= result.flexureResult.requiredReinforcement)
    }

    @Test
    fun testHordiSlab_goldenVector() {
        val slabType = SlabType.Hordi(
            totalThickness = 270.0,
            ribWidth = 150.0,
            ribSpacing = 550.0,
            blockWidth = 400.0,
            blockHeight = 200.0,
            span = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 2.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isCorrosiveEnvironment = false,
            hotClimateDeflectionFactor = 1.15
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
    }

    @Test
    fun ribShear_takesThe9815FactorInsideThe981LimitsOnly() {
        fun shear(ribSpacing: Double): Pair<Double, Double> {
            val slabType = SlabType.Hordi(
                totalThickness = 270.0,
                ribWidth = 150.0,
                ribSpacing = ribSpacing,
                blockWidth = 400.0,
                blockHeight = 200.0,
                span = 5.0,
                supportConditions = supportConditions
            )
            val result = engine.designSlab(
                slabType = slabType,
                fcu = 30.0,
                fy = 420.0,
                deadLoad = 5.0,
                liveLoad = 2.5,
                inventory = null,
                loadCombination = LoadCombination.DEAD_LIVE,
                isCorrosiveEnvironment = false,
                hotClimateDeflectionFactor = 1.15
            )
            return result.shearCheck.shearCapacity to result.shearCheck.criticalSection
        }

        // 150 mm ribs at 550 mm pitch are 400 mm clear, inside 9.8.1.4, so 9.8.1.5 applies. The same rib at
        // 950 mm pitch is 800 mm clear, outside it, so 9.8.1.8 applies and the factor does not reach the section.
        val (inside, dInside) = shear(550.0)
        val (outside, dOutside) = shear(950.0)

        assertEquals("the rib depth does not depend on the pitch", dInside, dOutside, 1e-9)
        // 0.17 sqrt(f'c) bw d per 22.5.5.1 with phi 0.75 (Table 21.2.1), f'c = 0.8 x 30 = 24 MPa, bw = 150 mm.
        val raw = 0.75 * 0.17 * Math.sqrt(0.8 * 30.0) * 150.0 * dInside / 1000.0
        assertEquals("9.8.1.5 taken inside the 9.8.1 limits", raw * 1.1, inside, 0.01)
        assertEquals("9.8.1.5 not taken outside the 9.8.1 limits", raw, outside, 0.01)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testZeroFy_rejectedByInputGuard() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )

        engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 0.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            hotClimateDeflectionFactor = 1.15
        )
    }
}
