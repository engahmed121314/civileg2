// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * One input that has changed since the result on screen was computed.
 *
 * [label] is the page's own name for the field, because a marker that says "something changed" is a marker a reader
 * learns to ignore. The values are the two entered strings, not parsed numbers: the marker repeats what the engineer
 * typed, and [InputDrift.same] has already decided they mean different numbers.
 */
data class InputChange(val label: String, val was: String, val now: String)

/**
 * Which inputs have moved since a result was computed.
 *
 * A page that keeps its result on screen while the fields under it change is showing a number that no longer belongs
 * to what the reader sees. The fix is a marker, not a vanishing result: the engineer is usually editing a field to see
 * what happens, and a result that disappears punishes exactly that. So the result stays, the marker names what moved,
 * and only the export refuses.
 *
 * The comparison is numeric where both sides are numbers, which is the rule that keeps the marker honest. "5" typed
 * over "5.0" is the same slab, the same load and the same design; a flag that blocked an export for it would teach the
 * reader that the flag means nothing. Everything else is compared as trimmed text, so "ECP" against "ecp " is a
 * change and a trailing space is not.
 */
object InputDrift {

    /**
     * True when two entered values mean the same input.
     *
     * Numbers compare by value: 5, 5.0, " 5 " and "05.00" are one input. Text compares trimmed and case-sensitively,
     * because the codes this app carries ("ECP", "ACI", "SBC") are upper case by convention and a lower-case code is a
     * different string to every reader downstream. Empty and blank are the same absence.
     */
    fun same(was: String, now: String): Boolean {
        val a = was.trim()
        val b = now.trim()
        if (a == b) return true
        val x = a.toDoubleOrNull()
        val y = b.toDoubleOrNull()
        // Both parse: compare the numbers. One parses and the other does not: they are different inputs.
        return x != null && y != null && x == y
    }

    /**
     * Every input that has moved, in the order the page lists its fields.
     *
     * Keys are the page's field labels and both maps are the same fields in the same order, so the answer reads like
     * the input screen. A field present when the result was computed and absent now is a change, not a gap: the page
     * stopped saying what it said.
     */
    fun changes(was: Map<String, String>, now: Map<String, String>): List<InputChange> = buildList {
        for ((label, wasValue) in was) {
            val nowValue = now[label]
            if (nowValue == null || !same(wasValue, nowValue)) add(InputChange(label, wasValue, nowValue ?: ""))
        }
    }

    /**
     * One sentence naming what moved, for the marker and for the refusal the export gives.
     *
     * Empty when nothing has moved, so a caller can test the list rather than the string. Each change reads
     * "label: was -> now", and a long list is cut to the first three with a count, because a marker that fills the
     * screen is a marker nobody reads.
     */
    fun line(changes: List<InputChange>): String {
        if (changes.isEmpty()) return ""
        val shown = changes.take(3).joinToString("; ") { "${it.label}: ${it.was.ifBlank { "-" }} -> ${it.now.ifBlank { "-" }}" }
        val more = changes.size - 3
        return if (more > 0) "$shown; and $more more" else shown
    }
}
