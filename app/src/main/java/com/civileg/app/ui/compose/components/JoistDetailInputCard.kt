// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.civileg.app.domain.calculations.utils.JoistDetailCase
import com.civileg.app.domain.calculations.utils.JoistDetailDraft
import com.civileg.app.ui.components.AppText

/** Explicit inputs for the bounded joist review. No preselected assumptions. */
@Composable
fun JoistDetailInputCard(draft: JoistDetailDraft, onChange: (JoistDetailDraft) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppText(stringResource(R.string.hordi_jc_title))
            AppText(stringResource(R.string.hordi_jc_note))
            val fields = listOf("ribCount", "flangeWidth", "leftWidth", "rightWidth", "leftMoment", "rightMoment", "leftAnchorage", "rightAnchorage", "deadLoad", "liveLoad", "serviceMoment", "sustainedFraction", "duration", "partitionTime", "linkDiameter", "aggregate", "mainDiameter", "barCount", "stockLength", "leftSolid", "rightSolid")
            fields.forEach { key ->
                PremiumInputField(draft.values[key].orEmpty(), joistLabel(key),
                    { onChange(draft.copy(values = draft.values + (key to it))) }, modifier = Modifier.fillMaxWidth())
            }
            ReviewChoice(stringResource(R.string.hordi_jc_left_restraint), draft.leftRestraint,
                JoistDetailCase.Restraint.entries) { onChange(draft.copy(leftRestraint = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_right_restraint), draft.rightRestraint,
                JoistDetailCase.Restraint.entries) { onChange(draft.copy(rightRestraint = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_left_material), draft.leftMaterial,
                JoistDetailCase.SupportMaterial.entries) { onChange(draft.copy(leftMaterial = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_right_material), draft.rightMaterial,
                JoistDetailCase.SupportMaterial.entries) { onChange(draft.copy(rightMaterial = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_exposure), draft.exposure,
                JoistDetailCase.Exposure.entries) { onChange(draft.copy(exposure = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_uniform), draft.uniformlyDistributed,
                listOf(true, false)) { onChange(draft.copy(uniformlyDistributed = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_seismic), draft.seismicRequired,
                listOf(true, false)) { onChange(draft.copy(seismicRequired = it)) }
            ReviewChoice(stringResource(R.string.hordi_jc_partitions), draft.sensitivePartitions,
                listOf(true, false)) { onChange(draft.copy(sensitivePartitions = it)) }
        }
    }
}

@Composable
private fun <T> ReviewChoice(label: String, selected: T?, options: List<T>, onChange: (T) -> Unit) {
    Column {
        AppText(label)
        options.forEach { option ->
            FilterChip(selected = selected == option, onClick = { onChange(option) },
                label = { AppText(when (option) { true -> stringResource(R.string.hordi_jc_yes); false -> stringResource(R.string.hordi_jc_no)
                    is JoistDetailCase.Restraint -> joistChip("r", option.name)
                    is JoistDetailCase.SupportMaterial -> joistChip("m", option.name)
                    is JoistDetailCase.Exposure -> joistChip("e", option.name)
                    else -> option.toString() }) })
        }
    }
}

@Composable
private fun joistLabel(key: String): String = stringResource(when (key) {
    "ribCount" -> R.string.hordi_jc_ribCount
    "flangeWidth" -> R.string.hordi_jc_flangeWidth
    "leftWidth" -> R.string.hordi_jc_leftWidth
    "rightWidth" -> R.string.hordi_jc_rightWidth
    "leftMoment" -> R.string.hordi_jc_leftMoment
    "rightMoment" -> R.string.hordi_jc_rightMoment
    "leftAnchorage" -> R.string.hordi_jc_leftAnchorage
    "rightAnchorage" -> R.string.hordi_jc_rightAnchorage
    "deadLoad" -> R.string.hordi_jc_deadLoad
    "liveLoad" -> R.string.hordi_jc_liveLoad
    "serviceMoment" -> R.string.hordi_jc_serviceMoment
    "sustainedFraction" -> R.string.hordi_jc_sustainedFraction
    "duration" -> R.string.hordi_jc_duration
    "partitionTime" -> R.string.hordi_jc_partitionTime
    "linkDiameter" -> R.string.hordi_jc_linkDiameter
    "aggregate" -> R.string.hordi_jc_aggregate
    "mainDiameter" -> R.string.hordi_jc_mainDiameter
    "barCount" -> R.string.hordi_jc_barCount
    "stockLength" -> R.string.hordi_jc_stockLength
    "leftSolid" -> R.string.hordi_jc_leftSolid
    "rightSolid" -> R.string.hordi_jc_rightSolid
    else -> error("unknown joist field $key")
})

@Composable
private fun joistChip(group: String, name: String): String = stringResource(when ("$group:$name") {
    "r:SIMPLE" -> R.string.hordi_jc_r_SIMPLE
    "r:CONTINUOUS" -> R.string.hordi_jc_r_CONTINUOUS
    "r:FIXED" -> R.string.hordi_jc_r_FIXED
    "r:FREE" -> R.string.hordi_jc_r_FREE
    "m:CONCRETE" -> R.string.hordi_jc_m_CONCRETE
    "m:MASONRY" -> R.string.hordi_jc_m_MASONRY
    "m:OTHER" -> R.string.hordi_jc_m_OTHER
    "e:PROTECTED_INTERIOR" -> R.string.hordi_jc_e_PROTECTED_INTERIOR
    "e:UNPROTECTED" -> R.string.hordi_jc_e_UNPROTECTED
    "e:HARMFUL" -> R.string.hordi_jc_e_HARMFUL
    "e:CORROSIVE" -> R.string.hordi_jc_e_CORROSIVE
    else -> error("unknown joist option $group:$name")
})
