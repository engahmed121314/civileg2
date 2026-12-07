package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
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

        // The panel is entered in metres. 6 x 6 m at wu = (5 + 3) x 1.4 = 11.2 kN/m2 gives
        // Mo = 11.2 x 6 x 6^2 / 8 = 302.4 kN.m, and ACI Table 8.3.1.1 gives h_min = 6000 / 30 = 200 mm.
        // Reading the panel as millimetres made those 3.02e-7 kN.m and 0.2 mm.
        assertEquals(200.0, result.flexureResult.minThickness, 1e-6)
        val moNote = result.flexureResult.codeNotes.single { it.startsWith("Mo = wu") }
        assertEquals(302.4, moNote.substringAfterLast("= ").removeSuffix(" kN.m").toDouble(), 0.05)

        // The interior negative share is 0.70 Mo = 0.70 x 302.4 = 211.68 kN.m (flatPlateMomentShares,
        // ACI 318 8.10.4.1 interior panel), and 8.10.5.1 with Table 8.10.5.5 put 75% of it in the
        // column strip, which is min(ln/2, l2/2) = 3.0 m wide: 0.75 x 211.68 = 158.76 kN.m over 3.0 m
        // is 52.92 kN.m/m. The depth is 200 - 20 - 10/2 = 175 mm: the design selects Φ10 @ 101 mm, and
        // d follows the bar it selects, not a Φ12 nobody chose. At fc' = 0.8 x 30 = 24 MPa and fy = 420,
        // Rn = 52.92e6 / (0.9 x 1000 x 175^2) = 1.9200 MPa, rho = (0.85 x 24 / 420) x
        // (1 - sqrt(1 - 2 x 1.9200 / (0.85 x 24))) = 0.004810, and As = 0.004810 x 1000 x 175 =
        // 841.7 mm2/m. Minimum steel at this d is 510.3 mm2/m, so the moment governs.
        // The same steps at the 0.65 share gave 778.5, and at d = 174 with the assumed Φ12 gave 783.4.
        assertEquals(841.7, result.flexureResult.requiredReinforcement, 0.1)
    }
}
