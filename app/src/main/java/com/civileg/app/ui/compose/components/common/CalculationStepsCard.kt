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
import com.civileg.app.ui.components.AppTextRole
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
import com.civileg.app.domain.entities.CalculationStepList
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
    // Every step is listed, including one that reports a check the engine did not make: the report prints that row,
    // so the screen shows it too. Nothing is decided by what a row's text happens to say.
    val sorted = CalculationStepList.shown(steps)
    if (sorted.isEmpty()) return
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
            // The edition qualifier is one fact about the whole trace, so it is printed once here, above the first
            // row, instead of as a suffix on every reference. Repeated on every row it is text a reader stops reading,
            // and the row that genuinely has no basis disappears into it.
            AppTextBlock(
                text = stringResource(R.string.steps_basis_notice),
                role = AppTextRole.Note
            )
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
        }
    }
}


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
        "Not assessed" to stringResource(R.string.stp_not_assessed_lc),
        "NOT ASSESSED" to stringResource(R.string.stp_not_assessed),
        "at water depth" to stringResource(R.string.stp_at_depth),
        // The twelve titles the list did not carry, so an Arabic card printed the engine's English beside Arabic rows.
        // "Step ${steps.size + 1}: $title" and "Strap Design ${i + 1}" are templates built in code, not labels, and are
        // left to fall through.
        "Cover" to stringResource(R.string.step_cover),
        "Geometry" to stringResource(R.string.step_geometry),
        "Group Efficiency" to stringResource(R.string.step_group_efficiency),
        "Heel Top Steel" to stringResource(R.string.step_heel_top_steel),
        "Lateral Capacity (per pile)" to stringResource(R.string.step_lateral_per_pile),
        "Pile Reinforcement" to stringResource(R.string.step_pile_reinforcement),
        "Reinforcement" to stringResource(R.string.step_reinforcement),
        "Service Load and Plan Area" to stringResource(R.string.step_service_load_area),
        "Single Pile Capacity" to stringResource(R.string.step_single_pile_capacity),
        "Stem Bar Anchorage Into Base" to stringResource(R.string.step_stem_bar_anchorage),
        "Stem Shear" to stringResource(R.string.step_stem_shear),
        "Toe Bottom Steel" to stringResource(R.string.step_toe_bottom_steel),
        "checks passed" to stringResource(R.string.stp_checks_passed),
        "mm²/m; provided" to stringResource(R.string.stp_provided),
        // A step whose rule is the app's own says so in the reader's language instead of printing English on an Arabic card.
        "App rule: plan area and proportions are the app's own; no clause fixes them" to stringResource(R.string.stp_app_plan),
        "App rule: the allowable bearing is the value you entered; no clause number is held for the comparison" to stringResource(R.string.stp_app_bearing_ecp),
        "App rule: the allowable bearing is the value you entered; no SBC 304 clause number is held for the comparison" to stringResource(R.string.stp_app_bearing),
        "App rule: the minimum steel governs; its clause is not yet read from the print" to stringResource(R.string.stp_app_min_steel),
        "mm²/m at " to stringResource(R.string.stp_mm2_at),
        "mm spacing" to stringResource(R.string.stp_spacing),
        // The engine explains why a row was not computed in the same sentence that cites its clause, and the
        // sentence reached an Arabic card in English because no pair carried it. These twelve fragments are the
        // explanations a reader reads; the clause that leads each sentence stays Latin and untouched, because a
        // clause number is a clause number in either language. The prose is paired and the identifier in front of
        // it is not, so an Arabic card prints "ACI 318 24.3.2: <Arabic>".
        // Where the prose itself carries a table reference, the reference stays in place inside the Arabic sentence
        // and the Arabic resource holds it in written order, the way every other Arabic reference is held.
        // Two pairs differ only in case because the same sentence starts one engine string and continues another.
        // An engine sentence no pair covers still falls through in English rather than being guessed at.
        "no provided steel, so there is no bar spacing to limit" to stringResource(R.string.stp_exp_no_steel_spacing),
        "no effective depth, so fs cannot be read from the moment" to stringResource(R.string.stp_exp_no_effective_depth),
        "no service moment and no fy, so fs cannot be read" to stringResource(R.string.stp_exp_no_service_moment),
        "the deep-beam path does not reach the spacing check" to stringResource(R.string.stp_exp_deep_beam_spacing),
        "torsion neglected" to stringResource(R.string.stp_exp_torsion_neglected),
        "Not checked: the flexure row is refused, so this member has no bar to anchor" to stringResource(R.string.stp_exp_flexure_refused),
        "not assessed - this page supplies no available embedment, so there is nothing to compare the required length with" to stringResource(R.string.stp_exp_no_embedment),
        "The length assumes a straight end (Table 4-7 alpha 1.00)" to stringResource(R.string.stp_exp_straight_end_cap),
        "the length assumes a straight end (Table 4-7 alpha 1.00)" to stringResource(R.string.stp_exp_straight_end),
        "and no hook is checked" to stringResource(R.string.stp_exp_no_hook),
        "maximum crack width for the exposure class of the tension surface" to stringResource(R.string.stp_exp_crack_width_exposure),
        "other clauses not compared" to stringResource(R.string.stp_exp_other_clauses)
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

@Composable
private fun StepRow(step: CalculationStep) {
    val loc = rememberStepLocalizer()
    val statusColor = when (step.status) {
        StepStatus.CHECK_PASS -> Color(0xFF2E7D32)
        StepStatus.CHECK_FAIL -> MaterialTheme.colorScheme.error
        StepStatus.WARNING -> Color(0xFFE67E22)
        // Not run is neither a pass nor a warning about a number: it is a row that says a check was not made.
        StepStatus.NOT_RUN -> MaterialTheme.colorScheme.onSurfaceVariant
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
                    text = localizeStepFormula(step, loc),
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

/**
 * A step's formula, translated by its stable key when it has one and by its text otherwise.
 *
 * A step whose wording must be free to change sets [CalculationStep.formulaKey]; its translation then comes from the key
 * and the English is ordinary text that can be corrected without losing the Arabic. Everything else still goes through
 * the text lookup, unchanged, so no step that never set a key behaves differently.
 */
@Composable
private fun localizeStepFormula(step: CalculationStep, loc: (String) -> String): String =
    when (step.formulaKey) {
        "tank_t_min" -> stringResource(R.string.stp_t_min_tank)
        else -> loc(step.formula)
    }
