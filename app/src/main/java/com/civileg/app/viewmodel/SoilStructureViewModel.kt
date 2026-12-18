package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import com.civileg.app.domain.entities.DesignCode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class SoilStructureViewModel @Inject constructor() : ViewModel() {

    private val _result = MutableLiveData<SoilStructureInteraction.Result?>()
    val result: LiveData<SoilStructureInteraction.Result?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private var lastCode: DesignCode = DesignCode.ECP

    fun calculate(
        foundationLengthMm: Double,
        foundationWidthMm: Double,
        foundationThicknessMm: Double,
        columnLoadKN: Double,
        momentKNm: Double,
        soilBearingCapacityKpa: Double,
        soilUnitWeightKNm3: Double,
        frictionAngleDeg: Double,
        fcu: Double,
        fy: Double,
        embedmentDepthMm: Double,
        horizontalForceKN: Double = 0.0,
        code: DesignCode
    ) {
        lastCode = code
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val design = CalculationFactory.getSoilStructureDesign(code)
                val inputs = SoilStructureInteraction.Inputs(
                    foundationLengthMm = foundationLengthMm,
                    foundationWidthMm = foundationWidthMm,
                    foundationThicknessMm = foundationThicknessMm,
                    columnLoadKN = columnLoadKN,
                    momentKNm = momentKNm,
                    soilBearingCapacityKpa = soilBearingCapacityKpa,
                    soilUnitWeightKnm3 = soilUnitWeightKNm3,
                    frictionAngleDeg = frictionAngleDeg,
                    fcu = fcu,
                    fy = fy,
                    embedmentDepthMm = embedmentDepthMm,
                    horizontalForceKN = horizontalForceKN
                )
                val res = withContext(Dispatchers.Default) { design.design(inputs) }
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                _error.value = LocaleHelper.errorText("فشل الحساب: ", "Calculation failed: ", e.message)
                _result.value = null
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun setInputError(message: String) {
        _error.value = message
        _result.value = null
    }

    fun reset() {
        _result.value = null
        _error.value = null
        _isLoading.value = false
    }

    /** Export Soil Structure Interaction report to PDF with 3-view engineering drawings. */
    fun exportToPdf(
        context: android.content.Context,
        foundationLengthMm: Double,
        foundationWidthMm: Double,
        foundationThicknessMm: Double,
        columnLoadKN: Double,
        momentKNm: Double,
        soilBearingCapacityKpa: Double,
        soilUnitWeightKNm3: Double,
        frictionAngleDeg: Double,
        embedmentDepthMm: Double,
        cohesionKpa: Double? = null,
        gwtDepthM: Double? = null,
        /** The column the section draws. The page has the field; the sheet uses it rather than a default of its own. */
        columnWidthMm: Double = 500.0,
        columnDepthMm: Double = 500.0,
        /** The cover the page draws. This page has no cover input: the 75 mm is the number its drawing uses. */
        coverMm: Double = 75.0,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // The caller passes only what the user entered or the engine computed.
                // NaN means "not entered": the generator must print "not entered" for a NaN
                // cohesion or groundwater depth and must never substitute 0.0 or 5.0.
                // The qUlt argument carries q_max, the max contact pressure from statics.
                // The engine produces no ultimate capacity, so the label must read q_max.
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSoilBearingDrawing(
                    width = foundationWidthMm / 1000.0,
                    length = foundationLengthMm / 1000.0,
                    depth = embedmentDepthMm / 1000.0,
                    cohesion = cohesionKpa ?: Double.NaN,
                    phi = frictionAngleDeg,
                    qUlt = res.bearing.maxPressureKpa,
                    qAllow = soilBearingCapacityKpa,
                    qMin = res.bearing.minPressureKpa,
                    gwt = gwtDepthM ?: Double.NaN,
                    isSafe = res.isSafe
                )

                // The same section the page draws, as vectors. The DXF half of this export used to be empty: the report
                // carried a bitmap and the DXF carried nothing, so the page had no drawing to hand anyone.
                val dxfDrawing = com.civileg.app.utils.SoilStructureDxfDrawing.build(
                    foundationLengthMm = foundationLengthMm,
                    foundationWidthMm = foundationWidthMm,
                    foundationThicknessMm = foundationThicknessMm,
                    coverMm = coverMm,
                    embedmentDepthMm = embedmentDepthMm,
                    waterTableDepthM = gwtDepthM,
                    result = res,
                    columnWidthMm = columnWidthMm,
                    columnDepthMm = columnDepthMm
                )

                val inputsMap = mapOf(                    "Foundation Length" to "$foundationLengthMm mm",
                    "Foundation Width" to "$foundationWidthMm mm",
                    "Thickness" to "$foundationThicknessMm mm",
                    "Column Load" to "$columnLoadKN kN",
                    "Bending Moment" to "$momentKNm kN.m",
                    "Allowable Soil Capacity" to "$soilBearingCapacityKpa kPa",
                    "Embedment Depth" to "$embedmentDepthMm mm",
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
                    drawing = dxfDrawing,
                    calculationNotes = res.calculationSteps,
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

    /**
     * The section alone, as a DXF, for the page's own drawing control. The same builder the report bundles, so the
     * file a reviewer opens and the drawing inside the report cannot disagree.
     */
    fun exportDxf(
        context: android.content.Context,
        foundationLengthMm: Double,
        foundationWidthMm: Double,
        foundationThicknessMm: Double,
        coverMm: Double,
        embedmentDepthMm: Double,
        waterTableDepthM: Double?,
        columnWidthMm: Double = 500.0,
        columnDepthMm: Double = 500.0,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        val drawing = com.civileg.app.utils.SoilStructureDxfDrawing.build(
            foundationLengthMm = foundationLengthMm,
            foundationWidthMm = foundationWidthMm,
            foundationThicknessMm = foundationThicknessMm,
            coverMm = coverMm,
            embedmentDepthMm = embedmentDepthMm,
            waterTableDepthM = waterTableDepthM,
            result = res,
            columnWidthMm = columnWidthMm,
            columnDepthMm = columnDepthMm
        )
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = drawing,
            baseName = "Soil_Structure",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }
}