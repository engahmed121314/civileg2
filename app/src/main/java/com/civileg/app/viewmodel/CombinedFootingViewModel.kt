package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.FootingDesign
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.calculations.ecp.ECPCombinedFooting
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ServiceLoads
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class CombinedFootingUiState(
    // Column loads: the two service loads per column, kN, entered separately. The service load is their sum and
    // the factored load the design runs on is the selected code's combination of the same two numbers.
    val d1: String = "750",                // kN - column 1 dead load D.L.
    val l1: String = "750",                // kN - column 1 live load L.L.
    val d2: String = "1000",               // kN - column 2 dead load D.L.
    val l2: String = "1000",               // kN - column 2 live load L.L.
    // Column dimensions
    val col1Width: String = "400",         // mm
    val col1Depth: String = "400",         // mm
    val col2Width: String = "400",         // mm
    val col2Depth: String = "400",         // mm
    // Geometry
    val distanceBetweenColumns: String = "5000",  // mm
    val soilBearingCapacity: String = "200",      // kN/m2
    val footingThickness: String = "500",         // mm
    // Materials
    val fcu: String = "25",                // MPa
    val fy: String = "360",                // MPa
    val cover: String = "75",              // mm
    // Code
    val designCode: String = "ECP",
    // Results
    val result: CombinedFootingResult? = null,
    val footingDesignResult: com.civileg.app.domain.calculations.base.FootingDesignResult? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
)

