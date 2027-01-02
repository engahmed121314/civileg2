package com.civileg.app.domain.calculations.ecp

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
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * The post-tensioned block on the ECP advanced slab path reports losses it can stand behind, or none.
 *
 * ECP 203 5-4-3 gives a formula for every loss and every formula needs an input this page does not collect, so the
 * only honest result is "not computed" with the missing inputs named. The block used to answer with flat
 * percentages and with 0.05 rad of curvature on every tendon, which is a profile nobody entered.
 *
 * These assertions pin the absence of a number, not a number: the reason is set and the components are left at zero
 * because there is nothing to put in them. The jacking force the page does enter still gives a transfer stress.
 */
class ECPPostTensionLossesNotComputedTest {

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

    private fun designPostTensioned(thickness: Double, shortSpan: Double, longSpan: Double,
                                    prestressForce: Double, eccentricity: Double) =
        engine.designSlab(
            slabType = SlabType.PostTensioned(
                thickness = thickness,
                shortSpan = shortSpan,
                longSpan = longSpan,
                tendonType = TendonType.BONDED,
                prestressForce = prestressForce,
                eccentricity = eccentricity,
                supportConditions = supportConditions
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
        )

    @Test
    fun losses_areNotComputedAndTheReasonNamesTheClauses() {
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations
        assertNotNull(calc)
        val reason = calc!!.losses.notComputedReason
        assertNotNull(reason)
        assertTrue(reason!!.contains("5-4-3-2-3-b"))
        assertTrue(reason.contains("5-4-3-2-3-c"))
        assertTrue(reason.contains("5-4-3-2-1"))
        assertTrue(reason.contains("5-4-3-3-3"))
    }

    @Test
    fun noLossComponentCarriesANumber() {
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        assertEquals(0.0, calc.losses.friction, 0.0)
        assertEquals(0.0, calc.losses.totalLoss, 0.0)
        assertEquals(0.0, calc.losses.totalLossPercentage, 0.0)
        // The friction this used to report on this case was 99.68 kN, 9.97 percent, most of it curvature.
        assertTrue(calc.losses.friction < 1.0)
    }

    @Test
    fun thePeDependentResultsAreMarkedNotComputed() {
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        assertNotNull(calc.notComputedReason)
        assertEquals(0.0, calc.prestressForce, 0.0)
        assertEquals(0.0, calc.equivalentLoad, 0.0)
        assertEquals(0.0, calc.camber, 0.0)
        assertEquals(0.0, calc.stressAtService, 0.0)
    }

    @Test
    fun theTransferStressStillUsesTheEnteredJackingForce() {
        // 1000 kN over 1000 x 200 mm is 5.0 MPa of axial stress, plus the eccentricity term
        // 1000e3 x 75 / (1000 x 200^2 / 6) = 11.25 MPa, so 16.25 MPa at transfer.
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        assertEquals(16.25, calc.stressAtTransfer, 1e-6)
    }
}
