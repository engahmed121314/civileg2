package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.wallopenings.ECPWallOpening
import com.civileg.app.domain.calculations.wallopenings.ACIWallOpening
import com.civileg.app.domain.calculations.wallopenings.SBCWallOpening
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WallOpeningViewModel @Inject constructor(
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<WallOpeningDesign.Result?>()
    val result: LiveData<WallOpeningDesign.Result?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private var lastCode: DesignCode = DesignCode.ECP

    fun calculate(
        wallHeightMm: Double,
        wallThicknessMm: Double,
        openingWidthMm: Double,
        openingHeightMm: Double,
        openingFromBaseMm: Double,
        wallLengthMm: Double,
        fcu: Double,
        fy: Double,
        loadAboveOpeningKNm: Double,
        code: DesignCode,
        openingOffsetFromLeftMm: Double? = null,
        coverMm: Double = 25.0,
        loadBasisConfirmed: Boolean = false,
        stressState: WallOpeningDesign.WallStressState = WallOpeningDesign.WallStressState.UNSTATED
    ) {
        lastCode = code
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            _isLoading.postValue(true)
            try {
                val design = CalculationFactory.getWallOpeningDesign(code)
                val inputs = WallOpeningDesign.Inputs(
                    wallHeightMm = wallHeightMm,
                    wallThicknessMm = wallThicknessMm,
                    openingWidthMm = openingWidthMm,
                    openingHeightMm = openingHeightMm,
                    openingFromBaseMm = openingFromBaseMm,
                    wallLengthMm = wallLengthMm,
                    fcu = fcu,
                    fy = fy,
                    loadAboveOpeningKNm = loadAboveOpeningKNm,
                    openingOffsetFromLeftMm = openingOffsetFromLeftMm,
                    coverMm = coverMm,
                    loadBasisConfirmed = loadBasisConfirmed,
                    stressState = stressState
                )
                val res = design.design(inputs)
                _result.postValue(res)
                _error.postValue(null)
            } catch (e: Exception) {
                // UI text lives in resources (wo_error_calc_failed); only the engine
                // message is posted here, and engine text stays English.
                _error.postValue(e.message.orEmpty())
                _result.postValue(null)
            } finally {
                _isLoading.postValue(false)
            }
        }
    }

    fun reset() {
        _result.value = null
        _error.value = null
        _isLoading.value = false
    }

    /**
     * Export the wall opening design to PDF with 3-view engineering drawings.
     *
     * The drawing and the input table are read from [WallOpeningDesign.Result.inputs] - the geometry
     * and strengths the engine actually ran on. They used to come from the screen's text fields with
     * a literal fallback per field, so a field cleared at export time was replaced by a default and
     * the report printed a wall the user never designed.
     */
    /**
     * Export the wall opening sheet to DXF.
     *
     * Same rule as the PDF: the sheet is built from [WallOpeningDesign.Result.inputs], so a record
     * that does not carry its inputs exports nothing rather than a wall drawn from the screen's
     * fields. The DXF carries the same marks, spacings and verdict as the Compose sheet.
     */
    /** The one sentence the page and the refusal share, so a user reads the same words in both places. */
    private companion object {
        const val UNCONFIRMED_LOAD_BASIS =
            "No sheet is produced until the load basis is confirmed: confirm that the entered load is the " +
                "factored (ultimate) linear load including self-weight."
    }

    fun exportToDxf(
        context: android.content.Context,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        val geom = res.inputs ?: return
        // A sheet is a record of a design that was made. With the load basis unconfirmed there is no design to
        // record, so nothing is exported and the page carries the sentence that says what to confirm.
        if (!geom.loadBasisConfirmed) {
            _error.postValue(UNCONFIRMED_LOAD_BASIS)
            onComplete(null)
            return
        }
        val code = lastCode
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = com.civileg.app.utils.WallOpeningDxfSheet.sheet(
                inputs = geom,
                result = res,
                codeLabel = code.version,
                // The input is fcu (cube) on ECP and f'c (cylinder) on ACI/SBC, as on the PDF.
                cubeStrength = code == DesignCode.ECP
            ),
            baseName = "Wall_Opening",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(
        context: android.content.Context,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        // A record saved before the field carries no geometry. Nothing is exported rather than a
        // sheet drawn on substituted dimensions; the page states the absence.
        val geom = res.inputs ?: return
        // Same rule as the DXF: an unconfirmed load basis means no sheet, not a sheet with a caveat on it.
        if (!geom.loadBasisConfirmed) {
            _error.postValue(UNCONFIRMED_LOAD_BASIS)
            onComplete(null)
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val code = lastCode
                // The input is fcu on ECP and f'c (cylinder) on ACI/SBC; label it honestly. ECP
                // writes fcu with no prime: the prime belongs to the cylinder strength, not the cube one.
                val fcLabel = if (code == DesignCode.ECP) "fcu" else "f'c"
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWallOpeningDrawing(
                    wallHeight = geom.wallHeightMm,
                    wallThickness = geom.wallThicknessMm,
                    openingWidth = geom.openingWidthMm,
                    openingHeight = geom.openingHeightMm,
                    openingFromBase = geom.openingFromBaseMm,
                    wallLength = geom.wallLengthMm,
                    fcu = geom.fcu,
                    fy = geom.fy,
                    isSafe = res.isSafe,
                    // No verdict when nothing was assessed: the same rule as the DXF sheet.
                    verdict = when (res.status) {
                        WallOpeningDesign.Status.PASS -> "Result: PASS"
                        WallOpeningDesign.Status.FAIL -> "Result: FAIL (see warnings in the app)"
                        WallOpeningDesign.Status.NOT_ASSESSED -> ""
                    },
                    openingOffsetLeft = res.lintel?.openingOffsetLeftMm ?: geom.openingOffsetFromLeftMm,
                    cover = geom.coverMm,
                    lintelDepth = res.lintel?.depthMm ?: 0.0,
                    lintelBarDia = res.headerBeamReinforcement.barDiameterMm,
                    lintelBarCount = res.headerBeamReinforcement.numberOfBars,
                    stirrupDia = res.lintel?.stirrupDiaMm ?: 0.0,
                    stirrupLegs = res.lintel?.stirrupLegs ?: 0,
                    stirrupSpacing = res.lintel?.stirrupSpacingMm ?: 0.0,
                    vMeshDia = res.lintel?.verticalMeshDiaMm ?: 0.0,
                    vMeshSpacing = res.lintel?.verticalMeshSpacingMm ?: 0.0,
                    hMeshDia = res.lintel?.horizontalMeshDiaMm ?: 0.0,
                    hMeshSpacing = res.lintel?.horizontalMeshSpacingMm ?: 0.0,
                    spanToDepth = res.lintel?.spanToDepth ?: 0.0,
                    verticalRowEn = res.lintel?.verticalRowEn ?: "",
                    codeLabel = code.version,
                    fcLabel = fcLabel
                )

                val inputsMap = mapOf(
                    "Wall Height" to "${geom.wallHeightMm} mm",
                    "Wall Thickness" to "${geom.wallThicknessMm} mm",
                    "Wall Length" to "${geom.wallLengthMm} mm",
                    "Opening Width" to "${geom.openingWidthMm} mm",
                    "Opening Height" to "${geom.openingHeightMm} mm",
                    "Opening From Base" to "${geom.openingFromBaseMm} mm",
                    "Load Above Opening (factored)" to "${geom.loadAboveOpeningKNm} kN/m",
                    "Opening Offset From Left" to "${(res.lintel?.openingOffsetLeftMm ?: geom.openingOffsetFromLeftMm)?.let { "%.0f".format(it) } ?: "centered"} mm",
                    "Clear Cover" to "${geom.coverMm} mm",
                    fcLabel to "${geom.fcu} MPa",
                    "fy" to "${geom.fy} MPa",
                    "Design Code" to code.displayName
                )

                val l = res.lintel
                val resultsMap = linkedMapOf<String, String>()
                if (res.headerBeamReinforcement.numberOfBars > 0) {
                    resultsMap["Lintel Bottom Bars"] = "${res.headerBeamReinforcement.numberOfBars}T${res.headerBeamReinforcement.barDiameterMm.toInt()}"
                }
                if (l != null && l.stirrupSpacingMm > 0.0) {
                    resultsMap["Lintel Stirrups"] = "T${l.stirrupDiaMm.toInt()} x ${l.stirrupLegs} legs @ ${l.stirrupSpacingMm.toInt()} mm"
                }
                if (l != null) {
                    resultsMap["Wall Vertical Mesh (each face)"] = "T${l.verticalMeshDiaMm.toInt()} @ ${l.verticalMeshSpacingMm.toInt()} mm"
                    resultsMap["Wall Horizontal Mesh (each face)"] = "T${l.horizontalMeshDiaMm.toInt()} @ ${l.horizontalMeshSpacingMm.toInt()} mm"
                }
                // The status row exists only when there is a status to report. When nothing was assessed the
                // row is left out rather than filled with a word that says so: the warnings row below names what
                // was found, and a verdict word in a report is read as a verdict.
                when (res.status) {
                    WallOpeningDesign.Status.PASS -> resultsMap["Safety Status"] = "SAFE (PASS)"
                    WallOpeningDesign.Status.FAIL -> resultsMap["Safety Status"] = "UNSAFE (FAIL)"
                    WallOpeningDesign.Status.NOT_ASSESSED -> Unit
                }
                // The report is English-only and this page has no DXF sheet, so the warnings reach the
                // reader through this row; exportWarnings keeps the Arabic display list off the PDF.
                val exportedWarnings = exportWarnings(res.warnings, res.warningsEn)
                resultsMap["Warnings"] = if (exportedWarnings.isEmpty()) "none" else exportedWarnings.joinToString("; ")

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "Wall_Opening_Report_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم فتحات الحوائط",
                    titleEn = "Wall Opening Design Report",
                    subtitle = "Structural Lintels & Opening Detailing",
                    designType = "Wall Opening",
                    inputs = inputsMap,
                    results = resultsMap,
                    isSafe = res.isSafe,
                    drawingBitmap = drawingBitmap,
                    calculationNotes = res.calculationSteps,
                    outputPath = file.absolutePath,
                    openPdfOnComplete = true,
                    assessmentPending = res.status == WallOpeningDesign.Status.NOT_ASSESSED
                )
                onComplete(bundle.pdfFile)
            } catch (e: Exception) {
                e.printStackTrace()
                onComplete(null)
            }
        }
    }
}
