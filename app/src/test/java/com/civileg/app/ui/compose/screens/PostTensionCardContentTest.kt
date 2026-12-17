package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.entities.PTField
import com.civileg.app.domain.entities.PTNotComputed
import com.civileg.app.domain.entities.PostTensionCalculations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The post-tensioning card prints the numbers a member has and names the ones it does not, each with its reason.
 *
 * Why this test exists: the card printed four numbers unconditionally and was hidden entirely when the effective
 * force was zero, so a post-tensioned ECP slab - which computes none of those four - showed no card and no word about
 * why, while a path that carried 0.0 for a number it never computed showed that zero as a result.
 */
class PostTensionCardContentTest {

    private fun reason(field: PTField) = "not computed: ${field.name.lowercase()} waits for an input this page has not."

    /** The shape the ECP advanced path produces: the transfer stress stands, everything after it waits for losses. */
    private fun ecpShape() = PostTensionCalculations(
        prestressForce = null,
        equivalentLoad = null,
        camber = null,
        stressAtTransfer = 16.25,
        stressAtService = null,
        notComputedReason = "ECP 5-4-3 losses are not computed on this page.",
        notComputed = listOf(
            PTNotComputed(PTField.PRESTRESS_FORCE, reason(PTField.PRESTRESS_FORCE)),
            PTNotComputed(PTField.BALANCED_LOAD, reason(PTField.BALANCED_LOAD)),
            PTNotComputed(PTField.CAMBER, reason(PTField.CAMBER)),
            PTNotComputed(PTField.STRESS_AT_SERVICE, reason(PTField.STRESS_AT_SERVICE))
        )
    )

    /** The shape the SBC path produces: four numbers, and no transfer stress. */
    private fun sbcShape() = PostTensionCalculations(
        prestressForce = 620.0,
        equivalentLoad = 12.345,
        camber = 1.5,
        stressAtTransfer = null,
        stressAtService = 3.25,
        notComputed = listOf(PTNotComputed(PTField.STRESS_AT_TRANSFER, reason(PTField.STRESS_AT_TRANSFER)))
    )

    @Test
    fun onlyTheNumbersTheMemberHasArePrinted() {
        val card = PostTensionCardContent.of(ecpShape())
        assertEquals(listOf("Concrete stress at transfer" to "16.25 MPa"), card.rows.map { it.label to it.value })
        assertEquals(4, card.missing.size)
        assertTrue(card.rows.none { it.value.startsWith("0") })
        // The engine's own account of what is missing is printed once, not repeated on every line.
        assertEquals("ECP 5-4-3 losses are not computed on this page.", card.summary)
    }

    @Test
    fun everyNumberTheMemberDoesNotHaveIsNamedWithItsOwnReason() {
        val card = PostTensionCardContent.of(ecpShape())
        assertEquals(
            listOf(
                "Effective prestress Pe",
                "Balanced load 8 Pe e / l²",
                "Elastic camber, uncracked section",
                "Concrete stress at midspan"
            ),
            card.missing.map { it.label }
        )
        card.missing.forEach { miss ->
            assertTrue("${miss.label} must carry a reason", miss.reason.isNotBlank())
            assertTrue("${miss.label} must say what it waits for", miss.reason.startsWith("not computed:"))
        }
    }

    @Test
    fun aComputedZeroIsPrintedAsANumberAndNotTreatedAsAnAbsence() {
        // A camber of 0.0 that the engine really computed is a result, not a missing number: it is printed, and it is
        // not named in the not-computed list.
        val card = PostTensionCardContent.of(
            PostTensionCalculations(
                prestressForce = 0.0,
                equivalentLoad = 0.0,
                camber = 0.0,
                stressAtTransfer = 0.0,
                stressAtService = 0.0
            )
        )
        assertEquals(5, card.rows.size)
        assertTrue(card.missing.isEmpty())
        assertEquals("0.00 mm", card.rows.first { it.label == "Elastic camber, uncracked section" }.value)
    }

    @Test
    fun theSbcShapePrintsItsFourNumbersAndNamesTheTransferStressItDoesNotCompute() {
        val card = PostTensionCardContent.of(sbcShape())
        assertEquals(
            listOf(
                "Effective prestress Pe" to "620 kN/m",
                "Balanced load 8 Pe e / l²" to "12.35 kN/m²",
                "Elastic camber, uncracked section" to "1.50 mm",
                "Concrete stress at midspan" to "3.25 MPa"
            ),
            card.rows.map { it.label to it.value }
        )
        assertEquals(listOf("Concrete stress at transfer"), card.missing.map { it.label })
        // This path has nothing to summarise: it computes everything it reports except that one stress.
        assertEquals(null, card.summary)
    }

    @Test
    fun aNumberCannotGoMissingWithoutItsReason() {
        // The type refuses the two states the card must never see: a zero standing in for a number that was never
        // computed, and a number dropped without saying why.
        val unnamed = runCatching { PostTensionCalculations(prestressForce = 100.0) }.exceptionOrNull()
        assertTrue("an unnamed missing number must be refused", unnamed is IllegalArgumentException)

        val namedButPresent = runCatching {
            PostTensionCalculations(
                prestressForce = 100.0,
                notComputed = listOf(PTNotComputed(PTField.PRESTRESS_FORCE, reason(PTField.PRESTRESS_FORCE)))
            )
        }.exceptionOrNull()
        assertTrue("a field that carries a number must not be named as missing", namedButPresent is IllegalArgumentException)

        val blankReason = runCatching {
            PostTensionCalculations(notComputed = listOf(PTNotComputed(PTField.PRESTRESS_FORCE, "  ")))
        }.exceptionOrNull()
        assertTrue("a missing number must carry a reason", blankReason is IllegalArgumentException)
    }
}
