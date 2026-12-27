// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.scale
import kotlin.math.sin
import kotlin.math.roundToInt
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.civileg.app.utils.DesignNumberFormat
import com.civileg.app.R
import com.civileg.app.ui.theme.PremiumTypography
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.ContentDirection
import com.civileg.app.ui.theme.PremiumColorsLight
import com.civileg.app.ui.theme.PremiumColorsDark
import kotlin.math.min

// ============================================================================
// PREMIUM DESIGN SYSTEM - Colors & Shapes
// ============================================================================

object PremiumDesignSystem {
    // Gradient colors - Premium Geometric Gradients
    val PrimaryGradient = Brush.horizontalGradient(
        listOf(PremiumColorsLight.accentGradientStart, PremiumColorsLight.accentGradientEnd)
    )
    val SuccessGradient = Brush.horizontalGradient(
        listOf(PremiumColorsLight.successGradientStart, PremiumColorsLight.successGradientEnd)
    )
    val DangerGradient = Brush.horizontalGradient(
        listOf(PremiumColorsLight.dangerGradientStart, PremiumColorsLight.dangerGradientEnd)
    )
    val WarningGradient = Brush.horizontalGradient(
        listOf(PremiumColorsLight.warningBright, Color(0xFFFFF59D))
    )
    val InfoGradient = Brush.horizontalGradient(
        listOf(PremiumColorsLight.primary, PremiumColorsLight.primaryContainer)
    )
    val DarkCardGradient = Brush.verticalGradient(
        listOf(Color(0xFF0F172A), Color(0xFF1E293B))
    )
    val GlassEffect = Color(0x1AFFFFFF)

    // Premium Geometric Shapes
    val CardShape = RoundedCornerShape(20.dp)
    val InputShape = RoundedCornerShape(14.dp)
    val ButtonShape = RoundedCornerShape(14.dp)
    val ChipShape = RoundedCornerShape(10.dp)
    val SmallCardShape = RoundedCornerShape(12.dp)
    val PillShape = RoundedCornerShape(50.dp)
    val GhostShape = RoundedCornerShape(16.dp)

    // Status colors with animation
    @Composable
    fun statusColor(ratio: Float): Color = animateColorAsState(
        targetValue = when {
            ratio > 1.0f -> PremiumColorsLight.unsafeBright
            ratio > 0.9f -> PremiumColorsLight.warningBright
            ratio > 0.4f -> PremiumColorsLight.safeBright
            else -> PremiumColorsLight.primary
        },
        animationSpec = tween(800), label = "statusColor"
    ).value

    @Composable
    fun statusText(ratio: Float): String = when {
        ratio > 1.0f -> "Unsafe Section"
        ratio > 0.9f -> "High Load Warning"
        ratio > 0.4f -> "Ideal Economic"
        else -> "Oversized"
    }

    @Composable
    fun statusIcon(ratio: Float): ImageVector = when {
        ratio > 1.0f -> Icons.Default.Dangerous
        ratio > 0.9f -> Icons.Default.Warning
        ratio > 0.4f -> Icons.Default.Verified
        else -> Icons.Default.Info
    }

    @Composable
    fun statusEmoji(ratio: Float): String = when {
        ratio > 1.0f -> "❌"
        ratio > 0.9f -> "⚠️"
        ratio > 0.4f -> "✅"
        else -> "🔵"
    }

    // Premium Geometric Gradient definitions
    val gradientNavyToBlue = Brush.horizontalGradient(
        listOf(PremiumColorsLight.navyDeep, PremiumColorsLight.navyMedium)
    )
    val gradientBlueToPurple = Brush.horizontalGradient(
        listOf(PremiumColorsLight.navyMedium, PremiumColorsLight.outlineVariant)
    )
    val gradientPurpleToAmber = Brush.horizontalGradient(
        listOf(PremiumColorsLight.outlineVariant, PremiumColorsLight.tertiary)
    )
    val gradientAmberToOrange = Brush.horizontalGradient(
        listOf(PremiumColorsLight.tertiary, PremiumColorsLight.accent)
    )
}

// ============================================================================
// PREMIUM SECTION HEADER WITH GEOMETRIC GRADIENT
// ============================================================================

