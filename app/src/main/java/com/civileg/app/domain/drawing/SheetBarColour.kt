package com.civileg.app.domain.drawing

/**
 * The colour a bar mark is drawn in: one colour per mark, the same colour on the bar, in its schedule row and in the
 * sheet's colour key, and the same in the DXF and on the print.
 *
 * The owner asked for this on 2026-12-19: every bar mark in its own colour, harmonised with the mark number in the
 * schedule, so a bar on the drawing can be traced to its row by colour alone.
 *
 * Two rules hold it together.
 *
 * Cool for bottom marks, warm for top marks. His office layer standard already sets lower reinforcement cyan and upper
 * magenta, and a reader who knows that convention should still read the face at a glance - so the four cool colours are
 * the bottom marks and the four warm ones the top marks, and cyan and magenta lead each group. Colour never replaces the
 * mark number: the number prints on the bar and in the row, because these sheets are also printed mono.
 *
 * The index is an AutoCAD Color Index, and its RGB is fixed by the table, not chosen: the print and the DXF have to be
 * the same colour, so the list is built from indices whose fixed RGB is the colour wanted rather than from an RGB
 * rounded to the nearest index. The head of each hue group in that table repeats the base hue - 10 is 1's red, 50 is
 * 2's yellow, 90 is 3's green, 130 is 4's cyan, 170 is 5's blue, 210 is 6's magenta - so two reasonable picks can print
 * identically and a key with two identical swatches is worse than no key. No pair from that alias set appears here, and
 * the test beside this file asserts it against the table rather than against a comment.
 */
object SheetBarColour {

    /** A mark's colour: the DXF colour index and the RGB it prints as. */
    data class MarkColour(val index: Int, val red: Int, val green: Int, val blue: Int, val name: String) {
        /** The same colour as a hex string, for a renderer that draws RGB rather than an index. */
        val hex: String get() = String.format(java.util.Locale.US, "#%02X%02X%02X", red, green, blue)
    }

    /** Bottom marks: the cool half, cyan first because the office layer standard puts lower reinforcement in cyan. */
    val COOL = listOf(
        MarkColour(4, 0, 255, 255, "cyan"),
        MarkColour(3, 0, 255, 0, "green"),
        MarkColour(110, 0, 255, 127, "spring green"),
        MarkColour(5, 0, 0, 255, "blue")
    )

    /** Top marks: the warm half, magenta first for the same reason. */
    val WARM = listOf(
        MarkColour(6, 255, 0, 255, "magenta"),
        MarkColour(1, 255, 0, 0, "red"),
        MarkColour(30, 255, 127, 0, "orange"),
        MarkColour(2, 255, 255, 0, "yellow")
    )

    /** Every colour the palette holds, cool then warm. */
    val ALL: List<MarkColour> get() = COOL + WARM

    /**
     * The colour for a mark.
     *
     * [ordinal] is the mark's position among the marks on the same face, counting from zero: the first bottom mark is
     * cyan, the second green, and so on, wrapping round the four. Wrapping repeats a colour on a sheet with more than
     * four marks on one face, which is why the mark number still prints - colour is the fast path, not the record.
     */
    fun forMark(ordinal: Int, top: Boolean): MarkColour {
        val group = if (top) WARM else COOL
        return group[((ordinal % group.size) + group.size) % group.size]
    }
}
