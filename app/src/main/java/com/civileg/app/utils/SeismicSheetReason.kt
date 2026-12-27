// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import androidx.annotation.StringRes
import com.civileg.app.R

/**
 * The line that names [this] missing piece to the engineer, in the language the app is running in.
 *
 * Each piece has its own string in both locales. There is no generic "export failed" wording for a result that
 * cannot be drawn: the engineer can act on a named piece and not on a failure.
 */
@StringRes
fun SeismicSheetPiece.reasonRes(): Int = when (this) {
    SeismicSheetPiece.BASE_SHEAR -> R.string.seismic_sheet_needs_base_shear
    SeismicSheetPiece.BUILDING_HEIGHT -> R.string.seismic_sheet_needs_building_height
    SeismicSheetPiece.STOREY_FORCES -> R.string.seismic_sheet_needs_storey_forces
    SeismicSheetPiece.SPECTRUM_POINTS -> R.string.seismic_sheet_needs_spectrum
}
