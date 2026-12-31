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
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.utils.SettingsManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import android.graphics.Bitmap
import javax.inject.Inject
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FieldSpec
import com.civileg.app.utils.LocaleHelper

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
     * ECP slenderness inputs. Both are REQUIRED: there is no default, because a default bracing condition or end
     * restraint is a design decision taken for the engineer. Blank means the page has not been told, so the column is
     * not designed: the rows name the missing input and no verdict is reported.
     */
    val bracing: String = "",
    val endCondition: String = "",
    /**
     * The slenderness choices that were missing when the design action was last pressed. Non-empty means the column was
     * NOT designed: the engine forms no effective length without both, so a design run then would carry a slenderness
     * row that says it did not run - the state a user should never be handed. The page prints this as the reason, and
     * the next design that runs clears it.
     */
    val missingSlendernessInputs: List<String> = emptyList(),
    /**
     * Out-of-plane effective length, mm, as the user entered it. Blank is not missing: nothing declared in that
     * direction means the member's own length, which is what it physically has with nothing bracing it there, and the
     * engine says so on the row. Kept as text so a half-typed number does not become a zero.
     */
    val heOutOfPlane: String = "",
    /**
     * M1/M2 for SBC 304 / ACI 318 6.2.5, kept as text so a half-typed number never becomes a zero. Blank reads as
     * null: the engine then applies 22, the single-curvature end of the criterion, and says on the notes that the
     * ratio was not entered.
     */
    val endMomentRatio: String = "",
    /**
     * ECP cover inputs: the exposure class of the tension surface (1 to 4, Table 4-11) and the durability row
     * (Tables 2-21 to 2-23). Blank means the page has not been told, and the engine keeps its constant 40 mm for
     * ECP, which is what the page did before the cover rule existed.
     */
    val ecpExposureClass: String = "",
    val ecpDurabilityRow: String = "",
    /**
     * beta_dns, ACI 318 / SBC 304 6.6.4.4.4: the ratio of the maximum factored sustained axial load to the maximum
     * factored axial load for the same combination. It divides (EI)eff, so a larger value means a smaller critical load
     * and a larger second-order moment. "1.0" is the conservative end and the value every path used before the input
     * existed; blank reads as 1.0 and the row says so, so a blank field never means "no slenderness check".
     */
    val betaDns: String = "1.0",
    /**
     * Where the column sits in the plan: INTERIOR, EDGE or CORNER. This is the only input on the page that sets the
     * maximum longitudinal steel ECP 203-2025 6-4-7 (أ) allows - 4 per cent of Ag at an interior column, 5 at an edge
     * and 6 at a corner - and blank means the page has not been told. Blank is not a fourth position: the interior
     * limit then applies, which is the strictest of the three, and the result carries a note saying no position was
     * entered, so a limit is never shown whose position the engineer did not choose.
     */
    val columnPosition: String = "",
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
    val isCircular: Boolean = false,              // FIX: support circular columns
    /**
     * The section the page is designing, by name, as it is saved and read back: null on every record saved before the
     * field existed, which is why [shape] falls back to the boolean beside it. Written on every save so that a record
     * this version writes is unambiguous to the next one, while [isCircular] keeps being written with it so nothing that
     * has not been moved onto the name yet still reads the shape it always did.
     */
    val columnShape: String? = null,
    /**
     * A T's four numbers and an L's three, as text, so a half-typed value does not become a zero. They are only read
     * when the shape selects them: a rectangle's design never looks at a flange width it did not ask for.
     */
    val flangeWidth: String = "700",
    val flangeThickness: String = "250",
    val webWidth: String = "350",
    val webDepth: String = "400",
    val legWidth: String = "400",
    val legDepth: String = "600",
    val legThickness: String = "300",
    val connectedSlab: String = "SOLID",          // FIX: slab type for K-factor
    val hasCap: Boolean = false,                  // FIX: column capital
    val designCode: DesignCode = DesignCode.ECP,
    val loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
    val preferredDiameter: String = "16",
    val manualNumBars: String = "",
    val autoOptimize: Boolean = true,
    val result: CalculatorEngine.ColumnResult? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList(),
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

    /**
     * The section this state designs, or null when the record names a shape this app does not know.
     *
     * Null is not a rectangle: a record that says something unrecognisable is refused rather than designed as the
     * section that happens to be the default, and the caller that reads this must not design on null.
     */
    val shape: com.civileg.app.domain.calculations.column.ColumnShape?
        get() = com.civileg.app.domain.calculations.column.ColumnShape.of(columnShape, isCircular)
    /**
     * Every input the shown result depends on, as one value: the field text, the flags, the slenderness and cover
     * choices, the code and the combination. The rebar draft is not in it - [rebarDraftKey] owns that, because a draft
     * edit is adopted by an explicit Update and is stale on purpose until then.
     *
     * It reads the field text rather than the parsed numbers. Two texts that parse to the same number are the same
     * input, but a text edit that skipped the recompute is the defect this exists to catch, so the text is what the
     * key reads. The snapshot stores the key it was solved with, which makes staleness a property of the state and not
     * of the call sites that happen to recalculate.
     */
    val inputKey: List<Any?> get() = listOf(
        width, depth, height, fcu, fy, deadLoad, liveLoad, mxD, mxL, myD, myL,
        isSeismic, bracing, endCondition, heOutOfPlane, ecpExposureClass, ecpDurabilityRow,
        inclinationDeg, leanAgainstH, horizontalKn, isCircular, columnShape,
        flangeWidth, flangeThickness, webWidth, webDepth, legWidth, legDepth, legThickness, connectedSlab, hasCap,
        designCode, loadCombination, columnPosition
    )
    val solvedHeightM: Double? get() = snapshot?.heightM
    /**
     * True while the shown result no longer matches the page: the rebar draft differs from the adopted result, or an
     * input, the code or the combination is not the one the result was solved with. Design/export/save must not use it.
     */
    val resultIsStale: Boolean get() = result != null &&
        (snapshot == null || snapshot.rebarKey != rebarDraftKey || snapshot.inputKey != inputKey)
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
    /** The column position the steel ceiling was taken from; blank means the interior column's limit was applied. */
    val columnPosition: String = "",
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
    val rebarKey: String,
    /** [ColumnUiState.inputKey] at the moment this was solved: the inputs, code and combination it is a result of. */
    val inputKey: List<Any?>
)

