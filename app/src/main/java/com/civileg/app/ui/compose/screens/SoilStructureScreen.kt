package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
                title = { AppText("تفاعل المنشأ مع التربة", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "عودة")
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
                    DesignSectionHeader(title = "بيانات الأساس والتربة")
                    AppText(
                        text = "ضغط التربة وفحص عدم الشد يُحسبان بالاتزان الستاتيكي مقابل الضغط المسموح الذي تدخله أنت. الكود المختار لا يغيّر هذه النتائج. أبعاد العمود والتماسك ومنسوب المياه الجوفية للرسم فقط.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
            item {
                DesignInputField(value = foundationLengthMm, label = "طول الأساس (mm)", onValueChange = { foundationLengthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = foundationWidthMm, label = "عرض الأساس (mm)", onValueChange = { foundationWidthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = foundationThicknessMm, label = "سماكة الأساس (mm)", onValueChange = { foundationThicknessMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnLoadKN, label = "حمل العمود (kN)", onValueChange = { columnLoadKN = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = momentKNm, label = "العزم (kN.m)", onValueChange = { momentKNm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = soilBearingCapacityKpa, label = "سعة التربة المسموحة (kPa)", onValueChange = { soilBearingCapacityKpa = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = soilUnitWeightKNm3, label = "الوزن النوعي للتربة (kN/m³)", onValueChange = { soilUnitWeightKNm3 = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = frictionAngleDeg, label = "زاوية الاحتكاك (درجة)", onValueChange = { frictionAngleDeg = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = fcu, label = "مقاومة الخرسانة fcu (MPa)", onValueChange = { fcu = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = fy, label = "إجهاد الخضوع fy (MPa)", onValueChange = { fy = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = horizontalForceKN, label = "القوة الأفقية H (kN) - اختياري، لفحص الانزلاق", onValueChange = { horizontalForceKN = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnWidthMm, label = "عرض العمود للرسم فقط (mm)", onValueChange = { columnWidthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = columnDepthMm, label = "عمق العمود للرسم فقط (mm)", onValueChange = { columnDepthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = embedmentDepthMm, label = "عمق الدفن (mm)", onValueChange = { embedmentDepthMm = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = cohesionKpa, label = "تماسك التربة c (kPa) - اختياري، للرسم فقط", onValueChange = { cohesionKpa = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                DesignInputField(value = gwtDepthM, label = "عمق المياه الجوفية تحت سطح الأرض (m) - اختياري، للرسم فقط", onValueChange = { gwtDepthM = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppButton(
                            label = "حساب",
                            onClick = {
                                if (!inputsValid) {
                                    viewModel.setInputError("أدخل أرقامًا صحيحة في كل الحقول (العزم والقوة الأفقية والتماسك والمياه الجوفية اختيارية).")
                                    return@AppButton
                                }
                                viewModel.calculate(
                                    foundationLengthMm = foundationLengthMm.toDoubleOrNull()!!,
                                    foundationWidthMm = foundationWidthMm.toDoubleOrNull()!!,
                                    foundationThicknessMm = foundationThicknessMm.toDoubleOrNull()!!,
                                    columnLoadKN = columnLoadKN.toDoubleOrNull()!!,
                                    momentKNm = momentKNm.toDoubleOrNull(),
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
                            label = "إعادة تعيين",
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
                            label = "تصدير تقرير PDF برو (3 قطاعات)",
                            onClick = {
                                viewModel.exportToPdf(
                                    context = context,
                                    cohesionKpa = cohesionKpa.toDoubleOrNull(),
                                    gwtDepthM = gwtDepthM.toDoubleOrNull(),
                                    columnWidthMm = columnWidthMm.toDoubleOrNull(),
                                    columnDepthMm = columnDepthMm.toDoubleOrNull()
                                )
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            fontWeight = FontWeight.Bold,
                            icon = androidx.compose.material.icons.Icons.Default.PictureAsPdf,
                            containerOverride = MaterialTheme.colorScheme.tertiary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                        )

                        DesignSectionHeader(title = "الرسم الهندسي لتفاعل المنشأ مع التربة")

                        // The drawing as a file a reviewer can open, from the same builder the report bundles.
                        AppButton(
                            label = "تصدير الرسم DXF",
                            onClick = {
                                viewModel.exportDxf(
                                    context = context,
                                    gwtDepthM = gwtDepthM.toDoubleOrNull(),
                                    columnWidthMm = columnWidthMm.toDoubleOrNull(),
                                    columnDepthMm = columnDepthMm.toDoubleOrNull()
                                )
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            icon = Icons.Default.Architecture
                        )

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
                                overturningFS = res.stability.factorOfSafetyOverturning,
                                slidingFS = res.stability.factorOfSafetySliding,
                                bearingFS = res.stability.factorOfSafetyBearing,
                                columnWidthMm = columnWidthMm.toDoubleOrNull()!!,
                                columnDepthMm = columnDepthMm.toDoubleOrNull()!!,
                                waterTableDepthM = gwtDepthM.toDoubleOrNull(),
                                // The engine's own eccentricity, kern limit, contact state, bearing flag and verdict.
                                // The drawing prints these instead of dividing the inputs itself.
                                eccentricityMm = res.eccentricityMm,
                                kernLimitMm = res.kernLimitMm,
                                fullContact = res.fullContact,
                                bearingChecksPass = res.bearingChecksPass,
                                // The verdict is long and the plan zone can be half the sheet wide, so it is split here,
                                // where the zone's width is known, at its own Arabic comma onto two centred lines. The
                                // words, their order and their punctuation are the engine's; only the break is ours.
                                verdictLines = res.verdict.let { v ->
                                    if (v.length > 30) v.split("، ", limit = 2).let {
                                        if (it.size == 2) listOf(it[0] + "،", it[1]) else listOf(v)
                                    } else listOf(v)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        DesignSectionHeader(title = "النتيجة")

                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DesignResultRow(
                                label = "النتيجة النهائية",
                                value = res.verdict
                            )
                            // The three pressure rows are string resources, not literals: the page-artifact case
                            // names a row that must move when an input changes, and it can only name one by resource
                            // id. A literal here left the case with a stated gap where its assertion should be.
                            DesignResultRow(
                                label = stringResource(R.string.soil_row_qmax),
                                value = "${res.bearing.maxPressureKpa.toInt()} kPa"
                            )
                            DesignResultRow(
                                label = stringResource(R.string.soil_row_qmin),
                                value = "${res.bearing.minPressureKpa.toInt()} kPa"
                            )
                            DesignResultRow(
                                label = "عامل الأمان الانقلاب",
                                value = com.civileg.app.domain.calculations.soilstructure.SoilStructureCommonText.fs(res.stability.factorOfSafetyOverturning)
                            )
                            if (!res.stability.factorOfSafetySliding.isInfinite()) {
                                DesignResultRow(
                                    label = "عامل الأمان الانزلاق",
                                    value = "%.2f".format(res.stability.factorOfSafetySliding)
                                )
                            }
                            DesignResultRow(
                                label = stringResource(R.string.soil_row_allow_ratio),
                                value = "%.2f".format(res.stability.factorOfSafetyBearing)
                            )
                        }

                        // The engine states its calculation steps and the page shows them. They were built and
                        // rendered nowhere, so a reader could see the two pressures but not the arithmetic behind
                        // them. These are the engine's own strings, printed as it wrote them: this page's steps are
                        // text where the other pages' are CalculationStep rows, and folding them into that type is
                        // its own row rather than something to fake here.
                        if (res.calculationSteps.isNotEmpty()) {
                            DesignSectionHeader(title = stringResource(R.string.soil_calc_steps))
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    res.calculationSteps.forEach { stepText ->
                                        AppText(stepText, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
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
