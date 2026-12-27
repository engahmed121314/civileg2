// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize

/**
 * The steel-basis sentence that belongs beside a steel quantity: the same sentence the BOQ row and the report
 * results table carry, so a printed weight says what it is (a take-off from designed bars, or a ratio) wherever
 * the reader meets it. [en] is the single English source, the page's own *SteelBasis.NOTE; the Arabic screen
 * reads [arRes], which holds the same sentence in Arabic.
 */
@Composable
fun SteelBasisNote(en: String, arRes: Int, modifier: Modifier = Modifier) {
    AppText(
        text = if (isArabicUi()) stringResource(arRes) else en,
        fontSize = AppFontSize.Small,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}
