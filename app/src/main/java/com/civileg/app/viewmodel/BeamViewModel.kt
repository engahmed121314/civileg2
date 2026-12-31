package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.BeamPageFields
import com.civileg.app.domain.plan2d.pageFields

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class BeamViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine,
    private val planRepository: com.civileg.app.db.Plan2DRepository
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

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _boqRows = MutableStateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>>(emptyList())
    val boqRows: StateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>> = _boqRows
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

    /**
     * The beam type this project's plan carries, as the fields this page reads.
     *
     * The plan holds the type; the page holds the design. Nothing is designed here and no result is produced: the page
     * fills its own inputs from this and the engineer presses Design, so the number that reaches the engine is the one
     * the page is showing. Null means the plan has no such type - a route that named one this plan does not carry -
     * and the page then opens as it does on its own rather than filling itself from a guess.
     */
    suspend fun planTypeFields(projectId: Long, typeId: String, elementId: Int = -1): BeamPageFields? {
        planElementId = elementId
        val loaded = planRepository.load(projectId)
        if (loaded !is com.civileg.app.db.Plan2DRepository.Load.Loaded) return null
        val state = loaded.state
        // Opened from a placed beam, the element names its type; opened from the type row, the type names itself.
        val element = state.elements.firstOrNull { it.id == elementId }
        val resolvedTypeId = typeId.ifBlank { element?.typeId.orEmpty() }
        val type = state.beamType(resolvedTypeId) ?: return null
        // The span is the grid-line segment the beam was placed on, in metres, and it is the only source for it: the
        // type carries no span of its own. A type opened without an element has no segment, so it has no span, and the
        // page asks for one instead of carrying a length nobody entered.
        val spanMm = element
            ?.takeIf {
                it.kind == com.civileg.app.domain.plan2d.PlanElementKind.BEAM_X ||
                    it.kind == com.civileg.app.domain.plan2d.PlanElementKind.BEAM_Y
            }
            ?.let { state.beamLengthMm(it) }
        return type.pageFields(spanM = spanMm?.takeIf { it > 0.0 }?.div(1000.0))
    }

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
        supportType: CalculatorEngine.SupportType,
        // No default value on the page: null means the engineer has not entered the exposure class, and the engine
        // reports the crack-width check as not run rather than picking a class for them.
        exposureClass: com.civileg.app.domain.calculations.exposure.EcpExposureClass? = null,
        // ECP 4-2-2-1-6 item a keys the web-steel floor to the link steel type. The page passes what the engineer
        // declared; an untouched control is NOT_ENTERED, which keeps the plain-steel floor and the sentence saying
        // the type was not entered.
        linkSteelType: com.civileg.app.domain.calculations.beam.LinkSteelType =
            com.civileg.app.domain.calculations.beam.LinkSteelType.NOT_ENTERED,
        // The bar coating the page collects. Uncoated is what every design used before the selector existed, so it is
        // the default and a caller that does not pass one gets the number it always got.
        coating: com.civileg.app.domain.entities.CoatingType =
            com.civileg.app.domain.entities.CoatingType.UNCOATED
    ) {

        viewModelScope.launch {
            _isLoading.value = true
            _result.value = null
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("width", width)
                InputGuard.positive("height", height)
                InputGuard.positive("span", span)
                InputGuard.nonNegative("deadLoad", deadLoad)
                InputGuard.nonNegative("liveLoad", liveLoad)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("preferredDiameter", preferredDiameter)
                // Store all inputs for PDF export
                lastWidth = width
                lastHeight = height
                lastSpan = span
                lastDeadLoad = deadLoad
                lastLiveLoad = liveLoad
                lastFcu = fcu
                lastFy = fy
                lastSupportType = supportType

                val res = withContext(Dispatchers.Default) { calculatorEngine.designBeam(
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
                    exposureClass = exposureClass,
                    linkSteelType = linkSteelType,
                    coating = coating,
                    autoIncludeSelfWeight = true
                ) }
                
                // Validate results for consistency & dead load logic
                val report = CalculationValidator.validateBeam(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("BEAM", mapOf("width" to width, "depth" to height), deadLoad)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _validationReport.value = report.copy(warnings = combinedWarnings)
                
                _result.value = res
                _boqRows.value = withContext(Dispatchers.Default) { runCatching { BoqEstimator.beamRows(res, "B1") }.getOrDefault(emptyList()) }
                lastSpan = span
                _error.value = null
                _errorMessage.value = null
            } catch (e: Exception) {
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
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

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same beam's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedBeamId: Long = 0L

    /**
     * The placed beam this page was opened on, or -1.
     *
     * Remembered from [planTypeFields] so the save can hand the design it writes back to the plan element it belongs
     * to: the block on the drawing shows that design, and the plan is the only place that knows which block it is.
     */
    private var planElementId: Int = -1

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedBeamId = 0L }
        return savedDesignId to savedBeamId
    }

    fun saveBeam(projectId: Long, name: String, result: CalculatorEngine.BeamResult) {
        viewModelScope.launch {
            try {
                val (designId, beamId) = rowsFor(projectId)
                val rows = repository.saveBeamDesign(
                    projectId, name, result, lastFcu, lastFy, id = designId, detailId = beamId
                )
                savedDesignId = rows.designId
                savedBeamId = rows.detailId
                // The design this page wrote belongs to the block it was opened on. A page opened on its own has no
                // block, and then there is nothing to link.
                if (planElementId >= 0) planRepository.linkDesign(projectId, planElementId, rows.designId)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /** Save this beam as a new record instead of replacing the one this page wrote last. */
    fun saveBeamAsNew(projectId: Long, name: String, result: CalculatorEngine.BeamResult) {
        savedDesignId = 0L
        savedBeamId = 0L
        saveBeam(projectId, name, result)
    }

    /** Standalone DXF sheet for the current beam design (null when no result). */

    /**
     * The beam sheet's review notes: the status line the drawing keeps, and the notes that are report text now.
     *
     * The drawing carries one of these lines (the status) and no more; the rest go to the report's Design Notes
     * section, where the report already has a block, instead of a monospace dump under the sheet (21 Dec rule).
     */
    private fun beamReviewNotes(res: com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamResult): List<String> =
        listOf(
            "REVIEW ONLY - NOT A FABRICATION DETAIL",
            // Three states, not two: a check that failed is a failure; an unfinished review with nothing failed is
            // neither a failure nor a pass, and this line may not say either. The fallback phrase "one or more checks"
            // is gone with the second state - a NOT_SAFE verdict means at least one check ran and did not pass, so
            // there is always a name to print.
            *(when (res.verdict) {
            com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamVerdict.NOT_SAFE -> {
            // One line, structurally bounded: at most three names (each cut to 28 chars), then "and N more".
            val failing = res.safetyChecks.filter { !it.isSafe && !it.notAssessed }.map { it.name.take(28) }
            val shown = failing.take(3).joinToString("; ")
            val more = if (failing.size > 3) " and ${failing.size - 3} more" else ""
            arrayOf("PRELIMINARY - DESIGN FAILS: $shown$more. NOT FOR CONSTRUCTION")
            }
            com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamVerdict.NOT_ESTABLISHED ->
            arrayOf("PRELIMINARY - VERDICT NOT ESTABLISHED: no check failed; the review is not complete. NOT FOR CONSTRUCTION")
            com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamVerdict.SAFE -> emptyArray<String>()
            }),
            *(if (res.codeAcceptanceComplete) emptyArray<String>() else arrayOf("PRELIMINARY: the code acceptance review of this design is incomplete (see the result card)")),
            *((res.shearCodeReview?.unresolved ?: emptyList()).map { "UNRESOLVED: $it" }.toTypedArray()),
            // The design's own cover, not the page's. The sheet draws at res.coverMm and every cut length is the span
            // less that cover, so a sentence naming a different number described a design nobody issued.
            res.coverMm?.let {
                "Cover ${String.format(java.util.Locale.US, "%.0f", it)} mm is the design's own cover, not a verified exposure class"
            } ?: "Cover is not recorded on this design, so the report issues no cut length from it",
            // The bar-values line names the code the beam was designed under: the two-way branch here sent an ACI 318
            // beam to three SBC tables and never named the American code. The sentence is SlabBarDetailing's, which
            // already writes it for all three codes.
            *(if (res.code == DesignCode.ECP) arrayOf(
            com.civileg.app.domain.calculations.beam.BeamSheetBasis.barValuesLine(res.code),
            "Bars drawn straight with the span length less cover; laps added only above the 12 m stock length (assumed)"
            ) else arrayOf(
            com.civileg.app.domain.calculations.beam.BeamSheetBasis.barValuesLine(res.code),
            "Bars drawn straight with the span length less cover; laps added only above the 12 m stock length (assumed); cylinder strength taken as 0.8 fcu (assumption)"
            )),
            *(if (res.bentUp?.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED) arrayOf(
            "Mark 4 bent-up bars: positions from code rules (flexural cut-off, spacing not above d, 45-degree rule); no hook or bend allowance; not in the cut lengths or weights; stirrups not reduced for them"
            ) else emptyArray<String>()),
            "Support zone length from the calc when given, else L/4 (derived)",
            *(if (res.stirrups.spacingIsNominal) arrayOf(
            "Stirrup spacing is NOMINAL MINIMUM DETAILING: the shear demand does not exceed the concrete capacity the code allows without stirrups, so no stirrup was sized for shear and the spacing is the code maximum, not a designed spacing"
            ) else emptyArray<String>()),
            "Cut lengths are PRELIMINARY: bend allowances to be confirmed by the fabricator. Steel cost NOT ISSUED"
            // The engine's English design notes, never its warning list. The warnings are the app's own language -
            // the load-combination line among them - and this sheet is English-only: a fabricator cannot read Arabic
            // prose and the export guard refuses it. The information is not lost: every warning the sheet needs is
            // already in the review notes above, and the engine writes the load combination in English into codeNotes.
            )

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

    /** Why the beam sheet cannot be drawn for the current result, or null when it can. */
    enum class SheetUnavailable { NO_RESULT, NO_BOTTOM_BARS, NO_SPAN, NO_COVER }

    /**
     * The one definition of "no sheet here". The page reads it to say why a sheet is missing, and [buildDxfDrawing]
     * reads it to return null, so the two cannot disagree about whether a sheet exists.
     */
    fun sheetUnavailableReason(): SheetUnavailable? {
        val res = _result.value ?: return SheetUnavailable.NO_RESULT
        if (res.reinforcementBottom.numBars <= 0) return SheetUnavailable.NO_BOTTOM_BARS
        if (res.span <= 0.0) return SheetUnavailable.NO_SPAN
        if (res.coverMm == null) return SheetUnavailable.NO_COVER
        return null
    }

    fun buildDxfDrawing(
        forScreen: Boolean = false,
        part: com.civileg.app.utils.BeamSheetPart = com.civileg.app.utils.BeamSheetPart.ALL,
        sectionCut: com.civileg.app.utils.BeamSectionCut = com.civileg.app.utils.BeamSectionCut.A
    ): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        // What withholds the sheet from a file export is a check that FAILED. A check that could not be assessed -
        // the crack width with no exposure class entered, the review's own open items - is stamped PRELIMINARY on the
        // sheet and printed on the card, and it does not take the drawing away: withholding it told a reader nothing
        // about the open item while it removed the one file they asked for. The beam's page-artifact run found exactly
        // that: no DXF on any beam page, because a field nobody had entered read as a failed design.
        if (!forScreen && res.safetyChecks.any { !it.isSafe && !it.notAssessed }) return null
        // Why no sheet can be drawn, in one place: the page prints the same answer instead of falling back to a
        // second drawing that would be a sheet the export does not have.
        if (sheetUnavailableReason() != null) return null
        // The design's own cover. A record saved before it existed draws no sheet: the results card names coverMm,
        // and a sheet drawn at a cover the design did not use would print cut lengths 10 mm short at each end.
        val designCoverMm = res.coverMm ?: return null
        val supportSpacing = if (res.stirrups.spacingAtSupport > 0.0) res.stirrups.spacingAtSupport else res.stirrups.spacing
        val section = com.civileg.app.utils.ElementDxfDrawings.beamSheet(
            title = "BEAM ${lastSupportType.displayNameEn}",
            widthMm = res.width,
            depthMm = res.depth,
            spanMm = res.span * 1000.0,
            coverMm = designCoverMm,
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
            reviewNotes = beamReviewNotes(res)
        )
        // The beam BBS is not issued (no verified cutting-length basis); say so inside the DXF itself.
        //
        // And the design's state travels in the file, not only on the page: the sheet's status line goes into the DXF
        // header as $PROJECTNAME, and the items the review still has open go on a NOTES layer under the drawing. A DXF
        // is handed to someone who draws from it and never saw the card, and it used to arrive with no mark on it.
        val stateLine = beamReviewNotes(res).firstOrNull {
            it.contains("NOT A FABRICATION DETAIL") || it.contains("NOT FOR CONSTRUCTION") || it.contains("PRELIMINARY")
        }
        val openItems = buildList {
            (res.shearCodeReview?.unresolved ?: emptyList()).forEach { add("UNRESOLVED: $it") }
            res.safetyChecks.filter { it.notAssessed }.forEach { add("NOT ASSESSED: ${it.name}") }
            if (!res.codeAcceptanceComplete) {
                add("PRELIMINARY: the code acceptance review of this design is incomplete - see the result card")
            }
        }
        return com.civileg.app.utils.DxfDrawable { exporter ->
            exporter.headerState = stateLine
            exporter.stateNotes = openItems
            section.exportToDxf(exporter)
        }
    }

    /**
     * Why the DXF is not issued for the current result, in the page's own language, or null when it is issued.
     *
     * The gate is unchanged, and it is not the same rule as the PDF's: a PDF is a review document and is issued for
     * this record, a DXF is a fabrication file and is not. What changes is that the refusal says which field would
     * establish the design - a button that does nothing while the reason is one chip away withholds the reason along
     * with the file.
     */
    fun dxfRefusalMessage(): String? {
        val res = _result.value ?: return null
        if (res.verdict == com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamVerdict.SAFE) return null
        val failing = res.safetyChecks.filter { !it.isSafe && !it.notAssessed }.map { it.name.take(28) }
        if (failing.isNotEmpty()) {
            return com.civileg.app.utils.LocaleHelper.text(
                "لم يُصدر ملف DXF: لم تجتز هذه الفحوص: ${failing.take(3).joinToString("; ")}. عدّل القطاع ثم أعد التصميم.",
                "The DXF is not issued: ${failing.take(3).joinToString("; ")} did not pass. Change the section, then design again."
            )
        }
        val unresolved = res.shearCodeReview?.unresolved ?: emptyList()
        return when {
            unresolved.any { it.startsWith("Link steel type not entered") } -> com.civileg.app.utils.LocaleHelper.text(
                "لم يُصدر ملف DXF: نوع حديد الكانات غير مُدخل. اختره من الصفحة ثم أعد التصميم.",
                "The DXF is not issued: the link steel type is not entered. Choose it on the page, then design again."
            )
            unresolved.isNotEmpty() -> com.civileg.app.utils.LocaleHelper.text(
                "لم يُصدر ملف DXF: مراجعة الكود غير مكتملة. بطاقة النتائج تسرد ما ينقص.",
                "The DXF is not issued: the code review is not complete. The result card lists what is missing."
            )
            else -> com.civileg.app.utils.LocaleHelper.text(
                "لم يُصدر ملف DXF: مراجعة اشتراطات الكود غير مكتملة.",
                "The DXF is not issued: the code acceptance review is not complete."
            )
        }
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        // The same rule as the drawing: a failed check withholds the file, an unassessed one does not. The open
        // items still reach the page - the results card lists them and the sheet is stamped PRELIMINARY - so nothing
        // is being hidden by issuing the drawing here.
        val current = _result.value ?: run { onComplete(null); return }
        if (current.safetyChecks.any { !it.isSafe && !it.notAssessed }) {
            _error.value = dxfRefusalMessage()
            onComplete(null)
            return
        }
        val res = _result.value
        // The design's own fcu and fy, so a bar longer than the 12 m stock is split the way the sheet splits it.
        // A refused record contributes no rows here; the results card names the field it is missing.
        val bbs = if (res != null) {
            runCatching {
                com.civileg.app.domain.calculations.utils.BbsGenerator.generateBeamBbs("B1", res, lastFcu, lastFy)
            }.getOrDefault(emptyList())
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

                // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing(forScreen = true)) ?: pendingDrawingBitmap ?: try {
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
                } catch (e: Exception) { e.printStackTrace(); null }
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
                    "Deflection" to "${String.format("%.2f", res.deflection)} mm",
                    "Allowable Deflection" to "${String.format("%.2f", res.allowableDeflection)} mm",
                    "Utilization" to "${(res.utilizationRatio * 100).toInt()}%",
                    "Concrete Volume" to "${String.format("%.3f", res.concreteVolume)} m³",
                    "Steel Weight (${com.civileg.app.domain.calculations.base.BeamSteelBasis.NOTE})" to "${String.format("%.1f", res.steelWeight)} kg",
                    "Bar Bending Schedule" to beamScheduleNote(res)
                )
                res.shearCodeReview?.unresolved?.forEachIndexed { i, u -> resultsMap["Unresolved code item ${i + 1}"] = u }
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
                            resultsMap["Bent-up bars: anchorage past the support axis"] = "${Math.ceil(bu.anchorageBeyondAxisMm).toInt()} mm still needed (Ld ${"%.0f".format(java.util.Locale.US, bu.anchorageRequiredMm)} mm)" +
                                coatingRow(res.coating)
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
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name, calculated = chk.value,
                        limit = chk.limit, unit = chk.unit, passed = chk.isSafe,
                        // A check that did not run reaches the table as itself. Mapped without this flag it arrived as
                        // passed = false, and the table printed FAIL for a check that never compared anything - directly
                        // under a banner that says no check failed.
                        notAssessed = chk.notAssessed,
                        // A row that states where the section is carries no verdict, and it must not arrive as a
                        // passed row either: it arrives as information.
                        informational = chk.informational,
                        direction = chk.direction
                    )
                }

                // The scope statement the screen no longer prints: this page designs one span on the unredistributed
                // moment, and a scope statement belongs in the report. The PDF is EN-only, so the English twin of the
                // resource is read explicitly instead of whatever locale the UI is in.
                val scopeNoteEn = runCatching {
                    val config = android.content.res.Configuration(context.resources.configuration)
                    config.setLocale(java.util.Locale.ENGLISH)
                    context.createConfigurationContext(config).getString(com.civileg.app.R.string.beam_scope_single_span)
                }.getOrNull()

                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم الكمرة - ${lastSupportType.displayNameAr}",
                    // The validator's findings, in English, in the section the screen's card mirrors:
                    // contradictions first, then the warnings, each with the basis the card prints.
                    designWarnings = ValidationNotes.of(_validationReport.value).english(),
                    // The one-span scope statement, printed under Design Notes where the report already has a block.
                    // Everything the beam sheet no longer prints under itself, as report prose: the sheet carries four
                    // short lines and the report carries the rest (21 Dec rule). The status line stays on the drawing,
                    // so it is dropped here rather than printed twice.
                    designNotes = listOfNotNull(scopeNoteEn) +
                        com.civileg.app.utils.ElementDxfDrawings.beamSheetReportNotes(
                            spanMm = res.span * 1000.0, widthMm = res.width, depthMm = res.depth,
                            coverMm = res.coverMm ?: 0.0,
                            bottomDiaMm = res.reinforcementBottom.diameter.toDouble(), bottomCount = res.reinforcementBottom.numBars,
                            topDiaMm = res.reinforcementTop.diameter.toDouble(), topCount = res.reinforcementTop.numBars,
                            stirrupDiaMm = res.stirrups.diameter.toDouble(), stirrupLegs = res.stirrups.numLegs,
                            supportSpacingMm = if (res.stirrups.spacingAtSupport > 0.0) res.stirrups.spacingAtSupport else res.stirrups.spacing,
                            midSpacingMm = res.stirrups.spacing, supportZoneMm = res.stirrups.condensationZoneLength,
                            code = res.code.name, fyMpa = lastFy, fcuMpa = lastFcu,
                            stirrupSpacingNominal = res.stirrups.spacingIsNominal,
                            coating = res.coating
                        ) + beamReviewNotes(res).drop(1),

                    titleEn = "Beam Design Report - ${lastSupportType.displayNameEn}",
                    subtitle = "Code: $codeName  •  Span=${lastSpan}m, ${res.width}x${res.depth}mm",
                    designType = "Beam (${lastSupportType.displayNameEn})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    // What the design stands on goes above the verdict, not into the notes under it.
                    basis = res.shearCodeReview?.assumptions ?: emptyList(),
                    isSafe = res.isSafe,
                    assessmentPending = !res.codeAcceptanceComplete,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generateBeamBbs("B1", res, lastFcu, lastFy)
                    }.getOrDefault(emptyList()),
                    boqRows = BoqEstimator.beamRows(res, "B1"),
                    drawingBitmap = drawingBitmap,
                    // The drawing the DXF is written from. This call site passed none, so ExportManager wrote the PDF,
                    // skipped the DXF and logged it - the beam's DXF button worked while its report came back without
                    // one. The same drawing the button uses, so the two files cannot differ.
                    drawing = buildDxfDrawing(),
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

    /**
     * The schedule's line on the results card: what the rows cover when the schedule is issued, and which field the
     * saved record is missing when it is refused. A refusal is named here rather than softened, because a beam whose
     * schedule silently did not print is the same defect one row up from a wrong number.
     */
    private fun beamScheduleNote(
        res: com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamResult
    ): String = runCatching {
        val rows = com.civileg.app.domain.calculations.utils.BbsGenerator.generateBeamBbs("B1", res, lastFcu, lastFy)
        "${rows.size} rows. " + com.civileg.app.domain.calculations.utils.BbsGenerator.BEAM_BBS_ALLOWANCES
    }.getOrElse { e ->
        val field = when (e) {
            is com.civileg.app.domain.calculations.utils.BbsGenerator.BeamBbsInputMissing -> e.field
            is com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.TakeoffInputException -> e.reason.message
            else -> e.message ?: "unreadable saved record"
        }
        LocaleHelper.text("الجدول مرفوض: $field", "Schedule refused: $field")
    }

    /**
     * What the coating did to the development length printed beside this row. The engines apply a factor for an
     * epoxy-coated bar and none for a galvanized one, so the sentence says which of the three this number was computed
     * for and, where the coating is what moved it, says so. An uncoated bar needs no explanation: it is the length the
     * code's own formula gives.
     */
    private fun coatingRow(coating: com.civileg.app.domain.entities.CoatingType): String = when (coating) {
        com.civileg.app.domain.entities.CoatingType.UNCOATED -> ", computed for an uncoated bar"
        com.civileg.app.domain.entities.CoatingType.EPOXY_COATED ->
            ", computed for an epoxy-coated bar: the coating is what makes this length longer than the uncoated one"
        com.civileg.app.domain.entities.CoatingType.GALVANIZED ->
            ", computed for a galvanized bar: the app applies no factor for galvanizing, so this is the uncoated length"
    }

}
