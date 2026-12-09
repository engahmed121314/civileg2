package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.R
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.domain.calculations.utils.CalculationValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject

@HiltViewModel
class FootingViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.FootingResult?>()
    val result: LiveData<CalculatorEngine.FootingResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    
    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    // Store actual inputs for save
    /** Everything the shown result was solved with. BOQ, PDF and save read this, never live UI fields. */
    data class FootingSolvedInputs(
        val type: CalculatorEngine.FootingType,
        val pu: Double, val ps: Double?, val pu2: Double, val distanceMm: Double,
        val fcu: Double, val fy: Double, val soil: Double,
        val colB: Double, val colT: Double,
        val code: DesignCode,
        val preferredDiameter: Int, val preferredSpacing: Double,
        val maxLeftMm: Double?, val maxRightMm: Double?,
        val excavationDepthM: Double, val workingSpaceM: Double, val blindingThicknessM: Double,
        /** Column dowel, tie and height data the user entered for the drawing; null = none entered. Not used by the design. */
        val column: com.civileg.app.utils.ColumnStarterData? = null
    )
    /**
     * Details the drawing needs that the page left blank. The engine never sees them: they are the column's dowels, ties
     * and height, which this page does not design. A gap here is a gap in the sheet, so it is reported as one and does
     * not touch the checks or the verdict.
     */
    private fun columnStarterMissingNotes(
        type: CalculatorEngine.FootingType,
        column: com.civileg.app.utils.ColumnStarterData?
    ): List<String> {
        if (type != CalculatorEngine.FootingType.ISOLATED) return emptyList()
        val missing = buildList {
            if (column == null || column.barDiaMm <= 0.0) add("bar diameter")
            if (column == null || column.barCount <= 0) add("bar count")
            if (column == null || column.tieDiaMm <= 0.0) add("tie diameter")
            if (column == null || column.tieSpacingMm <= 0.0) add("tie spacing")
            if (column == null || column.columnHeightMm <= 0.0) add("column height")
        }
        if (missing.isEmpty()) return emptyList()
        return listOf(
            "Column starter details not defined on the page (" + missing.joinToString(", ") +
                "): the drawing prints them as NOT DEFINED and they are not part of the design checks"
        )
    }

    private val _solvedInputs = MutableLiveData<FootingSolvedInputs?>()
    val solvedInputs: LiveData<FootingSolvedInputs?> = _solvedInputs

    fun calculateFooting(
        type: CalculatorEngine.FootingType,
        p: Double,
        ps: Double?,
        fcu: Double,
        fy: Double,
        soil: Double,
        colB: Double,
        colT: Double,
        code: DesignCode,
        preferredDiameter: Int,
        preferredSpacing: Double,
        p2: Double,
        distance: Double,
        maxLeft: Double?,
        maxRight: Double?,
        excavationDepthM: Double,
        workingSpaceM: Double,
        blindingThicknessM: Double,
        column: com.civileg.app.utils.ColumnStarterData? = null,
        /** Combined footing depth, mm, from the screen's thickness field. */
        combinedThickness: Double = 600.0
    ) {
        InputGuard.positive("p", p)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("soil", soil)
        InputGuard.positive("colB", colB)
        InputGuard.positive("colT", colT)
        InputGuard.positive("preferredDiameter", preferredDiameter)
        InputGuard.positive("preferredSpacing", preferredSpacing)
        InputGuard.nonNegative("excavationDepthM", excavationDepthM)
        InputGuard.nonNegative("workingSpaceM", workingSpaceM)
        InputGuard.nonNegative("blindingThicknessM", blindingThicknessM)

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                val res = calculatorEngine.calculateFooting(
                    type = type,
                    p = p,
                    ps = ps,
                    fcu = fcu,
                    fy = fy,
                    soil = soil,
                    colB = colB,
                    colT = colT,
                    code = code,
                    preferredDiameter = preferredDiameter,
                    preferredSpacing = preferredSpacing,
                    p2 = p2,
                    distance = distance,
                    maxLeft = maxLeft,
                    maxRight = maxRight,
                    combinedThickness = combinedThickness
                )
                
                // Validate Footing
                val report = CalculationValidator.validate(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("FOOTING", mapOf("width" to colB, "depth" to colT), p)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _validationReport.value = report.copy(warnings = combinedWarnings)
                
                _solvedInputs.value = FootingSolvedInputs(
                    type, p, ps, p2, distance, fcu, fy, soil, colB, colT, code,
                    preferredDiameter, preferredSpacing, maxLeft, maxRight,
                    excavationDepthM, workingSpaceM, blindingThicknessM, column
                )
                // The page's own gap, not the engine's: a blank starter field is missing drawing data, so it goes on its
                // own list. It never touches assessmentIncomplete, which is the engine's record of a check that did not
                // run, and it never changes the verdict.
                _result.value = res.copy(sheetIncomplete = columnStarterMissingNotes(type, column))
                _error.value = null
            } catch (e: Exception) {
                _error.value = com.civileg.app.domain.calculations.fsT("خطأ في الحساب: ", "Calculation error: ") + (e.message ?: "")
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Drop the current result (inputs changed or a new attempt started). */
    fun clearResult() {
        _result.value = null
        _validationReport.value = null
        _error.value = null
        _solvedInputs.value = null
        pendingDrawingBitmap = null
    }

    fun saveFooting(projectId: Long, name: String, result: CalculatorEngine.FootingResult) {
        val solved = _solvedInputs.value
        if (solved == null) {
            _error.value = com.civileg.app.domain.calculations.fsT("أعد التصميم قبل الحفظ", "No solved inputs for this result; design again before saving")
            return
        }
        viewModelScope.launch {
            repository.saveFootingDesign(projectId, name, result, solved.fcu, solved.fy)
        }
    }

    /** Standalone DXF sheet for the current footing design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if (res.type == CalculatorEngine.FootingType.ISOLATED && res.length > 0.0 && res.reinforcementBottom.spacing > 0.0) {
            val solved = _solvedInputs.value
            return com.civileg.app.utils.ElementDxfDrawings.footingSheet(
                title = "FOOTING ${res.type.displayNameEn}",
                widthMm = res.width,
                lengthMm = res.length,
                thicknessMm = res.thickness,
                coverMm = res.coverMm,
                // The DXF sheet's mark 1 runs along the width (the short direction) and mark 2 along the length (the
                // long one), the reverse of the screen drawing's axes, so each mark takes its own direction's bars.
                barDiaMm = (res.barDiameterY ?: res.barDiameter).toDouble(),
                barSpacingMm = res.spacingY ?: res.reinforcementBottom.spacing,
                barDiaMmMark2 = res.barDiameter.toDouble(),
                barSpacingMmMark2 = res.reinforcementBottom.spacing,
                columnWidthMm = res.column1Size.first,
                columnDepthMm = res.column1Size.second,
                fyMpa = solved?.fy ?: 0.0,
                fcuMpa = solved?.fcu ?: 0.0,
                code = res.code.name,
                column = solved?.column,
                soilPressureKpa = res.soilPressure,
                codeLabel = res.code.name,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Cover ${res.coverMm.toInt()} mm from the calc",
                    footingBarValuesNote(res.code),
                    "Each direction carries its own designed bars: mark 1 along the width, mark 2 along the length",
                    "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing. Cut lengths PRELIMINARY"
                )
            )
        }
        if (res.type == CalculatorEngine.FootingType.COMBINED && res.length > 0.0 && res.distanceBetweenColumns > 0.0) {
            // Same geometry and bar counts as the screen drawing (column positions from combinedColumnPositions; both columns use column 1's size, as the screen does).
            val (c1, c2) = com.civileg.app.ui.compose.screens.combinedColumnPositions(res.column1Size.first, res.distanceBetweenColumns / 1000.0)
            return com.civileg.app.utils.ElementDxfDrawings.combinedFootingSection(
                title = "FOOTING ${res.type.displayNameEn}",
                lengthMm = res.length,
                thicknessMm = res.thickness,
                coverMm = res.coverMm,
                barDiaMm = res.barDiameter.toDouble(),
                barSpacingMm = res.reinforcementBottom.spacing,
                columnWidthMm = res.column1Size.first,
                columnPositionsMm = listOf(c1, c2),
                widthMm = res.width,
                longBottomCount = res.barsX,
                transCount = res.barsY,
                transDiaMm = (res.transverseBarDiameter.takeIf { it > 0 } ?: res.barDiameter).toDouble(),
                topCount = res.reinforcementTopX,
                topDiaMm = res.topBarDiameter.toDouble(),
                columnDepthMm = res.column1Size.second,
                soilPressureKpa = res.soilPressure
            )
        }
        return com.civileg.app.utils.ElementDxfDrawings.footingSection(
            title = "FOOTING ${res.type.displayNameEn}",
            widthMm = res.width.toDouble(),
            thicknessMm = res.thickness.toDouble(),
            coverMm = res.coverMm,
            barDiaMm = res.barDiameter.toDouble(),
            barSpacingMm = res.reinforcementBottom.spacing.toDouble(),
            columnWidthMm = res.column1Size.first.toDouble(),
            // The screen draws the uniform pressure diagram for a raft only.
            soilPressureKpa = if (res.type == CalculatorEngine.FootingType.RAFT) res.soilPressure else 0.0
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Footing",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        val solved = _solvedInputs.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { _error.value = null; _isExporting.value = true }
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                val fileName = "Footing_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                // Generate drawing for PDF
                // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap ?: try {
                    PdfDrawingGenerator.generateFootingDrawing(
                        footingLX = res.length,
                        footingLY = res.width,
                        footingThickness = res.thickness,
                        colW = res.column1Size.second,
                        colD = res.column1Size.first,
                        rebarXCount = res.barsX,
                        rebarXDia = res.barDiameter.toDouble(),
                        rebarXSpacing = res.reinforcementBottom.spacing,
                        rebarYCount = res.barsY,
                        rebarYDia = (res.barDiameterY ?: res.barDiameter).toDouble(),
                        rebarYSpatial = res.spacingY ?: res.reinforcementBottom.spacing,
                        footingType = res.type.displayName,
                        cover = res.coverMm,
                        soilPressureMax = res.soilPressure,
                        soilPressureMin = res.soilPressure
                    )
                } catch (e: Exception) { e.printStackTrace(); null }
                pendingDrawingBitmap = null  // consume after use

                val codeName = when(res.code) {
                    DesignCode.ACI -> "ACI 318"
                    DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }
                val isCombined = res.type == CalculatorEngine.FootingType.COMBINED
                val inputsMap = mapOf(
                    "Footing Type" to res.type.displayNameEn, // the English-only PDF printed a blank for the Arabic name
                    "Width" to "${res.width} mm",
                    "Length" to "${res.length} mm",
                    "Thickness" to "${res.thickness} mm",
                    "Column Size" to "${res.column1Size.first}×${res.column1Size.second} mm",
                    // res.soilPressure is the SERVICE pressure on every path (the ECP combined engine's ultimate q is divided by the factor it used),
                    // and it is the number compared with the allowable below it. Say so.
                    "Soil Pressure (service)" to "${String.format("%.2f", res.soilPressure)} kN/m²",
                    "Allowable Pressure" to "${String.format("%.2f", res.allowablePressure)} kN/m²",
                    "Design Code" to codeName,
                    "fcu" to "${solved.fcu} MPa",
                    "fy" to "${solved.fy} MPa",
                    "Excavation Depth" to "${solved.excavationDepthM} m",
                    "Working Space" to "${solved.workingSpaceM} m",
                    "Blinding Thickness" to "${solved.blindingThicknessM} m",
                    // Entered load from the solved snapshot. The old line printed soil pressure x area,
                    // a derived service load, under the label "Applied Load".
                    // Basis, stated because the number alone misdescribes itself: the entered Pu is the FACTORED load on every type. The single
                    // footing uses it for strength and takes Ps for the plan and bearing; the combined footing now hands it to the engine as
                    // factored too (before that change the combined design multiplied it by 1.5 a second time). Ps stays the unfactored load.
                    (if (isCombined) "Entered axial load Pu1 (factored)" else "Entered axial load Pu (factored)")
                        to "${String.format("%.1f", solved.pu)} kN",
                    "Entered service load Ps (service)" to (solved.ps?.let { "${String.format("%.1f", it)} kN" } ?: "not entered (combined or legacy record: basis unknown)")
                ) + (if (isCombined) mapOf(
                    // The second column load drives the combined design (resultant position, plan length, hogging moment) and was never printed.
                    "Entered axial load Pu2 (factored)" to "${String.format("%.1f", solved.pu2)} kN"
                ) else emptyMap())
                val resultsMap = mapOf(
                    "Reinforcement" to res.reinforcementBottom.barString,
                    "Bars X" to "${res.barsX} Ø${res.barDiameter}",
                    "Bars Y" to "${res.barsY} Ø${res.barDiameter}",
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    // The row used to say the schedule is not produced, on a report whose drawing page prints it, and to say its
                    // cutting lengths had no verified basis, which was untrue of the laps. It now states what each length rests
                    // on and which part is the app's own, so a reviewer can check it instead of taking it on trust.
                    "Bar bending schedule" to "issued on the drawing page of this report. A cut length is the bar cover to cover with a 90 deg hook of 12 db at each end; the hook is an app assumption and no clause is held for hook geometry",
                    "Bar bending schedule laps" to "ECP design: 1.3 x the ECP 203-2025 4-2-5-4-1 development length (Eq 4-66 / 4-67, Tables 4-7 to 4-9) where a bar exceeds the 12 m stock, and a bar over 32 mm there is not lap spliced and the sheet says so. Non-ECP design: no lap is computed, so a bar longer than the stock is not split",
                    "Net bar lengths" to com.civileg.app.domain.calculations.utils.BbsGenerator.footingNetLengthNote(res),
                    "Steel Weight (${com.civileg.app.domain.calculations.base.FootingSteelBasis.NOTE})" to "${String.format("%.1f", res.steelWeight)} kg",
                    // Efficiency and Optimal were unassessed defaults (100% / Yes) printed beside an UNSAFE verdict
                ) + (if (res.assessmentIncomplete.orEmpty().isNotEmpty()) mapOf("Checks that did not run" to res.assessmentIncomplete.orEmpty().joinToString("; ")) else emptyMap())
                    + (if (res.sheetIncomplete.isNotEmpty()) mapOf("Drawing details not defined" to res.sheetIncomplete.joinToString("; ")) else emptyMap())
                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة - ${res.type.displayName}",
                    // The report's findings, in English, in the section the screen's card mirrors.
                    inputWarnings = _validationReport.value?.warningsEn.orEmpty() + res.sheetIncomplete,

                    titleEn = "Footing Design Report — ${res.type.displayNameEn}",
                    subtitle = "Code: $codeName  •  ${res.width}×${res.length}×${res.thickness}mm",
                    designType = "Footing (${res.type.displayNameEn})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = res.safetyChecks.map {
                        GenericSafetyCheck(
                            it.name, it.value, it.limit, it.unit, it.isSafe,
                            notAssessed = it.notAssessed,
                            // The same sentence the card prints: the report is the copy that gets filed.
                            reason = it.reason,
                            direction = it.direction,
                            basis = it.basis
                        )
                    },
                    isSafe = res.isSafe,
                    // Passing checks do not make a complete assessment (punching demand model, constants and layer order are unverified).
                    // Unassessed checks (res.assessmentIncomplete) keep this pending too; a computed failure has isSafe = false and still reads UNSAFE.
                    assessmentPending = res.isSafe || res.assessmentIncomplete.orEmpty().isNotEmpty() && res.safetyChecks.none { !it.isSafe && !it.notAssessed },
                    calculationSteps = res.calculationSteps,
                    bbsEntries = emptyList(), // bar bending schedule NOT ISSUED, see the results table
                    boqRows = BoqEstimator.footingRows(res, "F1", solved.excavationDepthM, solved.workingSpaceM, solved.blindingThicknessM),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile

                withContext(Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _error.value = com.civileg.app.domain.calculations.fsT("فشل تصدير PDF: ", "PDF export failed: ") + (e.message ?: "")
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }
}

/**
 * The drawing note that says where the hook and bend values come from. Only an SBC design may cite the SBC table;
 * on an ECP or ACI design the same 12 db hook and 6 db bend are the app's own default, and the note says so
 * instead of printing another code's table on a sheet whose cover names this one. No ECP clause is cited here
 * because none is held for hook geometry.
 */
internal fun footingBarValuesNote(code: com.civileg.app.domain.entities.DesignCode): String {
    if (code == com.civileg.app.domain.entities.DesignCode.SBC) {
        return "Bar values: SBC 304-CR-2018 Table 25.3.1 (90 deg hook 12 db, bend 6 db)"
    }
    return "Bar values: 90 deg hook 12 db, bend 6 db. App assumption, not a code requirement"
}