@Composable
fun PremiumSectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = PremiumDesignSystem.InputShape,
                color = PremiumColorsLight.primaryContainer.copy(alpha = 0.15f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = PremiumColorsLight.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = PremiumColorsLight.onSurface
            )
            if (subtitle != null) {
                AppText(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = PremiumColorsLight.onSurfaceVariant
                )
            }
        }
        // Decorative geometric line
        Box(
            modifier = Modifier
                .weight(0.3f)
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(PremiumColorsLight.primary.copy(alpha = 0.6f), Color.Transparent)
                    ),
                    RoundedCornerShape(1.dp)
                )
        )
    }
}

// ============================================================================
// PREMIUM INPUT FIELD WITH GEOMETRIC SHAPES
// ============================================================================

@Composable
fun PremiumInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    suffix: String? = null,
    leadingIcon: ImageVector? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            AppText(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        enabled = enabled,
        shape = PremiumDesignSystem.InputShape,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.SemiBold
        ),
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (enabled) PremiumColorsLight.primary else Color.Gray
                )
            }
        },
        suffix = suffix?.let { s ->
            {
                AppText(s, fontSize = 11.sp, color = PremiumColorsLight.onSurfaceVariant)
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PremiumColorsLight.primary,
            unfocusedBorderColor = PremiumColorsLight.outlineVariant.copy(alpha = 0.5f),
            focusedLabelColor = PremiumColorsLight.primary,
            cursorColor = PremiumColorsLight.primary
        )
    )
}

// ============================================================================
// SAFETY STATUS CARD WITH ANIMATED GEOMETRIC RING
// ============================================================================

@Composable
fun SafetyStatusCard(
    /** Null = there is no ratio to print: the engine declined to compute, and [markerCheck] names the check. */
    utilizationRatio: Double?,
    isSafe: Boolean,
    title: String = "",
    /** The engine's own phrase for what the ratio belongs to ("Governing: ..." or "Largest assessed: ..."); printed verbatim, screen and report. Null = the engine does not name one. */
    basis: String? = null,
    /** With a null [utilizationRatio]: the failed or not-formed check by name, printed after the n/a. */
    markerCheck: String? = null,
    modifier: Modifier = Modifier
) {
    val resolvedTitle = if (title.isEmpty()) "Design Evaluation" else title
    val ratioValue = utilizationRatio
    val ratio = ratioValue?.toFloat() ?: 0f
    // The theme's neutral for a state that was never computed: no verdict was reached, so no verdict colour.
    val statusColor = if (ratioValue != null) PremiumDesignSystem.statusColor(ratio) else MaterialTheme.colorScheme.onSurfaceVariant
    val animatedRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1.5f),
        animationSpec = tween(1200), label = "ratio"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = PremiumColorsLight.surface.copy(alpha = 0.5f)
        ),
        shape = PremiumDesignSystem.CardShape,
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Animated circular progress with geometric styling
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(80.dp)) {
                // Background geometric ring
                Canvas(modifier = Modifier.size(80.dp)) {
                    // Draw geometric background arc
                    drawArc(
                        color = Color(0x1AFFFFFF),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 8.dp.toPx())
                    )
                    // Progress arc with geometric color
                    drawArc(
                        color = statusColor,
                        startAngle = -90f,
                        sweepAngle = animatedRatio * 360f,
                        useCenter = false,
                        style = Stroke(width = 8.dp.toPx())
                    )
                }
                // Percentage text in geometric circle
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AppText(
                        if (ratioValue != null) DesignNumberFormat.percent(ratioValue, 1) else "n/a",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = statusColor
                    )
                    AppText(
                        "Utilization Ratio",
                        fontSize = 8.sp,
                        color = PremiumColorsLight.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Status info column
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (ratioValue != null) PremiumDesignSystem.statusIcon(ratio) else Icons.Default.Info,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AppText(
                        if (ratioValue != null) "${PremiumDesignSystem.statusEmoji(ratio)} ${PremiumDesignSystem.statusText(ratio)}"
                        else stringResource(R.string.hordi_val_util_check_failed) +
                            (markerCheck?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""),
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                AppText(
                    resolvedTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = PremiumColorsLight.onSurfaceVariant
                )
                if (!basis.isNullOrBlank()) {
                    // The engine's own phrase, printed verbatim: the report row carries the same words, so the two
                    // surfaces cannot disagree about which check the number belongs to.
                    Spacer(modifier = Modifier.height(4.dp))
                    AppText(
                        basis,
                        style = MaterialTheme.typography.labelSmall,
                        color = PremiumColorsLight.onSurfaceVariant
                    )
                }

                // Mini premium progress bar
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x1AFFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedRatio.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(statusColor)
                    )
                }
            }
        }
    }
}

