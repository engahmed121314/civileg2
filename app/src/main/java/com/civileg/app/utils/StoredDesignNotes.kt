// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.json.JSONObject

/**
 * One saved note, with the two things a reader needs to judge it: whether it governed the result, and which language
 * the sentence was written in. A warning is not a label - it is the sentence that said what was wrong with the design -
 * so the stored page prints it in the language it was raised in and says which that is, rather than translating it
 * after the fact.
 */
internal data class SavedNote(val governing: Boolean, val isArabic: Boolean, val text: String)

/**
 * What the notes of a saved design turned out to be.
 *
 * The four cases are kept apart on purpose. A row saved before the notes were stored carries no note keys at all, and
 * that must not read as a design that raised no warnings; a row whose notes are there and empty did raise none; a row
 * that cannot be parsed is neither.
 */
internal sealed interface SavedNotes {
    /** No note fields in the row: saved before the notes were kept. Nothing is known, so nothing is claimed. */
    data object NotStored : SavedNotes

    /** A note field is there and the row cannot be parsed. */
    data object Unreadable : SavedNotes

    /** The note fields are there and empty: the design raised no warning. */
    data object NoneRaised : SavedNotes

    data class Notes(val notes: List<SavedNote>) : SavedNotes
}

/** The notes stored with a seismic row, governing first, in the order they were raised. */
internal fun savedNotes(resultsJson: String): SavedNotes {
    if (resultsJson.isBlank()) return SavedNotes.NotStored
    val obj = try {
        JSONObject(resultsJson)
    } catch (e: Exception) {
        return SavedNotes.Unreadable
    }
    val keys = listOf(GOVERNING_AR, GOVERNING_EN, WARNING_AR, WARNING_EN)
    if (keys.none { obj.has(it) }) return SavedNotes.NotStored
    val notes = ArrayList<SavedNote>()
    fun read(key: String, governing: Boolean, isArabic: Boolean) {
        val array = obj.optJSONArray(key) ?: return
        for (i in 0 until array.length()) {
            val text = array.optString(i, "")
            if (text.isNotBlank()) notes.add(SavedNote(governing, isArabic, text))
        }
    }
    read(GOVERNING_AR, governing = true, isArabic = true)
    read(GOVERNING_EN, governing = true, isArabic = false)
    read(WARNING_AR, governing = false, isArabic = true)
    read(WARNING_EN, governing = false, isArabic = false)
    return if (notes.isEmpty()) SavedNotes.NoneRaised else SavedNotes.Notes(notes)
}

/** The keys, spelled as SeismicDesign.Result and CalculatorEngine.SeismicResult spell them. */
private const val GOVERNING_AR = "governingWarnings"
private const val GOVERNING_EN = "governingWarningsEn"
private const val WARNING_AR = "warnings"
private const val WARNING_EN = "warningsEn"
