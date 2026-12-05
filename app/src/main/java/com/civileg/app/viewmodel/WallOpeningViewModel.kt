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
import com.civileg.app.domain.entities.GenericSafetyCheck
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
        loadBasisConfirmed: Boolean = false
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
                    loadBasisConfirmed = loadBasisConfirmed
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
     * Rows for the PDF's Safety Verification table. The PDF is EN-only (ADR-005/009), and the wall
     * page passes no engine text to it, so this table is the only place the reason for a FAIL and
     * the page's disclosures can appear in the report.
     *
     * Numbers are derived from the engine result, never re-computed: pier widths from the resolved
     * opening offset, the anchorage minimum from the designed bar diameter (clause 4-2-5-1 item (c):
     * max(40 db, 300 mm); the bars are straight, so the narrowest pier is the most that can be
     * provided), and utilization/stresses straight from [WallOpeningDesign.LintelDetail].
     *
     * The ECP engine's warnings/codeNotes are Arabic, so the English sentences below are the
     * translation the PDF shows; they sit next to the engine strings by construction and move
     * together with them (ECPWallOpening warnings/codeNotes). On the ACI/SBC lane the engine text
     * is already English and is reused verbatim, so the PDF cannot drift from the engine.
     */
    private fun buildSafetyChecks(
        res: WallOpeningDesign.Result,
        wallLengthMm: Double,
        openingWidthMm: Double,
        coverMm: Double,
        code: DesignCode
    ): List<GenericSafetyCheck> {
        val checks = mutableListOf<GenericSafetyCheck>()
        val l = res.lintel
        if (code == DesignCode.ECP) {
            val designed = l != null && (l.mode == "DEEP" || l.mode == "BEAM")
            if (l != null && designed) {
                val barDia = res.headerBeamReinforcement.barDiameterMm
                val anchorageRequired = maxOf(40.0 * barDia, 300.0)
                val narrowestPier = minOf(
                    l.openingOffsetLeftMm,
                    wallLengthMm - l.openingOffsetLeftMm - openingWidthMm
                )
                // A straight bar cannot use the last cover depth at the wall face, so the bond length
                // the detail can give is the pier width minus the cover.
                val providedAnchorage = ECPWallOpening.providedAnchorageMm(narrowestPier, l.coverMm)
                checks += GenericSafetyCheck(
                    name = "Lintel bar anchorage into piers (straight bars; pier width minus cover vs minimum bond length)",
                    calculated = providedAnchorage,
                    limit = anchorageRequired,
                    unit = "mm",
                    passed = providedAnchorage >= anchorageRequired,
                    reference = "ECP 203-2025 cl. 4-2-5-1 item (c)"
                )
                checks += GenericSafetyCheck(
                    name = "Lintel shear stress vs code cap qu,max (Eq. 4-27); not the concrete or stirrup capacity",
                    calculated = l.shearStressMpa,
                    limit = l.shearStressLimitMpa,
                    unit = "MPa",
                    passed = l.shearStressMpa <= l.shearStressLimitMpa,
                    reference = "ECP 203-2025 Eq. 4-27"
                )
                checks += GenericSafetyCheck(
                    name = "Lintel demand/capacity ratio (flexure, shear, steel)",
                    calculated = l.utilization,
                    limit = 1.0,
                    unit = "ratio",
                    passed = l.utilization <= 1.0
                )
                if (res.status == WallOpeningDesign.Status.NOT_ASSESSED) {
                    checks += GenericSafetyCheck(
                        name = "Structural checks pass, but the safety verdict is suspended: the entered load is not confirmed as the factored (ultimate) linear load including self-weight.",
                        calculated = Double.NaN, limit = Double.NaN, unit = "",
                        passed = false, notAssessed = true
                    )
                }
            } else if (l != null && l.mode == "STRUT_AND_TIE") {
                checks += GenericSafetyCheck(
                    name = "Le/d between 1.25 and 4.0: outside the application range (cl. 6-3-1-1); strut-and-tie design (cl. 4-2-2-7-2 and 6-3-2-3) is required and not implemented here. Increase the lintel depth or design by strut-and-tie.",
                    calculated = l.spanToDepth, limit = Double.NaN, unit = "Le/d",
                    passed = false, notAssessed = true
                )
            } else if (l != null) {
                // NO_SECTION: the lintel strip does not fit; the engine FAILs on geometry, not on a computed limit.
                checks += GenericSafetyCheck(
                    name = "Lintel depth above the opening too small for cover, stirrups and bars; increase the distance between the opening and the top of the wall.",
                    calculated = l.depthMm, limit = Double.NaN, unit = "mm",
                    passed = false
                )
            }
            // Advisory notes in engine order (the engine's four codeNotes, English wording).
            checks += GenericSafetyCheck(
                name = "ECP 203-2025: the lintel over the opening is designed in flexure and shear on the effective span (cl. 6-3-1-2); wall minimum reinforcement from Table 6-14.",
                calculated = Double.NaN, limit = Double.NaN, unit = "",
                passed = false, informational = true
            )
            checks += GenericSafetyCheck(
                name = "The entered load is treated as a factored linear load including self-weight; explicit confirmation is required before a safety verdict.",
                calculated = Double.NaN, limit = Double.NaN, unit = "",
                passed = false, informational = true
            )
            if (designed) {
                checks += GenericSafetyCheck(
                    name = "Lintel bar anchorage into the piers is checked against the minimum of cl. 4-2-5-1 item (c) only; a pass does not prove the computed bond length.",
                    calculated = Double.NaN, limit = Double.NaN, unit = "",
                    passed = false, informational = true
                )
            }
            checks += GenericSafetyCheck(
                name = "Cover ${"%.0f".format(l?.coverMm ?: coverMm)} mm from Table (2-21); bottom bar count/diameter (up to ${ECPWallOpening.MAX_BARS_ONE_LAYER} bars in one layer, stirrup spacing not under ${"%.0f".format(ECPWallOpening.MIN_PRACTICAL_STIRRUP_S)} mm) is a detailing choice, not a code requirement.",
                calculated = Double.NaN, limit = Double.NaN, unit = "",
                passed = false, informational = true
            )
        } else {
            // ACI/SBC: engine warnings and notes are already English; reuse them verbatim.
            // Each warning carries the kind the engine gave it where it was added: FAILURE is a failed row,
            // NOT_ASSESSED a not-assessed row, INFO an informational row. Mapped by kind, never by text. A warning
            // with no kind takes Result.warningKindAt's default: FAILURE on a FAIL result, else NOT ASSESSED.
            checks += warningRows(res)
            // Disclosures (cylinder-strength input, analysis model, lambda/phi, SBC shear equation, detailing
            // choices, omitted sill) are INFO. The wall-mesh note says an applicability condition of Table 11.6.1
            // is not computed, which may be a check that was not run, so it stays NOT ASSESSED.
            res.codeNotes.forEach {
                val meshCondition = it.startsWith("Wall mesh minima")
                checks += GenericSafetyCheck(
                    name = it,
                    calculated = Double.NaN, limit = Double.NaN, unit = "",
                    passed = false, notAssessed = meshCondition, informational = !meshCondition
                )
            }
        }
        return checks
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
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWallOpeningDrawing(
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
                        // A case the page cannot verify prints no verdict line: the owner's rule keeps assessment-status text
                        // off the page, and the warnings below the drawing state the clause fact (as on the screen).
                        WallOpeningDesign.Status.NOT_ASSESSED -> ""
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
                    fcLabel = if (code == DesignCode.ECP) "f'cu" else "f'c",
                    anchorageAssessed = code == DesignCode.ECP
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
                // PASS and FAIL keep their status row; a case the page cannot verify has no status row (see verdict above).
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
                    safetyChecks = buildSafetyChecks(res, wallLengthMm, openingWidthMm, coverMm, code),
                    isSafe = res.isSafe,
                    drawingBitmap = drawingBitmap,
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

/**
 * One safety-table row per engine warning, flagged by the KIND the engine gave it (never by position or text):
 * FAILURE is a failed row, NOT_ASSESSED a not-assessed row, INFO an informational row. Internal so a test can
 * hold the mapping itself.
 */
internal fun warningRows(res: WallOpeningDesign.Result): List<GenericSafetyCheck> =
    res.warnings.mapIndexed { i, text ->
        val kind = res.warningKindAt(i)
        GenericSafetyCheck(
            name = text,
            calculated = Double.NaN, limit = Double.NaN, unit = "",
            passed = false,
            notAssessed = kind == WallOpeningDesign.WarningKind.NOT_ASSESSED,
            informational = kind == WallOpeningDesign.WarningKind.INFO
        )
    }