// ============================================================================
// RESULT DATA CARD WITH PREMIUM GEOMETRIC STYLING
// ============================================================================

@Composable
fun ResultDataCard(
    title: String,
    results: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.Assessment,
    accentColor: Color = PremiumColorsLight.primary,
    // A line under the rows, inside the card, for a qualification the reader needs beside the verdict.
    note: String? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = PremiumColorsLight.surface.copy(alpha = 0.3f)
        ),
        shape = PremiumDesignSystem.CardShape,
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header with geometric accent
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.15f)
                ) {
                    Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp).padding(4.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                AppText(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = accentColor)
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = PremiumColorsLight.onSurface.copy(alpha = 0.1f)
            )

            // One card boundary only. Stack label/value so neither competes for
            // an unbounded Row width, including long Arabic labels and statuses.
            results.forEach { (label, value) ->
                ContentDirection(label) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AppText(
                            label,
                            modifier = Modifier.fillMaxWidth(),
                            fontSize = 13.sp,
                            color = PremiumColorsLight.onSurfaceVariant
                        )
                        AppText(
                            value,
                            modifier = Modifier.fillMaxWidth(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = PremiumColorsLight.onSurface,
                            softWrap = true,
                            maxLines = Int.MAX_VALUE
                        )
                    }
                }
            }

            note?.let {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = PremiumColorsLight.onSurface.copy(alpha = 0.1f)
                )
                AppTextBlock(it, style = MaterialTheme.typography.bodySmall, color = PremiumColorsLight.onSurfaceVariant)
            }
        }
    }
}

// ============================================================================
// SAFETY CHECK LIST WITH PREMIUM GEOMETRIC BORDERS
// ============================================================================

/**
 * One row of a check list.
 *
 * Three states, the same three the results cards use: a check that ran and passed, a check that ran and failed, and
 * a check that did not run. [notAssessed] is that third state: it is neither a pass nor a failure, so it never borrows
 * FAIL, and [detail] carries the reason the check did not run (what is missing, or which clause could not be read).
 */
data class SafetyCheckRow(
    val name: String,
    val detail: String,
    val isSafe: Boolean,
    val informational: Boolean = false,
    val notAssessed: Boolean = false
)

@Composable
fun SafetyCheckList(
    checks: List<Triple<String, String, Boolean>>, // (name, detail, isSafe)
    modifier: Modifier = Modifier
) = SafetyCheckListRows(checks.map { SafetyCheckRow(it.first, it.second, it.third) }, modifier)

@Composable
fun SafetyCheckListRows(
    checks: List<SafetyCheckRow>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = PremiumColorsLight.surface.copy(alpha = 0.3f)
        ),
        shape = PremiumDesignSystem.CardShape
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(
                "Code Checks",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = PremiumColorsLight.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            SafetyCheckRows(checks)
        }
    }
}

/**
 * The rows of a check list, without the card, for a page that already has one.
 *
 * The same three states as [SafetyCheckListRows], so a list that sits inside another card cannot drift from one
 * that does not: a check that did not run takes its own colour, its own mark and its own word.
 */
