package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import com.civileg.app.shared.state.InputSnapshot
import com.civileg.app.shared.state.blocksResult
import javax.inject.Inject

/**
 * The inputs a seismic run reads, as one object so that equality decides staleness. A field added here is covered
 * automatically, because the compiler writes equals for a data class; a hand-maintained list of fields would not be.
 */
data class SeismicInputs(
    val totalWeight: String,
    val seismicZone: String,
    val soilType: String,
    val importanceFactor: String,
    val responseModFactor: String,
    val buildingHeight: String,
    val floorWeights: List<Double>,
    val floorHeights: List<Double>,
    val designCode: String
)

data class SeismicUiState(
    // Building parameters
    val totalWeight: String = "50000",            // kN
    val seismicZone: String = "ZONE_3",           // SeismicZone enum name
    val soilType: String = "C",                   // SoilType enum name
    val importanceFactor: String = "1.0",         // I
    val responseModFactor: String = "5.0",        // R
    val buildingHeight: String = "30.0",          // m
    // Floor data
    val floorWeights: List<Double> = emptyList(), // kN per floor
    val floorHeights: List<Double> = emptyList(), // m per floor from base
    // Code
    val designCode: String = "ECP",
    // Results
    val result: SeismicBaseShearResult? = null,
    val spectrumValues: List<SpectrumValue> = emptyList(),
    val forceDistribution: List<SeismicForceDistribution> = emptyList(),
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList(),
    /**
     * The state the shown result was computed from. The report prints this, never the live form: an input edited
     * after the run must not appear beside that run's numbers.
     */
    val calcSnapshot: SeismicUiState? = null,
    /** The inputs the shown result was computed from; null when no run has stored one. */
    val solvedInputs: InputSnapshot<SeismicInputs>? = null
) {
    /** The inputs as the form holds them now. */
    fun inputs(): SeismicInputs = SeismicInputs(
        totalWeight, seismicZone, soilType, importanceFactor, responseModFactor, buildingHeight,
        floorWeights, floorHeights, designCode
    )

    /**
     * True when the result on screen was computed from inputs that are no longer the ones on screen. A page that
     * shows one run's numbers under another run's inputs is the defect this answers; the result is kept rather than
     * dropped so it can still be read, and export and save refuse while this is set.
     */
    val resultIsStale: Boolean get() = result != null && solvedInputs.blocksResult(inputs())
}

