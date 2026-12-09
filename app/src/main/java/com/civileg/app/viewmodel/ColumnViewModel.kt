package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpCarbonationCondition
import com.civileg.app.domain.calculations.exposure.CoverInputMissing
import com.civileg.app.domain.calculations.exposure.CoverInputsOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpCoverInputs
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.utils.SettingsManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import android.graphics.Bitmap
import javax.inject.Inject
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FieldSpec

data class ColumnUiState(
    val width: String = "300",
    val depth: String = "300",
    val height: String = "3.0",
    val fcu: String = "25",
    val fy: String = "400",
    /** Service (unfactored) dead and live loads in kN. The selected code's own combination turns them into Pu. */
    val deadLoad: String = "600",
    val liveLoad: String = "250",
    /** Service (unfactored) moments from dead and live load, kN.m, factored with the same gammas as the axial load. */
    val mxD: String = "0",
    val mxL: String = "0",
    val myD: String = "0",
    val myL: String = "0",
    val isSeismic: Boolean = false,
    /**
     * ECP slenderness inputs. Both are REQUIRED for the slenderness row to be assessed: there is no default, because a
     * default bracing condition or end restraint is a design decision taken for the engineer. Blank means the page has
     * not been told, so the row reads not assessed and names what is missing; every other check still runs.
     */
    val bracing: String = "",
    val endCondition: String = "",
    /**
     * Inclination of the member from vertical, in degrees. "0" is a vertical column. For an inclined member the axial load
     * on this page is the VERTICAL load and the height is the VERTICAL clear height: the engine resolves both onto the axis
     * and prints what the inclination did.
     */
    val inclinationDeg: String = "0",
    /** Which way the member leans: true leans against the horizontal direction of the frame. */
    val leanAgainstH: Boolean = false,
    /**
     * Horizontal force at the top of the member, kN, positive towards the frame's horizontal direction. On a vertical
     * column it is the shear on the section; on an inclined one it acts in the plane of lean, so the engine takes
     * H·cos(theta) into the section shear and s·H·sin(theta) off the axial force. "0" leaves the design as it was.
     */
    val horizontalKn: String = "0",
    /**
     * The engineer's own effective length out of plane, mm, as typed. Blank is the page's stated assumption, k = 1.0 out
     * of plane so He is the clear height; it is not defaulted to a number because a default nobody can see is a decision
     * taken for the engineer, and this one is printed instead.
     */
    val outOfPlaneHeMm: String = "",
    val isCircular: Boolean = false,              // FIX: support circular columns
    val connectedSlab: String = "SOLID",          // FIX: slab type for K-factor
    val hasCap: Boolean = false,                  // FIX: column capital
    val designCode: DesignCode = DesignCode.ECP,
    val loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
    /**
     * ECP 203 Table 4-11 exposure class of the tension surface, 1 to 4. Null means the page has not been
     * answered: there is no default, because a cover read from a class nobody chose is a fabricated input, and on a
     * cover it stays silent because 40 mm looks plausible.
     */
    val exposureClass: EcpExposureClass? = null,
    /**
     * ECP 203 Table 2-21 environmental condition: the durability floor of clause 2-4-3-2-7, which the Table 4-13
     * cover is compared against. Null means the page has not been answered.
     */
    val durabilityCondition: EcpCarbonationCondition? = null,
    val preferredDiameter: String = "16",
    val manualNumBars: String = "",
    val autoOptimize: Boolean = true,
    val result: CalculatorEngine.ColumnResult? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList(),
    /** Why the design is held back for its cover inputs, or null. The screen prints it in the user's language. */
    val coverRefusal: CoverRefusal? = null,
    val validationReport: CalculationValidator.ValidationReport? = null,
    /** Outcome of the last Design attempt; the screen anchors each issue to its field. */
    val validation: com.civileg.app.domain.validation.ValidationResult? = null,
    /** Bumped on every failed attempt so the screen re-focuses even when the issue list is equal. */
    val validationTick: Int = 0,
    /** Parsed inputs, code, combination and adjusted Pu that [result] was solved with. Drives ALL outputs. */
    val snapshot: ColumnCalcSnapshot? = null,
    /** Diameter/count relationship for the bars shown (ColumnBarFit): fit, spacing, steel ratio, exact field errors. */
    val rebarFit: com.civileg.app.domain.calculations.column.ColumnBarFit.Fit? = null,
    /** What the last Economic / Safer choice picked and why, or the reason none fits. */
    val rebarChoiceNote: String = ""
) {
    val rebarDraftKey: String get() = "$autoOptimize|$manualNumBars|$preferredDiameter"
    val solvedHeightM: Double? get() = snapshot?.heightM
    /** True while the rebar draft differs from the adopted result: design/export/save must not use it. */
    val resultIsStale: Boolean get() = result != null && (snapshot == null || snapshot.rebarKey != rebarDraftKey)
}

/** Everything the shown ColumnResult was computed from. Exports, BBS/BOQ and save read this, never live UI state. */
data class ColumnCalcSnapshot(
    val widthMm: Double, val depthMm: Double, val heightM: Double,
    val fcu: Double, val fy: Double,
    val deadLoad: Double, val liveLoad: Double,
    /** Factored design moments Mux, Muy = gammaD x M_D + gammaL x M_L. */
    val mx: Double, val my: Double,
    val isSeismic: Boolean, val isCircular: Boolean,
    /** ECP slenderness inputs the result was computed with; blank means the slenderness row was not assessed. */
    val bracing: String = "", val endCondition: String = "",
    /** Inclination from vertical the result was computed with, degrees, and the lean direction. */
    val inclinationDeg: Double, val leanAgainstH: Boolean,
    /** Horizontal force at the top the result was computed with, kN. */
    val horizontalKn: Double = 0.0,
    val connectedSlab: String, val hasCap: Boolean,
    val designCode: DesignCode, val loadCombination: LoadCombination,
    /** Pu sent to the engine = gammaD x D + gammaL x L, the factors of the selected code and combination. */
    val gammaD: Double, val gammaL: Double,
    val adjustedPu: Double,
    val autoOptimize: Boolean, val manualNumBars: Int?, val preferredDiameter: Int,
    val rebarKey: String
)

