package com.civileg.app.domain.calculations.shearwall

import com.civileg.app.domain.ShearWallResult

/**
 * The lines a shear wall sheet carries that are not checks.
 *
 * The screen and the PDF show the search note beside the flexure row, where it can be read as the qualification of
 * that row. The DXF sheet prints every check name and value and nothing else, so on a wall whose vertical bars were
 * searched it printed a flexure row that passed by construction with no word about why it passed - a sheet telling a
 * reader the row passed without saying what it passed against. These lines travel with the sheet for that reason.
 *
 * They are built here, next to the engines, rather than at the drawing site, so the same sentence reaches every
 * surface that prints the summary and a test can hold it without an Android runtime.
 */
object ShearWallSheetNotes {

    /** The caveat the sheet carries when the distributed vertical bars were chosen by the demand search. */
    fun verticalSteelSearchCaveat(res: ShearWallResult): String? =
        if (res.verticalBarsSizedFromDemand == true) {
            "VERTICAL BARS: the least layout in the page's searched range that covers Mu, so the flexure row above is " +
                "that layout's own capacity and not an independent check of bars chosen elsewhere."
        } else {
            // Nothing to qualify: the bars are the minimum ratio, and the flexure row is a check of bars that were
            // not chosen to satisfy it.
            null
        }
}
