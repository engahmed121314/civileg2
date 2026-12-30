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

    /** The inputs the last design ran on. The sheet draws from these and not from the page, so the sheet's values and
     *  the page's values are the same values because they came from the same place. */
    private var lastInputs: WallOpeningDesign.Inputs? = null

    /** The result the last design returned, kept beside its inputs so both exports draw one sheet from one design
     *  rather than one from the inputs and the other from the result. */
    private var lastResult: WallOpeningDesign.Result? = null

    /** Whether a sheet can be drawn. The page reads this instead of calling the builder, which used to build a whole
     *  sheet inside composition on every recomposition to answer a yes/no question. */
    private val _hasDrawing = MutableLiveData(false)
    val hasDrawing: LiveData<Boolean> = _hasDrawing

    /**
     * The page's detail as a DXF sheet, or null when nothing has been designed.
     *
     * The same sheet the PDF carries, from the same inputs and the same result: the drawing on the page, the PDF and
     * the DXF are one drawing. It used to be a second builder - `ElementDxfDrawings.wallOpeningElevationSheet` - which
     * drew the geometry and printed that the lintel bars, the stirrups, the opening trim and the face mesh were not on
     * the sheet, while the PDF of the same design carried all of them. The old builder's only caller was this function;
     * the function itself stays where it is, for whoever owns that file to retire.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val i = lastInputs ?: return null
        val res = lastResult ?: return null
        return sheetFor(i, res, lastCode)
    }

    /** Export the sheet, or nothing when no design has run. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "WallOpening",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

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
        stressState: WallOpeningDesign.WallStressState = WallOpeningDesign.WallStressState.UNSTATED,
        /** The wall's surface exposure, for the cover minimum. null = not entered, and the cover check says so. */
        exposure: com.civileg.app.domain.calculations.exposure.Exposure? = null,
        /** ECP only: the exposure class of the tension surface (Table 4-11), which is the axis ECP Table 4-13 keys
         *  a wall's cover on. null = not entered, and the cover check refuses rather than reading a class nobody chose. */
        ecpExposureClass: com.civileg.app.domain.calculations.exposure.EcpExposureClass? = null,
        /** ECP only: the environment row of Tables 2-21 to 2-23 that clause 2-4-3-2-7 sends cover to. */
        ecpDurabilityRow: com.civileg.app.domain.calculations.exposure.EcpDurabilityRow? = null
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
                    stressState = stressState,
                    exposure = exposure,
                    ecpExposureClass = ecpExposureClass,
                    ecpDurabilityRow = ecpDurabilityRow
                )
                lastInputs = inputs
                val res = design.design(inputs)
                lastResult = res
                // The sheet needs the result as well as the inputs, so this is set once there is one to draw: the
                // page's export button used to be enabled the moment the inputs were stored.
                _hasDrawing.postValue(true)
                _result.postValue(res)
                _error.postValue(null)
            } catch (e: Exception) {
                // UI text lives in resources (wo_error_calc_failed); only the engine
                // message is posted here, and engine text stays English.
                _error.postValue(e.message.orEmpty())
                lastResult = null
                _result.postValue(null)
            } finally {
                _isLoading.postValue(false)
            }
        }
    }

    fun reset() {
        _result.value = null
        lastResult = null
        _error.value = null
        _isLoading.value = false
    }

    /** Export Wall Opening Design report to PDF with 3-view engineering drawings. */
    fun exportToPdf(
        context: android.content.Context,
        onComplete: (java.io.File?) -> Unit = {}
    ) {
        val res = _result.value ?: return
        // The sheet reports the design that was run, so it reads the same inputs the design ran on. It used to take
        // ten numbers re-parsed from the screen's fields, each with a fallback (3000 mm, 250 mm, 25 mm...), which is
        // a second input set that can disagree with the first and prints numbers nobody entered if it is reached.
        // The export button is enabled only once a design exists, and the design stores its inputs before it stores
        // its result, so these are not nullable at this point: the two lines above return if either is missing.
        val i = lastInputs ?: return
        val code = lastCode
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWallOpeningDrawing(
                    wallHeight = i.wallHeightMm,
                    wallThickness = i.wallThicknessMm,
                    openingWidth = i.openingWidthMm,
                    openingHeight = i.openingHeightMm,
                    openingFromBase = i.openingFromBaseMm,
                    wallLength = i.wallLengthMm,
                    fcu = i.fcu,
                    fy = i.fy,
                    isSafe = res.isSafe,
                    verdict = when (res.status) {
                        WallOpeningDesign.Status.PASS -> "Result: PASS"
                        WallOpeningDesign.Status.FAIL -> "Result: FAIL (see warnings in the app)"
                        WallOpeningDesign.Status.NOT_ASSESSED -> "Result: NOT ASSESSED (see warnings in the app)"
                    },
                    openingOffsetLeft = res.lintel?.openingOffsetLeftMm ?: i.openingOffsetFromLeftMm,
                    cover = i.coverMm,
                    lintelDepth = res.lintel?.depthMm ?: 0.0,
                    lintelBarDia = res.headerBeamReinforcement.barDiameterMm,
                    lintelBarCount = res.headerBeamReinforcement.numberOfBars,
                    stirrupDia = res.lintel?.stirrupDiaMm ?: 0.0,
                    stirrupLegs = res.lintel?.stirrupLegs ?: 0,
                    stirrupSpacing = res.lintel?.stirrupSpacingMm ?: 0.0,
                    trimBarDia = res.openingReinforcement.barDiameterMm,
                    trimBarCount = res.openingReinforcement.numberOfBars,
                    vMeshDia = res.lintel?.verticalMeshDiaMm ?: 0.0,
                    vMeshSpacing = res.lintel?.verticalMeshSpacingMm ?: 0.0,
                    hMeshDia = res.lintel?.horizontalMeshDiaMm ?: 0.0,
                    hMeshSpacing = res.lintel?.horizontalMeshSpacingMm ?: 0.0,
                    spanToDepth = res.lintel?.spanToDepth ?: 0.0,
                    codeLabel = code.version,
                    // The input is fcu on ECP (cube strength, no prime) and f'c (cylinder) on ACI/SBC; label it honestly.
                    fcLabel = if (code == DesignCode.ECP) "fcu" else "f'c"
                )

                val inputsMap = mapOf(
                    "Wall Height" to "${i.wallHeightMm} mm",
                    "Wall Thickness" to "${i.wallThicknessMm} mm",
                    "Wall Length" to "${i.wallLengthMm} mm",
                    "Opening Width" to "${i.openingWidthMm} mm",
                    "Opening Height" to "${i.openingHeightMm} mm",
                    "Opening From Base" to "${i.openingFromBaseMm} mm",
                    "Load Above Opening (factored)" to "${i.loadAboveOpeningKNm} kN/m",
                    "Opening Offset From Left" to "${(res.lintel?.openingOffsetLeftMm ?: i.openingOffsetFromLeftMm)?.let { "%.0f".format(it) } ?: "centered"} mm",
                    "Clear Cover" to "${i.coverMm} mm",
                    "fcu" to "${i.fcu} MPa",
                    "fy" to "${i.fy} MPa",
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
                // The report is English-only and this page has no DXF sheet, so the warnings reach the
                // reader through this row; exportWarnings keeps the Arabic display list off the PDF.
                val exportedWarnings = exportWarnings(res.warnings, res.warningsEn)
                resultsMap["Warnings"] = if (exportedWarnings.isEmpty()) "none" else exportedWarnings.joinToString("; ")
                // The ECP coverage statement is page-level, so it is no longer among the warnings; the report carries it here.
                if (code == DesignCode.ECP) {
                    resultsMap["Code coverage"] = com.civileg.app.domain.calculations.wallopenings.ECPWallOpening.COVERAGE_STATEMENT_EN
                }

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
                    // The report carries the sheet the page draws - the same call the DXF control exports - so the
                    // PDF and the DXF of one design cannot be two drawings. The offset on it is the one the engine
                    // used, else the one entered, else the centre of the wall.
                    drawing = buildDxfDrawing(),
                    // The report is English-only and the PDF font cannot encode Arabic: the English side of the
                    // steps goes to the paper. A code whose engine has no English side yet still passes its own
                    // steps rather than losing the section, and the sheet's glyph check names what could not print.
                    calculationNotes = res.calculationStepsEn.ifEmpty { res.calculationSteps },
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

    /**
     * The wall opening sheet, built once for both exports.
     *
     * The DXF button and the PDF used to draw this page with two different builders: the PDF with
     * `WallOpeningDxfDrawing` - the lintel band, the opening bars, the sill bars, the face mesh, the stirrups and the
     * notes - and the DXF with `ElementDxfDrawings.wallOpeningElevationSheet`, which draws the geometry only and
     * prints "NOT ON THIS SHEET: LINTEL BARS, LINTEL STIRRUPS, OPENING TRIM, WALL VERTICAL MESH, WALL HORIZONTAL
     * MESH." The same wall therefore left the app as two different drawings, and the button handed the user the one
     * that says the bars are not on it.
     *
     * They also disagreed about the offset. This path resolves it - the engine's own, else the one entered, else the
     * centre - so the sheet prints a number. The DXF path passed the entered value, which is null when the page left
     * the opening to the middle, so its sheet drew the opening centred and printed "OPENING OFFSET NOT ENTERED:
     * DRAWN CENTRED." One design, two statements about whether that dimension was designed or assumed.
     *
     * Nothing about how the sheet is drawn changes here: the builder, its paper layout, its scale and its callouts are
     * the ones the PDF has carried and `WallOpeningDxfDrawingTest` pins. What changes is which sheet the button draws.
     */
    private fun sheetFor(
        i: WallOpeningDesign.Inputs,
        res: WallOpeningDesign.Result,
        code: DesignCode
    ): com.civileg.app.utils.DxfDrawable =
        com.civileg.app.utils.WallOpeningDxfDrawing.build(
            title = "WALL OPENING",
            wallLengthMm = i.wallLengthMm,
            wallHeightMm = i.wallHeightMm,
            openingWidthMm = i.openingWidthMm,
            openingHeightMm = i.openingHeightMm,
            openingFromBaseMm = i.openingFromBaseMm,
            openingOffsetLeftMm = res.lintel?.openingOffsetLeftMm ?: i.openingOffsetFromLeftMm
                ?: ((i.wallLengthMm - i.openingWidthMm) / 2.0),
            openingBarDiaMm = res.openingReinforcement.barDiameterMm,
            openingBarCount = res.openingReinforcement.numberOfBars,
            verticalBarDiaMm = res.lintel?.verticalMeshDiaMm ?: 0.0,
            verticalSpacingMm = res.lintel?.verticalMeshSpacingMm ?: 0.0,
            sillBarDiaMm = res.sillReinforcement.barDiameterMm,
            sillBarCount = res.sillReinforcement.numberOfBars,
            lintelDepthMm = res.lintel?.depthMm ?: 0.0,
            stirrupDiaMm = res.lintel?.stirrupDiaMm ?: 0.0,
            stirrupSpacingMm = res.lintel?.stirrupSpacingMm ?: 0.0,
            notes = listOfNotNull(
                // The sheet has to say which code it was designed to. It did not: the notes named ECP only where an
                // ECP-only row printed ("WALL MESH (ECP Table 6-14 ...)"), so an ACI or SBC sheet left the app with
                // nothing on it saying which code the design ran under, while the report beside it carried the code
                // label. First in the list, because the band drops its tail when it overflows and the code is not a
                // line to lose. shortLabel is the family and number only - a drawing line is not a place for an
                // edition claim, which is what `version` carries for headers and exports.
                "CODE: ${code.shortLabel}.",
                res.lintel?.let { l ->
                    "MODE ${l.mode}, Le/d = ${"%.2f".format(l.spanToDepth)}, CLEAR SPAN ${l.clearSpanMm.toInt()} mm."
                },
                res.lintel?.let { l ->
                    "LINTEL ${l.depthMm.toInt()} mm DEEP, STIRRUPS ${l.stirrupDiaMm.toInt()} @ ${l.stirrupSpacingMm.toInt()} mm."
                },
                res.lintel?.let { l ->
                    "WALL MESH (ECP Table 6-14 row ${l.verticalRowEn}): vertical ${l.verticalMeshDiaMm.toInt()} @ ${l.verticalMeshSpacingMm.toInt()}, horizontal ${l.horizontalMeshDiaMm.toInt()} @ ${l.horizontalMeshSpacingMm.toInt()} mm, each face."
                },
                // The bars the sheet actually draws, and only those: a sill the sheet does not draw is
                // explained by its own line below, not named in the callouts as well.
                //
                // And only when there are bars to name. The ECP lane reports no opening trim at all, so this line read
                // "EDGE BARS 0 x 0 mm EACH SIDE OF THE OPENING AND OVER IT" - a callout for nothing, in millimetres of
                // bar that do not exist - beside a sheet that drew one set of them anyway. It now says what is true.
                if (res.openingReinforcement.numberOfBars > 0 && res.openingReinforcement.barDiameterMm > 0.0)
                    "EDGE BARS ${res.openingReinforcement.numberOfBars} x ${res.openingReinforcement.barDiameterMm.toInt()} mm EACH SIDE OF THE OPENING AND OVER IT." +
                        if (com.civileg.app.utils.WallOpeningDxfDrawing.drawsSillBars(i.openingFromBaseMm))
                            " SILL ${res.sillReinforcement.numberOfBars} x ${res.sillReinforcement.barDiameterMm.toInt()} mm." else ""
                else
                    "EDGE TRIM: this lane designs no trim bars around the opening, so none are drawn.",
                "COVER ${i.coverMm.toInt()} mm.",
                // ECP 6-5-2-2-1 floors the total vertical ratio at 0.50% of A_creq, the concrete area
                // required in design. This page has no axial load, so it has no required area to take
                // 0.50% of, and that floor is not applied: the wall table row is the whole basis for the
                // mesh. A reader who sees the bending row's 0.18% has to be able to find out why the
                // clause's own floor is missing, so the sheet says it.
                if (code == DesignCode.ECP)
                    "ECP 6-5-2-2-1 floors the total vertical ratio at 0.50% of A_creq, the concrete area required in design; this page has no axial load and so no required area, and that floor is not applied - the wall table row is the only basis for the mesh." else null,
                "STATUS: ${res.status}."
            ) + res.warningsEn.orEmpty().map { "WARNING: $it" }
        )
}
