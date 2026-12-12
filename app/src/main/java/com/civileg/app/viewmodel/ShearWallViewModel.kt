package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.shearwall.MissingInput
import com.civileg.app.domain.calculations.shearwall.ShearWallMissingInputs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.withContext

data class ShearWallUiState(
    // Wall class. The page asks the two questions the code distinguishes instead of asking the user to name his wall,
    // and the engine takes the class the answers give. Both start unanswered: no default, because a class nobody
    // chose is exactly the defect this page used to have (a special wall detailed as ordinary, silently).
    /** Is this wall part of the structural system resisting the lateral earthquake loads? null = not answered. */
    val lateralSystemWall: Boolean? = null,
    /** Ductile wall only: is it linked to an adjacent wall by coupling beams? null = not answered. */
    val coupledByBeams: Boolean? = null,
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
    /** Clear storey height hu in mm. Blank = not entered, so the bw >= hu/10 check does not run. 0 or negative = invalid. */
    val clearHeight: String = "",
    val clearHeightError: Boolean = false,
    /** Effective depth d in mm for the Eq 6-65 wall shear check (ductile walls). Blank = not entered, so the shear check does not run. */
    val shearDepth: String = "",
    val shearDepthError: Boolean = false,
    /** ECP ductile walls: bars per end, their diameter and the zone length they are spread over. Blank = not entered, so the flexure does not run. */
    val endBarCount: String = "",
    val endBarDiameter: String = "",
    /** Tie bar diameter in mm for the 24 x tie-diameter term of s0 (6-8-2-3-2 item (ي)). Blank = not entered, so
     *  that term is printed as not applied and the spacing the page reports is an upper bound on s0. */
    val tieBarDiameter: String = "",
    val tieBarDiameterError: Boolean = false,
    val endZoneLength: String = "",
    val endZoneError: Boolean = false,
    // Results
    val result: ShearWallResult? = null,
    /** The exact input the shown result was calculated from. Drawings and exports use this, never the live text fields. */
    val resultInput: ShearWallInput? = null,
    /** Snapshot of the screen inputs at calculation time (wall type, shape, code and every field). */
    val calcSnapshot: ShearWallUiState? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
) {
    /** The class the two answers give; null while a question the class needs is unanswered. */
    val wallType: WallType? get() = wallTypeFor(lateralSystemWall, coupledByBeams)

    /** Ductile wall: the d, hu and end-zone inputs belong to it. An unanswered class is not a ductile wall. */
    val isDuctileWall: Boolean get() = wallType != null && wallType != WallType.ORDINARY

    val isCoupledWall: Boolean get() = wallType == WallType.COUPLED
}

/** Rows of the PDF inputs table, from the calculated snapshot. d and hu are shown for ECP only (the other engines do not use them). */
internal fun shearWallPdfInputs(state: ShearWallUiState): Map<String, String> {
    val inputsMap = mapOf(
        "Wall class" to (state.wallType?.sheetBasis ?: "not answered"),
        "Wall Shape" to state.wallShape,
        "Wall Length" to "${state.wallLength} mm",
        "Wall Thickness" to "${state.wallThickness} mm",
        "Story Height" to "${state.storyHeight} m",
        "Number of Stories" to state.numberOfStories,
        (if (state.designCode != "ECP") "f'c (cylinder)" else "fcu") to "${state.fcu} MPa",
        "fy" to "${state.fy} MPa",
        "fyv" to "${state.fyv} MPa",
        "Pu" to "${state.axialLoad} kN",
        "Vu" to "${state.shearForce} kN",
        "Mu" to "${state.bendingMoment} kN.m",
        "Design Code" to state.designCode
    ).toMutableMap().also { m ->
        if (state.designCode == "ECP") {
            m["Effective depth d (Eq 6-65)"] = if (state.shearDepth.isBlank()) "not entered" else "${state.shearDepth} mm"
            m["Clear storey height hu"] = if (state.clearHeight.isBlank()) "not entered" else "${state.clearHeight} mm"
            if (state.isDuctileWall) {
                m["End-zone bars per end"] = if (state.endBarCount.isBlank() || state.endBarDiameter.isBlank()) "not entered" else "${state.endBarCount} T${state.endBarDiameter}"
                m["End-zone length"] = if (state.endZoneLength.isBlank()) "not entered" else "${state.endZoneLength} mm"
                m["Tie bar diameter"] = if (state.tieBarDiameter.isBlank()) "not entered" else "${state.tieBarDiameter} mm"
            }
        }
    }
    return inputsMap
}

