package com.civileg.app.ui.compose.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.components.AppTextBlock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.StepStatus

/**
 * Shared, element-agnostic calculation trace. Each row shows the step formula with its
 * substituted values, the computed result and the code clause, so any element's numbers can be
 * audited without leaving the screen.
 */
@Composable
fun CalculationStepsCard(
    steps: List<CalculationStep>,
    modifier: Modifier = Modifier,
    title: String = "Calculation Steps"
) {
    if (steps.isEmpty()) return
    // A step whose own text reports an assessment that was not made is not a result, so it leaves the list.
    // It is named once in the not-run line under the list, with the reason the step itself carries: a reader
    // who is told the check did not run is better off than one who sees a shorter table and no reason why.
    // The card still reads the step's text to tell the two apart; a state on CalculationStep replaces that.
    val notRun = steps.filter { it.reportsNoAssessment() }.sortedBy { it.stepNumber }
    val sorted = steps.filterNot { it.reportsNoAssessment() }.sortedBy { it.stepNumber }
    if (sorted.isEmpty() && notRun.isEmpty()) return
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Functions,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    text = rememberStepLocalizer()(title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            sorted.forEachIndexed { index, step ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )
                }
                StepRow(step)
            }
            if (notRun.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(8.dp))
                NotRunLine(notRun)
            }
        }
    }
}

/** The checks that did not run, named once under the results, each with the reason its own step carries. */
@Composable
private fun NotRunLine(steps: List<CalculationStep>) {
    val loc = rememberStepLocalizer()
    val head = if (isArabicUi()) "\u0644\u0645 \u064a\u064f\u062d\u0633\u0628" else "Did not run"
    Column {
        steps.forEach { step ->
            val reason = notRunReason(step)
            val line = if (reason.isEmpty()) "$head: ${loc(step.title)}" else "$head: ${loc(step.title)} - $reason"
            AppText(
                text = line,
                fontSize = AppFontSize.Small,
                color = Color(0xFFE67E22)
            )
        }
    }
}

/** The one definition of the phrase a step uses to say it did not run: detection and stripping share it. */
private val ASSESSMENT_PHRASE = Regex("(?i)\\b(not assessed|did not run)\\b\\s*[:\\u2013-]?\\s*")

/**
 * The reason the step carries for not having run, taken from its own result and then its subtitle, with
 * the phrase removed so the line does not repeat it. Empty when the step states no reason.
 */
private fun notRunReason(step: CalculationStep): String =
    listOf(step.result, step.subtitle)
        .asSequence()
        .map { ASSESSMENT_PHRASE.replace(it, "").trim() }
        .firstOrNull { it.isNotEmpty() && it != step.title }
        .orEmpty()


