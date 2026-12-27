// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.editor

import androidx.compose.foundation.layout.Arrangement
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.civileg.app.ui.components.AppText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun StatusBar(
    cursorWorldX: Double,
    cursorWorldY: Double,
    mapper: CoordinateMapper,
    editorState: EditorState,
    nodesCount: Int,
    membersCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppText(
                text = "X: ${String.format(Locale.ROOT, "%.3f", cursorWorldX)} m  Y: ${String.format(Locale.ROOT, "%.3f", cursorWorldY)} m",
                style = MaterialTheme.typography.labelSmall
            )
            val gridLabel = if (mapper.gridSpacing < 1.0) {
                "${(mapper.gridSpacing * 1000).toInt()} mm"
            } else {
                "${mapper.gridSpacing} m"
            }
            AppText(
                text = stringResource(R.string.ed_status_zoom, String.format(Locale.ROOT, "%.1f", mapper.cameraScale), gridLabel),
                style = MaterialTheme.typography.labelSmall
            )
            AppText(
                text = stringResource(R.string.ed_status_counts, nodesCount, membersCount, editorState.activeTool.displayName),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
