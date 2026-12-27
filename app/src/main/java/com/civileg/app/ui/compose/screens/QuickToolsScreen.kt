// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.utils.QuickToolsEngine
import kotlinx.coroutines.launch

/**
 * How a quick tool says that a field is not a number.
 *
 * These tools had no gate and no message: every Calculate button parsed its fields inside the call and returned, so a
 * blank or mistyped box made the tap do nothing while the form looked filled in. The screen holds one snackbar and
 * provides this to its tabs, so every tool answers in the same place - the same shape and the same words the rebar
 * tools use, rather than each tab inventing its own.
 */
private val LocalQuickToolRefusal = staticCompositionLocalOf<(String) -> Unit> { {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickToolsScreen(onNavigateBack: () -> Unit = {}) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val tabTitles = listOf(
        stringResource(R.string.qt_tab_0),
        stringResource(R.string.qt_tab_1),
        stringResource(R.string.qt_tab_2),
        stringResource(R.string.qt_tab_3),
        stringResource(R.string.qt_tab_4),
        stringResource(R.string.qt_tab_5),
        stringResource(R.string.qt_tab_6),
        stringResource(R.string.qt_tab_7),
        stringResource(R.string.qt_tab_8),
        stringResource(R.string.qt_tab_9),
        stringResource(R.string.qt_tab_10)
    )
    var selectedTab by remember { mutableStateOf(0) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.home_quick_tools), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        CompositionLocalProvider(LocalQuickToolRefusal provides { label ->
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.qt_enter_number, label),
                    duration = SnackbarDuration.Long
                )
            }
        }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 8.dp,
                containerColor = Color.Transparent,
                divider = {}
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            AppText(
                                title,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp
                            )
                        }
                    )
                }
            }

            when (selectedTab) {
                0 -> RebarWeightTab()
                1 -> RebarSubstitutionTab()
                2 -> DevelopmentLengthTab()
                3 -> ConcreteBatchTab()
                4 -> PreDimensioningTab()
                5 -> SlopeTab()
                6 -> MasonryTab()
                7 -> FormworkTab()
                8 -> UnitConverterTab()
                9 -> EarthworkVolumeTab()
                10 -> PlasterPaintTab()
            }
        }
        }
    }
}

// ── helpers ────────────────────────────────────────────────
@Composable
private fun QInput(label: String, value: String, onChange: (String) -> Unit, kt: KeyboardType = KeyboardType.Decimal, mod: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { AppText(label, fontSize = 13.sp) },
        modifier = mod.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = kt),
        shape = RoundedCornerShape(12.dp), textStyle = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun QRow(label: String, value: String, bold: Boolean = false) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(value, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}
}

@Composable
private fun QCard(content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

// ── Tab 0: Rebar Weight ───────────────────────────────────
@Composable
private fun RebarWeightTab() {
    var d by remember { mutableStateOf("16") }
    var len by remember { mutableStateOf("12.0") }
    var cnt by remember { mutableStateOf("10") }
    var res by remember { mutableStateOf<QuickToolsEngine.RebarWeightResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_rebar_weight_count), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_diameter_mm), d, { d = it })
            QInput(stringResource(R.string.qt_length_per_bar_m), len, { len = it })
            QInput(stringResource(R.string.qt_number_of_bars), cnt, { cnt = it }, KeyboardType.Number)
            val weightFields = listOf(
                ToolField(stringResource(R.string.qt_diameter_mm), d),
                ToolField(stringResource(R.string.qt_length_per_bar_m), len),
                ToolField(stringResource(R.string.qt_number_of_bars), cnt, wholeNumber = true)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(weightFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                res = QuickToolsEngine.calculateRebarWeight(d.trim().toDouble(), len.trim().toDouble(), cnt.trim().toInt())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_weight_kg_m), "%.3f".format(r.weightPerMeterKg))
                QRow(stringResource(R.string.qt_total_length_m), "%.2f".format(r.totalLengthM))
                QRow(stringResource(R.string.qt_total_weight_kg), "%.2f".format(r.totalWeightKg))
                QRow(stringResource(R.string.qt_total_weight_ton), "%.3f".format(r.totalWeightTon))
                QRow(stringResource(R.string.qt_area_per_bar_mm), "%.1f".format(r.singleBarAreaMm2))
                QRow(stringResource(R.string.qt_total_area_mm), "%.1f".format(r.totalAreaMm2))
                QRow(stringResource(R.string.qt_total_area_cm), "%.2f".format(r.totalAreaCm2))
                QRow(stringResource(R.string.qt_12m_bars_per_ton), r.bars12mPerTon.toString())
            }
        }
    }
}

