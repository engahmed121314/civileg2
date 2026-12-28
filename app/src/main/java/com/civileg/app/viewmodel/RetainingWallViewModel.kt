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

    /**
     * The basis for the cover the design ran on, per code. One spelling for the drawing's notes and the report's
     * inputs block: the two surfaces describe the same number, so they must not describe it two ways.
     */
    private fun coverBasis(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
        com.civileg.app.domain.entities.DesignCode.ECP -> "EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED"
        com.civileg.app.domain.entities.DesignCode.SBC -> "EARTH CONTACT: SBC 304 TABLE 20.6.1.3.1 (ACI 318 NUMBERING)"
        else -> "CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1"
    }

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

    // Captured with the design they belong to and read by the export: a sheet that prints a trench the design never
    // saw is the same defect as a sheet that prints a load it never used.
    private var solvedExcavationDepthM: Double = 0.0
    private var solvedBackfillWidthM: Double = 1.0

    var excavationDepthM: Double = 0.0
    var backfillWidthM: Double = 1.0
    /** The water table depth the page entered, from the top of the wall. Null = the page has not been told. */
    var waterTableDepthM: Double? = null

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

        viewModelScope.launch {
            _isLoading.value = true
            this@RetainingWallViewModel.wallLengthM = wallLengthM
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("height", height)
                InputGuard.positive("soilDensity", soilDensity)
                InputGuard.positive("frictionAngle", frictionAngle)
                InputGuard.nonNegative("surcharge", surcharge)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("preferredDiameter", preferredDiameter)
                InputGuard.positive("wallLength", wallLengthM)
                val res = withContext(Dispatchers.Default) { calculatorEngine.designRetainingWall(
                    height = height,
                    soilDensity = soilDensity,
                    frictionAngle = frictionAngle,
                    surcharge = surcharge,
                    fcu = fcu,
                    fy = fy,
                    preferredDiameter = preferredDiameter,
                    code = code,
                    waterTableDepth = waterTableDepthM
                ) }
                
                // Validate Retaining Wall
                val report = CalculationValidator.validateRetainingWall(res)
                _validationReport.value = report
                
                _result.value = res
                solvedExcavationDepthM = excavationDepthM
                solvedBackfillWidthM = backfillWidthM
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

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same wall's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedWallId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedWallId = 0L }
        return savedDesignId to savedWallId
    }

    fun saveRetainingWall(projectId: Long, name: String, result: CalculatorEngine.RetainingWallResult) {
        viewModelScope.launch {
            // Save the whole-wall schedule steel with the design so the BOQ page quotes the same designed
            // figure the screen, PDF and BOQ card show; no schedule -> 0 -> the BOQ falls back.
            val scheduleSteelKg = runCatching {
                BbsGenerator.generateRetainingWallBbs("RW1", result, wallLengthM).sumOf { it.totalWeightKg }
            }.getOrDefault(0.0)
            val (designId, wallId) = rowsFor(projectId)
            val rows = repository.saveRetainingWallDesign(
                projectId, name, result, wallLengthM, scheduleSteelKg, id = designId, detailId = wallId
            )
            savedDesignId = rows.designId
            savedWallId = rows.detailId
        }
    }

    /** Save this wall as a new record instead of replacing the one this page wrote last. */
    fun saveRetainingWallAsNew(projectId: Long, name: String, result: CalculatorEngine.RetainingWallResult) {
        savedDesignId = 0L
        savedWallId = 0L
        saveRetainingWall(projectId, name, result)
    }

    /** Standalone DXF sheet for the current retaining wall design (null when no result). */
    fun buildDxfDrawing(view: com.civileg.app.utils.ElementDxfDrawings.SheetView = com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL): com.civileg.app.utils.DxfDrawable? {
        val currentResult = _result.value ?: return null
        // Results without the engine's own base geometry cannot be drawn truthfully: no sheet, the screen keeps its fallback.
        if (currentResult.baseThicknessMm <= 0.0 || currentResult.coverMm <= 0.0) return null
        fun perM(b: com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar?) =
            b?.takeIf { it.numBars > 0 }?.let { com.civileg.app.utils.ElementDxfDrawings.BarsPerM(it.diameter.toDouble(), it.numBars) }
        // The sheet prints the wall's own bar schedule: the same rows the report prints and the BOQ totals (this is the
        // call saveRetainingWall makes for the saved steel), so the drawing and the report cannot carry two quantities
        // for one wall. If the schedule cannot be built the sheet says so rather than printing a per-metre take-off.
        val wallSchedule = runCatching {
            com.civileg.app.domain.calculations.utils.BbsGenerator.generateRetainingWallBbs("RW1", currentResult, wallLengthM)
        }.getOrDefault(emptyList()).let { com.civileg.app.utils.ElementDxfDrawings.scheduledBars(it) }
        return com.civileg.app.utils.ElementDxfDrawings.retainingWallSection(
            // The sheet's title says what the design is before a detailer reads a bar: the same verdict string the card
            // and the report print, from the result, so the three cannot disagree about one wall.
            title = "RETAINING WALL" + (if (currentResult.failVerdict != null) " - NOT FOR CONSTRUCTION" else ""),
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
            innerStemBars = perM(currentResult.stemInnerMesh),
            view = view,
            ka = currentResult.ka,
            paKnPerM = currentResult.pa,
            // The parts of the thrust the factors used, printed so they visibly add to PA. The diagram takes the depth
            // the design ran with, carried on the result: it used to be handed 0.0, which the drawing reads as "no
            // water", so a wall designed with water above its base drew a dry sheet and printed WATER as nothing.
            paSoilKnPerM = currentResult.paSoilKnPerM,
            paSurchargeKnPerM = currentResult.paSurchargeKnPerM,
            paWaterKnPerM = currentResult.paWaterKnPerM,
            waterTableDepthM = currentResult.waterTableDepthM,
            surchargeKpa = currentResult.surchargeKpa,
            soilDensityKnM3 = currentResult.soilDensity,
            // The angle the design ran with, carried on the result. It used to be recovered from ka, which is a
            // rounded-reading of the same number and says nothing when ka is 0.
            frictionAngleDeg = currentResult.frictionAngleDeg,
            maxBearingKpa = currentResult.maxBearingPressure,
            minBearingKpa = currentResult.minBearingPressure,
            codeRefs = listOf("COVER ${"%.0f".format(currentResult.coverMm)} mm ${coverBasis(currentResult.code)}.") + listOf(
                // The verdict rides on the note that already names the limits it failed against, so a failing sheet
                // gains no extra line and a passing sheet is untouched.
                "FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES." +
                    (currentResult.failVerdict?.let { " $it" } ?: "")
            ),
            wallSchedule = wallSchedule,
            wallLengthMm = wallLengthM * 1000.0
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

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val currentResult = _result.value ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val exportedFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                    val fileName = "RetainingWall_Report_${System.currentTimeMillis()}.pdf"
                    val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                        ?: context.cacheDir
                    directory.mkdirs()
                    val file = java.io.File(directory, fileName)

                    // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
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
                            // The design's own distribution mesh. These were a ratio of the main bar - 0.7 x its
                            // diameter at 1.5 x its spacing - which is a cage nobody designed: on the page's own
                            // geometry the design asks for 5 dia 16 where 0.7 x 20 at 1.5 x 200 gives dia 14 at 300.
                            distRebarDia = (currentResult.stemDistribution?.diameter ?: 0).toDouble(),
                            distRebarSpacing = currentResult.stemDistribution?.spacing ?: 0.0,
                            baseRebarDia = currentResult.baseReinforcement.diameter.toDouble(),
                            baseRebarSpacing = currentResult.baseReinforcement.spacing.toDouble(),
                            // Millimetres, which is what this function takes - its own default is 50.0 and it scales
                            // by the mm-to-px factor. It was passed 0.05, so the bars were drawn a twentieth of a
                            // millimetre off the face, on every code.
                            cover = currentResult.coverMm,
                            // Radians, which is what this function takes: it calls tan(backfillAngle) for the slope
                            // and prints (backfillAngle * 180 / PI) as the soil angle. The result carries degrees, so
                            // the 30.0 that was passed here was 30 radians - a slope of tan(30) and a sheet reading
                            // "Soil: phi = 1719 degrees".
                            backfillAngle = Math.toRadians(currentResult.backfillAngle),
                            // No key: no design produced one, and this parameter is in millimetres too - the 0.15
                            // that was passed here drew a key a seventh of a millimetre deep.
                            fsOverturning = currentResult.factorOfSafetyOverturning,
                            fsSliding = currentResult.factorOfSafetySliding,
                            maxBearingPressure = currentResult.maxBearingPressure
                        )
                    } catch (e: Exception) { null }
                    pendingDrawingBitmap = null  // consume after use

                    val codeName = when(currentResult.code) {
                        DesignCode.ACI -> "ACI 318"
                        DesignCode.SBC -> "SBC 304"
                        else -> "ECP 203"
                    }
                    // The block the report prints as what the design was computed from. It is built in one place so
                    // that the two inputs which decide the load - the surcharge and the water table - cannot be left
                    // out of it again; the previous inline map listed neither.
                    val inputsMap = com.civileg.app.domain.calculations.base.RetainingWallReportInputs.rows(
                        heightM = currentResult.height,
                        stemThicknessMm = currentResult.stemThickness,
                        baseWidthMm = currentResult.baseWidth,
                        backfillAngleDeg = currentResult.backfillAngle,
                        wallLengthM = wallLengthM,
                        soilDensity = currentResult.soilDensity,
                        frictionAngleDeg = currentResult.frictionAngleDeg,
                        baseFrictionCoeff = currentResult.baseFrictionCoeff,
                        soilBearingCapacityKpa = currentResult.soilBearingCapacityKpa,
                        fcuMpa = currentResult.fcu,
                        fyMpa = currentResult.fy,
                        surchargeKpa = currentResult.surchargeKpa,
                        waterTableDepthM = currentResult.waterTableDepthM,
                        excavationDepthM = solvedExcavationDepthM,
                        trenchWidthM = solvedBackfillWidthM,
                        designCodeName = codeName,
                        coverMm = currentResult.coverMm,
                        coverBasis = coverBasis(currentResult.code),
                        derivedGeometry = currentResult.derivedGeometry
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
                        "Concrete Volume (per m run)" to "${String.format("%.3f", currentResult.concreteVolume)} m³/m",
                        "Concrete Volume (whole $wallLengthM m wall)" to "${String.format("%.3f", currentResult.concreteVolume * wallLengthM)} m³",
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
                    val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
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
                        // The seven dimensions the app chose, each with the sentence that says so. The report prints
                        // them under the results, from the same object the screen reads.
                        designNotes = currentResult.derivedGeometry?.notesEn.orEmpty(),
                        bbsEntries = bbsEntries,
                        boqRows = BoqEstimator.retainingWallRows(
                            currentResult, wallLengthM, "RW1",
                            excavationDepthM, backfillWidthM,
                            waterproofingAreaM2 = currentResult.height * wallLengthM,
                            scheduleSteelKg = scheduleSteelKg
                        ),
                        drawingBitmap = drawingBitmap,
                        outputPath = file.absolutePath
                    )
                    // A report that threw says why here, in the same channel the page already uses for a calculation
                    // error. The half-written file is gone by the time this returns, so without this line the user
                    // gets no report and no reason: the tap looks like it did nothing.
                    bundle.failure?.let { reason ->
                        _error.postValue("PDF export failed: $reason")
                        _errorMessage.postValue(LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", reason))
                    }
                    bundle.pdfFile
                }
                exportedFile?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                onComplete(exportedFile)
            } catch (e: Throwable) {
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
