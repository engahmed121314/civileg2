package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.PileFoundationDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class PileFoundationViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _result = MutableLiveData<PileDesignResult?>()
    val result: LiveData<PileDesignResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _bbsEntries = MutableStateFlow<List<com.civileg.app.domain.calculations.utils.BbsEntry>>(emptyList())
    val bbsEntries: StateFlow<List<com.civileg.app.domain.calculations.utils.BbsEntry>> = _bbsEntries

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _boqRows = MutableStateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>>(emptyList())
    val boqRows: StateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>> = _boqRows
    val errorMessage: LiveData<String?> = _errorMessage

    @Volatile
    var pendingDrawingBitmap: android.graphics.Bitmap? = null


    // The three BOQ quantities, captured with the design they belong to and read by the export: a sheet that prints
    // an excavation depth the design never saw is the same defect as a sheet that prints a load it never used.
    private var solvedExcavationDepthM: Double = 0.0
    private var solvedWorkingSpaceM: Double = 0.5
    private var solvedBlindingThicknessM: Double = 0.0

    var excavationDepthM: Double = 0.0
    var workingSpaceM: Double = 0.5
    var blindingThicknessM: Double = 0.0

    /**
     * Run the full pile foundation design.
     */
    fun designPileFoundation(
        pileType: PileType,
        pileDiameter: Double,
        pileLength: Double,
        numberOfPiles: Int,
        spacing: Double,
        axialLoad: Double,
        lateralLoad: Double,
        momentLoad: Double,
        fcu: Double,
        fy: Double,
        fyp: Double,
        soilType: SoilType,
        cu: Double,
        phi: Double,
        gammaSoil: Double,
        waterTableDepth: Double,
        embedmentDepth: Double,
        safetyFactor: Double,
        pileGroupPattern: String,
        eccentricityX: Double,
        eccentricityY: Double,
        scourDepth: Double,
        capConcreteCover: Double,
        columnWidth: Double,
        columnLength: Double,
        code: DesignCode = DesignCode.ECP,
        loadCase: com.civileg.app.domain.PileLoadCase = com.civileg.app.domain.PileLoadCase.NORMAL,
        soilModulusEsMpa: Double = 0.0,
        allowableSettlementMm: Double = 0.0,
        settlingLayerDepth: Double? = null
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                // Rule 1.4: loud failures — validate before any maths (ADR-010)
                InputGuard.positive("pileDiameter", pileDiameter)
                InputGuard.positive("pileLength", pileLength)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("safetyFactor", safetyFactor)
                InputGuard.positive("numberOfPiles", numberOfPiles)
                InputGuard.nonNegative("axialLoad", axialLoad)
                InputGuard.nonNegative("lateralLoad", lateralLoad)
                InputGuard.nonNegative("momentLoad", momentLoad)
                InputGuard.positive("spacing", spacing)
                InputGuard.inRange("phi", phi, 0.0, 45.0)
                InputGuard.positive("gammaSoil", gammaSoil)

                // Per-code engine dispatch (ADR-002: Factory only)
                val designEngine: PileFoundationDesign =
                    CalculationFactory.getPileFoundationDesign(code)
                val input = PileInput(
                    pileType = pileType,
                    pileDiameter = pileDiameter,
                    pileLength = pileLength,
                    numberOfPiles = numberOfPiles,
                    spacing = spacing,
                    axialLoad = axialLoad,
                    lateralLoad = lateralLoad,
                    momentLoad = momentLoad,
                    fcu = fcu,
                    fy = fy,
                    fyp = fyp,
                    soilType = soilType,
                    cu = cu,
                    phi = phi,
                    gammaSoil = gammaSoil,
                    waterTableDepth = waterTableDepth,
                    embedmentDepth = embedmentDepth,
                    safetyFactor = safetyFactor,
                    pileGroupPattern = pileGroupPattern,
                    eccentricityX = eccentricityX,
                    eccentricityY = eccentricityY,
                    scourDepth = scourDepth,
                    capConcreteCover = capConcreteCover,
                    columnWidth = columnWidth,
                    columnLength = columnLength,
                    loadCase = loadCase,
                    soilModulusEsMpa = soilModulusEsMpa,
                    allowableSettlementMm = allowableSettlementMm,
                    settlingLayerDepth = settlingLayerDepth
                )

                val res = withContext(Dispatchers.Default) { designEngine.designPile(input) }
                _result.value = res
                solvedExcavationDepthM = excavationDepthM
                solvedWorkingSpaceM = workingSpaceM
                solvedBlindingThicknessM = blindingThicknessM
                _bbsEntries.value = withContext(Dispatchers.Default) { runCatching { com.civileg.app.domain.calculations.utils.BbsGenerator.generatePileBbs("PG1", res) }.getOrDefault(emptyList()) }
                _boqRows.value = withContext(Dispatchers.Default) { runCatching { com.civileg.app.domain.calculations.utils.BoqEstimator.pileRows(res, "PG1", excavationDepthM, workingSpaceM, blindingThicknessM) }.getOrDefault(emptyList()) }
                _error.value = null
            } catch (e: IllegalArgumentException) {
                _bbsEntries.value = emptyList()
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                _error.value = "مدخلات غير صالحة: ${e.message}"
                _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            } catch (e: ArithmeticException) {
                _bbsEntries.value = emptyList()
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                _error.value = "خطأ حسابي: ${e.message}"
                _errorMessage.value = LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message)
            } catch (e: Exception) {
                _bbsEntries.value = emptyList()
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                android.util.Log.e("PileFoundationVM", "designPile crash", e)
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * Export the current result to PDF.
     */
    /** Standalone DXF sheet for the current pile design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val reinf = res.pileReinforcement
        val cap = res.capResult
        val group = res.groupResult
        // The export shows the cap plan over the pile elevation, the same content as the screen.
        // The cover the cap was designed on. A literal 75 used to sit on this line, so a cap designed at 50 or 60 was
        // drawn at 75 on the sheet a fabricator bends from.
        val capCover = pileCapSheetCover(res.capCoverMm)
        return com.civileg.app.utils.ElementDxfDrawings.pileCapSheet(
            title = "PILE ${res.pileType}",
            capWidthMm = cap.capWidth,
            capLengthMm = cap.capLength,
            capThicknessMm = cap.capThickness,
            pileDiameterMm = res.pileDiameterMm,
            pattern = group.pattern,
            numberOfPiles = res.numberOfPiles,
            pileSpacingMm = group.spacing,
            columnWidthMm = res.columnWidth,
            columnLengthMm = res.columnLength,
            capBars = cap.flexuralReinforcement.bars,
            capBarDiaMm = cap.flexuralReinforcement.diameter.toDouble(),
            capBarSpacingMm = cap.flexuralReinforcement.spacing.toDouble(),
            pileLengthMm = res.pileLengthM * 1000.0,
            coverMm = capCover.coverMm,
            mainBarDiaMm = reinf.longitudinalDiameter.toDouble(),
            mainBarCount = reinf.longitudinalBars,
            tieDiaMm = reinf.tiesDiameter.toDouble(),
            tieSpacingMm = reinf.tiesSpacing.toDouble(),
            // The sheet carries the engine's warnings: what changes how a reader uses this drawing (an
            // assumption, a refusal, a not-assessed state). The code notes are the derivation trail and
            // belong in the report, not on the drawing. Until now the sheet printed neither.
            //
            // exportWarnings, not the raw list: the pile engine's warnings are English today, but that is a property
            // of its strings and not of this call site, and the sheet is English-only. A localized line added to that
            // engine later must not be able to reach this drawing.
            // A record that carries no cover says so on the sheet, rather than letting the app's value read as the design's.
            notes = listOfNotNull(capCover.note),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, null)
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Pile",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { _isExporting.value = true }
            try {
                val fileName = "Pile_Foundation_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Pile Type" to res.pileType,
                    "Pile Diameter" to "${res.pileDiameterMm.toInt()} mm",
                    "Pile Length" to "${res.pileLengthM} m",
                    "Number of Piles" to "${res.numberOfPiles}",
                    "Soil Type" to res.soilType,
                    "fcu" to "${res.fcu} MPa",
                    "fy" to "${res.fy} MPa",
                    "Excavation Depth" to "$solvedExcavationDepthM m",
                    "Working Space" to "$solvedWorkingSpaceM m",
                    "Blinding Thickness" to "$solvedBlindingThicknessM m"
                )

                val capacity = res.capacityResult
                val group = res.groupResult
                val settlement = res.settlementResult
                val cap = res.capResult
                val reinf = res.pileReinforcement

                val resultsMap = pileResultsMap(res)

                val safetyChecks = pileSafetyChecks(res)

                val composeBitmap = pendingDrawingBitmap
                pendingDrawingBitmap = null
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: composeBitmap ?: try {
                    PdfDrawingGenerator.generatePileDrawing(
                        pileDiameter = res.pileDiameterMm,
                        pileLength = res.pileLengthM,
                        numberOfPiles = res.numberOfPiles,
                        pileSpacing = group.spacing,
                        pattern = group.pattern,
                        capWidth = cap.capWidth,
                        capLength = cap.capLength,
                        capThickness = cap.capThickness,
                        columnWidth = res.columnWidth,
                        columnLength = res.columnLength,
                        longitBars = reinf.longitudinalBars,
                        longitDia = reinf.longitudinalDiameter,
                        tiesDia = reinf.tiesDiameter,
                        tiesSpacing = reinf.tiesSpacing,
                        capRebarDia = cap.flexuralReinforcement.diameter,
                        capRebarCount = cap.flexuralReinforcement.bars,
                        soilType = res.soilType
                    )
                } catch (e: Exception) { e.printStackTrace(); null }

                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم خوازيق",
                    titleEn = "Pile Foundation Design Report",
                    subtitle = "${res.pileType} | Ø${res.pileDiameterMm.toInt()}×${res.pileLengthM}m | ${res.numberOfPiles} piles",
                    designType = "Pile Foundation",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    incompleteReview = false,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generatePileBbs("PG1", res)
                    }.getOrDefault(emptyList()),
                    boqRows = com.civileg.app.domain.calculations.utils.BoqEstimator.pileRows(res, "PG1", excavationDepthM, workingSpaceM, blindingThicknessM),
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
                    _error.value = "PDF export failed: ${e.message ?: ""}"
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message ?: "")
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    /**
     * Clear the current result.
     */
    fun clearResult() {
        _result.value = null
        _error.value = null
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _result.value ?: return
        viewModelScope.launch {
            repository.savePileFoundationDesign(projectId, name, res)
        }
    }
}

