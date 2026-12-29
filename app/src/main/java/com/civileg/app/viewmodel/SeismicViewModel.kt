package com.civileg.app.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.DesignCodeStore
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.utils.missingForSheet
import com.civileg.app.utils.reasonRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SeismicUiState(
    // No input that decides the base shear carries a default. The page refuses the zone, the soil
    // class, the importance factor and R until the engineer enters them (SeismicRequiredInputs), and
    // this state follows the same rule so a path wired up later cannot produce a design nobody entered.
    val totalWeight: String = "",                 // kN
    val seismicZone: String = "",                 // SeismicZone enum name
    val soilType: String = "",                    // SoilType enum name
    val importanceFactor: String = "",            // I
    val responseModFactor: String = "",           // R
    val buildingHeight: String = "",              // m
    // Floor data
    val floorWeights: List<Double> = emptyList(), // kN per floor
    val floorHeights: List<Double> = emptyList(), // m per floor from base
    // Code
    val designCode: String = "ECP",
    // Results
    val result: SeismicBaseShearResult? = null,
    val spectrumValues: List<SpectrumValue> = emptyList(),
    val forceDistribution: List<SeismicForceDistribution> = emptyList(),
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val errors: List<String> = emptyList()
)

@HiltViewModel
class SeismicViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SeismicUiState())
    val uiState: StateFlow<SeismicUiState> = _uiState.asStateFlow()

    fun updateDesignCode(code: String) {
        _uiState.update { it.copy(designCode = code) }
    }

    fun updateBuildingParams(
        totalWeight: String? = null,
        seismicZone: String? = null,
        soilType: String? = null,
        importanceFactor: String? = null,
        responseModFactor: String? = null,
        buildingHeight: String? = null
    ) {
        _uiState.update {
            it.copy(
                totalWeight = totalWeight ?: it.totalWeight,
                seismicZone = seismicZone ?: it.seismicZone,
                soilType = soilType ?: it.soilType,
                importanceFactor = importanceFactor ?: it.importanceFactor,
                responseModFactor = responseModFactor ?: it.responseModFactor,
                buildingHeight = buildingHeight ?: it.buildingHeight
            )
        }
    }

    fun updateFloorData(
        floorWeights: List<Double>,
        floorHeights: List<Double>
    ) {
        _uiState.update { it.copy(floorWeights = floorWeights, floorHeights = floorHeights) }
    }


    /**
     * The result the page is showing, handed over by the screen at the end of its calculate().
     *
     * The screen computes into its own Compose state and never wrote that result here, so a drawing built from
     * [uiState] could only ever be empty: the page's missing DXF was a missing wire, not a missing drawing. The
     * drawing reads this instead, and it is cleared whenever the page has no result to show.
     */
    @Volatile
    private var dxfSheet: com.civileg.app.utils.SeismicSheetData? = null

    /**
     * The pieces the sheet for the result on screen is missing; empty when it can be drawn. The page reads this to
     * keep the export control off and to print which piece is absent, and [exportToDxf] reads it for its message, so
     * the control and the message cannot disagree.
     */
    var sheetMissing by mutableStateOf<List<com.civileg.app.utils.SeismicSheetPiece>>(emptyList())
        private set

    /** Called by the screen with the result it is displaying, or null when it has none. */
    fun setDxfSheet(sheet: com.civileg.app.utils.SeismicSheetData?) {
        dxfSheet = sheet
        sheetMissing = sheet?.missingForSheet().orEmpty()
    }

    /**
     * The drawing for the result on screen: [com.civileg.app.utils.SeismicDxfSheet] over the numbers that result
     * holds. Null only when the page has no result, which is also when the screen offers no export control.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? =
        dxfSheet?.let { com.civileg.app.utils.SeismicDxfSheet.build(it) }

    /**
     * The lines the report prints instead of the sheet: the code basis, the base shear formula and the
     * vertical-distribution exponent, for the result on screen.
     *
     * Read from [com.civileg.app.utils.SeismicDxfSheet.basisNotes] - the same function the notes column used to draw
     * them from - so the report's copy is the sheet's copy and neither can drift. Empty only when the page has no
     * sheet, which is also when there is nothing to report.
     */
    fun basisNotesForReport(): List<String> =
        dxfSheet?.let { com.civileg.app.utils.SeismicDxfSheet.basisNotes(it) }.orEmpty()

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        val drawing = buildDxfDrawing()
        if (drawing == null) {
            // No drawing means no file, and no file needs a reason. When the result on screen is missing a piece the
            // sheet is drawn from, the message names that piece: a tap that writes nothing and answers "export
            // failed" leaves the engineer to guess which number is absent. The generic wording is left for the one
            // case that has no piece to name, a page with no result at all.
            val missing = dxfSheet?.missingForSheet().orEmpty()
            val message = if (missing.isEmpty()) {
                context.getString(com.civileg.app.R.string.plan2d_dxf_failed)
            } else {
                missing.joinToString(" ") { context.getString(it.reasonRes()) }
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            onComplete(null)
            return
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = drawing,
            baseName = "Seismic",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun reset() {
        dxfSheet = null
        _uiState.value = SeismicUiState()
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same analysis's row is counted twice in the design count and the BOQ.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L }
        return savedDesignId to 0L
    }

    /**
     * Saves through the store's own seismic path, which carries the id of the row this page wrote last.
     *
     * [result] is the record the page already built for its dialog: the screen knows Sa(T1) and the status line it
     * showed, which the base-shear result alone does not carry, so the caller hands its record in rather than letting
     * this method rebuild a poorer one from the inputs.
     */
    fun saveDesign(projectId: Long, name: String, result: com.civileg.app.domain.calculations.utils.CalculatorEngine.SeismicResult? = null) {
        val res = _uiState.value.result ?: return
        viewModelScope.launch {
            val engineCode = runCatching { DesignCode.valueOf(_uiState.value.designCode) }.getOrDefault(DesignCodeStore.current())
            val state = _uiState.value
            val record = result ?: com.civileg.app.domain.calculations.utils.CalculatorEngine.SeismicResult(
                baseShear = res.baseShear,
                storyDrift = SeismicExportStatus.archivedStoryDrift(res, engineCode),
                isSafe = SeismicExportStatus.archivedIsSafe(res),
                code = engineCode,
                zone = res.zoneFactor,
                importance = res.importanceFactor,
                reductionFactor = res.responseModification,
                // The four the row used to store as 0.0. Each is a value this page already holds: the period off the
                // result it is saving, the weight and the height off the inputs the design was computed with. Sa(T1)
                // is the exception and is left null rather than filled: the page computes it from the design spectrum
                // in the screen, not on this base-shear result, and the spectrum peak (state.spectrumValues) is a
                // different number. Null says not computed; a zero would read as a value.
                timePeriod = res.fundamentalPeriod,
                totalWeight = state.totalWeight.toDoubleOrNull() ?: 0.0,
                height = state.buildingHeight.toDoubleOrNull() ?: 0.0,
                // The notes ride with the row, in both languages, so a reopened design says what it said when it was
                // made instead of the page recomputing a sentence over numbers that have since been overwritten.
                governingWarnings = res.governingWarnings,
                governingWarningsEn = res.governingWarningsEn.orEmpty(),
                warnings = res.warnings,
                warningsEn = res.warningsEn.orEmpty()
            )
            val (designId, _) = rowsFor(projectId)
            val rows = repository.saveSeismicDesign(projectId, name, record, id = designId)
            savedDesignId = rows.designId
        }
    }

    /** Save this analysis as a new record instead of replacing the one this page wrote last. */
    fun saveDesignAsNew(projectId: Long, name: String, result: com.civileg.app.domain.calculations.utils.CalculatorEngine.SeismicResult? = null) {
        savedDesignId = 0L
        saveDesign(projectId, name, result)
    }
}
