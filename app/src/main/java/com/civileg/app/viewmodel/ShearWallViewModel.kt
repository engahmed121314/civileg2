package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class ShearWallUiState(
    // Wall type & shape
    val wallType: WallType = WallType.ORDINARY,
    val wallShape: String = "Rectangular",  // Rectangular, L-shaped, T-shaped
    val designCode: String = "ECP",
    // Geometry
    val wallLength: String = "4000",
    val wallThickness: String = "300",
    val storyHeight: String = "3.0",
    val numberOfStories: String = "10",
    // Loads
    val axialLoad: String = "5000",
    val shearForce: String = "800",
    val bendingMoment: String = "3000",
    // Materials
    val fcu: String = "30",
    val fy: String = "400",
    val fyv: String = "250",
    val clearCover: String = "25",
    // Flange (L/T walls)
    val flangeWidth: String = "0",
    val flangeThickness: String = "0",
    // Coupling beam
    val couplingBeamLength: String = "0",
    val couplingBeamHeight: String = "0",
    val couplingBeamClearSpan: String = "0",
    /** Clear storey height hu in mm. Blank = not entered (check not assessed). 0 or negative = invalid. */
    val clearHeight: String = "",
    val clearHeightError: Boolean = false,
    /** Effective depth d in mm for the Eq 6-65 wall shear check (ductile walls). Blank = not entered (not assessed). */
    val shearDepth: String = "",
    val shearDepthError: Boolean = false,
    // Results
    val result: ShearWallResult? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
)