// ── Tab 1: Rebar Substitution ──────────────────────────────
@Composable
internal fun RebarSubstitutionTab() {
    var cnt by remember { mutableStateOf("6") }
    var d1 by remember { mutableStateOf("16") }
    var d2 by remember { mutableStateOf("12") }
    var res by remember { mutableStateOf<QuickToolsEngine.RebarSubstitutionResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_equivalent_rebar_substitution), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_original_count), cnt, { cnt = it }, KeyboardType.Number)
            QInput(stringResource(R.string.qt_original_diameter_mm), d1, { d1 = it })
            QInput(stringResource(R.string.qt_new_diameter_mm), d2, { d2 = it })
            val substitutionFields = listOf(
                ToolField(stringResource(R.string.qt_original_count), cnt, wholeNumber = true),
                ToolField(stringResource(R.string.qt_original_diameter_mm), d1),
                ToolField(stringResource(R.string.qt_new_diameter_mm), d2)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(substitutionFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                res = QuickToolsEngine.calculateRebarSubstitution(cnt.trim().toInt(), d1.trim().toDouble(), d2.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_original_area_mm), "%.1f".format(r.origAreaMm2))
                QRow(stringResource(R.string.qt_new_diameter_mm), "%.0f".format(r.newDiameterMm))
                QRow(stringResource(R.string.qt_required_count), r.requiredCount.toString(), true)
                QRow(stringResource(R.string.qt_provided_area_mm), "%.1f".format(r.providedAreaMm2))
                QRow(stringResource(R.string.qt_area_difference_mm), "%.1f".format(r.areaDifferenceMm2))
                QRow(stringResource(R.string.qt_change), "%.2f".format(r.percentageChange))
                QRow(stringResource(R.string.qt_area_check), stringResource(if (r.isSafe) R.string.qt_area_pass else R.string.qt_area_fail))
            }
        }
    }
}

