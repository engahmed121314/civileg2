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
import com.civileg.app.db.DesignType
import javax.inject.Inject

@HiltViewModel
class FootingViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val planRepository: com.civileg.app.db.Plan2DRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.FootingResult?>()
    val result: LiveData<CalculatorEngine.FootingResult?> = _result

    private val _storedLabel = MutableLiveData<com.civileg.app.domain.plan2d.StoredDesignLabel?>(null)

    /** The saved design this page was opened on, or null when the page is a fresh calculation. */
    val storedLabel: LiveData<com.civileg.app.domain.plan2d.StoredDesignLabel?> = _storedLabel

    // The concrete and steel grades of the saved design this page was opened on. They live in the row's input
    // data, and a save from an opened design needs them because there are no solved inputs to take them from.
    private var storedFcu: Double? = null
    private var storedFy: Double? = null

    // The opened row's whole input record, kept so a save from an opened design writes a row that can itself be
    // reopened. Null for a row saved before that record existed.
    private var storedSolvedInputsJson: String? = null

    private val _storedInputs = MutableLiveData<com.civileg.app.domain.plan2d.FootingInputsFill.Result?>(null)

    /**
     * The form values of the design this page was opened on, or the reasons they could not be read.
     *
     * Null means the page is a fresh calculation. A result whose snapshot is null names what was missing or
     * unreadable, and the form must not be filled at all in that case.
     */
    val storedInputs: LiveData<com.civileg.app.domain.plan2d.FootingInputsFill.Result?> = _storedInputs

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
        /** The combined footing's depth in mm. A single footing is solved with the same 600 mm the form shows. */
        val combinedThicknessMm: Double,
        /** Column dowel, tie and height data the user entered for the drawing; null = none entered. Not used by the design. */
        val column: com.civileg.app.utils.ColumnStarterData? = null
    )
    private val _solvedInputs = MutableLiveData<FootingSolvedInputs?>()
    val solvedInputs: LiveData<FootingSolvedInputs?> = _solvedInputs

    /**
     * What the page's drawing is drawn with.
     *
     * A page that has just solved a design draws from the inputs it solved; a page opened on a saved design
     * draws from the row it was opened from. Without this, an opened design drew its column as NOT DEFINED and
     * left out the lap splice, because the drawing was reading a solved-inputs value the opened page never has.
     */
    data class DrawingInputs(
        val fcuMpa: Double?,
        val fyMpa: Double?,
        val code: DesignCode?,
        val column: com.civileg.app.utils.ColumnStarterData?
    )

    private val _drawingInputs = MutableLiveData<DrawingInputs?>()
    val drawingInputs: LiveData<DrawingInputs?> = _drawingInputs

    /**
     * What the page says after a save that changed the plan.
     *
     * A save from a plan element's page is not only a new design row: the element now shows that row, and a
     * page that saved silently would leave the reader thinking the plan still shows the design it was placed
     * from.
     */
    private val _saveNote = MutableLiveData<String?>()
    val saveNote: LiveData<String?> = _saveNote

    /**
     * Opens a saved footing design on this page.
     *
     * The stored result is read back into the engine's own result type and shown exactly as it was saved. It is
     * not recomputed: the inputs on the form are left as they are, and the page carries the design's name and
     * date so the numbers on it read as a saved design rather than a fresh one. A row that is missing, of
     * another type or unreadable sets the page's error naming that design and leaves no result, so the page
     * never shows a blank where a design should be.
     */
    fun openStoredDesign(designId: Long) {
        viewModelScope.launch {
            val row = repository.getDesignById(designId)
            if (row == null) {
                _error.value = com.civileg.app.domain.calculations.fsT(
                    "التصميم المحفوظ غير موجود",
                    "That saved design no longer exists"
                )
                return@launch
            }
            if (row.type != DesignType.FOOTING && row.type != DesignType.COMBINED_FOOTING) {
                _error.value = com.civileg.app.domain.calculations.fsT(
                    "هذا التصميم المحفوظ ليس تصميم قاعدة",
                    "That saved design is not a footing design"
                )
                return@launch
            }
            val parsed = runCatching {
                storedGson.fromJson(row.results, CalculatorEngine.FootingResult::class.java)
            }.getOrNull()
            if (parsed == null) {
                _error.value = com.civileg.app.domain.calculations.fsT(
                    "تعذر فتح هذا التصميم المحفوظ",
                    "This saved design cannot be opened: its stored result could not be read"
                )
                return@launch
            }
            val input = runCatching {
                com.google.gson.JsonParser.parseString(row.inputData).asJsonObject
            }.getOrNull()
            storedFcu = input?.get("fcu")?.takeIf { it.isJsonPrimitive }?.asDouble
            storedFy = input?.get("fy")?.takeIf { it.isJsonPrimitive }?.asDouble
            storedSolvedInputsJson = input?.get(DesignRepository.SOLVED_INPUTS_KEY)
                ?.takeIf { it.isJsonObject }?.asJsonObject?.toString()
            _result.value = parsed
            _storedLabel.value = com.civileg.app.domain.plan2d.StoredDesignLabel(row.name, row.createdAt.time)
            val read = com.civileg.app.db.FootingInputsReader.read(row)
            _storedInputs.value = read
            // The drawing of an opened design reads the row, not the solved inputs this page never had.
            val record = read.snapshot
            _drawingInputs.value = DrawingInputs(
                fcuMpa = record?.fcu ?: storedFcu,
                fyMpa = record?.fy ?: storedFy,
                code = record?.code?.let { name -> DesignCode.values().firstOrNull { it.name == name } },
                column = record?.column?.let {
                    com.civileg.app.utils.ColumnStarterData(
                        barDiaMm = it.barDiaMm,
                        barCount = it.barCount,
                        tieDiaMm = it.tieDiaMm,
                        tieSpacingMm = it.tieSpacingMm,
                        columnHeightMm = it.columnHeightMm
                    )
                }
            )
        }
    }

    /**
     * Opens the page of a plan element, by the element rather than by a design.
     *
     * An element that already carries a design opens that design. An element that carries none is a page with
     * nothing on it yet: the user designs it there, and the save is what gives the element its design. The
     * element is not looked up in the plan's memory, because the plan page is not the one saving.
     */
    fun openElementDesign(projectId: Long, elementId: Int) {
        viewModelScope.launch {
            val designId = try {
                planRepository.elementDesignId(projectId, elementId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = com.civileg.app.domain.calculations.fsT(
                    "تعذر قراءة هذا العنصر من الخطة",
                    "This element's design could not be read from the plan"
                )
                return@launch
            }
            if (designId != null) openStoredDesign(designId)
        }
    }

    // The repository's Gson keeps non-finite engine values, which a design can legitimately hold; the default
    // Gson throws on those, and a saved design that fails to open for that reason would be a lie about the row.
    private val storedGson: com.google.gson.Gson =
        com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create()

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
            // A new calculation is a new design. The saved design this page may have been opened on is let go
        // first, so the page can never show fresh numbers under the saved design's name.
        _storedLabel.value = null
        storedFcu = null
        storedFy = null
        storedSolvedInputsJson = null
        _storedInputs.value = null
        _drawingInputs.value = null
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
                    excavationDepthM, workingSpaceM, blindingThicknessM, combinedThickness, column
                )
                _drawingInputs.value = DrawingInputs(fcuMpa = fcu, fyMpa = fy, code = code, column = column)
                _result.value = res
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
        _drawingInputs.value = null
        pendingDrawingBitmap = null
    }

    /**
     * Saves the result on the page as a new design row.
     *
     * This never updates an existing row. Saving from a design opened out of the plan inserts a new design and
     * leaves the stored one exactly as it was, which is what the page's banner tells the reader; a replace, if
     * it is ever wanted, is a separate confirmation and not a side effect of saving.
     */
    fun saveFooting(
        projectId: Long,
        name: String,
        result: CalculatorEngine.FootingResult,
        /** The plan element this page was opened for, when it was opened from the plan. */
        elementId: Int? = null
    ) {
        val solved = _solvedInputs.value
        // An opened saved design has no solved inputs: its grades come from the row it was opened from.
        val fcu = solved?.fcu ?: storedFcu
        val fy = solved?.fy ?: storedFy
        if (fcu == null || fy == null) {
            _error.value = com.civileg.app.domain.calculations.fsT("أعد التصميم قبل الحفظ", "No solved inputs for this result; design again before saving")
            return
        }
        // The whole record the result was solved from, so the row this writes can be reopened and refilled.
        // An opened design that predates the record keeps having none, and its new row will say so too.
        val solvedJson = solved?.let { storedGson.toJson(it) } ?: storedSolvedInputsJson
        viewModelScope.launch {
            val designId = repository.saveFootingDesign(
                projectId = projectId,
                name = name,
                result = result,
                fcu = fcu,
                fy = fy,
                columnLoadKn = solved?.pu,
                allowableBearingKpa = solved?.soil,
                solvedInputsJson = solvedJson
            )
            // The page is no longer showing the design it was opened on: it has just written a new one.
            _storedLabel.value = null
            // The element this page was opened for now shows what was just saved, so the plan and the page
            // cannot be looking at two different designs. A second save moves it again, deliberately.
            if (elementId != null) {
                val linked = try {
                    planRepository.setElementDesign(projectId, elementId, designId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                _saveNote.value = if (linked) {
                    com.civileg.app.domain.calculations.fsT(
                        "تم الحفظ: العنصر في الخطة يعرض هذا التصميم المحفوظ الآن.",
                        "Saved. The element on the plan now shows this saved design."
                    )
                } else {
                    com.civileg.app.domain.calculations.fsT(
                        "تم حفظ التصميم، لكن هذا العنصر لم يعد موجودًا في الخطة، فلم يُربط به.",
                        "The design was saved, but that element is no longer on the plan, so it was not linked."
                    )
                }
            }
        }
    }

    /** The code's name as the sheets print it. One mapping, so the label and the code cannot disagree. */
    private fun codeName(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "ECP"
        DesignCode.ACI -> "ACI"
        DesignCode.SBC -> "SBC"
        else -> code.name
    }

    /** Standalone DXF sheet for the current footing design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if (res.type == CalculatorEngine.FootingType.ISOLATED && res.length > 0.0 && res.reinforcementBottom.spacing > 0.0) {
            // The grades, the code and the column data come from whatever this page is showing: its own solved
            // inputs, or the record of the design it was opened on.
            val drawing = _drawingInputs.value
            return com.civileg.app.utils.ElementDxfDrawings.footingSheet(
                title = "FOOTING ${res.type.displayNameEn}",
                widthMm = res.width,
                lengthMm = res.length,
                thicknessMm = res.thickness,
                coverMm = res.coverMm,
                barDiaMm = res.barDiameter.toDouble(),
                barSpacingMm = res.reinforcementBottom.spacing,
                columnWidthMm = res.column1Size.first,
                columnDepthMm = res.column1Size.second,
                fyMpa = drawing?.fyMpa ?: 0.0,
                fcuMpa = drawing?.fcuMpa ?: 0.0,
                code = codeName(drawing?.code ?: res.code),
                column = drawing?.column,
                soilPressureKpa = res.soilPressure,
                codeLabel = codeName(drawing?.code ?: res.code),
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Cover ${res.coverMm.toInt()} mm from the calc",
                    "Bar values: SBC 304-CR-2018 Table 25.3.1 (90 deg hook 12 db, bend 6 db)",
                    "Same bars both directions (the calc gives one spacing)",
                    "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing. Cut lengths PRELIMINARY; steel cost NOT ISSUED"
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
                    "Reinforcement" to res.reinforcementBottom.barString,
                    "Bars X" to "${res.barsX} Ø${res.barDiameter}",
                    "Bars Y" to "${res.barsY} Ø${res.barDiameter}",
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    "Bar bending schedule" to "NOT ISSUED - cutting lengths (bends, hooks, anchorage, laps) have no verified code basis",
                    "Net bar lengths" to com.civileg.app.domain.calculations.utils.BbsGenerator.footingNetLengthNote(res),
                    "Steel Weight (plan dimensions, no cover, laps, hooks or bends)" to "${String.format("%.1f", res.steelWeight)} kg",
                    // Efficiency and Optimal were unassessed defaults (100% / Yes) printed beside an UNSAFE verdict
                ) + (if (res.assessmentIncomplete.orEmpty().isNotEmpty()) mapOf("Not assessed" to res.assessmentIncomplete.orEmpty().joinToString("; ")) else emptyMap())
                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة - ${res.type.displayName}",
                    titleEn = "Footing Design Report — ${res.type.displayNameEn}",
                    subtitle = "Code: $codeName  •  ${res.width}×${res.length}×${res.thickness}mm",
                    designType = "Footing (${res.type.displayNameEn})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = res.safetyChecks.map {
                        GenericSafetyCheck(
                            it.name, it.value, it.limit, it.unit, it.isSafe, notAssessed = it.notAssessed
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
