package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.SecondarySlabDistribution
import com.civileg.app.domain.entities.SecondarySlabSides
import com.civileg.app.domain.entities.TransverseSecondaryBeam
import com.civileg.app.domain.modeler.TransverseBeamLoadTransfer
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.WrappingChipRow
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.utils.ArabicClauseRefs
import com.civileg.app.viewmodel.FrameAnalysisViewModel
import com.civileg.app.viewmodel.secondaryBeamMessage

@Composable
internal fun SecondaryBeamList(nodes: List<FrameNode>, members: List<FrameMember>, viewModel: FrameAnalysisViewModel) {
    val beams by viewModel.secondaryBeams.observeAsState(emptyList())
    val settings by viewModel.settings.observeAsState(FrameAnalysisSettings())
    var editing by remember { mutableStateOf<TransverseSecondaryBeam?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            AppButton(
                label = stringResource(R.string.frame_secondary_add),
                onClick = { editing = TransverseSecondaryBeam() },
                testTag = "frame_secondary_add"
            )
        }
        if (beams.isEmpty()) item { AppText(stringResource(R.string.frame_secondary_none)) }
        items(beams, key = { checkNotNull(it.id) }) { beam ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    AppText(stringResource(R.string.frame_secondary_name, beam.id ?: 0), fontWeight = FontWeight.Bold)
                    // Lazy rows can compose after the list changes. Resolve the beam in this row, not a separate
                    // remembered map that may still represent the list from before Save.
                    when (val result = TransverseBeamLoadTransfer.resolve(beam, nodes, members, settings.designCode)) {
                        is TransverseBeamLoadTransfer.Result.Resolved -> {
                            AppText(stringResource(R.string.frame_secondary_summary, result.drawingLoad.memberId, result.drawingLoad.position, checkNotNull(beam.baySpacingM)))
                            SecondaryBeamReadout(result)
                        }
                        is TransverseBeamLoadTransfer.Result.Rejected ->
                            AppText(result.issue.secondaryBeamMessage(LocalContext.current.resources), color = MaterialTheme.colorScheme.error)
                    }
                    WrappingChipRow {
                        AppButton(
                            label = stringResource(R.string.frame_secondary_edit), onClick = { editing = beam },
                            style = AppButtonStyle.Text, fillMaxWidth = false
                        )
                        AppButton(
                            label = stringResource(R.string.delete), onClick = { viewModel.removeSecondaryBeam(beam.id) },
                            style = AppButtonStyle.Text, fillMaxWidth = false
                        )
                    }
                }
            }
        }
    }
    editing?.let { beam ->
        SecondaryBeamEditor(beam, nodes, members, settings.designCode, viewModel, onDismiss = { editing = null })
    }
}

