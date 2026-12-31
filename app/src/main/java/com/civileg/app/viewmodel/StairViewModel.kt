package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.StairFlightGeometry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class StairViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.StairResult?>()
    val result: LiveData<CalculatorEngine.StairResult?> = _result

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

    /** Supporting beam inputs for a beam-supported stair (stirrup size and spacing are user inputs, not designed). */
    @Volatile
    var beamSupport: com.civileg.app.utils.ElementDxfDrawings.StairBeam? = null

    /** Optional stirrup-cage detail inputs (mm); null = blank field (default size, spacing not defined).  */
    @Volatile var cageHeightMm: Double? = null
    @Volatile var cageLengthMm: Double? = null
    @Volatile var cageSpacingMm: Double? = null
    /** Step bar and cage bar sizes (mm), user inputs; null = blank, so no schedule row and no size label. */
    @Volatile var stepBarDiaMm: Double? = null
    @Volatile var stepBarSpacingMm: Double? = null
    @Volatile var cageDiaMm: Double? = null

    fun calculateStairPro(
        type: CalculatorEngine.StairType,
        span: Double,
        riser: Double,
        tread: Double,
        deadLoad: Double,
        liveLoad: Double,
        fcu: Double,
        fy: Double,
        code: DesignCode,
        stairWidthMm: Double = 1200.0,
        supportCondition: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
        landingLengthMm: Double? = null, landingWidthMm: Double? = null, landingThicknessMm: Double? = null,
        // The side the landing spans on: null = not chosen, and null must reach the lane's not-designed branch
        // rather than a guess at which side it is.
        landingSpanDirection: LandingSpanDirection? = null,
        manualMainDia: Int? = null, manualMainSpacing: Double? = null, manualTopDia: Int? = null, manualTopSpacing: Double? = null,
        beam: com.civileg.app.utils.ElementDxfDrawings.StairBeam? = null,
        cageHeightMm: Double? = null, cageLengthMm: Double? = null, cageSpacingMm: Double? = null,
        stepBarDiaMm: Double? = null, stepBarSpacingMm: Double? = null, cageDiaMm: Double? = null
    ) {
        beamSupport = beam
        this.cageHeightMm = cageHeightMm
        this.cageLengthMm = cageLengthMm
        this.cageSpacingMm = cageSpacingMm
        this.stepBarDiaMm = stepBarDiaMm
        this.stepBarSpacingMm = stepBarSpacingMm
        this.cageDiaMm = cageDiaMm

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("span", span)
                InputGuard.positive("riser", riser)
                InputGuard.positive("tread", tread)
                InputGuard.nonNegative("deadLoad", deadLoad)
                InputGuard.nonNegative("liveLoad", liveLoad)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("stairWidthMm", stairWidthMm)
                val res = withContext(Dispatchers.Default) { calculatorEngine.designStaircase(
                    type = type,
                    span = span,
                    riser = riser,
                    tread = tread,
                    deadLoad = deadLoad,
                    liveLoad = liveLoad,
                    fcu = fcu,
                    fy = fy,
                    code = code,
                    stairWidthMm = stairWidthMm,
                    supportCondition = supportCondition, landingLengthMm = landingLengthMm,
                    landingWidthMm = landingWidthMm, landingThicknessMm = landingThicknessMm,
                    landingSpanDirection = landingSpanDirection,
                    manualMainDia = manualMainDia, manualMainSpacing = manualMainSpacing,
                    manualTopDia = manualTopDia, manualTopSpacing = manualTopSpacing
                ) }
                
                // Validate result for engineering consistency
                val report = CalculationValidator.validateStair(res)
                _validationReport.value = report
                
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    companion object {
        /** Shown when an export or a save is asked for a result the engine never computed. */
        const val CALCULATION_FAILED_REFUSAL =
            "This calculation failed, so there is nothing to export or save."
    }

    /** Drop the current result (inputs changed or a new attempt started). */
    fun clearResult() {
        _result.value = null
        _validationReport.value = null
        _error.value = null
        pendingDrawingBitmap = null
    }

    // Fixed legacy support
    fun calculateStair(rise: Double, run: Double, width: Double, load: Double, fcu: Double, fy: Double, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.ui.defaultDesignCode()) {
        calculateStairPro(CalculatorEngine.StairType.SINGLE_FLIGHT, run, rise, 300.0, load * 0.6, load * 0.4, fcu, fy, code, stairWidthMm = width)
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same stair's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedStairId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedStairId = 0L }
        return savedDesignId to savedStairId
    }

    fun saveStair(projectId: Long, name: String, result: CalculatorEngine.StairResult) {
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(result)) {
            // Only a failed calculation is told why: a case the lane does not carry is already explained on the page.
            if (result.calculationFailed) _error.value = CALCULATION_FAILED_REFUSAL
            return
        }
        viewModelScope.launch {
            val (designId, stairId) = rowsFor(projectId)
            val rows = repository.saveStairDesign(projectId, name, result, id = designId, detailId = stairId)
            savedDesignId = rows.designId
            savedStairId = rows.detailId
        }
    }

    /** Save this stair as a new record instead of replacing the one this page wrote last. */
    fun saveStairAsNew(projectId: Long, name: String, result: CalculatorEngine.StairResult) {
        savedDesignId = 0L
        savedStairId = 0L
        saveStair(projectId, name, result)
    }

    /** Parses "Ø12 @ 150 mm c/c" into (diameter, spacing); (0, 0) when the text has no bar. */
    private fun barOf(text: String): Pair<Double, Double> {
        val m = Regex("Ø\\s*(\\d+(?:\\.\\d+)?)\\s*@\\s*(\\d+(?:\\.\\d+)?)").find(text) ?: return 0.0 to 0.0
        return m.groupValues[1].toDouble() to m.groupValues[2].toDouble()
    }

    /**
     * The declared support and the analysis behind it, in words the sheet and the report can print.
     * A sheet that does not state the assumption does not tell its reader what the design is, and the
     * enum names it used to print (CONTINUOUS_OVER_LANDING, CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED)
     * name the state without saying what it means.
     */
    /**
     * The landing line on the sheet. It names the code's slab clause the landing was designed under, the
     * side it spans on, and the bearing assumption - a note that says "one-way strip per ECP" on an ACI
     * sheet names a rule the design did not use.
     */
    // A table number or a clause prints only when the design ran under that code. Where nothing was
    // read for the selected code the line carries "-" rather than another code's table: an ECP table on
    // an ACI stair sends the reader to the wrong page. Same shape as ProfessionalWallOpeningDrawing's
    // `sourced` flag, whose schedule prints "-" for anything not sourced.
    private fun topBarLine(r: CalculatorEngine.StairResult): String = when (r.code) {
        DesignCode.ECP -> "Top bars: size from ECP 203 Eq. 6-2, extension = larger of L/4 and the ECP 4-2-5-1 development length"
        DesignCode.ACI, DesignCode.SBC -> "Top bars: size and extension after the design reference; source: -"
    }

    private fun cutLengthLine(r: CalculatorEngine.StairResult): String = when (r.code) {
        DesignCode.SBC -> "Hooks, bends, cut lengths: SBC 304 Table 25.3.1"
        DesignCode.ECP, DesignCode.ACI -> "Hooks, bends, cut lengths: source: -"
    }

    private fun beamStirrupHookLine(code: DesignCode): String = when (code) {
        DesignCode.SBC -> "Supporting beam: stirrup size and spacing are user inputs, not designed; stirrup hook per SBC 304 Table 25.3.2; shape after the design reference"
        DesignCode.ECP, DesignCode.ACI -> "Supporting beam: stirrup size and spacing are user inputs, not designed; stirrup hook shape after the design reference"
    }

    private fun landingBasisLine(r: CalculatorEngine.StairResult): String {
        // Family and number only, the way a sheet names a code (DesignCode.shortLabel): the edition is claimed
        // beside the individual checks that were verified against it, not on a drawing line.
        val clause = when (r.code) {
            DesignCode.ECP -> "${DesignCode.ECP.shortLabel} 6-2-1-2 and 6-2-1-2-3"
            DesignCode.ACI -> "${DesignCode.ACI.shortLabel} 7.3.1.1 and 7.6.1.1"
            DesignCode.SBC -> "${DesignCode.SBC.shortLabel} 7.3.1.1 and 7.6.1.1"
        }
        val direction = when (r.landingSpanDirection) {
            LandingSpanDirection.SHORT_SIDE -> "the short side"
            LandingSpanDirection.LONG_SIDE -> "the long side"
            null -> null
        }
        return when {
            r.landingRebar.isBlank() && direction == null && r.landingLengthMm != null ->
                "Landing bars: NOT DESIGNED - the side the landing spans on is not chosen, and the span decides its steel"
            r.landingRebar.isBlank() ->
                "Landing bars: not designed on this run (no landing dimensions supplied). Step bars and stirrup cage: diameter and spacing are user inputs"
            else ->
                "Landing bars: $r.landingRebar - one-way solid slab under $clause, spanning $direction. " +
                    "Bearing assumed at midspan, the position of maximum moment for a point load on the strip, " +
                    "so the conservative one. Step bars and stirrup cage: diameter and spacing are user inputs"
        }
    }

    private fun supportBasisLine(r: CalculatorEngine.StairResult): String {
        val declared = when (r.supportCondition) {
            StairSupportCondition.UNSPECIFIED -> "not declared"
            StairSupportCondition.SIMPLY_SUPPORTED -> "simply supported"
            StairSupportCondition.CONTINUOUS_OVER_LANDING -> "continuous over the landing"
        }
        val stepModel = r.type == CalculatorEngine.StairType.CANTILEVER ||
            r.type == CalculatorEngine.StairType.SPIRAL
        if (stepModel) {
            // The step models read no support condition, and a declaration that arrives with one is
            // refused by the engine rather than read into the design. The sheet then names the declared
            // condition and says no model was issued for it - never numbers beside a basis they never had.
            val which = if (r.type == CalculatorEngine.StairType.SPIRAL) "spiral" else "cantilever"
            return if (r.supportCondition == StairSupportCondition.UNSPECIFIED)
                "Analysis model: the $which step model, which takes no support condition."
            else "Declared support: $declared. Analysis model: none for this case - the $which step model " +
                "takes no support condition, so a declared one is refused rather than read."
        }
        val model = when (r.analysisStatus) {
            StairAnalysisStatus.CASE_MODEL_IMPLEMENTED -> "implemented model for the declared case"
            StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED ->
                "conservative simply supported flight; the declared support is not credited"
            StairAnalysisStatus.UNSUPPORTED_CASE -> "no analysis model for this case"
        }
        return "Declared support: $declared. Analysis model: $model."
    }

    /** Standalone DXF sheet for the current stair design (null when no result). */
    /**
     * The sheet for [from], or for the page's current result when no result is given.
     *
     * The parameter exists because an export runs on a background thread while the page stays live: a caller that has
     * already captured the result must build the drawing from THAT, or the file it writes is the drawing of whatever
     * the page holds by the time the renderer runs. Both exports pass their captured result; the no-argument form
     * stays for the callers that read the page directly.
     */
    fun buildDxfDrawing(from: CalculatorEngine.StairResult? = _result.value): com.civileg.app.utils.DxfDrawable? {
        val currentResult = from ?: return null
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(currentResult)) return null
        // The cantilever step has no sheet yet: its section is not the flight section, and drawing a
        // flight for a cantilever would show a member the design does not have.
        if (currentResult.type == CalculatorEngine.StairType.CANTILEVER ||
            currentResult.type == CalculatorEngine.StairType.SPIRAL) return null
        // Same geometry as CalculatorEngine.designStaircase: span in metres, riser and tread in mm.
        val geometry = StairFlightGeometry.from(currentResult.span, currentResult.riser, currentResult.tread)
        val pdfCover = when (currentResult.code) {
            DesignCode.ACI -> 38.0
            DesignCode.SBC -> 40.0
            else -> 25.0
        }
        // The bottom bar's lap case. The overhang is the landing the page already carries, less the cover at its
        // far end: the bar cannot run further into the landing than the landing reaches, so the number is derived
        // rather than typed. The anchorage length is the same ECP 4-2-5-1 length the top bar's extension is
        // measured against. With no landing there is no overhang, and the case is reported as not decided -
        // never decided by a default.
        val bottomDiaMm = currentResult.reinforcement.diameter.toDouble()
        val bottomAnchorageMm = if (bottomDiaMm > 0.0)
            com.civileg.app.utils.ElementDxfDrawings.Detailing.ldEcp(
                bottomDiaMm, currentResult.fy, currentResult.fcu, false) else 0.0
        val bottomOverhangMm = com.civileg.app.domain.calculations.utils.StairBottomBarLapRule
            .overhangMm(currentResult.landingLengthMm, pdfCover)
        val bottomLapCase = com.civileg.app.domain.calculations.utils.StairBottomBarLapRule
            .decide(bottomOverhangMm, bottomAnchorageMm)
        return com.civileg.app.utils.ElementDxfDrawings.stairSection(
            title = "STAIR ${currentResult.type.displayNameEn}",
            runMm = geometry.runMm,
            riseMm = currentResult.riser,
            steps = geometry.riserCount,
            scheduleIssued = currentResult.quantityReview?.fabricationScheduleAvailable != false,
            treadCount = geometry.treadCount,
            waistThicknessMm = currentResult.thickness,
            coverMm = pdfCover,
            barDiaMm = currentResult.reinforcement.diameter.toDouble(),
            barSpacingMm = currentResult.reinforcement.spacing,
            distBarDiaMm = currentResult.distributionReinforcement.diameter.toDouble(),
            distBarSpacingMm = currentResult.distributionReinforcement.spacing,
            topBarDiaMm = barOf(currentResult.flightTopRebar).first,
            topBarSpacingMm = barOf(currentResult.flightTopRebar).second,
            landingBarDiaMm = barOf(currentResult.landingRebar).first,
            landingBarSpacingMm = barOf(currentResult.landingRebar).second,
            landingLengthMm = currentResult.landingLengthMm ?: 0.0,
            landingThicknessMm = currentResult.landingThicknessMm ?: 0.0,
            stairWidthMm = currentResult.stairWidthMm,
            beam = beamSupport,
            stepCageHeightMm = cageHeightMm ?: 0.0,
            stepCageLengthMm = cageLengthMm ?: 0.0,
            stepCageSpacingMm = cageSpacingMm ?: 0.0,
            stepBarDiaMm = stepBarDiaMm ?: 0.0,
            stepBarSpacingMm = stepBarSpacingMm ?: 0.0,
            stepCageDiaMm = cageDiaMm ?: 0.0,
            topExtensionMm = barOf(currentResult.flightTopRebar).first.let { d ->
                if (d > 0.0) com.civileg.app.domain.calculations.utils.StairTopBar.extensionMm(
                    kotlin.math.hypot(geometry.runMm, geometry.riseMm), d, currentResult.fcu, currentResult.fy) else 0.0
            },
            // The bottom bar's ends: the overhang is the landing the page already carries (the bar cannot run
            // further into the landing than the landing reaches), the anchorage length is the same ECP 4-2-5-1
            // length the top bar's extension is measured against. With no landing there is no overhang, and the
            // case is reported as not decided rather than decided by a default.
            bottomAnchorageMm = bottomAnchorageMm,
            bottomBarOneLeg = bottomLapCase ==
                com.civileg.app.domain.calculations.utils.StairBottomBarLap.ONE_LEG_ALTERNATING,
            bottomBarLapBasis = com.civileg.app.domain.calculations.utils.StairBottomBarLapRule.basis(
                bottomLapCase, bottomOverhangMm, bottomAnchorageMm,
                (currentResult.thickness - 2.0 * pdfCover).coerceAtLeast(0.0)
            ),
            reviewNotes = listOfNotNull(
                "REVIEW ONLY - NOT A FABRICATION DETAIL",
                supportBasisLine(currentResult),
                currentResult.documentaryBasisLabel,
                "Detailing layout after the design reference (practice, not a code requirement)",
                topBarLine(currentResult),
                landingBasisLine(currentResult), cutLengthLine(currentResult),
                "Overall height dimension = total rise + waist thickness",
                beamSupport?.let { beamStirrupHookLine(currentResult.code) },
                currentResult.barMaterialClassification
            ) + currentResult.qualificationNotes
            // StairResult has no warnings field: qualificationNotes stands in for one here, because a
            // qualification note says what this sheet's result does not cover, which is what a warning is.
            // Give stair a real warnings list later rather than reading this as the intended mapping.
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val currentResult = _result.value
        // Refuse here as well as in buildDxfDrawing: the guard at the export call is the one that survives a
        // change to the builder.
        if (currentResult != null && !com.civileg.app.utils.StairResultGate.isDesignUsable(currentResult)) {
            if (currentResult.calculationFailed) _error.value = CALCULATION_FAILED_REFUSAL
            pendingDrawingBitmap = null
            onComplete(null)
            return
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(currentResult),
            baseName = "Stair",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    /**
     * The record of a refusal: the one page an engineer can hand over when the app declines the case. Null for any
     * design-usable result - this path is not a way round the design export, and [StairResultGate] decides.
     */
    fun exportRefusalRecord(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val currentResult = _result.value
        val record = currentResult?.let { com.civileg.app.domain.calculations.stair.StairRefusalRecord.of(it) }
        if (record == null) {
            onComplete(null)
            return
        }
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                        ?: context.cacheDir
                    directory.mkdirs()
                    com.civileg.app.utils.exporters.StairRefusalRecordPdf.write(
                        record, java.io.File(directory, "Stair_Refusal_${System.currentTimeMillis()}.pdf")
                    )
                }
                onComplete(file)
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val currentResult = _result.value ?: return
        // Captured with the result, for the same reason the result is captured: this runs on a background thread and
        // the page stays live. Read inside the coroutine, these were the findings of whatever the page held when the
        // report was being written, not of the design the report is about.
        val currentWarnings = _validationReport.value?.warningsEn.orEmpty()
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(currentResult)) {
            if (currentResult.calculationFailed) _error.value = CALCULATION_FAILED_REFUSAL
            pendingDrawingBitmap = null
            onComplete(null)
            return
        }
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val exportedFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                    val fileName = "Stair_Report_${System.currentTimeMillis()}.pdf"
                    val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                        ?: context.cacheDir
                    directory.mkdirs()
                    val file = java.io.File(directory, fileName)

                    // Generate drawing for PDF
                    // Same geometry as CalculatorEngine.designStaircase: span is in metres, riser and tread in mm.
                    val geometry = StairFlightGeometry.from(currentResult.span, currentResult.riser, currentResult.tread)
                    val pdfCover = when(currentResult.code) {
                        DesignCode.ACI -> 38.0
                        DesignCode.SBC -> 40.0
                        else -> 25.0
                    }
                    // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                    val hasCapturedScreenDrawing = pendingDrawingBitmap != null
                    val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing(currentResult)) ?: pendingDrawingBitmap ?: try {
                        PdfDrawingGenerator.generateStairDrawing(
                            totalHeight = geometry.riseMm,
                            totalLength = geometry.runMm, // mm
                            stairWidth = currentResult.stairWidthMm,
                            riserHeight = currentResult.riser,
                            treadWidth = currentResult.tread,
                            slabThickness = currentResult.thickness,
                            mainDia = currentResult.reinforcement.diameter.toDouble(),
                            mainSpacing = currentResult.reinforcement.spacing,
                            distDia = currentResult.distributionReinforcement.diameter.toDouble(),
                            distSpacing = currentResult.distributionReinforcement.spacing,
                            cover = pdfCover
                        )
                    } catch (e: Exception) { e.printStackTrace(); null }
                    pendingDrawingBitmap = null  // consume after use

                    val codeName = currentResult.documentaryBasisLabel

                    val inputsMap = mapOf(
                        "Stair Type" to currentResult.type.displayNameEn,
                        "Span" to "${currentResult.span} m",
                        "Width" to "${currentResult.stairWidthMm} mm",
                        "Riser" to "${currentResult.riser} mm",
                        "Tread" to "${currentResult.tread} mm",
                        "Thickness" to "${currentResult.thickness} mm",
                        "f'cu" to "${currentResult.fcu} MPa",
                        "fy" to "${currentResult.fy} MPa",
                        "Bar material classification" to currentResult.barMaterialClassification,
                        "Factored Load wu" to "${String.format("%.2f", currentResult.wu)} kN/m²",
                        "Support condition" to supportBasisLine(currentResult),
                        "Landing length" to (currentResult.landingLengthMm?.let { "$it mm" } ?: "Not declared"),
                        "Landing width" to (currentResult.landingWidthMm?.let { "$it mm" } ?: "Not declared"),
                        "Landing thickness" to (currentResult.landingThicknessMm?.let { "$it mm" } ?: "Not declared"),
                        "Design Code" to codeName
                    )
                    // One schedule, one number: the rows the report prints are summed once here, and both
                    // the results row and the BOQ row read that sum.
                    val stairBbs = BbsGenerator.generateStairBbs("ST1", currentResult, currentResult.stairWidthMm,
                        stepBarDiaMm = stepBarDiaMm ?: 0.0, stepBarSpacingMm = stepBarSpacingMm ?: 0.0, cageDiaMm = cageDiaMm ?: 0.0,
                        cageSpacingMm = cageSpacingMm ?: 0.0, cageHeightMm = cageHeightMm ?: 0.0, cageLengthMm = cageLengthMm ?: 0.0)
                    val stairScheduledKg = stairBbs.sumOf { it.totalWeightKg }
                    // The screen prints the schedule total when it holds one and falls back to the net flight quantity
                    // (StairScreen.kt:750). The report printed the schedule sum alone, so an empty schedule reached the
                    // page as "Steel Weight 0.0 kg" under a note describing a schedule that was never issued - a zero a
                    // reader takes as final. The two quantities are not the same number, so the row prints whichever
                    // one it holds and names it, and prints no number at all when it holds neither.
                    val netSteelKg = currentResult.steelWeight
                    val steelWeightValue = when {
                        stairScheduledKg > 0.0 -> "%.1f kg".format(stairScheduledKg)
                        netSteelKg > 0.0 -> "%.1f kg".format(netSteelKg)
                        else -> "NOT ISSUED: no scheduled shapes and no net quantity for this flight"
                    }
                    val steelWeightBasis = when {
                        stairScheduledKg > 0.0 -> com.civileg.app.domain.calculations.base.StairSteelBasis.NOTE
                        netSteelKg > 0.0 -> com.civileg.app.domain.calculations.base.StairSteelBasis.NET_NOTE
                        else -> "no steel quantity was formed, so none is printed"
                    }
                    val resultsMap = mapOf(
                        "Analysis status" to when (currentResult.analysisStatus) {
                            StairAnalysisStatus.CASE_MODEL_IMPLEMENTED ->
                                "IMPLEMENTED: the declared case is the case analysed"
                            StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED ->
                                "FALLBACK: a conservative simply supported flight was analysed; the declared support was not used"
                            StairAnalysisStatus.UNSUPPORTED_CASE ->
                                "REFUSED: no analysis model for this case, so nothing is issued"
                        },
                        "Analysis model reason" to (currentResult.safetyChecks
                            .firstOrNull { it.name.contains("Case model support") && it.notAssessed }?.reason
                            ?: "The implemented model matches the declared case"),
                        "Code acceptance" to if (currentResult.codeAcceptanceComplete)
                            "COMPLETE: every check this page runs passed and nothing was left out"
                        else "INCOMPLETE: a check did not pass, or part of the design was not produced",
                        "Qualification notes" to currentResult.qualificationNotes.joinToString("; "),
                        // The designed string and the numbers behind it: the same bar the check row assesses,
                        // with the provided and required areas it assesses it against.
                        "Top steel at supports" to (currentResult.flightTopRebar.ifBlank { "Not designed by this code" } +
                            (currentResult.safetyChecks.firstOrNull { it.name.contains("Support top steel") }?.let {
                                " (provided ${String.format("%.0f", it.value)} / required ${String.format("%.0f", it.limit)} mm²/m)"
                            } ?: "")),
                        "Landing steel" to currentResult.landingRebar.ifBlank {
                            "Not designed: no landing slab on this flight, or its length, width and thickness were not all entered"
                        },
                        "Moment Mu" to "${String.format("%.2f", currentResult.mu)} kN.m",
                        "Main Reinforcement" to currentResult.reinforcement.barString,
                        "Distribution" to currentResult.distributionReinforcement.barString,
                        "Concrete Volume" to "${String.format("%.3f", currentResult.concreteVolume)} m³",
                        "Steel Weight" to steelWeightValue,
                        "Steel weight basis" to steelWeightBasis,
                        "Quantity qualification" to "Excludes lap splices, stock-length splices, and anchorage beyond the lengths the scheduled shapes carry",
                        "Flexure check ratio (${currentResult.flexureRatioBasis.ifEmpty { "n/a" }}; one check, not an overall utilization)" to (currentResult.flexureRatio?.let { "${String.format("%.0f", it * 100)}%" } ?: "Unavailable (no assessed flexure row)")
                    )
                    val safetyChecks = currentResult.safetyChecks.map { chk ->
                        GenericSafetyCheck(
                            name = chk.name, calculated = chk.value,
                            limit = chk.limit, unit = chk.unit, passed = chk.isSafe, notAssessed = chk.notAssessed,
                            reason = chk.reason,
                            direction = chk.direction
                        )
                    }

                    // Professional English PDF Report — English only, no Arabic encoding issues
                    val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                        titleAr = "تقرير تصميم سلم - ${currentResult.type.displayNameEn}",
                        // The report's findings, in English, in the section the screen's card mirrors.
                        inputWarnings = currentWarnings,
                        titleEn = "Stair Design Report — ${currentResult.type.displayNameEn}",
                        subtitle = "Code: $codeName  •  Span=${currentResult.span}m",
                        designType = "Stair (${currentResult.type.displayNameEn})",
                        inputs = inputsMap,
                        results = resultsMap,
                        safetyChecks = safetyChecks,
                        isSafe = currentResult.isSafe && currentResult.codeAcceptanceComplete,
                        incompleteReview = !currentResult.codeAcceptanceComplete,
                        includeDiagnosticDrawing = hasCapturedScreenDrawing,
                        calculationSteps = currentResult.calculationSteps,
                        // The stair engine writes its own steps with this run's numbers. There is no
                        // canned stair derivation to fall back to: a run that wrote none prints none.
                        defaultCalculationSteps = false,
                        bbsEntries = stairBbs,
                        boqRows = BoqEstimator.stairRows(
                            currentResult, currentResult.stairWidthMm / 1000.0, "ST1",
                            scheduleSteelKg = stairBbs.sumOf { it.totalWeightKg }
                        ),
                        drawingBitmap = drawingBitmap,
                        // The page draws a sheet, and the report was handed a screen capture in its place: the same buildDxfDrawing()
                        // the DXF control exports is what belongs on the paper. Passing it here is the whole change - the sheet was
                        // already produced one button away and the report never asked for it.
                        drawing = buildDxfDrawing(),
                        outputPath = file.absolutePath
                    ).pdfFile
                    generated
                }
                exportedFile?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                onComplete(exportedFile)
            } catch (e: Exception) {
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

data class StairInputData(
    val rise: Double,
    val run: Double,
    val width: Double,
    val load: Double,
    val fcu: Double,
    val fy: Double
)
