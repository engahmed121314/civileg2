package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.utils.CalculationValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class BeamViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.BeamResult?>()
    val result: LiveData<CalculatorEngine.BeamResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    private var lastSpan: Double = 5.0
    private var lastWidth: Double = 250.0
    private var lastHeight: Double = 600.0
    private var lastDeadLoad: Double = 15.0
    private var lastLiveLoad: Double = 10.0
    private var lastFcu: Double = 25.0
    private var lastFy: Double = 360.0
    val solvedFcu: Double get() = lastFcu
    val solvedFy: Double get() = lastFy

    /**
     * Development length (mm) of the bottom bar for the drawing bracket. ECP only: Eq. 4-66/4-67 for a straight
     * deformed bottom bar (eta = 1.0, alpha = 1.0, beta = 0.75), no coating, normalweight concrete, not bundled.
     * Returns 0.0 ("not computed") for SBC/ACI: their formulas need the cylinder strength fc' and the app input is
     * not confirmed to be fc' (the repo's 0.8 x fcu conversion is not from either code).
     */
    fun drawingDevelopmentLengthMm(code: com.civileg.app.domain.entities.DesignCode, dbMm: Double): Double =
        if (code == com.civileg.app.domain.entities.DesignCode.ECP)
            com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(
                lastFcu, lastFy, dbMm, topBarWithMoreThan300mmBelow = false
            ).length
        else 0.0

    /** ECP tension lap at the 1.3 Ld case (As ratio and lapped fraction not available). 0.0 = not computed. */
    fun drawingLapLengthMm(code: com.civileg.app.domain.entities.DesignCode, dbMm: Double): Double {
        val ld = drawingDevelopmentLengthMm(code, dbMm)
        return if (ld > 0.0) com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTensionLap(ld, null, null) else 0.0
    }

    private var lastSupportType: CalculatorEngine.SupportType = CalculatorEngine.SupportType.HINGED_HINGED

    fun clearResult() {
        _result.value = null
        _validationReport.value = null
        _error.value = null
        pendingDrawingBitmap = null
    }

    fun calculateBeamPro(
        width: Double,
        height: Double,
        span: Double,
        deadLoad: Double,
        liveLoad: Double,
        fcu: Double,
        fy: Double,
        preferredDiameter: Int,
        code: DesignCode,
        supportType: CalculatorEngine.SupportType
    ) {
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("preferredDiameter", preferredDiameter)

        viewModelScope.launch {
            _isLoading.value = true
            _result.value = null
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                // Store all inputs for PDF export
                lastWidth = width
                lastHeight = height
                lastSpan = span
                lastDeadLoad = deadLoad
                lastLiveLoad = liveLoad
                lastFcu = fcu
                lastFy = fy
                lastSupportType = supportType

                val res = calculatorEngine.designBeam(
                    width = width,
                    height = height,
                    span = span,
                    fcu = fcu,
                    fy = fy,
                    deadLoad = deadLoad,
                    liveLoad = liveLoad,
                    preferredDiameter = preferredDiameter,
                    code = code,
                    supportType = supportType,
                    autoIncludeSelfWeight = true
                )
                
                // Validate results for consistency & dead load logic
                val report = CalculationValidator.validateBeam(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("BEAM", mapOf("width" to width, "depth" to height), deadLoad)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _validationReport.value = report.copy(warnings = combinedWarnings)
                
                _result.value = res
                lastSpan = span
                _error.value = null
                _errorMessage.value = null
            } catch (e: Exception) {
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun calculateBeam(span: Double, load: Double, fcu: Double, fy: Double, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.ui.defaultDesignCode()) {
        calculateBeamPro(250.0, 600.0, span, load * 0.6, load * 0.4, fcu, fy, 16, code, CalculatorEngine.SupportType.HINGED_HINGED)
    }

    fun saveBeam(projectId: Long, name: String, result: CalculatorEngine.BeamResult) {
        viewModelScope.launch {
            try {
                repository.saveBeamDesign(projectId, name, result, lastSpan, lastFcu, lastFy)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /** Standalone DXF sheet for the current beam design (null when no result). */
    /**
     * The distinct cross-sections the current result can draw. The design gives ONE longitudinal bar set for the whole beam
     * (no curtailment), so the only thing that differs along the span is the stirrup spacing: two sections (support zone and
     * mid-span) when the two spacings differ, otherwise the single designed section.
     */
    fun drawingSectionCuts(): List<com.civileg.app.utils.BeamSectionCut> {
        val res = _result.value ?: return emptyList()
        val sup = res.stirrups.spacingAtSupport
        val hasBent = res.bentUp?.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED
        return if (hasBent || (sup > 0.0 && kotlin.math.abs(sup - res.stirrups.spacing) > 1e-6))
            listOf(com.civileg.app.utils.BeamSectionCut.SUPPORT, com.civileg.app.utils.BeamSectionCut.MID)
        else listOf(com.civileg.app.utils.BeamSectionCut.A)
    }

    fun buildDxfDrawing(
        forScreen: Boolean = false,
        part: com.civileg.app.utils.BeamSheetPart = com.civileg.app.utils.BeamSheetPart.ALL,
        sectionCut: com.civileg.app.utils.BeamSectionCut = com.civileg.app.utils.BeamSectionCut.A
    ): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        // The file export is issued once every numeric check passes. While the code review still lists unresolved
        // items the sheet and the PDF are stamped PRELIMINARY and print that list; they never show a safe status.
        if (!res.isSafe && !forScreen) return null
        if (res.reinforcementBottom.numBars <= 0 || res.span <= 0.0) return null
        val supportSpacing = if (res.stirrups.spacingAtSupport > 0.0) res.stirrups.spacingAtSupport else res.stirrups.spacing
        val section = com.civileg.app.utils.ElementDxfDrawings.beamSheet(
            title = "BEAM ${lastSupportType.displayNameEn}",
            widthMm = res.width,
            depthMm = res.depth,
            spanMm = res.span * 1000.0,
            coverMm = com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.SHEET_COVER_MM,
            bottomDiaMm = res.reinforcementBottom.diameter.toDouble(),
            bottomCount = res.reinforcementBottom.numBars,
            topDiaMm = res.reinforcementTop.diameter.toDouble(),
            topCount = res.reinforcementTop.numBars,
            stirrupDiaMm = res.stirrups.diameter.toDouble(),
            supportSpacingMm = supportSpacing,
            midSpacingMm = res.stirrups.spacing,
            supportZoneMm = res.stirrups.condensationZoneLength,
            fyMpa = lastFy,
            fcuMpa = lastFcu,
            part = part,
            sectionCut = sectionCut,
            supportType = res.supportType,
            stirrupLegs = res.stirrups.numLegs,
            code = res.code.name,
            bentUp = res.bentUp,
            stirrupSpacingNominal = res.stirrups.spacingIsNominal,
            reviewNotes = listOf(
                *(if (res.isSafe) emptyArray<String>() else arrayOf(
                    run {
                        // One line, structurally bounded: at most three names (each cut to 28 chars), then "and N more".
                        val failing = res.safetyChecks.filter { !it.isSafe }.map { it.name.take(28) }
                        val shown = failing.take(3).joinToString("; ").ifBlank { "one or more checks" }
                        val more = if (failing.size > 3) " and ${failing.size - 3} more" else ""
                        "DESIGN FAILS: $shown$more. NOT FOR CONSTRUCTION"
                    }
                )),
                "Cover 50 mm to the stirrup, the page default",
                *(if (res.code == DesignCode.ECP) arrayOf(
                    "Bar values: stirrup 135 deg hook, 4 db bend, extension max(6 db, 75 mm) (SBC 304 Tables 25.3.1 and 25.3.2); laps 1.3 x lb from cube fcu (ECP 203 4-2-5-4-1)"
                ) else arrayOf(
                    "Bar values: stirrup 135 deg hook, 4 db bend, extension max(6 db, 75 mm) (SBC 304 Table 25.3.2); 90 deg hook with 12 db (Table 25.3.1); lap 1.3 ld (Table 25.5.2.1)"
                )),
                "Bars run the span less cover; a lap is added only above the 12 m stock length",
                *(if (res.bentUp?.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED) arrayOf(
                    "Mark 4 bent-up bars: positions from the flexural cut-off, spacing not above d, 45-degree bend; not included in the cut lengths or weights; stirrups not reduced for them"
                ) else emptyArray<String>()),
                "Support zone length from the calc when given, else L/4",
                *(if (res.stirrups.spacingIsNominal) arrayOf(
                    "Stirrup spacing is NOMINAL MINIMUM DETAILING: the shear demand does not exceed the concrete capacity the code allows without stirrups, so no stirrup was sized for shear and the spacing is the code maximum, not a designed spacing"
                ) else emptyArray<String>()),
                "Cut lengths are drawn bar lengths: the fabricator adds the bend allowances and hook extensions"
            ) + res.warnings.filterNot {
                // One language per sheet: the engine's Arabic load-combination warning is dropped. The combination it
                // names already prints on this sheet in English, so the sheet loses no note with it; the engine's
                // English twin of that warning repeats the same words, which is why it is not added back here.
                it.startsWith("\u062a\u0631\u0643\u064a\u0628 \u0627\u0644\u0623\u062d\u0645\u0627\u0644")
            }
        )
        // The beam BBS is not issued (no verified cutting-length basis); the sheet prints the schedule it has.
        return com.civileg.app.utils.DxfDrawable { exporter ->
            section.exportToDxf(exporter)
        }
    }

    /**
     * The deflection lines of the results table: millimetres against their limit when the engine computed both, and
     * the span/depth comparison it actually ran when it did not. A row with zero on both sides and a pass beside it is
     * a comparison that never happened, so that row is not printed.
     */
    private fun deflectionRows(res: CalculatorEngine.BeamResult): Array<Pair<String, String>> {
        if (res.deflection > 0.0 && res.allowableDeflection > 0.0) return arrayOf(
            "Deflection" to "${String.format(java.util.Locale.US, "%.2f", res.deflection)} mm",
            "Allowable Deflection" to "${String.format(java.util.Locale.US, "%.2f", res.allowableDeflection)} mm"
        )
        val row = res.safetyChecks.firstOrNull { it.name.startsWith("Deflection") } ?: return emptyArray()
        if (row.notAssessed) return arrayOf(
            "Deflection" to "did not run: ${row.reason ?: "no reason is recorded"}"
        )
        return arrayOf(
            "Deflection check" to "Ln/t = ${String.format(java.util.Locale.US, "%.1f", row.value)} against the table limit " +
                "${String.format(java.util.Locale.US, "%.1f", row.limit)}: ${if (row.isSafe) "within it" else "below it"}; " +
                "the span/depth rule stands in for a computed deflection"
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        if (_result.value?.isSafe != true) {
            onComplete(null)
            return
        }
        val res = _result.value
        val spanMm = ((if (res != null && res.span > 0) res.span else lastSpan) * 1000.0)
        val bbs = if (res != null) {
            runCatching { com.civileg.app.domain.calculations.utils.BbsGenerator.generateBeamBbs("B1", res, spanMm) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "Beam_${lastSupportType.displayNameEn}",
            scope = viewModelScope,
            bbsEntries = bbs,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val res = _result.value ?: return
        // The PDF mirrors the screen: an unsafe design gets the full report and sheet, stamped PRELIMINARY with the
        // failing checks and the UNSAFE banner (ProfessionalEnglishPdfReporter), instead of no file.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { _isExporting.value = true }
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                // The old NativePdfExporter (android.graphics.pdf + Canvas) was removed:
                // it can SIGSEGV inside Skia with no catchable exception.
                val fileName = "Beam_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, fileName)

                // Same solved-case UDL equilibrium samples as the design screen.
                val maxM = res.appliedMoment
                val maxV = res.appliedShear
                val diagram = com.civileg.app.domain.calculations.utils.BeamUdlDiagram.samples(res.span,res.appliedShear,res.supportType)
                val momentPoints = diagram.map { it.xM to it.momentKnM }
                val shearPoints = diagram.map { it.xM to it.shearKn }

                // Each renderer into its own value. A ?: chain keeps no record of what it skipped, so when all of
                // them came back empty the report could only say "no drawing image was supplied" - which reads as a
                // normal state and tells the engineer to do something he already did. The order and the outputs are
                // unchanged: the DXF render, then the bitmap captured on the element screen, then the PDF generator.
                val dxfBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing(forScreen = true))
                val capturedBitmap = pendingDrawingBitmap
                val pdfBitmap = if (dxfBitmap == null && capturedBitmap == null) try {
                    PdfDrawingGenerator.generateBeamDrawingWithDiagrams(
                        beamWidth = res.width.toDouble(),
                        beamDepth = res.depth.toDouble(),
                        span = lastSpan * 1000.0,
                        mainRebarDia = res.reinforcementBottom.diameter.toDouble(),
                        mainRebarCount = res.reinforcementBottom.numBars,
                        stirrupDia = res.stirrups.diameter.toDouble(),
                        stirrupSpacing = res.stirrups.spacing.toDouble(),
                        cover = 50.0,
                        hasTopSteel = res.reinforcementTop.numBars > 0,
                        topRebarDia = res.reinforcementTop.diameter.toDouble(),
                        topRebarCount = res.reinforcementTop.numBars,
                        momentPoints = momentPoints,
                        shearPoints = shearPoints,
                        maxMoment = maxM,
                        maxShear = maxV,
                        isSafe = res.isSafe
                    )
                } catch (e: com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.TakeoffInputException) {
                    throw e // a beam that cannot be weighed says why; it does not fall back to another drawing
                } catch (e: Exception) { e.printStackTrace(); null } else null
                val drawingBitmap = dxfBitmap ?: capturedBitmap ?: pdfBitmap
                // One fact per renderer, so the drawing section names what produced nothing instead of printing an
                // instruction. The vocabulary is the report's own: a renderer that did not produce an image says so.
                val drawingNotes = when {
                    dxfBitmap != null -> listOf("This drawing was produced by the DXF renderer.")
                    capturedBitmap != null -> listOf(
                        "The DXF renderer produced no drawing image for this beam.",
                        "This drawing was produced by the image captured on the element screen."
                    )
                    pdfBitmap != null -> listOf(
                        "The DXF renderer produced no drawing image for this beam.",
                        "No drawing image was captured on the element screen.",
                        "This drawing was produced by the PDF drawing generator."
                    )
                    else -> listOf(
                        "The DXF renderer produced no drawing image for this beam.",
                        "No drawing image was captured on the element screen.",
                        "The PDF drawing generator produced no drawing image either."
                    )
                }
                pendingDrawingBitmap = null  // consume after use

                val codeName = when(res.code) {
                    DesignCode.ACI -> "ACI 318"
                    DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }

                val inputsMap = mapOf(
                    "Span" to "${lastSpan} m",
                    "Width" to "${res.width} mm",
                    "Depth" to "${res.depth} mm",
                    "Support" to lastSupportType.displayNameEn,
                    "fcu" to "${lastFcu} MPa",
                    "fy" to "${lastFy} MPa",
                    "Dead Load" to "${lastDeadLoad} kN/m",
                    "Live Load" to "${lastLiveLoad} kN/m",
                    "Design Code" to codeName
                )
                // Two millimetre rows only when a deflection in millimetres was computed against a limit. The span/depth
                // rule that stands in for it prints as the comparison it is, so the key/value table never carries a
                // "0.00 mm" against a "0.00 mm" beside a passing design.
                val resultsMap = mutableMapOf(
                    "Max Moment Mu" to "${String.format("%.2f", res.mu)} kN.m",
                    "Max Shear Vu" to "${String.format("%.2f", res.vu)} kN",
                    "Moment Capacity" to "${String.format("%.1f", res.momentCapacity)} kN.m",
                    "Shear Capacity" to "${String.format("%.1f", res.shearCapacity)} kN",
                    "Neutral Axis Depth" to "${String.format("%.1f", res.neutralAxisDepth)} mm",
                    "Steel Ratio" to String.format("%.4f", res.steelRatio),
                    "Bottom Reinforcement" to res.reinforcementBottom.barString,
                    "Top Reinforcement" to res.reinforcementTop.barString,
                    "Stirrups" to res.stirrups.description,
                    *deflectionRows(res),
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    "Steel Weight" to "${String.format("%.1f", res.steelWeight)} kg"
                )
                // The utilisation is the summary block's figure, and the check table carries it per row; printing a
                // third copy in the key/value table is what buried it.
                res.bentUp?.let { bu ->
                    when (bu.status) {
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED -> {
                            resultsMap["Bent-up bars (mark 4)"] = "${bu.bentBars.size} x \u00D8${bu.barDiaMm.toInt()} at ${bu.angleDeg.toInt()} deg; mid-depth crossing " +
                                bu.bentBars.joinToString(", ") { "%.0f".format(java.util.Locale.US, it.midDepthMm) } + " mm from the support axis"
                            val bentEnds = when (bu.ends) {
                                com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH -> "each end"
                                com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY -> "the fixed end"
                                com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE -> "no end"
                            }
                            resultsMap["Bent-up bars: shear carried ($bentEnds)"] = "${"%.1f".format(java.util.Locale.US, bu.shearKn)} kN" +
                                (if (bu.capGoverned) " (code ceiling governs)" else "") + "; ${bu.formula}"
                            resultsMap["Bent-up bars: basis"] = "a detailing choice of this app, not a code requirement (the code asks for shear " +
                                "reinforcement, which the stirrups and the bent bars provide together); positions and the shear value from ${bu.reference}; which end takes " +
                                "the bend is the app's choice"
                            resultsMap["Bent-up bars: anchorage past the support axis"] = "${Math.ceil(bu.anchorageBeyondAxisMm).toInt()} mm still needed (Ld ${"%.0f".format(java.util.Locale.US, bu.anchorageRequiredMm)} mm)"
                            resultsMap["Bent-up bars: stirrups"] = (if (bu.stirrupsReduced)
                                "designed for the shear the bent bars leave: " + "%.0f".format(java.util.Locale.US, bu.stirrupSpacingUsedMm) +
                                    " mm instead of " + "%.0f".format(java.util.Locale.US, bu.stirrupSpacingFullDemandMm) +
                                    " mm, carrying " + "%.1f".format(java.util.Locale.US, bu.stirrupShearKn) + " kN"
                                else "not reduced: the stirrups carry the whole demand and the bent bars are capacity on top of them") +
                                "; 45 deg is a choice of this app, positions follow ${bu.reference}"
                        }
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.NONE_POSSIBLE ->
                            resultsMap["Bent-up bars"] = "none bent: ${bu.reason}"
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.NOT_APPLICABLE ->
                            resultsMap["Bent-up bars"] = bu.reason
                    }
                }
                
                if (res.stirrups.zones.isNotEmpty()) {
                    res.stirrups.zones.forEachIndexed { i, zone ->
                         resultsMap["Distribution Zone ${i+1}"] = "${zone.name}: ${zone.description} [${String.format("%.1f", (zone.endLocation-zone.startLocation)/1000.0)}m]"
                    }
                }
                // Each row carries the clause it was computed against, so the report's one table can print a basis
                // beside every number. The numbers are the engine's; the clause is the one the engine's own notes
                // and CodeReference cite for that check.
                val flexureRef = when (res.code) {
                    DesignCode.ECP -> "ECP 203 4-2-1"
                    DesignCode.ACI -> "ACI 318 22.2.2.4.1"
                    DesignCode.SBC -> "SBC 304 22.3"
                }
                val shearRef = when (res.code) {
                    DesignCode.ECP -> "ECP 203 4-2-2"
                    DesignCode.ACI -> "ACI 318 22.5"
                    DesignCode.SBC -> "SBC 304 22.5"
                }
                val deflectionRef = when (res.code) {
                    DesignCode.ECP -> "ECP 203 4-3"
                    DesignCode.ACI -> "ACI 318 24.2"
                    DesignCode.SBC -> "SBC 304 24.2"
                }
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name, calculated = chk.value,
                        limit = chk.limit, unit = chk.unit, passed = chk.isSafe,
                        reference = when {
                            chk.name.startsWith("Flexure") -> flexureRef
                            chk.name.startsWith("Shear") -> shearRef
                            chk.name.startsWith("Deflection") -> deflectionRef
                            else -> null
                        },
                        direction = chk.direction
                    )
                }

                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم الكمرة - ${lastSupportType.displayNameAr}",
                    // The validator's findings, in English, in the section the screen's card mirrors:
                    // contradictions first, then the warnings, each with the basis the card prints.
                    designWarnings = ValidationNotes.of(_validationReport.value).english(),

                    titleEn = "Beam Design Report - ${lastSupportType.displayNameEn}",
                    // The cover prints the design code on its own row; the subtitle carries the geometry only, in one unit.
                    subtitle = "Span=${lastSpan}m, ${res.width}x${res.depth}mm",
                    designType = "Beam (${lastSupportType.displayNameEn})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    assessmentPending = !res.codeAcceptanceComplete,
                    // The steel basis, then the assumptions this particular case left open. Each basis line names
                    // what a printed number rests on, so a reader who was not in the room can check it. A case that
                    // answered the questions has none, and the sheet prints none.
                    designNotes = listOf(com.civileg.app.domain.calculations.base.BeamSteelBasis.NOTE) +
                        (res.shearCodeReview?.basisNotes ?: emptyList()),
                    calculationSteps = res.calculationSteps,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generateBeamBbs("B1", res, res.span * 1000.0)
                    }.getOrDefault(emptyList()),
                    boqRows = BoqEstimator.beamRows(res, "B1"),
                    drawingBitmap = drawingBitmap,
                    drawingNotes = drawingNotes,
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.TakeoffInputException) {
                // Named reason, in the user's language: the sheet cannot be weighed, and this is what is missing.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _error.value = e.reason.message
                    _errorMessage.value = e.reason.message
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _error.value = "PDF export failed: ${e.message ?: "Unknown error"}"
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message ?: "Unknown error")
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }
}
