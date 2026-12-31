package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.base.TankBarSchedule
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class TankViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.TankResult?>()
    val result: LiveData<CalculatorEngine.TankResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _boqRows = MutableStateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>>(emptyList())
    val boqRows: StateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>> = _boqRows
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    // Captured with the design they belong to and read by the export: a sheet that prints an excavation depth the
    // design never saw is the same defect as a sheet that prints a load it never used.
    private var solvedExcavationDepthM: Double = 0.0
    private var solvedBlindingThicknessM: Double = 0.0

    var excavationDepthM: Double = 0.0
    var blindingThicknessM: Double = 0.0

    fun calculateTankPro(
        type: CalculatorEngine.TankType,
        capacity: Double,
        height: Double,
        fcu: Double,
        fy: Double,
        code: DesignCode
    ) {

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("capacity", capacity)
                InputGuard.positive("height", height)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                val res = withContext(Dispatchers.Default) { calculatorEngine.designTank(type, capacity, height, fcu, fy, code) }
                
                // Validate Tank Design
                val report = CalculationValidator.validateTank(res)
                _validationReport.value = report
                
                _result.value = res
                solvedExcavationDepthM = excavationDepthM
                solvedBlindingThicknessM = blindingThicknessM
                _error.value = null
                _errorMessage.value = null
                _boqRows.value = withContext(Dispatchers.Default) { runCatching {
                    BoqEstimator.tankRows(
                        res.concreteVolume, res.steelWeight, res.length, res.width, res.height,
                        "T1", excavationDepthM, blindingThicknessM,
                        isCircular = res.type.name.contains("CIRCULAR"),
                        baseThicknessM = res.baseThickness / 1000.0,
                        wallThicknessM = res.wallThickness / 1000.0,
                        steelBasis = com.civileg.app.domain.calculations.base.TankSteelBasis.note(
                            res.steelFromSchedule, res.type.name.contains("CIRCULAR")),
                        waterproofingAreaM2 = if (res.type.name.contains("UNDERGROUND")) BoqEstimator.tankWaterproofingArea(
                            isCircular = res.type.name.contains("CIRCULAR"),
                            lengthM = res.length, widthM = res.width, heightM = res.height
                        ) else 0.0
                    )
                }.getOrDefault(emptyList()) }
            } catch (e: Exception) {
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                _result.value = null; _validationReport.value = null  // a failed attempt must not leave the previous design on screen
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في حساب الخزان: ", "Tank calculation error: ", e.message)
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

    // Legacy method
    fun calculateTank(type: CalculatorEngine.TankType, capacity: Double, height: Double, fcu: Double, fy: Double, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.ui.defaultDesignCode()) {
        calculateTankPro(type, capacity, height, fcu, fy, code)
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same tank's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedTankId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedTankId = 0L }
        return savedDesignId to savedTankId
    }

    fun saveTank(projectId: Long, name: String, result: CalculatorEngine.TankResult) {
        viewModelScope.launch {
            try {
                val (designId, tankId) = rowsFor(projectId)
                val rows = repository.saveTankDesign(projectId, name, result, id = designId, detailId = tankId)
                savedDesignId = rows.designId
                savedTankId = rows.detailId
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /** Save this tank as a new record instead of replacing the one this page wrote last. */
    fun saveTankAsNew(projectId: Long, name: String, result: CalculatorEngine.TankResult) {
        savedDesignId = 0L
        savedTankId = 0L
        saveTank(projectId, name, result)
    }

    /** Standalone DXF sheet for the current tank design (null when no result). */

    /**
     * The sheet title in words, not the type's display label read as two nouns: "TANK Rectangular Ground" reads as
     * a label assembled from enum values, which is what it was.
     */
    private fun tankSheetTitle(type: com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType): String =
        when (type) {
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_GROUND ->
                "RECTANGULAR GROUND WATER TANK"
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.CIRCULAR_GROUND ->
                "CIRCULAR GROUND WATER TANK"
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.RECTANGULAR_ELEVATED ->
                "RECTANGULAR ELEVATED WATER TANK"
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.CIRCULAR_ELEVATED ->
                "CIRCULAR ELEVATED WATER TANK"
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.UNDERGROUND ->
                "RECTANGULAR UNDERGROUND WATER TANK"
            com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType.CIRCULAR_UNDERGROUND ->
                "CIRCULAR UNDERGROUND WATER TANK"
        }

    fun buildDxfDrawing(view: com.civileg.app.utils.ElementDxfDrawings.SheetView = com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if (res.coverMm <= 0.0) return null  // cover not recorded: no sheet, the screen keeps its fallback
        val base = res.baseReinforcement
        // The design's own count where the result carries one; otherwise the engines' rule, ceil(1000/spacing). The
        // round() that stood here turned 160 c/c into 6 bars a metre where the design places 7, and the sheet then
        // under-reported the take-off.
        val baseCount = com.civileg.app.domain.calculations.base.TankSheetBarCount.perMetre(base.numBars, base.spacing, base.placeable)
        return com.civileg.app.utils.ElementDxfDrawings.tankSection(
            title = tankSheetTitle(res.type),
            widthMm = res.width * 1000.0,
            heightMm = res.height * 1000.0,
            wallThicknessMm = res.wallThickness,
            coverMm = res.coverMm,
            barDiaMm = res.wallVerticalBar.diameter.toDouble(),
            barSpacingMm = res.wallVerticalBar.spacing,
            wallCountPerM = res.wallVerticalBar.numBars,
            wallPlaceable = res.wallVerticalBar.placeable,
            baseThicknessMm = res.baseThickness,
            baseBars = if (base.placeable && baseCount > 0) com.civileg.app.utils.ElementDxfDrawings.BarsPerM(base.diameter.toDouble(), baseCount, base.spacing) else null,
            wallHDiaMm = res.wallHorizontalBar.diameter.toDouble().takeIf { it > 0.0 },
            wallHSpacingMm = res.wallHorizontalBar.spacing.takeIf { it > 0.0 },
            view = view,
            // The level the design used, from the result: 0 = a saved row that recorded none, and the sheet then draws no
            // water level rather than deriving one from the height.
            waterDepthMm = res.waterDepthMm,
            basePressureKpa = res.waterPressure,
            codeRefs = com.civileg.app.domain.calculations.base.TankSheetClauses.lines(res.codeRefs),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn),
            bondLengths = res.bondLengths
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Tank",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { _isExporting.value = true }
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                val fileName = "Tank_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap ?: try {
                    PdfDrawingGenerator.generateTankDrawing(
                        tankType = res.type.displayNameEn,
                        length = res.length,
                        width = res.width,
                        height = res.height,
                        wallThickness = res.wallThickness,
                        baseThickness = res.baseThickness,
                        verticalRebarDia = res.wallVerticalBar.diameter.toDouble(),
                        verticalRebarSpacing = res.wallVerticalBar.spacing.toDouble(),
                        horizontalRebarDia = res.wallHorizontalBar.diameter.toDouble(),
                        horizontalRebarSpacing = res.wallHorizontalBar.spacing.toDouble(),
                        waterLevel = res.waterDepthMm / 1000.0,
                        // The drawing's foundation depth is the depth the user entered, or nothing: 0.3 x the height was a
                        // dimension the design never used, drawn on an underground tank's section.
                        foundationDepth = if ((res.type == CalculatorEngine.TankType.UNDERGROUND || res.type == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND) && excavationDepthM > 0.0) excavationDepthM else 0.0
                    )
                } catch (e: Exception) { null }
                pendingDrawingBitmap = null  // consume after use

                val codeName = when(res.code) {
                    DesignCode.ACI -> "ACI 318"
                    DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }
                // ADR-009: the PDF is English-only. displayName follows the device locale; on an
                // Arabic device it put Arabic into the EN-only PDF, whose font drops the glyphs
                // and prints just the hyphen. Always use displayNameEn here.
                val tankTypeEn = res.type.displayNameEn
                val inputsMap = mapOf(
                    "Tank Type" to tankTypeEn,
                    "Length" to "${String.format("%.2f", res.length)} m",
                    "Width" to "${String.format("%.2f", res.width)} m",
                    "Height" to "${String.format("%.2f", res.height)} m",
                    "Wall Thickness" to "${String.format("%.0f", res.wallThickness)} mm",
                    "Base Thickness" to "${String.format("%.0f", res.baseThickness)} mm",
                    "Design Code" to codeName,
                    "fcu" to "${res.fcu} MPa",
                    "fy" to "${res.fy} MPa",
                    "Excavation Depth" to "$solvedExcavationDepthM m",
                    "Blinding Thickness" to "$solvedBlindingThicknessM m"
                )
                val resultsMap = mutableMapOf(
                    "Capacity" to "${String.format("%.2f", res.capacity)} m³",
                    "Water Pressure" to "${String.format("%.2f", res.waterPressure)} kN/m²",
                    "Design Moment" to "${String.format("%.1f", res.mu)} kN.m/m",
                    "Wall Reinforcement" to res.wallReinforcement.barString,
                    "Wall Horizontal Steel (each face)" to res.wallHorizontalBar.barString,
                    "Base Reinforcement" to res.baseReinforcement.barString,
                    "Status" to res.reportStatus,
                    "Utilization" to String.format("%.2f", res.utilizationRatio),
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    // The report prints the weight only when a bar schedule produced it; otherwise it prints the
                    // reason alone. "0.0 kg - no steel figure" put the zero back in front of the sentence that says
                    // there is no figure, on the same page the sheet leaves blank.
                    (if (res.steelFromSchedule) "Steel (bar schedule total)" else "Steel") to
                        (if (res.steelFromSchedule) "${String.format("%.1f", res.steelWeight)} kg - " else "") +
                        com.civileg.app.domain.calculations.base.TankSteelBasis.note(res.steelFromSchedule, res.type.name.contains("CIRCULAR"))
                )
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name, calculated = chk.value,
                        limit = chk.limit, unit = chk.unit, passed = chk.isSafe, notAssessed = chk.notAssessed,
                        // The engine's own sentence, printed as the row's reason in the report. The tank engine's
                        // wording is the tank lane's to change; the report strips its leading verdict phrase at render time.
                        reason = chk.reason,
                        direction = chk.direction
                    )
                }

                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم خزان - $tankTypeEn",
                    // The report's findings, in English, in the section the screen's card mirrors.
                    inputWarnings = _validationReport.value?.warningsEn.orEmpty(),
                    titleEn = "Tank Design Report — $tankTypeEn",
                    subtitle = "Code: $codeName  •  ${String.format("%.2f", res.length)}×${String.format("%.2f", res.width)}×${String.format("%.2f", res.height)}m",
                    designType = "Tank ($tankTypeEn)",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    // NOT ASSESSED prints as PRELIMINARY - NOT FULLY CHECKED; a real failed check still prints UNSAFE
                    assessmentPending = res.isSafe && !res.codeAcceptanceComplete,
                    calculationSteps = res.calculationSteps,
                    // The same designed schedule the screen's card draws, so the report and the page cannot print
                    // different bars. Withheld groups are stated under the table rather than dropped from a total.
                    bbsEntries = TankBarSchedule.entries(res),
                    // The withheld groups, and the sentence for a design that issues no schedule at all: the report
                    // says why the section is empty rather than leaving a gap a reader fills with "no bars needed".
                    bbsNotes = TankBarSchedule.withheld(res) + listOfNotNull(TankBarSchedule.refusal(res)),
                    boqRows = BoqEstimator.tankRows(
                        res.concreteVolume, res.steelWeight, res.length, res.width, res.height,
                        "T1", excavationDepthM, blindingThicknessM,
                        isCircular = res.type.name.contains("CIRCULAR"),
                        baseThicknessM = res.baseThickness / 1000.0,
                        wallThicknessM = res.wallThickness / 1000.0,
                        steelBasis = com.civileg.app.domain.calculations.base.TankSteelBasis.note(
                            res.steelFromSchedule, res.type.name.contains("CIRCULAR")),
                        waterproofingAreaM2 = if (res.type.name.contains("UNDERGROUND")) {
                            BoqEstimator.tankWaterproofingArea(
                                isCircular = res.type.name.contains("CIRCULAR"),
                                lengthM = res.length, widthM = res.width, heightM = res.height
                            )
                        } else 0.0
                    ),
                    drawingBitmap = drawingBitmap,
                    // No `drawing` here: the PDF used to also write a sibling DXF next to the PDF,
                    // duplicating the DXF from the Tank Drawing card (exportToDxf). One DXF per
                    // export - the card's export action is the single DXF writer.
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _error.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message)
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message)
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }
}
