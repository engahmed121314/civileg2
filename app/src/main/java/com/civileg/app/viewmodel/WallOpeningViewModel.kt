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

    /** What the sheet is drawn from: the entered wall and opening, kept with the result they belong to. */
    private data class SolvedSheet(
        val wallLengthMm: Double, val wallHeightMm: Double, val wallThicknessMm: Double,
        val openingWidthMm: Double, val openingHeightMm: Double, val openingFromBaseMm: Double,
        val openingOffsetLeftMm: Double?, val coverMm: Double, val fcu: Double, val fy: Double,
        val code: DesignCode
    )
    private var solved: SolvedSheet? = null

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
                solved = SolvedSheet(
                    wallLengthMm, wallHeightMm, wallThicknessMm,
                    openingWidthMm, openingHeightMm, openingFromBaseMm,
                    openingOffsetFromLeftMm, coverMm, fcu, fy, code
                )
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
        solved = null
        _result.value = null
        _error.value = null
        _isLoading.value = false
    }

    /**
     * The one drawing of this page: the screen shows it, the PDF embeds it and the sibling DXF file contains it.
     * Null until a calculation has run, and the screen then falls back to its Compose drawing.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val s = solved ?: return null
        val l = res.lintel
        // The opening offset is the one the calculation used; the page's own value is only a fallback for a code that
        // reports none, and the centred position is the last resort, exactly as the on-screen drawing resolves it.
        val offset = l?.openingOffsetLeftMm ?: s.openingOffsetLeftMm
            ?: ((s.wallLengthMm - s.openingWidthMm) / 2.0).coerceAtLeast(0.0)
        return com.civileg.app.utils.ElementDxfDrawings.wallOpeningSheet(
            title = "WALL OPENING (${s.code.name})",
            codeLabel = s.code.version,
            wallLengthMm = s.wallLengthMm, wallHeightMm = s.wallHeightMm, wallThicknessMm = s.wallThicknessMm,
            openingWidthMm = s.openingWidthMm, openingHeightMm = s.openingHeightMm,
            openingFromBaseMm = s.openingFromBaseMm, openingOffsetLeftMm = offset, coverMm = s.coverMm,
            lintelDepthMm = l?.depthMm ?: 0.0,
            lintelBarCount = res.headerBeamReinforcement.numberOfBars,
            lintelBarDiaMm = res.headerBeamReinforcement.barDiameterMm,
            stirrupDiaMm = l?.stirrupDiaMm ?: 0.0, stirrupLegs = l?.stirrupLegs ?: 0,
            stirrupSpacingMm = l?.stirrupSpacingMm ?: 0.0,
            verticalMeshDiaMm = l?.verticalMeshDiaMm ?: 0.0, verticalMeshSpacingMm = l?.verticalMeshSpacingMm ?: 0.0,
            horizontalMeshDiaMm = l?.horizontalMeshDiaMm ?: 0.0, horizontalMeshSpacingMm = l?.horizontalMeshSpacingMm ?: 0.0,
            spanToDepth = l?.spanToDepth ?: 0.0,
            fcuMpa = s.fcu, fyMpa = s.fy,
            // The entered strength is f'cu on ECP and f'c (cylinder) on ACI/SBC; the sheet must name it as entered.
            fcLabel = if (s.code == DesignCode.ECP) "f'cu" else "f'c",
            verticalRowEn = l?.verticalRowEn ?: "",
            notes = listOf(
                "REVIEW ONLY - NOT A FABRICATION DETAIL",
                "Bars are drawn straight across the opening and both meshes are scheduled only: anchorage, laps and bends are not in the calculation, so no length on this sheet is a cutting length.",
                if (l == null) "This code's calculation produced no lintel section: the section view carries no bars."
                else "The lintel depth, the opening offset and every bar, stirrup and mesh spacing are the calculation's own values."
            ),
            warnings = exportWarnings(res.warnings, res.warningsEn)
        )
    }

    /** Export Wall Opening Design report to PDF with 3-view engineering drawings. */
    fun exportToPdf(
        context: android.content.Context,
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
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // The sheet the screen shows. The page's own PdfDrawingGenerator bitmap remains only as the fallback
                // for a result the sheet cannot be built for, so the PDF and the DXF file carry the same drawing.
                val sheet = buildDxfDrawing()
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(sheet)
                    ?: com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWallOpeningDrawing(
                        wallHeight = wallHeightMm,
                        wallThickness = wallThicknessMm,
                        openingWidth = openingWidthMm,
                        openingHeight = openingHeightMm,
                        openingFromBase = openingFromBaseMm,
                        wallLength = wallLengthMm,
                        fcu = fcu,
                        fy = fy,
                        isSafe = res.isSafe,
                        verdict = when (res.status) {
                            WallOpeningDesign.Status.PASS -> "Result: PASS"
                            WallOpeningDesign.Status.FAIL -> "Result: FAIL (see warnings in the app)"
                            WallOpeningDesign.Status.NOT_ASSESSED -> "Result: NOT ASSESSED (see warnings in the app)"
                        },
                        openingOffsetLeft = res.lintel?.openingOffsetLeftMm ?: openingOffsetFromLeftMm,
                        cover = coverMm,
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
                        codeLabel = code.version,
                        // The input is f'cu on ECP and f'c (cylinder) on ACI/SBC; label it honestly.
                        fcLabel = if (code == DesignCode.ECP) "f'cu" else "f'c"
                    )

                val inputsMap = mapOf(
                    "Wall Height" to "$wallHeightMm mm",
                    "Wall Thickness" to "$wallThicknessMm mm",
                    "Wall Length" to "$wallLengthMm mm",
                    "Opening Width" to "$openingWidthMm mm",
                    "Opening Height" to "$openingHeightMm mm",
                    "Opening From Base" to "$openingFromBaseMm mm",
                    "Load Above Opening (factored)" to "$loadAboveOpeningKNm kN/m",
                    "Opening Offset From Left" to "${(res.lintel?.openingOffsetLeftMm ?: openingOffsetFromLeftMm)?.let { "%.0f".format(it) } ?: "centered"} mm",
                    "Clear Cover" to "$coverMm mm",
                    "fcu" to "$fcu MPa",
                    "fy" to "$fy MPa",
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
                resultsMap["Safety Status"] = when (res.status) {
                    WallOpeningDesign.Status.PASS -> "SAFE (PASS)"
                    WallOpeningDesign.Status.FAIL -> "UNSAFE (FAIL)"
                    WallOpeningDesign.Status.NOT_ASSESSED -> "NOT ASSESSED (see warnings)"
                }
                // The report is English-only, and the warnings print on the sheet as well as in this row;
                // exportWarnings keeps the Arabic display list off both.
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
                    drawing = sheet,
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