@HiltViewModel
class CombinedFootingViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CombinedFootingUiState())
    val uiState: StateFlow<CombinedFootingUiState> = _uiState.asStateFlow()

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null


    var excavationDepthM: Double = 0.0
    var workingSpaceM: Double = 0.5
    var blindingThicknessM: Double = 0.0

    fun updateDesignCode(code: String) {
        _uiState.update { it.copy(designCode = code) }
    }

    fun updateInputs(
        d1: String? = null,
        l1: String? = null,
        d2: String? = null,
        l2: String? = null,
        col1Width: String? = null,
        col1Depth: String? = null,
        col2Width: String? = null,
        col2Depth: String? = null,
        distanceBetweenColumns: String? = null,
        soilBearingCapacity: String? = null,
        footingThickness: String? = null,
        fcu: String? = null,
        fy: String? = null,
        cover: String? = null
    ) {
        _uiState.update {
            it.copy(
                d1 = d1 ?: it.d1,
                l1 = l1 ?: it.l1,
                d2 = d2 ?: it.d2,
                l2 = l2 ?: it.l2,
                col1Width = col1Width ?: it.col1Width,
                col1Depth = col1Depth ?: it.col1Depth,
                col2Width = col2Width ?: it.col2Width,
                col2Depth = col2Depth ?: it.col2Depth,
                distanceBetweenColumns = distanceBetweenColumns ?: it.distanceBetweenColumns,
                soilBearingCapacity = soilBearingCapacity ?: it.soilBearingCapacity,
                footingThickness = footingThickness ?: it.footingThickness,
                fcu = fcu ?: it.fcu,
                fy = fy ?: it.fy,
                cover = cover ?: it.cover
            )
        }
    }

    fun calculate() {
        val state = _uiState.value
        val d1 = state.d1.toDoubleOrNull() ?: return
        val l1 = state.l1.toDoubleOrNull() ?: return
        val d2 = state.d2.toDoubleOrNull() ?: return
        val l2 = state.l2.toDoubleOrNull() ?: return
        val c1w = state.col1Width.toDoubleOrNull() ?: return
        val c1d = state.col1Depth.toDoubleOrNull() ?: return
        val c2w = state.col2Width.toDoubleOrNull() ?: return
        val c2d = state.col2Depth.toDoubleOrNull() ?: return
        val dist = state.distanceBetweenColumns.toDoubleOrNull() ?: return
        val qAll = state.soilBearingCapacity.toDoubleOrNull() ?: return
        val tFtg = state.footingThickness.toDoubleOrNull() ?: 500.0
        val fcu = state.fcu.toDoubleOrNull() ?: 25.0
        val fy = state.fy.toDoubleOrNull() ?: 360.0

        InputGuard.positive("d1", d1)
        InputGuard.nonNegative("l1", l1)
        InputGuard.positive("d2", d2)
        InputGuard.nonNegative("l2", l2)
        InputGuard.positive("col1Width", c1w)
        InputGuard.positive("col1Depth", c1d)
        InputGuard.positive("col2Width", c2w)
        InputGuard.positive("col2Depth", c2d)
        InputGuard.positive("distanceBetweenColumns", dist)
        InputGuard.positive("soilBearingCapacity", qAll)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        // Both levels come from the entered split: service = D.L. + L.L. per column, factored = the code's combination
        // of the same two numbers. Nothing is recovered by dividing a factored load.
        val stateCode = DesignCode.valueOf(state.designCode)
        val loads1 = ServiceLoads(d1, l1)
        val loads2 = ServiceLoads(d2, l2)
        val p1 = LoadCombination.DEAD_LIVE.factored(stateCode, loads1)
        val p2 = LoadCombination.DEAD_LIVE.factored(stateCode, loads2)

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                when (state.designCode) {
                    "ECP" -> {
                        // Use specialized ECP combined footing engine
                        val designer: ECPCombinedFooting = CalculationFactory.getECPCombinedFootingSpecialized()
                        val result = designer.design(
                            p1 = p1,
                            p2 = p2,
                            serviceP1 = loads1.total,
                            serviceP2 = loads2.total,
                            col1Width = c1w,
                            col1Depth = c1d,
                            col2Width = c2w,
                            col2Depth = c2d,
                            distanceBetweenColumns = dist,
                            soilBearingCapacity = qAll,
                            footingThickness = tFtg,
                            fcu = fcu,
                            fy = fy
                        )
                        _uiState.update {
                            it.copy(result = result, footingDesignResult = null, isLoading = false, errors = emptyList())
                        }
                    }
                    else -> {
                        // ACI/SBC: route through FootingDesign interface
                        val code = DesignCode.valueOf(state.designCode)
                        val designer: FootingDesign = CalculationFactory.getCombinedFootingDesign(code)
                        val result = designer.designCombinedFooting(
                            fcu = fcu,
                            fy = fy,
                            deadLoad1 = d1,
                            liveLoad1 = l1,
                            deadLoad2 = d2,
                            liveLoad2 = l2,
                            distanceBetweenColumns = dist,
                            soilBearingCapacity = qAll,
                            footingDepth = tFtg,
                            loadCombination = LoadCombination.DEAD_LIVE,
                            columnWidth = c1w,
                            columnDepth = c1d,
                            col2Width = c2w,   // FIX: pass column 2 dimensions
                            col2Depth = c2d    // FIX: pass column 2 dimensions
                        )
                        _uiState.update {
                            it.copy(footingDesignResult = result, result = null, isLoading = false, errors = emptyList())
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errors = listOf(e.message ?: "Error")) }
            }
        }
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val state = _uiState.value
        val ecpRes = state.result
        val footingRes = state.footingDesignResult
        if (ecpRes == null && footingRes == null) return

        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "CombinedFooting_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Col 1 dead load D.L.1" to "${state.d1} kN",
                    "Col 1 live load L.L.1" to "${state.l1} kN",
                    "Col 1 service load Ps1 = D.L.1 + L.L.1" to "${(state.d1.toDoubleOrNull() ?: 0.0) + (state.l1.toDoubleOrNull() ?: 0.0)} kN",
                    "Col 2 dead load D.L.2" to "${state.d2} kN",
                    "Col 2 live load L.L.2" to "${state.l2} kN",
                    "Col 2 service load Ps2 = D.L.2 + L.L.2" to "${(state.d2.toDoubleOrNull() ?: 0.0) + (state.l2.toDoubleOrNull() ?: 0.0)} kN",
                    "Col 1" to "${state.col1Width}×${state.col1Depth} mm",
                    "Col 2" to "${state.col2Width}×${state.col2Depth} mm",
                    "Distance Between Columns" to "${state.distanceBetweenColumns} mm",
                    "Soil Bearing Capacity" to "${state.soilBearingCapacity} kN/m²",
                    "Footing Thickness" to "${state.footingThickness} mm",
                    "f'cu" to "${state.fcu} MPa",
                    "fy" to "${state.fy} MPa",
                    "Cover" to "${state.cover} mm",
                    "Excavation Depth" to "$excavationDepthM m",
                    "Working Space" to "$workingSpaceM m",
                    "Blinding Thickness" to "$blindingThicknessM m",
                    "Design Code" to state.designCode
                )

                val resultsMap = if (ecpRes != null) {
                    mapOf(
                        "Footing Length" to "${"%.2f".format(ecpRes.footingLength)} m",
                        "Footing Width" to "${"%.2f".format(ecpRes.footingWidth)} m",
                        "Effective Depth" to "${"%.0f".format(ecpRes.effectiveDepth)} mm",
                        "q Max" to "${"%.1f".format(ecpRes.qMax)} kN/m²",
                        "q Min" to "${"%.1f".format(ecpRes.qMin)} kN/m²",
                        "Long Bottom Rebar" to ecpRes.longBottomBars,
                        "Long Top Rebar" to ecpRes.longTopBars,
                        "Long Top Cut Length (BBS mark 02)" to (if (ecpRes.topBarLength > 0.0)
                            "${"%.0f".format(ecpRes.topBarLength)} mm" + (if (ecpRes.topBarHookLength > 0.0) " + ${"%.0f".format(ecpRes.topBarHookLength)} mm hook" else ", hook not included") +
                            ". ${com.civileg.app.domain.calculations.utils.CombinedTopBar.BEND_NOTE}. ${ecpRes.topLengthSource}" else "-"),
                        "Trans Bottom Rebar" to ecpRes.transBottomBars,
                        "One-Way Shear" to if (ecpRes.oneWayShearSafe) "PASS" else "FAIL",
                        "Punching Col 1" to if (ecpRes.punchingCol1Safe) "PASS" else "FAIL",
                        "Punching Col 2" to if (ecpRes.punchingCol2Safe) "PASS" else "FAIL",
                        "Concrete Volume" to "${"%.2f".format(ecpRes.concreteVolume)} m³",
                        "Steel Weight" to "${"%.1f".format(ecpRes.steelWeight)} kg - ${com.civileg.app.domain.calculations.base.CombinedFootingSteelBasis.NOTE}",
                        "Is Safe" to if (ecpRes.isSafe) "YES" else "NO"
                    ) + (if (ecpRes.assessmentIncomplete.isNotEmpty()) mapOf("Checks that did not run" to ecpRes.assessmentIncomplete.joinToString("; ")) else emptyMap())
                } else {
                    val fr = footingRes!!
                    mutableMapOf(
                        "Required Width" to "${"%.0f".format(fr.requiredWidth)} mm",
                        "Required Length" to "${"%.0f".format(fr.requiredLength)} mm",
                        "Soil Pressure" to "${"%.1f".format(fr.soilPressure)} kPa",
                        "Max Soil Pressure" to "${"%.1f".format(fr.maxSoilPressure)} kPa",
                        "Is Safe" to if (fr.isSafe) "YES" else "NO",
                        // The screen already prints the engine's reason for this check; this map is the exported
                        // results table and it still carried the phrase the app is removing. The engine's reason
                        // opens with the condition and names the clause, so it is printed as it comes rather than
                        // re-worded here, and only a reason-less result falls back to a sentence of this file's own.
                        "Punching Col1" to when {
                            !fr.punchingShearCheck.assessed ->
                                fr.punchingShearCheck.notAssessedReason
                                    ?: "punching at this column did not run and the engine returned no reason, so it is reported as not run rather than as a pass (ECP 203-2025 4-2-2-3)"
                            fr.punchingShearCheck.isSafe -> "PASS"
                            else -> "FAIL"
                        },
                        "Punching Utilization" to "${"%.2f".format(fr.punchingShearCheck.utilizationRatio)}"
                    ).also { map ->
                        if (fr.assessmentIncomplete.isNotEmpty()) {
                            map["Checks that did not run"] = fr.assessmentIncomplete.joinToString("; ")
                        }
                        if (fr.warnings.isNotEmpty()) {
                            map["Warnings"] = fr.warnings.joinToString("; ")
                        }
                        if (fr.codeNotes.isNotEmpty()) {
                            map["Code Notes"] = fr.codeNotes.take(3).joinToString("; ")
                        }
                    }
                }

                val isSafe = ecpRes?.isSafe ?: footingRes?.isSafe ?: true
                // FIX: Populate safety checks from punching shear results
                val safetyChecks = if (ecpRes != null) {
                    listOf(
                        GenericSafetyCheck("One-Way Shear", ecpRes.oneWayShearVu, ecpRes.oneWayShearVc, "kN", ecpRes.oneWayShearSafe),
                        GenericSafetyCheck("Punching Col 1", ecpRes.punchingCol1Applied, ecpRes.punchingCol1Capacity, "MPa", ecpRes.punchingCol1Safe),
                        GenericSafetyCheck("Punching Col 2", ecpRes.punchingCol2Applied, ecpRes.punchingCol2Capacity, "MPa", ecpRes.punchingCol2Safe)
                    )
                } else {
                    val fr = footingRes
                    // An unassessed punching check is not a safety-check row (neither PASS nor FAIL); it is reported through
                    // "Not assessed" in the results and the preliminary status of the export.
                    if (fr != null && fr.punchingShearCheck.assessed) {
                        listOf(
                            GenericSafetyCheck("Punching Shear", fr.punchingShearCheck.appliedShear,
                                fr.punchingShearCheck.shearCapacity, "kN", fr.punchingShearCheck.isSafe)
                        )
                    } else emptyList()
                }

                // FIX: Generate combined footing drawing fallback if no Compose bitmap
                val drawingBitmap = pendingDrawingBitmap ?: try {
                    val eR = ecpRes
                    val fR = footingRes
                    val c1wDraw = state.col1Width.toDoubleOrNull() ?: 400.0
                    val c1dDraw = state.col1Depth.toDoubleOrNull() ?: 400.0
                    val c2wDraw = state.col2Width.toDoubleOrNull() ?: 400.0
                    val c2dDraw = state.col2Depth.toDoubleOrNull() ?: 400.0
                    val distDraw = state.distanceBetweenColumns.toDoubleOrNull() ?: 5000.0
                    if (eR != null) {
                        val longNums = Regex("\\d+").findAll(eR.longBottomBars).map { it.value.toInt() }.toList()
                        val longCount = longNums.getOrNull(0) ?: 8
                        val longDia = longNums.getOrNull(1)?.toDouble() ?: 16.0
                        val transNums = Regex("\\d+").findAll(eR.transBottomBars).map { it.value.toInt() }.toList()
                        val transCount = transNums.getOrNull(0) ?: 6
                        val transDia = transNums.getOrNull(1)?.toDouble() ?: 12.0
                        val topNums = Regex("\\d+").findAll(eR.longTopBars).map { it.value.toInt() }.toList()
                        val topCount = if (eR.longTopAs > 0.0) (topNums.getOrNull(0) ?: 0) else 0
                        val topDia = topNums.getOrNull(1)?.toDouble() ?: 0.0
                        val longSpacing = ((eR.footingLength * 1000.0 - 2 * 75.0) / (longCount - 1).coerceAtLeast(1)).coerceIn(100.0, 250.0)
                        val transSpacing = ((eR.footingWidth * 1000.0 - 2 * 75.0) / (transCount - 1).coerceAtLeast(1)).coerceIn(100.0, 250.0)
                        com.civileg.app.shared.reporting.PdfDrawingGenerator.generateCombinedFootingDrawing(
                            footingLength = eR.footingLength * 1000, footingWidth = eR.footingWidth * 1000,
                            footingThickness = eR.footingThickness,
                            col1W = c1wDraw, col1D = c1dDraw, col2W = c2wDraw, col2D = c2dDraw,
                            distanceBetweenColumns = distDraw,
                            longBarCount = longCount, longBarDia = longDia, longBarSpacing = longSpacing,
                            transBarCount = transCount, transBarDia = transDia, transBarSpacing = transSpacing,
                            soilPressureMax = eR.qMax,
                            topBarCount = topCount, topBarDia = topDia
                        )
                    } else if (fR != null) {
                        val barDia = fR.reinforcement.barDiameter
                        val barSpacing = fR.reinforcement.spacing.takeIf { it > 0 } ?: 150.0
                        // ACI/SBC give bars per metre of width at the engine's spacing; the whole-width count is width / spacing (no minimum of 5).
                        val numBarsLong = kotlin.math.ceil(fR.requiredWidth / barSpacing).toInt().coerceAtLeast(2)
                        val topMat = fR.topReinforcement
                        val topCountF = topMat?.let { m -> if (m.spacing > 0.0) kotlin.math.ceil(fR.requiredWidth / m.spacing).toInt() else m.numberOfBars } ?: 0
                        // Same count as CalculatorEngine's combined branch (screen), so PDF, DXF and screen agree.
                        // Transverse = governing designed column strip (largest provided), as in CalculatorEngine's combined branch.
                        val stripGovPdf = fR.transverseReinforcement.filter { it.barDiameter > 0.0 && it.spacing > 0.0 }.maxByOrNull { it.astProvided }
                        val transDiaPdf = stripGovPdf?.barDiameter ?: barDia
                        val transSpacingPdf = stripGovPdf?.spacing ?: barSpacing
                        val numBarsTrans = kotlin.math.max(5, kotlin.math.ceil((fR.requiredLength - 100.0) / transSpacingPdf).toInt())
                        com.civileg.app.shared.reporting.PdfDrawingGenerator.generateCombinedFootingDrawing(
                            footingLength = fR.requiredLength, footingWidth = fR.requiredWidth,
                            footingThickness = fR.requiredThickness,
                            col1W = c1wDraw, col1D = c1dDraw, col2W = c2wDraw, col2D = c2dDraw,
                            distanceBetweenColumns = distDraw,
                            longBarCount = numBarsLong, longBarDia = barDia, longBarSpacing = barSpacing,
                            transBarCount = numBarsTrans, transBarDia = transDiaPdf, transBarSpacing = transSpacingPdf,
                            soilPressureMax = fR.maxSoilPressure,
                            topBarCount = topCountF, topBarDia = topMat?.barDiameter ?: 0.0
                        )
                    } else null
                } catch (e: Exception) { e.printStackTrace(); null }
                pendingDrawingBitmap = null  // consume after use

                val codeName = state.designCode
                val eR = ecpRes
                val fR = footingRes
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة مشتركة",
                    titleEn = "Combined Footing Design Report",
                    subtitle = "Code: $codeName  •  D.L.1=${state.d1}kN + L.L.1=${state.l1}kN, D.L.2=${state.d2}kN + L.L.2=${state.l2}kN",
                    designType = "Combined Footing",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = isSafe,
                    // A computed failure (isSafe false) outranks pending: the report must read UNSAFE, not PRELIMINARY.
                    assessmentPending = isSafe && ((ecpRes?.assessmentIncomplete ?: footingRes?.assessmentIncomplete)?.isNotEmpty() == true),
                    bbsEntries = eR?.let { r ->
                        runCatching {
                            com.civileg.app.domain.calculations.utils.BbsGenerator.generateCombinedFootingBbs("CF1", r)
                        }.getOrDefault(emptyList())
                    } ?: emptyList(),
                    // A bar group the design holds no count and diameter for is printed here, so the PDF never shows a
                    // shorter schedule with no reason beside it.
                    bbsNotes = eR?.let {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.combinedFootingBbsWithheld(it)
                    } ?: emptyList(),
                    boqRows = eR?.let { r ->
                        com.civileg.app.domain.calculations.utils.BoqEstimator.combinedFootingRows(r, "CF1", excavationDepthM, workingSpaceM, blindingThicknessM)
                    } ?: emptyList(),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: CombinedFootingResult carries no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false) }
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false, errors = listOf("PDF Error: ${e.message}")) }
                    onComplete(null)
                }
            }
        }
    }

    fun reset() {
        _uiState.value = CombinedFootingUiState()
    }

    fun saveDesign(projectId: Long, name: String) {
        val ecpRes = _uiState.value.result ?: return
        viewModelScope.launch {
            val engineCode = DesignCode.valueOf(_uiState.value.designCode)
            repository.saveFootingDesign(projectId, name, com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingResult(
                type = com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingType.COMBINED,
                width = ecpRes.footingWidth * 1000, // m to mm
                length = ecpRes.footingLength * 1000,
                thickness = ecpRes.footingThickness,
                soilPressure = ecpRes.qMax,
                allowablePressure = ecpRes.qMax,
                reinforcementBottom = com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar(),
                isSafe = ecpRes.isSafe,
                code = engineCode,
                concreteVolume = ecpRes.concreteVolume,
                steelWeight = ecpRes.steelWeight,
                cost = 0.0,
                assessmentIncomplete = ecpRes.assessmentIncomplete
            ))
        }
    }
}
