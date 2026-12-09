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

@HiltViewModel
class SoilStructureViewModel @Inject constructor() : ViewModel() {

    private val _result = MutableLiveData<SoilStructureInteraction.Result?>()
    val result: LiveData<SoilStructureInteraction.Result?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private var lastCode: DesignCode = DesignCode.ECP

    /** What the sheet is drawn from: the entered footing and the two drawing-only inputs, kept with the result they belong to. */
    private data class SolvedSheet(
        val lengthMm: Double, val widthMm: Double, val thicknessMm: Double, val embedmentMm: Double,
        val columnWidthMm: Double?, val columnDepthMm: Double?, val gwtDepthM: Double?,
        val cohesionKpa: Double?, val allowKpa: Double
    )
    private var solved: SolvedSheet? = null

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
        code: DesignCode,
        /** Drawing-only inputs: the column at its entered size, and the entered water-table depth and cohesion. Null = not entered. */
        columnWidthMm: Double? = null,
        columnDepthMm: Double? = null,
        gwtDepthM: Double? = null,
        cohesionKpa: Double? = null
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
                val res = design.design(inputs)
                solved = SolvedSheet(
                    foundationLengthMm, foundationWidthMm, foundationThicknessMm, embedmentDepthMm,
                    columnWidthMm, columnDepthMm, gwtDepthM, cohesionKpa, soilBearingCapacityKpa
                )
                _result.value = res
                _error.value = null
            } catch (e: Exception) {
                _error.value = "فشل الحساب / Calculation failed: ${e.message}"
                _result.value = null
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun setInputError(message: String) {
        _error.value = message
        _result.value = null
        solved = null
    }

    /**
     * The one drawing of this page: the screen shows it, the PDF embeds it and the sibling DXF file contains it.
     * Null until a calculation has run, and the screen then falls back to its Compose drawing.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val s = solved ?: return null
        return com.civileg.app.utils.ElementDxfDrawings.soilStructureSheet(
            title = "SOIL-STRUCTURE (${lastCode.name})",
            lengthMm = s.lengthMm, widthMm = s.widthMm, thicknessMm = s.thicknessMm, embedmentMm = s.embedmentMm,
            // The screen's column width runs along the footing length and its depth along the width, as the on-screen
            // drawing already places them; the sheet takes the same two entered numbers in the same order.
            columnAlongLMm = s.columnWidthMm ?: 0.0, columnAlongBMm = s.columnDepthMm ?: 0.0,
            gwtDepthM = s.gwtDepthM,
            qMaxKpa = res.bearing.maxPressureKpa, qMinKpa = res.bearing.minPressureKpa, qAllowKpa = s.allowKpa,
            notes = listOf(
                "REVIEW ONLY - NOT A FABRICATION DETAIL",
                "q_max and q_min are the contact pressures from statics at the entered load and moment; the calculation produces no ultimate bearing capacity. q_allow is the entered allowable pressure.",
                "The pressure diagram is scaled so q_allow is a fixed height; a negative q_min is uplift and is drawn below the baseline as computed."
            ) + (if (s.gwtDepthM != null && s.gwtDepthM > 0.0) listOf("GWT is the entered depth below ground level, measured at the footing; it is a drawing input and takes no part in the bearing or stability checks.")
                 else listOf("Water table depth not entered: no water line is drawn.")) +
                (s.cohesionKpa?.let { listOf("Cohesion c = ${"%.1f".format(java.util.Locale.US, it)} kPa was entered for the drawing only and takes no part in the checks.") } ?: emptyList()) +
                (if (s.columnWidthMm == null || s.columnDepthMm == null) listOf("Column size not entered: the column is not drawn on the plan or the section.") else emptyList()) +
                (if (res.warnings.isNotEmpty()) listOf("The calculation holds ${res.warnings.size} warning(s); they are listed on the screen.") else emptyList())
        )
    }

    fun reset() {
        solved = null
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
                // The sheet the screen shows. The page's own PdfDrawingGenerator bitmap remains only as the fallback
                // for a result the sheet cannot be built for, so the PDF and the DXF file carry the same drawing.
                val sheet = buildDxfDrawing()
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(sheet)
                    ?: com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSoilBearingDrawing(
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

                val inputsMap = mapOf(
                    "Foundation Length" to "$foundationLengthMm mm",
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
                    drawing = sheet,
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
}