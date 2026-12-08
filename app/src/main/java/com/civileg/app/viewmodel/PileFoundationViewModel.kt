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
import com.civileg.app.shared.state.InputSnapshot
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * One pile-foundation run as the page can name it: the engine inputs plus the design code that picked the engine.
 * The code is not a field of PileInput, so a snapshot of the inputs alone would let a run outlive a change of code;
 * equality on this object covers both, and covers every field of PileInput because the compiler writes equals.
 */
data class PileRunInputs(
    val input: PileInput,
    val code: DesignCode
)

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

    /**
     * The inputs the shown result was computed from, stored in the same update that stores the result. The page
     * compares it with the inputs the form holds now, so a result can never outlive the inputs it belongs to.
     */
    private val _snapshot = MutableLiveData<InputSnapshot<PileRunInputs>?>()
    val snapshot: LiveData<InputSnapshot<PileRunInputs>?> = _snapshot

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    @Volatile
    var pendingDrawingBitmap: android.graphics.Bitmap? = null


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

                val res = designEngine.designPile(input)
                // The snapshot goes in first, so a reader that sees the new result already sees the inputs behind it.
                _snapshot.value = InputSnapshot.of(PileRunInputs(input = input, code = code))
                _result.value = res
                _error.value = null
            } catch (e: IllegalArgumentException) {
                _snapshot.value = null
                _error.value = "مدخلات غير صالحة: ${e.message}"
                _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            } catch (e: ArithmeticException) {
                _snapshot.value = null
                _error.value = "خطأ حسابي: ${e.message}"
                _errorMessage.value = "Arithmetic error / خطأ حسابي: ${e.message}"
            } catch (e: Exception) {
                android.util.Log.e("PileFoundationVM", "designPile crash", e)
                _snapshot.value = null
                _error.value = "Error: ${e.message}"
                _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            coverMm = 75.0,
            mainBarDiaMm = reinf.longitudinalDiameter.toDouble(),
            mainBarCount = reinf.longitudinalBars,
            tieDiaMm = reinf.tiesDiameter.toDouble(),
            tieSpacingMm = reinf.tiesSpacing.toDouble(),
            // The sheet carries the engine's warnings: what changes how a reader uses this drawing (an
            // assumption, a refusal, a not-assessed state). The code notes are the derivation trail and
            // belong in the report, not on the drawing. Until now the sheet printed neither.
            warnings = res.warnings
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
                    "Excavation Depth" to "$excavationDepthM m",
                    "Working Space" to "$workingSpaceM m",
                    "Blinding Thickness" to "$blindingThicknessM m"
                )

                val capacity = res.capacityResult
                val group = res.groupResult
                val settlement = res.settlementResult
                val cap = res.capResult
                val reinf = res.pileReinforcement

                val resultsMap = mapOf(
                    "Ultimate Capacity" to "${"%.1f".format(capacity.ultimateCapacity)} kN",
                    "Allowable Capacity" to "${"%.1f".format(capacity.allowableCapacity)} kN",
                    "Shaft Resistance" to "${"%.1f".format(capacity.shaftResistance)} kN",
                    "End Bearing" to "${"%.1f".format(capacity.endBearingResistance)} kN",
                    "Group Efficiency" to "${"%.2f".format(group.efficiencyFactor)}",
                    "Group Capacity" to "${"%.1f".format(group.groupCapacity)} kN",
                    "Settlement" to "${"%.2f".format(settlement.totalSettlement)} mm",
                    "Lateral Capacity (per pile)" to "${"%.1f".format(res.lateralCapacity)} kN",
                    "Cap Size" to "${cap.capWidth.toInt()}×${cap.capLength.toInt()}×${cap.capThickness.toInt()} mm",
                    "Cap Concrete" to "${"%.2f".format(cap.concreteVolume)} m³",
                    "Cap Steel (${com.civileg.app.domain.calculations.base.PileSteelBasis.CAP_NOTE})" to "${"%.1f".format(cap.steelWeight)} kg",
                    "Pile Rebar" to reinf.barString,
                    "Warnings" to (if (res.warnings.isEmpty()) "none" else res.warnings.joinToString("; "))
                )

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
                safetyChecks.add(
                    GenericSafetyCheck(
                        name = "Pile longitudinal steel",
                        passed = res.pileReinforcement.isSafe,
                        calculated = 0.0,
                        limit = 0.0,
                        unit = ""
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
                    _errorMessage.value = "PDF export failed / فشل تصدير PDF: ${e.message ?: ""}"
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
        _snapshot.value = null
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _result.value ?: return
        viewModelScope.launch {
            repository.savePileFoundationDesign(projectId, name, res)
        }
    }
}