@Composable
internal fun SecondaryBeamEditor(
    initial: TransverseSecondaryBeam,
    nodes: List<FrameNode>,
    members: List<FrameMember>,
    designCode: DesignCode,
    viewModel: FrameAnalysisViewModel,
    onDismiss: () -> Unit
) {
    var memberId by rememberSaveable(initial) { mutableStateOf(initial.memberId) }
    var position by rememberSaveable(initial) { mutableStateOf(initial.positionM?.toString().orEmpty()) }
    var spacing by rememberSaveable(initial) { mutableStateOf(initial.baySpacingM?.toString().orEmpty()) }
    var slabWidth by rememberSaveable(initial) { mutableStateOf(initial.slabWidthM?.toString().orEmpty()) }
    var sectionWidth by rememberSaveable(initial) { mutableStateOf(initial.widthMm?.toString().orEmpty()) }
    var netDepth by rememberSaveable(initial) { mutableStateOf(initial.netDepthMm?.toString().orEmpty()) }
    var dead by rememberSaveable(initial) { mutableStateOf(initial.deadSlabKNm2?.toString().orEmpty()) }
    var live by rememberSaveable(initial) { mutableStateOf(initial.liveSlabKNm2?.toString().orEmpty()) }
    var distribution by rememberSaveable(initial) { mutableStateOf(initial.distribution) }
    var sides by rememberSaveable(initial) { mutableStateOf(initial.slabSides) }
    var memberMenu by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<TransverseBeamLoadTransfer.Issue?>(null) }
    val nodeById = remember(nodes) { nodes.associateBy { it.id } }
    val choices = remember(members, nodeById) {
        members.filter { member ->
            val i = nodeById[member.nodeI]
            val j = nodeById[member.nodeJ]
            i != null && j != null && i.y == j.y && i.x != j.x && member.memberType == FrameMemberType.Beam
        }.sortedBy { it.id }
    }
    val twoWay = distribution == SecondarySlabDistribution.TwoWayEcp
    val beam = TransverseSecondaryBeam(
        id = initial.id, memberId = memberId, positionM = FormValidator.parseNumber(position),
        baySpacingM = FormValidator.parseNumber(spacing), slabWidthM = FormValidator.parseNumber(slabWidth),
        widthMm = FormValidator.parseNumber(sectionWidth), netDepthMm = FormValidator.parseNumber(netDepth),
        deadSlabKNm2 = FormValidator.parseNumber(dead), liveSlabKNm2 = FormValidator.parseNumber(live),
        distribution = distribution, slabSides = sides
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(stringResource(if (initial.id == null) R.string.frame_secondary_add else R.string.frame_secondary_edit)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Remains visible when the incomplete field is above or below the current scroll position.
                issue?.let { AppText(it.secondaryBeamMessage(LocalContext.current.resources), color = MaterialTheme.colorScheme.error) }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppText(stringResource(R.string.frame_secondary_assumption))
                    Box {
                        val selected = choices.firstOrNull { it.id == memberId }
                        AppButton(
                            label = if (selected == null) stringResource(R.string.frame_secondary_member) else memberOption(selected, nodes),
                            style = AppButtonStyle.Outline,
                            enabled = choices.isNotEmpty(),
                            onClick = { memberMenu = true }
                        )
                        DropdownMenu(
                            expanded = memberMenu, onDismissRequest = { memberMenu = false },
                            modifier = Modifier.testTag("frame_secondary_receiver_menu")
                        ) {
                            choices.forEach { candidate ->
                                DropdownMenuItem(
                                    modifier = Modifier.testTag("frame_secondary_receiver_${candidate.id}"),
                                    text = { AppText(memberOption(candidate, nodes)) },
                                    onClick = { memberMenu = false; memberId = candidate.id }
                                )
                            }
                        }
                    }
                    if (choices.isEmpty()) AppText(stringResource(R.string.frame_secondary_error_member))
                    SecondaryNumber(position, { position = it }, R.string.frame_secondary_position)
                    SecondaryNumber(spacing, { spacing = it }, R.string.frame_secondary_spacing)
                    WrappingChipRow {
                        FilterChip(
                            selected = distribution == SecondarySlabDistribution.OneWay,
                            onClick = { distribution = SecondarySlabDistribution.OneWay },
                            label = { AppText(stringResource(R.string.frame_secondary_one_way)) }
                        )
                        FilterChip(
                            selected = twoWay, enabled = designCode == DesignCode.ECP,
                            modifier = Modifier.testTag("frame_secondary_mode_two_way"),
                            onClick = { distribution = SecondarySlabDistribution.TwoWayEcp },
                            label = { AppText(stringResource(R.string.frame_secondary_two_way)) }
                        )
                    }
                    if (twoWay) AppText(ArabicClauseRefs.isolate(stringResource(
                        R.string.frame_secondary_two_way_note,
                        TransverseBeamLoadTransfer.ECP_CLAUSE,
                        TransverseBeamLoadTransfer.ECP_FIGURE,
                        TransverseBeamLoadTransfer.ECP_TABLE
                    )))
                    WrappingChipRow {
                        FilterChip(
                            modifier = Modifier.testTag("frame_secondary_side_edge"),
                            selected = sides == SecondarySlabSides.Edge, onClick = { sides = SecondarySlabSides.Edge },
                            label = { AppText(stringResource(R.string.frame_secondary_edge)) }
                        )
                        FilterChip(
                            selected = sides == SecondarySlabSides.Interior, onClick = { sides = SecondarySlabSides.Interior },
                            label = { AppText(stringResource(R.string.frame_secondary_interior)) }
                        )
                    }
                    SecondaryNumber(slabWidth, { slabWidth = it }, if (twoWay) R.string.frame_secondary_width_two else R.string.frame_secondary_width_one)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecondaryNumber(sectionWidth, { sectionWidth = it }, R.string.frame_secondary_section_width, Modifier.weight(1f))
                        SecondaryNumber(netDepth, { netDepth = it }, R.string.frame_secondary_section_depth, Modifier.weight(1f))
                    }
                    AppText(stringResource(R.string.frame_secondary_section_note))
                    SecondaryNumber(dead, { dead = it }, R.string.frame_secondary_dead)
                    SecondaryNumber(live, { live = it }, R.string.frame_secondary_live)
                    val preview = remember(beam, nodes, members, designCode) {
                        TransverseBeamLoadTransfer.resolve(beam, nodes, members, designCode)
                    }
                    if (preview is TransverseBeamLoadTransfer.Result.Resolved) SecondaryBeamReadout(preview)
                }
            }
        },
        confirmButton = {
            AppButton(
                label = stringResource(R.string.save), style = AppButtonStyle.Text, fillMaxWidth = false,
                onClick = { issue = viewModel.upsertSecondaryBeam(beam); if (issue == null) onDismiss() },
                testTag = "frame_secondary_save"
            )
        },
        dismissButton = {
            AppButton(label = stringResource(R.string.cancel), onClick = onDismiss, style = AppButtonStyle.Text, fillMaxWidth = false)
        }
    )
}

@Composable
private fun memberOption(member: FrameMember, nodes: List<FrameNode>) =
    stringResource(R.string.frame_secondary_member_option, member.id, member.nodeI.toString(), member.nodeJ.toString(), member.getLength(nodes))

@Composable
private fun SecondaryNumber(value: String, onChange: (String) -> Unit, label: Int, modifier: Modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier.testTag("frame_secondary_field_$label"), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = { AppText(stringResource(label)) }
    )
}

@Composable
private fun SecondaryBeamReadout(result: TransverseBeamLoadTransfer.Result.Resolved) {
    AppText(stringResource(R.string.frame_secondary_reaction, result.deadReactionKN, result.liveReactionKN))
    result.coefficients?.let {
        AppText(ArabicClauseRefs.isolate(stringResource(
            R.string.frame_secondary_coeff, TransverseBeamLoadTransfer.ECP_TABLE, it.alpha, it.beta
        )))
        AppText(stringResource(R.string.frame_secondary_bending, result.deadBendingKNm, result.liveBendingKNm))
    }
}