/**
 * The demand/capacity rows of a pile design, in the order the page and the report have always drawn them: axial, lateral when
 * a lateral capacity exists, pile steel, the cap rows when the cap model applies, and settlement when it was computed.
 *
 * Pure: everything it reads comes off [res], so the list can be built without a ViewModel, a Context or a database, and a test
 * can hand it a hand-built result. exportToPdf calls it and hands the same list to the reporter, unchanged in content and in
 * order; this is a move out of that function, not a rewrite of what it says.
 */
internal fun pileSafetyChecks(res: PileDesignResult): List<GenericSafetyCheck> {
    val cap = res.capResult
    val settlement = res.settlementResult
    // PILE-CHK-1: engine warnings (spacing, diameter, dragload) are notes, not failed checks with 0/0 values.
    // The rows below are the real demand/capacity checks the engine uses for its verdict.
    val safetyChecks = mutableListOf<GenericSafetyCheck>()
    val loadPerPileKn = res.axialLoad / res.numberOfPiles
    val axialDemandKn = loadPerPileKn + res.negativeSkinFriction
    // PILE-02: same allowable the verdict uses: group capacity (block failure included) per pile.
    val axialCapKn = res.groupResult.groupCapacity / res.numberOfPiles
    safetyChecks.add(
        GenericSafetyCheck(
            name = "Axial capacity per pile (load + dragload)",
            passed = axialDemandKn <= axialCapKn,
            calculated = axialDemandKn,
            limit = axialCapKn,
            unit = "kN"
        )
    )
    // PILE-C2 (pile-02 form): no lateral row for a rock socket (capacity 0, not computed).
    if (res.lateralCapacity > 0.0) {
        val lateralDemandPerPileKn = res.lateralLoad / res.numberOfPiles
        safetyChecks.add(
            GenericSafetyCheck(
                name = "Lateral load per pile",
                passed = lateralDemandPerPileKn <= res.lateralCapacity,
                calculated = lateralDemandPerPileKn,
                limit = res.lateralCapacity,
                unit = "kN"
            )
        )
    }
    // The row is the design's own verdict on the arrangement, not a demand against a capacity: it measured nothing,
    // so it prints no numbers. NaN is the renderer's "no measurement" and prints as --- in both cells, where 0.00 /
    // 0.00 beside PASS read as a comparison that was made and passed with nothing on either side.
    //
    // And it carries no verdict. A row with two dashes and a PASS is a pass formed from nothing: the reader cannot
    // see what passed or by how much, and the engine's own steel rule is three conditions (area provided >= the
    // minimum, the final area <= the maximum, the ratio <= 4%), so no single comparison in this row could carry it.
    // informational prints INFO, keeps the row out of the PASS/FAIL tally and out of the banner's failed-row list;
    // the design's verdict on the section stays where it belongs, in the banner above the table.
    safetyChecks.add(
        GenericSafetyCheck(
            name = "Pile longitudinal steel",
            passed = res.pileReinforcement.isSafe,
            calculated = Double.NaN,
            limit = Double.NaN,
            unit = "",
            informational = true,
            reason = if (res.pileReinforcement.isSafe)
                "The arrangement is in the schedule; this row carries the design's verdict on it and no demand-to-capacity ratio."
            else
                "The arrangement did not satisfy the design's own limits; the rebar row carries what it chose."
        )
    )
    // PILE-C2 (pile-02 form): the app's own rule, with no code cite - at or below 3D spacing
    // this page treats the cap as a stocky element and its shear rows are left out (the plain
    // strut-and-tie note rides in the warnings).
    val capModelNA = res.groupResult.spacing <= 3.0 * res.pileDiameterMm
    if (!capModelNA) {
        safetyChecks.add(
            GenericSafetyCheck(
                name = "Punching Shear",
                passed = cap.punchingShearOk,
                calculated = cap.punchingShearStress,
                limit = cap.punchingShearCapacity,
                unit = "MPa"
            )
        )
        safetyChecks.add(
            GenericSafetyCheck(
                name = "Beam Shear",
                passed = cap.beamShearOk,
                calculated = cap.beamShearStress,
                limit = cap.beamShearCapacity,
                unit = "MPa"
            )
        )
        // PILE-CHK-3: the pile punching row belongs in the check list, so a NOT SAFE verdict has a row accounting
        // for it here and in the report's check table, not only in the cap row above. Drawn only when the check
        // ran: no pile in compression leaves capacity 0 and no row to explain.
        if (cap.pilePunchingCapacity > 0.0) {
            safetyChecks.add(
                GenericSafetyCheck(
                    name = "Pile Punching Shear",
                    passed = cap.pilePunchingOk,
                    calculated = cap.pilePunchingStress,
                    limit = cap.pilePunchingCapacity,
                    unit = "MPa"
                )
            )
        }
    }
    // PILE-02: a settlement row appears only when the inputs it needs were entered;
    // the missing-input prompt rides in the warnings.
    if (settlement.computed) {
        safetyChecks.add(
            GenericSafetyCheck(
                name = "Settlement",
                passed = settlement.isOk,
                calculated = settlement.totalSettlement,
                limit = settlement.allowableSettlement,
                unit = "mm"
            )
        )
    }
    return safetyChecks
}

