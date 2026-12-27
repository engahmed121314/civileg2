// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * Keeps dashed numeric references (clause numbers such as 6-7-3-2 and edition ranges such as
 * 203-2025) in the order they are written when they sit inside Arabic text.
 *
 * A reference typed inside a right-to-left run is resolved right-to-left by the platform shaper, so
 * "(6-7-3-2)" is drawn as "(2-3-7-6)" and "ECP 203-2025" as "ECP 2025-203". Wrapping the reference
 * in LEFT-TO-RIGHT MARK on both sides gives the digits a left-to-right island without moving
 * anything around them.
 *
 * The marks are invisible and carry no meaning for the reader: removing U+200E from a string this
 * object has processed returns exactly the string it started from, so no calculation, verdict, note
 * or number changes. This object is the single definition of that rule; nothing should hand-place
 * the marks.
 */
object ArabicClauseRefs {

    const val LRM: Char = '\u200e'

    private const val BIDI_CONTROLS = "\u200e\u200f\u2066\u2067\u2068\u2069"

    /** Characters that stay inside one left-to-right island around a reference. */
    private const val LATIN_SPAN =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 ()[]{}.,;:/-%&'\"·*+=<>_|\\\t"

    private val ARABIC = Regex("[\\u0600-\\u06FF]")

    private val REFERENCE = Regex("\\d+(?:-\\d+)+(?:-[A-Za-z])?")

    fun hasArabic(text: String): Boolean = ARABIC.containsMatchIn(text)

    fun references(text: String): List<String> = REFERENCE.findAll(text).map { it.value }.toList()

    /** True when the reference at [start, end) is already held in written order. */
    fun isProtected(text: String, start: Int, end: Int): Boolean {
        if (start > 0 && text[start - 1] in BIDI_CONTROLS) return true
        if (end < text.length && text[end] in BIDI_CONTROLS) return true
        var left = start
        while (left > 0 && text[left - 1] in LATIN_SPAN) left--
        var right = end
        while (right < text.length && text[right] in LATIN_SPAN) right++
        return left > 0 && right < text.length &&
            text[left - 1] in BIDI_CONTROLS && text[right] in BIDI_CONTROLS
    }

    /**
     * The note lines a surface prints, each with its references held in written order.
     *
     * This is the one place a note list is prepared for a reader, and both surfaces call it: the screen's formula
     * card and the PDF's note block. It has to be here rather than at the renderer because the PDF does no bidi work
     * at all - a mark that is not already in the string when iText receives it changes nothing on the sheet, while
     * Compose would have laid the line out correctly anyway. Isolating at the source means the phone and the sheet
     * read the same reference in the same order.
     */
    fun notes(lines: List<String>): List<String> = lines.map { isolate(it) }

    /**
     * Wraps every unprotected reference in [text] in LEFT-TO-RIGHT MARK.
     * Idempotent, and Latin-only text is returned untouched.
     */
    fun isolate(text: String): String {
        if (!hasArabic(text)) return text
        val out = StringBuilder(text.length + 16)
        var last = 0
        for (match in REFERENCE.findAll(text)) {
            val start = match.range.first
            val end = match.range.last + 1
            if (isProtected(text, start, end)) continue
            out.append(text, last, start).append(LRM).append(match.value).append(LRM)
            last = end
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /** References in [text] that are not yet held in written order. Empty means nothing to do. */
    fun unprotected(text: String): List<String> {
        if (!hasArabic(text)) return emptyList()
        return REFERENCE.findAll(text)
            .filterNot { isProtected(text, it.range.first, it.range.last + 1) }
            .map { it.value }
            .toList()
    }
}