@HiltViewModel
class SeismicViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SeismicUiState())
    val uiState: StateFlow<SeismicUiState> = _uiState.asStateFlow()

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null


    fun updateDesignCode(code: String) {
        _uiState.update { it.copy(designCode = code) }
    }

    fun updateBuildingParams(
        totalWeight: String? = null,
        seismicZone: String? = null,
        soilType: String? = null,
        importanceFactor: String? = null,
        responseModFactor: String? = null,
        buildingHeight: String? = null
    ) {
        _uiState.update {
            it.copy(
                totalWeight = totalWeight ?: it.totalWeight,
                seismicZone = seismicZone ?: it.seismicZone,
                soilType = soilType ?: it.soilType,
                importanceFactor = importanceFactor ?: it.importanceFactor,
                responseModFactor = responseModFactor ?: it.responseModFactor,
                buildingHeight = buildingHeight ?: it.buildingHeight
            )
        }
    }

    fun updateFloorData(
        floorWeights: List<Double>,
        floorHeights: List<Double>
    ) {
        _uiState.update { it.copy(floorWeights = floorWeights, floorHeights = floorHeights) }
    }

    fun calculate() {
        val state = _uiState.value
        val totalWt = state.totalWeight.toDoubleOrNull() ?: return
        val impFactor = state.importanceFactor.toDoubleOrNull() ?: 1.0
        val respMod = state.responseModFactor.toDoubleOrNull() ?: 5.0
        val bldgH = state.buildingHeight.toDoubleOrNull() ?: 0.0

        val zone = try { SeismicZone.valueOf(state.seismicZone) } catch (_: Exception) { SeismicZone.ZONE_3 }
        val soil = try { SoilType.valueOf(state.soilType) } catch (_: Exception) { SoilType.C }

        InputGuard.positive("totalWeight", totalWt)
        InputGuard.positive("importanceFactor", impFactor)
        InputGuard.positive("responseModFactor", respMod)
        InputGuard.positive("buildingHeight", bldgH)

        viewModelScope.launch {
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _uiState.update { it.copy(isLoading = true) }
            try {
                val designer: SeismicDesign = CalculationFactory.getSeismicDesign(
                    DesignCode.valueOf(state.designCode)
                )

                // Base shear
                val baseShearResult = designer.calculateBaseShear(
                    totalWeight = totalWt,
                    seismicZone = zone,
                    soilType = soil,
                    importanceFactor = impFactor,
                    responseModificationFactor = respMod,
                    buildingHeight = bldgH
                )

                // Response spectrum for multiple periods (0.1s to 2.0s)
                val spectrum = (1..20).map { i ->
                    val period = i * 0.1
                    designer.getResponseSpectrum(
                        period = period,
                        dampingRatio = 0.05,
                        soilType = soil,
                        importanceFactor = impFactor
                    )
                }

                // Force distribution (if floor data provided)
                val forces = if (state.floorWeights.isNotEmpty() && state.floorHeights.isNotEmpty()) {
                    designer.distributeSeismicForces(
                        baseShear = baseShearResult.baseShear,
                        floorWeights = state.floorWeights,
                        floorHeights = state.floorHeights,
                        fundamentalPeriod = baseShearResult.fundamentalPeriod.takeIf { it > 0.0 }
                    )
                } else {
                    emptyList()
                }

                _uiState.update {
                    it.copy(
                        result = baseShearResult,
                        spectrumValues = spectrum,
                        forceDistribution = forces,
                        isLoading = false,
                        errors = emptyList(),
                        calcSnapshot = it.copy(
                            result = null, spectrumValues = emptyList(), forceDistribution = emptyList(),
                            isLoading = false, isExporting = false, errors = emptyList(), calcSnapshot = null
                        ),
                        solvedInputs = InputSnapshot.of(state.inputs())
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errors = listOf(e.message ?: "Error")) }
            }
        }
    }

    /** No sheet: a base-shear result has no geometry to draw. The old sheet was a 600 x 400 mm rectangle with invented W/H dimensions. */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? = null

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        if (_uiState.value.resultIsStale) return
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Seismic",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val live = _uiState.value
        val res = live.result ?: return
        if (live.resultIsStale) return
        // Every input printed comes from the run that produced this result, never the form as it stands now.
        val state = live.calcSnapshot ?: live

        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "Seismic_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Total Weight" to "${state.totalWeight} kN",
                    "Seismic Zone" to state.seismicZone,
                    "Soil Type" to state.soilType,
                    "Importance Factor I" to state.importanceFactor,
                    "Response Mod. Factor R" to state.responseModFactor,
                    "Building Height" to "${state.buildingHeight} m",
                    "Design Code" to state.designCode
                )
                val resultsMap = mapOf(
                    "Base Shear V" to "${"%.1f".format(res.baseShear)} kN",
                    "Zone Factor Z" to "${"%.3f".format(res.zoneFactor)}",
                    "Soil Factor S" to "${"%.3f".format(res.soilFactor)}",
                    "Importance Factor I" to "${"%.2f".format(res.importanceFactor)}",
                    "Response Modification R" to "${"%.1f".format(res.responseModification)}",
                    "Code Reference" to res.codeReference
                )
                val safetyChecks = SeismicExportStatus.checks(res)

                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap ?: try {
                    val fundPeriod = state.spectrumValues.maxByOrNull { it.spectralAcceleration }?.period ?: 0.0
                    val spectralAccel = state.spectrumValues.maxOfOrNull { it.spectralAcceleration } ?: 0.0
                    com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSeismicDrawing(
                        totalHeight = state.buildingHeight.toDoubleOrNull() ?: 0.0,
                        numFloors = state.floorHeights.size,
                        floorForces = state.forceDistribution,
                        spectrumValues = state.spectrumValues,
                        baseShear = res.baseShear,
                        fundamentalPeriod = fundPeriod,
                        spectralAccel = spectralAccel,
                        // Any warning at all means the drawing must not read as a clean pass: the governing and drift
                        // buckets are warnings too, and they are the ones that changed a number or a verdict.
                        isSafe = res.warnings.isEmpty() && res.governingWarnings.isEmpty() && res.driftWarnings.isEmpty()
                    )
                } catch (_: Exception) { null }
                pendingDrawingBitmap = null  // consume after use

                val codeName = when (DesignCode.valueOf(state.designCode)) {
                    DesignCode.ECP -> "ECP 201-2012"
                    DesignCode.ACI -> "ASCE 7 / IBC"
                    DesignCode.SBC -> "SBC 301"
                }
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم أحمال زلزالية",
                    titleEn = "Seismic Design Report",
                    subtitle = "Code: $codeName  •  Zone: ${state.seismicZone}",
                    designType = "Seismic",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    // Was a hard-coded true. Now a failed drift check stays a failure and anything else is preliminary.
                    isSafe = SeismicExportStatus.isSafe(res),
                    assessmentPending = SeismicExportStatus.assessmentPending(res),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false) }
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false, errors = listOf("PDF Error: ${e.message}")) }
                    onComplete(null)
                }
            }
        }
    }

    fun reset() {
        _uiState.value = SeismicUiState()
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _uiState.value.result ?: return
        viewModelScope.launch {
            val engineCode = DesignCode.valueOf(_uiState.value.designCode)
            repository.saveSeismicDesign(projectId, name, com.civileg.app.domain.calculations.utils.CalculatorEngine.SeismicResult(
                baseShear = res.baseShear,
                storyDrift = res.maxStoryDrift,  // mm — equivalent-SDOF drift estimate
                isSafe = SeismicExportStatus.archivedIsSafe(res),
                code = engineCode,
                zone = res.zoneFactor,
                importance = res.importanceFactor,
                reductionFactor = res.responseModification
            ))
        }
    }
}
