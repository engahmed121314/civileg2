package com.civileg.app.utils

/**
 * How wide a ruled text table's columns are, and how tall a cell's text may be drawn inside one.
 *
 * Two different questions, and they used to be answered by one number. How the table is *proportioned* is a
 * convention: every column's share is its longest cell measured at [ALLOCATION_ADVANCE] of the text height, and the
 * shares are scaled to the table's width. How wide a cell's text actually *draws* is a measurement of the sheet view's
 * own paint, and it is wider than the convention - a page artifact measured a header box of 1692 mm for 18 characters
 * at 130 mm, which is 0.723 of the height per character.
 *
 * [fitHeight] used the convention, so it believed a string that drew 93.5 mm past its column fitted inside it, and the
 * table's next column began underneath the end of the label. A measure cannot catch its own error: the height a cell
 * is set to has to be computed from the ink, not from the convention the columns were proportioned with.
 */
object DxfTableFit {

    /** The writer's allocation convention: a column's share is its longest cell at this advance. */
    const val ALLOCATION_ADVANCE = 0.62

    /**
     * How wide the sheet view draws a character, as a fraction of the text height. Measured off a page artifact
     * (beam page, 2 Jan): "Number of elements" drew a 1692 mm box at 130 mm for 18 characters - 0.723. It is a
     * property of the renderer's monospace paint at 1.2 x height, not a choice, so it is one number in one place.
     */
    const val INK_ADVANCE = 0.723

    /** A column carries this much of the text height beyond its longest cell, so cells do not touch the rules. */
    private const val CELL_PADDING = 1.4

    /** Text is drawn this far inside its column's left rule. */
    private const val INSET = 0.3

    /** And the fit keeps this much clear of the right rule, so the ink never reaches it. */
    private const val RIGHT_CLEARANCE = 0.6

    /** Each column's natural width in mm, from the longest line it must hold at [ALLOCATION_ADVANCE]. */
    fun naturalWidths(headerLines: List<List<String>>, rows: List<List<String>>, textHeightMm: Double): DoubleArray =
        DoubleArray(headerLines.size) { c ->
            val longest = (headerLines[c] + rows.map { it.getOrElse(c) { "" } }).maxOf { it.length }
            longest * ALLOCATION_ADVANCE * textHeightMm + textHeightMm * CELL_PADDING
        }

    /** The columns' widths in mm, the natural widths scaled to [totalWidthMm]. */
    fun columnWidths(
        headerLines: List<List<String>>,
        rows: List<List<String>>,
        textHeightMm: Double,
        totalWidthMm: Double
    ): DoubleArray {
        val natural = naturalWidths(headerLines, rows, textHeightMm)
        val sum = natural.sum().coerceAtLeast(1.0)
        return DoubleArray(natural.size) { natural[it] * totalWidthMm / sum }
    }

    /** Each column's left edge, the widths laid end to end from [x]. */
    fun columnOrigins(widths: DoubleArray, x: Double): DoubleArray =
        DoubleArray(widths.size).also { var cursor = x; for (c in widths.indices) { it[c] = cursor; cursor += widths[c] } }

    /**
     * The height a cell's text may be drawn at so the ink stays inside its column.
     *
     * The ink starts [INSET] of the text height inside the left rule and may not reach the right rule, so the width
     * it may occupy is the column less that inset and the clearance - and the height follows from [INK_ADVANCE],
     * which is what the renderer draws, not what the columns were proportioned with.
     */
    fun fitHeight(value: String, columnWidthMm: Double, textHeightMm: Double): Double =
        minOf(
            textHeightMm,
            (columnWidthMm - textHeightMm * (INSET + RIGHT_CLEARANCE)) /
                (value.length.coerceAtLeast(1) * INK_ADVANCE)
        )

    /** The width the ink takes at [INK_ADVANCE] when [value] is drawn at [heightMm]. */
    fun inkWidth(value: String, heightMm: Double): Double = value.length * heightMm * INK_ADVANCE

    /** Where the ink starts inside a column, in mm from its left rule. */
    fun inkInsetMm(textHeightMm: Double): Double = textHeightMm * INSET
}
