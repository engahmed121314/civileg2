// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The inputs a seismic result was computed from, captured with the result.
 *
 * The page keeps its result in Compose state and built its PDF's input block from the fields as they stood when the
 * export button was pressed. That block therefore described the fields, not the number: edit the weight after Solve
 * and the sheet printed the new weight beside the old base shear. Worse, the two values that decide the base shear
 * and cannot be read back off the result - the ECP spectrum column and the SBC Table 12-1 row - were not printed at
 * all, so a sheet could not be reproduced from the page that made it.
 *
 * Every field here is a value the page already holds at the moment it calculates. Nothing is re-derived, and nothing
 * is read from the screen at export time.
 */
data class SeismicInputsUsed(
    /** The code the result was computed to, as the page names it, e.g. "ECP 201". */
    val designCode: String,
    val totalWeightKn: Double,
    val numFloors: Int,
    val avgFloorHeightM: Double,
    val buildingHeightM: Double,
    /** ECP: the zone with its ag. SBC: Ss, S1 and TL as entered off the maps. */
    val hazardBasis: String,
    /** ECP: the soil class. SBC: the site class and the design category it produced. */
    val siteBasis: String,
    /** The importance factor the base shear used: ECP's typed I, or SBC's Ie from the risk category. */
    val importanceFactor: Double,
    /** The R the base shear was computed at, which is the 85% value where the detailing is not confirmed. */
    val responseModification: Double,
    /**
     * What chose R and the spectrum shape: the ECP spectrum column, or the SBC Table 12-1 row with its R. This is the
     * line that makes a default acceptable - the page keeps Type 1 for the ECP spectrum, so the sheet must say so.
     */
    val basis: String
)

/**
 * The input block of the seismic report, in the order the sheet reads it.
 *
 * A function of the captured input, so the block cannot describe fields the result was not computed from, and a test
 * can pin every line without a device.
 */
internal fun seismicReportInputs(inputs: SeismicInputsUsed): Map<String, String> = linkedMapOf(
    "Design Code" to inputs.designCode,
    "Total Seismic Weight (W)" to formatEn("%.1f", inputs.totalWeightKn) + " kN",
    "Number of Floors" to inputs.numFloors.toString(),
    "Average Floor Height" to formatEn("%.2f", inputs.avgFloorHeightM) + " m",
    "Building Height" to formatEn("%.2f", inputs.buildingHeightM) + " m",
    "Hazard" to inputs.hazardBasis,
    "Site / Soil" to inputs.siteBasis,
    "Importance Factor I" to formatEn("%.2f", inputs.importanceFactor),
    "Response Modification R" to formatEn("%.2f", inputs.responseModification),
    "Basis" to inputs.basis
)

/**
 * One line naming the values that produced the result, for the report's notes.
 *
 * The page prints its basis on the drawing already; this is the same statement in the report, so the PDF is not the
 * one surface that leaves the reader guessing which spectrum column or which Table 12-1 row the base shear came from.
 */
internal fun seismicInputsUsedLine(inputs: SeismicInputsUsed): String = buildString {
    append("Inputs used: ")
    append(inputs.designCode)
    append("; W = ").append(formatEn("%.1f", inputs.totalWeightKn)).append(" kN")
    append("; ").append(inputs.numFloors).append(" storeys at ")
    append(formatEn("%.2f", inputs.avgFloorHeightM)).append(" m, H = ")
    append(formatEn("%.2f", inputs.buildingHeightM)).append(" m")
    append("; ").append(inputs.hazardBasis)
    append("; ").append(inputs.siteBasis)
    append("; I = ").append(formatEn("%.2f", inputs.importanceFactor))
    append("; R = ").append(formatEn("%.2f", inputs.responseModification))
    append("; ").append(inputs.basis)
}

/**
 * Numbers in a report are ASCII and use a dot, whatever the UI language is (ADR-009). Locale.US by name rather than
 * the process default, so a device set to Arabic digits cannot change the characters in an exported sheet.
 */
private fun formatEn(pattern: String, value: Double): String =
    java.lang.String.format(java.util.Locale.US, pattern, value)
