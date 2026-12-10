package com.civileg.app.ui.compose.components

import androidx.compose.ui.focus.onFocusChanged
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.common.ExclamationMark

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import com.civileg.app.ui.components.AppText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.domain.calculations.utils.CalculatorEngine

// ============================================================================
// UNIFIED DESIGN CODE SELECTOR
// ============================================================================

/**
 * Professional design code selector chip group.
 * Shows ECP / ACI / SBC as selectable chips.
 *
 * [labels] is optional and index-aligned with DesignCode.entries. When it is null (every call site that does
 * not pass it) the chips read the concrete code vocabulary from strings.xml, exactly as before. A page whose
 * selection runs another code family (the steel page computes ECP 205, AISC 360 and SBC 306) passes its own
 * three labels, so the chip names the code that page computes instead of the concrete family name.
 */
@Composable
fun DesignCodeSelectorRow(
    selectedCode: DesignCode,
    onCodeSelected: (DesignCode) -> Unit,
    modifier: Modifier = Modifier,
    labels: List<String>? = null
) {
    Column(modifier = modifier) {
        AppText(
            stringResource(R.string.sw_design_code),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DesignCode.entries.forEach { code ->
                FilterChip(
                    selected = code == selectedCode,
                    onClick = { onCodeSelected(code) },
                    label = {
                        // A short or missing label list falls back to the concrete vocabulary chip by chip.
                        val custom = labels?.getOrNull(DesignCode.entries.indexOf(code))
                        AppText(
                            custom ?: stringResource(
                                when (code) {
                                    DesignCode.ECP -> R.string.design_code_ecp
                                    DesignCode.ACI -> R.string.design_code_aci
                                    DesignCode.SBC -> R.string.design_code_sbc
                                }
                            ),
                            fontSize = 13.sp,
                            fontWeight = if (code == selectedCode) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// ============================================================================
// STEEL GRADE PICKER (Table 4-1 grades)
// ============================================================================

/**
 * Steel-grade picker for the grades Table 4-1 of ECP 203-2025 is printed for.
 *
 * The table carries no value for a yield stress between two printed rows, so this offers exactly the printed grades
 * and nothing else. No chip starts selected: [selectedGrade] is null until the engineer chooses one, and a page that
 * is asked to design without a choice shows [errorText] instead of designing with a grade nobody entered.
 * [grades] is passed in from the object that holds the printed rows, so the chips cannot drift from the table.
 */
@Composable
fun SteelGradeSelectorRow(
    grades: List<Double>,
    selectedGrade: Double?,
    onGradeSelected: (Double) -> Unit,
    modifier: Modifier = Modifier,
    errorText: String? = null
) {
    Column(modifier = modifier) {
        AppText(
            stringResource(R.string.beam_fy_grade),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(6.dp))
        // Seven chips do not fit one row on a phone at a readable width, so they wrap in printed order.
        grades.chunked(4).forEach { rowGrades ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowGrades.forEach { grade ->
                    FilterChip(
                        selected = grade == selectedGrade,
                        onClick = { onGradeSelected(grade) },
                        label = {
                            AppText(
                                grade.toInt().toString(),
                                fontWeight = if (grade == selectedGrade) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.weight(1f).testTag("chip_fy_" + grade.toInt())
                    )
                }
                // Keep the last row's chips the same width as the first row's.
                repeat(4 - rowGrades.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (errorText != null) {
            AppText(
                errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// ============================================================================
// ANIMATED UTILIZATION GAUGE
// ============================================================================

/**
 * Professional circular progress indicator with utilization percentage
 * and color-coded status text.
 */
@Composable
fun UtilizationGauge(
    ratio: Float,
    modifier: Modifier = Modifier,
    size: Int = 64,
    strokeWidth: Int = 6,
    ratioAssessed: Boolean = false
) {
    val ratioAvailable = ratio.isFinite()
    val color = DesignSystem.statusColor(ratio, ratioAssessed)
    val animatedRatio by animateFloatAsState(
        targetValue = if (ratioAvailable) ratio.coerceIn(0f, 1.2f) else 0f,
        animationSpec = tween(1000),
        label = "util_ratio"
    )

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        CircularProgressIndicator(
            progress = { animatedRatio },
            modifier = Modifier.size(size.dp),
            strokeWidth = strokeWidth.dp,
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        AppText(
            if (ratioAvailable) "${(ratio * 100).toInt()}%" else "--",
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = color
        )
    }
}

// ============================================================================
// PROFESSIONAL SECTION HEADER
// ============================================================================

/**
 * Consistent section header with icon used across all design screens.
 */
@Composable
fun DesignSectionHeader(
    title: String,
    icon: ImageVector = Icons.Default.Tune,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(vertical = 4.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        AppText(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// ============================================================================
// PROFESSIONAL RESULT ROW
// ============================================================================

/**
 * A labeled result row showing key-value pair.
 *
 * [note] is a caveat about the number on this row, and it rides on the row as the exclamation mark
 * beside it rather than inside the label. A label that carries its own caveat, "Ties spacing s0
 * (upper bound - tie dia not clause-defined)", spends the row's width on a sentence the reader only
 * needs once, and the number stops being scannable next to it. The mark is the shared one, closed by
 * default, and its state is kept per row.
 */
@Composable
fun DesignResultRow(
    label: String,
    value: String,
    labelColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    note: String? = null
) {
    var open by rememberSaveable(label, value) { mutableStateOf(false) }
    com.civileg.app.ui.components.ContentDirection(label) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppText(label, fontSize = 13.sp, color = labelColor, modifier = Modifier.weight(1f))
            AppText(value, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = valueColor)
            if (note != null) {
                ExclamationMark(open = open, onClick = { open = !open })
            }
        }
        if (note != null) {
            AnimatedVisibility(visible = open) {
                AppText(
                    note,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                )
            }
        }
    }
}
}

// ============================================================================
// STATUS BANNER CARD
// ============================================================================

/**
 * Shows design status with icon, text, and utilization gauge.
 * Green = safe/ideal, Orange = high load, Red = unsafe, Blue = uneconomical.
 */
@Composable
fun DesignStatusBanner(
    ratio: Float,
    isSafe: Boolean,
    modifier: Modifier = Modifier,
    ratioAssessed: Boolean = false
) {
    val color = DesignSystem.statusColor(ratio, ratioAssessed)
    // Only a known numerical failure is shown: the caller states the ratio is assessed/applicable (ratioAssessed)
    // AND it is a finite utilization above 1.0. Default is neutral until an owner sets ratioAssessed.
    // The caller's isSafe is NOT used to derive "unsafe": false can also mean incomplete / not assessed.
    // No "ideal / high / uneconomical" bands: they have no code source. isSafe stays in the signature for callers.
    val failed = ratioAssessed && ratio.isFinite() && ratio > 1.0f
    val statusText = stringResource(R.string.status_unsafe)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (failed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Dangerous, contentDescription = null, tint = color)
                        Spacer(Modifier.width(8.dp))
                        AppText(statusText, fontWeight = FontWeight.Bold, color = color)
                    }
                }
                AppText(
                    stringResource(R.string.lbl_utilization),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            UtilizationGauge(ratio = ratio, ratioAssessed = ratioAssessed)
        }
    }
}

// ============================================================================
// PROFESSIONAL INPUT FIELD
// ============================================================================

/**
 * Consistent styled input field for all design screens.
 *
 * [isError] + [supportingText] let a screen surface validation feedback next to
 * the field instead of silently replacing invalid input with a default value.
 */
@Composable
fun DesignInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    /** The unit the number is in, shown inside the field. A label that already carries its unit leaves this null. */
    suffix: String? = null,
    /** Called when the user leaves the field, which is when a value is finished and worth checking. */
    onCompleted: (() -> Unit)? = null
) {
    var hadFocus by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(normalizeNumericInput(it)) },
        label = { AppText(label, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        suffix = suffix?.let { { AppText(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        modifier = modifier.onFocusChanged { state ->
            if (hadFocus && !state.isFocused) onCompleted?.invoke()
            hadFocus = state.isFocused
        },
        shape = RoundedCornerShape(12.dp),
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { { AppText(it, fontSize = 11.sp) } },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            cursorColor = MaterialTheme.colorScheme.primary
        )
    )
}

// ============================================================================
// DETAILED RESULTS EXPANDABLE CARD
// ============================================================================

/**
 * Expandable card showing detailed calculation results with sections.
 */
@Composable
fun DetailedResultsCard(
    results: Map<String, String>,
    title: String = "",
    modifier: Modifier = Modifier
) {
    val resolvedTitle = title.ifEmpty { stringResource(R.string.sc_detailed_results) }
    var expanded by remember { mutableStateOf(true) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppText(resolvedTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    results.entries.forEachIndexed { index, (key, value) ->
                        DesignResultRow(key, value)
                        if (index < results.size - 1) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// BEAM ANALYSIS RESULTS CARD
// ============================================================================

/**
 * Professional card showing beam moment/shear results with visual indicators.
 */
@Composable
fun BeamAnalysisResultsCard(
    appliedMoment: Double,
    appliedShear: Double,
    mu: Double,
    vu: Double,
    isFlexureSafe: Boolean,
    isShearSafe: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.1f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(
                stringResource(R.string.msf_analysis),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Moment section
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (isFlexureSafe) Icons.Default.Verified else Icons.Default.Dangerous,
                    contentDescription = null,
                    tint = if (isFlexureSafe) Color(0xFF2E7D32) else Color.Red,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                AppText(stringResource(R.string.check_flexure), fontSize = 13.sp, modifier = Modifier.weight(1f))
                AppText(
                    "Mu = ${"%.1f".format(appliedMoment)} kN.m",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Shear section
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (isShearSafe) Icons.Default.Verified else Icons.Default.Dangerous,
                    contentDescription = null,
                    tint = if (isShearSafe) Color(0xFF2E7D32) else Color.Red,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                AppText(stringResource(R.string.check_shear), fontSize = 13.sp, modifier = Modifier.weight(1f))
                AppText(
                    "Vu = ${"%.1f".format(appliedShear)} kN",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

// ============================================================================
// DESIGN SYSTEM COLORS & HELPERS
// ============================================================================

object DesignSystem {
    /** Red only when the caller marks the ratio assessed and it exceeds 1.0; otherwise a neutral colour (no invented safe/ideal bands). */
    fun statusColor(ratio: Float, ratioAssessed: Boolean = false): Color = if (ratioAssessed && ratio.isFinite() && ratio > 1.0f) Color(0xFFE53935) else Color(0xFF546E7A)
}

// ============================================================================
// SAFETY CHECK ROW
// ============================================================================

/**
 * Professional check row showing safety verification with a mark: pass, fail, informational, or a check that did not
 * run. The row is a [CheckCardRow], so a check the engine could not form has no numbers to print here either; it
 * prints its reason and never a verdict.
 */
@Composable
fun SafetyCheckRow(row: CheckCardRow, modifier: Modifier = Modifier) {
    val accent = when (row) {
        is CheckCardRow.Ran -> when {
            row.informational -> Color(0xFF546E7A)
            row.isSafe -> Color(0xFF2E7D32)
            else -> Color(0xFFE53935)
        }
        is CheckCardRow.RanVerdict -> if (row.isSafe) Color(0xFF2E7D32) else Color(0xFFE53935)
        is CheckCardRow.DidNotRun -> Color(0xFFF57C00)
    }
    val mark = when (row) {
        is CheckCardRow.Ran -> when {
            row.informational -> "i"
            row.isSafe -> "\u2713"
            else -> "\u2717"
        }
        is CheckCardRow.RanVerdict -> if (row.isSafe) "\u2713" else "\u2717"
        is CheckCardRow.DidNotRun -> "\u2013"
    }
    val didNotRunLabel = stringResource(R.string.check_did_not_run)
    val label = localizedCheckName(row.name)
    val detail = when (row) {
        // A reason the app has no Arabic for prints no sentence at all, exactly as the card does it.
        is CheckCardRow.DidNotRun -> localizedCheckReason(row.reason).let {
            if (it.isBlank()) didNotRunLabel.trimEnd() else "$didNotRunLabel $it"
        }
        else -> row.numbersText()
    }
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        AppText(mark, color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            AppText(label, fontSize = 13.sp)
            if (detail.isNotBlank()) {
                AppText(
                    detail, fontSize = 12.sp,
                    fontWeight = if (row is CheckCardRow.DidNotRun) FontWeight.Normal else FontWeight.Bold,
                    color = if (row is CheckCardRow.DidNotRun) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
}

// ============================================================================
// PROFESSIONAL ACTION BUTTON
// ============================================================================

/**
 * Consistent styled action button for calculate/export actions.
 */
@Composable
fun DesignActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    Card(
        onClick = { if (!isLoading && enabled) onClick() },
        enabled = enabled,
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) containerColor else containerColor.copy(alpha = 0.5f),
            disabledContainerColor = containerColor.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
            } else {
                AppText(
                    text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = if (enabled) contentColor else contentColor.copy(alpha = 0.5f)
                )
            }
        }
    }
}

// ============================================================================
// FORMULA DISPLAY CARD
// ============================================================================

/**
 * Card showing engineering formulas with monospace font.
 */
@Composable
fun FormulaCard(
    title: String = "",
    formulas: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    val resolvedTitle = title.ifEmpty { stringResource(R.string.sc_design_equations) }
    var expanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    AppText(resolvedTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null, modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    formulas.forEach { (name, formula) ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                AppText(name, fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                AppText(formula, fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// QUICK ACTIONS ROW
// ============================================================================

/**
 * Horizontal row of quick action chips/buttons.
 */
@Composable
fun QuickActionsRow(
    actions: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        actions.forEach { (text, onClick) ->
            Card(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                ),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(vertical = 10.dp)
                ) {
                    AppText(text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/**
 * A chip row that wraps instead of scrolling. A scrolling Row does not wrap, so on a narrow card the last chip sits
 * past the visible edge with its label cut in the middle; FlowRow moves that chip to the next line instead, and a
 * label wider than the row wraps inside its own chip. Same construct the column page uses.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrappingChipRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    content: @Composable () -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = verticalArrangement
    ) { content() }
}
