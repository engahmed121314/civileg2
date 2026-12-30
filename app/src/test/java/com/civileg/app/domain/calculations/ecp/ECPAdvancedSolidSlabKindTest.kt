package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP SOLID kind chooses its model by 6-2-1-1-3, not by the field name.
 *
 * The path used to run a one-way strip on the short span whatever the panel was: a square panel was designed on
 * wl^2/8 where two-way action gives roughly a third of that, and the entered long span was carried on the type and
 * never read. ECP 203-2025 6-2-1-1-3 makes a rectangular slab on four edges two-way when its
 * rectangularity ratio is 2 or less, and the code gives that ratio in the geometric form b/a (Eq 6-1b) for use with
 * its coefficient tables - the form this path applies, because no moment ratio exists before design.
 *
 * The order matters as much as the number: 6-2-1-1-3 is scoped to a slab supported on four edges, so a panel with a
 * free edge is one-way because of how it is supported and the ratio is never consulted. The first case below pins that
 * by giving a square panel a free edge: it must be one-way, and it must not mention a ratio decision.
 */
class ECPAdvancedSolidSlabKindTest {

    private fun panel(
        shortSpan: Double,
        longSpan: Double,
        edgeD: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED,
        thickness: Double = 200.0
    ) = SlabType.Solid(
        thickness = thickness,
        shortSpan = shortSpan,
        longSpan = longSpan,
        supportConditions = SlabSupportConditions(
            edgeA = EdgeCondition.SIMPLY_SUPPORTED,
            edgeB = EdgeCondition.SIMPLY_SUPPORTED,
            edgeC = EdgeCondition.SIMPLY_SUPPORTED,
            edgeD = edgeD
        )
    )

    private fun design(slab: SlabType.Solid) = ECPAdvancedSlab().designSlab(
        slabType = slab,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 2.0,
        liveLoad = 3.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `a square panel on four edges is designed two-way, and the note says which ratio and which clause`() {
        val result = design(panel(6.0, 6.0))
        val notes = result.codeNotes.joinToString("\n")
        assertTrue("the note has to cite 6-2-1-1-3: $notes", notes.contains("6-2-1-1-3"))
        assertTrue("and name the ratio it applied: $notes", notes.contains("r = b/a = 1.00"))
        assertTrue("and say the panel is two-way: $notes", notes.contains("two-way panel"))
        assertTrue("and that 6-1b is the form used: $notes", notes.contains("6-1b"))
    }

    @Test
    fun `a square panel carries less steel than the same panel forced one-way by a free edge`() {
        val twoWay = design(panel(6.0, 6.0))
        val oneWay = design(panel(6.0, 6.0, edgeD = EdgeCondition.FREE))
        assertTrue(
            "two-way action has to give less steel than the short-span strip: two-way " +
                "${twoWay.flexureResult.requiredReinforcement} against one-way " +
                "${oneWay.flexureResult.requiredReinforcement}",
            twoWay.flexureResult.requiredReinforcement < oneWay.flexureResult.requiredReinforcement
        )
    }

    @Test
    fun `a panel with a free edge is one-way by support and the ratio is not consulted`() {
        val notes = design(panel(6.0, 6.0, edgeD = EdgeCondition.FREE)).codeNotes.joinToString("\n")
        assertTrue("it has to say why it is one-way: $notes", notes.contains("has a free edge"))
        assertTrue("and that the ratio was not consulted: $notes", notes.contains("is not consulted"))
        assertTrue("and it must not claim a ratio decided it: $notes", !notes.contains("r = b/a"))
    }

    @Test
    fun `a panel at exactly two is still two-way, and beyond two is a one-way strip`() {
        val atTwo = design(panel(6.0, 12.0)).codeNotes.joinToString("\n")
        assertTrue("r = 2.00 is not more than 2, so two-way: $atTwo", atTwo.contains("r = b/a = 2.00"))
        assertTrue(atTwo.contains("two-way panel"))

        val beyond = design(panel(6.0, 15.0)).codeNotes.joinToString("\n")
        assertTrue("r = 2.50 exceeds 2, so one-way: $beyond", beyond.contains("r = b/a = 2.50"))
        assertTrue(beyond.contains("exceeds 2"))
        assertTrue(beyond.contains("one-way strip"))
    }
}
