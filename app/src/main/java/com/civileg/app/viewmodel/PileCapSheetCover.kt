package com.civileg.app.viewmodel

/**
 * The cover the pile cap sheet is drawn at, and the sentence that says where it came from.
 *
 * The sheet was handed a literal 75 mm at its one call site, while the cap engines design on `input.capConcreteCover`
 * (ECP, ACI and SBC lanes alike). 75 is the app's cast-against-ground value, and it happens to equal the page's default,
 * which is why the literal looked harmless: on a cap designed at 50 or 60 it printed a bar layout 25 mm out, on the
 * document a fabricator bends from.
 *
 * [com.civileg.app.domain.PileDesignResult.capCoverMm] now carries the cover the design used, and 0 means the record does
 * not state one. 0 is not 75: a record that carries no cover is drawn at the app's value and the sheet says so, rather
 * than presenting that value as the design's.
 */
internal data class PileCapSheetCover(val coverMm: Double, val note: String?)

/** The app's cover for concrete cast against ground, the value a record with no cover is drawn at. */
private const val APP_CAST_AGAINST_GROUND_MM = 75.0

internal fun pileCapSheetCover(capCoverMm: Double): PileCapSheetCover =
    if (capCoverMm > 0.0) {
        PileCapSheetCover(capCoverMm, null)
    } else {
        PileCapSheetCover(
            APP_CAST_AGAINST_GROUND_MM,
            "CAP COVER: NOT RECORDED IN THIS DESIGN - DRAWN AT THE APP'S " +
                APP_CAST_AGAINST_GROUND_MM.toInt() + " mm CAST-AGAINST-GROUND VALUE, NOT AT A COVER THE DESIGN USED."
        )
    }
