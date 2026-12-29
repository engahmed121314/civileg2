package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every edge condition a page can produce either designs or refuses by name, in [SBCAdvancedSlab].
 *
 * The engine carries its own three-row ribbed type (simply supported, continuous, cantilever), so the
 * one-end-continuous row of the SBC 304 §8.12 table is not part of it: there is no dead row and no
 * refusal for a row nothing can reach. These tests enter through the public designSlab with every edge
 * condition, so a change to that mapping that starts producing a fourth row fails here instead of
 * crashing a user.
 *
 * A fixed edge is refused by name rather than designed: SBC 304 Table 7.3.1.1 has no fixed-edge row
 * and this path designs no support negative moment. The contract the test pins is that each of the
 * four conditions either designs or refuses with that named message, and nothing else throws.
 */
class SBCRibSupportReachabilityTest {

    private val engine = SBCAdvancedSlab()

    private fun hordi(edge: EdgeCondition) = SlabType.Hordi(
        totalThickness = 270.0,
        ribWidth = 150.0,
        ribSpacing = 550.0,
        blockWidth = 400.0,
        blockHeight = 200.0,
        span = 5.0,
        supportConditions = SlabSupportConditions(edge, edge, edge, edge)
    )

    private fun design(edge: EdgeCondition): AdvancedSlabResult = engine.designSlab(
        slabType = hordi(edge),
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 4.0,
        liveLoad = 3.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    )

    @Test
    fun everyEdgeConditionEitherDesignsOrRefusesByName() {
        EdgeCondition.entries.forEach { edge ->
            if (edge == EdgeCondition.FIXED) {
                val refusal = try {
                    design(edge)
                    null
                } catch (e: IllegalArgumentException) {
                    e
                }
                assertNotNull("a fixed edge must be refused by name, not designed", refusal)
                val message = refusal!!.message.orEmpty()
                // Re-pinned with the message it pins: this test and SBCRibFixedEdgeRefusalTest both pinned the table
                // citation, and the patch that removed the citation re-pinned only the second one. The first run of
                // this branch is what found it. The assertions now say what the message must do - refuse on the app's
                // scope, not on a minimum-thickness table - and none of them is weaker than the one it replaces.
                assertTrue(
                    "the refusal must not present a minimum-thickness table as the authority for refusing an edge, " +
                        "was: " + message,
                    !message.contains("Table 7.3.1.1")
                )
                assertTrue(
                    "the refusal must say what this page does not do: it forms no support negative moment. was: " +
                        message,
                    message.contains("no support negative moment")
                )
                assertTrue(
                    "the refusal must name the condition, was: " + message,
                    message.contains("fixed edge")
                )
            } else {
                assertNotNull("edge condition $edge must design without a refusal", design(edge))
            }
        }
    }

    @Test
    fun theEdgeConditionChangesTheMinimumThickness() {
        val simply = design(EdgeCondition.SIMPLY_SUPPORTED)
        val continuous = design(EdgeCondition.CONTINUOUS)
        val cantilever = design(EdgeCondition.FREE)

        // Same span and material: only the support row differs, so the three limits must differ.
        assertTrue(
            "continuous (span/28) must be thinner than simply supported (span/20)",
            continuous.flexureResult.minThickness < simply.flexureResult.minThickness
        )
        assertTrue(
            "cantilever (span/8) must be thicker than simply supported (span/20)",
            cantilever.flexureResult.minThickness > simply.flexureResult.minThickness
        )
    }
}
