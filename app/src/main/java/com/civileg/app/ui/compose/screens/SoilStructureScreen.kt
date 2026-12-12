package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.DesignInputField
import com.civileg.app.ui.compose.components.DesignResultRow
import com.civileg.app.ui.compose.components.DesignSectionHeader
import com.civileg.app.ui.compose.components.DesignStatusBanner
import com.civileg.app.ui.compose.components.drawings.DrawingResultSummary
import com.civileg.app.ui.compose.components.drawings.ProfessionalSoilStructureDrawing
import com.civileg.app.viewmodel.SoilStructureViewModel
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import androidx.compose.ui.res.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoilStructureScreen(
    onNavigateBack: () -> Unit,
    viewModel: SoilStructureViewModel = hiltViewModel()
) {
    val uiState by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val error by viewModel.error.observeAsState()

    var foundationLengthMm by remember { mutableStateOf("3000") }
    var foundationWidthMm by remember { mutableStateOf("2000") }
    var foundationThicknessMm by remember { mutableStateOf("500") }
    var columnLoadKN by remember { mutableStateOf("1200") }
    var momentKNm by remember { mutableStateOf("50") }
    var soilBearingCapacityKpa by remember { mutableStateOf("150") }
    var soilUnitWeightKNm3 by remember { mutableStateOf("18") }
    var frictionAngleDeg by remember { mutableStateOf("30") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var embedmentDepthMm by remember { mutableStateOf("1500") }
    var horizontalForceKN by remember { mutableStateOf("") }
    var columnWidthMm by remember { mutableStateOf("500") }
    var columnDepthMm by remember { mutableStateOf("500") }
    var cohesionKpa by remember { mutableStateOf("") }
    var gwtDepthM by remember { mutableStateOf("") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    val inputsValid = listOf(
        foundationLengthMm, foundationWidthMm, foundationThicknessMm, columnLoadKN,
        soilBearingCapacityKpa, soilUnitWeightKNm3, frictionAngleDeg, fcu, fy, embedmentDepthMm,
        columnWidthMm, columnDepthMm
    ).all { it.toDoubleOrNull() != null } &&
        (momentKNm.isBlank() || momentKNm.toDoubleOrNull() != null) &&
        (horizontalForceKN.isBlank() || horizontalForceKN.toDoubleOrNull() != null) &&
        (cohesionKpa.isBlank() || cohesionKpa.toDoubleOrNull() != null) &&
        (gwtDepthM.isBlank() || gwtDepthM.toDoubleOrNull() != null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.soil_ss_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        // One LazyColumn for inputs and results, as the other design pages do (strip, raft, tank).
        // Results used to sit in a plain Column below a weight(1f) LazyColumn: with results shown the
        // input list was squeezed toward zero height and the results could not be scrolled.
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            item {
                Column {
                    DesignSectionHeader(title = stringResource(R.string.soil_ss_data_section))
                    AppText(
                        text = stringResource(R.string.soil_ss_basis_note),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
            item {
                DesignInputField(value = foundationLengthMm, label = stringResource(R.string.soil_ss_length), onValueChange = { foundationLengthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = foundationWidthMm, label = stringResource(R.string.soil_ss_width), onValueChange = { foundationWidthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = foundationThicknessMm, label = stringResource(R.string.soil_ss_thickness), onValueChange = { foundationThicknessMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnLoadKN, label = stringResource(R.string.soil_ss_column_load), onValueChange = { columnLoadKN = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = momentKNm, label = stringResource(R.string.chart_axis_moment), onValueChange = { momentKNm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = soilBearingCapacityKpa, label = stringResource(R.string.soil_ss_soil_capacity), onValueChange = { soilBearingCapacityKpa = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = soilUnitWeightKNm3, label = stringResource(R.string.soil_gamma_label), onValueChange = { soilUnitWeightKNm3 = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = frictionAngleDeg, label = stringResource(R.string.soil_friction_label), onValueChange = { frictionAngleDeg = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = fcu, label = stringResource(R.string.beam_fcu_mpa), onValueChange = { fcu = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = fy, label = stringResource(R.string.fy_label), onValueChange = { fy = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = horizontalForceKN, label = stringResource(R.string.soil_ss_horizontal_force), onValueChange = { horizontalForceKN = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnWidthMm, label = stringResource(R.string.soil_ss_column_width), onValueChange = { columnWidthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnDepthMm, label = stringResource(R.string.soil_ss_column_depth), onValueChange = { columnDepthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = embedmentDepthMm, label = stringResource(R.string.soil_ss_embedment), onValueChange = { embedmentDepthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = cohesionKpa, label = stringResource(R.string.soil_cohesion_label), onValueChange = { cohesionKpa = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = gwtDepthM, label = stringResource(R.string.soil_ss_groundwater), onValueChange = { gwtDepthM = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val errorNumbersLabel = stringResource(R.string.soil_ss_error_numbers)
                        AppButton(
                            label = stringResource(R.string.wo_calculate),
                            onClick = {
                                if (!inputsValid) {
                                    viewModel.setInputError(errorNumbersLabel)
                                    return@AppButton
                                }
                                viewModel.calculate(
                                    foundationLengthMm = foundationLengthMm.toDoubleOrNull()!!,
                                    foundationWidthMm = foundationWidthMm.toDoubleOrNull()!!,
                                    foundationThicknessMm = foundationThicknessMm.toDoubleOrNull()!!,
                                    columnLoadKN = columnLoadKN.toDoubleOrNull()!!,
                                    momentKNm = (momentKNm.toDoubleOrNull() ?: 0.0),
                                    soilBearingCapacityKpa = soilBearingCapacityKpa.toDoubleOrNull()!!,
                                    soilUnitWeightKNm3 = soilUnitWeightKNm3.toDoubleOrNull()!!,
                                    frictionAngleDeg = frictionAngleDeg.toDoubleOrNull()!!,
                                    fcu = fcu.toDoubleOrNull()!!,
                                    fy = fy.toDoubleOrNull()!!,
                                    embedmentDepthMm = embedmentDepthMm.toDoubleOrNull()!!,
                                    horizontalForceKN = horizontalForceKN.toDoubleOrNull() ?: 0.0,
                                    code = selectedCode
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        AppButton(
                            label = stringResource(R.string.reset),
                            onClick = { viewModel.reset() },
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Outline
                        )
                    }

                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    }

                    error?.let { err ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            AppText(err, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                        }
                    }

                    uiState?.takeIf { inputsValid }?.let { res ->
                        val context = androidx.compose.ui.platform.LocalContext.current

                        AppButton(
                            label = stringResource(R.string.export_pdf_pro_report),
                            onClick = {
                                viewModel.exportToPdf(
                                    context = context,
                                    foundationLengthMm = foundationLengthMm.toDoubleOrNull()!!,
                                    foundationWidthMm = foundationWidthMm.toDoubleOrNull()!!,
                                    foundationThicknessMm = foundationThicknessMm.toDoubleOrNull()!!,
                                    columnLoadKN = columnLoadKN.toDoubleOrNull()!!,
                                    momentKNm = (momentKNm.toDoubleOrNull() ?: 0.0),
                                    soilBearingCapacityKpa = soilBearingCapacityKpa.toDoubleOrNull()!!,
                                    soilUnitWeightKNm3 = soilUnitWeightKNm3.toDoubleOrNull()!!,
                                    frictionAngleDeg = frictionAngleDeg.toDoubleOrNull()!!,
                                    embedmentDepthMm = embedmentDepthMm.toDoubleOrNull()!!,
                                    cohesionKpa = cohesionKpa.toDoubleOrNull(),
                                    gwtDepthM = gwtDepthM.toDoubleOrNull()
                                )
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            fontWeight = FontWeight.Bold,
                            icon = androidx.compose.material.icons.Icons.Default.PictureAsPdf,
                            containerOverride = MaterialTheme.colorScheme.tertiary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                        )

                        DesignSectionHeader(title = stringResource(R.string.soil_ss_drawing_title))

                        Card(
                            modifier = Modifier.fillMaxWidth().height(350.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            ProfessionalSoilStructureDrawing(
                                foundationLengthMm = foundationLengthMm.toDoubleOrNull()!!,
                                foundationWidthMm = foundationWidthMm.toDoubleOrNull()!!,
                                foundationThicknessMm = foundationThicknessMm.toDoubleOrNull()!!,
                                columnLoadKN = columnLoadKN.toDoubleOrNull()!!,
                                momentKNm = (momentKNm.toDoubleOrNull() ?: 0.0),
                                soilBearingCapacityKpa = soilBearingCapacityKpa.toDoubleOrNull()!!,
                                maxPressureKpa = res.bearing.maxPressureKpa,
                                minPressureKpa = res.bearing.minPressureKpa,
                                averagePressureKpa = res.bearing.averagePressureKpa,
                                settlementMm = 0.0,
                                overturningFS = res.stability.factorOfSafetyOverturning,
                                slidingFS = res.stability.factorOfSafetySliding,
                                bearingFS = res.stability.factorOfSafetyBearing,
                                cover = 75.0,
                                columnWidthMm = columnWidthMm.toDoubleOrNull()!!,
                                columnDepthMm = columnDepthMm.toDoubleOrNull()!!,
                                waterTableDepthM = gwtDepthM.toDoubleOrNull(),
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        DesignSectionHeader(title = stringResource(R.string.wo_section_results))

                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DesignResultRow(
                                label = stringResource(R.string.soil_ss_overall_result),
                                value = res.verdict
                            )
                            DesignResultRow(
                                label = stringResource(R.string.soil_ss_max_soil_pressure),
                                value = "${res.bearing.maxPressureKpa.toInt()} kPa"
                            )
                            DesignResultRow(
                                label = stringResource(R.string.soil_ss_min_soil_pressure),
                                value = "${res.bearing.minPressureKpa.toInt()} kPa"
                            )
                            DesignResultRow(
                                label = stringResource(R.string.check_ot_fs),
                                value = com.civileg.app.domain.calculations.soilstructure.SoilStructureCommonText.fs(res.stability.factorOfSafetyOverturning)
                            )
                            if (!res.stability.factorOfSafetySliding.isInfinite()) {
                                DesignResultRow(
                                    label = stringResource(R.string.check_sliding_fs),
                                    value = "%.2f".format(res.stability.factorOfSafetySliding)
                                )
                            }
                            DesignResultRow(
                                label = stringResource(R.string.soil_ss_pressure_ratio),
                                value = "%.2f".format(res.stability.factorOfSafetyBearing)
                            )
                        }

                        res.codeNotes.forEach { noteText ->
                            AppText(noteText, style = MaterialTheme.typography.bodySmall)
                        }

                        res.warnings.forEach { warningText ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                AppText(warningText, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
