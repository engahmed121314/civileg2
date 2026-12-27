// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.ecp.CombinedFootingResult

/**
 * The combined footing page's typed fields and its result.
 *
 * Declared here, in its own file, when CombinedFootingViewModel was deleted: the save shape and its tests build this
 * type, so the type outlived the view model that used to declare it. Moving it is the whole of that change - the
 * fields, their defaults and the comments explaining them are the ones the page has always had.
 */
data class CombinedFootingUiState(
    // Column loads
    val p1: String = "1500",               // kN - column 1 axial load
    val p2: String = "2000",               // kN - column 2 axial load
    // The service load under each column, kN, as entered. Blank on purpose: the design cannot recover it from p1 and
    // p2 without assuming the dead-to-live ratio, which is the assumption these fields exist to remove.
    val ps1: String = "",
    val ps2: String = "",
    // Column dimensions
    val col1Width: String = "400",         // mm
    val col1Depth: String = "400",         // mm
    val col2Width: String = "400",         // mm
    val col2Depth: String = "400",         // mm
    // Geometry
    val distanceBetweenColumns: String = "5000",  // mm
    val soilBearingCapacity: String = "200",      // kN/m2
    val footingThickness: String = "500",         // mm
    // Materials
    val fcu: String = "25",                // MPa
    val fy: String = "360",                // MPa
    val cover: String = "75",              // mm
    // Code
    val designCode: String = "ECP",
    // Results
    val result: CombinedFootingResult? = null,
    val footingDesignResult: com.civileg.app.domain.calculations.base.FootingDesignResult? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
)
