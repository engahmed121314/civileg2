package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.DesignVerdict
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.ShearWallReportInputs
import com.civileg.app.domain.calculations.ShearWallTypeChoice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.withContext

data class ShearWallUiState(
    // Wall type & shape. The type starts BLANK, not Ordinary: Ordinary is the least demanding type and detailing a
    // wall to it is a decision the engineer has to take, so a page nobody has touched refuses to design rather than
    // answering in the unsafe direction. calculate() names the missing choice.
    val wallType: String = "",

    val wallShape: String = "Rectangular",  // Rectangular, L-shaped, T-shaped
    val designCode: String = "ECP",
    // Geometry. Required inputs start blank: a prefilled field is a number the user did not enter, and
    // calculate() designs from whatever the field holds. The old prefilled set (4000/300/3.0/10/5000/800/
    // 3000/30/400/250/25) designed a wall nobody asked for, and its fyv of 250 MPa is not even a grade in
    // ECP 6-5-2-2-2 (240 or >= 350). A blank field is named by calculate() and produces no design.
    val wallLength: String = "",
    val wallThickness: String = "",
    val storyHeight: String = "",
    val numberOfStories: String = "",
    // Loads
    val axialLoad: String = "",
    val shearForce: String = "",
    val bendingMoment: String = "",
    // Materials
    val fcu: String = "",
    val fy: String = "",
    val fyv: String = "",
    val clearCover: String = "",
    // Flange (L/T walls)
    val flangeWidth: String = "0",
    val flangeThickness: String = "0",
    // Coupling beam
    val couplingBeamLength: String = "0",
    val couplingBeamHeight: String = "0",
    val couplingBeamClearSpan: String = "0",
    /** 6-8-3-7: the beam's effective depth, its diagonal steel and that steel's angle, plus the shear demand. */
    val couplingBeamEffectiveDepth: String = "",
    val couplingDiagonalBarCount: String = "",
    val couplingDiagonalBarDiameter: String = "",
    val couplingDiagonalAngleDeg: String = "",
    val couplingBeamShear: String = "",
    /** Clear storey height hu in mm. Blank = not entered, so the bw >= hu/10 check does not run. 0 or negative = invalid. */
    val clearHeight: String = "",
    val clearHeightError: Boolean = false,
    /** Effective depth d in mm for the Eq 6-65 wall shear check (ductile walls). Blank = not entered, so the shear check does not run. */
    val shearDepth: String = "",
    val shearDepthError: Boolean = false,
    /** ECP ductile walls: bars per end, their diameter and the zone length they are spread over. Blank = not entered, so the flexure does not run. */
    val endBarCount: String = "",
    val endBarDiameter: String = "",
    val endZoneLength: String = "",
    val endZoneError: Boolean = false,
    /** ECP 6-8-3-3-3 (d): the tie diameter, whose 24 x d term enters s0. Blank = not entered, and the sheet says the term was left out. */
    val tieDiameter: String = "",
    val tieDiameterError: Boolean = false,
    /**
     * true once the tie diameter field was edited. A field the user emptied on purpose refuses the tie spacing, which a
     * field he never entered does not: the two blanks are not the same input.
     */
    val tieDiameterTouched: Boolean = false,
    // Results
    val result: ShearWallResult? = null,
    /** The exact input the shown result was calculated from. Drawings and exports use this, never the live text fields. */
    val resultInput: ShearWallInput? = null,
    /** Snapshot of the screen inputs at calculation time (wall type, shape, code and every field). */
    val calcSnapshot: ShearWallUiState? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
)

/**
 * Rows of the PDF inputs table, from the calculated snapshot. d and hu are shown for ECP only (the other engines do not
 * use them). The rows themselves are built in ShearWallReportInputs, so the table can be checked without a renderer and
 * an input the design used cannot go missing from it again.
 */
