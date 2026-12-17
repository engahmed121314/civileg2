package com.civileg.app.utils

/**
 * How wide a string is on an exported sheet, in model units.
 *
 * The office's working text style is arial_5.ttf, a proportional face: `W` is more than three times as wide as `i`,
 * and a digit is wider than a space. The writers used to charge every character 0.62 of the text height, which is
 * under the real advance of most characters, so a column sized by that estimate is narrower than the string it holds
 * and the string runs into the column beside it. That is how the plan2d schedule came to print `Symbol (mm)` through
 * `A (mm)` and `Number of elements` through `total`: each header had a column the estimate said was wide enough.
 *
 * [ASCII] is the advance of each printable character in units of the text height, measured on the font the sheet is
 * drawn with. Summing it reproduces the measured width of every string on the plan2d drawing to within 0.04 mm over a
 * 7 m line, so a writer that asks this object cannot be surprised by the font. A character outside the table is
 * charged [FALLBACK], which is wider than any printable character in it, because a width this object does not know is
 * not a width to size a column by. `^` is charged that fallback too: its own measurement does not decompose, which
 * is a kerning artefact rather than a width, and no sheet in this app prints a caret.
 *
 * This is the sheet's font, not the on-screen estimate: the Compose drawings still wrap with their own factor for the
 * screen. Only the writers that produce the DXF and the PDF read this.
 */
object SheetTextMetrics {

    /** Advance of a character the table does not cover, in units of the text height. Wider than any ASCII advance. */
    const val FALLBACK = 1.25

    /** Advances for `' '` (32) through `'~'` (126), in units of the text height. */
    private val ASCII = doubleArrayOf(
        0.3918, 0.4943, 0.5673, 1.0342, 0.7850, 1.1728, 0.9625, 0.3389,
        0.4816, 0.4816, 0.6169, 1.0342, 0.3918, 0.4454, 0.3918, 0.4159,
        0.7850, 0.7850, 0.7850, 0.7850, 0.7850, 0.7850, 0.7850, 0.7850,
        0.7850, 0.7850, 0.4159, 0.4159, 1.0342, 1.0342, 1.0342, 0.6551,
        1.2344, 0.8439, 0.8466, 0.8620, 0.9504, 0.7796, 0.7100, 0.9565,
        0.9283, 0.3637, 0.3637, 0.8091, 0.6872, 1.0650, 0.9230, 0.9712,
        0.7441, 0.9712, 0.8573, 0.7837, 0.7535, 0.9035, 0.8439, 1.2204,
        0.8453, 0.7535, 0.8453, 0.4816, 0.4159, 0.4816, 1.2500, 0.6169,
        0.6169, 0.7562, 0.7837, 0.6785, 0.7837, 0.7595, 0.4340, 0.7837,
        0.7823, 0.3429, 0.3429, 0.7147, 0.3429, 1.2023, 0.7823, 0.7549,
        0.7837, 0.7837, 0.5070, 0.6430, 0.4836, 0.7823, 0.7301, 1.0094,
        0.7301, 0.7301, 0.6477, 0.7850, 0.4159, 0.7850, 1.0342
    )

    /** The advance of one character, in units of the text height. */
    fun advance(ch: Char): Double {
        val code = ch.code
        return if (code in 32..126) ASCII[code - 32] else FALLBACK
    }

    /**
     * The width of [text] at [height], in model units.
     *
     * Trailing spaces carry no ink and overlap nothing, so they are not charged: a cell padded with spaces is as wide
     * as the characters in it.
     */
    fun width(text: String, height: Double): Double {
        var w = 0.0
        var end = text.length
        while (end > 0 && text[end - 1] == ' ') end--
        for (i in 0 until end) w += advance(text[i])
        return w * height
    }

    /**
     * The largest height at or below [maxHeight] at which [text] fits in [available] width.
     *
     * Returned unchanged when the string already fits, so a column that is wide enough keeps the sheet's own text
     * size; a string that does not fit is set smaller rather than allowed to cross the rule beside it.
     */
    fun fitHeight(text: String, available: Double, maxHeight: Double): Double {
        val perHeight = width(text, 1.0)
        if (perHeight <= 0.0) return maxHeight
        return minOf(maxHeight, available / perHeight)
    }
}
