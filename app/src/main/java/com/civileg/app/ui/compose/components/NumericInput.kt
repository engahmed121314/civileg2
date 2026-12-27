// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import com.civileg.app.utils.NumericText

/**
 * Normalizes what a user types into a numeric field: Arabic-Indic and Extended Arabic-Indic digits become Western
 * digits, and the Arabic decimal separator and the keyboard's minus sign become their Latin forms. Nothing else is
 * changed, so invalid text stays invalid and is reported by the validator, never silently fixed.
 *
 * The map is [NumericText.digitsToLatin], and the reading is [NumericText.read]. This function used to carry a rule of
 * its own: a single comma with no dot became a decimal point, so 1,5 turned into 1.5 under the cursor and a grouped
 * 1,250 was read as 1.25. A field must not decide that a separator is a decimal point - it is now left as typed and
 * the reading refuses it - so the rule is gone and there is one map for the whole app.
 */
internal fun normalizeNumericInput(raw: String): String = NumericText.digitsToLatin(raw)
