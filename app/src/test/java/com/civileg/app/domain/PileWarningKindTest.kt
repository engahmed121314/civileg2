// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The warnings split into the ones that change the drawing and the ones that explain a check.
 *
 * The sheet band prints the building warnings and the card can start folded on the explanations, so the split has to be
 * exact: a building warning filed as an explanation would be hidden from the drawing, and that is the failure this
 * whole row exists to prevent. The kind is stated by the engine, never inferred from the text, and these cases pin the
 * rule that turns an unstated kind into a printed one.
 */
class PileWarningKindTest {

    private val warnings = listOf("cap punching governs the thickness", "settlement was not assessed: Es is not entered")

    @Test
    fun `kinds split the warnings position by position`() {
        val (building, explanation) = partitionPileWarnings(
            warnings,
            listOf(PileWarningKind.BUILDING, PileWarningKind.EXPLANATION)
        )
        assertEquals(listOf("cap punching governs the thickness"), building)
        assertEquals(listOf("settlement was not assessed: Es is not entered"), explanation)
    }

    @Test
    fun `a record with no kinds prints every warning rather than hiding one`() {
        val (building, explanation) = partitionPileWarnings(warnings, emptyList())
        assertEquals(warnings, building)
        assertEquals(emptyList<String>(), explanation)
    }

    @Test
    fun `a record whose kinds are short prints the extra warnings`() {
        // Kinds shorter than the warnings is the shape a half-migrated record takes: the tail must not disappear.
        val (building, explanation) = partitionPileWarnings(
            warnings,
            listOf(PileWarningKind.EXPLANATION)
        )
        assertEquals(listOf("settlement was not assessed: Es is not entered"), building)
        assertEquals(listOf("cap punching governs the thickness"), explanation)
    }

    @Test
    fun `a record carrying more kinds than warnings loses none of the warnings`() {
        // Drift in the other direction: kinds longer than warnings. The extra kinds describe nothing, and every warning
        // must still be printed - the rule iterates the warnings, so a surplus kind cannot hide one.
        val (building, explanation) = partitionPileWarnings(
            listOf("one"),
            listOf(PileWarningKind.EXPLANATION, PileWarningKind.BUILDING)
        )
        assertEquals(emptyList<String>(), building)
        assertEquals(listOf("one"), explanation)
    }

    @Test
    fun `an empty warning list partitions to two empty lists`() {
        val (building, explanation) = partitionPileWarnings(emptyList(), emptyList())
        assertEquals(emptyList<String>(), building)
        assertEquals(emptyList<String>(), explanation)
    }
}
