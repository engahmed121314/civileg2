package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.shared.state.InputSnapshot
import com.civileg.app.shared.state.blocksResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SoilStructureViewModel @Inject constructor() : ViewModel() {

    private val _result = MutableLiveData<SoilStructureInteraction.Result?>()
    val result: LiveData<SoilStructureInteraction.Result?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    /**
     * The inputs the shown result was computed from, stored in the same update that stores the result. The page
     * compares it with the inputs the form holds now: equal means the numbers on screen belong to them.
     */
    private val _snapshot = MutableLiveData<InputSnapshot<SoilStructureInteraction.Inputs>?>()
    val snapshot: LiveData<InputSnapshot<SoilStructureInteraction.Inputs>?> = _snapshot

    private var lastCode: DesignCode = DesignCode.ECP

    /**
     * Runs the engine on [inputs] and stores the result together with the inputs it was computed from. The caller
     * builds that object once, so the run and the comparison the page makes cannot drift apart.
     */
    fun calculate(inputs: SoilStructureInteraction.Inputs, code: DesignCode) {
        lastCode = code
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val design = CalculationFactory.getSoilStructureDesign(code)
                val res = design.design(inputs)
                // The snapshot goes in first: a reader that sees the new result must already see the inputs
                // behind it, or the page flashes "inputs changed" on the run that just matched them.
                _snapshot.value = InputSnapshot.of(inputs)
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                _error.value = "فشل الحساب / Calculation failed: ${e.message}"
                _result.value = null
                _snapshot.value = null
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun setInputError(message: String) {
        _error.value = message
        _result.value = null
        _snapshot.value = null
    }

    fun reset() {
        _result.value = null
        _error.value = null
        _snapshot.value = null
        _isLoading.value = false
    }

    /** Export Soil Structure Interaction report to PDF with 3-view engineering drawings. */
    fun exportToPdf(
        context: android.content.Context,
        inputs: SoilStructureInteraction.Inputs,
        cohesionKpa: Double? = null,
        gwtDepthM: Double? = null,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        // The report prints one run's inputs beside that run's numbers. A caller that does not go through the
        // button is held to the same rule as the button: inputs that have moved since the run are refused.
        val snapshot = _snapshot.value ?: return
        if (snapshot.blocksResult(inputs)) return
        val res = _result.value ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // The caller passes only what the user entered or the engine computed.
                // NaN means "not entered": the generator must print "not entered" for a NaN
                // cohesion or groundwater depth and must never substitute 0.0 or 5.0.
                // The qUlt argument carries q_max, the max contact pressure from statics.
                // The engine produces no ultimate capacity, so the label must read q_max.
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSoilBearingDrawing(
                    width = inputs.foundationWidthMm / 1000.0,
                    length = inputs.foundationLengthMm / 1000.0,
                    depth = inputs.embedmentDepthMm / 1000.0,
                    cohesion = cohesionKpa ?: Double.NaN,
                    phi = inputs.frictionAngleDeg,
                    qUlt = res.bearing.maxPressureKpa,
                    qAllow = inputs.soilBearingCapacityKpa,
                    qMin = res.bearing.minPressureKpa,
                    gwt = gwtDepthM ?: Double.NaN,
                    isSafe = res.isSafe
                )

                val inputsMap = mapOf(
                    "Foundation Length" to "${inputs.foundationLengthMm} mm",
                    "Foundation Width" to "${inputs.foundationWidthMm} mm",
                    "Thickness" to "${inputs.foundationThicknessMm} mm",
                    "Column Load" to "${inputs.columnLoadKN} kN",
                    "Bending Moment" to "${inputs.momentKNm} kN.m",
                    "Allowable Soil Capacity" to "${inputs.soilBearingCapacityKpa} kPa",
                    "Embedment Depth" to "${inputs.embedmentDepthMm} mm",
                    "Soil Cohesion" to (cohesionKpa?.let { "${"%.1f".format(it)} kPa" } ?: "not entered"),
                    "Groundwater Depth" to (gwtDepthM?.let { "${"%.2f".format(it)} m" } ?: "not entered")
                )

                val resultsMap = mapOf(
                    "Max Soil Pressure" to "${"%.1f".format(res.bearing.maxPressureKpa)} kPa",
                    "Min Soil Pressure" to "${"%.1f".format(res.bearing.minPressureKpa)} kPa",
                    "Average Pressure" to "${"%.1f".format(res.bearing.averagePressureKpa)} kPa",
                    "F.S Overturning" to com.civileg.app.domain.calculations.soilstructure.SoilStructureCommonText.fs(res.stability.factorOfSafetyOverturning),
                    "Verdict" to res.verdict,
                    "Basis" to "Statics vs entered allowable pressure; selected design code not applied",
                    "F.S Sliding" to (if (res.stability.factorOfSafetySliding.isInfinite()) "-" else "%.2f".format(res.stability.factorOfSafetySliding)),
                    "q_allow / q_max" to "${"%.2f".format(res.stability.factorOfSafetyBearing)}"
                )

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "Soil_Structure_Report_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تفاعل المنشأ مع التربة",
                    titleEn = "Soil-Structure Interaction Analysis Report",
                    subtitle = "Soil Pressure, Stability & Settlement Analysis",
                    designType = "Soil Structure",
                    inputs = inputsMap,
                    results = resultsMap,
                    isSafe = false,
                    // A failed bearing/no-tension check prints UNSAFE; otherwise the banner says "not confirmed", never SAFE.
                    assessmentPending = res.bearingChecksPass,
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath,
                    openPdfOnComplete = true
                )
                onComplete(bundle.pdfFile)
            } catch (e: Exception) {
                e.printStackTrace()
                onComplete(null)
            }
        }
    }
}