// ── Tab 2: Development Length ──────────────────────────────
@Composable
private fun DevelopmentLengthTab() {
    var code by remember { mutableStateOf("ECP_203") }
    var d by remember { mutableStateOf("16") }
    var fc by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var top by remember { mutableStateOf(false) }
    var res by remember { mutableStateOf<QuickToolsEngine.DevelopmentLengthResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_development_length_lap_splice), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = code, onValueChange = {}, readOnly = true, label = { AppText(stringResource(R.string.qt_code)) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                DropdownSelector(options = listOf("ECP_203", "ACI_318", "SBC_304"), selected = code, onSelect = { code = it })
            }
            QInput(stringResource(R.string.qt_diameter_mm), d, { d = it })
            QInput(stringResource(R.string.qt_fc_fcu_mpa), fc, { fc = it })
            QInput(stringResource(R.string.qt_fy_mpa), fy, { fy = it })
            Row(
                modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = top, role = Role.Checkbox, onValueChange = { top = it }),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = top, onCheckedChange = null)
                AppText(stringResource(R.string.qt_top_bar))
            }
            val devFields = listOf(
                ToolField(stringResource(R.string.qt_diameter_mm), d),
                ToolField(stringResource(R.string.qt_fc_fcu_mpa), fc),
                ToolField(stringResource(R.string.qt_fy_mpa), fy)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(devFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val dd = d.trim().toDouble()
                val fcc = fc.trim().toDouble()
                val fyy = fy.trim().toDouble()
                val c = when (code) { "ACI_318" -> QuickToolsEngine.CodeStandard.ACI_318; "SBC_304" -> QuickToolsEngine.CodeStandard.SBC_304; else -> QuickToolsEngine.CodeStandard.ECP_203 }
                val pos = if (top) QuickToolsEngine.BarPosition.TOP else QuickToolsEngine.BarPosition.BOTTOM
                res = QuickToolsEngine.calculateDevelopmentAndSplice(c, dd, fcc, fyy, QuickToolsEngine.StressType.TENSION, pos)
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_code), r.code.name)
                QRow(stringResource(R.string.qt_basic_ld_cm), "%.1f".format(r.basicLdCm))
                QRow(stringResource(R.string.qt_ld_multiple_d), "%.1f".format(r.basicLdMultiple))
                QRow(stringResource(R.string.qt_splice_class_a_cm), "%.1f".format(r.tensionSpliceClassACm))
                QRow(stringResource(R.string.qt_splice_class_b_cm), "%.1f".format(r.tensionSpliceClassBCm))
                QRow(stringResource(R.string.qt_compression_splice_cm), "%.1f".format(r.compressionSpliceCm))
                QRow(stringResource(R.string.qt_90_hook_mm), "%.0f".format(r.standard90HookMm))
                QRow(stringResource(R.string.qt_180_hook_mm), "%.0f".format(r.standard180HookMm))
                AppText(r.explanation, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Tab 3: Concrete Batch ──────────────────────────────────
@Composable
internal fun ConcreteBatchTab() {
    var vol by remember { mutableStateOf("10.0") }
    var bags by remember { mutableStateOf("7.0") }
    var res by remember { mutableStateOf<QuickToolsEngine.ConcreteBatchResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_concrete_volume_batch), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_volume_m), vol, { vol = it })
            QInput(stringResource(R.string.qt_cement_bags_per_m), bags, { bags = it })
            val batchFields = listOf(
                ToolField(stringResource(R.string.qt_volume_m), vol),
                ToolField(stringResource(R.string.qt_cement_bags_per_m), bags)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(batchFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                res = QuickToolsEngine.calculateConcreteBatch(vol.trim().toDouble(), bags.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_volume_m), "%.2f".format(r.volumeM3))
                QRow(stringResource(R.string.qt_cement_kg_m), "%.0f".format(r.cementContentKgPerM3))
                QRow(stringResource(R.string.qt_total_cement_kg), "%.0f".format(r.totalCementKg))
                QRow(stringResource(R.string.qt_cement_bags_50kg), r.totalCementBags50Kg.toString(), true)
                QRow(stringResource(R.string.qt_cement_ton), "%.2f".format(r.totalCementTon))
                QRow(stringResource(R.string.qt_sand_m), "%.2f".format(r.sandVolumeM3))
                QRow(stringResource(R.string.qt_gravel_m), "%.2f".format(r.gravelVolumeM3))
                QRow(stringResource(R.string.qt_water_l), "%.0f".format(r.waterLiters))
            }
        }
    }
}

