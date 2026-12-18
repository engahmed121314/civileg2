package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import com.civileg.app.ui.compose.screens.PostTensionCardContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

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
            loadCombination = LoadCombination.DEAD_LIVE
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
    fun thePeDependentResultsCarryNoNumberAndEachOneIsNamed() {
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        assertNotNull(calc.notComputedReason)
        // A number that was never computed is absent, not zero: a zero on the page reads as a result. These four used
        // to be 0.0 here and the card printed them as results.
        assertNull(calc.prestressForce)
        assertNull(calc.equivalentLoad)
        assertNull(calc.camber)
        assertNull(calc.stressAtService)
        // And every absent number is named with the input it waits for, so the page can say why instead of printing
        // nothing at all.
        assertEquals(
            setOf(PTField.PRESTRESS_FORCE, PTField.BALANCED_LOAD, PTField.CAMBER, PTField.STRESS_AT_SERVICE),
            calc.notComputed.map { it.field }.toSet()
        )
        calc.notComputed.forEach { entry ->
            assertTrue("${entry.field} must name what it waits for", entry.reason.contains("losses"))
        }
    }

    @Test
    fun theCardPrintsTheTransferStressAndNamesTheFourItCannotPrint() {
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        val card = PostTensionCardContent.of(calc)
        // The one number this member has, printed with the value the engine computed.
        assertEquals(listOf("Concrete stress at transfer"), card.rows.map { it.label })
        assertEquals("16.25 MPa", card.rows.single().value)
        // The four it does not have, each named, and no zero standing in for any of them.
        assertEquals(
            listOf(
                "Effective prestress Pe",
                "Balanced load 8 Pe e / l²",
                "Elastic camber, uncracked section",
                "Concrete stress at midspan"
            ),
            card.missing.map { it.label }
        )
        assertTrue(card.missing.all { it.reason.isNotBlank() })
        assertTrue(card.rows.none { it.value.startsWith("0") })
    }

    @Test
    fun theTransferStressStillUsesTheEnteredJackingForce() {
        // 1000 kN over 1000 x 200 mm is 5.0 MPa of axial stress, plus the eccentricity term
        // 1000e3 x 75 / (1000 x 200^2 / 6) = 11.25 MPa, so 16.25 MPa at transfer.
        val calc = designPostTensioned(200.0, 7.5, 5.0, 1000.0, 75.0).postTensionCalculations!!
        assertEquals(16.25, calc.stressAtTransfer!!, 1e-6)
    }
}
