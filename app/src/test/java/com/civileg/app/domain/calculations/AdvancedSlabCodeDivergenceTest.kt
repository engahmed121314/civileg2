package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.ecp.ECPAdvancedSlab
import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2, which is the case the old hard-coded 20 mm was silently assuming.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


class AdvancedSlabCodeDivergenceTest {

    private lateinit var ecpEngine: ECPAdvancedSlab
    private lateinit var aciEngine: ACIAdvancedSlab
    private lateinit var sbcEngine: SBCAdvancedSlab

    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        ecpEngine = ECPAdvancedSlab()
        aciEngine = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)
        sbcEngine = SBCAdvancedSlab()
    }

    @Test
    fun testCrossCodeAdvancedSlabDivergence() {
        val slabType = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 4.0,
            longSpan = 5.0,
            supportConditions = supportConditions
        )
        val fcu = 30.0
        val fy = 400.0
        val dl = 4.0
        val ll = 3.0

        val ecpRes = ecpEngine.designSlab(slabType, fcu, fy, dl, ll, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        val aciRes = aciEngine.designSlab(slabType, fcu, fy, dl, ll, null, LoadCombination.DEAD_LIVE)
        val sbcRes = sbcEngine.designSlab(slabType, fcu, fy, dl, ll, null, LoadCombination.DEAD_LIVE, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)

        assertNotNull(ecpRes)
        assertNotNull(aciRes)
        assertNotNull(sbcRes)

        assertTrue(ecpRes.flexureResult.requiredReinforcement > 0.0)
        assertTrue(aciRes.flexureResult.requiredReinforcement > 0.0)
        assertTrue(sbcRes.flexureResult.requiredReinforcement > 0.0)

        // Compare required reinforcement across codes
        val ratioEcpAci = ecpRes.flexureResult.requiredReinforcement / aciRes.flexureResult.requiredReinforcement
        val ratioSbcAci = sbcRes.flexureResult.requiredReinforcement / aciRes.flexureResult.requiredReinforcement

        assertTrue("ECP/ACI required reinforcement ratio within analytical bounds", ratioEcpAci in 0.5..2.0)
        assertTrue("SBC/ACI required reinforcement ratio within analytical bounds", ratioSbcAci in 0.5..2.0)
    }

    /**
     * A flat plate's concrete is its own geometry: plan area x entered thickness. Both engines used to fall back to
     * 200 mm for every kind their when did not name, so a 400 mm plate printed half its concrete and a 250 mm one
     * 20 per cent low, on the quantities card, for the most ordinary slab type on the page.
     */
    @Test
    fun `a flat plate prints its own concrete in both engines`() {
        val plate = SlabType.FlatPlate(thickness = 400.0, panelLength = 6.0, panelWidth = 7.5, columnSize = 500.0)
        val expected = 6.0 * 7.5 * 400.0 / 1000.0   // 18.0 m3
        val ecp = ecpEngine.designSlab(plate, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        val aci = aciEngine.designSlab(plate, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertEquals("ECP flat plate concrete: actual ${ecp.concreteVolume} against expected $expected",
            expected, ecp.concreteVolume, 1e-9)
        assertEquals("ACI flat plate concrete: actual ${aci.concreteVolume} against expected $expected",
            expected, aci.concreteVolume, 1e-9)
    }

    @Test
    fun `a post-tensioned slab prints its own concrete in both engines`() {
        val pt = SlabType.PostTensioned(
            thickness = 200.0, shortSpan = 6.0, longSpan = 7.5,
            tendonType = TendonType.BONDED, prestressForce = 1000.0, eccentricity = 50.0,
            supportConditions = supportConditions
        )
        val expected = 6.0 * 7.5 * 200.0 / 1000.0   // 9.0 m3
        val ecp = ecpEngine.designSlab(pt, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        val aci = aciEngine.designSlab(pt, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertEquals("ECP post-tensioned concrete: actual ${ecp.concreteVolume} against expected $expected",
            expected, ecp.concreteVolume, 1e-9)
        assertEquals("ACI post-tensioned concrete: actual ${aci.concreteVolume} against expected $expected",
            expected, aci.concreteVolume, 1e-9)
    }

    @Test
    fun `an ECP precast plank prints its thickness plus its topping`() {
        val plank = SlabType.Precast(
            thickness = 200.0, width = 1.2, length = 6.0, toppingThickness = 50.0,
            prestressType = PrestressType.PRETENSIONED
        )
        val expected = 6.0 * 1.2 * 250.0 / 1000.0   // 1.8 m3
        val ecp = ecpEngine.designSlab(plank, 30.0, 400.0, 4.0, 3.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )
        assertEquals("ECP precast concrete: actual ${ecp.concreteVolume} against expected $expected",
            expected, ecp.concreteVolume, 1e-9)
    }
}
