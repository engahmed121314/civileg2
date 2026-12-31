package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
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
        val maxLeftMm: Double?, val maxRightMm: Double?,
        val excavationDepthM: Double, val workingSpaceM: Double, val blindingThicknessM: Double,
        /** Column dowel, tie and height data the user entered for the drawing; null = none entered. Not used by the design. */
        val column: com.civileg.app.utils.ColumnStarterData? = null
    )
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
        p2: Double,
        distance: Double,
        maxLeft: Double?,
        maxRight: Double?,
        excavationDepthM: Double,
        workingSpaceM: Double,
        blindingThicknessM: Double,
        column: com.civileg.app.utils.ColumnStarterData? = null,
        /** Combined footing depth, mm, from the screen's thickness field. */
        combinedThickness: Double = 600.0,
        /** Cover the user typed, mm. Null = the per-code default; a typed value is validated as positive here and passed on. */
        coverMm: Double? = null,
        /** The ECP exposure class, fcu and environment row an ECP isolated footing's cover is read from. Null = not chosen. */
        ecpCover: com.civileg.app.domain.calculations.exposure.EcpColumnInputs? = null,
        /**
         * The service load under each column of a combined footing, kN, as the engineer entered them. The combined
         * design sizes its plan area on these; the screen collects them and this wrapper has to carry them through.
         */
        serviceLoad1Kn: Double? = null,
        serviceLoad2Kn: Double? = null,
        /**
         * The second column's width and depth, mm, for a combined footing. Null = not entered, and the engine refuses a
         * combined design rather than designing both columns on the first one's dimensions.
         */
        col2B: Double? = null,
        col2T: Double? = null
    ) {

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("p", p)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("soil", soil)
                InputGuard.positive("colB", colB)
                InputGuard.positive("colT", colT)
                InputGuard.nonNegative("excavationDepthM", excavationDepthM)
                InputGuard.nonNegative("workingSpaceM", workingSpaceM)
                InputGuard.nonNegative("blindingThicknessM", blindingThicknessM)
                val res = withContext(Dispatchers.Default) { calculatorEngine.calculateFooting(
                    type = type,
                    coverMm = coverMm,
                    ecpCover = ecpCover,
                    p = p,
                    ps = ps,
                    fcu = fcu,
                    fy = fy,
                    soil = soil,
                    colB = colB,
                    colT = colT,
                    col2B = col2B,
                    col2T = col2T,
                    code = code,
                    p2 = p2,
                    distance = distance,
                    maxLeft = maxLeft,
                    maxRight = maxRight,
                    combinedThickness = combinedThickness,
                    serviceLoad1Kn = serviceLoad1Kn,
                    serviceLoad2Kn = serviceLoad2Kn
                ) }
                
                // Validate Footing. No dead-load comparison here: a footing takes a service axial load, not a dead
                // load on a member, and the comparison has no definition for a footing. The page used to call it
                // anyway, and the call could only ever return nothing - so it looked like a check that passed.
                val report = CalculationValidator.validate(res)
                _validationReport.value = report
                
                _solvedInputs.value = FootingSolvedInputs(
                    type, p, ps, p2, distance, fcu, fy, soil, colB, colT, code,
                    maxLeft, maxRight,
                    excavationDepthM, workingSpaceM, blindingThicknessM, column
                )
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                // A failed calculation leaves no design behind it. The result used to survive the throw, so a page that
                // already held one kept showing the previous design beside the new inputs, and an export handed back
                // that design's drawing - a sheet that does not match the numbers printed beside it. Nothing computes
                // behind a refusal, so nothing stays on the card either.
                _result.value = null
                _solvedInputs.value = null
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

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same footing's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedFootingId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedFootingId = 0L }
        return savedDesignId to savedFootingId
    }

    fun saveFooting(projectId: Long, name: String, result: CalculatorEngine.FootingResult) {
        if (result.refusalEn != null) {
            _error.value = result.refusalEn
            return
        }
        val solved = _solvedInputs.value
        if (solved == null) {
            _error.value = com.civileg.app.domain.calculations.fsT("أعد التصميم قبل الحفظ", "No solved inputs for this result; design again before saving")
            return
        }
        viewModelScope.launch {
            val (designId, footingId) = rowsFor(projectId)
            val rows = repository.saveFootingDesign(
                projectId, name, result, solved.fcu, solved.fy, id = designId, detailId = footingId
            )
            savedDesignId = rows.designId
            savedFootingId = rows.detailId
        }
    }

    /** Save this footing as a new record instead of replacing the one this page wrote last. */
    fun saveFootingAsNew(projectId: Long, name: String, result: CalculatorEngine.FootingResult) {
        savedDesignId = 0L
        savedFootingId = 0L
        saveFooting(projectId, name, result)
    }

    /** Standalone DXF sheet for the current footing design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        // The snapshot the design was solved with: the isolated sheet reads it for the materials and the dowel data, and
        // the combined sheet reads it for the materials. Declared here because both branches use it.
        val solved = _solvedInputs.value
        // A refused design has no sheet: no drawing, no schedule, no quantities. The page shows the refusal sentence.
        if (res.refusalEn != null) return null
        if (res.type == CalculatorEngine.FootingType.ISOLATED && res.length > 0.0 && res.reinforcementBottom.spacing > 0.0) {
            return com.civileg.app.utils.ElementDxfDrawings.footingSheet(
                title = "FOOTING ${res.type.displayNameEn}",
                widthMm = res.width,
                lengthMm = res.length,
                thicknessMm = res.thickness,
                coverMm = res.coverMm,
                barDiaMm = res.barDiameter.toDouble(),
                barSpacingMm = res.reinforcementBottom.spacing,
                // Mark 2's own row. The isolated design states both directions now, so the sheet draws the transverse
                // bars the transverse direction was designed for instead of a copy of the main row.
                transverseBarDiaMm = res.transverseBottom?.diameter?.toDouble() ?: 0.0,
                transverseBarSpacingMm = res.transverseBottom?.spacing ?: 0.0,
                columnWidthMm = res.column1Size.first,
                columnDepthMm = res.column1Size.second,
                // The design's own materials, carried on the result; the screen's values are the fallback for a result saved
                // before the result carried them.
                fyMpa = res.fyMpa.takeIf { it > 0.0 } ?: (solved?.fy ?: 0.0),
                fcuMpa = res.fcuMpa.takeIf { it > 0.0 } ?: (solved?.fcu ?: 0.0),
                code = res.code.name,
                column = solved?.column,
                soilPressureKpa = res.soilPressure,
                // The dowel bond length and the three excavation values are the same ones the panels read:
                // formed from this design's own fcu, fy and dowel diameter, and taken from the solved snapshot.
                dowelLdMm = solved?.let { si ->
                    com.civileg.app.domain.calculations.base.FootingDowelDevelopment.forDowel(
                        code = si.code, fcuMpa = si.fcu, fyMpa = si.fy, dowelDiaMm = si.column?.barDiaMm ?: 0.0
                    )?.lengthMm
                },
                dowelLdClause = solved?.let { si ->
                    com.civileg.app.domain.calculations.base.FootingDowelDevelopment.forDowel(
                        code = si.code, fcuMpa = si.fcu, fyMpa = si.fy, dowelDiaMm = si.column?.barDiaMm ?: 0.0
                    )?.clause
                },
                excavationDepthM = solved?.excavationDepthM ?: 0.0,
                workingSpaceM = solved?.workingSpaceM ?: 0.0,
                blindingThicknessM = solved?.blindingThicknessM ?: 0.0,
                codeLabel = res.code.name,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Cover ${res.coverMm.toInt()} mm from the calc",
                    com.civileg.app.domain.calculations.detailing.HookGeometry.LEG_NOTE,
                    "Same bars both directions (the calc gives one spacing)",
                    // The status sentence is its own note. Run into the sentence above it, it was one long line the
                    // notes block wrapped at the character budget, and at a footing size that put the break between
                    // "NOT" and "ISSUED": the sheet then carried a text record reading only ISSUED beside a bar table
                    // reading TOTAL (PRELIMINARY), two statuses in one document.
                    "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing.",
                    "Cut lengths PRELIMINARY; steel cost NOT ISSUED"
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
                // The second column's own size. 0 = the record states none, and the sheet says so in its notes rather
                // than drawing column 1 a second time.
                col2WidthMm = res.column2Size?.first ?: 0.0,
                col2DepthMm = res.column2Size?.second ?: 0.0,
                columnPositionsMm = listOf(c1, c2),
                widthMm = res.width,
                longBottomCount = res.barsX,
                // The transverse row the design states, or nothing at all when it holds none: the old line fell back
                // to the main diameter, which drew a row no design had selected.
                // The same accessor the schedule reads: an isolated record that predates the row still states its mesh both
                // ways, and the sheet must draw the row the schedule prices.
                transCount = res.transverseRowStated?.numBars ?: 0,
                transDiaMm = res.transverseRowStated?.diameter?.toDouble() ?: 0.0,
                // The row the design states, or nothing: the sheet draws no top bar mark for a row the design does not hold.
                topCount = res.topRowStated?.numBars ?: 0,
                topDiaMm = res.topRowStated?.diameter?.toDouble() ?: 0.0,
                columnDepthMm = res.column1Size.second,
                soilPressureKpa = res.soilPressure,
                // The sheet says which row the design does not hold: a missing mark is a fact about the design, not a gap.
                refusalNotes = com.civileg.app.domain.calculations.utils.FootingRowNotes.forResult(res),
                fyMpa = res.fyMpa.takeIf { it > 0.0 } ?: (solved?.fy ?: 0.0),
                fcuMpa = res.fcuMpa.takeIf { it > 0.0 } ?: (solved?.fcu ?: 0.0),
                code = res.code.name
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
                        rebarYDia = res.barDiameter.toDouble(),
                        rebarYSpatial = res.reinforcementBottom.spacing,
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
                    // The bottom mat's governing row, named for what the string counts. It was "Reinforcement",
                    // which reads as a total over the whole mat: on an isolated footing it printed 28Ø18 above
                    // "Bars X 19 Ø18" and "Bars Y 28 Ø18", and because it happened to equal the Y row a reader took
                    // 28 for the count and then found 19 in the X row. The number is the engine's own count for the
                    // governing row (CalculatorEngine's mainBarCount, one direction), so the label says mat and row.
                    // The page does design a top mat - a combined footing carries reinforcementTop - so the row
                    // earns its place and the fix is the name, not the deletion.
                    "Bottom mat, governing row" to res.reinforcementBottom.barString,
                    "Bars X" to "${res.barsX} Ø${res.barDiameter}",
                    "Bars Y" to "${res.barsY} Ø${res.barDiameter}",
                    // The top mat's anchorage, when the design states it. Printed here as well as on the sheet: a check
                    // that appears on one surface and not the other is half a row.
                    *listOfNotNull(res.topMatAnchorage?.let { "Top mat anchorage" to it }).toTypedArray(),
                    *listOfNotNull(res.bottomDevelopment?.let { "Bottom bar development" to it }).toTypedArray(),
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    "Bar bending schedule" to "cutting lengths (bends, hooks, anchorage, laps) have no verified code basis, so the schedule is not produced",
                    "Net bar lengths" to com.civileg.app.domain.calculations.utils.BbsGenerator.footingNetLengthNote(res),
                    "Steel Weight (${com.civileg.app.domain.calculations.base.FootingSteelBasis.NOTE})" to "${String.format("%.1f", res.steelWeight)} kg",
                    // Efficiency and Optimal were unassessed defaults (100% / Yes) printed beside an UNSAFE verdict
                ) + (if (res.assessmentIncomplete.orEmpty().isNotEmpty()) mapOf("Assessment notes" to res.assessmentIncomplete.orEmpty().joinToString("; ")) else emptyMap())
                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة - ${res.type.displayName}",
                    // The report's findings, in English, in the section the screen's card mirrors.
                    inputWarnings = _validationReport.value?.warningsEn.orEmpty(),

                    titleEn = "Footing Design Report — ${res.type.displayNameEn}",
                    subtitle = "Code: $codeName  •  ${res.width}×${res.length}×${res.thickness}mm",
                    designType = "Footing (${res.type.displayNameEn})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = res.safetyChecks.map {
                        GenericSafetyCheck(
                            it.name, it.value, it.limit, it.unit, it.isSafe,
                            // The ceiling row carries the clause and the term that set it: the report prints the
                            // reference under the check name, and the report is English whatever the app's language is.
                            reference = if (it.name == FootingBarSpacingCeiling.ROW_NAME)
                                FootingBarSpacingCeiling.basisTextEn(res.code, res.thickness) else null,
                            // A statement, not a verdict: the engine clamps the spacing into the ceiling, so the row
                            // can never fail. It prints, and the report's tally and banner leave it out.
                            informational = FootingBarSpacingCeiling.isCeilingRow(it.name),
                            notAssessed = it.notAssessed,
                            // The same sentence the card prints: the report is the copy that gets filed.
                            reason = it.reason,
                            direction = it.direction
                        )
                    },
                    isSafe = res.isSafe,
                    // One rule, read from the domain: a declined check leaves the assessment open, and nothing else does.
                    // The overall isSafe flag used to be a term here, which made the band read NOT FULLY CHECKED on every
                    // footing whose checks passed - including a passing footing with no note at all, where the two cases
                    // became indistinguishable on the page. A computed failure is a failure, not a pending assessment.
                    assessmentPending = com.civileg.app.domain.calculations.base.footingAssessmentIncomplete(res),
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