@Composable
fun SafetyCheckRows(
    checks: List<SafetyCheckRow>,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        checks.forEach { row ->
            // Informational rows report a comparison the design rescues (e.g. concrete-only punching when the studs carry the verdict): secondary colour, INFO label, never FAIL.
            val accent = when {
                row.informational -> PremiumColorsLight.onSurfaceVariant
                row.notAssessed -> MaterialTheme.colorScheme.onSurfaceVariant
                row.isSafe -> PremiumColorsLight.safe
                else -> PremiumColorsLight.unsafe
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .border(
                        width = 1.dp,
                        color = accent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    when {
                        row.informational -> Icons.Default.Info
                        row.notAssessed -> Icons.Default.RemoveCircleOutline
                        row.isSafe -> Icons.Default.CheckCircle
                        else -> Icons.Default.Cancel
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        row.name,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                    if (row.detail.isNotBlank()) {
                        AppText(
                            row.detail,
                            fontSize = 11.sp,
                            color = PremiumColorsLight.onSurfaceVariant
                        )
                    }
                }
                AppText(
                    when {
                        row.informational -> "INFO"
                        row.notAssessed -> "DID NOT RUN"
                        row.isSafe -> "PASS ✓"
                        else -> "FAIL ✗"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = accent
                )
            }
        }
    }
}

// ============================================================================
// PREMIUM ACTION BUTTONS ROW WITH GEOMETRIC STYLING
// ============================================================================

@Composable
fun PremiumActionButtons(
    onExportPdf: () -> Unit,
    onSave: () -> Unit,
    isExporting: Boolean = false,
    modifier: Modifier = Modifier,
    /** The tag on the report button, for a page whose case has to find this control by tag. */
    pdfTestTag: String? = null,
    extraActions: @Composable (RowScope.() -> Unit) = {}
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Export PDF button - Primary Geometric
        AppButton(
            label = "PDF Report",
            testTag = pdfTestTag,
            icon = Icons.Default.PictureAsPdf,
            onClick = onExportPdf,
            enabled = !isExporting,
            loading = isExporting,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            containerOverride = Color.Transparent,
            modifier = Modifier
                .weight(1f)
                .background(PremiumDesignSystem.PrimaryGradient, PremiumDesignSystem.ButtonShape)
        )

        // Save button - Secondary Outline Geometric
        AppButton(
            label = "Save",
            icon = Icons.Default.Save,
            onClick = onSave,
            style = AppButtonStyle.Outline,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )

        extraActions()
    }
}

// ============================================================================
// FORMULA CARD WITH GEOMETRIC STYLING
// ============================================================================