internal fun shearWallPdfInputs(state: ShearWallUiState): Map<String, String> =
    ShearWallReportInputs.rows(
        ShearWallReportInputs.Source(
            wallTypeKey = state.wallType,
            wallShape = state.wallShape,
            designCode = state.designCode,
            wallLengthMm = state.wallLength,
            wallThicknessMm = state.wallThickness,
            storyHeightM = state.storyHeight,
            numberOfStories = state.numberOfStories,
            fcuMpa = state.fcu,
            fyMpa = state.fy,
            fyvMpa = state.fyv,
            axialLoadKn = state.axialLoad,
            shearForceKn = state.shearForce,
            bendingMomentKnm = state.bendingMoment,
            clearCoverMm = state.clearCover,
            shearDepthMm = state.shearDepth,
            clearHeightMm = state.clearHeight,
            endBarCount = state.endBarCount,
            endBarDiameter = state.endBarDiameter,
            endZoneLengthMm = state.endZoneLength,
            tieDiameterMm = state.tieDiameter,
            flangeWidthMm = state.flangeWidth,
            flangeThicknessMm = state.flangeThickness,
            couplingBeamLengthM = state.couplingBeamLength,
            couplingBeamHeightM = state.couplingBeamHeight,
            couplingBeamClearSpanM = state.couplingBeamClearSpan,
            couplingBeamEffectiveDepthMm = state.couplingBeamEffectiveDepth,
            couplingDiagonalBarCount = state.couplingDiagonalBarCount,
            couplingDiagonalBarDiameterMm = state.couplingDiagonalBarDiameter,
            couplingDiagonalAngleDeg = state.couplingDiagonalAngleDeg,
            couplingBeamShearKn = state.couplingBeamShear
        )
    )

/**
 * What an incomplete wall's verdict rests on: the checks the engine could not run, by name.
 *
 * [ShearWallResult.unassessed] is the engine's own list, so the sentence a sheet prints and the rows the page lists come
 * from one place. A wall marked incomplete with nothing on that list passes null, and [DesignVerdict] then says the
 * design states no basis rather than having one composed for it.
 */
internal fun shearWallIncompleteBasis(res: ShearWallResult): String? =
    if (res.unassessed.isEmpty()) null
    else "no check failed; these could not run: " + res.unassessed.joinToString(", ")

/** Rows of the PDF results table for the calculated snapshot [state]. Rows that exist for one code only are shown for that code only. */
internal fun shearWallPdfResults(state: ShearWallUiState, res: ShearWallResult): Map<String, String> {
    val resultsMap = mutableMapOf<String, String>()
    // A design short of complete says so, and says what it rests on: DesignVerdict builds the sentence and the basis is
    // the wall's own list of checks that could not run. The cell used to print the bare word PRELIMINARY, which told a
    // reader the review was unfinished and not one thing about which part - while the page itself named them.
    resultsMap["Overall verdict"] = if (res.verdict == ShearWallVerdict.INCOMPLETE)
        DesignVerdict.text(isSafe = true, basis = shearWallIncompleteBasis(res))
    else res.verdict.name
    resultsMap["Code basis"] = if (state.designCode == "ACI") "ACI 318 evaluated from SBC 304 text" else state.designCode
    resultsMap["Vertical Rebar"] = "${res.verticalReinforcement.bars}Φ${res.verticalReinforcement.diameter} @ ${res.verticalReinforcement.spacing}mm"
    resultsMap["Horizontal Rebar"] = "${res.horizontalReinforcement.bars}Φ${res.horizontalReinforcement.diameter} @ ${res.horizontalReinforcement.spacing}mm"
    when {
        res.boundaryElementReinforcement != null -> res.boundaryElementType?.let {
            resultsMap["Boundary Element"] = it.displayName
        }
        res.boundaryElementType == com.civileg.app.domain.BoundaryElementType.NONE &&
            state.wallType == WallType.ORDINARY.name -> resultsMap["Boundary Element"] = "n/a (ordinary wall)"
    }
    // The tie the end-zone bars are tied with and the s0 it produced, in the words the result card uses. The row reads
    // the result, never the input: a PDF that printed the bound where the engine refused s0 would state a spacing the
    // design did not compute, and the sheet would disagree with the screen beside it.
    if (res.boundaryElementReinforcement != null) {
        val tieDia = res.boundaryElementTieDiameterMm
        val tieS = res.boundaryElementTieSpacingMm
        resultsMap["End-zone ties (6-8-2-3-2)"] = when {
            tieDia != null && tieS != null -> "Φ${"%.0f".format(tieDia)} @ ${"%.0f".format(tieS)} mm"
            tieS == null -> "not computed: tie diameter field emptied"
            else -> "${"%.0f".format(tieS)} mm (bound: tie diameter not entered)"
        }
    }
    resultsMap["Concrete/Story"] = "${"%.3f".format(res.concreteVolumePerStory)} m³"
    // The weight follows the bars the engine selected, and those bars are designed where the wall is designed:
    // the tension-side vertical row above is a design against Mu, and the callout on the sheet is its outcome.
    // So the row carries no "indicative" qualifier. Where the engine did not design, the verdict row already
    // prints PRELIMINARY, which is where that caveat belongs.
    resultsMap["Steel/Story"] = "${"%.1f".format(res.steelWeightPerStory)} kg"
    resultsMap["Utilization"] = if (res.utilizationRatio.isNaN()) "n/a" else "${(res.utilizationRatio * 100).toInt()}%"
    // Rows that exist for one code only are shown for that code only (the hu/bw thickness row is ECP-only in the engine).
    if (state.designCode == "ECP") {
        if (res.safetyChecks.any { it.name.startsWith("Thickness (hu/bw") }) {
            resultsMap["Thickness check bw >= hu/10"] = if (res.slendernessOk) "PASS" else "FAIL"
        }
        resultsMap["hu / bw"] = if (res.slendernessRatio > 0.0) String.format("%.1f", res.slendernessRatio) else "-"
    }
    // A check that produced no row prints no row: no status text stands in for it.
    return resultsMap
}

