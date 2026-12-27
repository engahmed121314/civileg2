// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every catalogue item that prints an item number another item also prints says so on its row.
 *
 * The catalogue is a transcription of the tender workbook, so a repeated number is either the
 * workbook's or this transcription's, and only the workbook can say which item keeps it. Nothing here
 * corrects a number. The guard exists so that the repeat is visible on the row that carries it and so
 * that a new one cannot arrive unnoticed.
 */
class BoqCatalogueSourceNumberTest {

    /**
     * The repeats that were open when this guard went in: item 53, printed by b052 (a suspended
     * ceiling, m2) and b054 (a handrail, m).
     *
     * This set moves one way only: it may shrink, never grow. The assertion below is a subset check
     * rather than an equality, so fixing a repeat passes without editing this file, while a new
     * repeat that nobody recorded fails it. When a repeat is fixed its entry is deleted here, so the
     * record stays a count of what is actually open.
     */
    private val recordedRepeats = setOf("53")

    @Test
    fun noRepeatArrivesThatIsNotRecorded() {
        val unrecorded = BoqCatalogue.repeatedSourceNumbers - recordedRepeats
        assertEquals(
            "repeats that are not in the recorded set: " + unrecorded.sorted(),
            emptySet<String>(),
            unrecorded
        )
    }

    @Test
    fun everyItemPrintingARepeatedNumberCarriesTheFlag() {
        val repeated = BoqCatalogue.repeatedSourceNumbers
        val unflagged = BoqCatalogue.items.filter {
            it.sourceNo in repeated && it.dataIssue != DataIssue.SOURCE_NUMBER_REPEATED
        }
        assertEquals(
            "items printing a repeated number with no flag: " + unflagged.map { "${it.id}/${it.sourceNo}" },
            emptyList<CatalogueItem>(),
            unflagged
        )
    }

    @Test
    fun noItemIsFlaggedForARepeatItsNumberDoesNotHave() {
        // This is the other direction, and it is what takes the flags off when a repeat is fixed.
        val repeated = BoqCatalogue.repeatedSourceNumbers
        val wrong = BoqCatalogue.items.filter {
            it.sourceNo !in repeated && it.dataIssue == DataIssue.SOURCE_NUMBER_REPEATED
        }
        assertEquals(
            "items flagged as repeated whose number is unique: " + wrong.map { "${it.id}/${it.sourceNo}" },
            emptyList<CatalogueItem>(),
            wrong
        )
    }
}
