package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class RetainingWallViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.RetainingWallResult?>()
    val result: LiveData<CalculatorEngine.RetainingWallResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    /** Wall length used for schedules and quantities (design itself is per metre run). */
    @Volatile
    var wallLengthM: Double = 1.0
        private set

    var excavationDepthM: Double = 0.0
    var backfillWidthM: Double = 1.0

    fun calculateRetainingWallPro(
        height: Double,
        soilDensity: Double,
        frictionAngle: Double,
        surcharge: Double,
        fcu: Double,
        fy: Double,
        preferredDiameter: Int,
        code: DesignCode,
        wallLengthM: Double = 1.0
    ) {
        InputGuard.positive("height", height)
        InputGuard.positive("soilDensity", soilDensity)
        InputGuard.positive("frictionAngle", frictionAngle)
        InputGuard.nonNegative("surcharge", surcharge)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("preferredDiameter", preferredDiameter)
        InputGuard.positive("wallLength", wallLengthM)

        viewModelScope.launch {
            _isLoading.value = true
            this@RetainingWallViewModel.wallLengthM = wallLengthM
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                val res = withContext(Dispatchers.Default) { calculatorEngine.designRetainingWall(
                    height = height,
                    soilDensity = soilDensity,
                    frictionAngle = frictionAngle,
                    surcharge = surcharge,
                    fcu = fcu,
                    fy = fy,
                    preferredDiameter = preferredDiameter,
                    code = code
                ) }
                
                // Validate Retaining Wall
                val report = CalculationValidator.validateRetainingWall(res)
                _validationReport.value = report
                
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                _result.value = null; _validationReport.value = null  // a failed attempt must not leave the previous design on screen
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Drop the shown result (an input changed or the last attempt failed). */
    fun clearResult() {
        _result.value = null
        _validationReport.value = null
        _error.value = null
        pendingDrawingBitmap = null
    }

    // Legacy method for backward compatibility
    fun calculateRetainingWall(height: Double, soilDensity: Double, frictionAngle: Double, surcharge: Double, fcu: Double, fy: Double, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.ui.defaultDesignCode()) {
        calculateRetainingWallPro(height, soilDensity, frictionAngle, surcharge, fcu, fy, 16, code)
    }

    fun saveRetainingWall(projectId: Long, name: String, result: CalculatorEngine.RetainingWallResult) {
        viewModelScope.launch {
            // Save the whole-wall schedule steel with the design so the BOQ page quotes the same designed
            // figure the screen, PDF and BOQ card show; no schedule -> 0 -> the BOQ falls back.
            val scheduleSteelKg = runCatching {
                BbsGenerator.generateRetainingWallBbs("RW1", result, wallLengthM).sumOf { it.totalWeightKg }
            }.getOrDefault(0.0)
            repository.saveRetainingWallDesign(projectId, name, result, wallLengthM, scheduleSteelKg)
        }
    }

    /** Standalone DXF sheet for the current retaining wall design (null when no result). */
    fun buildDxfDrawing(view: com.civileg.app.utils.ElementDxfDrawings.SheetView = com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL): com.civileg.app.utils.DxfDrawable? {
        val currentResult = _result.value ?: return null
        // Results without the engine's own base geometry cannot be drawn truthfully: no sheet, the screen keeps its fallback.
        if (currentResult.baseThicknessMm <= 0.0 || currentResult.coverMm <= 0.0) return null
        fun perM(b: com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar?) =
            b?.takeIf { it.numBars > 0 }?.let { com.civileg.app.utils.ElementDxfDrawings.BarsPerM(it.diameter.toDouble(), it.numBars) }
        return com.civileg.app.utils.ElementDxfDrawings.retainingWallSection(
            title = "RETAINING WALL",
            baseWidthMm = currentResult.baseWidth,
            baseThicknessMm = currentResult.baseThicknessMm,
            // The section draws the stem ABOVE the base: stem height = wall height - base thickness
            // (passing the full wall height drew a wall one base thickness taller than designed).
            stemHeightMm = currentResult.height * 1000.0 - currentResult.baseThicknessMm,
            stemThicknessMm = currentResult.stemThickness,
            coverMm = currentResult.coverMm,
            barDiaMm = currentResult.stemReinforcement.diameter.toDouble(),
            barSpacingMm = currentResult.stemReinforcement.spacing,
            stemTopThicknessMm = currentResult.stemTopThicknessMm,
            toeLengthMm = currentResult.toeLengthMm,
            toeBars = perM(currentResult.baseReinforcement),
            heelBars = perM(currentResult.heelReinforcement),
            distBars = perM(currentResult.stemDistribution),
            view = view,
            ka = currentResult.ka,
            paKnPerM = currentResult.pa,
            soilDensityKnM3 = currentResult.soilDensity,
            // phi recovered from the engine's Rankine Ka = tan^2(45 - phi/2) (the result's backfillAngle field is not the friction angle).
            frictionAngleDeg = if (currentResult.ka > 0.0) 90.0 - 2.0 * Math.toDegrees(Math.atan(Math.sqrt(currentResult.ka))) else 0.0,
            maxBearingKpa = currentResult.maxBearingPressure,
            minBearingKpa = currentResult.minBearingPressure,
            codeRefs = when (currentResult.code) {
                com.civileg.app.domain.entities.DesignCode.ECP -> listOf("COVER ${"%.0f".format(currentResult.coverMm)} mm EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED.")
                com.civileg.app.domain.entities.DesignCode.SBC -> listOf("COVER ${"%.0f".format(currentResult.coverMm)} mm EARTH CONTACT: SBC 304-CR-18 TABLE 20.6.1.3.1 (ACI 318-14 NUMBERING).")
                else -> listOf("COVER ${"%.0f".format(currentResult.coverMm)} mm CAST AGAINST GROUND: ACI 318-14 TABLE 20.6.1.3.1.")
            } + listOf("FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES.")
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "RetainingWall",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    /**
     * Export diagnostics, one line per stage, written where the page-artifact harness can collect them.
     *
     * A press that produces no file has three possible causes and the page currently cannot tell them apart: the
     * export was refused before it ran, it threw inside the writer and the throw was swallowed by the catch below,
     * or it was still writing when the harness gave up waiting. The line records a stage, elapsed milliseconds and a
     * size or a boolean - never an input, a result or any project value - so a diagnostic build carries no customer
     * data and can be collected from a device run.
     */
    private fun exportDiag(context: android.content.Context, line: String) {
        android.util.Log.i("WallExportDiag", line)
        runCatching {
            val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
            dir.mkdirs()
            java.io.File(dir, "WallExportDiag.txt").appendText(line + "\n")
        }
    }

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val currentResult = _result.value ?: return
        viewModelScope.launch {
            _isExporting.value = true
            val diagStart = android.os.SystemClock.elapsedRealtime()
            runCatching {
                val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                java.io.File(dir, "WallExportDiag.txt").writeText("")
            }
            exportDiag(context, "press accepted: result present, start")
            try {
                val exportedFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                    val fileName = "RetainingWall_Report_${System.currentTimeMillis()}.pdf"
                    val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                        ?: context.cacheDir
                    directory.mkdirs()
                    val file = java.io.File(directory, fileName)

                    // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                    val renderStart = android.os.SystemClock.elapsedRealtime()
                    val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap ?: try {
                        val toeMm = if (currentResult.toeLengthMm > 0.0) currentResult.toeLengthMm else currentResult.baseWidth * 0.3
                        val heelMm = if (currentResult.heelLengthMm > 0.0) currentResult.heelLengthMm else (currentResult.baseWidth - toeMm - currentResult.stemThickness).coerceAtLeast(0.0)
                        PdfDrawingGenerator.generateRetainingWallDrawing(
                            wallHeight = currentResult.height,
                            wallTopThickness = if (currentResult.stemTopThicknessMm > 0.0) currentResult.stemTopThicknessMm else currentResult.stemThickness * 0.6,
                            wallBottomThickness = currentResult.stemThickness,
                            baseWidth = currentResult.baseWidth,
                            baseThickness = if (currentResult.baseThicknessMm > 0.0) currentResult.baseThicknessMm else currentResult.stemThickness,
                            toeLength = toeMm,
                            heelLength = heelMm,
                            mainRebarDia = currentResult.stemReinforcement.diameter.toDouble(),
                            mainRebarSpacing = currentResult.stemReinforcement.spacing.toDouble(),
                            distRebarDia = currentResult.stemReinforcement.diameter.toDouble() * 0.7,
                            distRebarSpacing = currentResult.stemReinforcement.spacing.toDouble() * 1.5,
                            baseRebarDia = currentResult.baseReinforcement.diameter.toDouble(),
                            baseRebarSpacing = currentResult.baseReinforcement.spacing.toDouble(),
                            cover = 0.05,
                            backfillAngle = currentResult.backfillAngle,
                            hasKey = true,
                            keyDepth = 0.15,
                            fsOverturning = currentResult.factorOfSafetyOverturning,
                            fsSliding = currentResult.factorOfSafetySliding,
                            maxBearingPressure = currentResult.maxBearingPressure,
                            allowableBearingPressure = 200.0
                        )
                    } catch (e: Exception) { null }
                    pendingDrawingBitmap = null  // consume after use
                    exportDiag(context, "drawing ready after " + (android.os.SystemClock.elapsedRealtime() - renderStart) +
                        " ms, bitmap=" + (drawingBitmap != null) + " bytes=" + (drawingBitmap?.allocationByteCount ?: 0))

                    val codeName = when(currentResult.code) {
                        DesignCode.ACI -> "ACI 318"
                        DesignCode.SBC -> "SBC 304"
                        else -> "ECP 203"
                    }
                    val inputsMap = mapOf(
                        "Wall Height" to "${currentResult.height} m",
                        "Stem Thickness" to "${currentResult.stemThickness} mm",
                        "Base Width" to "${currentResult.baseWidth} mm",
                        "Backfill Angle" to "${String.format("%.1f", currentResult.backfillAngle)}°",
                        "Wall Length" to "$wallLengthM m",
                        "Soil Density" to "${currentResult.soilDensity} kN/m3",
                        "fcu" to "${currentResult.fcu} MPa",
                        "fy" to "${currentResult.fy} MPa",
                        "Excavation Depth" to "$excavationDepthM m",
                        "Trench Width" to "$backfillWidthM m",
                        "Design Code" to codeName
                    )
                    // One steel total for the whole report: the bar schedule (whole wall). The result's own steelWeight is the per-metre stem-main-bar
                    // estimate (75.8 kg for the 4 m case) and is printed only when no schedule could be built.
                    val bbsEntries = runCatching {
                        BbsGenerator.generateRetainingWallBbs("RW1", currentResult, wallLengthM)
                    }.getOrDefault(emptyList())
                    val scheduleSteelKg = bbsEntries.sumOf { it.totalWeightKg }.takeIf { bbsEntries.isNotEmpty() }
                    val resultsMap = mutableMapOf(
                        "Active Pressure Pa (soil + surcharge)" to "${String.format("%.2f", currentResult.pa)} kN/m",
                        "Stem Moment" to "${String.format("%.2f", currentResult.muStem)} kN.m/m",
                        "Stem Reinforcement" to currentResult.stemReinforcement.barString,
                        "Base Reinforcement" to currentResult.baseReinforcement.barString,
                        "FS Overturning" to String.format("%.2f", currentResult.factorOfSafetyOverturning),
                        "FS Sliding" to String.format("%.2f", currentResult.factorOfSafetySliding),
                        "Max Bearing Pressure" to "${String.format("%.1f", currentResult.maxBearingPressure)} kPa",
                        "Min Bearing Pressure" to "${String.format("%.1f", currentResult.minBearingPressure)} kPa",
                        "Bearing FS" to String.format("%.2f", currentResult.bearingFS),
                        "Utilization (governing check, demand / capacity)" to String.format("%.2f", currentResult.utilizationRatio),
                        "Concrete Volume" to "${String.format("%.3f", currentResult.concreteVolume)} m³",
                        (if (scheduleSteelKg != null) "Steel Weight (designed bars, bar schedule, whole $wallLengthM m wall)" else "Steel Weight (designed stem main bars, per m run)") to
                            "${String.format(if (scheduleSteelKg != null) "%.2f" else "%.1f", scheduleSteelKg ?: currentResult.steelWeight)} kg - " +
                                com.civileg.app.domain.calculations.base.RetainingWallSteelBasis.note(scheduleSteelKg)
                    )
                    val safetyChecks = currentResult.safetyChecks.map { chk ->
                        GenericSafetyCheck(
                            name = chk.name, calculated = chk.value,
                            limit = chk.limit, unit = chk.unit, passed = chk.isSafe,
                            direction = chk.direction
                        )
                    }

                    // Professional English PDF Report — English only, no Arabic encoding issues
                    val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                        titleAr = "تقرير تصميم حائط ساند",
                        // The report's findings, in English, in the section the screen's card mirrors.
                        inputWarnings = _validationReport.value?.warningsEn.orEmpty(),
                        titleEn = "Retaining Wall Design Report",
                        subtitle = "Code: $codeName  •  H=${currentResult.height}m",
                        designType = "Retaining Wall",
                        inputs = inputsMap,
                        results = resultsMap,
                        safetyChecks = safetyChecks,
                        isSafe = currentResult.isSafe,
                        calculationSteps = currentResult.calculationSteps,
                        bbsEntries = bbsEntries,
                        boqRows = BoqEstimator.retainingWallRows(
                            currentResult, wallLengthM, "RW1",
                            excavationDepthM, backfillWidthM,
                            waterproofingAreaM2 = currentResult.height * wallLengthM,
                            scheduleSteelKg = scheduleSteelKg
                        ),
                        drawingBitmap = drawingBitmap,
                        outputPath = file.absolutePath
                    ).pdfFile
                    exportDiag(context, "writer returned after " + (android.os.SystemClock.elapsedRealtime() - diagStart) +
                        " ms, file=" + (generated != null) + " exists=" + (generated?.exists() ?: false) +
                        " bytes=" + (generated?.length() ?: 0L))
                    generated
                }
                exportedFile?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                onComplete(exportedFile)
            } catch (e: Throwable) {
                // Class name only. A truncated message is not a redacted message: an exception message can
                // carry a file path, a value from the design, or a project name, and 160 characters is plenty
                // of room for one. The class name plus the stage and elapsed time is what the diagnosis needs.
                exportDiag(context, "threw after " + (android.os.SystemClock.elapsedRealtime() - diagStart) +
                    " ms, class=" + e.javaClass.name)
                e.printStackTrace()
                _error.value = "PDF export failed: ${e.message ?: "Unknown error"}"
                _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message ?: "Unknown error")
                onComplete(null)
            } finally {
                _isExporting.value = false
            }
        }
    }
}