@Composable
fun FormulaCard(
    formulas: List<String>,
    title: String = "",
    modifier: Modifier = Modifier
) {
    val resolvedTitle = if (title.isEmpty()) "Engineering Equations" else title
    // Same rule as the other formula card: a note is prepared for the reader here, with its references held in
    // written order, because the PDF prints these strings and does no bidi work of its own.
    val shownFormulas = com.civileg.app.utils.ArabicClauseRefs.notes(formulas)
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(),
        modifier = modifier
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = PremiumColorsLight.surfaceVariant.copy(alpha = 0.2f)
            ),
            shape = PremiumDesignSystem.CardShape
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Functions, contentDescription = null,
                        tint = PremiumColorsLight.secondary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    AppText(resolvedTitle, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PremiumColorsLight.secondary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                shownFormulas.forEach { formula ->
                    AppText(
                        text = formula,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(vertical = 1.5.dp),
                        color = PremiumColorsLight.secondary.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

// ============================================================================
// CODE SELECTOR CHIPS WITH PREMIUM GEOMETRIC STYLING
// ============================================================================

@Composable
fun CodeSelectorChips(
    selectedCode: String,
    codes: List<Pair<String, String>>, // (code, displayName)
    onCodeSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        codes.forEach { (code, name) ->
            val isSelected = code == selectedCode
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    // The same defect in the single-row form of this chip: it paints the selected state and, on
                    // clickable, exposes none of it. Fixed here too so both rows report their selection.
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onCodeSelected(code) }
                    ),
                shape = if (isSelected) PremiumDesignSystem.PillShape else PremiumDesignSystem.ChipShape,
                color = if (isSelected) PremiumColorsLight.primary
                   else PremiumColorsLight.surfaceVariant.copy(alpha = 0.5f),
                shadowElevation = if (isSelected) 4.dp else 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AppText(
                        text = name,
                        color = if (isSelected) PremiumColorsLight.onPrimary
                           else PremiumColorsLight.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/**
 * The same choice as [CodeSelectorChips], for labels that are sentences rather than codes.
 *
 * [CodeSelectorChips] gives every chip `weight(1f)` in one Row, which is right for three codes and wrong for five
 * long Arabic labels: on a 360 dp page five chips get about 64 dp each, and thirteen get about 24 dp, which is less
 * than one character - every label ellipsised to "...". This one wraps to as many lines as the labels need and lets
 * each chip take the width of its own text, capped at the row so a long label wraps inside its chip instead of
 * disappearing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WrappingCodeSelectorChips(
    selectedCode: String,
    codes: List<Pair<String, String>>,
    onCodeSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        codes.forEach { (code, name) ->
            val isSelected = code == selectedCode
            Surface(
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    // selectable, not clickable: the chip already paints a selected state (shape, colour, elevation),
                    // and a chip that shows a selection but exposes none is a control a screen reader cannot report
                    // and a case cannot read back. Every page that picks a code through this row gets both.
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onCodeSelected(code) }
                    ),
                shape = if (isSelected) PremiumDesignSystem.PillShape else PremiumDesignSystem.ChipShape,
                color = if (isSelected) PremiumColorsLight.primary
                   else PremiumColorsLight.surfaceVariant.copy(alpha = 0.5f),
                shadowElevation = if (isSelected) 4.dp else 0.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    AppText(
                        text = name,
                        color = if (isSelected) PremiumColorsLight.onPrimary
                           else PremiumColorsLight.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ============================================================================
// LOADING OVERLAY WITH PREMIUM GEOMETRIC DESIGN
// ============================================================================

@Composable
fun LoadingOverlay(message: String = "") {
    val resolvedMessage = if (message.isEmpty()) "Analyzing..." else message
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = PremiumColorsLight.surface.copy(alpha = 0.9f)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Card(
                shape = PremiumDesignSystem.CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = PremiumColorsLight.surface
                ),
                elevation = CardDefaults.cardElevation(8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        color = PremiumColorsLight.primary,
                        strokeWidth = 4.dp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AppText(
                        resolvedMessage,
                        fontWeight = FontWeight.Medium,
                        color = PremiumColorsLight.onSurface
                    )
                }
            }
        }
    }
}

// ============================================================================
// PREMIUM GEOMETRIC ICON BUTTON WITH RIPPLE EFFECT
// ============================================================================

@Composable
fun PremiumIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    backgroundColor: Color = PremiumColorsLight.surface,
    tintColor: Color = PremiumColorsLight.onSurface
) {
    Button(
        onClick = onClick,
        modifier = modifier.size(size).clip(PremiumDesignSystem.PillShape),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = tintColor
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintColor,
            modifier = Modifier.size(size - 8.dp)
        )
    }
}

// ============================================================================
// PREMIUM PULSE ANIMATION
// ============================================================================

@Composable
fun PremiumPulse(
    progress: Float = 1f,
    color: Color = PremiumColorsLight.primary,
    modifier: Modifier = Modifier,
    speed: Long = 800L
) {
    val scale by animateFloatAsState(
        targetValue = 1f + (0.3f * sin((progress * 3.14159f / speed) * 2)),
        animationSpec = tween(speed.toInt())
    )
    
    Box(
        modifier = modifier
            .scale(scale)
            .background(color)
    )
}

// ============================================================================
// PREMIUM GEOMETRIC PROGRESS BAR WITH SEGMENTS
// ============================================================================

@Composable
fun PremiumProgressBar(
    value: Float,
    target: Float = 1f,
    modifier: Modifier = Modifier,
    segmentCount: Int = 8
) {
    val progress = value.coerceIn(0f, target)
    val segmentProgress = progress / segmentCount
    
    Row(
        modifier = modifier
            .height(8.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        repeat(segmentCount) { index ->
            val isActive = index < progress.roundToInt()
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (isActive) PremiumColorsLight.primary
                        else PremiumColorsLight.outlineVariant.copy(alpha = 0.3f)
                    )
            )
        }
    }
}

// ============================================================================
// PREMIUM ANIMATED AVATAR WITH GEOMETRIC BOORDER
// ============================================================================

@Composable
fun PremiumAvatar(
    imageVector: ImageVector?,
    name: String,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .border(
                width = 2.dp,
                color = PremiumColorsLight.primary,
                shape = CircleShape
            ),
        color = PremiumColorsLight.primaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (imageVector != null) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = name,
                    tint = PremiumColorsLight.primary,
                    modifier = Modifier.size(size * 0.6f)
                )
            } else {
                AppText(
                    text = name.take(1).uppercase(),
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.4f).sp,
                    color = PremiumColorsLight.onPrimaryContainer
                )
            }
        }
    }
}

// ============================================================================
// PREMIUM TOAST/SNACKBAR WITH GEOMETRIC STYLING
// ============================================================================

@Composable
fun PremiumSnackBar(
    message: String,
    action: (() -> Unit)? = null,
    actionLabel: String? = null,
    modifier: Modifier = Modifier
) {
    Snackbar(
        modifier = modifier.fillMaxWidth(),
        containerColor = PremiumColorsLight.primaryContainer,
        contentColor = PremiumColorsLight.onPrimaryContainer,
        action = action?.let {
            {
                AppButton(
                    label = actionLabel ?: stringResource(android.R.string.ok),
                    onClick = it,
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false,
                    contentOverride = PremiumColorsLight.primary
                )
            }
        }
    ) {
        AppText(message)
    }
}