@HiltViewModel
class ColumnViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine,
    private val settingsManager: SettingsManager,
    private val planRepository: com.civileg.app.db.Plan2DRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ColumnUiState())
    val uiState: StateFlow<ColumnUiState> = _uiState.asStateFlow()

    private val _errorMessage = MutableLiveData<String?>()

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _boqRows = MutableStateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>>(emptyList())
    val boqRows: StateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>> = _boqRows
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

    /**
     * Fills the page from a column placed on the 2D plan.
     *
     * The type carries the size, the materials and the design code, and the plan's storeys carry the clear height;
     * every one of those maps onto a field this page already has, so they are written as the engineer would have typed
     * them. The load does not map and is deliberately not written: the plan holds a factored Pu, this page takes
     * service dead and live loads and factors them again with its own combination, so a carried number would be
     * designed at a load nobody entered. The screen tells the engineer the load is his to enter.
     */
    fun prefillFromPlan(projectId: Long, elementId: Int) {
        // The block this page was opened on. A save records it against the design, so the plan can state that this
        // element has one; without it the element reads "not linked yet" after it has been designed and saved.
        planElementId = elementId
        viewModelScope.launch {
            val loaded = planRepository.load(projectId)
            if (loaded !is com.civileg.app.db.Plan2DRepository.Load.Loaded) return@launch
            val state = loaded.state
            val element = state.elements.firstOrNull { it.id == elementId } ?: return@launch
            val type = state.columnType(element.typeId) ?: return@launch
            val clearHeightMm = state.storeys.firstOrNull { it.id == state.activeStoreyId }?.clearHeightMm
            updateDesignCode(type.code)
            updateInputs(
                width = planNumber(type.widthMm),
                depth = planNumber(type.depthMm),
                height = clearHeightMm?.let { String.format(java.util.Locale.US, "%.2f", it / 1000.0) },
                fcu = planNumber(type.fcuMpa),
                fy = planNumber(type.fyMpa)
            )
        }
    }

    /** A plan dimension as the field text the page reads: whole millimetres stay whole, the rest keep one decimal. */
    private fun planNumber(value: Double): String =
        if (value == Math.floor(value) && !value.isInfinite()) value.toInt().toString()
        else String.format(java.util.Locale.US, "%.1f", value)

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
        betaDns: String? = null,
        isCircular: Boolean? = null,
        /**
         * The section by name. Writing it writes [isCircular] with it, so the two can never disagree: the boolean is
         * true for a circle and false for every other shape, and a caller that still passes only the boolean keeps
         * working and leaves the name null, which reads back as the boolean's own meaning.
         */
        columnShape: String? = null,
        flangeWidth: String? = null,
        flangeThickness: String? = null,
        webWidth: String? = null,
        webDepth: String? = null,
        legWidth: String? = null,
        legDepth: String? = null,
        legThickness: String? = null,
        connectedSlab: String? = null,
        hasCap: Boolean? = null,
        preferredDiameter: String? = null,
        manualNumBars: String? = null,
        inclinationDeg: String? = null,
        leanAgainstH: Boolean? = null,
        horizontalKn: String? = null
    ) {
        // Rebar-card edits (manualNumBars / preferredDiameter) keep the shown result until the
        // "update rebar" action; every other edit makes the old result stale.
        val invalidates = width != null || depth != null || height != null || fcu != null || fy != null ||
            deadLoad != null || liveLoad != null || mxD != null || mxL != null || myD != null || myL != null || isSeismic != null || isCircular != null ||
            columnShape != null || flangeWidth != null || flangeThickness != null || webWidth != null ||
            webDepth != null || legWidth != null || legDepth != null || legThickness != null || connectedSlab != null || hasCap != null || inclinationDeg != null || leanAgainstH != null || horizontalKn != null ||
            betaDns != null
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
                columnShape = columnShape ?: state.columnShape,
                flangeWidth = flangeWidth ?: state.flangeWidth,
                flangeThickness = flangeThickness ?: state.flangeThickness,
                webWidth = webWidth ?: state.webWidth,
                webDepth = webDepth ?: state.webDepth,
                legWidth = legWidth ?: state.legWidth,
                legDepth = legDepth ?: state.legDepth,
                legThickness = legThickness ?: state.legThickness,
                isCircular = if (columnShape != null) {
                    com.civileg.app.domain.calculations.column.ColumnShape.of(columnShape, state.isCircular) ==
                        com.civileg.app.domain.calculations.column.ColumnShape.CIRCULAR
                } else {
                    isCircular ?: state.isCircular
                },
                connectedSlab = connectedSlab ?: state.connectedSlab,
                hasCap = hasCap ?: state.hasCap,
                inclinationDeg = inclinationDeg ?: state.inclinationDeg,
                leanAgainstH = leanAgainstH ?: state.leanAgainstH,
                horizontalKn = horizontalKn ?: state.horizontalKn,
                betaDns = betaDns ?: state.betaDns,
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

    /**
     * Where the column sits in the plan, as the page's own three keys. Blank is the engineer clearing it, and it goes to
     * the engine as null rather than as the interior column: the engine then applies the interior limit AND says on the
     * notes that no position was entered.
     */
    fun updateColumnPosition(position: String) {
        _uiState.update { it.copy(columnPosition = position) }
        calculate()
    }

    fun updateEcpExposureClass(value: String) {
        _uiState.update { it.copy(ecpExposureClass = value) }
        calculate()
    }

    fun updateEcpDurabilityRow(value: String) {
        _uiState.update { it.copy(ecpDurabilityRow = value) }
        calculate()
    }

    fun updateEndCondition(endCondition: String) {
        _uiState.update { it.copy(endCondition = endCondition) }
        calculate()
    }

    /** Out-of-plane effective length as typed. Blank leaves the engine's own value, the member's length. */
    fun updateHeOutOfPlane(text: String) {
        _uiState.update { it.copy(heOutOfPlane = text) }
        calculate()
    }

    /** M1/M2, negative in single curvature. Blank clears it and the braced limit goes back to 22. */
    fun updateEndMomentRatio(text: String) {
        _uiState.update { it.copy(endMomentRatio = text) }
        calculate()
    }

    /**
     * beta_dns, the sustained share of the factored axial load (6.6.4.4.4). The value is kept as text so a half-typed
     * number never becomes a zero; blank and anything unparseable read as 1.0, the conservative end, and the page prints
     * which value it used.
     */
    fun updateBetaDns(text: String) {
        updateInputs(betaDns = text)
        calculate()
    }

    // The slenderness row is the ENGINE's verdict, not the page's: designColumn takes the bracing condition and the two
    // end ratios and sets slendernessAssessed, the missing keys and the band itself. The page no longer re-stamps a
    // result, so the row the engineer reads and the numbers behind it cannot disagree. See the designColumn calls below:
    // the page's two choices are passed straight through, and a blank choice is passed as null, never as a default.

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
    fun validateInputs(state: ColumnUiState = _uiState.value): com.civileg.app.domain.validation.ValidationResult {
        // Only physical rules the engine itself enforces (InputGuard in designColumn):
        // positive width/depth/fcu/fy/height, non-negative pu/mx/my. No code range is invented.
        return com.civileg.app.domain.validation.FormValidator.validate(
            listOfNotNull(
                // A T and an L have their own numbers and no two-side row on the page: requiring width and depth for
                // them would validate fields the page does not show, and the design would carry whatever those fields
                // last held. The section's own numbers are what is required instead.
                when (state.shape) {
                    com.civileg.app.domain.calculations.column.ColumnShape.TEE -> null
                    com.civileg.app.domain.calculations.column.ColumnShape.ELL -> null
                    else -> FieldSpec("width", state.width, FieldKind.POSITIVE)
                },
                // A circular section has one dimension: the depth field is not on the page, so a blank depth must not
                // block a design that never reads it.
                if (state.isCircular || state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE ||
                    state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL
                ) null else FieldSpec("depth", state.depth, FieldKind.POSITIVE),
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE) FieldSpec("flangeWidth", state.flangeWidth, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE) FieldSpec("flangeThickness", state.flangeThickness, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE) FieldSpec("webWidth", state.webWidth, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE) FieldSpec("webDepth", state.webDepth, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL) FieldSpec("legWidth", state.legWidth, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL) FieldSpec("legDepth", state.legDepth, FieldKind.POSITIVE) else null,
                if (state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL) FieldSpec("legThickness", state.legThickness, FieldKind.POSITIVE) else null,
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
            ),
            activeGroups = (if (state.autoOptimize) emptySet() else setOf("manualRebar")) +
                (if (state.loadCombination == LoadCombination.DEAD_ONLY) emptySet() else setOf("live"))
        )
    }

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
        // The two slenderness choices are required before an ECP column is designed. The state above already says so;
        // this is the line that makes it true. Without them the engine forms no effective length He, so it reports no
        // slenderness, no second-order moment and no verdict, and the page would show a design with a row inside it
        // saying the app did not compute something. The design stops here and the page names what is missing.
        if (state.designCode == DesignCode.ECP) {
            val missing = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
                .missingKeys(state.bracing, state.endCondition)
            if (missing.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        result = null,
                        validationReport = null,
                        snapshot = null,
                        missingSlendernessInputs = missing
                    )
                }
                return
            }
        }
        // The design runs, so the refusal is answered: the sentence does not outlive the choice it asked for.
        if (state.missingSlendernessInputs.isNotEmpty()) {
            _uiState.update { it.copy(missingSlendernessInputs = emptyList()) }
        }
        // The width and depth the rest of the page uses are the section's own box: a T's flange width and its total
        // depth (flange thickness plus web depth), an L's leg width and leg depth. The two-side row is not on the page
        // for these shapes, so its numbers are stale, and everything downstream - the dead-load check, slenderness, the
        // takeoff, the bar-fit check - must see the section that is actually being designed rather than the row's last
        // value. The section itself is handed to the engine separately.
        val w = when (state.shape) {
            com.civileg.app.domain.calculations.column.ColumnShape.TEE -> checked.value("flangeWidth")
            com.civileg.app.domain.calculations.column.ColumnShape.ELL -> checked.value("legWidth")
            else -> checked.value("width")
        }
        // A circular column's second side is its diameter. Taking it from the state instead would carry a number the
        // page no longer shows into the snapshot, the drawing and the quantities.
        val d = when {
            state.isCircular -> w
            state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE ->
                checked.value("flangeThickness") + checked.value("webDepth")
            state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL -> checked.value("legDepth")
            else -> checked.value("depth")
        }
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
        val snap = ColumnCalcSnapshot(
            widthMm = w, depthMm = d, heightM = h, fcu = fcuVal, fy = fyVal,
            deadLoad = deadKn, liveLoad = liveKn, mx = mxVal, my = myVal,
            isSeismic = state.isSeismic, isCircular = state.isCircular,
            bracing = state.bracing, endCondition = state.endCondition,
            columnPosition = state.columnPosition,
            inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH,
            horizontalKn = horizontalKnVal,
            connectedSlab = state.connectedSlab, hasCap = state.hasCap,
            designCode = state.designCode, loadCombination = state.loadCombination,
            gammaD = gammaD, gammaL = gammaL, adjustedPu = adjustedPu,
            autoOptimize = state.autoOptimize, manualNumBars = manualBars, preferredDiameter = dia,
            rebarKey = state.rebarDraftKey, inputKey = state.inputKey
        )

        // The page's slenderness choices, as the engine's inputs, on every code. A blank bracing choice stays null and the
        // engine refuses the column rather than compute it as braced: on ECP it needs the pair to form He, and on ACI and
        // SBC it needs the bracing condition to know whether k = 1.0 (nonsway) applies at all. The end condition is ECP's
        // 6-4-5 input only, so it is passed on every code and used by the one that has a rule for it.
        val slendernessBracing = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs.bracingOf(state.bracing)
        val slendernessAlphas = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs.alphas(state.endCondition)
        // The column's position, as the engine's steel-limit position. The page's keys are the punching vocabulary
        // (ColumnPosition), so the two pages that ask for a position ask in the same words, and EcpColumnRules is the one
        // place that maps them to the 6-4-7 table. A blank choice is passed as null, never as the interior column.
        val columnPositionValue = when (state.columnPosition) {
            "INTERIOR" -> com.civileg.app.domain.calculations.ColumnPosition.INTERIOR
            "EDGE" -> com.civileg.app.domain.calculations.ColumnPosition.EDGE
            "CORNER" -> com.civileg.app.domain.calculations.ColumnPosition.CORNER
            else -> null
        }
        val steelPosition = columnPositionValue?.let {
            com.civileg.app.domain.calculations.ecp.EcpColumnRules.steelPosition(it)
        }
        // Off the main thread. The design is a bounded computation, not a spinner: the ECP path walks at most 64 steel
        // trials of a 49-point diagram, and the ACI and SBC path runs a biaxial contour search (a 360-direction scan with
        // a 60-step bisection inside it) once per bar count it considers, which on a 300 x 300 is thousands of section
        // evaluations. It ran on the main thread until now, so the page could not dispatch input while it worked and
        // Android raised "isn't responding" on a code switch. State is written through _uiState, which is safe from any
        // thread; the UI collects it on the main one.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val engineCode = mapDesignCode(state.designCode)
                // The engine's own automatic design gives As required for the applied loads; the bar fit is checked against it.
                // The ECP cover inputs, when the page holds both choices. A blank choice is not a default: the engine
                // keeps its constant, and the card prints the table and the row it read, so a constant is never shown
                // as if a table produced it.
                val ecpCoverInputs = if (engineCode == DesignCode.ECP) {
                    val cls = state.ecpExposureClass.toIntOrNull()?.let {
                        runCatching {
                            com.civileg.app.domain.calculations.exposure.EcpExposureClass.of(it)
                        }.getOrNull()
                    }
                    val row = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries
                        .firstOrNull { it.name == state.ecpDurabilityRow }
                    if (cls != null && row != null) {
                        com.civileg.app.domain.calculations.exposure.EcpColumnInputs(cls, fcuVal, row)
                    } else {
                        null
                    }
                } else {
                    null
                }
                // The section the chips select, built from the numbers the page holds. A T or an L whose numbers do not
                // make a section stops here, with the reason: designing it as its width x depth rectangle would print a
                // capacity nobody computed for this section. A rectangle and a circle pass null, which is what the
                // engine's width and depth already describe.
                if (state.shape == null) {
                    // A record that names a shape this app does not know is not a record that meant a rectangle. It is
                    // refused rather than designed as one, which is the rule ColumnShape.of already states.
                    _uiState.update {
                        it.copy(
                            isLoading = false, result = null, snapshot = null, validationReport = null,
                            errors = listOf(
                                LocaleHelper.text(
                                    "المشروع يحفظ شكلًا لا يعرفه التطبيق، فلا يُصمَّم العمود بدلًا منه مستطيلًا",
                                    "The project stores a section name this app does not know, so the column is not designed as a rectangle in its place"
                                )
                            )
                        )
                    }
                    return@launch
                }
                val columnSection = sectionOf(state)
                if (columnSection == null && state.shape != null &&
                    state.shape != com.civileg.app.domain.calculations.column.ColumnShape.RECTANGULAR &&
                    state.shape != com.civileg.app.domain.calculations.column.ColumnShape.CIRCULAR
                ) {
                    // The numbers do not make a section. Designing it as its width x depth rectangle would print a
                    // capacity nobody computed for this section, so the page stops and says which shape failed.
                    val isTee = state.shape == com.civileg.app.domain.calculations.column.ColumnShape.TEE
                    val isEll = state.shape == com.civileg.app.domain.calculations.column.ColumnShape.ELL
                    _uiState.update {
                        it.copy(
                            isLoading = false, result = null, snapshot = null, validationReport = null,
                            errors = listOf(
                                if (isTee) LocaleHelper.text(
                                    "لا يمكن بناء مقطع T من الأرقام المدخلة (عرض الشفة وسمكها، عرض الساق وعمقها)، فلا يُصمَّم العمود",
                                    "The T section cannot be built from the entered numbers (flange width and thickness, web width and depth), so the column is not designed"
                                ) else if (isEll) LocaleHelper.text(
                                    "لا يمكن بناء مقطع L من الأرقام المدخلة (عرض الضلع وعمقه وسمكه)، فلا يُصمَّم العمود",
                                    "The L section cannot be built from the entered numbers (leg width, leg depth and thickness), so the column is not designed"
                                ) else LocaleHelper.text(
                                    "هذا الشكل ليس من الأشكال التي تصممها هذه الصفحة، فلا يُصمَّم العمود",
                                    "This shape is not one this page designs, so the column is not designed"
                                )
                            )
                        )
                    }
                    return@launch
                }
                val auto = calculatorEngine.designColumn(
                    width = w, depth = d, pu = adjustedPu, mx = mxVal, my = myVal, fcu = fcuVal, fy = fyVal,
                    code = engineCode, isCircular = state.isCircular, connectedSlab = state.connectedSlab,
                    hasCap = state.hasCap, clearHeight = h * 1000.0, preferredDiameter = dia,
                    autoOptimize = true, manualNumBars = null, autoIncludeSelfWeight = true, isSeismic = state.isSeismic,
                    bracing = slendernessBracing, alpha1 = slendernessAlphas?.first, alpha2 = slendernessAlphas?.second,
                    heOutOfPlaneMm = state.heOutOfPlane.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                    endMomentRatio = state.endMomentRatio.trim().toDoubleOrNull(),
                    inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH, horizontalKn = horizontalKnVal,
                    ecpCover = ecpCoverInputs, columnPosition = steelPosition,
                    betaDns = state.betaDns.trim().toDoubleOrNull() ?: 1.0,
                    section = columnSection
                )
                val fitIn = com.civileg.app.domain.calculations.column.ColumnBarFit.Input(
                    code = if (engineCode == DesignCode.ECP) com.civileg.app.domain.calculations.column.ColumnBarFit.Code.ECP
                           else com.civileg.app.domain.calculations.column.ColumnBarFit.Code.SBC_ACI,
                    widthMm = w, depthMm = d, circular = state.isCircular,
                    coverMm = com.civileg.app.domain.calculations.column.ColumnCover.of(auto),
                    tieDiaMm = auto.stirrups.diameter.toDouble(),
                    asRequiredMm2 = auto.astRequiredMm2,
                    maxSteelMm2 = auto.maxReinforcementArea,
                    position = columnPositionValue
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
                                val msg = LocaleHelper.text(
                                    "لا يوجد توزيع حديد صالح للمقطع (${auto.reinforcement.numBars} سيخ قطر ${auto.reinforcement.diameter} لا يمكن وضعه): ${choice.reason}",
                                    "No valid bar layout fits this section (the automatic ${auto.reinforcement.numBars} dia ${auto.reinforcement.diameter} cannot be placed): ${choice.reason}"
                                )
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
                    heOutOfPlaneMm = state.heOutOfPlane.trim().toDoubleOrNull()?.takeIf { it > 0.0 },
                    endMomentRatio = state.endMomentRatio.trim().toDoubleOrNull(),
                    inclinationDeg = inclinationDegVal, leanAgainstH = state.leanAgainstH, horizontalKn = horizontalKnVal,
                    ecpCover = ecpCoverInputs, columnPosition = steelPosition,
                    betaDns = state.betaDns.trim().toDoubleOrNull() ?: 1.0,
                    section = columnSection
                )
                
                // Validate consistency & Dead Load (Axial logic)
                val report = CalculationValidator.validateColumn(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("COLUMN", mapOf("width" to w, "depth" to d, "height" to h), deadKn)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _uiState.update {
                    it.copy(
                        result = res, validationReport = report.copy(warnings = combinedWarnings), errors = emptyList(), validation = null,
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
                _boqRows.value = withContext(Dispatchers.Default) { runCatching { com.civileg.app.domain.calculations.utils.BoqEstimator.columnRows(res, h, "C1") }.getOrDefault(emptyList()) }
            } catch (e: Exception) {
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                _uiState.update { it.copy(result = null, snapshot = null, validationReport = null, errors = listOf(e.message ?: "Error")) }
                // postValue, not value: this catch sits behind a suspend path and can run on a background
                // continuation, where LiveData.setValue throws "Cannot invoke setValue on a background thread". The
                // message is a notification - nothing on the same thread reads it back - so the async write costs
                // nothing here, and it is the only call that is correct from either thread.
                _errorMessage.postValue(LocaleHelper.errorText("خطأ في حساب العمود: ", "Column calculation error: ", e.message))
            }
            finally {
                // Cleared on every exit path: both return@launch paths and the catch above.
                _uiState.update { it.copy(isLoading = false) }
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
        // A T's or an L's full sheet is not drawn yet: the elevation and the bar-shapes parts are a rectangle's, and a
        // sheet that pictured this section as one would be a drawing of a member nobody designed. The section part is
        // drawn from the section itself, and the other parts say on the page that they are not drawn.
        val full = res.columnType == "RECTANGULAR" && res.reinforcement.numBars >= 4 && snap.heightM > 0.0
        return DrawingViews(full, res.columnType.contains("CIRCULAR", ignoreCase = true))
    }

    /**
     * The section the page's own numbers describe, or null for a rectangle and a circle, which [widthMm] and [depthMm]
     * already describe.
     *
     * One construction for the design and the sheet: the design hands it to the engine, the sheet draws its outline, its
     * tie and its bars, so the picture and the capacity are of the same section by construction rather than by two
     * agreeing copies. Null when the numbers do not make a section - the design path stops with the reason, and the
     * drawing has nothing honest to draw.
     */
    private fun sectionOf(state: ColumnUiState): com.civileg.app.domain.calculations.column.ColumnSectionGeometry? =
        when (state.shape) {
            com.civileg.app.domain.calculations.column.ColumnShape.TEE -> runCatching {
                com.civileg.app.domain.calculations.column.ColumnSectionGeometry.tee(
                    state.flangeWidth.trim().toDouble(),
                    state.flangeThickness.trim().toDouble(),
                    state.webWidth.trim().toDouble(),
                    state.webDepth.trim().toDouble()
                )
            }.getOrNull()
            com.civileg.app.domain.calculations.column.ColumnShape.ELL -> runCatching {
                com.civileg.app.domain.calculations.column.ColumnSectionGeometry.ell(
                    state.legWidth.trim().toDouble(),
                    state.legDepth.trim().toDouble(),
                    state.legThickness.trim().toDouble()
                )
            }.getOrNull()
            else -> null
        }

    /**
     * One dimension line per number the page entered, in the section's own axes: the T's flange width across the top and
     * its thickness at the right of the flange, the web width under the web and its depth at the web's left; the L's leg
     * width under the horizontal leg, its depth at the left edge and the thickness at the vertical leg's outer face.
     */
    private fun sectionDimensionsOf(
        state: ColumnUiState,
        section: com.civileg.app.domain.calculations.column.ColumnSectionGeometry
    ): List<com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension> {
        fun n(text: String): Double = text.trim().toDoubleOrNull() ?: 0.0
        fun fmt(v: Double): String =
            if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString()
            else String.format(java.util.Locale.US, "%.1f", v)
        return when (state.shape) {
            com.civileg.app.domain.calculations.column.ColumnShape.TEE -> {
                val bf = n(state.flangeWidth); val hf = n(state.flangeThickness)
                val bw = n(state.webWidth); val hw = n(state.webDepth)
                val total = hf + hw
                val webLeft = (bf - bw) / 2.0
                listOf(
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(true, 0.0, bf, total, fmt(bf)),
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(false, hw, total, bf, fmt(hf)),
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(true, webLeft, webLeft + bw, 0.0, fmt(bw)),
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(false, 0.0, hw, webLeft, fmt(hw))
                )
            }
            com.civileg.app.domain.calculations.column.ColumnShape.ELL -> {
                val lw = n(state.legWidth); val ld = n(state.legDepth); val lt = n(state.legThickness)
                listOf(
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(true, 0.0, lw, 0.0, fmt(lw)),
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(false, 0.0, ld, 0.0, fmt(ld)),
                    com.civileg.app.utils.ElementDxfDrawings.PolygonSectionDimension(false, 0.0, lt, lw, fmt(lt))
                )
            }
            else -> emptyList()
        }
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
        val cover = com.civileg.app.domain.calculations.column.ColumnCover.of(res)
        val snap = _uiState.value.snapshot
        // An inclined member is drawn at its angle. The elevation comes from the design's own numbers through
        // InclinedColumnElevation and reaches every output through the same scene, so the sheet, the DXF and the PDF cannot
        // disagree with the results card. The section and schedule parts stay with the vertical sheet: a cross-section does
        // not change with the lean, and re-deriving it here would be a second drawing of the same section.
        // A T or an L is drawn from its own section: the boundary the design formed, the tie inside it and the bars
        // where the design placed them, with one dimension line per entered number. The elevation and the bar-shapes
        // parts are a rectangle's, so they are not drawn for these shapes and the page says so rather than drawing a
        // rectangle - a sheet that pictures a rectangle under a T's results is a picture of a member nobody designed.
        val drawnSection = sectionOf(_uiState.value)
        if (drawnSection != null) {
            if (part == 1 || part == 3) return null
            val outline = drawnSection.outline ?: return null
            val placement = com.civileg.app.domain.calculations.column.ColumnBarPlacement.polygon(
                outline.pointsMm,
                cover,
                res.stirrups.diameter.toDouble(),
                res.reinforcement.diameter.toDouble(),
                res.reinforcement.numBars
            )
            val bars = placement.points ?: return null
            // The tie is not the boundary the bars sit on: it is inside them, its own centreline at cover + half a tie
            // from the faces. Drawing it on the bar centres would put the tie through the bars and shorten the cut
            // length by twice the bar diameter at every side.
            val tieCentre = com.civileg.app.domain.calculations.column.ColumnBarPlacement.offsetPolygon(
                outline.pointsMm, cover + res.stirrups.diameter.toDouble() / 2.0
            )
            return com.civileg.app.utils.ElementDxfDrawings.columnSectionPolygon(
                title = "COLUMN ${res.columnType}",
                outlineMm = outline.pointsMm,
                tieOutlineMm = tieCentre,
                tieCutMm = com.civileg.app.utils.ElementDxfDrawings.Detailing.tieCutPolygon(
                    tieCentre, res.stirrups.diameter.toDouble()
                ),
                barPointsMm = bars,
                mainBarDiaMm = res.reinforcement.diameter.toDouble(),
                tieDiaMm = res.stirrups.diameter.toDouble(),
                tieSpacingMm = res.stirrups.spacing.toDouble(),
                dimensions = sectionDimensionsOf(_uiState.value, drawnSection),
                fcuMpa = res.fcuMpa,
                fyMpa = res.fyMpa,
                statusWord = dxfStatusWord(res),
                warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
            )
        }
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
                    // The page enters no beam depth, and the member's ends ARE the faces ECP 6-8-1-3 (و) measures L0 from,
                    // so the elevation insets nothing and there is no note to print about a depth nobody can enter.
                    barDiaMm = res.reinforcement.diameter.toDouble(),
                    barsNote = "As = ${res.reinforcement.numBars} x ${res.reinforcement.diameter} mm " +
                        "(${res.reinforcementArea.toInt()} mm2), TIES ${res.stirrups.diameter} mm, SPACING ${res.stirrups.spacing.toInt()} mm",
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
                // The engine's lap, not the sheet's own: ColumnLap knows the branch and the 25.5.5.1 factors, and the
                // schedule reads the same field, so the drawing and the schedule cannot disagree about one splice.
                lapMm = res.columnLap?.takeIf { it.assessed }?.lengthMm ?: 0.0,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    // The line for the code this column was designed under, with the lap from the engine's own
                    // clause: one fixed sentence named SBC's tables and ECP's detailing on an ACI column too.
                    com.civileg.app.domain.calculations.column.ColumnSheetBasis.line(
                        res.code, res.columnLap?.takeIf { it.assessed }?.clause
                    ),
                    "Cut lengths PRELIMINARY (foot hook plus clear height plus lap). Steel cost NOT ISSUED"
                ),
                // Warnings change how a reader uses the sheet; the code notes stay in the report.
                warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn),
                part = part
            )
        }
        // A circular column's elevation is drawn now: in elevation the member is its silhouette, a rectangle the
        // diameter wide with the bars as vertical lines and the ties seen edge-on as horizontal lines, which is the same
        // drawing a rectangular column's elevation is. The cross-section stays with columnSectionCircular below, and the
        // bar-shapes part stays undrawn for a circle: its tie is a closed ring whose cut length is pi(D - 2c) plus the
        // hooks, and the rectangular sheet would print a rectangular stirrup - a shape the design did not use. A part
        // that is not drawn says so on the page rather than drawing the wrong shape.
        if ((part == 1 || part == 3) && res.columnType.contains("CIRCULAR", ignoreCase = true) &&
            res.reinforcement.numBars >= 4 && snap != null && snap.heightM > 0.0
        ) {
            return com.civileg.app.utils.ElementDxfDrawings.columnSheet(
                title = "COLUMN ${res.columnType}",
                widthMm = res.width.toDouble(),
                depthMm = res.width.toDouble(),
                heightMm = snap.heightM * 1000.0,
                coverMm = cover,
                barDiaMm = res.reinforcement.diameter.toDouble(),
                barCount = res.reinforcement.numBars,
                tieDiaMm = res.stirrups.diameter.toDouble(),
                tieSpacingMm = res.stirrups.spacing.toDouble(),
                fyMpa = snap.fy,
                lapMm = res.columnLap?.takeIf { it.assessed }?.lengthMm ?: 0.0,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    // The line for the code this column was designed under, with the lap from the engine's own
                    // clause: one fixed sentence named SBC's tables and ECP's detailing on an ACI column too.
                    com.civileg.app.domain.calculations.column.ColumnSheetBasis.line(
                        res.code, res.columnLap?.takeIf { it.assessed }?.clause
                    ),
                    "Cut lengths PRELIMINARY (foot hook plus clear height plus lap). Steel cost NOT ISSUED"
                ),
                warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn),
                part = part,
                // The tie is a closed ring, not a rectangle: pi (D - 2c - db) plus two 135 degree hooks, which is what
                // the bar-shapes panel prints and what its basis line states.
                circularTie = true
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
                // The three facts the section sheet printed nowhere: the cover the bars were placed at, the strengths
                // the design was formed at, and the verdict, worded once for the sheet and the block.
                fcuMpa = res.fcuMpa,
                fyMpa = res.fyMpa,
                statusWord = dxfStatusWord(res),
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
            fcuMpa = res.fcuMpa,
            fyMpa = res.fyMpa,
            statusWord = dxfStatusWord(res),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }

    /**
     * The verdict as the sheet writes it, from the same summary and the same one function the measured title block reads,
     * so a DXF section and a printed block cannot word one result two ways.
     */
    private fun dxfStatusWord(res: CalculatorEngine.ColumnResult): String =
        com.civileg.app.ui.compose.components.drawings.statusWord(
            com.civileg.app.ui.compose.components.drawings.columnDrawingSummary(res)
        )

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
        if (state.resultIsStale) return  // the result no longer matches the inputs or the rebar draft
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

                // The drawing, or the reason there is none.
                // A page whose drawing cannot be rendered does not get a picture of the phone in its place: a capture
                // of the screen carries the app's own buttons and is not a drawing, so an export that attached one
                // was claiming a drawing it did not have. The failure is named in the report instead.
                val render = com.civileg.app.utils.DxfBitmapRenderer.renderOrReason(buildDxfDrawing(context))
                val drawingBitmap = (render as? com.civileg.app.utils.DxfBitmapRenderer.RenderResult.Ok)?.bitmap
                val drawingFailure = (render as? com.civileg.app.utils.DxfBitmapRenderer.RenderResult.Failed)?.reason
                    ?.let { "The drawing could not be produced for this export: $it. No drawing is attached, and no picture of the screen is printed in its place." }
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
                    "Column's own weight, factored, inside that Pu" to
                        "${String.format("%.1f", (res.appliedAxial - snap.adjustedPu).coerceAtLeast(0.0))} kN",
                    // One Pu, and it is the one the section was checked against. The engine adds the column's own
                    // factored weight to the entered combination, so the loads alone were a smaller number than the
                    // design ran on: the sheet printed both and a reader had to choose. The own-weight part is named
                    // underneath instead of being folded in invisibly.
                    "Axial Load Pu = ${snap.gammaD} D + ${snap.gammaL} L + own weight" to "${String.format("%.1f", res.appliedAxial)} kN",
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
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.ECP -> "ECP 203 Eq 3-1: U = 1.4 D + 1.6 L"
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.ACI -> "ACI 318 clause 5.3: U = 1.2 D + 1.6 L"
                        snap.loadCombination == LoadCombination.DEAD_LIVE && snap.designCode == DesignCode.SBC -> "SBC 304 Table 5.3.1: U = 1.4 D + 1.7 L"
                        snap.loadCombination == LoadCombination.DEAD_ONLY && snap.designCode == DesignCode.ECP -> "ECP 203 Eq 3-1 with L = 0: U = 1.4 D"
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
                        "${String.format("%.1f", res.shearOnAxisKn)} kN - NOT DESIGNED: the stirrups are not checked against it (ECP 203 4-2-2-1 with the axial compression factor of Eq [4-31])"
                    } else {
                        val verdict = when (d.verdict) {
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.CONCRETE_ALONE -> "concrete alone carries it, minimum ties of 4-2-2-1-6"
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED -> "shear reinforcement required"
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.SECTION_INADEQUATE -> "section inadequate for this shear (Eq [4-27])"
                        }
                        "${String.format("%.1f", res.shearOnAxisKn)} kN - designed to ECP 203 4-2-2-1: q_u = ${String.format("%.2f", d.qU)} N/mm\u00B2, q_cu = ${String.format("%.2f", d.qCu)} N/mm\u00B2 (Eq [4-30] with the axial factor \u03b4c = ${String.format("%.3f", d.deltaC)} of [4-31]), q_su = ${String.format("%.2f", d.qSu)} N/mm\u00B2, A_st/s = ${String.format("%.3f", d.requiredSteelPerSpacingMm2PerMm)} mm\u00B2/mm, $verdict"
                    }
                }
                // No band word and no Yes/No when no ratio was formed. The ratio row below already says which input is
                // missing, and a "Short" or a "No" under it would be the verdict a reader takes away from the table.
                // An old saved result that carries no band keeps its own honest line: it was not recorded, which is not
                // a verdict either.
                // 6-4-1 (ج) is not a band: the member is outside Tables 6-7 and 6-8, so the row prints the clause and the
                // two numbers that prove it. A reader can check those; "not applicable" alone would be a shrug.
                val exempt = res.slendernessExempt
                val bandWord: String? = when {
                    res.slenderness == null -> null
                    exempt != null -> "not applicable - 6-4-1 (ج): Pu = " +
                        String.format("%.0f", exempt.puKn) + " kN does not exceed 0.04 fcu Ac = " +
                        String.format("%.0f", exempt.limitKn) + " kN"
                    res.slendernessClass != null -> res.slendernessClass.name
                    else -> "not recorded (saved before the band existed)"
                }
                // No Yes/No for an exempt member either: nothing was checked, so there is no slenderness verdict to give.
                val slenderWord: String? =
                    if (res.slenderness == null || exempt != null) null else if (res.isSlender) "Yes" else "No"
                val resultsMap = mutableMapOf(
                    "Status" to out.status.label,
                    "Axial Capacity" to out.axialCapacityText,
                    "Reinforcement" to res.reinforcement.barString,
                    "Stirrups" to if (res.shearOnAxisKn > 0.0) "${res.stirrups.description} (from the column rules, not from the shear above)" else res.stirrups.description,
                    // A refused slenderness prints no lambda: a zero here reads as a computed value, and "(checked as
                    // braced)" claims a basis the engine does not use. The row names the missing input instead, the same
                    // way the slenderness row on the page does.
                    // The ratio with the axis it belongs to. One number alone cannot tell a reader whether the column is
                    // slender in the direction it was drawn in or in the one it was not, and the two directions have
                    // different effective lengths whenever anything braces the member in one of them.
                    "Slenderness Ratio" to (res.slenderness?.let { lam ->
                        val x = res.slendernessAboutX
                        val y = res.slendernessAboutY
                        if (x == null || y == null) String.format("%.1f", lam)
                        else "lambda about X (in plane) = " + String.format("%.1f", x) +
                            ", about Y (out of plane) = " + String.format("%.1f", y) +
                            ". Governing: " + when (res.slendernessGoverningAxis) {
                                "X" -> "X, the in-plane axis"
                                "Y" -> "Y, the out-of-plane axis"
                                "BOTH" -> "both axes (equal)"
                                else -> "not named"
                            } + "."
                    } ?: ("not computed: " + slendernessMissingWords(res).ifBlank {
                        "the section and the clear height do not form a slenderness ratio"
                    })),
                    "Out-of-plane effective length" to (res.slendernessOutOfPlaneHeMm?.let { he ->
                        String.format("%.0f", he) + " mm - " + if (res.slendernessOutOfPlaneHeDeclared) "as entered"
                        else "nothing braces the member in that direction, so the length it has there is its own length"
                    } ?: "not computed"),
                    // Both rows are removed below when no ratio was formed. A class word or a Yes/No beside "not
                    // computed" is a verdict on a check that never ran, which is what this table used to print.
                    "Slenderness Class" to (bandWord ?: ""),
                    "Is Slender" to (slenderWord ?: ""),
                    "Inclination from vertical" to if (res.inclinationDeg > 0.0) "${String.format("%.2f", res.inclinationDeg)} deg" else "0 (vertical column)",
                    "Member length along the axis" to if (res.inclinationDeg > 0.0) "${String.format("%.1f", res.axisLengthMm)} mm" else "not applicable (vertical)",
                    "Shear on the section from the vertical load" to shearDesignRow,
                    "Horizontal force at the top" to if (res.horizontalKn > 0.0) "${String.format("%.1f", res.horizontalKn)} kN" else "none",
                    "Concrete Volume" to out.concreteVolumeText,
                    "Steel Weight (net)" to out.steelWeightText,
                    "Bar Bending Schedule" to out.bbsStatusText
                )
                if (bandWord == null) resultsMap.remove("Slenderness Class")
                if (slenderWord == null) resultsMap.remove("Is Slender")
                
                if (res.stirrups.zones.isNotEmpty()) {
                    res.stirrups.zones.forEachIndexed { i, zone ->
                        resultsMap["Tie Distribution Zone ${i+1}"] = "${zone.name}: ${zone.description} [${String.format("%.1f", (zone.endLocation-zone.startLocation)/1000.0)}m]"
                    }
                }
                if (!res.assessmentComplete) {
                    resultsMap["Assessment status"] = "PRELIMINARY - NOT FULLY CHECKED: a check this design needs did not run; the basis notes name which."
                }
                res.shearDesign?.let {
                    resultsMap["Shear design basis"] = "ECP 203 4-2-2-1 as written: q_u [4-24], q_umax [4-27], q_cu [4-30] raised by the axial factor \u03b4c of [4-31], q_su [4-33], A_st/s [4-34], \u03bc_min [4-40]. 4-2-2-1 is written for beams, and the two components of the section shear are combined on the section because the code is silent on an inclined column, not because it says so."
                }
                res.detailing?.let { d ->
                    val basis = when (d.criticalBasis) {
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.HO_OVER_SIX -> "Ho/6"
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.SECTION_SIDE -> "the larger section side"
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.FIVE_HUNDRED_MM -> "the 500 mm floor"
                    }
                    resultsMap["Critical length L0 at each end [6-8-1-3 (و)]"] =
                        "${String.format("%.1f", d.criticalLengthMm)} mm, governed by $basis"
                    resultsMap["Tie spacing in the critical region [6-8-2-2-3 (أ)]"] =
                        "${String.format("%.1f", d.tieSpacingCriticalMm)} mm"
                    resultsMap["First tie from the beam-column face"] = "${String.format("%.1f", d.firstTieFromFaceMm)} mm"
                    resultsMap["Tie spacing over the rest of the member"] = "${String.format("%.1f", d.tieSpacingElsewhereMm)} mm"
                    d.seismicConfinement?.let { zone ->
                        resultsMap["Tie spacing in the confinement zone"] =
                            "${String.format("%.1f", zone.tieSpacingInZoneMm)} mm over " +
                                "${String.format("%.0f", zone.confinementZoneLengthMm)} mm at each end"
                        val between = d.memberLengthMm - 2.0 * zone.confinementZoneLengthMm
                        if (d.memberLengthMm > 0.0) {
                            resultsMap["Tie spacing between the confinement zones"] =
                                if (between > 0.0) "${String.format("%.1f", zone.spacingOutsideZoneMm)} mm over " +
                                    "${String.format("%.0f", between)} mm between them"
                                else "the confinement zones meet: the member is confined over its full length"
                        }
                    }
                    resultsMap["Lap splices"] = if (d.lapSplicesPermitted) "permitted" else
                        "not permitted in an inclined column: full-length bars (project requirement, no clause number)"
                    resultsMap["Detailing basis"] =
                        "ECP 203 6-8-1-3 (و) and 6-8-2-2-3 (أ), read on the page. Ho is taken along the member axis, " +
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
                    designWarnings = ValidationNotes.of(_uiState.value.validationReport).english() +
                        listOfNotNull(drawingFailure),

                    titleEn = "Column Design Report - ${res.columnType}",
                    subtitle = "Code: $codeName  •  ${res.width}x${res.depth}mm, H=${h}m",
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
                    _uiState.update { it.copy(isExporting = false, errors = listOf(LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message))) }
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message)
                    onComplete(null)
                }
            }
        }
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same column's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedColumnId: Long = 0L

    /** The plan block this page was opened on, or -1 when it was opened on its own. */
    private var planElementId: Int = -1

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedColumnId = 0L }
        return savedDesignId to savedColumnId
    }

    fun saveColumn(projectId: Long, name: String, result: CalculatorEngine.ColumnResult) {
        val snap = _uiState.value.snapshot
        if (snap == null || _uiState.value.resultIsStale) {
            _errorMessage.value = LocaleHelper.text("حدّث التسليح أولاً", "Update the rebar first: the shown design is out of date")
            return
        }
        viewModelScope.launch {
            try {
                val (designId, columnId) = rowsFor(projectId)
                val rows = repository.saveColumnDesign(
                    projectId, name, result, snap.fcu, snap.fy, id = designId, detailId = columnId
                )
                savedDesignId = rows.designId
                savedColumnId = rows.detailId
                linkToPlan(projectId, rows.designId)
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /**
     * Records the saved design against the plan block this page was opened on.
     *
     * The design belongs to the block it was opened on, and a page opened on its own has none - the same rule the beam
     * page follows, and the reason this is a function rather than an `if` inside the save: the seam between the page and
     * the plan is the thing that was missing, so it is the thing a test can hold.
     */
    internal suspend fun linkToPlan(projectId: Long, designId: Long) {
        if (planElementId >= 0) planRepository.linkDesign(projectId, planElementId, designId)
    }

    /** Save this column as a new record instead of replacing the one this page wrote last. */
    fun saveColumnAsNew(projectId: Long, name: String, result: CalculatorEngine.ColumnResult) {
        savedDesignId = 0L
        savedColumnId = 0L
        saveColumn(projectId, name, result)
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
 * The slenderness inputs the engine was not given, in the words the engineer reads, for the results rows that would
 * otherwise print a number from a result that was not checked. English because every other label in that map is English;
 * the slenderness row on the screen localizes the same sentence from string resources.
 */
private fun slendernessMissingWords(res: CalculatorEngine.ColumnResult): String {
    val inputs = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
    return inputs.describe(
        keys = inputs.decode(res.slendernessNotAssessedInputs),
        label = {
            if (it == inputs.KEY_BRACING) "the bracing condition (braced / unbraced)"
            else "the end condition (fixed / pinned at each end)"
        },
        joiner = " and ",
        prefix = "",
        suffix = " not entered, so the effective length He was not formed (ECP 203 6-4-5)"
    )
}
