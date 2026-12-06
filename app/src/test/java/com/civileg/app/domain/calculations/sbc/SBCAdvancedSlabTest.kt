package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.ExposureClass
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
            isCorrosiveEnvironment = false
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
            isCorrosiveEnvironment = false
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
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    // SBC 304-CR-18 24.3.2 with Table 24.3.2, fs taken as (2/3)fy per 24.3.2.1.
    // The limit is the lesser of 380(280/fs) - 2.5cc and 300(280/fs), with cc the cover.
    // At fy 420, fs = 280 and the terms are (380 - 2.5cc) and 300.
    private fun seismicSpacingLimit(fy: Double, exposure: ExposureClass): Double =
        engine.designFlatPlate(
            fcu = 30.0, fy = fy, slabThickness = 200.0,
            panelLength = 5000.0, panelWidth = 5000.0, columnSize = 400.0,
            totalLoad = 12.0, exposure = exposure, isSeismic = true
        ).flexureResult.maxBarSpacing

    @Test
    fun seismicSpacingLimit_interiorCover20_is300() {
        // cover 20: lesser of 330 and 300
        val limit = seismicSpacingLimit(420.0, ExposureClass.NORMAL)
        assertTrue("limit should be 300, was $limit", kotlin.math.abs(limit - 300.0) < 0.01)
    }

    @Test
    fun seismicSpacingLimit_coastalCover65_is217point5() {
        // cover 65: lesser of 217.5 and 300
        val limit = seismicSpacingLimit(420.0, ExposureClass.COASTAL)
        assertTrue("limit should be 217.5, was $limit", kotlin.math.abs(limit - 217.5) < 0.01)
    }

    @Test
    fun seismicSpacingLimit_severeCover75_is192point5() {
        // cover 75: lesser of 192.5 and 300. The old flat 200 mm was looser than the code here.
        val limit = seismicSpacingLimit(420.0, ExposureClass.SEVERE)
        assertTrue("limit should be 192.5, was $limit", kotlin.math.abs(limit - 192.5) < 0.01)
    }

    @Test
    fun seismicSpacingLimit_atFy500_scalesByThe280OverFsFactor() {
        // fy 500: fs = 333.33, 280/fs = 0.84, terms 319.2 - 50 = 269.2 and 252
        val limit = seismicSpacingLimit(500.0, ExposureClass.NORMAL)
        assertTrue("limit should be 252, was $limit", kotlin.math.abs(limit - 252.0) < 0.01)
    }

}
