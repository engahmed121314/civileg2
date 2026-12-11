package com.civileg.app.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.GenericSafetyCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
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
class SeismicViewModel @Inject constructor() : ViewModel() {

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

    /** Called by the screen with the result it is displaying, or null when it has none. */
    fun setDxfSheet(sheet: com.civileg.app.utils.SeismicSheetData?) {
        dxfSheet = sheet
    }

    /**
     * The drawing for the result on screen: [com.civileg.app.utils.SeismicDxfSheet] over the numbers that result
     * holds. Null only when the page has no result, which is also when the screen offers no export control.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? =
        dxfSheet?.let { com.civileg.app.utils.SeismicDxfSheet.build(it) }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        val drawing = buildDxfDrawing()
        if (drawing == null) {
            // No drawing means no file. Say so instead of returning quietly: a tap that writes nothing and says
            // nothing is the failure this whole change exists to remove.
            android.widget.Toast.makeText(
                context,
                context.getString(com.civileg.app.R.string.plan2d_dxf_failed),
                android.widget.Toast.LENGTH_LONG
            ).show()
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
}