// ── Tab 4: Pre-Dimensioning ────────────────────────────────
@Composable
internal fun PreDimensioningTab() {
    var type by remember { mutableStateOf("BEAM_SIMPLE") }
    var span by remember { mutableStateOf("6.0") }
    var res by remember { mutableStateOf<QuickToolsEngine.PreDimensioningResult?>(null) }
    val types = QuickToolsEngine.StructuralMemberType.values().map { it.name }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_structural_pre_dimensioning), fontWeight = FontWeight.Bold)
            QSelect(label = stringResource(R.string.qt_member_type), options = types, selected = type, onSelect = { type = it })
            QInput(stringResource(R.string.qt_span_m), span, { span = it })
            val preDimFields = listOf(ToolField(stringResource(R.string.qt_span_m), span))
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(preDimFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val t = QuickToolsEngine.StructuralMemberType.valueOf(type)
                res = QuickToolsEngine.calculatePreDimensioning(t, span.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_member_type), qtDisplay(r.memberType.name))
                QRow(stringResource(R.string.qt_span_m), "%.2f".format(r.spanM))
                QRow(stringResource(R.string.qt_depth_cm), "%.0f".format(r.recommendedDepthCm), true)
                QRow(stringResource(R.string.qt_total_thickness_cm), "%.0f".format(r.recommendedTotalThicknessCm))
                QRow(stringResource(R.string.qt_width_cm), "%.0f".format(r.recommendedWidthCm))
                AppText(r.formulaUsed, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AppText(r.notes, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Tab 5: Slope ──────────────────────────────────────────
@Composable
internal fun SlopeTab() {
    var l1 by remember { mutableStateOf("10.0") }
    var l2 by remember { mutableStateOf("10.5") }
    var dist by remember { mutableStateOf("25.0") }
    var res by remember { mutableStateOf<QuickToolsEngine.SlopeLevelResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_slope_level_difference), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_level_1_m), l1, { l1 = it })
            QInput(stringResource(R.string.qt_level_2_m), l2, { l2 = it })
            QInput(stringResource(R.string.qt_horizontal_distance_m), dist, { dist = it })
            val slopeFields = listOf(
                ToolField(stringResource(R.string.qt_level_1_m), l1),
                ToolField(stringResource(R.string.qt_level_2_m), l2),
                ToolField(stringResource(R.string.qt_horizontal_distance_m), dist)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(slopeFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                res = QuickToolsEngine.calculateSlope(l1.trim().toDouble(), l2.trim().toDouble(), dist.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_elevation_diff_m), "%.3f".format(r.elevationDifferenceM))
                QRow(stringResource(R.string.qt_elevation_diff_cm), "%.1f".format(r.elevationDifferenceCm))
                QRow(stringResource(R.string.qt_slope), "%.2f".format(r.slopePercentage))
                QRow(stringResource(R.string.qt_slope_ratio_1_x), "%.1f".format(r.slopeRatio1ToX))
                QRow(stringResource(R.string.qt_angle_deg), "%.2f".format(r.slopeAngleDegrees))
                QRow(stringResource(R.string.qt_direction), qtDisplay(r.direction.name))
            }
        }
    }
}

// ── Tab 6: Masonry ────────────────────────────────────────
@Composable
internal fun MasonryTab() {
    var area by remember { mutableStateOf("20.0") }
    var brick by remember { mutableStateOf("RED_BRICK_25_12_6") }
    var thick by remember { mutableStateOf("HALF_BRICK_12CM") }
    var res by remember { mutableStateOf<QuickToolsEngine.MasonryResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_brickwork_mortar), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_wall_area_m), area, { area = it })
            QSelect(label = stringResource(R.string.qt_brick_type), options = QuickToolsEngine.BrickType.values().map { it.name }, selected = brick, onSelect = { brick = it })
            QSelect(label = stringResource(R.string.qt_thickness), options = QuickToolsEngine.WallThickness.values().map { it.name }, selected = thick, onSelect = { thick = it })
            val masonryFields = listOf(ToolField(stringResource(R.string.qt_wall_area_m), area))
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(masonryFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val b = QuickToolsEngine.BrickType.valueOf(brick)
                val t = QuickToolsEngine.WallThickness.valueOf(thick)
                res = QuickToolsEngine.calculateMasonry(area.trim().toDouble(), b, t)
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_wall_area_m), "%.2f".format(r.wallAreaM2))
                QRow(stringResource(R.string.qt_bricks), r.numberOfBricks.toString(), true)
                QRow(stringResource(R.string.qt_mortar_m), "%.2f".format(r.mortarVolumeM3))
                QRow(stringResource(R.string.qt_cement_bags_50kg), r.cementBags50Kg.toString())
                QRow(stringResource(R.string.qt_sand_m), "%.2f".format(r.sandVolumeM3))
            }
        }
    }
}