@HiltViewModel
class ShearWallViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    /** The input of the shown result: the sheet draws this, not the text fields the user may have edited since. */
    private var lastInput: ShearWallInput? = null

    private val _uiState = MutableStateFlow(ShearWallUiState())
    val uiState: StateFlow<ShearWallUiState> = _uiState.asStateFlow()

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // Pending drawing bitmap for PDF export (set by UI before export)
    var pendingDrawingBitmap: android.graphics.Bitmap? = null

    private val _validationReport = MutableLiveData<String?>()
    val validationReport: LiveData<String?> = _validationReport

    fun updateWallType(type: WallType) {
        _uiState.update { it.copy(wallType = type) }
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
        val wallLen = state.wallLength.toDoubleOrNull() ?: return
        val wallThk = state.wallThickness.toDoubleOrNull() ?: return
        val storyH = (state.storyHeight.toDoubleOrNull() ?: 3.0) * 1000.0  // m → mm
        val numStories = state.numberOfStories.toIntOrNull() ?: 10
        val axial = state.axialLoad.toDoubleOrNull() ?: 0.0
        val shear = state.shearForce.toDoubleOrNull() ?: 0.0
        val moment = state.bendingMoment.toDoubleOrNull() ?: 0.0
        val fcu = state.fcu.toDoubleOrNull() ?: 30.0
        val fy = state.fy.toDoubleOrNull() ?: 400.0
        val fyv = state.fyv.toDoubleOrNull() ?: 250.0
        val cover = state.clearCover.toDoubleOrNull() ?: 25.0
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
                    wallType = state.wallType,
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
                    shearDepth = shearD
                )

                val domainCode = when (state.designCode) {
                    "ACI" -> DesignCode.ACI
                    "SBC" -> DesignCode.SBC
                    else -> DesignCode.ECP
                }
                val designer = CalculationFactory.getShearWallDesign(domainCode)

                val result = designer.designWall(input)
                lastInput = input
                _uiState.update { it.copy(result = result, isLoading = false, errors = emptyList()) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errors = listOf(e.message ?: "Error")) }
                _errorMessage.value = "Shear wall calculation error / خطأ في حساب حائط القص: ${e.message}"
            }
        }
    }

    /** Standalone DXF sheet for the current shear wall design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val state = _uiState.value
        val res = state.result ?: return null
        val inp = lastInput ?: return null
        return com.civileg.app.utils.ElementDxfDrawings.wallElevation(
            title = "SHEAR WALL ${state.wallType.displayName}",
            widthMm = inp.wallLength,
            heightMm = inp.wallHeight,
            coverMm = inp.clearCover,
            thicknessMm = inp.wallThickness,
            summaryLines = listOf("ONE STORY ELEVATION. BOUNDARY ELEMENT AND COUPLING BEAM STEEL NOT DRAWN."),
            verticalBarDiaMm = res.verticalReinforcement.diameter.toDouble(),
            verticalSpacingMm = res.verticalReinforcement.spacing.toDouble(),
            horizontalBarDiaMm = res.horizontalReinforcement.diameter.toDouble(),
            horizontalSpacingMm = res.horizontalReinforcement.spacing.toDouble()
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "ShearWall",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val state = _uiState.value
        val res = state.result ?: return

        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "ShearWall_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Wall Type" to state.wallType.displayName,
                    "Wall Shape" to state.wallShape,
                    "Wall Length" to "${state.wallLength} mm",
                    "Wall Thickness" to "${state.wallThickness} mm",
                    "Story Height" to "${state.storyHeight} m",
                    "Number of Stories" to state.numberOfStories,
                    (if (state.designCode != "ECP") "f'c (cylinder)" else "f'cu") to "${state.fcu} MPa",
                    "fy" to "${state.fy} MPa",
                    "fyv" to "${state.fyv} MPa",
                    "Pu" to "${state.axialLoad} kN",
                    "Vu" to "${state.shearForce} kN",
                    "Mu" to "${state.bendingMoment} kN.m",
                    "Design Code" to state.designCode
                )
                val resultsMap = mutableMapOf(
                    "Flexure capacity Mn (strain compatibility)" to (if (res.neutralAxisDepth.isNaN()) "NOT ASSESSED" else "${"%.1f".format(res.momentCapacity)} kN.m, c = ${"%.1f".format(res.neutralAxisDepth)} mm"),
                    "Wall shear qu / qumax (Eq 6-65)" to (res.safetyChecks.firstOrNull { it.name.startsWith("Wall shear") }
                        ?.let { "%.3f / %.3f N/mm2: %s".format(it.value, it.limit, if (it.isSafe) "PASS" else "FAIL") } ?: "NOT ASSESSED"),
                    "Code basis" to (if (state.designCode == "ACI") "ACI 318-14 evaluated from SBC 304-CR-18 text" else state.designCode),
                    "Overall verdict" to res.verdict.name,
                    "Not assessed" to (if (res.unassessed.isEmpty()) "none" else res.unassessed.joinToString("; ")),
                    "Thickness check bw >= hu/10" to if (res.safetyChecks.none { it.name.startsWith("Thickness (hu/bw") }) (if (res.unassessed.any { it.startsWith("Wall thickness") }) "NOT ASSESSED (hu not entered)" else "n/a") else if (res.slendernessOk) "PASS" else "FAIL",
                    "hu / bw" to (if (res.slendernessRatio > 0.0) String.format("%.1f", res.slendernessRatio) else "-"),
                    "Vertical Rebar" to "${res.verticalReinforcement.bars}Φ${res.verticalReinforcement.diameter} @ ${res.verticalReinforcement.spacing}mm",
                    "Horizontal Rebar" to "${res.horizontalReinforcement.bars}Φ${res.horizontalReinforcement.diameter} @ ${res.horizontalReinforcement.spacing}mm",
                    "Boundary Element" to (if (res.boundaryElementReinforcement == null) "n/a (ordinary wall)" else res.boundaryElementType.displayName),
                    "Concrete/Story" to "${"%.3f".format(res.concreteVolumePerStory)} m³",
                    "Steel/Story" to "${"%.1f".format(res.steelWeightPerStory)} kg" + (if (res.unassessed.isEmpty()) "" else " (PROVISIONAL: bar layout not verified, not a design quantity)"),
                    "Utilization" to (if (res.utilizationRatio.isNaN()) "n/a (no assessed ratio)" else "${(res.utilizationRatio * 100).toInt()}%")
                )
                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(
                        name = it.name, calculated = it.value,
                        limit = it.limit, unit = it.unit, passed = it.isSafe
                    )
                }

                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم حائط قص",
                    titleEn = "Shear Wall Design Report",
                    subtitle = "${state.wallType.displayName} — ${state.designCode}",
                    designType = state.wallType.displayName,
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.verdict == com.civileg.app.domain.ShearWallVerdict.PASS,
                    assessmentPending = res.verdict == com.civileg.app.domain.ShearWallVerdict.INCOMPLETE,
                    drawingBitmap = pendingDrawingBitmap,
                    drawing = buildDxfDrawing(),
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
                    _uiState.update { it.copy(isExporting = false, errors = listOf("PDF Error: ${e.message}")) }
                    _errorMessage.value = "PDF export failed / فشل تصدير PDF: ${e.message}"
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
                _errorMessage.value = "Save failed / فشل الحفظ: ${e.message}"
            }
        }
    }
}
