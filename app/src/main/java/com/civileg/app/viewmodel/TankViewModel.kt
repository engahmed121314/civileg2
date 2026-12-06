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
        fcu: Double,
        fy: Double,
        preferredDiameter: Int,
        code: DesignCode
    ) {
        InputGuard.positive("capacity", capacity)
        InputGuard.positive("height", height)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("preferredDiameter", preferredDiameter)

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                val res = calculatorEngine.designTank(type, capacity, height, fcu, fy, preferredDiameter, code)
                
                // Validate Tank Design
                val report = CalculationValidator.validateTank(res)
                _validationReport.value = report
                
                _result.value = res
                _error.value = null
                _errorMessage.value = null
            } catch (e: Exception) {
                _result.value = null; _validationReport.value = null  // a failed attempt must not leave the previous design on screen
                _error.value = "Error: ${e.message}"
                _errorMessage.value = "Tank calculation error / خطأ في حساب الخزان: ${e.message}"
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
        calculateTankPro(type, capacity, height, fcu, fy, 12, code)
    }

    fun saveTank(projectId: Long, name: String, result: CalculatorEngine.TankResult) {
        viewModelScope.launch {
            try {
                // A saved record must carry the steel figure the sheet prints, so the schedule's total goes with it
                // when one is issued; a tank with no schedule saves the estimate and says so.
                val scheduleSteelKg = runCatching {
                    com.civileg.app.domain.calculations.utils.BbsGenerator
                        .generateTankBbs("T1", result, result.coverMm)
                }.getOrDefault(emptyList()).sumOf { it.totalWeightKg }.takeIf { it > 0.0 }
                repository.saveTankDesign(projectId, name, result, scheduleSteelKg = scheduleSteelKg)
            } catch (e: Exception) {
                _errorMessage.value = "Save failed / فشل الحفظ: ${e.message}"
            }
        }
    }

    /** Standalone DXF sheet for the current tank design (null when no result). */
    /** Code lines printed in the sheet notes. Each names the clause or table the engine used, or says it is not a located clause. */
    private fun tankCodeRefs(res: com.civileg.app.domain.calculations.utils.CalculatorEngine.TankResult): List<String> {
        val rectangular = res.type.name.contains("RECTANGULAR")
        return when (res.code) {
            com.civileg.app.domain.entities.DesignCode.ECP -> listOfNotNull(
                "COVER: ECP 203-2025 TABLE 4-13 (SECTION 3, WATER-RETAINING).",
                "WALL AND BASE THICKNESS: APP RULE (t_w = max(H/10, 250 mm) RECTANGULAR; max(H/12, 200 mm) CIRCULAR), ECP 203-2025 CLAUSE NOT LOCATED.",
                "LIQUID LOAD FACTOR 1.4: ECP 203-2025 EQ 3-3.".takeIf { rectangular },
                "MIN STEEL PER FACE AND DIRECTION: ECP 203-2025 CL 4-3-2-4 E-1.".takeIf { rectangular },
                "MIN STEEL: APP VALUE, ECP 203-2025 CLAUSE NOT LOCATED.".takeIf { !rectangular },
                "CRACK CONTROL BETA-CR: ECP 203-2025 TABLES 4-14 / 4-15.".takeIf { rectangular },
                "CRACK WIDTH CHECK NOT COMPUTED (NO LOCATED CLAUSE).".takeIf { !rectangular }
            )
            com.civileg.app.domain.entities.DesignCode.SBC -> listOf(
                "FLUID LOAD FACTOR 1.4: SBC 304-CR-18 5.3.7(a).",
                "WALL AND BASE THICKNESS: APP RULE (t_w = max(H/12, 200 mm); t_f = max(B/10, 250 mm)), SBC 304 CLAUSE NOT LOCATED.",
                "SBC 304-CR-18 1.4.8 EXCLUDES TANKS: TANK-SPECIFIC RULES NOT ASSESSED."
            )
            else -> listOf(
                "FLUID LOAD FACTOR 1.4: ACI 318-14 5.3.7(a).",
                "MIN FLEXURAL STEEL: ACI 318-14 9.6.1.2.",
                "WALL AND BASE THICKNESS: APP RULE (t_w = max(H/12, 200 mm); t_f = max(B/10, 250 mm)), ACI CLAUSE NOT LOCATED.",
                "ACI 350 TANK PROVISIONS NOT ASSESSED (NO VERIFIED REFERENCE)."
            )
        }
    }

    fun buildDxfDrawing(view: com.civileg.app.utils.ElementDxfDrawings.SheetView = com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if (res.coverMm <= 0.0) return null  // cover not recorded: no sheet, the screen keeps its fallback
        val base = res.baseReinforcement
        val baseCount = if (base.spacing > 0.0) Math.round(1000.0 / base.spacing).toInt() else base.numBars
        return com.civileg.app.utils.ElementDxfDrawings.tankSection(
            title = "TANK ${res.type.displayNameEn}",
            widthMm = res.width * 1000.0,
            heightMm = res.height * 1000.0,
            wallThicknessMm = res.wallThickness,
            coverMm = res.coverMm,
            barDiaMm = res.wallVerticalBar.diameter.toDouble(),
            barSpacingMm = res.wallVerticalBar.spacing,
            baseThicknessMm = res.baseThickness,
            baseBars = if (baseCount > 0) com.civileg.app.utils.ElementDxfDrawings.BarsPerM(base.diameter.toDouble(), baseCount) else null,
            wallHDiaMm = res.wallHorizontalBar.diameter.toDouble().takeIf { it > 0.0 },
            wallHSpacingMm = res.wallHorizontalBar.spacing.takeIf { it > 0.0 },
            view = view,
            waterDepthMm = (res.height - 0.3) * 1000.0,   // the engine's water depth = height - 300 mm freeboard
            basePressureKpa = res.waterPressure,
            codeRefs = tankCodeRefs(res),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Tank",
            scope = viewModelScope,
            // The same schedule and the same disclosure line the page and the PDF carry: the DXF used to be a
            // drawing with no schedule on it at all.
            bbsEntries = tankBbsEntries(),
            bbsNotes = tankBbsNotesEn(),
            onComplete = onComplete
        )
    }

    /**
     * The lines the PDF and the DXF print under the schedule, English twin: the schedule's own notes when one is
     * issued, and the named reason when none is. The schedule's notes describe cuts that only exist when a schedule
     * exists, so they never stand in for a missing one.
     */
    private fun tankBbsNotesEn(): List<String> {
        val res = _result.value ?: return emptyList()
        val refusal = com.civileg.app.domain.calculations.utils.BbsGenerator.tankBbsRefusalNotes(res, false)
        if (refusal.isNotEmpty()) return refusal
        return com.civileg.app.domain.calculations.utils.BbsGenerator.tankBbsNotes(res, false)
    }

    /**
     * The tank bar schedule, from the bars the design chose and cut with the cover the design used.
     * Empty when the design cannot be scheduled; [tankBbsNotesEn] then carries the named reason to every surface.
     */
    private fun tankBbsEntries(): List<com.civileg.app.domain.calculations.utils.BbsEntry> {
        val res = _result.value ?: return emptyList()
        return runCatching {
            com.civileg.app.domain.calculations.utils.BbsGenerator.generateTankBbs(
                mark = "T1",
                result = res,
                coverMm = res.coverMm
            )
        }.getOrDefault(emptyList())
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
                        waterLevel = res.height * 0.85,
                        foundationDepth = if (res.type == CalculatorEngine.TankType.UNDERGROUND || res.type == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND) res.height * 0.3 else 0.0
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
                    "Excavation Depth" to "$excavationDepthM m",
                    "Blinding Thickness" to "$blindingThicknessM m"
                )
                // The schedule the export carries, and its total: the steel figure on the PDF is that total, not the
                // engine's ratio estimate, and the estimate is kept beside it as a record.
                val bbsEntries = tankBbsEntries()
                val bbsTotalKg = bbsEntries.sumOf { it.totalWeightKg }.takeIf { bbsEntries.isNotEmpty() }
                val resultsMap = mutableMapOf(
                    "Capacity" to "${String.format("%.2f", res.capacity)} m³",
                    "Water Pressure" to "${String.format("%.2f", res.waterPressure)} kN/m²",
                    "Design Moment" to "${String.format("%.1f", res.mu)} kN.m/m",
                    "Wall Reinforcement" to res.wallReinforcement.barString,
                    "Wall Horizontal Steel (each face)" to res.wallHorizontalBar.barString,
                    "Base Reinforcement" to res.baseReinforcement.barString,
                    "Status" to res.safetyCheck,
                    "Utilization" to String.format("%.2f", res.utilizationRatio),
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³"
                )
                if (res.code == DesignCode.SBC) {
                    // No steel figure in the report for an SBC tank: the code excludes tanks and reservoirs, and the
                    // schedule's refusal line already carries that clause to the sheet.
                } else if (bbsTotalKg != null) {
                    resultsMap["Steel (bar bending schedule total)"] = "${String.format("%.1f", bbsTotalKg)} kg"
                    resultsMap["Steel (engine estimate, not the quantity)"] = "${String.format("%.1f", res.steelWeight)} kg"
                } else {
                    resultsMap["Steel (indicative ratio, not designed bars)"] = "${String.format("%.1f", res.steelWeight)} kg"
                }
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name, calculated = chk.value,
                        limit = chk.limit, unit = chk.unit, passed = chk.isSafe, notAssessed = chk.notAssessed
                    )
                }

                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم خزان - $tankTypeEn",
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
                    // The tank bar schedule, from the bars the design chose and cut with the cover the design used.
                    // Rectangular only: the circular hoop/radial layout is not modelled, so a circular tank issues no
                    // schedule rather than a wrong one.
                    bbsEntries = bbsEntries,
                    // The same cut line the screen prints under the schedule: the PDF is English-only, so the EN twin.
                    bbsNotes = tankBbsNotesEn(),
                    // No bill of quantities for an SBC tank: SBC 304-CR-18 1.4.8 leaves tanks and reservoirs out of the
                    // code, so the report carries no quantities from it.
                    boqRows = if (res.code == DesignCode.SBC) emptyList() else BoqEstimator.tankRows(
                        res.concreteVolume, res.steelWeight, res.length, res.width, res.height,
                        "T1", excavationDepthM, blindingThicknessM,
                        isCircular = res.type.name.contains("CIRCULAR"),
                        scheduleSteelKg = bbsTotalKg,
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
                    _error.value = "PDF Export Error: ${e.message}"
                    _errorMessage.value = "PDF export failed / فشل تصدير PDF: ${e.message}"
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }
}
