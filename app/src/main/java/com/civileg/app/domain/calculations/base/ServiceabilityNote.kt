// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The assessed state a serviceability note carries.
 *
 * Three outcomes are kept apart because they read alike and mean different things:
 * [EXEMPT] the code's deemed-to-satisfy route is met and nothing was calculated;
 * [CALCULATED] a value was computed and compared with a code limit;
 * [NOT_CALCULATED] the clause requires the check and this page did not settle it.
 * A sentence alone collapses all three, which is how a phrase scan of the notes came to stand in
 * for the assessment.
 */
enum class NoteState { EXEMPT, CALCULATED, NOT_CALCULATED }

/** Why a [NoteState.NOT_CALCULATED] note is open. [NO_PRINT] means no print of that code is held here. */
enum class NoteGap { NONE, MISSING_INPUT, METHOD_NOT_IMPLEMENTED, NO_PRINT }

/**
 * One serviceability note: the sentence a page prints, the state behind it, and the clauses it used.
 *
 * [clauses] is empty when the code's number is not established here; [site] names the caller so a
 * note whose clause is missing can be found without reading the text. Nothing is printed from
 * [clauses] that [text] does not also carry.
 */
data class ServiceabilityNote(
    val text: String,
    val state: NoteState,
    val clauses: List<String> = emptyList(),
    val value: Double? = null,
    val limit: Double? = null,
    val unit: String = "",
    val gap: NoteGap = NoteGap.NONE,
    val passes: Boolean? = null,
    val site: String = "",
    /** The same note in Arabic, when the page prints an Arabic twin. Empty when it does not. */
    val textAr: String = ""
) {
    /** True when the clause's requirement is settled: exempt, or calculated and within its limit. */
    val assessed: Boolean get() = state != NoteState.NOT_CALCULATED

    /** True only when nothing is left open and the outcome is not a failure. */
    val satisfied: Boolean get() = when (state) {
        NoteState.EXEMPT -> true
        NoteState.CALCULATED -> passes == true
        NoteState.NOT_CALCULATED -> false
    }

    /**
     * The one word a page prints for this state. It lives on the value so a step, a row and a note cannot
     * describe the same state with three different words, and so a page never decides the word itself.
     */
    val stateWord: String get() = when (state) {
        NoteState.EXEMPT -> "exempt"
        NoteState.CALCULATED -> "calculated"
        NoteState.NOT_CALCULATED -> "check required"
    }

    /** The clause a reader can check. Empty when no number is established for this code. */
    val clause: String get() = clauses.joinToString(", ")

    private fun sentence(): String =
        text.trim().replaceFirstChar { it.uppercase() }.trimEnd('.') + "."

    /**
     * The page line: what happened to the check, then the sentence that says why, with its clause.
     * A calculated value reads as a result; the other two read as a status.
     */
    /** The Arabic twin of [line], rendered from the same state. */
    fun lineAr(labelAr: String = "الترخيم"): String = if (textAr.isBlank()) line() else when (state) {
        NoteState.EXEMPT -> "$labelAr: الفحص معفى. ${textAr.trim()}"
        NoteState.CALCULATED -> "$labelAr: ${textAr.trim()}"
        NoteState.NOT_CALCULATED -> "$labelAr: الفحص مطلوب. ${textAr.trim()}"
    }

    fun line(label: String = "Deflection"): String = when (state) {
        NoteState.EXEMPT -> "$label: check exempt. ${sentence()}"
        NoteState.CALCULATED -> "$label: ${sentence()}"
        NoteState.NOT_CALCULATED -> "$label: check required. ${sentence()}"
    }
}