@HiltViewModel
class ColumnViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine,
    private val settingsManager: SettingsManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(ColumnUiState())
    val uiState: StateFlow<ColumnUiState> = _uiState.asStateFlow()

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage
    
    init {
        // Initialize with default code from settings
        _uiState.update { it.copy(designCode = settingsManager.defaultDesignCode) }
    }

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    val uiStateLiveData: LiveData<ColumnUiState> = _uiState.asLiveData()
    val result: LiveData<CalculatorEngine.ColumnResult?> = _uiState.map { it.result }.asLiveData()

    fun updateInputs(
        width: String? = null,
        depth: String? = null,
        height: String? = null,
        fcu: String? = null,
        fy: String? = null,
        deadLoad: String? = null,
        liveLoad: String? = null,
        mxD: String? = null,
        mxL: String? = null,
        myD: String? = null,
        myL: String? = null,
        isSeismic: Boolean? = null,
        isCircular: Boolean? = null,
        connectedSlab: String? = null,
        hasCap: Boolean? = null,
        preferredDiameter: String? = null,
        manualNumBars: String? = null,
        inclinationDeg: String? = null,
        leanAgainstH: Boolean? = null,
        horizontalKn: String? = null,
        outOfPlaneHeMm: String? = null
    ) {
        // Rebar-card edits (manualNumBars / preferredDiameter) keep the shown result until the
        // "update rebar" action; every other edit makes the old result stale.
        val invalidates = width != null || depth != null || height != null || fcu != null || fy != null ||
            deadLoad != null || liveLoad != null || mxD != null || mxL != null || myD != null || myL != null || isSeismic != null || isCircular != null ||
            connectedSlab != null || hasCap != null || inclinationDeg != null || leanAgainstH != null || horizontalKn != null ||
            outOfPlaneHeMm != null
        _uiState.update { state ->
            val newManualNumBars = manualNumBars ?: state.manualNumBars
            val newPreferredDiameter = preferredDiameter ?: state.preferredDiameter
            
            // If user manually edits number of bars or diameter, disable auto-optimization
            val shouldDisableAuto = manualNumBars != null || (preferredDiameter != null && !state.autoOptimize)

            state.copy(
                width = width ?: state.width,
                depth = depth ?: state.depth,
                height = height ?: state.height,
                fcu = fcu ?: state.fcu,
                fy = fy ?: state.fy,
                deadLoad = deadLoad ?: state.deadLoad,
                liveLoad = liveLoad ?: state.liveLoad,
                mxD = mxD ?: state.mxD,
                mxL = mxL ?: state.mxL,
                myD = myD ?: state.myD,
                myL = myL ?: state.myL,
                isSeismic = isSeismic ?: state.isSeismic,
                isCircular = isCircular ?: state.isCircular,
                connectedSlab = connectedSlab ?: state.connectedSlab,
                hasCap = hasCap ?: state.hasCap,
                inclinationDeg = inclinationDeg ?: state.inclinationDeg,
                leanAgainstH = leanAgainstH ?: state.leanAgainstH,
                horizontalKn = horizontalKn ?: state.horizontalKn,
                outOfPlaneHeMm = outOfPlaneHeMm ?: state.outOfPlaneHeMm,
                preferredDiameter = newPreferredDiameter,
                manualNumBars = newManualNumBars,
                autoOptimize = if (shouldDisableAuto) false else state.autoOptimize,
                result = if (invalidates) null else state.result,
                validationReport = if (invalidates) null else state.validationReport,
                snapshot = if (invalidates) null else state.snapshot
            )
        }
    }

    /** Economic: the diameter (12..25 mm) that fits the section with the least steel. See ColumnBarFit. */
    fun applyEconomicalDesign() { calculate(RebarMode.ECONOMIC) }

    /** Safer: the economic choice plus one pair of bars of the same diameter, if that still fits. See ColumnBarFit. */
    fun applySafetyDesign() { calculate(RebarMode.SAFER) }

    private enum class RebarMode { CURRENT, ECONOMIC, SAFER }

    fun updateBracing(bracing: String) {
        _uiState.update { it.copy(bracing = bracing) }
        calculate()
    }

    fun updateEndCondition(endCondition: String) {
        _uiState.update { it.copy(endCondition = endCondition) }
        calculate()
    }

    // The slenderness row is the ENGINE's verdict, not the page's: designColumn takes the bracing condition and the two
    // end ratios and sets slendernessAssessed, the missing keys and the band itself. The page no longer re-stamps a
    // result, so the row the engineer reads and the numbers behind it cannot disagree. See the designColumn calls below:
    // the page's two choices are passed straight through, and a blank choice is passed as null, never as a default.

    /** The exposure class of the tension surface. No default: answering it, or clearing it, re-runs the design. */
    fun updateExposureClass(exposureClass: EcpExposureClass?) {
        _uiState.update { it.copy(exposureClass = exposureClass) }
        calculate()
    }

    /** The Table 2-21 environmental condition. No default: answering it, or clearing it, re-runs the design. */
    fun updateDurabilityCondition(condition: EcpCarbonationCondition?) {
        _uiState.update { it.copy(durabilityCondition = condition) }
        calculate()
    }

    fun updateDesignCode(code: DesignCode) {
        _uiState.update {
            val validCombos = LoadCombination.getByCode(code)
            val combo = if (it.loadCombination in validCombos) it.loadCombination else validCombos.first()
            it.copy(designCode = code, loadCombination = combo)
        }
        calculate()
    }

    fun updateLoadCombination(combination: LoadCombination) {
        _uiState.update { it.copy(loadCombination = combination) }
        calculate()
    }

    fun updateAutoOptimize(optimize: Boolean) {
        _uiState.update { it.copy(autoOptimize = optimize) }
        calculate()
    }

    fun calculateManual() {
        calculate()
    }

    /** Strict parse of the screen inputs. No field is defaulted: a blank or bad value is an issue. */
    fun validateInputs(state: ColumnUiState = _uiState.value): com.civileg.app.domain.validation.ValidationResult =
        com.civileg.app.domain.validation.FormValidator.validate(
            columnFieldSpecs(state),
            activeGroups = (if (state.autoOptimize) emptySet() else setOf("manualRebar")) +
                (if (state.loadCombination == LoadCombination.DEAD_ONLY) emptySet() else setOf("live"))
        )

    private fun calculate(mode: RebarMode = RebarMode.CURRENT) {
        pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
        val state = _uiState.value
        // Economic / Safer choose their own bars, so the custom-bar fields are not required for them.
        val checked = validateInputs(if (mode == RebarMode.CURRENT) state else state.copy(autoOptimize = true))
        if (!checked.isValid) {
            _uiState.update {
                // Keep the shown result only when every issue is on the custom-rebar card
                // (that card is part of the result view, so clearing it would hide the error).
                val rebarOnly = checked.issues.all { i -> i.fieldId == "manualNumBars" || i.fieldId == "preferredDiameter" }
                it.copy(
                    result = if (rebarOnly) it.result else null,
                    validationReport = if (rebarOnly) it.validationReport else null,
                    snapshot = if (rebarOnly) it.snapshot else null,
                    validation = checked, validationTick = it.validationTick + 1)
            }
            return
        }
        val w = checked.value("width")
        val d = checked.value("depth")
        val h = checked.value("height")
        val fcuVal = checked.value("fcu")
        val fyVal = checked.value("fy")
        val deadKn = checked.value("deadLoad")
        val (gammaD, gammaL) = state.loadCombination.getLoadFactors(state.designCode)
        val liveKn = if (gammaL == 0.0) 0.0 else checked.value("liveLoad")
        // Moments take the same combination as the axial load: Mu = gammaD x M_D + gammaL x M_L.
        val mxVal = gammaD * checked.value("mxD") + (if (gammaL == 0.0) 0.0 else gammaL * checked.value("mxL"))
        val myVal = gammaD * checked.value("myD") + (if (gammaL == 0.0) 0.0 else gammaL * checked.value("myL"))
        val dia = checked.value("preferredDiameter").toInt()
        // Inclination from vertical. 0 leaves the design exactly as it is for a vertical column.
        val inclinationDegVal = checked.value("inclinationDeg")
        val horizontalKnVal = checked.value("horizontalKn")
        val manualBars = checked.valueOrNull("manualNumBars")?.toInt()
        // Pu from the combination of the selected code (factors and clauses are in LoadCombination.getLoadFactors).
        val adjustedPu = gammaD * deadKn + gammaL * liveKn
        // ── Concrete cover ──
        // ECP reads its cover from Table 4-13, by the exposure class of the tension surface and fcu, and clause
        // 2-4-3-2-7 makes the durability floor of Table 2-21 apply at the same time, the larger governing. Both
        // questions are required and neither is defaulted: an unanswered page designs nothing and says which question
        // is open, because the alternative is a flat 40 mm that no table gives.
        val coverOutcome: CoverOutcome.Cover? =
            if (state.designCode == DesignCode.ECP) {
                // Which question is still open is a pure function with its own test, not a null check buried here: a
                // guard nothing compiles and no test can fail is a guard nobody knows exists.
                val coverInputs = when (
                    val resolved = EcpCoverInputs.resolve(state.exposureClass, state.durabilityCondition, fcuVal)
                ) {
                    is CoverInputsOutcome.Missing -> {
                        _uiState.update {
                            it.copy(
                                result = null, snapshot = null, validationReport = null, validation = null,
                                errors = emptyList(),
                                coverRefusal = when (resolved.missing) {
                                    CoverInputMissing.ExposureClass -> CoverRefusal.ExposureClassMissing
                                    CoverInputMissing.DurabilityCondition -> CoverRefusal.DurabilityConditionMissing
                                }
                            )
                        }
                        return
                    }
                    is CoverInputsOutcome.Ready -> resolved.inputs
                }
                when (val outcome = EcpColumnCover.cover(
                    exposureClass = coverInputs.exposureClass,
                    fcuNmm2 = coverInputs.fcuNmm2,
                    largestBarDiaMm = dia.toDouble(),
                    durability = coverInputs.durability
                )) {
                    is CoverOutcome.Cover -> outcome
                    is CoverOutcome.Refused -> {
                        _uiState.update {
                            it.copy(
                                result = null, snapshot = null, validationReport = null, validation = null,
                                errors = emptyList(),
                                coverRefusal = CoverRefusal.RuleRefused(outcome.reasonEn, outcome.reasonAr)
                            )
                        }
                        return
                    }
                }
            } else null
        val snap = ColumnCalcSnapshot(
            widthMm = w, depthMm = d, heightM = h, fcu = fcuVal, fy = fyVal,
            deadLoad = deadKn, liveLoad = liveKn, mx = mxVal, my = myVal,
            isSeismic = state.isSeismic, isCircular = state.isCircular,
            bracing = state.bracing, endCondition = state.endCondition,
            inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH,
            horizontalKn = horizontalKnVal,
            connectedSlab = state.connectedSlab, hasCap = state.hasCap,
            designCode = state.designCode, loadCombination = state.loadCombination,
            gammaD = gammaD, gammaL = gammaL, adjustedPu = adjustedPu,
            autoOptimize = state.autoOptimize, manualNumBars = manualBars, preferredDiameter = dia,
            rebarKey = state.rebarDraftKey
        )

        // The page's two slenderness choices, as the engine's inputs. A blank choice stays null: the engine then reports
        // the row computed as braced and say so in plain words, instead of taking braced or a fixed end on the engineer's
        // behalf without saying it.
        val slendernessBracing = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs.bracingOf(state.bracing)
        val slendernessAlphas = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs.alphas(state.endCondition)
        viewModelScope.launch {
            try {
                val engineCode = mapDesignCode(state.designCode)
                // The engine's own automatic design gives As required for the applied loads; the bar fit is checked against it.
                val auto = calculatorEngine.designColumn(
                    width = w, depth = d, pu = adjustedPu, mx = mxVal, my = myVal, fcu = fcuVal, fy = fyVal,
                    code = engineCode, isCircular = state.isCircular, connectedSlab = state.connectedSlab,
                    hasCap = state.hasCap, clearHeight = h * 1000.0, preferredDiameter = dia,
                    autoOptimize = true, manualNumBars = null, autoIncludeSelfWeight = true, isSeismic = state.isSeismic,
                    bracing = slendernessBracing, alpha1 = slendernessAlphas?.first, alpha2 = slendernessAlphas?.second,
                    inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH, horizontalKn = horizontalKnVal,
                    outOfPlaneEffectiveLengthMm = state.outOfPlaneHeMm.toDoubleOrNull()?.takeIf { it > 0.0 },
                    cover = coverOutcome
                )
                val fitIn = com.civileg.app.domain.calculations.column.ColumnBarFit.Input(
                    code = if (engineCode == DesignCode.ECP) com.civileg.app.domain.calculations.column.ColumnBarFit.Code.ECP
                           else com.civileg.app.domain.calculations.column.ColumnBarFit.Code.SBC_ACI,
                    widthMm = w, depthMm = d, circular = state.isCircular,
                    coverMm = coverOutcome?.mm ?: com.civileg.app.domain.calculations.column.ColumnCover.mm(engineCode),
                    tieDiaMm = auto.stirrups.diameter.toDouble(),
                    asRequiredMm2 = auto.astRequiredMm2,
                    maxSteelMm2 = auto.maxReinforcementArea
                )
                val bar = com.civileg.app.domain.calculations.column.ColumnBarFit
                var useAuto = state.autoOptimize && mode == RebarMode.CURRENT
                var useDia = dia
                var useBars: Int? = manualBars
                var fit: com.civileg.app.domain.calculations.column.ColumnBarFit.Fit? = null
                var note = ""
                when (mode) {
                    RebarMode.ECONOMIC, RebarMode.SAFER -> {
                        val choice = if (mode == RebarMode.ECONOMIC) bar.economic(fitIn) else bar.safer(fitIn)
                        note = choice.reason
                        val f = choice.fit
                        if (f == null) {
                            _uiState.update { it.copy(rebarFit = null, rebarChoiceNote = note) }
                            return@launch
                        }
                        fit = f; useDia = f.diameter; useBars = f.count; useAuto = false
                    }
                    RebarMode.CURRENT -> if (!state.autoOptimize) {
                        // Custom bars: diameter given, count given. Exact field errors, no silent clamp.
                        val f = bar.check(fitIn, dia, manualBars)
                        fit = f
                        if (!f.fits) {
                            _uiState.update { it.copy(rebarFit = f, rebarChoiceNote = "") }
                            return@launch
                        }
                    } else {
                        // Auto: show what the typed diameter would need, without changing the design.
                        fit = bar.check(fitIn, dia)
                        // The automatic bars themselves must fit the section. If they do not, draw and report the layout that does
                        // (least steel that fits), or stop with "no valid layout": never draw a layout the page has rejected.
                        val autoFit = bar.check(fitIn, auto.reinforcement.diameter, auto.reinforcement.numBars)
                        if (!autoFit.fits) {
                            val choice = bar.economic(fitIn)
                            val cf = choice.fit
                            if (cf == null) {
                                val msg = "No valid bar layout fits this section (the automatic ${auto.reinforcement.numBars} dia ${auto.reinforcement.diameter} cannot be placed): ${choice.reason} / لا يوجد توزيع حديد صالح للمقطع"
                                _uiState.update { it.copy(result = null, snapshot = null, validationReport = null, errors = listOf(msg), rebarFit = fit, rebarChoiceNote = msg) }
                                return@launch
                            }
                            note = "Automatic ${auto.reinforcement.numBars} dia ${auto.reinforcement.diameter} do not fit the section. Results and drawing use ${cf.count} dia ${cf.diameter}: ${choice.reason}"
                            useDia = cf.diameter; useBars = cf.count; useAuto = false
                        }
                    }
                }
                val res = if (useAuto) auto else calculatorEngine.designColumn(
                    width = w, depth = d, pu = adjustedPu, mx = mxVal, my = myVal, fcu = fcuVal, fy = fyVal,
                    code = engineCode, isCircular = state.isCircular, connectedSlab = state.connectedSlab,
                    hasCap = state.hasCap, clearHeight = h * 1000.0, preferredDiameter = useDia,
                    autoOptimize = false, manualNumBars = useBars, autoIncludeSelfWeight = true, isSeismic = state.isSeismic,
                    bracing = slendernessBracing, alpha1 = slendernessAlphas?.first, alpha2 = slendernessAlphas?.second,
                    inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH, horizontalKn = horizontalKnVal,
                    outOfPlaneEffectiveLengthMm = state.outOfPlaneHeMm.toDoubleOrNull()?.takeIf { it > 0.0 },
                    cover = coverOutcome
                )
                
                // Validate consistency & Dead Load (Axial logic)
                val report = CalculationValidator.validateColumn(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("COLUMN", mapOf("width" to w, "depth" to d, "height" to h), deadKn)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _uiState.update {
                    it.copy(
                        result = res, validationReport = report.copy(warnings = combinedWarnings), errors = emptyList(), validation = null,
                        coverRefusal = null,
                        autoOptimize = if (mode == RebarMode.CURRENT) it.autoOptimize else false,
                        preferredDiameter = if (mode == RebarMode.CURRENT) it.preferredDiameter else useDia.toString(),
                        manualNumBars = if (mode == RebarMode.CURRENT) it.manualNumBars else useBars.toString(),
                        snapshot = snap.copy(autoOptimize = if (mode == RebarMode.CURRENT) snap.autoOptimize else false,
                            manualNumBars = if (mode == RebarMode.CURRENT) snap.manualNumBars else useBars,
                            preferredDiameter = if (mode == RebarMode.CURRENT) snap.preferredDiameter else useDia,
                            rebarKey = if (mode == RebarMode.CURRENT) snap.rebarKey else "false|$useBars|$useDia"),
                        rebarFit = fit, rebarChoiceNote = note
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(result = null, snapshot = null, validationReport = null, errors = listOf(e.message ?: "Error")) }
                _errorMessage.value = "Column calculation error / خطأ في حساب العمود: ${e.message}"
            }
        }
    }

    /** Standalone DXF sheet for the current column design (null when no result). */
    /**
     * What the view chips can show for the design on screen (drawing and view state only, no calculation).
     * [fullSheet] is true when the full column sheet (elevation, section, bar shapes and schedule) is drawn: a rectangular column without a capital
     * and with 4 or more bars. Otherwise only the plain section is drawn. The calc result has one set of bars and one tie spacing over the whole
     * height, so there is exactly one cross-section; tie zones are not in the result and are not drawn.
     */
    class DrawingViews(val fullSheet: Boolean, val isCircular: Boolean)

    fun drawingViews(): DrawingViews? {
        if (_uiState.value.resultIsStale) return null
        val res = _uiState.value.result ?: return null
        val snap = _uiState.value.snapshot ?: return null
        val full = res.columnType == "RECTANGULAR" && res.reinforcement.numBars >= 4 && snap.heightM > 0.0
        return DrawingViews(full, res.columnType.contains("CIRCULAR", ignoreCase = true))
    }

    /**
     * The inclined-column assumption block in English, whatever language the page is in. The sheet, the drawing and the
     * PDF are English-only (ADR-005/009), so their text is read from the English resources: one text in one place, and no
     * Arabic in an English export.
     */
    private fun englishAssumptionLines(context: Context): List<String> {
        val config = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(java.util.Locale.ENGLISH)
        }
        val english = context.createConfigurationContext(config)
        return listOf(
            english.getString(com.civileg.app.R.string.column_assumption_1),
            english.getString(com.civileg.app.R.string.column_assumption_2),
            english.getString(com.civileg.app.R.string.column_assumption_3),
            english.getString(com.civileg.app.R.string.column_assumption_4),
            english.getString(com.civileg.app.R.string.column_assumption_5),
            english.getString(com.civileg.app.R.string.column_assumption_6),
            english.getString(com.civileg.app.R.string.column_assumption_7)
        )
    }

    /** [part]: 0 = the full sheet (also used by export), 1 = elevation, 2 = section, 3 = bar shapes and schedule. Parts 1 and 3 exist only for the full sheet. */
    fun buildDxfDrawing(context: Context, part: Int = 0): com.civileg.app.utils.DxfDrawable? {
        if (_uiState.value.resultIsStale) return null
        val res = _uiState.value.result ?: return null
        // The section on the sheet is the section the design built: the cover it used, not the flat default for the
        // code. The card and the PDF print that cover with the table and row that decided it, and the sheet drawing
        // the same section is built from the same number.
        val cover = res.effectiveCoverMm
        val snap = _uiState.value.snapshot
        // An inclined member is drawn at its angle. The elevation comes from the design's own numbers through
        // InclinedColumnElevation and reaches every output through the same scene, so the sheet, the DXF and the PDF cannot
        // disagree with the results card. The section and schedule parts stay with the vertical sheet: a cross-section does
        // not change with the lean, and re-deriving it here would be a second drawing of the same section.
        val detailing = res.detailing
        if (res.inclinationDeg > 0.0 && detailing != null && snap != null && snap.heightM > 0.0 && (part == 0 || part == 1)) {
            val theta = Math.toRadians(res.inclinationDeg)
            val scene = com.civileg.app.domain.calculations.column.InclinedColumnElevation.buildScene(
                com.civileg.app.domain.calculations.column.InclinedColumnElevationInput(
                    widthMm = res.width.toDouble(),
                    depthMm = res.depth.toDouble(),
                    coverMm = cover,
                    heightM = snap.heightM,
                    offsetM = snap.heightM * kotlin.math.tan(theta),
                    thetaDeg = res.inclinationDeg,
                    s = if (snap.leanAgainstH) -1.0 else 1.0,
                    axisLengthMm = res.axisLengthMm,
                    // The page does not enter a beam depth, so the zones are measured from the member ends and the sheet
                    // says that in words.
                    beamDepthBottomMm = 0.0,
                    beamDepthTopMm = 0.0,
                    barDiaMm = res.reinforcement.diameter.toDouble(),
                    barsNote = "As = ${res.reinforcement.numBars} D${res.reinforcement.diameter} " +
                        "(${res.reinforcementArea.toInt()} mm2), TIES ${res.stirrups.diameter} mm @ ${res.stirrups.spacing.toInt()} mm",
                    detailing = detailing,
                    designAxialKn = res.appliedAxial,
                    designMomentKnM = maxOf(res.mx, res.my),
                    shearDemandKn = res.shearOnAxisKn,
                    // The drawing carries the same approved block as the page and the sheet, from the same resources.
                    assumptionNotes = englishAssumptionLines(context)
                ),
                // A part view is the same elevation without the frame: parts carry no border or title block.
                withFrame = part == 0
            )
            return com.civileg.app.utils.DxfDrawable { exporter ->
                com.civileg.app.domain.drawing.DrawingSceneSink.emit(
                    scene,
                    com.civileg.app.utils.DxfExporterSink(exporter)
                )
            }
        }
        if (res.columnType == "RECTANGULAR" && res.reinforcement.numBars >= 4 && snap != null && snap.heightM > 0.0) {
            return com.civileg.app.utils.ElementDxfDrawings.columnSheet(
                title = "COLUMN ${res.columnType}",
                widthMm = res.width.toDouble(),
                depthMm = res.depth.toDouble(),
                heightMm = snap.heightM * 1000.0,
                coverMm = cover,
                barDiaMm = res.reinforcement.diameter.toDouble(),
                barCount = res.reinforcement.numBars,
                tieDiaMm = res.stirrups.diameter.toDouble(),
                tieSpacingMm = res.stirrups.spacing.toDouble(),
                fyMpa = snap.fy,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Bar values: SBC 304-CR-2018 Table 25.3.1 (foot hook 12 db), Table 25.3.2 (tie 135 deg hook), 25.5.5.1(a) (compression lap, greater of 0.071 fy db and 300 mm); ECP 203-2025 column detailing: printed (6-4-7)",
                    "Cut lengths PRELIMINARY (foot hook plus clear height plus lap). Steel cost NOT ISSUED"
                ),
                // Warnings change how a reader uses the sheet; the code notes stay in the report.
                warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn),
                part = part
            )
        }
        if (part == 1 || part == 3) return null  // no elevation or schedule without the full sheet
        if (res.columnType.contains("CIRCULAR", ignoreCase = true) && res.reinforcement.numBars >= 1) {
            // Circular column: engine gives the diameter (as width), bar count, bar and tie diameters. Real circular geometry, not a rectangle.
            return com.civileg.app.utils.ElementDxfDrawings.columnSectionCircular(
                title = "COLUMN ${res.columnType}",
                diameterMm = res.width.toDouble(),
                coverMm = cover,
                mainBarDiaMm = res.reinforcement.diameter.toDouble(),
                mainBarCount = res.reinforcement.numBars,
                tieDiaMm = res.stirrups.diameter.toDouble(),
                tieSpacingMm = res.stirrups.spacing.toDouble(),
                warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
            )
        }
        return com.civileg.app.utils.ElementDxfDrawings.columnSection(
            title = "COLUMN ${res.columnType}",
            widthMm = res.width.toDouble(),
            depthMm = res.depth.toDouble(),
            coverMm = cover,
            mainBarDiaMm = res.reinforcement.diameter.toDouble(),
            mainBarCount = res.reinforcement.numBars,
            tieDiaMm = res.stirrups.diameter.toDouble(),
            tieSpacingMm = res.stirrups.spacing.toDouble(),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(context),
            baseName = "Column",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val state = _uiState.value
        if (state.resultIsStale) return  // rebar draft not yet adopted by Update
        val res = state.result ?: return
        val snap = state.snapshot ?: return
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                val fileName = "Column_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                // Use the inputs the shown result was solved with; no fallback values.
                val h = snap.heightM
                val fcuVal = snap.fcu
                val fyVal = snap.fy

                // Generate drawing for PDF
                // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                val isSpiralTies = res.stirrups.description.contains("SPIRAL", ignoreCase = true)
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing(context)) ?: pendingDrawingBitmap ?: try {
                    PdfDrawingGenerator.generateColumnDrawing(
                        columnWidth = res.width,
                        columnDepth = res.depth,
                        columnHeight = h * 1000.0,
                        numBars = res.reinforcement.numBars,
                        barDia = res.reinforcement.diameter.toDouble(),
                        tieDia = res.stirrups.diameter.toDouble(),
                        tieSpacing = res.stirrups.spacing,
                        cover = com.civileg.app.domain.calculations.column.ColumnCover.mm(res.code),
                        isSpiral = isSpiralTies,
                        spiralPitch = if (isSpiralTies) res.stirrups.spacing else 0.0,
                        sectionType = if (snap.isCircular) "Circular" else "Rectangular"
                    )
                } catch (e: Exception) { e.printStackTrace(); null }
                pendingDrawingBitmap = null  // consume after use

                val codeName = when(snap.designCode) {
                    com.civileg.app.domain.entities.DesignCode.ACI -> "ACI 318"
                    com.civileg.app.domain.entities.DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }

                val inputsMap = mutableMapOf(
                    "Column Type" to res.columnType,
                    "Shape" to if (snap.isCircular) "Circular" else "Rectangular",
                    "Width" to "${res.width} mm",
                    "Depth" to "${res.depth} mm",
                    "Height" to "${h} m",
                    "Dead Load D (service)" to "${String.format("%.1f", snap.deadLoad)} kN",
                    "Live Load L (service)" to "${String.format("%.1f", snap.liveLoad)} kN",
                    "Axial Load Pu = ${snap.gammaD} D + ${snap.gammaL} L" to "${String.format("%.1f", snap.adjustedPu)} kN",
                    "Moment Mux = ${snap.gammaD} MD + ${snap.gammaL} ML" to "${String.format("%.1f", snap.mx)} kN.m",
                    "Moment Muy = ${snap.gammaD} MD + ${snap.gammaL} ML" to "${String.format("%.1f", snap.my)} kN.m",
                    "Seismic Confinement" to if (snap.isSeismic) "Yes" else "No",
                    "f'cu" to "${fcuVal} MPa",
                    "fy" to "${fyVal} MPa",
                    "Connected Slab" to snap.connectedSlab,
                    "Has Capital" to if (snap.hasCap) "Yes" else "No",
                    "Design Code" to codeName,
                    "Load Combination" to snap.loadCombination.name,
                    "Load Combination Source" to when {
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.ECP -> "ECP 203-2025 Eq 3-1: U = 1.4 D + 1.6 L"
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.ACI -> "ACI 318 clause 5.3: U = 1.2 D + 1.6 L"
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.SBC -> "SBC 304-CR-2018 Table 5.3.1: U = 1.4 D + 1.7 L"
                        snap.loadCombination == LoadCombination.DEAD_ONLY && snap.designCode == DesignCode.ECP -> "ECP 203-2025 Eq 3-1 with L = 0: U = 1.4 D"
                        else -> "Selected combination of the code: U = ${snap.gammaD} D + ${snap.gammaL} L"
                    }
                )
                val out = com.civileg.app.domain.calculations.column.ColumnOutputModel.from(res)
                // The shear row says which of the two it is: designed to 4-2-2-1, or reported and not designed. A number
                // printed without that word reads as a designed section, which is the failure this row exists to prevent.
                val shearDesignRow = if (res.shearOnAxisKn <= 0.0) {
                    "none (vertical load has no component across the axis)"
                } else {
                    val d = res.shearDesign
                    if (d == null) {
                        "${String.format("%.1f", res.shearOnAxisKn)} kN - NOT DESIGNED: the stirrups are not checked against it (ECP 203/2025 4-2-2-1 with the axial compression factor of Eq [4-31])"
                    } else {
                        val verdict = when (d.verdict) {
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.CONCRETE_ALONE -> "concrete alone carries it, minimum ties of 4-2-2-1-6"
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED -> "shear reinforcement required"
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.SECTION_INADEQUATE -> "section inadequate for this shear (Eq [4-27])"
                        }
                        "${String.format("%.1f", res.shearOnAxisKn)} kN - designed to ECP 203/2025 4-2-2-1: q_u = ${String.format("%.2f", d.qU)} N/mm\u00B2, q_cu = ${String.format("%.2f", d.qCu)} N/mm\u00B2 (Eq [4-30] with the axial factor \u03b4c = ${String.format("%.3f", d.deltaC)} of [4-31]), q_su = ${String.format("%.2f", d.qSu)} N/mm\u00B2, A_st/s = ${String.format("%.3f", d.requiredSteelPerSpacingMm2PerMm)} mm\u00B2/mm, $verdict"
                    }
                }
                val resultsMap = mutableMapOf(
                    "Status" to out.status.label,
                    // The cover the section was built from, with the table and row that decided it: a bare number
                    // cannot tell the reader whether the app chose it or the code did.
                    "Concrete Cover" to String.format(java.util.Locale.US, "%.0f", out.coverMm) + " mm" +
                        (out.coverBasis?.let { " ($it)" } ?: ""),
                    "Axial Capacity" to out.axialCapacityText,
                    "Reinforcement" to res.reinforcement.barString,
                    "Stirrups" to if (res.shearOnAxisKn > 0.0) "${res.stirrups.description} (from the column rules, not from the shear above)" else res.stirrups.description,
                    // The number is always printed: it is computed for every ECP column. When the bracing condition or the
                    // end condition was not entered the row says so in plain words, because a blank or a "not assessed"
                    // leaves the reader unable to see what the column was checked against.
                    "Slenderness Ratio" to String.format("%.1f", res.slenderness) +
                        if (res.slendernessAssessed) "" else " (checked as braced: bracing condition and end condition not entered)",
                    "Slenderness Class" to when {
                        res.slendernessClass != null -> res.slendernessClass.name
                        else -> "not recorded (saved before the band existed)"
                    },
                    "Is Slender" to (if (res.isSlender) "Yes" else "No") +
                        if (res.slendernessAssessed) "" else " (checked as braced)",
                    "Inclination from vertical" to if (res.inclinationDeg > 0.0) "${String.format("%.2f", res.inclinationDeg)} deg" else "0 (vertical column)",
                    "Member length along the axis" to if (res.inclinationDeg > 0.0) "${String.format("%.1f", res.axisLengthMm)} mm" else "not applicable (vertical)",
                    "Shear on the section from the vertical load" to shearDesignRow,
                    "Horizontal force at the top" to if (res.horizontalKn > 0.0) "${String.format("%.1f", res.horizontalKn)} kN" else "none",
                    "Concrete Volume" to out.concreteVolumeText,
                    "Steel Weight (net)" to out.steelWeightText,
                    "Bar Bending Schedule" to out.bbsStatusText
                )
                
                if (res.stirrups.zones.isNotEmpty()) {
                    res.stirrups.zones.forEachIndexed { i, zone ->
                        resultsMap["Tie Distribution Zone ${i+1}"] = "${zone.name}: ${zone.description} [${String.format("%.1f", (zone.endLocation-zone.startLocation)/1000.0)}m]"
                    }
                }
                com.civileg.app.domain.calculations.column.ColumnOutputModel.assessmentStatusRow(res)?.let {
                    resultsMap["Assessment status"] = it
                }
                res.shearDesign?.let {
                    resultsMap["Shear design basis"] = "ECP 203/2025 4-2-2-1 as written: q_u [4-24], q_umax [4-27], q_cu [4-30] raised by the axial factor \u03b4c of [4-31], q_su [4-33], A_st/s [4-34], \u03bc_min [4-40]. 4-2-2-1 is written for beams, and the two components of the section shear are combined on the section because the code is silent on an inclined column, not because it says so."
                }
                res.detailing?.let { d ->
                    val basis = when (d.criticalBasis) {
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.HO_OVER_SIX -> "Ho/6"
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.SECTION_SIDE -> "the larger section side"
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.FIVE_HUNDRED_MM -> "the 500 mm floor"
                    }
                    resultsMap["Critical length L0 at each end [6-8-1-3 (w)]"] =
                        "${String.format("%.1f", d.criticalLengthMm)} mm, governed by $basis"
                    resultsMap["Tie spacing in the critical region [6-8-2-2-6 (a)]"] =
                        "${String.format("%.1f", d.tieSpacingCriticalMm)} mm"
                    resultsMap["First tie from the beam-column face"] = "${String.format("%.1f", d.firstTieFromFaceMm)} mm"
                    resultsMap["Tie spacing over the rest of the member"] = "${String.format("%.1f", d.tieSpacingElsewhereMm)} mm"
                    resultsMap["Lap splices"] = if (d.lapSplicesPermitted) "permitted" else
                        "not permitted in an inclined column: full-length bars (project requirement, no clause number)"
                    resultsMap["Detailing basis"] =
                        "ECP 203/2025 6-8-1-3 (w) and 6-8-2-2-6 (a), read on the page. Ho is taken along the member axis, " +
                        "${String.format("%.1f", res.axisLengthMm)} mm: 6-4-5-1 defines Ho between the restraining members of a vertical column, and the code does not define it for an inclined axis."
                }
                // The lap splice of the longitudinal bar, printed for every column: the length and the clause that
                // gives it, or the reason no length is reported. It replaces a 60 db constant that no clause gives.
                res.columnLap?.let { lap ->
                    resultsMap["Lap splice of the longitudinal bar"] = if (lap.assessed)
                        "${String.format("%.1f", lap.lengthMm)} mm (${lap.clause})"
                    else lap.notAssessedReason
                    resultsMap["Lap splice basis"] = lap.note
                }
                res.momentBasisNote?.let { resultsMap["Moment capacity basis"] = it }
                // The same seven lines on the sheet. The PDF is English-only (ADR-005/009), so they are read from the
                // English resources whatever language the page is in: one text in one place, and no Arabic in an English
                // export. Line 7 states the basis this page used; the page has no input that defines a steep lean or a
                // short member, so it is stated unconditionally rather than behind a threshold the code does not have.
                if (res.inclinationDeg > 0.0) {
                    englishAssumptionLines(context).forEachIndexed { index, line ->
                        resultsMap["Inclined column assumption ${index + 1}"] = line
                    }
                }
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name, calculated = chk.value,
                        limit = chk.limit, unit = chk.unit, passed = chk.isSafe,
                        direction = chk.direction
                    )
                }

                // Professional English PDF Report — English only, no Arabic encoding issues
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "Column Design Report - ${res.columnType}",
                    // The validator's findings, in English, in the section the screen's card mirrors:
                    // contradictions first, then the warnings, each with the basis the card prints.
                    designWarnings = ValidationNotes.of(_uiState.value.validationReport).english(),

                    titleEn = "Column Design Report - ${res.columnType}",
                    subtitle = "Code: $codeName    ${res.width}x${res.depth}mm, H=${h}m",
                    designType = "Column (${res.columnType})",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    assessmentPending = !res.assessmentComplete,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = emptyList(),
                    boqRows = BoqEstimator.columnRows(res, h, "C1"),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false) }
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false, errors = listOf("PDF Error: ${e.message}")) }
                    _errorMessage.value = "PDF export failed / فشل تصدير PDF: ${e.message}"
                    onComplete(null)
                }
            }
        }
    }

    fun saveColumn(projectId: Long, name: String, result: CalculatorEngine.ColumnResult) {
        val snap = _uiState.value.snapshot
        if (snap == null || _uiState.value.resultIsStale) {
            _errorMessage.value = "Update the rebar first: the shown design is out of date / حدّث التسليح أولاً"
            return
        }
        viewModelScope.launch {
            try {
                repository.saveColumnDesign(projectId, name, result, snap.fcu, snap.fy)
            } catch (e: Exception) {
                _errorMessage.value = "Save failed / فشل الحفظ: ${e.message}"
            }
        }
    }

    private fun mapDesignCode(code: DesignCode): DesignCode = when(code) {
        DesignCode.ECP -> DesignCode.ECP
        DesignCode.ACI -> DesignCode.ACI
        DesignCode.SBC -> DesignCode.SBC
    }

    fun reset() {
        // The page opens on the user's default code (init), so a reset returns to that code and to a combination the
        // code offers, instead of ColumnUiState's own hardcoded ECP. A reset that silently changed the code would be
        // worse than a wrong seed, because it looks deliberate.
        val code = settingsManager.defaultDesignCode
        val fresh = ColumnUiState(designCode = code)
        val offered = LoadCombination.getByCode(code)
        _uiState.value = if (fresh.loadCombination in offered) fresh
        else fresh.copy(loadCombination = offered.first())
    }
}

