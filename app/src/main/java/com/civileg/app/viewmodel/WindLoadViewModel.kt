package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.db.DesignRepository
import com.civileg.app.utils.WindLoadCalculator
import com.civileg.app.utils.WindLoadInput
import com.civileg.app.utils.WindLoadResult
import com.civileg.app.utils.BuildingShape
import com.civileg.app.utils.RoofType
import com.civileg.app.utils.TerrainCategory

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class WindLoadViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    // ------------------------------------------------------------------
    // Output
    // ------------------------------------------------------------------

    private val _result = MutableLiveData<WindLoadResult?>()
    val result: LiveData<WindLoadResult?> = _result

    /**
     * True when a field the calculation reads has changed since the shown result was computed. The result stays on
     * screen, because an engineer comparing two schemes needs the previous numbers while he types the next ones;
     * what changes is that the page says they are out of date and the report refuses to export until Calculate is
     * pressed again.
     */
    private val _resultStale = MutableLiveData(false)
    val resultStale: LiveData<Boolean> = _resultStale

    /**
     * The input the current result was computed from. The PDF exports this, never the form as it stands at export
     * time: re-reading the form printed new inputs against an old result whenever the engineer edited a field and
     * exported without pressing Calculate, so every number in the document was guarded and the set was wrong
     * together. Cleared wherever the result is cleared.
     */
    @Volatile
    private var solvedInput: WindLoadInput? = null

    private val _isCalculating = MutableLiveData(false)
    val isCalculating: LiveData<Boolean> = _isCalculating

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    fun saveDesign(projectId: Long, name: String) {
        val res = _result.value ?: return
        viewModelScope.launch {
            repository.saveWindLoadDesign(projectId, name, res)
        }
    }

    private val _k2Table = MutableLiveData<List<Pair<Double, Double>>>(emptyList())
    val k2Table: LiveData<List<Pair<Double, Double>>> = _k2Table

    // ------------------------------------------------------------------
    // Input fields
    // ------------------------------------------------------------------

    val basicWindSpeed = MutableLiveData("30.0")
    val terrainCategory = MutableLiveData(TerrainCategory.SUBURBAN)
    val buildingHeight = MutableLiveData("20.0")
    val buildingWidth = MutableLiveData("15.0")
    val buildingDepth = MutableLiveData("10.0")
    val buildingShape = MutableLiveData(BuildingShape.RECTANGULAR)
    val roofType = MutableLiveData(RoofType.FLAT)
    val roofSlope = MutableLiveData("0.0")
    val topographyFactor = MutableLiveData("1.0")
    val numberOfFloors = MutableLiveData("5")
    val openingsInWindward = MutableLiveData(false)
    val isFlexibleStructure = MutableLiveData(false)
    val naturalFrequency = MutableLiveData("1.0")
    val dampingRatio = MutableLiveData("0.02")

    // ------------------------------------------------------------------
    // Build input
    // ------------------------------------------------------------------

    private fun buildInput(): WindLoadInput {
        // Rule 1.4: loud failures — validate before any maths (ADR-010).
        // Each guard is handed NaN (0 for the integer field) when its field is blank or not a number, so the
        // guard can refuse. A real default substituted before the guard makes the call pass on a value the
        // user never entered; NaN is what makes the same call refuse, and it is the shape the rest of the
        // app's guarded viewmodels use.
        val windSpeed = InputGuard.positive(
            "basicWindSpeed", basicWindSpeed.value?.toDoubleOrNull() ?: Double.NaN
        )
        val height = InputGuard.positive(
            "buildingHeight", buildingHeight.value?.toDoubleOrNull() ?: Double.NaN
        )
        val width = InputGuard.positive(
            "buildingWidth", buildingWidth.value?.toDoubleOrNull() ?: Double.NaN
        )
        val depth = InputGuard.positive(
            "buildingDepth", buildingDepth.value?.toDoubleOrNull() ?: Double.NaN
        )
        val topography = InputGuard.positive(
            "topographyFactor", topographyFactor.value?.toDoubleOrNull() ?: Double.NaN
        )
        val floors = InputGuard.positive(
            "numberOfFloors", numberOfFloors.value?.toIntOrNull() ?: 0
        )
        val frequency = InputGuard.positive(
            "naturalFrequency", naturalFrequency.value?.toDoubleOrNull() ?: Double.NaN
        )
        val damping = InputGuard.positive(
            "dampingRatio", dampingRatio.value?.toDoubleOrNull() ?: Double.NaN
        )
        InputGuard.inRange("dampingRatio", damping, 0.001, 0.1)
        // The slope had no guard: a blank slope became 0.0, i.e. a flat roof, which changes cpRoof. Zero is a
        // legitimate slope for a flat roof, so the guard is nonNegative rather than positive.
        val slope = InputGuard.nonNegative(
            "roofSlope", roofSlope.value?.toDoubleOrNull() ?: Double.NaN
        )

        return WindLoadInput(
            basicWindSpeed      = windSpeed,
            terrainCategory    = terrainCategory.value ?: TerrainCategory.SUBURBAN,
            buildingHeight     = height,
            buildingWidth      = width,
            buildingDepth      = depth,
            buildingShape      = buildingShape.value ?: BuildingShape.RECTANGULAR,
            roofType           = roofType.value ?: RoofType.FLAT,
            roofSlope          = slope,
            topographyFactor   = topography,
            numberOfFloors     = floors,
            openingsInWindward = openingsInWindward.value ?: false,
            isFlexibleStructure = isFlexibleStructure.value ?: false,
            naturalFrequency   = frequency,
            dampingRatio       = damping
        )
    }

    // ------------------------------------------------------------------
    // Core calculation
    // ------------------------------------------------------------------

    /** The page calls this on every field edit. A stale flag with no result behind it means nothing. */
    fun onInputEdited() {
        if (_result.value != null && _resultStale.value != true) _resultStale.postValue(true)
    }

    fun calculate() {
        _error.value = null
        _isCalculating.postValue(true)
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val calculator = WindLoadCalculator()
                val input = buildInput()
                val res = calculator.calculate(input)
                solvedInput = input
                _resultStale.postValue(false)
                _result.postValue(res)
            } catch (e: IllegalArgumentException) {
                solvedInput = null
                _resultStale.postValue(false)
                _result.postValue(null)
                _error.postValue("مدخلات غير صالحة: ${e.message}")
                _errorMessage.postValue("Invalid input / مدخلات غير صالحة: ${e.message}")
            } catch (e: ArithmeticException) {
                solvedInput = null
                _resultStale.postValue(false)
                _result.postValue(null)
                _error.postValue("خطأ حسابي: ${e.message}")
                _errorMessage.postValue("Arithmetic error / خطأ حسابي: ${e.message}")
            } catch (e: Exception) {
                solvedInput = null
                _resultStale.postValue(false)
                _result.postValue(null)
                _error.postValue("خطأ غير متوقع: ${e.message}")
                _errorMessage.postValue("Unexpected error / خطأ غير متوقع: ${e.message}")
                android.util.Log.e("WindLoadVM", "calculate crash", e)
            } finally {
                _isCalculating.postValue(false)
            }
        }
    }

    // ------------------------------------------------------------------
    // Generate k2 table for current terrain and height
    // ------------------------------------------------------------------

    fun updateK2Table() {
        _error.value = null
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val terrain = terrainCategory.value ?: TerrainCategory.SUBURBAN
                val height = InputGuard.positive(
                    "buildingHeight", buildingHeight.value?.toDoubleOrNull() ?: Double.NaN
                )
                val calculator = WindLoadCalculator()
                _k2Table.postValue(calculator.getK2Table(terrain, height))
            } catch (e: IllegalArgumentException) {
                _k2Table.postValue(emptyList())
                _error.postValue("مدخلات غير صالحة: ${e.message}")
                _errorMessage.postValue("Invalid input / مدخلات غير صالحة: ${e.message}")
            } catch (e: ArithmeticException) {
                _k2Table.postValue(emptyList())
                _error.postValue("خطأ حسابي: ${e.message}")
                _errorMessage.postValue("Arithmetic error / خطأ حسابي: ${e.message}")
            } catch (e: Exception) {
                _k2Table.postValue(emptyList())
                _error.postValue("خطأ غير متوقع: ${e.message}")
                _errorMessage.postValue("Unexpected error / خطأ غير متوقع: ${e.message}")
                android.util.Log.e("WindLoadVM", "updateK2Table crash", e)
            }
        }
    }

    // ------------------------------------------------------------------
    // Reset
    // ------------------------------------------------------------------

    fun resetToDefaults() {
        basicWindSpeed.postValue("30.0")
        terrainCategory.postValue(TerrainCategory.SUBURBAN)
        buildingHeight.postValue("20.0")
        buildingWidth.postValue("15.0")
        buildingDepth.postValue("10.0")
        buildingShape.postValue(BuildingShape.RECTANGULAR)
        roofType.postValue(RoofType.FLAT)
        roofSlope.postValue("0.0")
        topographyFactor.postValue("1.0")
        numberOfFloors.postValue("5")
        openingsInWindward.postValue(false)
        isFlexibleStructure.postValue(false)
        naturalFrequency.postValue("1.0")
        dampingRatio.postValue("0.02")
        solvedInput = null
        _result.postValue(null)
        _resultStale.postValue(false)
        _k2Table.postValue(emptyList())
    }

    // ------------------------------------------------------------------
    // Selection handlers
    // ------------------------------------------------------------------

    fun onTerrainSelected(terrain: TerrainCategory) {
        terrainCategory.postValue(terrain)
        updateK2Table()
        onInputEdited()
    }

    fun onShapeSelected(shape: BuildingShape) {
        buildingShape.postValue(shape)
        onInputEdited()
    }

    fun onRoofTypeSelected(type: RoofType) {
        roofType.postValue(type)
        // Auto-set slope for flat/gabled
        when (type) {
            RoofType.FLAT   -> roofSlope.postValue("0.0")
            RoofType.GABLED -> roofSlope.postValue("15.0")
            RoofType.HIP    -> roofSlope.postValue("20.0")
        }
        onInputEdited()
    }

    // ------------------------------------------------------------------
    // Presets
    // ------------------------------------------------------------------

    /** Apply a quick preset for common building types. */
    fun applyPreset(preset: WindPreset) {
        when (preset) {
            WindPreset.LOW_RISE_RESIDENTIAL -> {
                basicWindSpeed.postValue("33.0")
                terrainCategory.postValue(TerrainCategory.SUBURBAN)
                buildingHeight.postValue("10.0")
                buildingWidth.postValue("12.0")
                buildingDepth.postValue("10.0")
                buildingShape.postValue(BuildingShape.RECTANGULAR)
                roofType.postValue(RoofType.GABLED)
                roofSlope.postValue("15.0")
                topographyFactor.postValue("1.0")
                numberOfFloors.postValue("3")
                openingsInWindward.postValue(false)
                isFlexibleStructure.postValue(false)
            }
            WindPreset.HIGH_RISE_OFFICE -> {
                basicWindSpeed.postValue("47.0")
                terrainCategory.postValue(TerrainCategory.URBAN)
                buildingHeight.postValue("60.0")
                buildingWidth.postValue("25.0")
                buildingDepth.postValue("20.0")
                buildingShape.postValue(BuildingShape.RECTANGULAR)
                roofType.postValue(RoofType.FLAT)
                roofSlope.postValue("0.0")
                topographyFactor.postValue("1.0")
                numberOfFloors.postValue("15")
                openingsInWindward.postValue(false)
                isFlexibleStructure.postValue(true)
                naturalFrequency.postValue("0.5")
                dampingRatio.postValue("0.02")
            }
            WindPreset.WAREHOUSE -> {
                basicWindSpeed.postValue("39.0")
                terrainCategory.postValue(TerrainCategory.OPEN_TERRAIN)
                buildingHeight.postValue("8.0")
                buildingWidth.postValue("30.0")
                buildingDepth.postValue("50.0")
                buildingShape.postValue(BuildingShape.RECTANGULAR)
                roofType.postValue(RoofType.GABLED)
                roofSlope.postValue("10.0")
                topographyFactor.postValue("1.0")
                numberOfFloors.postValue("1")
                openingsInWindward.postValue(true)
                isFlexibleStructure.postValue(false)
            }
            WindPreset.COASTAL_TOWER -> {
                basicWindSpeed.postValue("50.0")
                terrainCategory.postValue(TerrainCategory.SEA_COAST)
                buildingHeight.postValue("100.0")
                buildingWidth.postValue("20.0")
                buildingDepth.postValue("15.0")
                buildingShape.postValue(BuildingShape.CIRCULAR)
                roofType.postValue(RoofType.FLAT)
                roofSlope.postValue("0.0")
                topographyFactor.postValue("1.1")
                numberOfFloors.postValue("25")
                openingsInWindward.postValue(false)
                isFlexibleStructure.postValue(true)
                naturalFrequency.postValue("0.3")
                dampingRatio.postValue("0.015")
            }
        }
        updateK2Table()
        solvedInput = null
        _result.postValue(null)
        _resultStale.postValue(false)
    }

    /** Export Wind Load Analysis report to PDF with 3-view engineering drawings. */
    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val res = _result.value ?: return
        // The snapshot the result was computed from, not the form as it stands now.
        val input = solvedInput ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWindLoadDrawing(
                    basicSpeed = input.basicWindSpeed,
                    height = input.buildingHeight,
                    width = input.buildingWidth,
                    depth = input.buildingDepth,
                    qzMax = res.designWindPressure,
                    baseShear = res.totalBaseShear,
                    buildingShape = input.buildingShape.name
                )

                val inputsMap = mapOf(
                    "Basic Wind Speed (V)" to "${input.basicWindSpeed} m/s",
                    "Building Height (H)" to "${input.buildingHeight} m",
                    "Building Width (B)" to "${input.buildingWidth} m",
                    "Building Depth (L)" to "${input.buildingDepth} m",
                    "Terrain Category" to input.terrainCategory.name,
                )

                val resultsMap = mapOf(
                    "Top Wind Pressure (p_z)" to "${"%.2f".format(res.designWindPressure)} kN/m²",
                    "Total Base Shear (F_base)" to "${"%.1f".format(res.totalBaseShear)} kN",
                    "Overturning Moment" to "${"%.1f".format(res.overturningMoment)} kN.m",
                    "Gust Factor (G)" to "${"%.3f".format(res.gustFactor)}"
                )

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "Wind_Load_Report_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير حساب أحمال الرياح",
                    titleEn = "Wind Load Analysis Report",
                    subtitle = "Building Wind Pressure & Base Shear",
                    designType = "Wind Analysis",
                    inputs = inputsMap,
                    results = resultsMap,
                    // No check list: this report asserts no verdict, and the reporter prints no safety section when
                    // the checks are empty. False states "not asserted safe" rather than claiming one.
                    isSafe = false,
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath,
                    openPdfOnComplete = true
                )
                onComplete(bundle.pdfFile)
            } catch (e: IllegalArgumentException) {
                _error.postValue("مدخلات غير صالحة: ${e.message}")
                _errorMessage.postValue("Invalid input / مدخلات غير صالحة: ${e.message}")
                onComplete(null)
            } catch (e: Exception) {
                e.printStackTrace()
                onComplete(null)
            }
        }
    }
}

/** Quick-load presets for typical building scenarios. */
enum class WindPreset(val label: String) {
    LOW_RISE_RESIDENTIAL("Low-Rise Residential"),
    HIGH_RISE_OFFICE("High-Rise Office"),
    WAREHOUSE("Warehouse / Industrial"),
    COASTAL_TOWER("Coastal Tower")
}
