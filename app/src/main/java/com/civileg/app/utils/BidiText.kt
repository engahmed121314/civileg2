// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The one place a clause reference is made safe for a right-to-left line.
 *
 * A dashed reference stored in order prints reversed inside an Arabic sentence. UAX#9 rule W2 turns the ASCII digits
 * into Arabic numbers because the strong character before them is Arabic, and the hyphens between them are then
 * separators between Arabic numbers (CS), not European separators (ES), so they no longer join the digits into one
 * number run: each digit becomes its own run and the runs are placed right to left. (6-7-3-2) prints as (2-3-7-6).
 *
 * The fix is one character pair, not a rewrite: U+2066 LRI ... U+2069 PDI isolates the reference so the engines lay it
 * out in the order it is stored. The characters are invisible, carry no width and change no layout.
 *
 * What this deliberately does NOT touch:
 *  - a run that already carries an isolation or direction mark (the strings file's 109 hand-marked references keep
 *    printing exactly as they do today);
 *  - a date: "2025-12-24" has a four-digit segment, and a clause segment is never longer than three;
 *  - a dimension range: "300-400" and "1000-1200" have every segment at three digits or more, where a clause number
 *    is a small section number - "6-7-3-2", "4-11", "12-26" - and a reference whose every segment is 100 or more is a
 *    range, not a clause;
 *  - anything touching a decimal point: "0.5-1.0" is arithmetic, and the digits either side of the hyphen are part of
 *    two decimals rather than a reference.
 */
object BidiText {

    /** Characters that already decide the run's direction: LRM, LRI, RLI, FSI. */
    private val OPENERS = charArrayOf('\u200E', '\u2066', '\u2067', '\u2068')

    private const val LRI = '\u2066'
    private const val PDI = '\u2069'

    /**
     * A clause-reference shape: one to three digits per segment, two or more segments, not glued to a digit or a
     * decimal point on either side.
     */
        private val REFERENCE = Regex("""(?<![\d.\-])\d{1,3}(?:-\d{1,3})+(?![\d.])""")

    /** True when every segment is 100 or more, which makes the run a dimension range rather than a clause. */
    private fun isRange(value: String): Boolean =
        value.split('-').all { (it.toIntOrNull() ?: 0) >= 100 }

    /**
     * [text] with every clause reference isolated. Text with no hyphen, or with nothing that has a reference's shape,
     * is returned unchanged - the same instance, so a caller can compare identity to know nothing happened.
     */
    fun isolateReferences(text: String): String {
        if (text.indexOf('-') < 0) return text
        val matches = REFERENCE.findAll(text)
            .filterNot { isRange(it.value) }
            .filterNot { it.range.first > 0 && text[it.range.first - 1] in OPENERS }
            .toList()
        // Nothing left to mark - either there was no reference, or every one already carries a mark. The same instance
        // goes back in both cases, so a caller can compare identity to know the text was not touched.
        if (matches.isEmpty()) return text
        val out = StringBuilder(text.length + matches.size * 2)
        var last = 0
        for (m in matches) {
            val start = m.range.first
            val end = m.range.last + 1
            out.append(text, last, start)
            out.append(LRI).append(text, start, end).append(PDI)
            last = end
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /** True when [text] carries an isolation or direction mark, for a census that has to count what is still bare. */
    fun isMarked(text: String): Boolean = text.any { it in OPENERS || it == PDI }

    /**
     * [text] with every isolation and direction mark removed.
     *
     * The page dump is matched against the sentences a page declares, and a mark the composable added is not part of
     * the sentence: a contains-match on a dump that carries them turns a page printing the right line red. The strip
     * happens where the dump is taken, so the artifact shows the text a reader sees and the check compares sentences.
     */
    fun withoutMarks(text: String): String {
        if (!isMarked(text)) return text
        return text.filterNot { it in OPENERS || it == PDI }
    }
}
