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

    /** The inputs the last design ran on. The report draws from these, so the sheet and the page cannot disagree. */
    private var lastInputs: SoilStructureInteraction.Inputs? = null

    /** Whether the overturning moment was entered. The engine is handed 0.0 for a blank field, and the report must
     *  not print that 0.0 as if it had been entered. */
    private var lastMomentEntered: Boolean = true

    fun calculate(
        foundationLengthMm: Double,
        foundationWidthMm: Double,
        foundationThicknessMm: Double,
        columnLoadKN: Double,
        /** Null means the field was left blank: the engine still receives 0.0, and the report says "not entered". */
        momentKNm: Double? = null,
        soilBearingCapacityKpa: Double,
        soilUnitWeightKNm3: Double,
        frictionAngleDeg: Double,
        fcu: Double,
        fy: Double,
        embedmentDepthMm: Double,
        horizontalForceKN: Double = 0.0,
        /** قطاع العمود: البند 6-7-1 item 5 يحتاجه لتكوين الحد الأدنى للسماكة. صفر = لم يُدخل. */
        columnWidthMm: Double = 0.0,
        columnDepthMm: Double = 0.0,
        code: DesignCode
    ) {
        lastCode = code
        lastMomentEntered = momentKNm != null
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val design = CalculationFactory.getSoilStructureDesign(code)
                val inputs = SoilStructureInteraction.Inputs(
                    foundationLengthMm = foundationLengthMm,
                    foundationWidthMm = foundationWidthMm,
                    foundationThicknessMm = foundationThicknessMm,
                    columnLoadKN = columnLoadKN,
                    momentKNm = momentKNm ?: 0.0,
                    soilBearingCapacityKpa = soilBearingCapacityKpa,
                    soilUnitWeightKnm3 = soilUnitWeightKNm3,
                    frictionAngleDeg = frictionAngleDeg,
                    fcu = fcu,
                    fy = fy,
                    embedmentDepthMm = embedmentDepthMm,
                    horizontalForceKN = horizontalForceKN,
                    columnWidthMm = columnWidthMm,
                    columnDepthMm = columnDepthMm
                )
                lastInputs = inputs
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
        /** Not design inputs: the engine never sees these, so the page hands them over and nothing is defaulted. */
        cohesionKpa: Double? = null,
        gwtDepthM: Double? = null,
        columnWidthMm: Double? = null,
        columnDepthMm: Double? = null,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        // The report prints the design that was run, so every design number comes from the inputs the design ran on.
        // It used to take thirteen of them re-parsed from the page, three with a fallback (a 0.0 applied moment and a
        // 500 mm column), which is a second input set that prints numbers nobody entered. A blank moment reached the
        // design as 0.0 and the sheet reported it as if it had been entered.
        val i = lastInputs ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // The caller passes only what the user entered or the engine computed.
                // NaN means "not entered": the generator must print "not entered" for a NaN
                // cohesion or groundwater depth and must never substitute 0.0 or 5.0.
                // The qUlt argument carries q_max, the max contact pressure from statics.
                // The engine produces no ultimate capacity, so the label must read q_max.
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSoilBearingDrawing(
                    width = i.foundationWidthMm / 1000.0,
                    length = i.foundationLengthMm / 1000.0,
                    depth = i.embedmentDepthMm / 1000.0,
                    cohesion = cohesionKpa ?: Double.NaN,
                    phi = i.frictionAngleDeg,
                    qUlt = res.bearing.maxPressureKpa,
                    qAllow = i.soilBearingCapacityKpa,
                    qMin = res.bearing.minPressureKpa,
                    gwt = gwtDepthM ?: Double.NaN,
                    isSafe = res.isSafe
                )

                // The same section the page draws, as vectors. The DXF half of this export used to be empty: the report
                // carried a bitmap and the DXF carried nothing, so the page had no drawing to hand anyone.
                val dxfDrawing = com.civileg.app.utils.SoilStructureDxfDrawing.build(
                    foundationLengthMm = i.foundationLengthMm,
                    foundationWidthMm = i.foundationWidthMm,
                    foundationThicknessMm = i.foundationThicknessMm,
                    embedmentDepthMm = i.embedmentDepthMm,
                    waterTableDepthM = gwtDepthM,
                    result = res,
                    columnWidthMm = columnWidthMm,
                    columnDepthMm = columnDepthMm
                )

                val inputsMap = mapOf(                    "Foundation Length" to "${i.foundationLengthMm} mm",
                    "Foundation Width" to "${i.foundationWidthMm} mm",
                    "Thickness" to "${i.foundationThicknessMm} mm",
                    "Column Load" to "${i.columnLoadKN} kN",
                    "Bending Moment" to SoilReportText.bendingMoment(i.momentKNm, lastMomentEntered),
                    "Allowable Soil Capacity" to "${i.soilBearingCapacityKpa} kPa",
                    "Embedment Depth" to "${i.embedmentDepthMm} mm",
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
                    calculationNotes = res.calculationStepsEn.ifEmpty { res.calculationSteps },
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
        /** Not a design input: the engine never sees the water table, so the page hands it over and it is optional. */
        gwtDepthM: Double? = null,
        columnWidthMm: Double? = null,
        columnDepthMm: Double? = null,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        // Same rule as the report: the section the page exports is the section the design ran on.
        val i = lastInputs ?: return
        val drawing = com.civileg.app.utils.SoilStructureDxfDrawing.build(
            foundationLengthMm = i.foundationLengthMm,
            foundationWidthMm = i.foundationWidthMm,
            foundationThicknessMm = i.foundationThicknessMm,
            embedmentDepthMm = i.embedmentDepthMm,
            waterTableDepthM = gwtDepthM,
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