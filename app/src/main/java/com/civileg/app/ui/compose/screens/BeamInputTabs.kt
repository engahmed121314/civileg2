package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.validation.BeamCodeBounds
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.SteelGradeSelectorRow
import com.civileg.app.ui.compose.validation.CodeBoundedNumberField
import com.civileg.app.ui.compose.validation.FormValidationState
import com.civileg.app.ui.compose.validation.ValidatedNumberField
import com.civileg.app.ui.theme.AppFontSize

/**
 * The four groups the beam input page's fields are split into, in the order the page shows them.
 *
 * The split is by what the engineer is deciding, not by where the value came from: the bars and the
 * section that holds them, the stirrups, the concrete and the loads, and the splice lengths. Nothing that
 * the design computes is a field in any of them, and no field is reachable only by scrolling past another
 * one, which is what the single long form did.
 */
enum class BeamInputTab { MAIN_BARS, STIRRUPS, ADDITIONAL, LAP_SPLICE }

/**
 * The page's numeric fields, held by the screen rather than by the tab that shows them.
 *
 * A tab is composed only while it is selected, so a value remembered inside a tab body would be dropped
 * the moment the engineer looked at another tab and re-defaulted when they came back. These are plain
 * strings passed down and never remembered below the screen: the tab body is a function of them, which is
 * also why nothing here can re-default a field on recomposition.
 */
data class BeamInputValues(
    val width: String,
    val height: String,
    val span: String,
    val deadLoad: String,
    val liveLoad: String,
    val fcu: String,
    val barDiameter: String
)

/** The tab that holds [fieldId], so a failed validation can open the tab that shows the field. */
fun tabOfField(fieldId: String): BeamInputTab = when (fieldId) {
    "fcu", "deadLoad", "liveLoad" -> BeamInputTab.ADDITIONAL
    else -> BeamInputTab.MAIN_BARS
}

private fun labelRes(tab: BeamInputTab): Int = when (tab) {
    BeamInputTab.MAIN_BARS -> R.string.beam_tab_main_bars
    BeamInputTab.STIRRUPS -> R.string.beam_tab_stirrups
    BeamInputTab.ADDITIONAL -> R.string.beam_tab_additional
    BeamInputTab.LAP_SPLICE -> R.string.beam_tab_lap_splice
}

/**
 * The tab strip. [issues] carries the number of fields each tab holds that failed validation, so a tab
 * that needs attention says so without being opened: hiding a field behind a tab must not hide a red
 * field behind it.
 */
