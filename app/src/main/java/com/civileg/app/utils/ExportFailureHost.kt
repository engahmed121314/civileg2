package com.civileg.app.utils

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

/** Shows a dialog whenever an export fails to produce its report. Place once near the app root, like TrialEndedHost. */
@Composable
fun ExportFailureHost() {
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { ExportFailures.failed.collect { message = it } }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text(stringResource(R.string.export_failed_title)) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.export_failed_ok)) } }
        )
    }
}
