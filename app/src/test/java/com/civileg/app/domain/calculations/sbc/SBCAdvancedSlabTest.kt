package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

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
            coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER,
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
            coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER,
            hotClimateDeflectionFactor = 1.15
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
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

    @Test
    fun `punching on a thin slab takes term c, and the single term read 8_4 per cent high`() {
        // 600 mm column, d 120, f'c 30: bo = 4 x (600 + 120) = 2880, alpha_s d/bo = 40 x 120/2880 = 1.66667.
        // (a) 0.33 sqrt(30) = 1.80748, (b) 0.51 sqrt(30) = 2.79339, (c) 0.083 x 3.66667 x sqrt(30) = 1.66690, so (c) governs.
        // phi vc bo d = 0.75 x 1.66690 x 2880 x 120 / 1000 = 432.06 kN, where the single term gave 468.50 kN.
        val r = engine.checkPunchingShear(30.0, 600.0, 120.0, 10.0, 6000.0, 6000.0, 0.0, "SBC 304")
        assertEquals(2880.0, r.criticalPerimeter, 1e-6)
        assertEquals(432.06, r.shearCapacity, 0.05)
        assertEquals("the single term read 8.4 per cent high", 1.0843, 468.50 / r.shearCapacity, 0.0005)
    }

    @Test
    fun `punching on a thick slab still takes term a, so the helper is not always term c`() {
        // Same column, d 300: bo = 3600, alpha_s d/bo = 3.33333, (c) = 0.083 x 5.33333 x sqrt(30) = 2.42459, so (a) governs.
        // A helper that always answered (c) passes the thin case above and fails this one.
        val r = engine.checkPunchingShear(30.0, 600.0, 300.0, 10.0, 6000.0, 6000.0, 0.0, "SBC 304")
        assertEquals(3600.0, r.criticalPerimeter, 1e-6)
        assertEquals(1464.06, r.shearCapacity, 0.05)
        assertEquals(0.75 * 0.33 * sqrt(30.0) * 3600.0 * 300.0 / 1000.0, r.shearCapacity, 1e-6)
    }
}
