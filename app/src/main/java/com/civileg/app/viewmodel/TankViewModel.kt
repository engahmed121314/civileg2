package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.File
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper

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
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    var excavationDepthM: Double = 0.0
    var blindingThicknessM: Double = 0.0

    fun calculateTankPro(
        type: CalculatorEngine.TankType,
        capacity: Double,
        height: Double,
        freeboardMm: Double,
        allowableBearingKpa: Double?,
        groundwaterLevelM: Double?,
        fcu: Double,
        fy: Double,
        preferredDiameter: Int,
        code: DesignCode,
        // Last, so every existing call keeps its meaning. Null = the engine's own proportion; a value is the engineer's
        // and the engine's notes say so. A blank field is null, never a default.
        baseThicknessMm: Double? = null
    ) {
        InputGuard.positive("capacity", capacity)
        InputGuard.positive("height", height)
        require(freeboardMm >= 0.0) { "Freeboard cannot be negative: the water depth it leaves decides the pressure." }
        // Site values, refused rather than defaulted: the base bears on soil and an underground tank is buoyed by the
        // water table. Neither has a code value, so a blank one must stop the design and say what it decides.
        require(allowableBearingKpa != null && allowableBearingKpa > 0.0) {
            "Allowable soil bearing (kN/m2) is required: the base bears on soil and it decides whether the base can carry the tank."
        }
        val underground = type == CalculatorEngine.TankType.UNDERGROUND ||
            type == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND
        require(!underground || (groundwaterLevelM != null && groundwaterLevelM >= 0.0)) {
            "Groundwater level (m below the top of the tank) is required for an underground tank: it decides the uplift on the base."
        }
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("preferredDiameter", preferredDiameter)
        require(baseThicknessMm == null || baseThicknessMm > 0.0) {
            "Base thickness must be greater than zero when it is entered ($baseThicknessMm mm). Leave it blank to use " +
                "the app's own proportion."
        }

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                val res = calculatorEngine.designTank(
                    type, capacity, height, freeboardMm, fcu, fy, preferredDiameter, code,
                    allowableBearingKpa = allowableBearingKpa,
                    groundwaterLevelM = if (underground) groundwaterLevelM else null,
                    baseThicknessMm = baseThicknessMm
                )
                
                // Validate Tank Design
                val report = CalculationValidator.validateTank(res)
                _validationReport.value = report
                
                _result.value = res
                _error.value = null
                _errorMessage.value = null
            } catch (e: Exception) {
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

    /**
     * Legacy entry point with no freeboard and no site values: it passes the app's own 300 mm freeboard default, the
     * number the page starts its field with. A ground tank still needs an allowable bearing, so this entry throws the
     * engine's refusal for one; a caller that knows the tank's site values must use [calculateTankPro].
     */
    fun calculateTank(type: CalculatorEngine.TankType, capacity: Double, height: Double, fcu: Double, fy: Double, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.ui.defaultDesignCode()) {
        calculateTankPro(type, capacity, height, DEFAULT_FREEBOARD_MM, null, null, fcu, fy, 12, code)
    }

    companion object {
        /** The freeboard the page starts with, in mm. The app's own default: no code value is cited for it. */
        const val DEFAULT_FREEBOARD_MM = 300.0

        /** Printed where a saved design predates a field, instead of filling in a number it never recorded. */
        const val NOT_RECORDED_EN = "Not recorded (saved before this field)"
    }

    fun saveTank(projectId: Long, name: String, result: CalculatorEngine.TankResult) {
        viewModelScope.launch {
            try {
                repository.saveTankDesign(projectId, name, result)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /**
     * Standalone DXF sheet for the current tank design (null when no result, or when the saved row predates the
     * recorded cover). The sheet's clause lines come off the result (TankSheet.codeNotes), not from a list kept here.
     */
    fun buildDxfDrawing(view: com.civileg.app.utils.ElementDxfDrawings.SheetView = com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        return com.civileg.app.utils.TankSheet.drawing(res, view, title = tankSheetTitle(res.type))
    }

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
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(
                    com.civileg.app.utils.TankSheet.drawing(res)
                ) ?: pendingDrawingBitmap ?: try {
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
                        // The depth the design was run for, not a fraction of the height: this fallback used to draw a
                        // water level at 0.85H, a number nothing in the design used.
                        waterLevel = res.waterDepthMm / 1000.0,
                        foundationDepth = 0.0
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

                // The take-off, computed once: the steel figure the page prints and the BOQ steel row both read
                // this list, so neither can state a weight the bars do not add up to. A circular tank has no
                // take-off yet and the engine says so in the notes; there the estimate is the only figure and it
                // is labelled as one.
                val tankBbs = if (res.type.name.contains("CIRCULAR")) emptyList()
                else runCatching {
                    com.civileg.app.domain.calculations.utils.BbsGenerator.generateTankBbs("T1", res)
                }.getOrDefault(emptyList())
                val scheduleKg = tankBbs.sumOf { it.totalWeightKg }
                val steelKg = if (tankBbs.isNotEmpty()) scheduleKg else res.steelWeight
                val steelLine = if (tankBbs.isNotEmpty())
                    String.format("%.1f", steelKg) + " kg - take-off from the bar schedule rows"
                else
                    String.format("%.1f", steelKg) + " kg - " + com.civileg.app.domain.calculations.base.TankSteelBasis.NOTE
                val steelKey = if (tankBbs.isNotEmpty()) "Steel (take-off from the bar schedule)" else "Steel (indicative ratio, not designed bars)"
                val inputsMap = mutableMapOf(
                    "Tank Type" to tankTypeEn,
                    "Length" to "${String.format("%.2f", res.length)} m",
                    "Width" to "${String.format("%.2f", res.width)} m",
                    "Height" to "${String.format("%.2f", res.height)} m",
                    "Allowable Bearing (site value)" to (res.allowableBearingKpa?.let { "${String.format("%.0f", it)} kN/m2" } ?: NOT_RECORDED_EN),
                    "Freeboard" to if (res.waterDepthMm > 0.0) "${String.format("%.0f", res.height * 1000.0 - res.waterDepthMm)} mm" else NOT_RECORDED_EN,
                    "Wall Thickness" to "${String.format("%.0f", res.wallThickness)} mm",
                    "Base Thickness" to "${String.format("%.0f", res.baseThickness)} mm",
                    "Design Code" to codeName,
                    "fcu" to "${res.fcu} MPa",
                    "fy" to "${res.fy} MPa",
                    "Excavation Depth" to "$excavationDepthM m",
                    "Blinding Thickness" to "$blindingThicknessM m"
                )
                // Only an underground tank has a water table to report: on a ground tank the row would say nothing true.
                if (res.type == CalculatorEngine.TankType.UNDERGROUND || res.type == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND) {
                    inputsMap["Groundwater Level (site value)"] =
                        res.groundwaterLevelM?.let { "${String.format("%.2f", it)} m below top" } ?: NOT_RECORDED_EN
                }
                val resultsMap = mutableMapOf(
                    "Capacity" to "${String.format("%.2f", res.capacity)} m³",
                    "Water Depth (design)" to if (res.waterDepthMm > 0.0) "${String.format("%.0f", res.waterDepthMm)} mm" else NOT_RECORDED_EN,
                    "Water Pressure" to "${String.format("%.2f", res.waterPressure)} kN/m²",
                    "Design Moment" to "${String.format("%.1f", res.mu)} kN.m/m",
                    "Wall Reinforcement" to res.wallReinforcement.barString,
                    "Wall Horizontal Steel (each face)" to res.wallHorizontalBar.barString,
                    "Base Reinforcement" to res.baseReinforcement.barString,
                    "Status" to res.safetyCheck,
                    "Utilization" to String.format("%.2f", res.utilizationRatio),
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    steelKey to steelLine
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
                    // The same clause lines the DXF notes carry: one list, so the report and the sheet cannot disagree.
                    designNotes = com.civileg.app.utils.TankSheet.codeNotes(res),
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
                    // The schedule is a take-off from this result and nothing else. A circular tank has no take-off yet
                    // (the hoop and radial layouts are not modelled); the engine puts that refusal in the notes, so the
                    // page and the report say why instead of showing a card with no bars.
                    bbsEntries = tankBbs,
                    boqRows = BoqEstimator.tankRows(
                        res.concreteVolume, steelKg, res.length, res.width, res.height,
                        "T1", excavationDepthM, blindingThicknessM,
                        isCircular = res.type.name.contains("CIRCULAR"),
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
