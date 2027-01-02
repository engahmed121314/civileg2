package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText

/**
 * The visible notice a reopened frame carries, so a verdict is never shown beside settings the record did not state
 * without saying so.
 *
 * The review machinery already existed in the view model - settingsReview, settingsReviewRemaining and
 * verdictTrusted - and nothing on the page read it: a record could reopen with every load-bearing setting at the app
 * default and the page said nothing. This is the sentence it says.
 */
@Composable
fun FrameSettingsNoticeBanner(
    kind: FrameSettingsNoticeKind,
    remaining: List<String>,
    modifier: Modifier = Modifier
) {
    if (kind == FrameSettingsNoticeKind.NONE) return
    val keys = remaining.joinToString(", ")
    val title = when (kind) {
        FrameSettingsNoticeKind.RESTORED ->
            if (remaining.isEmpty()) stringResource(R.string.frame_settings_restored_complete)
            else stringResource(R.string.frame_settings_restored_gaps, keys)
        FrameSettingsNoticeKind.LEGACY_RECORD -> stringResource(R.string.frame_settings_legacy_record, keys)
        FrameSettingsNoticeKind.NONE -> return
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("frame_settings_notice"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(12.dp)
        ) {
            AppText(title, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
