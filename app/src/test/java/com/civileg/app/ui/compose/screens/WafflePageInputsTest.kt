package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's mapping from two text fields to the two design inputs the edge head check needs.
 *
 * The page used to build `ColumnPlacement(position)` and drop the distance entirely, and it passed no reaction at all,
 * so an edge column could never be checked from the screen. These cases pin what the mapping does with a number, with
 * blank, with zero and with an interior position - and then two of them go through the engine, because a mapping that
 * returns null is only worth something if the engine refuses by name on it.
 */
class WafflePageInputsTest {

    @Test
    fun `a distance typed for an edge column reaches the placement`() {
        val placement = WafflePageInputs.placement(ColumnPosition.EDGE, "100")
        assertEquals(ColumnPosition.EDGE, placement?.position)
        assertEquals(100.0, placement?.offsetMm ?: Double.NaN, 1e-9)
    }

    @Test
    fun `blank, zero, negative and unparsable distances are all not entered`() {
        listOf("", "   ", "0", "0.0", "-50", "abc").forEach { text ->
            assertNull("'$text' is not a distance", WafflePageInputs.placement(ColumnPosition.EDGE, text)?.offsetMm)
        }
    }

    @Test
    fun `an interior column carries no distance even when one is typed`() {
        val placement = WafflePageInputs.placement(ColumnPosition.INTERIOR, "300")
        assertEquals(ColumnPosition.INTERIOR, placement?.position)
        assertNull("an interior column has no free edge", placement?.offsetMm)
    }

    @Test
    fun `no position at all maps to no placement`() {
        assertNull(WafflePageInputs.placement(null, "300"))
    }

    @Test
    fun `the reaction is read only when it is a positive number`() {
        assertEquals(1200.0, WafflePageInputs.columnReactionKn("1200") ?: Double.NaN, 1e-9)
        assertEquals(1200.5, WafflePageInputs.columnReactionKn(" 1200.5 ") ?: Double.NaN, 1e-9)
        listOf("", "0", "-5", "kN").forEach { text ->
            assertNull("'$text' is not a load", WafflePageInputs.columnReactionKn(text))
        }
    }

    @Test
    fun `the mapped values run the head check, and the blank ones are refused by name`() {
        val input = { edgeText: String, reactionText: String ->
            WaffleSlabDesign.WaffleSlabInput(
                supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
                columnPlacement = WafflePageInputs.placement(ColumnPosition.EDGE, edgeText),
                columnReactionKn = WafflePageInputs.columnReactionKn(reactionText)
            )
        }
        val checked = ECPWaffleSlabDesign().design(input("100", "1200"))
        assertNull("both entered, so nothing is refused: ${checked.refusalReason}", checked.refusalReason)
        assertNotNull("the edge head check runs on what the page maps", checked.headPunching)

        val missingDistance = ECPWaffleSlabDesign().design(input("", "1200"))
        val reason = missingDistance.refusalReason ?: ""
        assertTrue("the refusal names the distance: $reason",
            reason.contains("free edge") || reason.contains("الحافة الحرة"))
        assertNull(missingDistance.headPunching)
    }
}