/**
 * Why the column design is held back for its cover inputs. The screen turns each into a sentence in the user's
 * language, because a refusal that lives only in a log is a refusal the engineer never sees.
 */
sealed class CoverRefusal {
    /** The exposure class of the tension surface (ECP 203 Table 4-11) is not chosen. */
    object ExposureClassMissing : CoverRefusal()
    /** The environmental condition (ECP 203 Table 2-21) is not chosen. */
    object DurabilityConditionMissing : CoverRefusal()
    /** The cover rule itself refused and carries its own reason in both languages. */
    data class RuleRefused(val reasonEn: String, val reasonAr: String) : CoverRefusal()
}

/**
 * The specs the column page validates, in the order the fields sit on the screen, so the first issue the validator
 * reports is the first field the engineer would find reading down the page. Pure, and public, so a test can walk the
 * ids the page is able to report: ColumnFields keys the scroll targets and the labels by exactly these ids, and a field
 * added here without an entry there would otherwise scroll nowhere and say nothing.
 */
fun columnFieldSpecs(state: ColumnUiState): List<FieldSpec> = listOf(
    FieldSpec("width", state.width, FieldKind.POSITIVE),
    FieldSpec("depth", state.depth, FieldKind.POSITIVE),
    FieldSpec("fcu", state.fcu, FieldKind.POSITIVE),
    FieldSpec("fy", state.fy, FieldKind.POSITIVE),
    FieldSpec("deadLoad", state.deadLoad, FieldKind.NON_NEGATIVE),
    // A combination without live load (Dead only) does not use L, so L is not required there.
    FieldSpec("liveLoad", state.liveLoad, FieldKind.NON_NEGATIVE, group = "live"),
    FieldSpec("height", state.height, FieldKind.POSITIVE),
    // 0 is a vertical column; the engine refuses 90 and above.
    FieldSpec("inclinationDeg", state.inclinationDeg, FieldKind.NON_NEGATIVE),
    FieldSpec("horizontalKn", state.horizontalKn, FieldKind.NON_NEGATIVE),
    FieldSpec("mxD", state.mxD, FieldKind.NON_NEGATIVE),
    FieldSpec("mxL", state.mxL, FieldKind.NON_NEGATIVE, group = "live"),
    FieldSpec("myD", state.myD, FieldKind.NON_NEGATIVE),
    FieldSpec("myL", state.myL, FieldKind.NON_NEGATIVE, group = "live"),
    FieldSpec("preferredDiameter", state.preferredDiameter, FieldKind.POSITIVE_INT),
    // Custom rebar (auto-optimise off): the bar count is required, not guessed.
    FieldSpec("manualNumBars", state.manualNumBars, FieldKind.POSITIVE_INT, group = "manualRebar")
)
