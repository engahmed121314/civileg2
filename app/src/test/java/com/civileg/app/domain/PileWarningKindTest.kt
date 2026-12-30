package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The warnings split into the ones that change the drawing, the ones that say a check did not run, and the ones that
 * explain a check.
 *
 * The sheet band prints the building warnings, the page prints the not-assessed lines unfolded, and the card can start
 * folded on the explanations, so the split has to be exact: a building warning filed as an explanation would be hidden
 * from the drawing, and a missing input filed as an explanation would be hidden behind a button while the capacity
 * above it read as a design. That second one is not hypothetical - the pile page filed its settlement prompts as
 * explanations, and the two sentences it owes as required strings were never composed, so no artifact run could ever
 * pass its own text condition. The kind is stated by the engine, never inferred from the text, and these cases pin the
 * rule that turns an unstated kind into a printed one.
 */
class PileWarningKindTest {

    private val warnings = listOf("cap punching governs the thickness", "settlement was not assessed: Es is not entered")

    @Test
    fun `kinds split the warnings position by position`() {
        val (building, notAssessed, explanation) = partitionPileWarnings(
            warnings,
            listOf(PileWarningKind.BUILDING, PileWarningKind.EXPLANATION)
        )
        assertEquals(listOf("cap punching governs the thickness"), building)
        assertEquals(emptyList<String>(), notAssessed)
        assertEquals(listOf("settlement was not assessed: Es is not entered"), explanation)
    }

    @Test
    fun `a missing input is its own list and not the folded one`() {
        // The case the pile page shipped: the settlement prompts were EXPLANATION, so they folded and the page could not
        // print the two sentences its artifact case requires. Each branch asserts what it must name AND what the other
        // two must not, because a line in two lists is a line printed twice and a line in none is a line hidden.
        val (building, notAssessed, explanation) = partitionPileWarnings(
            warnings,
            listOf(PileWarningKind.BUILDING, PileWarningKind.NOT_ASSESSED)
        )
        assertEquals(listOf("cap punching governs the thickness"), building)
        assertEquals(listOf("settlement was not assessed: Es is not entered"), notAssessed)
        assertEquals(emptyList<String>(), explanation)
    }

    @Test
    fun `a not-assessed line is not also an explanation`() {
        val (building, notAssessed, explanation) = partitionPileWarnings(
            listOf("Enter the soil modulus Es (MPa) for the settlement check"),
            listOf(PileWarningKind.NOT_ASSESSED)
        )
        assertEquals(emptyList<String>(), building)
        assertEquals(listOf("Enter the soil modulus Es (MPa) for the settlement check"), notAssessed)
        assertEquals(emptyList<String>(), explanation)
    }

    @Test
    fun `a record with no kinds prints every warning rather than hiding one`() {
        val (building, notAssessed, explanation) = partitionPileWarnings(warnings, emptyList())
        assertEquals(warnings, building)
        assertEquals(emptyList<String>(), notAssessed)
        assertEquals(emptyList<String>(), explanation)
    }

    @Test
    fun `a record whose kinds are short prints the extra warnings`() {
        // Kinds shorter than the warnings is the shape a half-migrated record takes: the tail must not disappear.
        val (building, notAssessed, explanation) = partitionPileWarnings(
            warnings,
            listOf(PileWarningKind.EXPLANATION)
        )
        assertEquals(listOf("settlement was not assessed: Es is not entered"), building)
        assertEquals(emptyList<String>(), notAssessed)
        assertEquals(listOf("cap punching governs the thickness"), explanation)
    }

    @Test
    fun `a record carrying more kinds than warnings loses none of the warnings`() {
        // Drift in the other direction: kinds longer than warnings. The extra kinds describe nothing, and every warning
        // must still be printed - the rule iterates the warnings, so a surplus kind cannot hide one.
        val (building, notAssessed, explanation) = partitionPileWarnings(
            listOf("one"),
            listOf(PileWarningKind.EXPLANATION, PileWarningKind.BUILDING)
        )
        assertEquals(emptyList<String>(), building)
        assertEquals(emptyList<String>(), notAssessed)
        assertEquals(listOf("one"), explanation)
    }

    @Test
    fun `an empty warning list partitions to two empty lists`() {
        val (building, notAssessed, explanation) = partitionPileWarnings(emptyList(), emptyList())
        assertEquals(emptyList<String>(), building)
        assertEquals(emptyList<String>(), notAssessed)
        assertEquals(emptyList<String>(), explanation)
    }
}