/**
 * The summary rows the pile report prints above its check table.
 *
 * Pulled out of the export path so the rows that carry a number can be tested without a viewmodel: a row printing
 * 0.00 for a check that never ran is exactly the kind of thing that regresses silently, and it did - the sheet printed
 * "Settlement 0.00 mm" two lines above a warning saying settlement had not been run because Es was not entered.
 */
/** The settlement row: a number when the check ran, and the engine's own sentence when it did not. */
internal fun settlementRowText(settlement: com.civileg.app.domain.calculations.base.PileSettlementResult): String =
    if (settlement.computed) "${"%.2f".format(settlement.totalSettlement)} mm"
    else (com.civileg.app.domain.calculations.base.pileSettlementNotRunLine(settlement) ?: "not run")

internal fun pileResultsMap(res: PileDesignResult): Map<String, String> {
    val capacity = res.capacityResult
    val group = res.groupResult
    val settlement = res.settlementResult
    val cap = res.capResult
    val reinf = res.pileReinforcement
    return mapOf(
        "Ultimate Capacity" to "${"%.1f".format(capacity.ultimateCapacity)} kN",
        "Allowable Capacity" to "${"%.1f".format(capacity.allowableCapacity)} kN",
        "Shaft Resistance" to "${"%.1f".format(capacity.shaftResistance)} kN",
        "End Bearing" to "${"%.1f".format(capacity.endBearingResistance)} kN",
        "Group Efficiency" to "${"%.2f".format(group.efficiencyFactor)}",
        "Group Capacity" to "${"%.1f".format(group.groupCapacity)} kN",
        // A settlement that did not run has no number. The row carries the engine's own sentence for why instead,
        // so the sheet cannot print a measured-looking 0.00 mm above the warning that says it was not measured.
        "Settlement" to settlementRowText(settlement),
        "Lateral Capacity (per pile)" to "${"%.1f".format(res.lateralCapacity)} kN",
        "Cap Size" to "${cap.capWidth.toInt()}×${cap.capLength.toInt()}×${cap.capThickness.toInt()} mm",
        "Cap Concrete" to "${"%.2f".format(cap.concreteVolume)} m³",
        "Cap Steel (${com.civileg.app.domain.calculations.base.PileSteelBasis.CAP_NOTE})" to "${"%.1f".format(cap.steelWeight)} kg",
        "Pile Rebar" to reinf.barString,
        "Warnings" to (if (res.warnings.isEmpty()) "none" else res.warnings.joinToString("; "))
    )
}