/** Rows of the PDF results table for the calculated snapshot [state]. Rows that exist for one code only are shown for that code only. */
internal fun shearWallPdfResults(state: ShearWallUiState, res: ShearWallResult): Map<String, String> {
    val resultsMap = mutableMapOf<String, String>()
    // A design short of complete says so: the row prints PRELIMINARY, never an empty cell that reads as a pass.
    resultsMap["Overall verdict"] = if (res.verdict == ShearWallVerdict.INCOMPLETE) "PRELIMINARY" else res.verdict.name
    resultsMap["Code basis"] = if (state.designCode == "ACI") "ACI 318-14 evaluated from SBC 304-CR-18 text" else state.designCode
    resultsMap["Vertical Rebar"] = "${res.verticalReinforcement.bars}Φ${res.verticalReinforcement.diameter} @ ${res.verticalReinforcement.spacing}mm"
    resultsMap["Horizontal Rebar"] = "${res.horizontalReinforcement.bars}Φ${res.horizontalReinforcement.diameter} @ ${res.horizontalReinforcement.spacing}mm"
    when {
        res.boundaryElementReinforcement != null -> res.boundaryElementType?.let {
            resultsMap["Boundary Element"] = it.displayName
        }
        res.boundaryElementType == com.civileg.app.domain.BoundaryElementType.NONE &&
            state.wallType == WallType.ORDINARY -> resultsMap["Boundary Element"] = "n/a (ordinary wall)"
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
    lateralSystemWall, coupledByBeams, wallShape, designCode, wallLength, wallThickness, storyHeight, numberOfStories,
    axialLoad, shearForce, bendingMoment, fcu, fy, fyv, clearCover, flangeWidth, flangeThickness,
    couplingBeamLength, couplingBeamHeight, couplingBeamClearSpan, clearHeight, shearDepth,
    endBarCount, endBarDiameter, endZoneLength, tieBarDiameter)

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


    /** The role the code asks about (ECP 203-2025 6-8-3-1). Answering it re-derives the class and recalculates. */
    fun updateLateralSystemWall(partOfLateralSystem: Boolean) {
        _uiState.update {
            it.copy(
                lateralSystemWall = partOfLateralSystem,
                // A wall outside the lateral system has no coupling answer: the question no longer applies, and a
                // stale answer would decide the class of a different wall.
                coupledByBeams = if (partOfLateralSystem) it.coupledByBeams else null
            )
        }
        calculate()
    }

    /** Ductile walls only: linked to an adjacent wall by coupling beams (ECP 203-2025 6-8-3-7). */
    fun updateCoupledByBeams(coupled: Boolean) {
        _uiState.update { it.copy(coupledByBeams = coupled) }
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

    fun updateTieBarDiameter(value: String) {
        _uiState.update { it.copy(tieBarDiameter = value, tieBarDiameterError = false) }
    }

    fun updateClearHeight(value: String) {
        _uiState.update { it.copy(clearHeight = value, clearHeightError = false) }
    }

    fun updateCoupling(
        couplingBeamLength: String? = null,
        couplingBeamHeight: String? = null,
        couplingBeamClearSpan: String? = null
    ) {
        _uiState.update {
            it.copy(
                couplingBeamLength = couplingBeamLength ?: it.couplingBeamLength,
                couplingBeamHeight = couplingBeamHeight ?: it.couplingBeamHeight,
                couplingBeamClearSpan = couplingBeamClearSpan ?: it.couplingBeamClearSpan
            )
        }
    }

    fun calculate() {
        val state = _uiState.value
        // Required inputs: a blank or invalid field is an error, never a silent default (no invented 3 m, 10 stories, f 30, fy 400 ...).
        fun req(field: MissingInput, text: String): Double? = text.trim().toDoubleOrNull()
        val missing = mutableListOf<MissingInput>()
        // The wall class first: it is the first question on the page, and it is not a number.
        val wallClass = state.wallType
        if (wallClass == null) {
            missing.add(
                if (state.lateralSystemWall == true) ShearWallMissingInputs.couplingBeams
                else ShearWallMissingInputs.wallClass
            )
        }
        val wallLenN = req(ShearWallMissingInputs.wallLength, state.wallLength).also { if (it == null) missing.add(ShearWallMissingInputs.wallLength) }
        val wallThkN = req(ShearWallMissingInputs.wallThickness, state.wallThickness).also { if (it == null) missing.add(ShearWallMissingInputs.wallThickness) }
        val storyHmN = req(ShearWallMissingInputs.storyHeight, state.storyHeight).also { if (it == null) missing.add(ShearWallMissingInputs.storyHeight) }
        val numStoriesD = state.numberOfStories.trim().toIntOrNull().also { if (it == null) missing.add(ShearWallMissingInputs.numberOfStories) }
        val axialN = req(ShearWallMissingInputs.axialLoad, state.axialLoad).also { if (it == null) missing.add(ShearWallMissingInputs.axialLoad) }
        val shearN = req(ShearWallMissingInputs.shearForce, state.shearForce).also { if (it == null) missing.add(ShearWallMissingInputs.shearForce) }
        val momentN = req(ShearWallMissingInputs.bendingMoment, state.bendingMoment).also { if (it == null) missing.add(ShearWallMissingInputs.bendingMoment) }
        val fcuN = req(ShearWallMissingInputs.concreteStrength, state.fcu).also { if (it == null) missing.add(ShearWallMissingInputs.concreteStrength) }
        val fyN = req(ShearWallMissingInputs.fy, state.fy).also { if (it == null) missing.add(ShearWallMissingInputs.fy) }
        val fyvN = req(ShearWallMissingInputs.fyv, state.fyv).also { if (it == null) missing.add(ShearWallMissingInputs.fyv) }
        val coverN = req(ShearWallMissingInputs.clearCover, state.clearCover).also { if (it == null) missing.add(ShearWallMissingInputs.clearCover) }
        if (missing.isNotEmpty()) {
            _uiState.update { it.copy(errors = listOf(ShearWallMissingInputs.sentence(missing))) }
            return
        }
        val wallType = wallClass!!
        val wallLen = wallLenN!!; val wallThk = wallThkN!!; val axial = axialN!!; val shear = shearN!!; val moment = momentN!!
        val fcu = fcuN!!; val fy = fyN!!; val fyv = fyvN!!; val cover = coverN!!
        val storyH = storyHmN!! * 1000.0  // m → mm
        val numStories = numStoriesD!!
        val flangeW = state.flangeWidth.toDoubleOrNull() ?: 0.0
        val flangeT = state.flangeThickness.toDoubleOrNull() ?: 0.0
        val cbLen = state.couplingBeamLength.toDoubleOrNull() ?: 0.0
        val cbH = state.couplingBeamHeight.toDoubleOrNull() ?: 0.0
        val cbSpan = state.couplingBeamClearSpan.toDoubleOrNull() ?: 0.0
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
        if (state.designCode == "ECP" && wallType != WallType.ORDINARY) {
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

        // The tie diameter is optional and it is the user's own number: entered, the 24 x term of s0 is computed from
        // it; blank, that term is not applied and the page says the spacing is an upper bound. A value that is not a
        // positive number is an error, never a number the page supplies.
        val tieT = state.tieBarDiameter.trim()
        val tieDia: Double? = if (tieT.isEmpty()) null else tieT.toDoubleOrNull()
        if (tieT.isNotEmpty() && (tieDia == null || tieDia <= 0.0)) {
            _uiState.update { it.copy(tieBarDiameterError = true, errors = listOf("Tie bar diameter must be greater than 0 mm, or left blank")) }
            return
        }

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

        viewModelScope.launch {
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _uiState.update { it.copy(isLoading = true) }
            try {
                val input = ShearWallInput(
                    wallType = wallType,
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
                    clearHeight = clearH,
                    shearDepth = shearD,
                    endZoneLength = endLen,
                    endBarCount = endCount,
                    endBarDiameter = endDia,
                    tieBarDiameter = tieDia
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
        val lines = mutableListOf("ONE STORY ELEVATION. BOUNDARY ELEMENT AND COUPLING BEAM STEEL NOT DRAWN.")
        lines.add("CODE: ${snap.designCode}" + (if (snap.designCode == "ACI") " (ACI 318-14 EVALUATED FROM SBC 304-CR-18 TEXT)" else ""))
        lines.add("VERDICT: " + if (res.verdict == com.civileg.app.domain.ShearWallVerdict.INCOMPLETE) "PRELIMINARY" else res.verdict.name)
        res.safetyChecks.forEach { lines.add("${it.name}: ${"%.3f".format(it.value)} / ${"%.3f".format(it.limit)} ${it.unit} ${if (it.isSafe) "PASS" else "FAIL"}") }
        // The line that says what the flexure row above is worth. Built with the other summary lines, not at the
        // drawing site, so every sheet that prints the checks prints this qualification too.
        com.civileg.app.domain.calculations.shearwall.ShearWallSheetNotes.verticalSteelSearchCaveat(res)?.let { lines.add(it) }
        return com.civileg.app.utils.ElementDxfDrawings.wallElevation(
            title = "SHEAR WALL - ${snap.wallType?.sheetLabel ?: "class not recorded"}",
            widthMm = inp.wallLength,
            heightMm = inp.wallHeight,
            coverMm = inp.clearCover,
            thicknessMm = inp.wallThickness,
            summaryLines = lines,
            verticalBarDiaMm = res.verticalReinforcement.diameter.toDouble(),
            verticalSpacingMm = res.verticalReinforcement.spacing.toDouble(),
            horizontalBarDiaMm = res.horizontalReinforcement.diameter.toDouble(),
            horizontalSpacingMm = res.horizontalReinforcement.spacing.toDouble(),
            // The ties the page designs, at the spacing it reports; 0 when there is no boundary element, and the
            // drawing then draws none rather than a guessed spacing.
            boundaryTieSpacingMm = if (res.boundaryElementType != null &&
                res.boundaryElementType != com.civileg.app.domain.BoundaryElementType.NONE)
                res.boundaryElementReinforcement?.spacing?.toDouble() ?: 0.0 else 0.0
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
                    subtitle = "${state.wallType?.sheetLabel ?: "class not recorded"} — ${state.designCode}",
                    designType = "SHEAR WALL",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.verdict == com.civileg.app.domain.ShearWallVerdict.PASS,
                    assessmentPending = res.verdict == com.civileg.app.domain.ShearWallVerdict.INCOMPLETE,
                    drawingBitmap = pendingDrawingBitmap,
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
        val st = _uiState.value
        val res = st.result ?: return
        // The class the numbers were computed as, from the input they were computed from. A saved row that cannot
        // say its own basis is the defect this change removes, one layer down.
        val wallType = st.resultInput?.wallType
        if (wallType == null) {
            _uiState.update { it.copy(errors = listOf("Nothing to save: calculate first / لا يوجد ما يمكن حفظه، احسب أولاً")) }
            return
        }
        viewModelScope.launch {
            try {
                repository.saveShearWallDesign(projectId, name, res, wallType)
            } catch (e: Exception) {
                _uiState.update { it.copy(errors = listOf(LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message))) }
            }
        }
    }
}
