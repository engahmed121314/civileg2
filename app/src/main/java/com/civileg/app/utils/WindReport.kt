// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

/**
 * The inputs the result was computed from, as the report prints them.
 *
 * A function of the input, not a map built from the live fields at export time. The export used to call the page's
 * own input builder when the user pressed the button: a field edited after Solve re-labelled a result it had not
 * produced, and a field cleared after Solve made the export throw inside its catch and come back as no file at all.
 * The input that produced the result is captured with the result (WindLoadViewModel.lastInput) and read from there.
 *
 * The opening line carries the GCpi straight from SbcWind301, the constant the engine multiplies by, so the sheet
 * cannot print one coefficient while the pressure used another.
 */
internal fun windReportInputs(input: WindLoadInput): Map<String, String> = linkedMapOf(
    "Basic Wind Speed (V)" to "${input.basicWindSpeed} m/s",
    "Building Height (H)" to "${input.buildingHeight} m",
    "Building Width (B)" to "${input.buildingWidth} m",
    "Building Depth (L)" to "${input.buildingDepth} m",
    "Terrain Category" to input.terrainCategory.name,
    "Topography Factor (Kzt)" to "${input.topographyFactor}",
    "Windward Openings" to windOpeningStateLine(input.openingsInWindward)
)

/** The two enclosure states of SBC 301 Table 26-3, with the coefficient the engine applied. */
internal fun windOpeningStateLine(openingsInWindward: Boolean): String = if (openingsInWindward)
    "Partially enclosed (GCpi ${SbcWind301.GCPI_PARTIALLY_ENCLOSED})"
else
    "Enclosed (GCpi ${SbcWind301.GCPI_ENCLOSED})"

/**
 * One line on the result naming every value that produced it: speed, the terrain and the exposure it maps to, Kzt,
 * the enclosure state, the geometry, the storey count and which gust basis ran.
 *
 * The page shows its fields above the result, but a field edited after Solve no longer describes the number on
 * screen. This line is the result speaking for itself, and it reads the same input the exporters read.
 */
internal fun windInputsUsedLine(input: WindLoadInput): String {
    val exposure = windExposureFor(input.terrainCategory)
    val gustBasis = if (input.isFlexibleStructure)
        java.lang.String.format(
            java.util.Locale.US,
            "flexible, n1 = %.2f Hz, damping = %.3f",
            input.naturalFrequency, input.dampingRatio
        )
    else "rigid"
    return java.lang.String.format(
        java.util.Locale.US,
        "Inputs used: V = %.1f m/s; %s, exposure %s; Kzt = %.2f; %s; h = %.1f m, b = %.1f m, d = %.1f m, %d storeys; %s",
        input.basicWindSpeed,
        input.terrainCategory.label,
        exposure.label,
        input.topographyFactor,
        windOpeningStateLine(input.openingsInWindward),
        input.buildingHeight,
        input.buildingWidth,
        input.buildingDepth,
        input.numberOfFloors,
        gustBasis
    )
}
