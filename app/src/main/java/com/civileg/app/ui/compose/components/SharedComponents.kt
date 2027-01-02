package com.civileg.app.ui.compose.components

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.screens.AdvancedLocale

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
import com.civileg.app.ui.theme.AppFontSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    // Null means no code has been chosen: no chip is selected, and the row says the code is what the page runs on.
    selectedCode: DesignCode?,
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
        if (selectedCode == null) {
            Spacer(modifier = Modifier.height(4.dp))
            AppText(
                stringResource(R.string.design_code_unchosen),
                fontSize = AppFontSize.Caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    errorText: String? = null,
    /**
     * The clause and the printed page the grades come from, printed under the chips. A choice is only a code bound
     * if the reader can see which sentence it rests on, so a page that offers these grades passes this in rather
     * than leaving the source inside the code.
     */
    boundCaption: String? = null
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
        if (boundCaption != null) {
            AppText(
                boundCaption,
                fontSize = AppFontSize.Tiny,
                color = MaterialTheme.colorScheme.primary
            )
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
            // One decimal: a ratio of 0.999 printed as 100% through integer truncation, which reads as a pass at
            // the limit when it is a pass below it. The caller's ratio is a code-limit margin.
            if (ratioAvailable) "${"%.1f".format(ratio * 100)}%" else "--",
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
 */
@Composable
fun DesignResultRow(
    label: String,
    value: String,
    labelColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    /**
     * A stable key for this row's value, for a case that has to find the row again.
     *
     * A row is otherwise identified by the sentence it prints, and this component translates that sentence
     * ([AdvancedLocale.loc]) before drawing it: an English label handed to a case as its search text does not exist
     * on an Arabic page at all. That is how the shear wall's four declared rows read "absent" before and after a
     * change that moved them - the harness was searching for a sentence the page never printed. A tag is what the
     * page promises; a printed sentence is what it happens to say today.
     *
     * It goes on the value, not on the row, so a case reads the number rather than the label and the number together.
     */
    testTag: String? = null
) {
    // The label is the caller's English words. AdvancedLocale.loc returns the Arabic when the page has a key for it
    // and returns the string it was given when it does not, so a symbol, a unit or a label nobody has translated yet
    // prints exactly as it did before this row went through the translator.
    val labelText = AdvancedLocale.loc(label)
    com.civileg.app.ui.components.ContentDirection(labelText) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(labelText, fontSize = 13.sp, color = labelColor)
        AppText(
            value,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = valueColor,
            modifier = if (testTag == null) Modifier else Modifier.testTag(testTag)
        )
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
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(normalizeNumericInput(it)) },
        label = { AppText(AdvancedLocale.loc(label), fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { hint -> { AppText(AdvancedLocale.loc(hint), fontSize = 11.sp) } },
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
 * Professional check row showing safety verification with icon.
 */
@Composable
fun SafetyCheckRow(
    label: String,
    isSafe: Boolean,
    detail: String = "",
    modifier: Modifier = Modifier
) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Icon(
            if (isSafe) Icons.Default.Verified else Icons.Default.Dangerous,
            contentDescription = null,
            tint = if (isSafe) Color(0xFF2E7D32) else Color(0xFFE53935),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        AppText(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (detail.isNotEmpty()) {
            AppText(detail, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (isSafe) Color(0xFF2E7D32) else Color(0xFFE53935))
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
    // Every note that reaches a reader passes through here, with its references held in written order. The PDF
    // prints the same strings and does no bidi work of its own, so the mark has to be in the text before both.
    val shownFormulas = remember(formulas) {
        formulas.map { (k, v) -> com.civileg.app.utils.ArabicClauseRefs.isolate(k) to com.civileg.app.utils.ArabicClauseRefs.isolate(v) }
    }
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
                    shownFormulas.forEach { (name, formula) ->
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

/**
 * The app's one collapsed-note control: a title and a summary line that stay visible, with the full notes behind the
 * chevron, closed by default.
 *
 * Lifted from the beam page's notes card so there is ONE such control rather than a second affordance beside it.
 * Ahmed's rule (18 Dec): the design screens carry numbers, not prose. An explanation, a reason, a clause reference or a
 * caveat goes behind this control; the row keeps its number and the PDF keeps the full text.
 *
 * [summary] is the ONE line that stays on the screen, and it should name the thing rather than only count it: "read by
 * area, 4 sides against 0 on width" tells a reader something a count cannot. [notes] are the full sentences, never
 * summaries. [flag] is an optional second line for a state the reader must not miss, such as a refusal.
 *
 * It draws no card and no divider of its own, so it can sit inside any card, row or dialog, and it does not hide
 * itself when [notes] is empty: the caller decides whether the control is worth showing, because a control whose
 * summary is the point of the row must not vanish when its detail is empty.
 */
@Composable
fun AppCollapsedNotes(
    title: String,
    summary: String,
    notes: List<String>,
    modifier: Modifier = Modifier,
    flag: String? = null,
    initiallyExpanded: Boolean = false
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                AppText(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (flag == null) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error
                )
                if (flag != null) {
                    AppText(
                        flag,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        if (expanded) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                notes.forEach { note ->
                    AppText(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
        }
    }
}
