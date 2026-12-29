package com.civileg.app.utils

/**
 * The colour an AutoCAD colour index paints as, for the indices this app writes on a sheet.
 *
 * The sheet's DXF already says, per entity, which index its colour is: `DxfExporter.header` writes group 62 with the
 * number `BarMarkColours` assigned, so the bar and its schedule row carry the same index. What the print never did was
 * read it - `DxfSheetView` painted every entity from its layer - so the screen and the DXF were two colour schemes that
 * happened to agree on nothing, and the day a mark changed colour only one of them would have changed.
 *
 * This is the missing half: the index resolved to the colour it means. It is a table of published values, not a choice
 * this app makes, which is why it lives beside the writer rather than in a palette.
 *
 * Twelve indices are written down here, and they are the ones two independent published tables agree on - the Open
 * Design Alliance's DWG colour table and the published ACI charts - for every index the palette uses except four.
 *
 * The four that are absent are 141, 151, 152 and 161, and their absence is deliberate. Every one of them is a tint row,
 * and the published tables disagree on how a tint is computed - one takes half of the base hue, the other two thirds:
 * 141 is 127,223,255 in one and 170,234,255 in the other, 151 is 127,191,255 against 170,212,255, 152 is 0,82,165
 * against 0,94,189, and 161 is 127,159,255 against 170,191,255. That is a documented ambiguity in the standard, not a
 * transcription error in either table, so the honest answer is to resolve nothing for those four until the office's own
 * CAD says which it shows. An entity with an index this table does not hold keeps the colour of its layer, which is
 * what every entity had before the marks were coloured: a mark that prints in its layer colour is a mark whose index
 * nobody has named yet, and that is visible on the sheet rather than hidden behind a guess.
 */
object DxfAciColour {

    /** A colour as the three channels a renderer needs. */
    data class Rgb(val red: Int, val green: Int, val blue: Int) {
        /** The same colour as a packed ARGB int, opaque. */
        val argb: Int get() = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    }

    /**
     * The indices this app writes, with the colour each one paints.
     *
     * 1 to 7 are the named colours and 8 is the grey the standard puts there; 10 to 60 are the first hue steps and
     * 140 and 160 the two unambiguous extended entries the palette uses.
     */
    private val TABLE: Map<Int, Rgb> = mapOf(
        1 to Rgb(255, 0, 0),        // red
        2 to Rgb(255, 255, 0),      // yellow
        3 to Rgb(0, 255, 0),        // green
        4 to Rgb(0, 255, 255),      // cyan - the office's lower reinforcement
        5 to Rgb(0, 0, 255),        // blue
        6 to Rgb(255, 0, 255),      // magenta - the office's upper reinforcement
        7 to Rgb(255, 255, 255),    // white
        8 to Rgb(128, 128, 128),    // grey
        10 to Rgb(255, 0, 0),
        20 to Rgb(255, 63, 0),
        30 to Rgb(255, 127, 0),
        40 to Rgb(255, 191, 0),
        50 to Rgb(255, 255, 0),
        60 to Rgb(191, 255, 0),
        140 to Rgb(0, 191, 255),
        160 to Rgb(0, 63, 255)
    )

    /** The colour [aci] paints, or null when this app has not been told what that index means. */
    fun rgb(aci: Int): Rgb? = TABLE[aci]

    /** The indices this table resolves, for a test to compare against the palette rather than against a comment. */
    val resolved: Set<Int> get() = TABLE.keys
}
