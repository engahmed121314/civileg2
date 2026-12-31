package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.HordiPageFields
import com.civileg.app.domain.plan2d.pageFields
import com.civileg.app.ui.DesignCodeStore
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.entities.LoadCombination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.withContext

@HiltViewModel
class HordiSlabViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val planRepository: com.civileg.app.db.Plan2DRepository,
    /** The dispatcher the design runs on. Injected so a test can own the scheduler; production gets the default. */
    @com.civileg.app.di.DesignDispatcher private val designDispatcher: kotlinx.coroutines.CoroutineDispatcher =
        kotlinx.coroutines.Dispatchers.Default
) : ViewModel() {

    /**
     * The hordi type this project's plan carries, as the fields this page reads.
     *
     * The type holds the rib, the two thicknesses, the span, the moment and the shear; the support condition, the
     * loading declaration, the cover and the bond class are not on the plan and stay the engineer's to declare here.
     */
    suspend fun planTypeFields(projectId: Long, typeId: String = "", elementId: Int = -1): HordiPageFields? {
        val loaded = planRepository.load(projectId)
        if (loaded !is com.civileg.app.db.Plan2DRepository.Load.Loaded) return null
        val state = loaded.state
        val resolvedTypeId = typeId.ifBlank { state.elements.firstOrNull { it.id == elementId }?.typeId.orEmpty() }
        val type = state.hordiType(resolvedTypeId) ?: return null
        return type.pageFields()
    }

    private val _result = MutableLiveData<SlabDesignResult?>()
    val result: LiveData<SlabDesignResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    // Store last input for PDF export
    private val calculatedCase = com.civileg.app.domain.calculations.utils.CalculatedCaseState<HordiSlabInputParams, SlabDesignResult>()
    val calculatedInput: HordiSlabInputParams? get() = calculatedCase.snapshot?.input
    private var activeCalculation: kotlinx.coroutines.Job? = null

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    private var pendingDrawingBitmap: Pair<com.civileg.app.domain.calculations.utils.CalculatedCaseState.Snapshot<HordiSlabInputParams, SlabDesignResult>, Bitmap>? = null

    fun currentSnapshot() = calculatedCase.snapshot

    fun acceptDrawingCapture(
        snapshot: com.civileg.app.domain.calculations.utils.CalculatedCaseState.Snapshot<HordiSlabInputParams, SlabDesignResult>?,
        bitmap: Bitmap?
    ): Boolean {
        if (snapshot == null || snapshot !== calculatedCase.snapshot) return false
        pendingDrawingBitmap = bitmap?.let { snapshot to it }
        return true
    }


    /**
     * Main calculation entry point for Hordi/ribbed slab design.
     */
    fun calculateHordiSlab(
        fcu: Double,              // MPa
        fy: Double,               // MPa
        ribWidth: Double,         // mm
        ribSpacing: Double,       // mm (center-to-center)
        totalThickness: Double,   // mm
        toppingThickness: Double, // mm
        span: Double,             // mm
        designMoment: Double,     // kN.m/rib
        designShear: Double,      // kN/rib
        loadCombination: LoadCombination,
        designCode: String = "ECP",
        coverMm: Double = 25.0,
        barBondClass: com.civileg.app.domain.entities.BarBondClass = com.civileg.app.domain.entities.BarBondClass.UNKNOWN,
        supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
        loadingApplicability: com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability =
            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED,
        detailCase: com.civileg.app.domain.calculations.utils.JoistDetailCase = com.civileg.app.domain.calculations.utils.JoistDetailCase()
    ) {
        clearResult()
        val ticket = calculatedCase.begin()
        activeCalculation = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("ribWidth", ribWidth)
                InputGuard.positive("ribSpacing", ribSpacing)
                InputGuard.positive("totalThickness", totalThickness)
                InputGuard.positive("toppingThickness", toppingThickness)
                InputGuard.positive("span", span)
                InputGuard.nonNegative("designMoment", designMoment)
                InputGuard.nonNegative("designShear", designShear)
                require(!coverMm.isNaN()) { LocaleHelper.text("أدخل الغطاء الفعلي لأبعد تسليح (مم)، من 10 إلى 75", "Enter the actual cover to the outermost reinforcement (mm), 10 to 75") }
                InputGuard.inRange("cover", coverMm, 10.0, 75.0)
                // The demand on this page is typed and the page collects no loads, so it reports what the typed
                // demand implies and refuses one the member cannot carry. The self-weight floor is applied only where
                // the support condition fixes the shape of the demand; see HordiDemandBasis for why the other
                // conditions are left alone rather than guessed at.
                val demandBasis = com.civileg.app.domain.calculations.utils.HordiDemandBasis.of(
                    ribWidthMm = ribWidth, ribSpacingMm = ribSpacing,
                    totalThicknessMm = totalThickness, toppingThicknessMm = toppingThickness,
                    spanMm = span, momentKnMPerRib = designMoment, shearKnPerRib = designShear,
                    support = supportCondition
                )
                require(!demandBasis.refused) { LocaleHelper.text(demandBasis.refusalAr, demandBasis.refusalEn) }
                val bindingConflicts = com.civileg.app.domain.calculations.utils.HordiCaseBinding.conflicts(
                    detailCase, span, designMoment, designShear, coverMm)
                require(bindingConflicts.isEmpty()) { bindingConflicts.joinToString("; ") }
                val code = runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCodeStore.current())
                val input = HordiSlabInputParams(
                    fcu = fcu, fy = fy, ribWidth = ribWidth, ribSpacing = ribSpacing,
                    totalThickness = totalThickness, toppingThickness = toppingThickness,
                    span = span, designMoment = designMoment, designShear = designShear,
                    loadCombination = loadCombination, designCode = designCode, coverMm = coverMm, barBondClass = barBondClass, supportCondition = supportCondition, loadingApplicability = loadingApplicability, detailCase = detailCase
                )

                if (input.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025) {
                    val geometry = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.geometry(
                        ribWidth, ribSpacing, totalThickness, toppingThickness
                    )
                    require(geometry.all { it.passed }) {
                        geometry.filterNot { it.passed }.joinToString("; ") { "${it.clause}: ${it.requirement}" }
                    }
                }
                if (input.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025) {
                    com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.review(
                        detailCase, fcu, fy, ribWidth, ribSpacing, totalThickness, toppingThickness
                    )
                }
                // ONE input path for bar sizes: the joist review card's link and main diameters feed the engine too.
                // Entered diameters apply even while the seismic choice (and with it the detailing review block)
                // is unanswered; the detailing block's own copy is the fallback for cases built without it.
                // When the card leaves one empty or zero, the interface default is used and the result says so.
                val cardLink = detailCase.enteredLinkDiameterMm?.takeIf { it.isFinite() && it > 0.0 }
                    ?: detailCase.detailing?.linkDiameterMm?.takeIf { it.isFinite() && it > 0.0 }
                val cardMain = detailCase.enteredMainBarDiameterMm?.takeIf { it > 0 }?.toDouble()
                    ?: detailCase.detailing?.mainBarDiameterMm?.takeIf { it > 0 }?.toDouble()
                val linkDia = cardLink ?: HordiSlabDesign.DEFAULT_LINK_DIA_MM
                val mainDia = cardMain ?: HordiSlabDesign.DEFAULT_MAIN_BAR_DIA_MM
                val diaNote = "Bar sizes used by the calculation: link ${linkDia.toInt()} mm " +
                    (if (cardLink != null) "(joist review input)" else "(default, no link diameter entered)") +
                    ", main bar ${mainDia.toInt()} mm " +
                    (if (cardMain != null) "(joist review input)" else "(default, no main bar diameter entered)")
                val designer: HordiSlabDesign = CalculationFactory.getHordiSlabDesign(code)
                val result = withContext(designDispatcher) { designer.designHordiSlab(
                    fcu = fcu,
                    fy = fy,
                    ribWidth = ribWidth,
                    ribSpacing = ribSpacing,
                    totalThickness = totalThickness,
                    toppingThickness = toppingThickness,
                    span = span,
                    designMoment = designMoment,
                    designShear = designShear,
                    loadCombination = loadCombination,
                    coverMm = coverMm,
                    linkDiaMm = linkDia,
                    mainBarDiaMm = mainDia,
                    barBondClass = barBondClass,
                    supportCondition = supportCondition,
                    loadingApplicability = loadingApplicability
                ) }
                val demandNote = LocaleHelper.text(demandBasis.noteAr, demandBasis.noteEn)
                val frozenResult = result.copy(warnings = result.warnings.toList(), codeNotes = result.codeNotes.toList() + diaNote + demandNote)
                if (calculatedCase.complete(ticket, input, frozenResult)) _result.value = frozenResult
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (calculatedCase.isCurrent(ticket)) _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
            } finally {
                if (calculatedCase.isCurrent(ticket)) _isLoading.value = false
            }
        }
    }

    /**
     * Export results to PDF report.
     */
    /**
     * Why this page has no sheet to hand over, or null when it has one.
     *
     * The builder below returns null from four places and used to say nothing at any of them: the button was enabled,
     * the press produced no file, and the artifact could only report that no .dxf appeared. Each of the four is a
     * different truth and the page now names it - a sheet that cannot be drawn is an answer, a silent null is not.
     */
    fun dxfUnavailableReason(): String? {
        val snapshot = calculatedCase.snapshot ?: return "no sheet yet: no case has been calculated on this page"
        // The panel's rib count is asked for before the schedule, because a case that states no count has no schedule
        // either - the review lists the count as a missing input - and "no adopted schedule" would name the symptom
        // while the count is the missing fact. This is also the check that replaced a one-rib strip drawn for a panel
        // whose count was never stated.
        val ribs = snapshot.input.detailCase.actualRibCount
        if (ribs == null || ribs <= 0) {
            return "no sheet for this case: the panel's rib count is not stated, so the sheet cannot draw the member's " +
                "width. It used to draw one rib in its place, which is a panel the member is not"
        }
        if (scheduleFor(snapshot) == null) {
            return "no sheet for this case: it has no adopted main-bar schedule. The sheet draws the bars the case " +
                "adopted, and a case that has not adopted any has nothing to draw"
        }
        val det = snapshot.input.detailCase.detailing ?: return "no sheet for this case: its detailing carries no bars"
        if (det.barsPerRib <= 0 || det.mainBarDiameterMm <= 0) {
            return "no sheet for this case: its detailing has no main bars per rib, so the rib section would be drawn empty"
        }
        return null
    }

    /** Standalone DXF sheet for the current hordi slab design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        if (dxfUnavailableReason() != null) return null
        val snapshot = calculatedCase.snapshot ?: return null
        val p = snapshot.input
        val det = p.detailCase.detailing ?: return null
        val span = p.detailCase.clearSpanMm ?: p.span
        // The sheet draws the member's own panel, not a capped version of it. The count that used to sit here was
        // capped at 12, so a 14-rib panel was drawn and titled as 12 ribs while the quantity beside it counted 14, and
        // nothing on the sheet said the count had been cut. The cap was not protecting a drawable width either: this
        // sheet carries no paper frame, so a wide panel makes a wide drawing rather than a smaller one. A case that
        // states no count has no sheet, and dxfUnavailableReason names that.
        val ribs = p.detailCase.actualRibCount ?: return null
        return com.civileg.app.utils.ElementDxfDrawings.ribSheet(
            title = "HORDI SLAB",
            lxMm = span, lyMm = ribs * p.ribSpacing,
            ribSpacingMm = p.ribSpacing, ribWidthMm = p.ribWidth,
            ribHeightMm = p.totalThickness - p.toppingThickness,
            toppingMm = p.toppingThickness, solidHeadMm = 0.0, columnMm = 0.0,
            coverMm = det.coverToLinkOutsideMm,
            bottomDiaMm = det.mainBarDiameterMm.toDouble(), bottomCount = det.barsPerRib,
            stirrupDiaMm = det.linkDiameterMm, stirrupSpacingMm = 0.0,
            code = if (p.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025)
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP else com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI,
            fyMpa = p.fy, fcuMpa = p.fcu,
            reviewNotes = listOf("Bars are the case's adopted main bars (diameter and count per rib), read as input; link spacing is not computed, so no links are drawn"),
            oneWay = true, ribCount = ribs,
            warnings = com.civileg.app.domain.calculations.exportWarnings(snapshot.result.warnings, snapshot.result.warningsEn)
        )
    }

    /** Explicit main-bar-body review takeoff, not a complete adopted layout. */
    private fun scheduleFor(snapshot: com.civileg.app.domain.calculations.utils.CalculatedCaseState.Snapshot<HordiSlabInputParams, SlabDesignResult>): com.civileg.app.domain.calculations.utils.AdoptedReinforcementSchedule? {
        val p = snapshot.input
        val caseReview = if (p.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025)
            com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.review(
                p.detailCase, p.fcu, p.fy, p.ribWidth, p.ribSpacing, p.totalThickness, p.toppingThickness
            ) else null
        // Never issue adopted body quantities from a failed section/shear case.
        if (p.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025 &&
            (caseReview == null || !com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.permitsPartialBodyTakeoff(caseReview))) return null
        val specific = caseReview?.section
        val source = specific?.let { check ->
            snapshot.result.copy(requiredReinforcement = requireNotNull(check.requiredAreaWithMinimumMm2),
                providedReinforcement = check.providedAreaMm2,
                barDiameter = requireNotNull(p.detailCase.detailing).mainBarDiameterMm.toDouble(),
                isSafe = check.sectionPasses && caseReview.shearDemandWithinConcreteThreshold == true)
        } ?: snapshot.result
        return com.civileg.app.domain.calculations.utils.HordiReviewTakeoff.schedule(
            source, p.designCode, p.span, p.ribSpacing, p.coverMm
        )
    }

    fun reviewSchedule() = calculatedCase.snapshot?.let { scheduleFor(it) }

    /**
     * One verdict per page. A failed computed check outranks any "incomplete"
     * label: FAIL when the engine flag is false or the ECP section / shear
     * threshold check fails; otherwise INCOMPLETE (detailing not adopted).
     */
    fun verdictFailReasons(): List<String> {
        val res = calculatedCase.snapshot?.result ?: return emptyList()
        val review = codeSpecificReview()
        val extra = com.civileg.app.domain.calculations.utils.HordiVerdict.reviewFailures(review)
        return com.civileg.app.domain.calculations.utils.HordiVerdict.classify(res, extra).failReasons
    }

    /** Inputs/conditions still missing for an acceptance (shown on the INCOMPLETE card). */
    fun missingForAcceptance(): List<String> {
        val res = calculatedCase.snapshot?.result ?: return emptyList()
        return com.civileg.app.domain.calculations.utils.HordiVerdict.classify(res).inputsNeeded
    }

    fun codeSpecificReview(): com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.Result? {
        val p = calculatedInput ?: return null
        if (p.referenceBasis != com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025) return null
        return com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.review(
            p.detailCase, p.fcu, p.fy, p.ribWidth, p.ribSpacing, p.totalThickness, p.toppingThickness
        )
    }

    private fun panelBottomTakeoffFor(p: HordiSlabInputParams): com.civileg.app.domain.calculations.ecp.ECP2020JoistBottomTakeoff.Result? {
        if (p.referenceBasis != com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025) return null
        return com.civileg.app.domain.calculations.ecp.ECP2020JoistBottomTakeoff.build(
            p.detailCase, p.fcu, p.fy, p.ribWidth, p.ribSpacing, p.totalThickness, p.toppingThickness
        )
    }

    fun panelBottomTakeoff() = calculatedInput?.let { panelBottomTakeoffFor(it) }
    fun panelBottomEntries() = panelBottomTakeoff()?.schedule?.let {
        com.civileg.app.domain.calculations.utils.BbsGenerator.fromAdoptedSchedule("HP", it)
    }.orEmpty()

    fun reviewBbsEntries() = reviewSchedule()?.let {
        com.civileg.app.domain.calculations.utils.BbsGenerator.fromAdoptedSchedule("H1", it)
    }.orEmpty()

    fun reviewBoqRows(): List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow> {
        val snapshot = calculatedCase.snapshot ?: return emptyList()
        val p = snapshot.input
        return com.civileg.app.domain.calculations.utils.BoqEstimator.hordiReviewRows(
            p.span, p.totalThickness, p.toppingThickness, p.ribWidth, p.ribSpacing,
            reviewSchedule()?.totalWeightKg, panelBottomTakeoff()?.schedule?.totalWeightKg,
            // The rib count the user entered, so a one-rib figure can be printed as the member total it makes.
            ribCount = p.detailCase.actualRibCount
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        // A refusal said out loud, in the words the page prints beside the disabled button.
        dxfUnavailableReason()?.let { reason ->
            android.util.Log.i("HordiSlabViewModel", "DXF export refused: $reason")
            onComplete(null)
            return
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "HordiSlab",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(
        context: Context,
        onComplete: (File?) -> Unit
    ) {
        val snapshot = calculatedCase.snapshot ?: return
        val res = snapshot.result
        val params = snapshot.input
        val capturedDrawing = pendingDrawingBitmap?.takeIf { it.first === snapshot }?.second
        pendingDrawingBitmap = null
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.withContext(Dispatchers.Main) { _isExporting.value = true }
            try {
                val fileName = "HordiSlab_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Rib Width" to "${params.ribWidth} mm",
                    "Rib Spacing" to "${params.ribSpacing} mm",
                    "Total Thickness" to "${params.totalThickness} mm",
                    "Topping Thickness" to "${params.toppingThickness} mm",
                    "Clear Span Between Support Faces" to "${params.span / 1000.0} m",
                    "Design Moment" to "${"%.2f".format(params.designMoment)} kN.m/rib",
                    "Design Shear" to "${"%.2f".format(params.designShear)} kN/rib",
                    "f'cu" to "${params.fcu} MPa",
                    "fy" to "${params.fy} MPa",
                    "Load Combination" to params.loadCombination.description,
                    "Selected Reference Basis" to params.referenceBasis.edition
                )

                // Every basis now computes its own concrete shear capacity from its own code text, so the shear row
                // and the utilization row print for every selection and no row stands in for a check that never ran.
                val resultsMap: Map<String, String> = buildMap {
                    put("Required As", com.civileg.app.utils.DesignNumberFormat.areaMm2(res.requiredReinforcement, 2))
                    put("Provided As", "${"%.2f".format(res.providedReinforcement)} mm²")
                    put("Bar Diameter", "${res.barDiameter} mm")
                    put("Rib Pitch (not bar spacing)", "${params.ribSpacing} mm")
                    put("Min Thickness", "${res.minThickness} mm")
                    put("Shear Capacity (concrete only)", "${"%.1f".format(res.shearCapacity)} kN")
                    put("Utilization", com.civileg.app.domain.calculations.utils.UtilizationDisplay.displayRatio(res)?.let { com.civileg.app.utils.DesignNumberFormat.percent(it, 1) } ?: ("n/a - a check failed (see Verdict): " + (com.civileg.app.domain.calculations.utils.UtilizationDisplay.markerCheckName(res) ?: "check not named by the engine")))
                    put("Engine Check", if (verdictFailReasons().isEmpty()) "PASS" else "FAIL")
                    put("Detailing Status", com.civileg.app.domain.calculations.utils.HordiReviewTakeoff.LIMITATION)
                    put("Verdict", if (verdictFailReasons().isEmpty()) "INCOMPLETE - adopted detailing not issued" else "FAIL - " + verdictFailReasons().joinToString("; "))
                }

                val specificReview = if (params.referenceBasis == com.civileg.app.domain.calculations.utils.RcReferenceBasis.ECP_2025)
                    com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.review(params.detailCase,
                        params.fcu, params.fy, params.ribWidth, params.ribSpacing, params.totalThickness, params.toppingThickness)
                    else null
                val partialPanelBottom = panelBottomTakeoffFor(params)
                val mainBodySchedule = scheduleFor(snapshot)
                val reviewInputRows = mapOf(
                    "Actual Rib Count" to (params.detailCase.actualRibCount?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Actual panel rib count")),
                    "Effective Flange Width" to (params.detailCase.effectiveFlangeWidthMm?.let { "$it mm, explicit input, code-width validation pending" } ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Effective flange width and its code basis")),
                    "Left Support Input" to (params.detailCase.leftSupport?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Left support condition, material, width, moment and anchorage space")),
                    "Right Support Input" to (params.detailCase.rightSupport?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Right support condition, material, width, moment and anchorage space")),
                    "Load Decomposition Input" to (params.detailCase.loadBasis?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Dead/live load decomposition and ultimate/service demand")),
                    "Serviceability Input" to (params.detailCase.serviceability?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Exposure, sustained loading, duration and partition sensitivity")),
                    "Detailing Input" to (params.detailCase.detailing?.toString() ?: com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.missingRow("Actual cover, link/main bars, aggregate, stock length, seismic and solid zones")),
                    "Quantity Basis" to if (partialPanelBottom?.schedule != null)
                        "PARTIAL PANEL bottom straight bars with full straight development; concrete separately per periodic 1 m width, NOT same basis"
                        else "If issued: straight bodies over clear span for ONE RIB, no anchorage; concrete separately per periodic 1 m width",
                    "Main-Body Bar Source" to when {
                        specificReview != null && mainBodySchedule != null -> "Explicit case main-bar diameter/count, partial body review only"
                        specificReview != null -> "WITHHELD: explicit ECP case is incomplete, unsupported or failed section/shear checks; no legacy-bar fallback"
                        else -> "Engine adopted diameter/count"
                    }
                )
                fun reviewNumber(value: Double) = String.format(java.util.Locale.US, "%.2f", value)
                val specificRows = specificReview?.let { review -> buildMap<String, String> {
                    put("ECP Review Scope", "Partial case review only. No construction approval")
                    put("Unverified Design Requirements", review.limitations)
                    put("Missing Case Inputs", com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.annotateAll(review.missingInputs).ifBlank { "None in input contract" })
                    put("Unsupported Case Conditions", review.unsupported.joinToString("; ").ifBlank { "None in bounded strategy" })
                    review.section?.let { check ->
                        put("ECP2020 Section Required Area incl Minimum", check.requiredAreaWithMinimumMm2?.let { "${reviewNumber(it)} mm2" } ?: "No singly reinforced solution")
                        put("ECP2020 Section Provided Area", "${reviewNumber(check.providedAreaMm2)} mm2")
                        put("ECP2020 Section Check ONLY", if (check.sectionPasses) "PASS - not full design" else "FAIL")
                        put("ECP2020 Effective Depth", "${reviewNumber(check.effectiveDepthMm)} mm")
                    }
                    review.concreteOnlyShearKn?.let { put("ECP2020 Concrete-only Threshold", "${reviewNumber(it)} kN") }
                    review.shearDemandWithinConcreteThreshold?.let { put("ECP2020 Shear Threshold Check", it.toString()) }
                    review.bottomStraightDevelopmentMm?.let { put("ECP2020 Straight Bottom Development", "${reviewNumber(it)} mm") }
                    review.leftAnchorageFits?.let { put("Left Straight Anchorage Fits", it.toString()) }
                    review.rightAnchorageFits?.let { put("Right Straight Anchorage Fits", it.toString()) }
                    review.effectiveSpanMm?.let { put("ECP2020 Simple Rib Effective Span", "${reviewNumber(it)} mm, total slab thickness and support center cap; demand not reanalysed") }
                    review.crossRibsRequired?.let { put("Cross Ribs Required - NOT DESIGNED", it.toString()) }
                    review.crossRibMinimums?.let { minimum ->
                        put("Cross-rib Minimum Section ONLY, 6-2-2-2", "Web >= ${reviewNumber(minimum.minimumWebWidthMm)} mm; total depth >= ${reviewNumber(minimum.minimumTotalDepthMm)} mm")
                        put("Cross-rib Minimum Bottom Steel ONLY", "As >= ${reviewNumber(minimum.minimumBottomAreaMm2)} mm2, main-rib provided area; not a bar design")
                        put("Cross-rib Top Steel Rule", "As top >= 0.5 x ACTUAL cross-rib bottom As. Demand, bars, positions and anchorage not designed or included in quantities")
                    }
                } }.orEmpty()

                val safetyChecks = emptyList<GenericSafetyCheck>()

                // No generated substitute for a missing real capture.
                val drawingBitmap = capturedDrawing

                val bbsEntries = mainBodySchedule?.let {
                    com.civileg.app.domain.calculations.utils.BbsGenerator.fromAdoptedSchedule("H1", it)
                }.orEmpty()
                val partialPanelEntries = partialPanelBottom?.schedule?.let {
                    com.civileg.app.domain.calculations.utils.BbsGenerator.fromAdoptedSchedule("HP", it)
                }.orEmpty()
                val mainBodiesWeightKg = bbsEntries.takeIf { it.isNotEmpty() }?.sumOf { it.totalWeightKg }

                val codeName = params.referenceBasis.edition
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "",
                    titleEn = if (verdictFailReasons().isEmpty()) "Hordi Slab Calculation Review - Incomplete Detailing" else "Hordi Slab Calculation Review - FAILED CHECKS",
                    subtitle = "Code: $codeName | Span=${params.span/1000.0}m",
                    designType = "Hordi Slab",
                    inputs = inputsMap + reviewInputRows,
                    results = resultsMap + specificRows + mapOf(
                        "Partial Panel Bottom Steel Status" to (partialPanelBottom?.reasons?.joinToString("; ")?.ifBlank {
                            com.civileg.app.domain.calculations.ecp.ECP2020JoistBottomTakeoff.LIMITATION
                        } ?: "Not available for selected reference"),
                        "Schedule Basis" to when {
                            partialPanelEntries.isNotEmpty() -> "PARTIAL PANEL BOTTOM BARS ONLY, includes straight development. All other steel omitted. Concrete remains periodic 1m."
                            bbsEntries.isNotEmpty() -> "ONE RIB straight bodies only, no anchorage. Concrete remains periodic 1m."
                            else -> "NO STEEL SCHEDULE ISSUED. Concrete-only review quantity remains periodic 1m."
                        }
                    ),
                    safetyChecks = safetyChecks,
                    isSafe = false,
                    incompleteReview = true,
                    bbsEntries = partialPanelEntries.ifEmpty { bbsEntries },
                    boqRows = com.civileg.app.domain.calculations.utils.BoqEstimator.hordiReviewRows(
                        params.span, params.totalThickness, params.toppingThickness,
                        params.ribWidth, params.ribSpacing, mainBodiesWeightKg, partialPanelBottom?.schedule?.totalWeightKg
                    ),
                    drawingBitmap = drawingBitmap,
                    // The page draws a sheet, and the report was handed a screen capture in its place: the same buildDxfDrawing()
                    // the DXF control exports is what belongs on the paper. Passing it here is the whole change - the sheet was
                    // already produced one button away and the report never asked for it.
                    drawing = buildDxfDrawing(),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: SlabDesignResult carries no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _error.value = "PDF export failed: ${e.message}"
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    /** Why a page asked for the displayed result to go. It decides behaviour, not text: see [clearResult]. */
    enum class CancelReason { FIELD_EDIT, NEW_DESIGN, LEFT_PAGE }

    fun clearResult(reason: CancelReason? = null) {
        // A field edit is not a reason to throw away a design that is already running. The user pressed design and
        // that design is the answer to the press, computed for the inputs it was given; cancelling it here is what
        // left the page with nothing at all - no result, no error, no message - whenever a keystroke or a pick landed
        // during a calculation. The displayed result is still cleared, so nothing stale sits beside new inputs, and
        // the running calculation publishes with the inputs it was actually computed for.
        if (reason == CancelReason.FIELD_EDIT && activeCalculation != null) {
            _result.value = null
            _error.value = null
            return
        }
        activeCalculation?.cancel()
        activeCalculation = null
        calculatedCase.invalidate()
        pendingDrawingBitmap = null
        _result.value = null
        _isLoading.value = false
        _error.value = null
    }

    fun saveDesign(projectId: Long, name: String) {
        // The current storage schema cannot preserve an explicit review-only
        // quantity basis. Do not persist partial steel as a completed design.
        _error.value = "Save is unavailable until the adopted detailing and quantity basis can be preserved"
    }

    /**
     * Helper data class to store input parameters for PDF export.
     */
    data class HordiSlabInputParams(
        val fcu: Double,
        val fy: Double,
        val ribWidth: Double,
        val ribSpacing: Double,
        val totalThickness: Double,
        val toppingThickness: Double,
        val span: Double,
        val designMoment: Double,
        val designShear: Double,
        val loadCombination: LoadCombination,
        val designCode: String,
        val coverMm: Double = 25.0,
        val barBondClass: com.civileg.app.domain.entities.BarBondClass = com.civileg.app.domain.entities.BarBondClass.UNKNOWN,
        val supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
        val loadingApplicability: com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability =
            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED,
        val detailCase: com.civileg.app.domain.calculations.utils.JoistDetailCase = com.civileg.app.domain.calculations.utils.JoistDetailCase(),
        val referenceBasis: com.civileg.app.domain.calculations.utils.RcReferenceBasis =
            com.civileg.app.domain.calculations.utils.RcReferenceBasis.forCode(designCode)
    )
}
