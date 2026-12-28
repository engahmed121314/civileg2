package com.civileg.app.domain

/**
 * The pile sheet's subtitle: the pile type, the pile section, and how many piles there are.
 *
 * The section reads "Ø1000×15.0m" - a diameter, then the length in metres - and the count carries its own noun. The
 * sheet printed "1 piles" for a single pile, which is the first thing a reader sees on the report, and the section is
 * also the string the sheet-glyph checker has to read as a member section rather than as a bar callout that lost its
 * count. One spelling of both, so the report and the checker cannot drift apart.
 */
object PileSubtitleText {

    fun of(pileType: String, diameterMm: Double, lengthM: Double, count: Int): String {
        val noun = if (count == 1) "pile" else "piles"
        return "$pileType | \u00D8${diameterMm.toInt()}\u00D7${lengthM}m | $count $noun"
    }
}
