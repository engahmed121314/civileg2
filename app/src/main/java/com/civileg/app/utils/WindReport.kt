package com.civileg.app.utils

/**
 * The result lines the wind report prints beside its numbers, in the order the sheet reads them.
 *
 * A function of its own, rather than a map built inside the export call, because the four basis lines are what tells a
 * reader what the numbers assume: the exposure the Kz values came from, the gust factor's basis, the roof Cp with the
 * row it was read at, and - the one that used to be missing - the shape basis of the wall coefficients. The page shows
 * that last line; the exported report did not, so a circular or L-shaped building left the app as a sheet that said
 * nothing about being analysed on rectangular coefficients.
 */
internal fun windReportResults(res: WindLoadResult): Map<String, String> = linkedMapOf(
    // First line, because every number under it was computed under this standard and a sheet read later has no
    // other way to know which code produced it.
    "Code Basis" to res.codeBasis,
    "Top Wind Pressure (p_z)" to "${"%.2f".format(res.designWindPressure)} kN/m²",
    "Total Base Shear (F_base)" to "${"%.1f".format(res.totalBaseShear)} kN",
    "Overturning Moment" to "${"%.1f".format(res.overturningMoment)} kN.m",
    "Gust Factor (G)" to "${"%.3f".format(res.gustFactor)}",
    "Gust Factor Basis" to res.gustFactorBasis,
    "Exposure" to res.exposureLabel,
    "Kz at Roof (Table 27-2)" to "${"%.2f".format(res.kzAtTop)}",
    "Kz Basis" to res.kzBasis,
    "Roof Cp Basis" to res.roofCpBasis,
    "Wall Cp Basis" to res.cpBasis
)
