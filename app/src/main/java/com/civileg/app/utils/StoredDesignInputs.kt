// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.db.DesignType

/**
 * The inputs a saved design was computed from, as rows to show beside its saved result.
 *
 * The values are the saved bytes, named as they were stored, which is the same rule the stored result follows. Three
 * things are not passed through as they are, because each would read as something it is not:
 *
 * - the saved state words (assessment, verdict, status, safetyStatus) are left out. The stored-design page already
 *   states the saved state in the app's language through DesignAssessment, and printing COMPLETE / NOT_ASSESSED /
 *   UNSAFE beside it would be a second vocabulary for the same fact, in the wrong language.
 * - a key whose meaning changes with the page is qualified with the field it was saved from: a beam's "load" is the
 *   applied moment, a column's is the axial force, a footing's is the soil pressure. Without the qualifier the same
 *   row reads as three different quantities.
 * - the provenance keys read as a saved basis rather than as a finding. "indicative_ratio_not_designed_bars" is not a
 *   result; it is the page saying what its numbers are worth.
 *
 * A row with no saved inputs renders nothing: rows saved before the input block existed carry "{}" or an unreadable
 * string, and an empty table would look like a design computed from nothing.
 *
 * FRAME_ANALYSIS is left out on purpose: its settings block already has a reader, FrameAnalysisViewModel restores it
 * onto the frames page, and a second copy here would be a page duplicated.
 */
internal fun storedInputRows(type: DesignType, inputData: String, maxRows: Int = 400): List<Pair<String, String>> =
    when (val saved = savedInputs(type, inputData, maxRows)) {
        is SavedInputs.Rows -> saved.rows
        SavedInputs.None, SavedInputs.Unreadable -> emptyList()
    }

/**
 * What the row's input block turned out to be, because the three cases must not look the same on screen: a row with
 * nothing saved and a row whose saved inputs cannot be read both render no rows, and an engineer who saved a design
 * and then saw an empty section could not tell whether the inputs were never stored or were stored and lost.
 */
internal sealed interface SavedInputs {
    /** Nothing was saved: no block, a blank one, or a page that keeps its own inputs (a frame design). */
    data object None : SavedInputs

    /** A block is there and cannot be read. Something was saved; it is not readable now. */
    data object Unreadable : SavedInputs

    data class Rows(val rows: List<Pair<String, String>>) : SavedInputs
}

/** The saved inputs of a design, classified. The rules for each row are in [inputRowFor]. */
internal fun savedInputs(type: DesignType, inputData: String, maxRows: Int = 400): SavedInputs {
    if (type == DesignType.FRAME_ANALYSIS) return SavedInputs.None
    if (inputData.isBlank()) return SavedInputs.None
    val rows = flattenStoredResultKeyed(inputData, maxRows) ?: return SavedInputs.Unreadable
    val shown = rows.mapNotNull { (key, label, value) -> inputRowFor(type, key, label, value) }
    return if (shown.isEmpty()) SavedInputs.None else SavedInputs.Rows(shown)
}

/**
 * One saved input as the row to show, or null when it must not be shown. Split out from the walk so the three rules
 * above are decided in one place and can be checked without a JSON parser.
 */
internal fun inputRowFor(type: DesignType, key: String, label: String, value: String): Pair<String, String>? {
    val leaf = key.substringAfterLast(" / ").substringBefore(" [")
    if (leaf in STATE_WORDS_ALREADY_ON_THE_PAGE) return null
    val shown = when {
        qualifier(type, leaf) != null -> "$label (${qualifier(type, leaf)})"
        leaf in SAVED_BASIS_KEYS -> "$label (saved basis)"
        else -> label
    }
    return shown to value
}

/** The state words the stored-design page already states through DesignAssessment, so the inputs do not repeat them. */
private val STATE_WORDS_ALREADY_ON_THE_PAGE = setOf("assessment", "verdict", "status", "safetyStatus")

/** Keys whose value says what the saved numbers are worth, not what they are. */
private val SAVED_BASIS_KEYS = setOf(
    "steelBasis", "costBasis", "quantityScope", "weightBasis", "weightIsPartial", "weightIsApproximate",
    "costIssued", "designComplete", "fabricationScheduleAvailable", "quantitiesProvisional", "finalSteelKg",
    "notDesigned", "unassessed", "basisNotes", "qualificationNotes", "assessmentReasons"
)

/**
 * The field a key was saved from, where the same key carries a different quantity on another page. Each qualifier
 * names the source field in DesignRepository's save function; none of them supplies a unit the code does not state.
 */
private fun qualifier(type: DesignType, key: String): String? = when (type to key) {
    DesignType.FOOTING to "load" -> "saved field: soilPressure"
    DesignType.COLUMN to "load" -> "saved field: pu"
    DesignType.BEAM to "load" -> "saved field: appliedMoment"
    DesignType.SLAB to "load" -> "saved field: totalLoad"
    DesignType.BEAM to "span" -> "saved field: span"
    DesignType.STAIRCASE to "span" -> "saved field: span"
    DesignType.RETAINING_WALL to "baseThickness" -> "saved field: baseThicknessMm"
    DesignType.WATER_TANK to "baseThickness" -> "saved field: baseThickness"
    DesignType.WATER_TANK to "height" -> "tank wall height"
    DesignType.RETAINING_WALL to "height" -> "retaining height"
    DesignType.SEISMIC to "height" -> "building height"
    DesignType.SLAB to "unitPriceConcrete", DesignType.FLAT_SLAB to "unitPriceConcrete" -> "typed unit price"
    DesignType.SLAB to "unitPriceSteel", DesignType.FLAT_SLAB to "unitPriceSteel" -> "typed unit price"
    else -> null
}
