package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.JointLoadingType
import com.civileg.app.ui.components.AppText

/** Keep the only persistent text in the existing canvas hint slot. Details and actions sit behind !. */
@Composable
internal fun FrameReviewHint(label: String, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val help = stringResource(R.string.frame_review_help)
    Surface(color = colors.errorContainer, contentColor = colors.onErrorContainer, shape = MaterialTheme.shapes.small) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 9.dp)) {
            AppText(label, color = colors.onErrorContainer, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            TextButton(
                onClick = onOpen,
                modifier = Modifier.testTag("frame_settings_review_help").semantics { contentDescription = help }
            ) { AppText("!", color = colors.onErrorContainer, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
internal fun FrameSettingsReviewDialog(
    review: FrameSettingsCodec.Decoded?,
    fromDraft: Boolean,
    unreadableDraft: Boolean,
    remaining: List<String>,
    settings: FrameAnalysisSettings,
    onConfirm: (String) -> Unit,
    onClose: () -> Unit
) {
    val message = when {
        unreadableDraft -> R.string.frame_review_draft_unreadable_detail
        remaining.isEmpty() -> R.string.frame_review_fresh
        review?.hadBlock != false -> R.string.frame_review_partial
        fromDraft -> R.string.frame_review_legacy_draft
        else -> R.string.frame_review_legacy_project
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { AppText(stringResource(R.string.frame_review_help)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppText(stringResource(message))
                for (key in remaining) {
                    HorizontalDivider()
                    AppText(reviewLabel(key), fontWeight = FontWeight.Bold)
                    AppText(reviewValue(key, settings))
                    AppText(stringResource(if (review?.invalid?.contains(key) == true) R.string.frame_review_invalid else R.string.frame_review_missing))
                    TextButton(
                        onClick = { onConfirm(key) },
                        modifier = Modifier.testTag("frame_settings_review_confirm_$key")
                    ) { AppText(stringResource(R.string.frame_review_confirm_value)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { AppText(stringResource(R.string.close)) } }
    )
}

@Composable
private fun reviewLabel(key: String): String = when (key) {
    "designCode" -> stringResource(R.string.frame_review_code)
    "columnBracing" -> stringResource(R.string.frame_review_bracing_in)
    "columnBracingMinor" -> stringResource(R.string.frame_review_bracing_out)
    "includeSelfWeight" -> stringResource(R.string.frame_review_self_weight)
    "loadCombinations" -> stringResource(R.string.frame_review_combinations)
    "eSteel" -> stringResource(R.string.frame_review_steel_modulus)
    "jointLoadingType" -> stringResource(R.string.frame_joint_type_label)
    "jointTransverseBeams" -> stringResource(R.string.frame_review_joint_beams)
    "isPartOfSfrs" -> stringResource(R.string.frame_review_sfrs)
    "seismicSystemCode" -> stringResource(R.string.frame_review_seismic_system)
    else -> key
}

@Composable
private fun reviewValue(key: String, settings: FrameAnalysisSettings): String = when (key) {
    "designCode" -> settings.designCode.displayName
    "columnBracing", "columnBracingMinor" -> {
        val bracing = if (key == "columnBracing") settings.columnBracing else settings.columnBracingMinor
        stringResource(if (bracing == ColumnBracing.Braced) R.string.frame_slender_braced else R.string.frame_slender_unbraced)
    }
    "includeSelfWeight", "isPartOfSfrs" -> {
        val on = if (key == "includeSelfWeight") settings.includeSelfWeight else settings.isPartOfSfrs
        stringResource(if (on) R.string.frame_review_included else R.string.frame_review_excluded)
    }
    "loadCombinations" -> settings.loadCombinations.mapIndexed { i, combo ->
        "${i + 1}. " + listOf(combo.dlFactor, combo.llFactor, combo.wlFactor).joinToString(" / ") {
            it.toString().removeSuffix(".0")
        }
    }.joinToString("\n").ifBlank { stringResource(R.string.frame_review_no_value) }
    "eSteel" -> stringResource(R.string.frame_review_modulus_value, settings.eSteel.toString().removeSuffix(".0"))
    "jointLoadingType" -> stringResource(if (settings.jointLoadingType == JointLoadingType.TypeI) R.string.frame_joint_type_i else R.string.frame_joint_type_ii)
    "jointTransverseBeams" -> settings.jointTransverseBeams.map { beam ->
        if (beam.depthMm > 0) stringResource(R.string.frame_review_joint_beam, beam.nodeId, beam.count, beam.widthMm.toString().removeSuffix(".0"), beam.depthMm.toString().removeSuffix(".0"))
        else stringResource(R.string.frame_review_joint_beam_width, beam.nodeId, beam.count, beam.widthMm.toString().removeSuffix(".0"))
    }.joinToString("\n").ifBlank { stringResource(R.string.frame_review_no_value) }
    "seismicSystemCode" -> settings.seismicSystemCode.ifBlank { stringResource(R.string.frame_review_no_value) }
    else -> stringResource(R.string.frame_review_no_value)
}