/** Display-only Arabic rendering of engine step text; engine strings stay English keys. */
@Composable
private fun rememberStepLocalizer(): (String) -> String {
    if (!isArabicUi()) return { it }
    val pairs = listOf(
        "Stem Moment" to stringResource(R.string.stp_stem_moment),
        "Stem Steel" to stringResource(R.string.stp_stem_steel),
        "Overturning Stability" to stringResource(R.string.stp_overturning),
        "Sliding Stability" to stringResource(R.string.stp_sliding),
        "Bearing Pressure" to stringResource(R.string.stp_bearing),
        "Add shear key" to stringResource(R.string.stp_shear_key),
        "with minimum" to stringResource(R.string.stp_with_min),
        "Base punching shear (surrogate)" to stringResource(R.string.stp_punching),
        "Tank Geometry" to stringResource(R.string.stp_geometry),
        "Water Pressure" to stringResource(R.string.stp_pressure),
        "Wall Thickness" to stringResource(R.string.stp_wall_t),
        "Wall Reinforcement" to stringResource(R.string.stp_wall_r),
        "Base Reinforcement" to stringResource(R.string.stp_base_r),
        "Safety Checks" to stringResource(R.string.stp_safety),
        "Flexure · shear · crack width" to stringResource(R.string.stp_flex_shear_crack),
        "Applicability, load model and critical perimeter unverified; no verdict" to stringResource(R.string.stp_punch_note),
        "Shear reinforcement / drop required" to stringResource(R.string.stp_fs_need_reinf),
        "OK with punching shear reinforcement (Vu > Vc without it)" to stringResource(R.string.stp_fs_ok_reinf),
        "Exceeds limit" to stringResource(R.string.stp_fs_exceeds),
        "Deflection (estimate)" to stringResource(R.string.stp_fs_defl_est),
        // The engines say "did not run"; the older wording stays mapped below because a saved design
        // carries the text it was calculated with.
        "did not run" to stringResource(R.string.stp_not_assessed),
        "t ≥ tmin (code crack/serviceability)" to stringResource(R.string.stp_t_min),
        "at water depth" to stringResource(R.string.stp_at_depth),
        "checks passed" to stringResource(R.string.stp_checks_passed),
        "mm²/m; provided" to stringResource(R.string.stp_provided),
        "mm²/m at " to stringResource(R.string.stp_mm2_at),
        "mm spacing" to stringResource(R.string.stp_spacing)
    )
    val pairs2 = listOf(
        "Slab Calculation Steps" to stringResource(R.string.stp_slab_title),
        "Column Strip Moment" to stringResource(R.string.stp_col_strip_m),
        "Column Strip Steel" to stringResource(R.string.stp_col_strip_s),
        "Middle Strip Moment" to stringResource(R.string.stp_mid_strip_m),
        "Middle Strip Steel" to stringResource(R.string.stp_mid_strip_s),
        "Static Moment" to stringResource(R.string.stp_static_m),
        "Factored Load" to stringResource(R.string.stp_factored),
        "Ultimate Loads" to stringResource(R.string.stp_ult_loads),
        "Ultimate Load" to stringResource(R.string.stp_ult_load),
        "Punching Shear" to stringResource(R.string.stp_punching_shear),
        "Shear Check" to stringResource(R.string.stp_shear_check),
        "Deflection" to stringResource(R.string.stp_deflection),
        "Main Flexural Steel" to stringResource(R.string.stp_main_flex),
        "Main Steel" to stringResource(R.string.stp_main_steel),
        "Secondary Steel" to stringResource(R.string.stp_second_steel),
        "Distribution Steel" to stringResource(R.string.stp_dist_steel),
        "Minimum Thickness" to stringResource(R.string.stp_min_t),
        "Design Moment" to stringResource(R.string.stp_design_m),
        "Design Shear" to stringResource(R.string.stp_design_v),
        "Flexural Steel" to stringResource(R.string.stp_flex_steel),
        "Overall Safety" to stringResource(R.string.stp_overall),
        "Active Earth Pressure" to stringResource(R.string.stp_active_ep),
        "Axial Capacity" to stringResource(R.string.stp_axial_cap),
        "Slenderness" to stringResource(R.string.stp_slender),
        "Eccentricity" to stringResource(R.string.stp_eccent),
        "Settlement" to stringResource(R.string.stp_settle),
        "Soil Bearing Check" to stringResource(R.string.stp_soil_bearing),
        "Footing Dimensions" to stringResource(R.string.stp_ft_dims),
        "Flexural Demand" to stringResource(R.string.stp_flex_demand),
        "Shear Demand" to stringResource(R.string.stp_shear_demand),
        "Shear Reinforcement" to stringResource(R.string.stp_shear_r),
        "Vertical Reinforcement" to stringResource(R.string.stp_vert_r),
        "Horizontal Reinforcement" to stringResource(R.string.stp_horiz_r),
        "Flat Slab Calculation Steps" to stringResource(R.string.stp_fs_title)
    )
    val unsafe = stringResource(R.string.stp_unsafe)
    val safe = stringResource(R.string.stp_safe)
    return { text ->
        var out = text
        // Longest key first: a short key that is a substring of a longer one (e.g.
        // "Slab Calculation Steps" inside "Flat Slab Calculation Steps") must not win the replace.
        (pairs + pairs2).sortedByDescending { it.first.length }.forEach { (en, ar) -> out = out.replace(en, ar) }
        out = Regex("\\bUNSAFE\\b").replace(out, unsafe)
        Regex("\\bSAFE\\b").replace(out, safe)
    }
}

/**
 * True when the step's own text says the check behind it was not assessed. Such a step is a status
 * report, not a result, and the shared steps card leaves it out.
 */
private fun CalculationStep.reportsNoAssessment(): Boolean {
    val text = "$title $subtitle $formula $formulaWithValues $result"
    return ASSESSMENT_PHRASE.containsMatchIn(text)
}

@Composable
private fun StepRow(step: CalculationStep) {
    val loc = rememberStepLocalizer()
    val statusColor = when (step.status) {
        StepStatus.CHECK_PASS -> Color(0xFF2E7D32)
        StepStatus.CHECK_FAIL -> MaterialTheme.colorScheme.error
        StepStatus.WARNING -> Color(0xFFE67E22)
        else -> MaterialTheme.colorScheme.primary
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(statusColor.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = step.stepNumber.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = loc(step.title),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                when (step.status) {
                    StepStatus.CHECK_PASS -> Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    StepStatus.CHECK_FAIL -> Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    else -> Unit
                }
            }
            if (step.formula.isNotBlank()) {
                AppTextBlock(
                    text = loc(step.formula),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (step.formulaWithValues.isNotBlank()) {
                AppTextBlock(
                    text = loc(step.formulaWithValues).let { if (isArabicUi() && it.any { c -> c in '\u0600'..'\u06FF' }) "\u2066" + it + "\u2069" else it },
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            AppTextBlock(
                text = buildString {
                    append(loc(step.result))
                    if (step.unit.isNotBlank()) append("  [${step.unit}]")
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = statusColor
            )
            if (step.codeReference.isNotBlank()) {
                AppTextBlock(
                    text = loc(step.codeReference),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