private fun ShearWallUiState.inputKey(): List<Any?> = listOf(
    wallType, wallShape, designCode, wallLength, wallThickness, storyHeight, numberOfStories,
    axialLoad, shearForce, bendingMoment, fcu, fy, fyv, clearCover, flangeWidth, flangeThickness,
    couplingBeamLength, couplingBeamHeight, couplingBeamClearSpan, clearHeight, shearDepth,
    endBarCount, endBarDiameter, endZoneLength, tieDiameter, couplingBeamEffectiveDepth,
    couplingDiagonalBarCount, couplingDiagonalBarDiameter, couplingDiagonalAngleDeg, couplingBeamShear)

/** True when a result is shown and any input (or the code) was edited since it was calculated. */
fun ShearWallUiState.inputsChanged(): Boolean = calcSnapshot?.let { it.inputKey() != inputKey() } ?: false

@HiltViewModel
class ShearWallViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    /** The input of the shown result: the sheet draws this, not the text fields the user may have edited since. */
    private var lastInput: ShearWallInput? = null

    private val _uiState = MutableStateFlow(ShearWallUiState())
    val uiState: StateFlow<ShearWallUiState> = _uiState.asStateFlow()


    // Pending drawing bitmap for PDF export (set by UI before export)
    var pendingDrawingBitmap: android.graphics.Bitmap? = null


    fun updateWallType(type: WallType) {
        _uiState.update { it.copy(wallType = ShearWallTypeChoice.keyOf(type)) }
        calculate()
    }

    fun updateWallShape(shape: String) {
        _uiState.update { it.copy(wallShape = shape) }
        // Show/hide flange fields
    }

    fun updateDesignCode(code: String) {
        _uiState.update { it.copy(designCode = code) }
        calculate()
    }

    fun updateGeometry(
        wallLength: String? = null,
        wallThickness: String? = null,
        storyHeight: String? = null,
        numberOfStories: String? = null
    ) {
        _uiState.update {
            it.copy(
                wallLength = wallLength ?: it.wallLength,
                wallThickness = wallThickness ?: it.wallThickness,
                storyHeight = storyHeight ?: it.storyHeight,
                numberOfStories = numberOfStories ?: it.numberOfStories
            )
        }
    }

    fun updateLoads(
        axialLoad: String? = null,
        shearForce: String? = null,
        bendingMoment: String? = null
    ) {
        _uiState.update {
            it.copy(
                axialLoad = axialLoad ?: it.axialLoad,
                shearForce = shearForce ?: it.shearForce,
                bendingMoment = bendingMoment ?: it.bendingMoment
            )
        }
    }

    fun updateMaterials(
        fcu: String? = null,
        fy: String? = null,
        fyv: String? = null,
        clearCover: String? = null
    ) {
        _uiState.update {
            it.copy(
                fcu = fcu ?: it.fcu,
                fy = fy ?: it.fy,
                fyv = fyv ?: it.fyv,
                clearCover = clearCover ?: it.clearCover
            )
        }
    }

    fun updateFlange(
        flangeWidth: String? = null,
        flangeThickness: String? = null
    ) {
        _uiState.update {
            it.copy(
                flangeWidth = flangeWidth ?: it.flangeWidth,
                flangeThickness = flangeThickness ?: it.flangeThickness
            )
        }
    }

    fun updateShearDepth(value: String) {
        _uiState.update { it.copy(shearDepth = value, shearDepthError = false) }
    }

    fun updateTieDiameter(value: String) {
        _uiState.update { it.copy(tieDiameter = value, tieDiameterError = false, tieDiameterTouched = true) }
    }

    fun updateEndZone(count: String? = null, diameter: String? = null, length: String? = null) {
        _uiState.update {
            it.copy(
                endBarCount = count ?: it.endBarCount,
                endBarDiameter = diameter ?: it.endBarDiameter,
                endZoneLength = length ?: it.endZoneLength,
                endZoneError = false
            )
        }
    }

    fun updateClearHeight(value: String) {
        _uiState.update { it.copy(clearHeight = value, clearHeightError = false) }
    }

    fun updateCoupling(
        couplingBeamLength: String? = null,
        couplingBeamHeight: String? = null,
        couplingBeamClearSpan: String? = null,
        couplingBeamEffectiveDepth: String? = null,
        couplingDiagonalBarCount: String? = null,
        couplingDiagonalBarDiameter: String? = null,
        couplingDiagonalAngleDeg: String? = null,
        couplingBeamShear: String? = null
    ) {
        _uiState.update {
            it.copy(
                couplingBeamLength = couplingBeamLength ?: it.couplingBeamLength,
                couplingBeamHeight = couplingBeamHeight ?: it.couplingBeamHeight,
                couplingBeamClearSpan = couplingBeamClearSpan ?: it.couplingBeamClearSpan,
                couplingBeamEffectiveDepth = couplingBeamEffectiveDepth ?: it.couplingBeamEffectiveDepth,
                couplingDiagonalBarCount = couplingDiagonalBarCount ?: it.couplingDiagonalBarCount,
                couplingDiagonalBarDiameter = couplingDiagonalBarDiameter ?: it.couplingDiagonalBarDiameter,
                couplingDiagonalAngleDeg = couplingDiagonalAngleDeg ?: it.couplingDiagonalAngleDeg,
                couplingBeamShear = couplingBeamShear ?: it.couplingBeamShear
            )
        }
    }

    fun calculate() {
        val state = _uiState.value
        // Required inputs: a blank or invalid field is an error, never a silent default (no invented 3 m, 10 stories, f 30, fy 400 ...).
        fun req(label: String, text: String): Double? = text.trim().toDoubleOrNull()
        // The type is a decision, not a field: a wall left on Ordinary is detailed to the ordinary clauses with no
        // boundary element and no end zone, so an untouched page would under-design a wall that is actually special.
        // It is refused with its own sentence rather than added to the numeric list below, because "enter a number
        // for: Wall type" would be the page asking the wrong question.
        val wallTypeChoice = ShearWallTypeChoice.of(state.wallType)
        if (wallTypeChoice == null) {
            _uiState.update { it.copy(errors = listOf(LocaleHelper.text(
                "لم يتم الحساب، اختر نوع الحائط: عادي أو خاص أو مقرون. النوع يحدد البنود التي يُفصَّل عليها الحائط، فحائط يُترك على «عادي» يُفصَّل كحائط عادي.",
                "Not calculated. Choose the wall type: Ordinary, Special or Coupled. The type sets the clauses the wall is detailed to, and a wall left on Ordinary would be detailed as an ordinary wall."))) }
            return
        }
        val missing = mutableListOf<String>()
        val wallLenN = req("Wall length", state.wallLength).also { if (it == null) missing.add("Wall length") }
        val wallThkN = req("Wall thickness", state.wallThickness).also { if (it == null) missing.add("Wall thickness") }
        val storyHmN = req("Story height", state.storyHeight).also { if (it == null) missing.add("Story height") }
        val numStoriesD = state.numberOfStories.trim().toIntOrNull().also { if (it == null) missing.add("Number of stories") }
        val axialN = req("Pu", state.axialLoad).also { if (it == null) missing.add("Pu") }
        val shearN = req("Vu", state.shearForce).also { if (it == null) missing.add("Vu") }
        val momentN = req("Mu", state.bendingMoment).also { if (it == null) missing.add("Mu") }
        val fcuN = req("f", state.fcu).also { if (it == null) missing.add("Concrete strength") }
        val fyN = req("fy", state.fy).also { if (it == null) missing.add("fy") }
        val fyvN = req("fyv", state.fyv).also { if (it == null) missing.add("fyv") }
        val coverN = req("cover", state.clearCover).also { if (it == null) missing.add("Clear cover") }
        if (missing.isNotEmpty()) {
            _uiState.update { it.copy(errors = listOf(LocaleHelper.text("لم يتم الحساب، أدخل قيمة لكل من: " + missing.joinToString(", "), "Not calculated. Enter a number for: " + missing.joinToString(", ")))) }
            return
        }
        val wallLen = wallLenN!!; val wallThk = wallThkN!!; val axial = axialN!!; val shear = shearN!!; val moment = momentN!!
        val fcu = fcuN!!; val fy = fyN!!; val fyv = fyvN!!; val cover = coverN!!
        val storyH = storyHmN!! * 1000.0  // m → mm
        val numStories = numStoriesD!!
        val flangeW = state.flangeWidth.toDoubleOrNull() ?: 0.0
        val flangeT = state.flangeThickness.toDoubleOrNull() ?: 0.0
        val cbLen = state.couplingBeamLength.toDoubleOrNull() ?: 0.0
        val cbH = state.couplingBeamHeight.toDoubleOrNull() ?: 0.0
        val cbSpan = state.couplingBeamClearSpan.toDoubleOrNull() ?: 0.0
        val cbD = state.couplingBeamEffectiveDepth.trim().toDoubleOrNull()
        val cbDiagN = state.couplingDiagonalBarCount.trim().toIntOrNull()
        val cbDiagD = state.couplingDiagonalBarDiameter.trim().toDoubleOrNull()
        val cbDiagA = state.couplingDiagonalAngleDeg.trim().toDoubleOrNull()
        val cbShear = state.couplingBeamShear.trim().toDoubleOrNull()
        // Blank = not entered (optional). A typed value must be a positive number.
        val huText = state.clearHeight.trim()
        val clearH: Double? = if (huText.isEmpty()) null else huText.toDoubleOrNull()
        if (huText.isNotEmpty() && (clearH == null || clearH <= 0.0)) {
            _uiState.update { it.copy(clearHeightError = true, errors = listOf("Clear storey height hu must be greater than 0 mm, or left blank")) }
            return
        }

        val dText = state.shearDepth.trim()
        val shearD: Double? = if (dText.isEmpty()) null else dText.toDoubleOrNull()
        if (dText.isNotEmpty() && (shearD == null || shearD <= 0.0 || shearD > wallLen)) {
            _uiState.update { it.copy(shearDepthError = true, errors = listOf("Effective depth d must be greater than 0 and not more than the wall length, or left blank")) }
            return
        }

        // Pu is entered as compression. A wall in net tension is outside this page, so it says so here instead of failing in a guard.
        if (axial < 0.0) {
            _uiState.update { it.copy(errors = listOf(LocaleHelper.text("القوة المحورية تدخل كضغط (صفر أو أكثر)، والحائط المعرض لشد صافٍ خارج نطاق هذه الصفحة ولم يتم حسابه", "Pu is entered as a compression force (zero or more). A wall in net tension is outside this page and is not calculated."))) }
            return
        }

        // The end-zone bars of a ductile ECP wall are all or none: a part-entered arrangement cannot run the flexure.
        var endCount: Int? = null; var endDia: Double? = null; var endLen = 0.0
        if (state.designCode == "ECP" && state.wallType != WallType.ORDINARY.name) {
            val nT = state.endBarCount.trim(); val dT = state.endBarDiameter.trim(); val lT = state.endZoneLength.trim()
            if (nT.isNotEmpty() || dT.isNotEmpty() || lT.isNotEmpty()) {
                val n = nT.toIntOrNull(); val dd = dT.toDoubleOrNull(); val ll = lT.toDoubleOrNull()
                if (n == null || n < 2 || dd == null || dd <= 0.0 || ll == null || ll <= 2 * cover || ll > wallLen / 2.0) {
                    _uiState.update { it.copy(endZoneError = true, errors = listOf("End-zone bars: enter the number per end (2 or more), the diameter and a zone length longer than twice the cover and not more than half the wall length, or leave all three blank")) }
                    return
                }
                endCount = n; endDia = dd; endLen = ll
            }
        }

        // The tie diameter is optional and independent of the end-zone bars: it only narrows s0.
        var tieDia: Double? = null
        val tieT = state.tieDiameter.trim()
        if (tieT.isNotEmpty()) {
            val d = tieT.toDoubleOrNull()
            if (d == null || d <= 0.0) {
                _uiState.update { it.copy(tieDiameterError = true, errors = listOf("Tie diameter: enter a diameter in mm, or leave it blank")) }
                return
            }
            tieDia = d
        }
        // A field the user typed in and then emptied is a refusal, not a blank: the engine refuses s0 for it.
        val tieCleared = tieT.isEmpty() && state.tieDiameterTouched


        viewModelScope.launch {
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _uiState.update { it.copy(isLoading = true) }
            try {
                InputGuard.positive("wallLength", wallLen)
                InputGuard.positive("wallThickness", wallThk)
                InputGuard.positive("storyHeight", storyH)
                InputGuard.positive("numberOfStories", numStories)
                InputGuard.nonNegative("axialLoad", axial)         // FIX: guard force inputs
                InputGuard.nonNegative("shearForce", shear)         // FIX: guard force inputs
                InputGuard.nonNegative("bendingMoment", moment)     // FIX: guard force inputs
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("fyv", fyv)
                InputGuard.positive("clearCover", cover)
                val input = ShearWallInput(
                    wallType = wallTypeChoice,
                    wallLength = wallLen,
                    wallThickness = wallThk,
                    wallHeight = storyH,
                    numberOfStories = numStories,
                    axialLoad = axial,
                    shearForce = shear,
                    bendingMoment = moment,
                    fcu = fcu,
                    fy = fy,
                    fyv = fyv,
                    clearCover = cover,
                    flangeWidth = flangeW,
                    flangeThickness = flangeT,
                    couplingBeamLength = cbLen,
                    couplingBeamHeight = cbH,
                    couplingBeamClearSpan = cbSpan,
                    couplingBeamEffectiveDepth = cbD,
                    couplingDiagonalBarCount = cbDiagN,
                    couplingDiagonalBarDiameter = cbDiagD,
                    couplingDiagonalAngleDeg = cbDiagA,
                    couplingBeamShear = cbShear,
                    clearHeight = clearH,
                    shearDepth = shearD,
                    endZoneLength = endLen,
                    endBarCount = endCount,
                    endBarDiameter = endDia,
                    tieDiameter = tieDia,
                    tieDiameterCleared = tieCleared
                )

                val domainCode = when (state.designCode) {
                    "ACI" -> DesignCode.ACI
                    "SBC" -> DesignCode.SBC
                    else -> DesignCode.ECP
                }
                val designer = CalculationFactory.getShearWallDesign(domainCode)

                val result = withContext(Dispatchers.Default) { designer.designWall(input) }
                lastInput = input
                _uiState.update { it.copy(result = result, resultInput = input, calcSnapshot = state.copy(result = null, resultInput = null, calcSnapshot = null, isLoading = false, isExporting = false, errors = emptyList()), isLoading = false, errors = emptyList()) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errors = listOf(e.message ?: "Error")) }
            }
        }
    }

    /** Standalone DXF sheet for the shown result. Everything comes from the calculated input and snapshot, never the live text fields. */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val state = _uiState.value
        val snap = state.calcSnapshot ?: return null
        val res = state.result ?: return null
        val inp = state.resultInput ?: return null
        // What the sheet draws and what it does not, in the same words the page uses for the tie: the three states
        // (both entered, diameter emptied, spacing only as a bound) have to survive onto paper, and a sheet that drew a
        // bound as though it were a value would be the same error the card refuses to print.
        val tieDia = res.boundaryElementTieDiameterMm
        val tieS = res.boundaryElementTieSpacingMm
        val tieDrawn = tieS != null && tieS > 0.0
        val lines = mutableListOf(
            "ONE STORY ELEVATION. BOUNDARY ELEMENT TIES: " + com.civileg.app.domain.ShearWallTieText.of(tieDia, tieS) +
                (if (tieDrawn) ". DRAWN OVER THE LOWER 0.3 H AT THAT PITCH. " else ". NOT DRAWN. ") +
                "BOUNDARY ELEMENT AND COUPLING BEAM BAR SCHEDULES NOT DRAWN."
        )
        // The code itself is printed in the title block beside the scale, which is where a sheet states its basis. What
        // stays here is the qualifier: on ACI the clauses are SBC 304's text read as ACI, and that sentence is a warning
        // about the numbers rather than the name of the code.
        if (snap.designCode == "ACI") lines.add("ACI 318 EVALUATED FROM SBC 304 TEXT")
        lines.add("VERDICT: " + if (res.verdict == com.civileg.app.domain.ShearWallVerdict.INCOMPLETE)
            DesignVerdict.text(isSafe = true, basis = shearWallIncompleteBasis(res)) else res.verdict.name)
        res.safetyChecks.forEach { lines.add("${it.name}: ${"%.3f".format(it.value)} / ${"%.3f".format(it.limit)} ${it.unit} ${if (it.isSafe) "PASS" else "FAIL"}") }
        return com.civileg.app.utils.ElementDxfDrawings.wallElevation(
            title = "SHEAR WALL " + (ShearWallTypeChoice.of(snap.wallType)?.displayName ?: "WALL TYPE NOT CHOSEN"),
            widthMm = inp.wallLength,
            heightMm = inp.wallHeight,
            coverMm = inp.clearCover,
            thicknessMm = inp.wallThickness,
            summaryLines = lines,
            verticalBarDiaMm = res.verticalReinforcement.diameter.toDouble(),
            verticalSpacingMm = res.verticalReinforcement.spacing.toDouble(),
            horizontalBarDiaMm = res.horizontalReinforcement.diameter.toDouble(),
            horizontalSpacingMm = res.horizontalReinforcement.spacing.toDouble(),
            tieSpacingMm = tieS ?: 0.0,
            codeLabel = snap.designCode
        )
    }

    private fun blockIfStale(): Boolean {
        val st = _uiState.value
        if (st.result == null || st.calcSnapshot == null) {
            _uiState.update { it.copy(errors = listOf(LocaleHelper.text("لا يوجد ما يمكن تصديره، احسب أولاً", "Nothing to export: calculate first"))) }
            return true
        }
        if (st.inputsChanged()) {
            _uiState.update { it.copy(errors = listOf(LocaleHelper.text("تغيرت المدخلات، أعد الحساب قبل التصدير", "Inputs changed since the last calculation: recalculate before exporting"))) }
            return true
        }
        return false
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        if (blockIfStale()) { onComplete(null); return }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "ShearWall",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        if (blockIfStale()) { pendingDrawingBitmap = null; onComplete(null); return }
        val live = _uiState.value
        val state = live.calcSnapshot!!   // every input shown comes from the calculated snapshot
        val res = live.result ?: return

        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "ShearWall_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = shearWallPdfInputs(state)
                val resultsMap = shearWallPdfResults(state, res)
                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(
                        name = it.name, calculated = it.value,
                        limit = it.limit, unit = it.unit, passed = it.isSafe,
                        direction = it.direction
                    )
                }

                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم حائط قص",
                    titleEn = "Shear Wall Design Report",
                    subtitle = "${ShearWallTypeChoice.of(state.wallType)?.displayName ?: ""} — ${state.designCode}",
                    designType = ShearWallTypeChoice.of(state.wallType)?.displayName ?: "",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.verdict == com.civileg.app.domain.ShearWallVerdict.PASS,
                    assessmentPending = res.verdict == com.civileg.app.domain.ShearWallVerdict.INCOMPLETE,
                    drawingBitmap = pendingDrawingBitmap,
                    // The page draws a sheet, and the report was handed a screen capture in its place: the same buildDxfDrawing()
                    // the DXF control exports is what belongs on the paper. Passing it here is the whole change - the sheet was
                    // already produced one button away and the report never asked for it.
                    drawing = buildDxfDrawing(),
                    calculationSteps = res.calculationSteps,
                    outputPath = file.absolutePath
                ).pdfFile
                pendingDrawingBitmap = null  // consume after use

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false) }
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExporting = false, errors = listOf(LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message))) }
                    onComplete(null)
                }
            }
        }
    }

    fun reset() {
        _uiState.value = ShearWallUiState()
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _uiState.value.result ?: return
        viewModelScope.launch {
            try {
                repository.saveShearWallDesign(projectId, name, res)
            } catch (e: Exception) {
                _uiState.update { it.copy(errors = listOf(LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message))) }
            }
        }
    }
}
