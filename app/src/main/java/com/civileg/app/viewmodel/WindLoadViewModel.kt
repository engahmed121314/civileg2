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
import com.civileg.app.utils.RoofType
import com.civileg.app.utils.TerrainCategory

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class WindLoadViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    // ------------------------------------------------------------------
    // Output
    // ------------------------------------------------------------------

    private val _result = MutableLiveData<WindLoadResult?>()
    val result: LiveData<WindLoadResult?> = _result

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

    // ------------------------------------------------------------------
    // Input fields
    // ------------------------------------------------------------------

    val basicWindSpeed = MutableLiveData("")
    val terrainCategory = MutableLiveData<TerrainCategory?>(null)
    val buildingHeight = MutableLiveData("20.0")
    val buildingWidth = MutableLiveData("15.0")
    val buildingDepth = MutableLiveData("10.0")
    val roofType = MutableLiveData(RoofType.FLAT)
    val roofSlope = MutableLiveData("0.0")
    val importanceFactor = MutableLiveData("1.0")
    // Topography, the opening state, the basic speed and the flexible-structure mode are site facts: they open
    // empty so the page cannot run on an assumed flat site, an assumed enclosed box or an assumed map speed.
    val topographyFactor = MutableLiveData("")
    val numberOfFloors = MutableLiveData("5")
    val openingsInWindward = MutableLiveData<Boolean?>(null)
    val isFlexibleStructure = MutableLiveData(false)
    val naturalFrequency = MutableLiveData("")
    val dampingRatio = MutableLiveData("")

    // ------------------------------------------------------------------
    // Build input
    // ------------------------------------------------------------------

    private fun buildInput(): WindLoadInput {
        // Rule 1.4: loud failures — validate before any maths (ADR-010). The values that set the pressure level
        // have no default (see WindLoadInput): an exposure, a topography factor or an opening state nobody
        // entered is an assumption, and Kzt = 1.0 on a hill site is wrong by 1.3 to 1.5. Every missing field is
        // named so the message points at the input, and the whole set is reported at once.
        val flexible = isFlexibleStructure.value == true
        val missing = buildList {
            if (basicWindSpeed.value?.toDoubleOrNull() == null) add("basic wind speed V (m/s)")
            if (terrainCategory.value == null) add("terrain category (exposure)")
            if (topographyFactor.value?.toDoubleOrNull() == null) add("topography factor Kzt")
            if (openingsInWindward.value == null) add("windward openings: enclosed or partially enclosed")
            if (flexible && naturalFrequency.value?.toDoubleOrNull() == null) add("natural frequency n1 (Hz)")
            if (flexible && dampingRatio.value?.toDoubleOrNull() == null) add("damping ratio")
        }
        require(missing.isEmpty()) {
            LocaleHelper.text(
                "لم يتم الحساب. أدخل: " + missing.joinToString(", "),
                "Not calculated. Enter: " + missing.joinToString(", ")
            )
        }

        // Rule 1.4: loud failures — validate before any maths (ADR-010)
        InputGuard.positive("basicWindSpeed", basicWindSpeed.value?.toDoubleOrNull() ?: 0.0)
        InputGuard.positive("buildingHeight", buildingHeight.value?.toDoubleOrNull() ?: 20.0)
        InputGuard.positive("buildingWidth", buildingWidth.value?.toDoubleOrNull() ?: 15.0)
        InputGuard.positive("buildingDepth", buildingDepth.value?.toDoubleOrNull() ?: 10.0)
        InputGuard.positive("importanceFactor", importanceFactor.value?.toDoubleOrNull() ?: 1.0)
        InputGuard.positive("topographyFactor", topographyFactor.value?.toDoubleOrNull() ?: 0.0)
        InputGuard.positive("numberOfFloors", numberOfFloors.value?.toIntOrNull() ?: 5)
        if (flexible) {
            InputGuard.positive("naturalFrequency", naturalFrequency.value?.toDoubleOrNull() ?: 0.0)
            InputGuard.positive("dampingRatio", dampingRatio.value?.toDoubleOrNull() ?: 0.0)
            InputGuard.inRange("dampingRatio", dampingRatio.value?.toDoubleOrNull() ?: 0.0, 0.001, 0.1)
        }

        return WindLoadInput(
            basicWindSpeed      = basicWindSpeed.value!!.toDouble(),
            terrainCategory    = terrainCategory.value!!,
            buildingHeight     = buildingHeight.value?.toDoubleOrNull() ?: 20.0,
            buildingWidth      = buildingWidth.value?.toDoubleOrNull() ?: 15.0,
            buildingDepth      = buildingDepth.value?.toDoubleOrNull() ?: 10.0,
            roofType           = roofType.value ?: RoofType.FLAT,
            roofSlope          = roofSlope.value?.toDoubleOrNull() ?: 0.0,
            importanceFactor   = importanceFactor.value?.toDoubleOrNull() ?: 1.0,
            topographyFactor   = topographyFactor.value!!.toDouble(),
            numberOfFloors     = numberOfFloors.value?.toIntOrNull() ?: 5,
            openingsInWindward = openingsInWindward.value!!,
            isFlexibleStructure = flexible,
            // Not read when the structure is rigid; the engine refuses a flexible structure without them.
            naturalFrequency   = naturalFrequency.value?.toDoubleOrNull() ?: 0.0,
            dampingRatio       = dampingRatio.value?.toDoubleOrNull() ?: 0.0
        )
    }

    // ------------------------------------------------------------------
    // Core calculation
    // ------------------------------------------------------------------

    fun calculate() {
        _error.value = null
        _isCalculating.postValue(true)
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val calculator = WindLoadCalculator()
                val input = buildInput()
                val res = calculator.calculate(input)
                _result.postValue(res)
            } catch (e: IllegalArgumentException) {
                _result.postValue(null)
                _error.postValue("مدخلات غير صالحة: ${e.message}")
                _errorMessage.postValue(LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message))
            } catch (e: ArithmeticException) {
                _result.postValue(null)
                _error.postValue("خطأ حسابي: ${e.message}")
                _errorMessage.postValue(LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message))
            } catch (e: Exception) {
                _result.postValue(null)
                _error.postValue("خطأ غير متوقع: ${e.message}")
                _errorMessage.postValue(LocaleHelper.errorText("خطأ غير متوقع: ", "Unexpected error: ", e.message))
                android.util.Log.e("WindLoadVM", "calculate crash", e)
            } finally {
                _isCalculating.postValue(false)
            }
        }
    }

    // ------------------------------------------------------------------
    // Reset
    // ------------------------------------------------------------------

    fun resetToDefaults() {
        basicWindSpeed.postValue("")
        terrainCategory.postValue(null)
        buildingHeight.postValue("20.0")
        buildingWidth.postValue("15.0")
        buildingDepth.postValue("10.0")
        roofType.postValue(RoofType.FLAT)
        roofSlope.postValue("0.0")
        importanceFactor.postValue("1.0")
        topographyFactor.postValue("")
        numberOfFloors.postValue("5")
        openingsInWindward.postValue(null)
        isFlexibleStructure.postValue(false)
        naturalFrequency.postValue("")
        dampingRatio.postValue("")
        _result.postValue(null)
    }

    // ------------------------------------------------------------------
    // Selection handlers
    // ------------------------------------------------------------------

    fun onTerrainSelected(terrain: TerrainCategory) {
        terrainCategory.postValue(terrain)
    }

    fun onRoofTypeSelected(type: RoofType) {
        roofType.postValue(type)
        // Auto-set slope for flat/gabled
        when (type) {
            RoofType.FLAT   -> roofSlope.postValue("0.0")
            RoofType.GABLED -> roofSlope.postValue("15.0")
            RoofType.HIP    -> roofSlope.postValue("20.0")
        }
    }

    // ------------------------------------------------------------------
    // Presets
    // ------------------------------------------------------------------

    /** Apply a quick preset for common building types. */
    fun applyPreset(preset: WindPreset) {
        // A preset carries the building type and geometry only. Topography Kzt and the opening state are site
        // facts the preset cannot know, so it leaves them empty and the calculation asks for them.
        when (preset) {
            WindPreset.LOW_RISE_RESIDENTIAL -> {
                basicWindSpeed.postValue("33.0")
                terrainCategory.postValue(TerrainCategory.SUBURBAN)
                buildingHeight.postValue("10.0")
                buildingWidth.postValue("12.0")
                buildingDepth.postValue("10.0")
                roofType.postValue(RoofType.GABLED)
                roofSlope.postValue("15.0")
                importanceFactor.postValue("1.0")
                numberOfFloors.postValue("3")
                isFlexibleStructure.postValue(false)
            }
            WindPreset.HIGH_RISE_OFFICE -> {
                basicWindSpeed.postValue("47.0")
                terrainCategory.postValue(TerrainCategory.URBAN)
                buildingHeight.postValue("60.0")
                buildingWidth.postValue("25.0")
                buildingDepth.postValue("20.0")
                roofType.postValue(RoofType.FLAT)
                roofSlope.postValue("0.0")
                importanceFactor.postValue("1.0")
                numberOfFloors.postValue("15")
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
                roofType.postValue(RoofType.GABLED)
                roofSlope.postValue("10.0")
                importanceFactor.postValue("0.9")
                numberOfFloors.postValue("1")
                isFlexibleStructure.postValue(false)
            }
            WindPreset.COASTAL_TOWER -> {
                basicWindSpeed.postValue("50.0")
                terrainCategory.postValue(TerrainCategory.SEA_COAST)
                buildingHeight.postValue("100.0")
                buildingWidth.postValue("20.0")
                buildingDepth.postValue("15.0")
                roofType.postValue(RoofType.FLAT)
                roofSlope.postValue("0.0")
                importanceFactor.postValue("1.15")
                numberOfFloors.postValue("25")
                isFlexibleStructure.postValue(true)
                naturalFrequency.postValue("0.3")
                dampingRatio.postValue("0.015")
            }
        }
        _result.postValue(null)
    }

    /**
     * The sheet as geometry, for the DXF beside the PDF and for the page's own DXF export.
     *
     * Null until there is a result: a drawing of a wind load that was never computed would print the inputs and no
     * answer, which is a sheet claiming a design it does not have.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val input = buildInput()
        val lines = mutableListOf<String>()
        lines.add("TOP PRESSURE ${"%.2f".format(res.designWindPressure)} kN/m2, BASE SHEAR ${"%.1f".format(res.totalBaseShear)} kN.")
        lines.add("OVERTURNING MOMENT ${"%.1f".format(res.overturningMoment)} kN.m ABOUT THE BASE.")
        lines.add("GUST FACTOR G = ${"%.3f".format(res.gustFactor)} (${res.gustFactorBasis}).")
        lines.add("Kz AT ROOF ${"%.2f".format(res.kzAtTop)} - ${res.kzBasis}.")
        lines.add("ROOF Cp - ${res.roofCpBasis}.")
        lines.add("PRESSURES ARE THE DESIGN VALUES THIS CALC APPLIED. NO COMBINATION WITH DEAD OR LIVE LOAD IS DRAWN.")
        return com.civileg.app.utils.ElementDxfDrawings.windLoadSheet(
            title = "WIND LOAD",
            basicSpeedMs = input.basicWindSpeed,
            heightM = input.buildingHeight,
            widthM = input.buildingWidth,
            depthM = input.buildingDepth,
            designPressureKpa = res.designWindPressure,
            baseShearKn = res.totalBaseShear,
            overturningMomentKnM = res.overturningMoment,
            gustFactor = res.gustFactor,
            kzAtTop = res.kzAtTop,
            exposureLabel = res.exposureLabel,
            terrainCategory = input.terrainCategory.name,
            summaryLines = lines
        )
    }

    /** One-tap DXF, the same control the other pages carry. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "WindLoad",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    /** Export Wind Load Analysis report to PDF with 3-view engineering drawings. */
    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val res = _result.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val input = buildInput()
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWindLoadDrawing(
                    basicSpeed = input.basicWindSpeed,
                    height = input.buildingHeight,
                    width = input.buildingWidth,
                    depth = input.buildingDepth,
                    qzMax = res.designWindPressure,
                    baseShear = res.totalBaseShear
                )

                val inputsMap = mapOf(
                    "Basic Wind Speed (V)" to "${input.basicWindSpeed} m/s",
                    "Building Height (H)" to "${input.buildingHeight} m",
                    "Building Width (B)" to "${input.buildingWidth} m",
                    "Building Depth (L)" to "${input.buildingDepth} m",
                    "Terrain Category" to input.terrainCategory.name,
                    "Topography Factor (Kzt)" to "${input.topographyFactor}",
                    "Windward Openings" to if (input.openingsInWindward) "Partially enclosed (GCpi 0.55)" else "Enclosed (GCpi 0.18)",
                    "Importance Factor (I)" to "${input.importanceFactor}"
                )

                val resultsMap = mapOf(
                    "Top Wind Pressure (p_z)" to "${"%.2f".format(res.designWindPressure)} kN/m²",
                    "Total Base Shear (F_base)" to "${"%.1f".format(res.totalBaseShear)} kN",
                    "Overturning Moment" to "${"%.1f".format(res.overturningMoment)} kN.m",
                    "Gust Factor (G)" to "${"%.3f".format(res.gustFactor)}",
                    "Gust Factor Basis" to res.gustFactorBasis,
                    "Exposure" to res.exposureLabel,
                    "Kz at Roof (Table 27-2)" to "${"%.2f".format(res.kzAtTop)}",
                    "Kz Basis" to res.kzBasis,
                    "Roof Cp Basis" to res.roofCpBasis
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
                    drawing = buildDxfDrawing(),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the wind result carries no calculation steps.
                    defaultCalculationSteps = false,
                    openPdfOnComplete = true
                )
                onComplete(bundle.pdfFile)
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
