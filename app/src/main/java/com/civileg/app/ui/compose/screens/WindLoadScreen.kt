package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.civileg.app.domain.calculations.ecp.Ecp201WindSpeedTable
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import android.text.TextPaint
import android.graphics.Paint
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.utils.*
import com.civileg.app.viewmodel.WindLoadViewModel
import com.civileg.app.viewmodel.WindPreset
import kotlin.math.*

// ============================================================
// Color palette
// ============================================================

private val WindArrowColor = Color(0xFF42A5F5)
private val PressurePositive = Color(0xFFE53935)
private val PressureNegative = Color(0xFF1565C0)
private val BuildingFill = Color(0xFFECEFF1)
private val BuildingStroke = Color(0xFF37474F)
private val GroundColor = Color(0xFF8D6E63)
private val AccentGreen = Color(0xFF43A047)
private val AccentOrange = Color(0xFFFF7043)
private val LightBg = Color(0xFFF5F5F5)

// ============================================================
// Main screen
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindLoadScreen(
    viewModel: WindLoadViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val result by viewModel.result.observeAsState()
    val isCalculating by viewModel.isCalculating.observeAsState(false)
    val errorText by viewModel.error.observeAsState()
    // No initial value: the exposure opens unselected, so the page cannot run on the lowest Kz by default.
    val selectedTerrain by viewModel.terrainCategory.observeAsState()
    val selectedOpenings by viewModel.openingsInWindward.observeAsState()
    val selectedRoofType by viewModel.roofType.observeAsState(RoofType.FLAT)

    // Local text-field state
    var basicWindSpeed by remember { mutableStateOf(viewModel.basicWindSpeed.value ?: "") }
    // Which route the value came from: the Table 7-1 picker, or the engineer's own entry. No default city, so this
    // starts false and the page opens saying the value is entered until a location is picked.
    var windSpeedFromTable by remember { mutableStateOf(false) }
    var selectedWindCity by remember { mutableStateOf<Ecp201WindSpeedTable.Entry?>(null) }
    var expandedWindCity by remember { mutableStateOf(false) }
    var buildingHeight by remember { mutableStateOf(viewModel.buildingHeight.value ?: "20.0") }
    var buildingWidth by remember { mutableStateOf(viewModel.buildingWidth.value ?: "15.0") }
    var buildingDepth by remember { mutableStateOf(viewModel.buildingDepth.value ?: "10.0") }
    var roofSlope by remember { mutableStateOf(viewModel.roofSlope.value ?: "0.0") }
    var topographyFactor by remember { mutableStateOf(viewModel.topographyFactor.value ?: "") }
    var numberOfFloors by remember { mutableStateOf(viewModel.numberOfFloors.value ?: "5") }
    var naturalFrequency by remember { mutableStateOf(viewModel.naturalFrequency.value ?: "") }
    var dampingRatio by remember { mutableStateOf(viewModel.dampingRatio.value ?: "") }
    var hasOpenings by remember { mutableStateOf<Boolean?>(viewModel.openingsInWindward.value) }
    var isFlexible by remember { mutableStateOf(viewModel.isFlexibleStructure.value ?: false) }

    val syncToVm = {
        viewModel.basicWindSpeed.postValue(basicWindSpeed)
        viewModel.buildingHeight.postValue(buildingHeight)
        viewModel.buildingWidth.postValue(buildingWidth)
        viewModel.buildingDepth.postValue(buildingDepth)
        viewModel.roofSlope.postValue(roofSlope)
        viewModel.topographyFactor.postValue(topographyFactor)
        viewModel.numberOfFloors.postValue(numberOfFloors)
        viewModel.naturalFrequency.postValue(naturalFrequency)
        viewModel.dampingRatio.postValue(dampingRatio)
        viewModel.openingsInWindward.postValue(hasOpenings)
        viewModel.isFlexibleStructure.postValue(isFlexible)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.wind_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                actions = {
                    IconButton(onClick = {
                        viewModel.resetToDefaults()
                        basicWindSpeed = ""; buildingHeight = "20.0"; buildingWidth = "15.0"
                        buildingDepth = "10.0"; roofSlope = "0.0"
                        topographyFactor = ""; numberOfFloors = "5"; naturalFrequency = ""
                        dampingRatio = ""; hasOpenings = null; isFlexible = false
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.reset))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ---- Presets ----
            PresetRow(onPreset = { viewModel.applyPreset(it); syncToVm() })

            // ---- Wind & terrain ----
            SectionCard(title = stringResource(R.string.wind_wind_terrain)) {
                // ECP 201-2012 Table 7-1 (printed 86) is a location list, so the picker is the primary route: the
                // value is read off the table rather than typed. A location the table does not name keeps the typed
                // route, and the page says which of the two it used - clause 7-4-2 sends an unnamed location to the
                // nearest listed one, so a typed value is the engineer's own, not the table's.
                ExposedDropdownMenuBox(
                    expanded = expandedWindCity,
                    onExpandedChange = { expandedWindCity = !expandedWindCity }
                ) {
                    OutlinedTextField(
                        value = selectedWindCity?.let { "${it.city} — ${it.speedMs.toInt()} m/s" }
                            ?: "Pick a location from ECP 201 Table 7-1 / اختر موقعاً من جدول 7-1",
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText("Location, ECP 201 Table 7-1 / الموقع، جدول 7-1") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedWindCity) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = expandedWindCity,
                        onDismissRequest = { expandedWindCity = false }
                    ) {
                        Ecp201WindSpeedTable.entries.forEach { entry ->
                            DropdownMenuItem(
                                text = { AppText("${entry.city} / ${entry.cityAr} — ${entry.speedMs.toInt()} m/s") },
                                onClick = {
                                    selectedWindCity = entry
                                    basicWindSpeed = entry.speedMs.toInt().toString()
                                    windSpeedFromTable = true
                                    expandedWindCity = false
                                    syncToVm()
                                }
                            )
                        }
                    }
                }
                LabeledTextField(stringResource(R.string.wind_speed), basicWindSpeed, {
                    basicWindSpeed = it
                    windSpeedFromTable = false
                    syncToVm()
                })
                AppText(
                    if (windSpeedFromTable) {
                        "Read from ECP 201-2012 Table 7-1 / مقروءة من جدول 7-1 بكود 201"
                    } else {
                        "Entered by hand, not read from Table 7-1 / مدخلة يدوياً وليست من جدول 7-1"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (windSpeedFromTable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(6.dp))
                AppText(stringResource(R.string.wind_terrain_cat), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TerrainCategory.entries.forEach { tc ->
                        FilterChip(
                            selected = selectedTerrain == tc,
                            onClick = { viewModel.onTerrainSelected(tc) },
                            label = { AppText(windTerrainLabel(tc), fontSize = 11.sp) }
                        )
                    }
                }
            }

            // ---- Building geometry ----
            SectionCard(title = stringResource(R.string.wind_geometry_section)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = buildingHeight, onValueChange = { buildingHeight = it; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_height)) }, modifier = Modifier.weight(1f),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    )
                    OutlinedTextField(
                        value = buildingWidth, onValueChange = { buildingWidth = it; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_width)) }, modifier = Modifier.weight(1f),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    )
                    OutlinedTextField(
                        value = buildingDepth, onValueChange = { buildingDepth = it; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_depth)) }, modifier = Modifier.weight(1f),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = numberOfFloors, onValueChange = { numberOfFloors = it; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_floors)) }, modifier = Modifier.weight(1f),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    )
                    OutlinedTextField(
                        value = topographyFactor, onValueChange = { topographyFactor = it; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_topo)) }, modifier = Modifier.weight(1f),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    )
                }
            }

            // ---- Roof & openings ----
            SectionCard(title = stringResource(R.string.wind_roof_openings)) {
                AppText(stringResource(R.string.wind_roof_type), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RoofType.entries.forEach { rt ->
                        FilterChip(
                            selected = selectedRoofType == rt,
                            onClick = { viewModel.onRoofTypeSelected(rt); roofSlope = viewModel.roofSlope.value ?: "0.0" },
                            label = { AppText(windRoofLabel(rt), fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = roofSlope, onValueChange = { roofSlope = it; syncToVm() },
                    label = { AppText(stringResource(R.string.wind_roof_slope)) }, modifier = Modifier.fillMaxWidth(0.5f),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                )
                Spacer(Modifier.height(8.dp))
                AppText(stringResource(R.string.wind_windward_openings), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // The two GCpi values of SBC 301 Table 26-3. Neither opens selected: the enclosed value is a
                    // factor of three below the partially enclosed one in the internal pressure term.
                    FilterChip(
                        selected = selectedOpenings == false,
                        onClick = { hasOpenings = false; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_openings_enclosed), fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = selectedOpenings == true,
                        onClick = { hasOpenings = true; syncToVm() },
                        label = { AppText(stringResource(R.string.wind_openings_partial), fontSize = 11.sp) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                // Off is the safe direction for a rigid building and the unsafe one for a flexible building, so the
                // switch stays but the result sheet states which gust factor basis it produced.
                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = isFlexible, role = Role.Switch, onValueChange = { isFlexible = it; syncToVm() }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = isFlexible, onCheckedChange = null)
                    Spacer(Modifier.width(6.dp))
                    AppText(stringResource(R.string.wind_flexible), style = MaterialTheme.typography.bodySmall)
                }
                if (isFlexible) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = naturalFrequency, onValueChange = { naturalFrequency = it; syncToVm() },
                            label = { AppText(stringResource(R.string.wind_freq)) }, modifier = Modifier.weight(1f),
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                        )
                        OutlinedTextField(
                            value = dampingRatio, onValueChange = { dampingRatio = it; syncToVm() },
                            label = { AppText(stringResource(R.string.wind_damping)) }, modifier = Modifier.weight(1f),
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                        )
                    }
                }
            }

            // ---- Calculate button ----
            AppButton(
                label = stringResource(R.string.wind_calc_button),
                onClick = { syncToVm(); viewModel.calculate() },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                enabled = !isCalculating,
                loading = isCalculating,
                fontWeight = FontWeight.SemiBold,
                icon = Icons.Default.Calculate
            )

            // ---- Refusal message: names the fields the calculation still needs ----
            errorText?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    AppText(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // ---- Results ----
            result?.let { res ->
                val context = androidx.compose.ui.platform.LocalContext.current

                AppButton(
                    // Was a hardcoded Arabic literal: an English user saw Arabic on this button, and the count
                    // the 11 December note removed was back in it. A resource, both locales, no count.
                    label = stringResource(R.string.export_pdf_pro_report),
                    testTag = "wind_load_export_pdf",
                    onClick = { viewModel.exportToPdf(context) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    containerOverride = MaterialTheme.colorScheme.tertiary,
                    contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary),
                    fontWeight = FontWeight.Bold,
                    icon = Icons.Default.PictureAsPdf
                )

                // The drawing as geometry, the same control the other twelve pages carry. The PDF's drawing is a
                // bitmap; this is the file a detailer can open and measure.
                AppButton(
                    label = stringResource(R.string.wind_load_export_dxf),
                    testTag = "wind_load_export_dxf",
                    onClick = { viewModel.exportToDxf(context) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    containerOverride = MaterialTheme.colorScheme.secondary,
                    contentOverride = onColorFor(MaterialTheme.colorScheme.secondary),
                    fontWeight = FontWeight.Bold,
                    icon = Icons.Default.Description
                )

                // Summary cards
                SummaryCards(result = res)

                // Which basis produced the numbers above
                BasisCard(result = res)

                // Pressure distribution table
                PressureTable(pressures = res.pressureDistribution)

                // Canvas elevation
                ElevationCanvas(result = res)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

// ============================================================
// Reusable components
// ============================================================

@Composable
private fun PresetRow(onPreset: (WindPreset) -> Unit) {
    Column {
        AppText(stringResource(R.string.wind_presets), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WindPreset.entries.forEach { preset ->
                SuggestionChip(
                    onClick = { onPreset(preset) },
                    label = { AppText(windPresetLabel(preset), fontSize = 11.sp) },
                    icon = { Icon(Icons.Default.Apartment, contentDescription = null, modifier = Modifier.size(14.dp)) }
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            AppText(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun LabeledTextField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label) },
        modifier = Modifier.fillMaxWidth(),
        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
        singleLine = true
    )
}

@Composable
private fun ResultValueCard(label: String, value: String, unit: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AppText(label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            Spacer(Modifier.height(2.dp))
            AppText(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
            AppText(unit, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        }
    }
}

// ============================================================
// Summary cards row
// ============================================================

@Composable
private fun SummaryCards(result: WindLoadResult) {
    AppText(stringResource(R.string.wind_results_summary), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ResultValueCard(stringResource(R.string.wind_design_speed), "%.1f".format(result.designWindSpeed), "m/s", AccentOrange, Modifier.weight(1f))
        ResultValueCard(stringResource(R.string.wind_design_pressure), "%.3f".format(result.designWindPressure), "kN/m²", PressureNegative, Modifier.weight(1f))
        ResultValueCard(stringResource(R.string.wind_gust_factor), "%.2f".format(result.gustFactor), "", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        ResultValueCard(stringResource(R.string.wind_base_shear), "%.1f".format(result.totalBaseShear), "kN", PressurePositive, Modifier.weight(1f))
        ResultValueCard(stringResource(R.string.wind_otm), "%.0f".format(result.overturningMoment), "kN·m", Color(0xFF6A1B9A), Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    // Pressure coefficient cards
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ResultValueCard("Windward Pₑ", "%.3f".format(result.externalPressureWindward), "kN/m²", PressurePositive, Modifier.weight(1f))
        ResultValueCard("Leeward Pₑ", "%.3f".format(result.externalPressureLeeward), "kN/m²", PressureNegative, Modifier.weight(1f))
        ResultValueCard("Side Pₑ", "%.3f".format(result.externalPressureSide), "kN/m²", PressureNegative, Modifier.weight(1f))
        ResultValueCard("Roof Pₑ", "%.3f".format(result.externalPressureRoof), "kN/m²", PressureNegative, Modifier.weight(1f))
        ResultValueCard("Internal Pᵢ", "%.3f".format(result.internalPressure), "kN/m²", Color(0xFFFF8F00), Modifier.weight(1f))
    }
}

// ============================================================
// Basis card: the code basis behind the numbers above
// ============================================================

@Composable
private fun BasisCard(result: WindLoadResult) {
    Spacer(Modifier.height(6.dp))
    AppText(stringResource(R.string.wind_basis_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            AppText(result.gustFactorBasis, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            AppText(result.exposureLabel, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            AppText(result.kzBasis, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            AppText(result.cpBasis, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            AppText(result.roofCpBasis, style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace))
        }
    }
}

// ============================================================
// Pressure distribution table
// ============================================================

@Composable
private fun PressureTable(pressures: List<WindPressureAtHeight>) {
    Spacer(Modifier.height(6.dp))
    AppText(stringResource(R.string.wind_pressure_dist), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppText(stringResource(R.string.seismic_floor), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(0.8f))
                AppText(stringResource(R.string.wind_tbl_z), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.wind_tbl_kz), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(0.9f))
                AppText(stringResource(R.string.wind_tbl_vz), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.dynamic_pressure_pz), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1.1f))
                AppText(stringResource(R.string.net_pressure_pnet), style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            }
            HorizontalDivider()
            pressures.forEachIndexed { idx, p ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AppText("${idx + 1}", style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace), modifier = Modifier.weight(0.8f))
                    AppText("%.1f".format(p.height), style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1f))
                    AppText("%.2f".format(p.kzUsed), style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace), modifier = Modifier.weight(0.9f))
                    AppText("%.1f".format(p.velocity), style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1f))
                    AppText("%.3f".format(p.dynamicPressure), style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1.1f))
                    val netColor = if (p.netPressure >= 0) PressurePositive else PressureNegative
                    AppText("%.3f".format(p.netPressure), style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = netColor, fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
                }
                if (idx < pressures.lastIndex) HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray)
            }
        }
    }
}

// ============================================================
// Canvas: building elevation with wind arrows & pressures
// ============================================================

@Composable
private fun ElevationCanvas(result: WindLoadResult) {
    Spacer(Modifier.height(6.dp))
    AppText(stringResource(R.string.wind_elevation_diag), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .padding(8.dp)
        ) {
            val pressures = result.pressureDistribution
            if (pressures.isEmpty()) return@Canvas

            val totalHeight = pressures.last().height
            val canvasW = size.width
            val canvasH = size.height

            // Margins
            val leftM = 60.dp.toPx()
            val rightM = 60.dp.toPx()
            val topM = 30.dp.toPx()
            val bottomM = 40.dp.toPx()

            val drawW = canvasW - leftM - rightM
            val drawH = canvasH - topM - bottomM

            if (drawW <= 0 || drawH <= 0) return@Canvas

            // Scale: pixels per metre
            val scaleX = drawW / (totalHeight * 0.7)   // building width in drawing
            val scaleY = drawH / (totalHeight * 1.15)  // leave room for arrows above roof
            val scale = minOf(scaleX, scaleY).toFloat()

            val bldgDrawW = (totalHeight * 0.6 * scale).toFloat()
            val bldgDrawH = (totalHeight * scale).toFloat()

            val bldgLeft = leftM + (drawW - bldgDrawW) / 2
            val bldgRight = bldgLeft + bldgDrawW
            val bldgTop = topM + drawH - bldgDrawH
            val bldgBottom = topM + drawH

            val floorHeightPx = bldgDrawH / pressures.size

            // --- Ground ---
            drawLine(
                color = GroundColor, start = Offset(0f, bldgBottom), end = Offset(canvasW, bldgBottom),
                strokeWidth = 3f
            )
            // Hatching below ground
            for (i in 0..20) {
                val x1 = i * 25f
                drawLine(
                    color = GroundColor.copy(alpha = 0.4f),
                    start = Offset(x1, bldgBottom),
                    end = Offset(x1 + 12f, bldgBottom + 10f),
                    strokeWidth = 1f
                )
            }

            // --- Building outline ---
            drawRect(
                color = BuildingFill,
                topLeft = Offset(bldgLeft, bldgTop),
                size = Size(bldgDrawW, bldgDrawH)
            )
            drawRect(
                color = BuildingStroke,
                topLeft = Offset(bldgLeft, bldgTop),
                size = Size(bldgDrawW, bldgDrawH),
                style = Stroke(width = 2f)
            )

            // --- Floor lines ---
            for (i in 1 until pressures.size) {
                val y = bldgBottom - i * floorHeightPx
                drawLine(
                    color = BuildingStroke.copy(alpha = 0.3f),
                    start = Offset(bldgLeft, y), end = Offset(bldgRight, y),
                    strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                )
            }

            // --- Max net pressure for scaling arrows ---
            val maxAbsPressure = pressures.maxOfOrNull { abs(it.netPressure) } ?: 1.0
            val maxArrowLen = 50.dp.toPx()

            // --- Wind arrows (left side – windward) and pressure labels ---
            pressures.forEachIndexed { idx, p ->
                val y = bldgBottom - (idx + 1) * floorHeightPx + floorHeightPx / 2
                val arrowLen = ((abs(p.netPressure) / maxAbsPressure) * maxArrowLen).toFloat()

                // Wind direction arrows (pointing right, on the left of building)
                val arrowStartX = (bldgLeft - arrowLen - 8.dp.toPx())
                val arrowEndX = (bldgLeft - 4.dp.toPx())
                drawWindArrow(arrowStartX, y.toFloat(), arrowEndX, y.toFloat(), WindArrowColor, 2f)

                // Pressure value on the left
                val leftTextPaint = android.text.TextPaint().apply {
                    color = (if (p.netPressure >= 0) PressurePositive.toArgb() else PressureNegative.toArgb())
                    textSize = 9.sp.toPx()
                    isFakeBoldText = true
                    textAlign = android.graphics.Paint.Align.RIGHT
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "%.2f".format(p.netPressure),
                    arrowStartX - 2.dp.toPx(), y.toFloat() + 4.sp.toPx(),
                    leftTextPaint
                )

                // Floor number on the right
                val rightTextPaint = android.text.TextPaint().apply {
                    color = BuildingStroke.toArgb()
                    textSize = 9.sp.toPx()
                    textAlign = android.graphics.Paint.Align.LEFT
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "F${idx + 1}",
                    bldgRight + 6.dp.toPx(), y.toFloat() + 4.sp.toPx(),
                    rightTextPaint
                )

                // Height label
                if (idx == pressures.lastIndex) {
                    val heightTextPaint = android.text.TextPaint().apply {
                        color = BuildingStroke.toArgb()
                        textSize = 10.sp.toPx()
                        isFakeBoldText = true
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "H=${p.height}m",
                        bldgLeft + bldgDrawW / 2 - 16.dp.toPx(), bldgTop - 6.dp.toPx(),
                        heightTextPaint
                    )
                }
            }

            // --- Leeward suction arrows (right side, pointing right → away from building) ---
            pressures.forEachIndexed { idx, p ->
                val y = bldgBottom - (idx + 1) * floorHeightPx + floorHeightPx / 2
                val leewardAbs = abs(result.externalPressureLeeward)
                val arrowLen = ((leewardAbs / maxAbsPressure) * maxArrowLen * 0.7f).toFloat()
                val arrowStartX = (bldgRight + 4.dp.toPx())
                val arrowEndX = (bldgRight + 4.dp.toPx() + arrowLen)
                drawWindArrow(arrowStartX, y.toFloat(), arrowEndX, y.toFloat(), PressureNegative.copy(alpha = 0.6f), 1.5f)
            }

            // --- Title annotations ---
            val titleTextPaint = android.text.TextPaint().apply {
                color = WindArrowColor.toArgb()
                textSize = 10.sp.toPx()
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.LEFT
            }
            drawContext.canvas.nativeCanvas.drawText(
                "WIND →", 8.dp.toPx(), bldgTop - 6.dp.toPx(),
                titleTextPaint
            )

            // --- Base shear annotation ---
            val baseShearTextPaint = android.text.TextPaint().apply {
                color = PressurePositive.toArgb()
                textSize = 10.sp.toPx()
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            drawContext.canvas.nativeCanvas.drawText(
                "V = %.1f kN".format(result.totalBaseShear),
                canvasW / 2, bldgBottom + 20.dp.toPx(),
                baseShearTextPaint
            )
        }
    }
}

// ============================================================
// Canvas helper: draw arrow
// ============================================================

private fun DrawScope.drawWindArrow(
    x1: Float, y1: Float, x2: Float, y2: Float, color: Color, strokeWidth: Float
) {
    val dx = x2 - x1
    val dy = y2 - y1
    val len = sqrt(dx * dx + dy * dy)
    if (len < 2f) return

    val headLen = 8f
    val angle = atan2(dy, dx)

    // Shaft
    drawLine(color = color, start = Offset(x1, y1), end = Offset(x2, y2), strokeWidth = strokeWidth)
    // Arrowhead
    drawLine(
        color = color,
        start = Offset(x2, y2),
        end = Offset(x2 - headLen * cos(angle - 0.4f), y2 - headLen * sin(angle - 0.4f)),
        strokeWidth = strokeWidth
    )
    drawLine(
        color = color,
        start = Offset(x2, y2),
        end = Offset(x2 - headLen * cos(angle + 0.4f), y2 - headLen * sin(angle + 0.4f)),
        strokeWidth = strokeWidth
    )
}

@Composable
private fun windTerrainLabel(tc: TerrainCategory): String = stringResource(
    when (tc) {
        TerrainCategory.SEA_COAST -> R.string.wind_terrain_sea_coast
        TerrainCategory.OPEN_TERRAIN -> R.string.wind_terrain_open
        TerrainCategory.SUBURBAN -> R.string.wind_terrain_suburban
        TerrainCategory.URBAN -> R.string.wind_terrain_urban
    }
)

@Composable
private fun windRoofLabel(rt: RoofType): String = stringResource(
    when (rt) {
        RoofType.FLAT -> R.string.wind_roof_flat
        RoofType.GABLED -> R.string.wind_roof_gabled
        RoofType.HIP -> R.string.wind_roof_hip
    }
)

@Composable
private fun windPresetLabel(preset: WindPreset): String = stringResource(
    when (preset) {
        WindPreset.LOW_RISE_RESIDENTIAL -> R.string.wind_preset_lowrise
        WindPreset.HIGH_RISE_OFFICE -> R.string.wind_preset_highrise
        WindPreset.WAREHOUSE -> R.string.wind_preset_warehouse
        WindPreset.COASTAL_TOWER -> R.string.wind_preset_coastal
    }
)
