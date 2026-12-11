package com.civileg.app.domain.calculations.beam

/**
 * What the crack-width row computed, and what it left out, in the app's own words.
 *
 * This is not a clause: the crack-width clause has not been read against the print, so the row carries no citation
 * and no page locator. The sentence says what the check did - a service moment from the entered dead and live loads,
 * the reinforcement as provided - and the two things it does not model, so a number on the card is not read as more
 * than it is.
 */
object CrackWidthBasis {
    val NOTE: String =
        "Crack width is computed at the service moment from the entered dead and live loads, with the reinforcement " +
            "as provided. Long-term effects beyond the modular ratio, and the bar arrangement within the section, " +
            "are not included in the check."
}
