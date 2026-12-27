// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.trial

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.civileg.app.R

/** Shows the trial-ended notice whenever an export is refused. Place once near the app root. */
@Composable
fun TrialEndedHost() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { TrialQuota.ended.collect { shown = true } }
    if (shown) {
        AlertDialog(
            onDismissRequest = { shown = false },
            title = { Text(stringResource(R.string.trial_ended_title)) },
            text = { Text(stringResource(R.string.trial_ended_message)) },
            confirmButton = { TextButton(onClick = { shown = false }) { Text(stringResource(R.string.trial_ended_ok)) } }
        )
    }
}