@Composable
fun BeamTabStrip(
    selected: BeamInputTab,
    onSelected: (BeamInputTab) -> Unit,
    issues: Map<BeamInputTab, Int>,
    modifier: Modifier = Modifier
) {
    TabRow(selectedTabIndex = selected.ordinal, modifier = modifier.fillMaxWidth()) {
        BeamInputTab.values().forEach { tab ->
            val count = issues[tab] ?: 0
            Tab(
                selected = selected == tab,
                onClick = { onSelected(tab) },
                // The page composes only the open tab's fields, so a test that drives a field has to open the
                // tab that holds it first. These tags are that handle, one per tab, named for the tab.
                modifier = Modifier.testTag("beam_tab_" + tab.name.lowercase()),
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            stringResource(labelRes(tab)),
                            fontSize = AppFontSize.Caption,
                            maxLines = 1,
                            // Four tabs share the width, so a long label is cut with an ellipsis rather than
                            // clipped mid-word: the label is short in both languages, this is the fallback.
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = if (selected == tab) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (count > 0) {
                            Spacer(Modifier.width(4.dp))
                            AppText(
                                "$count",
                                fontSize = AppFontSize.Tiny,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    }
}

/**
 * One tab's fields. Everything it shows is either a value the screen owns (passed in, never remembered
 * here) or a number the design reported. The two tabs with nothing to type say so and print what the
 * design produced, which is what the page had no way to show before: the stirrup requirement and the
 * splice lengths existed only inside the result.
 */
@Composable
fun BeamTabContent(
    tab: BeamInputTab,
    values: BeamInputValues,
    onField: (String, String) -> Unit,
    form: FormValidationState,
    selectedGrade: Double?,
    gradeNotChosen: Boolean,
    onGradeSelected: (Double) -> Unit,
    result: CalculatorEngine.BeamResult?,
    developmentLengthMm: Double,
    lapLengthMm: Double,
    code: DesignCode,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (tab) {
            BeamInputTab.MAIN_BARS -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(
                        form, "width", values.width, stringResource(R.string.section_width_b_mm),
                        { onField("width", it) }, Modifier.weight(1f)
                    )
                    ValidatedNumberField(
                        form, "height", values.height, stringResource(R.string.beam_depth_h_mm),
                        { onField("height", it) }, Modifier.weight(1f)
                    )
                }
                ValidatedNumberField(
                    form, "span", values.span, stringResource(R.string.beam_effective_length),
                    { onField("span", it) }, Modifier.fillMaxWidth()
                )
                ValidatedNumberField(
                    form, "barDiameter", values.barDiameter, stringResource(R.string.column_bar_diameter_label),
                    { onField("barDiameter", it) }, Modifier.fillMaxWidth()
                )
                SteelGradeSelectorRow(
                    grades = ECP2025FlexureLimits.PRINTED_GRADES,
                    selectedGrade = selectedGrade,
                    onGradeSelected = onGradeSelected,
                    errorText = if (gradeNotChosen) stringResource(R.string.beam_fy_choose_grade) else null,
                    // The grades are a code set, so the sentence they come from is printed under them: the page
                    // must not offer seven numbers with no way to see where they came from.
                    boundCaption = if (code == DesignCode.ECP) stringResource(
                        R.string.code_bound_clause,
                        BeamCodeBounds.FY.code,
                        BeamCodeBounds.FY.clause
                    ) else null,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            BeamInputTab.STIRRUPS -> {
                val stirrups = result?.stirrups
                val zoneSpacings = stirrups?.zones?.map { it.spacing }?.filter { it > 0.0 }.orEmpty().ifEmpty {
                    listOfNotNull(
                        stirrups?.spacingAtSupport?.takeIf { it > 0.0 },
                        stirrups?.spacing?.takeIf { it > 0.0 },
                        stirrups?.spacingAtMidspan?.takeIf { it > 0.0 }
                    )
                }
                val uniform = zoneSpacings.distinct().size <= 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Display only, and deliberately not interactive on either state: the spacing comes out
                    // of the shear design, so a checkbox here would have nothing to switch.
                    Checkbox(checked = stirrups != null && uniform, onCheckedChange = null, enabled = false)
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.beam_stirrups_uniform), fontSize = AppFontSize.Small)
                }
                AppText(
                    stringResource(
                        when {
                            stirrups == null -> R.string.beam_stirrups_uniform_undesigned
                            uniform -> R.string.beam_stirrups_uniform_equal
                            else -> R.string.beam_stirrups_uniform_differ
                        }
                    ),
                    fontSize = AppFontSize.Tiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (stirrups == null) {
                    AppText(stringResource(R.string.beam_stirrups_design_first), fontSize = AppFontSize.Small)
                } else {
                    TabReadout(
                        stringResource(R.string.beam_stirrups_readout_label),
                        stringResource(
                            R.string.beam_stirrups_readout,
                            stirrups.diameter, stirrups.spacing.toInt(), stirrups.numLegs
                        )
                    )
                    if (stirrups.spacingAtSupport > 0.0) {
                        TabReadout(
                            stringResource(R.string.beam_stirrups_support_label),
                            "${stirrups.spacingAtSupport.toInt()} mm"
                        )
                    }
                    if (stirrups.spacingAtMidspan > 0.0) {
                        TabReadout(
                            stringResource(R.string.beam_stirrups_midspan_label),
                            "${stirrups.spacingAtMidspan.toInt()} mm"
                        )
                    }
                    stirrups.zones.forEach { zone ->
                        TabReadout(
                            zone.name,
                            stringResource(
                                R.string.beam_stirrups_zone_row,
                                zone.diameter, zone.spacing.toInt(), (zone.endLocation - zone.startLocation).toInt()
                            )
                        )
                    }
                    if (stirrups.spacingIsNominal) {
                        AppText(
                            stringResource(R.string.beam_stirrups_nominal),
                            fontSize = AppFontSize.Tiny,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AppText(
                        stringResource(R.string.beam_stirrups_from_design),
                        fontSize = AppFontSize.Tiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            BeamInputTab.ADDITIONAL -> {
                // The concrete grade is the page's second bounded input: 20 to 60 MPa for reinforced concrete by
                // clause 2-3-2-1-2, with the bound on the screen and the clause beside it. Under a code whose
                // concrete-grade clause has not been read, no bound is passed in and the field stays free and says
                // so, rather than borrowing the Egyptian number.
                CodeBoundedNumberField(
                    form = form,
                    id = "fcu",
                    value = values.fcu,
                    label = stringResource(R.string.beam_fcu_mpa),
                    bound = if (code == DesignCode.ECP) BeamCodeBounds.FCU else null,
                    onValueChange = { onField("fcu", it) },
                    modifier = Modifier.fillMaxWidth(),
                    step = 5.0,
                    unboundedReason = if (code == DesignCode.ECP) null else stringResource(R.string.code_bound_no_source)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(
                        form, "deadLoad", values.deadLoad, stringResource(R.string.beam_dead_load_kn_m),
                        { onField("deadLoad", it) }, Modifier.weight(1f)
                    )
                    ValidatedNumberField(
                        form, "liveLoad", values.liveLoad, stringResource(R.string.beam_live_load_kn_m),
                        { onField("liveLoad", it) }, Modifier.weight(1f)
                    )
                }
                // The cover the design applies is chosen inside the engine from the code and the result does
                // not carry it, so this page neither prints a number for it nor lets one be typed: a cover
                // typed here would not reach the design, and a cover printed here would be this page's guess.
                AppText(
                    stringResource(R.string.beam_additional_cover),
                    fontSize = AppFontSize.Small,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                AppText(
                    stringResource(R.string.beam_additional_cover_why),
                    fontSize = AppFontSize.Tiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            BeamInputTab.LAP_SPLICE -> {
                if (result == null) {
                    AppText(stringResource(R.string.beam_lap_design_first), fontSize = AppFontSize.Small)
                } else if (developmentLengthMm > 0.0) {
                    TabReadout(stringResource(R.string.beam_lap_ld), "${developmentLengthMm.toInt()} mm")
                    if (lapLengthMm > 0.0) {
                        TabReadout(stringResource(R.string.beam_lap_length), "${lapLengthMm.toInt()} mm")
                    }
                    AppText(
                        stringResource(R.string.beam_lap_basis),
                        fontSize = AppFontSize.Tiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    AppText(
                        stringResource(R.string.beam_lap_not_computed, code.version),
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun TabReadout(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(value, fontSize = AppFontSize.Small, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}
