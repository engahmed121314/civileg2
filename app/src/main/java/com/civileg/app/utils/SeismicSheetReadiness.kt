package com.civileg.app.utils

/**
 * A piece of the seismic sheet that a result has to carry for the sheet to exist at all.
 *
 * The sheet is drawn from four things: the base shear, the building height, the storey forces and the design
 * spectrum. A result that lacks one of them has no sheet, and the export names the piece it lacks instead of
 * failing in general.
 */
enum class SeismicSheetPiece {
    BASE_SHEAR,
    BUILDING_HEIGHT,
    STOREY_FORCES,
    SPECTRUM_POINTS,
    /** The fundamental period T1 the header prints and the plot marks, and which the page no longer substitutes. */
    PERIOD,
    /** Sa(T1), read off the design spectrum at that period: absent when the period was not formed. */
    SPECTRAL_ACCEL_AT_T1
}

/**
 * The pieces [this] result is missing, in the order the sheet needs them. Empty means a sheet can be drawn.
 *
 * This is the one place the question is answered: [SeismicDxfSheet.build] refuses exactly when this list is not
 * empty, so the reason the export gives and the refusal itself cannot drift apart.
 */
fun SeismicSheetData.missingForSheet(): List<SeismicSheetPiece> {
    val missing = mutableListOf<SeismicSheetPiece>()
    if (!(baseShearKn > 0.0) || !baseShearKn.isFinite()) missing += SeismicSheetPiece.BASE_SHEAR
    if (!(buildingHeightM > 0.0) || !buildingHeightM.isFinite()) missing += SeismicSheetPiece.BUILDING_HEIGHT
    if (storeyForces.isEmpty()) missing += SeismicSheetPiece.STOREY_FORCES
    // The same test the plot itself applies: a point is drawable only with a positive, finite period and ordinate.
    val drawable = spectrum.any {
        it.period > 0.0 && it.spectralAcceleration > 0.0 && it.period.isFinite() && it.spectralAcceleration.isFinite()
    }
    if (!drawable) missing += SeismicSheetPiece.SPECTRUM_POINTS
    // The period and Sa(T1) are printed by the header and marked on the plot, and 0.0 is this data's "not formed":
    // a sheet that drew them from a substitute would print a number the engine never returned.
    if (!(fundamentalPeriodS > 0.0) || !fundamentalPeriodS.isFinite()) missing += SeismicSheetPiece.PERIOD
    if (!(spectralAccelAtT1G > 0.0) || !spectralAccelAtT1G.isFinite()) missing += SeismicSheetPiece.SPECTRAL_ACCEL_AT_T1
    return missing
}
