// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.utils.NumericText

/**
 * What the engineer typed into one grid field, read as the bays it states.
 *
 * The plan's axes come from his numbers, so this is where his keyboard meets the model. A bay list is typed on
 * the same phone, with the same keyboard, that types every other number in the app, and the app already has one
 * reading of a typed number: [NumericText]. This object adds the one thing a list needs and a single number does
 * not, which is where one bay ends and the next begins, and nothing else.
 *
 * A bay list is separated by a comma, by the Arabic comma an Arabic keyboard produces, or by a semicolon. Each
 * bay is then read by [NumericText], so Arabic-Indic digits (٥٠٠٠), the Arabic decimal separator (٥٫٥) and a
 * keyboard minus sign read exactly as they do in every other field. This page used to read the field with
 * `toDoubleOrNull` and split it on an ASCII comma, so an Arabic keyboard's `٥٠٠٠،٥٠٠٠` was refused as "spans must
 * be positive numbers" on a page that is drawn in Arabic.
 *
 * Nothing is guessed. A bay that cannot be read is named, and a bay that is a number but not a positive length is
 * named, so the field can say which one and place nothing. A bay of zero is refused rather than dropped: a dropped
 * bay silently shortens the grid by one bay, and every dimension and every area downstream would be measured
 * against a grid the engineer did not enter.
 *
 * Pure on purpose: no Compose and no Android type appears here, so the reading can be compiled and run on its own.
 */
object Plan2DGridInput {

    /** Why what was typed is, or is not, a list of bays. */
    sealed interface Read {
        /** The bays it states, in the order he typed them. */
        data class Ok(val spansMm: List<Double>) : Read

        /** Nothing but separators and spaces: the field is empty, which is a state, not a mistake. */
        object Blank : Read

        /** A bay that is not a number. [text] is that bay as he typed it, so the field can name it. */
        data class NotANumber(val text: String) : Read

        /** A bay that is a number but not a positive length: zero, or negative. */
        data class NotPositive(val text: String) : Read
    }

    /** What ends one bay and begins the next: the comma, the Arabic comma (U+060C), and the semicolon. */
    private val SEPARATORS = charArrayOf(',', '\u060C', ';')

    /**
     * The bays [raw] states, or why it does not state any.
     *
     * Empty pieces between separators are skipped, so a trailing comma or a space around a comma does not make the
     * field invalid; what is left must be one readable, positive length per bay.
     */
    fun read(raw: String): Read {
        val bays = raw.split(*SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        if (bays.isEmpty()) return Read.Blank
        val spans = ArrayList<Double>(bays.size)
        for (bay in bays) {
            val value = when (val read = NumericText.read(bay)) {
                is NumericText.Read.Ok -> read.value
                is NumericText.Read.Unreadable -> return Read.NotANumber(bay)
            }
            if (!(value > 0.0)) return Read.NotPositive(bay)
            spans += value
        }
        return Read.Ok(spans)
    }
}
