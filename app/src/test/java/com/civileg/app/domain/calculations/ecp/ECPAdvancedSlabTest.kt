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
     * A 5.0 m span at 200 mm: L/250 = 20.0 mm of allowable deflection against 15.2 mm long term, ratio 0.76. Before the
     * fix the same panel printed an allowable of 0.02 mm and a ratio of 0.00.
     */
    @Test
    fun testTwoWayDeflection_allowableAndRatioMatchHandCheck() {
        val slabType = SlabType.TwoWay(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(20.0, result.deflectionCheck.allowableDeflection, 0.05)
        assertEquals(0.76, result.deflectionCheck.ratio, 0.02)
        assertTrue(result.deflectionCheck.isSafe)
    }

    /**
     * The same check has to be able to fail: 6.0 m at 120 mm gives L/250 = 24.0 mm against 145.9 mm long term, ratio
     * 6.1.
     */
    @Test
    fun testTwoWayDeflection_shallowLongSpanFails() {
        val slabType = SlabType.TwoWay(
            thickness = 120.0,
            shortSpan = 6.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(24.0, result.deflectionCheck.allowableDeflection, 0.05)
        assertTrue(result.deflectionCheck.ratio > 1.0)
        assertFalse(result.deflectionCheck.isSafe)
    }

    /**
     * The punching demand is qu x (panel area - punching area), and the panel area is already square metres. A
     * 5.0 x 6.0 m panel at 200 mm with a 400 mm column gives bo = 2(400+400) + 4x170 = 2280 mm and a punching area
     * of 0.325 m2, so Vu = 12.0 x 29.675 = 356.1 kN and vp = 0.919 MPa against qp = 0.316 sqrt(30/1.5) = 1.413 MPa:
     * utilization 0.65. Dividing the panel area by 1e6 again left the net area negative and the demand negative.
     */
    @Test
    fun testFlatPlate_punchingDemandIsPositive() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        val punching = result.punchingShearCheck!!
        assertEquals(356.1, punching.appliedShear, 1.0)
        assertEquals(0.65, punching.utilizationRatio, 0.02)
        assertTrue(punching.isSafe)
    }

    /**
     * The same check has to be able to fail. An 8.0 x 8.0 m panel at 200 mm under 15.0 kN/m2 gives Vu = 955.1 kN and
     * vp = 2.464 MPa against the same 1.413 MPa, so the column punches through at a utilization of 1.74.
     */
    @Test
    fun testFlatPlate_punchingDemandCanFail() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 8.0,
            panelWidth = 8.0,
            columnSize = 400.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 6.0,
            liveLoad = 4.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        val punching = result.punchingShearCheck!!
        assertEquals(955.1, punching.appliedShear, 2.0)
        assertTrue(punching.utilizationRatio > 1.0)
        assertFalse(punching.isSafe)
        assertTrue(punching.shearHeadsRequired)
    }


    /**
     * A precast unit is labelled in metres on the page: 5.0 m long, 1.0 m wide, a 200 mm plank with a 50 mm
     * topping. Under 12.0 kN/m2 the load per metre of width is 12.0 kN/m, so Mu = 12.0 x 25.0 / 8 = 37.5 kN.m and
     * K = 0.025 at d = 224, which needs 472 mm2/m against a 375 mm2/m minimum. Dividing the length and the width by
     * 1000 left the unit carrying almost nothing and sitting on that minimum.
     */
    @Test
    fun testPrecast_lengthAndWidthAreReadInMetres() {
        val slabType = SlabType.Precast(
            thickness = 200.0,
            width = 1.0,
            length = 5.0,
            toppingThickness = 50.0,
            prestressType = PrestressType.PRETENSIONED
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

        val notes = result.flexureResult.codeNotes
        assertTrue(notes.any { it.contains("Mu = 37.5 kN.m, K = 0.025") }, notes.joinToString("\n"))
        assertEquals(471.9, result.flexureResult.requiredReinforcement, 20.0)
    }


    /**
     * The friction loss is the one loss that depends on the span: Pj x (1 - exp(-(K L + mu theta))) with K = 0.004,
     * mu = 0.2 and theta = 0.05 L. On a 5.0 m tendon at 1000 kN that is 1000 x (1 - exp(-0.07)) = 67.61 kN, and it
     * lifts the total loss to 192.6 kN, 19.3 per cent. With the span entered as 0.005 m the loss came out 0.07 kN.
     */
    @Test
    fun testPostTensioned_frictionLossFollowsTheSpan() {
        val slabType = SlabType.PostTensioned(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            tendonType = TendonType.BONDED,
            prestressForce = 1000.0,
            eccentricity = 50.0,
            supportConditions = supportConditions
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

        val losses = result.postTensionCalculations!!.losses
        assertEquals(67.61, losses.friction, 0.5)
        assertEquals(192.61, losses.totalLoss, 1.0)
        assertEquals(19.26, losses.totalLossPercentage, 0.1)
    }


    /**
     * The formwork area is the plan area of the panel the user entered, in square metres. A 5.0 x 6.0 m panel is
     * 30 m2, and the post-tensioned path takes its two spans the same way. The else branch handed every one of these
     * kinds a hardcoded 100 m2 whatever the panel.
     */
    @Test
    fun testFormworkArea_followsThePanel() {
        val flatPlate = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
        )
        val plate = engine.designSlab(
            slabType = flatPlate,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(30.0, plate.formworkArea, 0.01)

        val postTensioned = SlabType.PostTensioned(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            tendonType = TendonType.BONDED,
            prestressForce = 1000.0,
            eccentricity = 50.0,
            supportConditions = supportConditions
        )
        val pt = engine.designSlab(
            slabType = postTensioned,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(30.0, pt.formworkArea, 0.01)
    }

}