// ── Tab 7: Formwork ───────────────────────────────────────
@Composable
internal fun FormworkTab() {
    var type by remember { mutableStateOf("VERTICAL_SIDES") }
    var span by remember { mutableStateOf("4.0") }
    var res by remember { mutableStateOf<QuickToolsEngine.FormworkStrippingResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_formwork_stripping_time), fontWeight = FontWeight.Bold)
            QSelect(label = stringResource(R.string.qt_element_type), options = QuickToolsEngine.FormworkElementType.values().map { it.name }, selected = type, onSelect = { type = it })
            QInput(stringResource(R.string.qt_span_m), span, { span = it })
            val formworkFields = listOf(ToolField(stringResource(R.string.qt_span_m), span))
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(formworkFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val t = QuickToolsEngine.FormworkElementType.valueOf(type)
                res = QuickToolsEngine.calculateFormworkStrippingTime(t, span.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_element_type), qtDisplay(r.elementType.name))
                QRow(stringResource(R.string.qt_span_m), "%.2f".format(r.spanM))
                QRow(stringResource(R.string.qt_min_days_ordinary), r.minimumDaysOrdinaryCement.toString(), true)
                QRow(stringResource(R.string.qt_min_days_rapid), r.minimumDaysRapidCement.toString())
                AppText(r.codeFormula, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AppText(r.safetyRule, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


/** Presentation names for engine identifiers; unknown identifiers (e.g. code names) pass through unchanged. */
@Composable
private fun qtDisplay(name: String): String = when (name) {
    "BEAM_SIMPLE" -> stringResource(R.string.qtd_beam_simple)
    "BEAM_CONTINUOUS_ONE_END" -> stringResource(R.string.qtd_beam_continuous_one_end)
    "BEAM_CONTINUOUS_BOTH_ENDS" -> stringResource(R.string.qtd_beam_continuous_both_ends)
    "BEAM_CANTILEVER" -> stringResource(R.string.qtd_beam_cantilever)
    "SOLID_SLAB_ONE_WAY_SIMPLE" -> stringResource(R.string.qtd_solid_slab_one_way_simple)
    "SOLID_SLAB_ONE_WAY_CONTINUOUS" -> stringResource(R.string.qtd_solid_slab_one_way_continuous)
    "SOLID_SLAB_CANTILEVER" -> stringResource(R.string.qtd_solid_slab_cantilever)
    "FLAT_SLAB_WITHOUT_DROPS" -> stringResource(R.string.qtd_flat_slab_without_drops)
    "FLAT_SLAB_WITH_DROPS" -> stringResource(R.string.qtd_flat_slab_with_drops)
    "HORDI_SLAB_ONE_WAY" -> stringResource(R.string.qtd_hordi_slab_one_way)
    "ASCENDING" -> stringResource(R.string.qtd_ascending)
    "DESCENDING" -> stringResource(R.string.qtd_descending)
    "LEVEL" -> stringResource(R.string.qtd_level)
    "RED_BRICK_25_12_6" -> stringResource(R.string.qtd_red_brick_25_12_6)
    "CONCRETE_BLOCK_40_20_20" -> stringResource(R.string.qtd_concrete_block_40_20_20)
    "CONCRETE_BLOCK_40_20_12" -> stringResource(R.string.qtd_concrete_block_40_20_12)
    "HALF_BRICK_12CM" -> stringResource(R.string.qtd_half_brick_12cm)
    "FULL_BRICK_25CM" -> stringResource(R.string.qtd_full_brick_25cm)
    "BLOCK_20CM" -> stringResource(R.string.qtd_block_20cm)
    "VERTICAL_SIDES" -> stringResource(R.string.qtd_vertical_sides)
    "SLAB_BEAM_SOFFIT" -> stringResource(R.string.qtd_slab_beam_soffit)
    "CANTILEVER" -> stringResource(R.string.qtd_cantilever)
    "Length" -> stringResource(R.string.qtd_length)
    "Area" -> stringResource(R.string.qtd_area)
    "Volume" -> stringResource(R.string.qtd_volume)
    "Mass" -> stringResource(R.string.qtd_mass)
    "Force" -> stringResource(R.string.qtd_force)
    "Stress" -> stringResource(R.string.qtd_stress)
    "Moment" -> stringResource(R.string.qtd_moment)
    else -> name
}

/** One full-width read-only field that opens a menu when tapped. Replaces the old field plus outline button row, whose button took the whole row and squeezed the field to nothing. */
@Composable
private fun QSelect(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = qtDisplay(selected), onValueChange = {}, readOnly = true,
            label = { AppText(label, fontSize = 13.sp) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
        )
        Box(Modifier.matchParentSize().testTag("qt_select").clickable { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { AppText(qtDisplay(opt)) }, modifier = Modifier.testTag("qt_option"), onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}

@Composable
private fun DropdownSelector(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    display: @Composable (String) -> String = { qtDisplay(it) }
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AppButton(
            label = display(selected),
            onClick = { expanded = true },
            style = AppButtonStyle.Outline,
            fontSize = 13.sp
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { AppText(display(opt)) },
                    onClick = { onSelect(opt); expanded = false }
                )
            }
        }
    }
}

// ── Tab 8: Unit Converter ─────────────────────────────────
@Composable
private fun UnitConverterTab() {
    var qtyType by remember { mutableStateOf("Length") }
    var value by remember { mutableStateOf("1") }
    var fromUnit by remember { mutableStateOf("m") }
    var toUnit by remember { mutableStateOf("ft") }
    var result by remember { mutableStateOf<Double?>(null) }

    val types = QuickToolsEngine.QuantityType.values().map { it.label }
    val unitsForType = QuickToolsEngine.QuantityType.values()
        .firstOrNull { it.label == qtyType }
        ?.let { QuickToolsEngine.unitsFor(it) } ?: emptyList()

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_unit_converter), fontWeight = FontWeight.Bold)
            QSelect(label = stringResource(R.string.qt_quantity), options = types, selected = qtyType, onSelect = { qtyType = it; fromUnit = QuickToolsEngine.unitsFor(QuickToolsEngine.QuantityType.values().first { q -> q.label == it }).firstOrNull() ?: fromUnit; toUnit = fromUnit; result = null })
            QInput(stringResource(R.string.qt_value), value, { value = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = fromUnit, onValueChange = {}, readOnly = true, label = { AppText(stringResource(R.string.qt_from)) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                DropdownSelector(options = unitsForType, selected = fromUnit, onSelect = { fromUnit = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = toUnit, onValueChange = {}, readOnly = true, label = { AppText(stringResource(R.string.qt_to)) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                DropdownSelector(options = unitsForType, selected = toUnit, onSelect = { toUnit = it })
            }
            val converterFields = listOf(ToolField(stringResource(R.string.qt_value), value))
            val refuseConverter = LocalQuickToolRefusal.current
            AppButton(
                label = stringResource(R.string.qt_convert),
                onClick = {
                    val bad = firstUnreadableField(converterFields)
                    if (bad != null) { refuseConverter(bad.label); return@AppButton }
                    val v = value.trim().toDouble()
                    val type = QuickToolsEngine.QuantityType.values().firstOrNull { it.label == qtyType } ?: return@AppButton
                    result = try { QuickToolsEngine.convertUnit(type, v, fromUnit, toUnit) } catch (_: Exception) { null }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        result?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_result), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                AppText(
                    "%.6g  $fromUnit = %.6g  $toUnit".format(value.toDoubleOrNull() ?: 0.0, r),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary
                )
                QRow(stringResource(R.string.qt_reverse, toUnit, fromUnit), "%.6g".format(
                    try {
                        QuickToolsEngine.convertUnit(
                            QuickToolsEngine.QuantityType.values().first { it.label == qtyType },
                            1.0, toUnit, fromUnit
                        )
                    } catch (_: Exception) { 0.0 }
                ))
            }
        }
    }
}

// ── Tab 9: Earthwork Volume ───────────────────────────────
@Composable
internal fun EarthworkVolumeTab() {
    var a1 by remember { mutableStateOf("12.0") }
    var a2 by remember { mutableStateOf("16.0") }
    var dist by remember { mutableStateOf("50.0") }
    var am by remember { mutableStateOf("") }
    var res by remember { mutableStateOf<QuickToolsEngine.EarthworkVolumeResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_earthwork_volume_cut_fill), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_end_area_1_m), a1, { a1 = it })
            QInput(stringResource(R.string.qt_end_area_2_m), a2, { a2 = it })
            QInput(stringResource(R.string.qt_distance_between_sections_m), dist, { dist = it })
            QInput(stringResource(R.string.qt_mid_section_area_m_optional), am, { am = it })
            val earthworkFields = listOf(
                ToolField(stringResource(R.string.qt_end_area_1_m), a1),
                ToolField(stringResource(R.string.qt_end_area_2_m), a2),
                ToolField(stringResource(R.string.qt_distance_between_sections_m), dist)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(earthworkFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val mid = am.trim().toDoubleOrNull() ?: -1.0
                res = QuickToolsEngine.calculateEarthworkVolume(a1.trim().toDouble(), a2.trim().toDouble(), dist.trim().toDouble(), mid)
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_average_end_area_method_m), "%.2f".format(r.averageEndAreaVolumeM3))
                QRow(stringResource(R.string.qt_prismoidal_method_m), "%.2f".format(r.prismoidalVolumeM3), true)
                QRow(stringResource(R.string.qt_prismoidal_correction), "%.2f".format(r.prismoidalCorrectionPct))
                QRow(stringResource(R.string.qt_mid_section_area_m), "%.2f".format(r.midSectionAreaM2))
                QRow(stringResource(R.string.qt_volume_per_meter_run_m_m), "%.2f".format(r.volumePerMeterRunM3))
                AppText(stringResource(R.string.qt_recommended_volume, "%.2f".format(r.recommendedVolumeM3)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ── Tab 10: Plaster & Paint ───────────────────────────────
@Composable
internal fun PlasterPaintTab() {
    var gross by remember { mutableStateOf("100.0") }
    var openings by remember { mutableStateOf("15.0") }
    var thick by remember { mutableStateOf("2.0") }
    var coats by remember { mutableStateOf("2") }
    var coverage by remember { mutableStateOf("10.0") }
    var res by remember { mutableStateOf<QuickToolsEngine.PlasterAndPaintResult?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QCard {
            AppText(stringResource(R.string.qt_plaster_paint_estimator), fontWeight = FontWeight.Bold)
            QInput(stringResource(R.string.qt_gross_wall_area_m), gross, { gross = it })
            QInput(stringResource(R.string.qt_openings_area_m), openings, { openings = it })
            QInput(stringResource(R.string.qt_plaster_thickness_cm), thick, { thick = it })
            QInput(stringResource(R.string.qt_paint_coats), coats, { coats = it }, KeyboardType.Number)
            QInput(stringResource(R.string.qt_paint_coverage_m_l_per_coat), coverage, { coverage = it })
            val plasterFields = listOf(
                ToolField(stringResource(R.string.qt_gross_wall_area_m), gross),
                ToolField(stringResource(R.string.qt_plaster_thickness_cm), thick),
                ToolField(stringResource(R.string.qt_paint_coats), coats, wholeNumber = true),
                ToolField(stringResource(R.string.qt_paint_coverage_m_l_per_coat), coverage)
            )
            val refuse = LocalQuickToolRefusal.current
            AppButton(label = stringResource(R.string.qt_calculate), onClick = {
                val bad = firstUnreadableField(plasterFields)
                if (bad != null) { refuse(bad.label); return@AppButton }
                val o = openings.trim().toDoubleOrNull() ?: 0.0
                res = QuickToolsEngine.calculatePlasterAndPaint(
                    gross.trim().toDouble(), o, thick.trim().toDouble(), coats.trim().toInt(), coverage.trim().toDouble())
            }, modifier = Modifier.fillMaxWidth())
        }
        res?.let { r ->
            QCard {
                AppText(stringResource(R.string.qt_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                QRow(stringResource(R.string.qt_net_plaster_area_m), "%.2f".format(r.netAreaM2), true)
                QRow(stringResource(R.string.qt_plaster_mortar_m), "%.2f".format(r.plasterMortarVolumeM3))
                QRow(stringResource(R.string.qt_cement_bags_50kg), r.plasterCementBags50Kg.toString())
                QRow(stringResource(R.string.qt_sand_m), "%.2f".format(r.plasterSandVolumeM3))
                QRow(stringResource(R.string.qt_paint_required_l), "%.1f".format(r.paintRequiredLiters), true)
                QRow(stringResource(R.string.qt_paint_gallons_us), "%.1f".format(r.paintRequiredLiters / 3.785411784))
            }
        }
    }
}