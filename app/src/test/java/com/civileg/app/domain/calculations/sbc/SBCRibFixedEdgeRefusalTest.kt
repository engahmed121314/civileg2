package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A fixed edge has no row in the SBC table this engine cites, so it is refused by name instead of being
 * designed as simply supported. These tests enter through the public designSlab with the edge condition
 * the page passes in, so the refusal is proven at the entry point a user reaches.
 */
class SBCRibFixedEdgeRefusalTest {

    private val engine = SBCAdvancedSlab()

    private fun hordi(vararg edges: EdgeCondition) = SlabType.Hordi(
        totalThickness = 270.0,
        ribWidth = 150.0,
        ribSpacing = 550.0,
        blockWidth = 400.0,
        blockHeight = 200.0,
        span = 5.0,
        supportConditions = when (edges.size) {
            1 -> SlabSupportConditions(edges[0], edges[0], edges[0], edges[0])
            else -> SlabSupportConditions(edges[0], edges[1], edges[2], edges[3])
        }
    )

    private fun design(slabType: SlabType.Hordi): AdvancedSlabResult = engine.designSlab(
        slabType = slabType,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 4.0,
        liveLoad = 3.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    )

    @Test
    fun aFixedEdgeIsRefusedByName() {
        val failure = runCatching { design(hordi(EdgeCondition.FIXED)) }.exceptionOrNull()

        assertTrue("a fixed edge must be refused, not designed", failure is IllegalArgumentException)
        val message = failure?.message.orEmpty()
        assertTrue("the refusal must name the condition: $message", message.contains("fixed edge"))
        assertTrue("the refusal must say what this page does not do: it forms no support negative moment. $message",
            message.contains("no support negative moment"))
        assertTrue("the refusal must not present a minimum-thickness table as the authority for refusing an edge: $message",
            !message.contains("Table 7.3.1.1"))
        assertTrue("the refusal must not claim the code forbids a fixed edge: $message",
            message.contains("does not forbid a fixed edge"))
    }

    @Test
    fun oneFixedEdgeAmongFourIsEnoughToRefuse() {
        val mixed = hordi(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.FIXED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
        val failure = runCatching { design(mixed) }.exceptionOrNull()
        assertTrue("one fixed edge must refuse the span", failure is IllegalArgumentException)
    }

    @Test
    fun theOtherEdgeConditionsStillDesign() {
        listOf(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.CONTINUOUS, EdgeCondition.FREE).forEach { edge ->
            assertNotNull("edge $edge must still design", design(hordi(edge)))
        }
    }

    @Test
    fun theRibbedEdgeControlDoesNotOfferAFixedEdge() {
        assertTrue("a fixed edge exists on the shared edge control", EdgeCondition.entries.contains(EdgeCondition.FIXED))

        val offered = com.civileg.app.ui.compose.screens.edgeOptionsForRibbedSpan()

        assertFalse("the ribbed span must not offer a fixed edge", offered.contains(EdgeCondition.FIXED))
        assertEquals("every other edge stays offered", EdgeCondition.entries.size - 1, offered.size)
    }
}
