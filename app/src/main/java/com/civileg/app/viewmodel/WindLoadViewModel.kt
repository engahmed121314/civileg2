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
import com.civileg.app.utils.WindPreset
import com.civileg.app.utils.WindPresetFields
import com.civileg.app.utils.RoofType
import com.civileg.app.utils.TerrainCategory
import com.civileg.app.utils.windPresetFields
import com.civileg.app.utils.windReportInputs

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper

/**
 * The fields the wind page cannot compute without, in the words its error prints. Pure, so a test can pin it and so
 * the page cannot drift from the rule: a number the user did not enter never reaches the pressure calculation.
 *
 * The site facts (basic speed, exposure, Kzt, openings) already refused; the building's own geometry did not, and a
 * blank height used to become a 20 x 15 x 10 m five-storey building whose pressures printed as a result.
 */
internal fun windLoadMissingFields(
    basicSpeed: String?,
    terrain: TerrainCategory?,
    kzt: String?,
    openings: Boolean?,
    flexible: Boolean,
    naturalFrequency: String?,
    dampingRatio: String?,
    height: String?,
    width: String?,
    depth: String?,
    floors: String?,
    roofType: RoofType,
    roofSlope: String?
): List<String> = buildList {
    if (basicSpeed?.toDoubleOrNull() == null) add("basic wind speed V (m/s)")
    if (terrain == null) add("terrain category (exposure)")
    if (kzt?.toDoubleOrNull() == null) add("topography factor Kzt")
    if (openings == null) add("windward openings: enclosed or partially enclosed")
    if (height?.toDoubleOrNull() == null) add("building height (m)")
    if (width?.toDoubleOrNull() == null) add("building width (m)")
    if (depth?.toDoubleOrNull() == null) add("building depth (m)")
    if (floors?.toIntOrNull() == null) add("number of floors")
    // A flat roof's slope is zero by definition; a pitched roof's pitch is an input like any other.
    if (roofType != RoofType.FLAT && roofSlope?.toDoubleOrNull() == null) add("roof slope (degrees)")
    if (flexible && naturalFrequency?.toDoubleOrNull() == null) add("natural frequency n1 (Hz)")
    if (flexible && dampingRatio?.toDoubleOrNull() == null) add("damping ratio")
}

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

    // The input that produced the result on screen, kept with the result rather than re-read from the fields.
    // The exporters and the result card read this: a field edited after Solve must not re-label a result it did not
    // produce, and a field cleared after Solve must not make the export fail with no file and no message.
    private var lastInput: WindLoadInput? = null
    private val _inputsUsed = MutableLiveData<WindLoadInput?>(null)
    val inputsUsed: LiveData<WindLoadInput?> = _inputsUsed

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
    val buildingHeight = MutableLiveData("")
    val buildingWidth = MutableLiveData("")
    val buildingDepth = MutableLiveData("")
    val roofType = MutableLiveData(RoofType.FLAT)
    val roofSlope = MutableLiveData("")
    // Topography, the opening state, the basic speed and the flexible-structure mode are site facts: they open
    // empty so the page cannot run on an assumed flat site, an assumed enclosed box or an assumed map speed.
    val topographyFactor = MutableLiveData("")
    val numberOfFloors = MutableLiveData("")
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
        val missing = windLoadMissingFields(
            basicSpeed = basicWindSpeed.value,
            terrain = terrainCategory.value,
            kzt = topographyFactor.value,
            openings = openingsInWindward.value,
            flexible = flexible,
            naturalFrequency = naturalFrequency.value,
            dampingRatio = dampingRatio.value,
            height = buildingHeight.value,
            width = buildingWidth.value,
            depth = buildingDepth.value,
            floors = numberOfFloors.value,
            roofType = roofType.value ?: RoofType.FLAT,
            roofSlope = roofSlope.value
        )
        require(missing.isEmpty()) {
            LocaleHelper.text(
                "لم يتم الحساب. أدخل: " + missing.joinToString(", "),
                "Not calculated. Enter: " + missing.joinToString(", ")
            )
        }

        // Rule 1.4: loud failures — validate before any maths (ADR-010)
        if (flexible) {
        }

        return WindLoadInput(
            basicWindSpeed      = basicWindSpeed.value!!.toDouble(),
            terrainCategory    = terrainCategory.value!!,
            buildingHeight     = buildingHeight.value!!.toDouble(),
            buildingWidth      = buildingWidth.value!!.toDouble(),
            buildingDepth      = buildingDepth.value!!.toDouble(),
            roofType           = roofType.value ?: RoofType.FLAT,
            // A flat roof has one slope and it is zero by definition; a pitched roof with a blank slope was caught by
            // the missing-field gate above, so the value here is the user's.
            roofSlope          = roofSlope.value?.toDoubleOrNull() ?: 0.0,
            topographyFactor   = topographyFactor.value!!.toDouble(),
            numberOfFloors     = numberOfFloors.value!!.toInt(),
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
                InputGuard.positive("naturalFrequency", naturalFrequency.value?.toDoubleOrNull() ?: 0.0)
                InputGuard.positive("dampingRatio", dampingRatio.value?.toDoubleOrNull() ?: 0.0)
                InputGuard.inRange("dampingRatio", dampingRatio.value?.toDoubleOrNull() ?: 0.0, 0.001, 0.1)
                    InputGuard.positive("basicWindSpeed", basicWindSpeed.value?.toDoubleOrNull() ?: 0.0)
                    InputGuard.positive("buildingHeight", buildingHeight.value!!.toDouble())
                    InputGuard.positive("buildingWidth", buildingWidth.value!!.toDouble())
                    InputGuard.positive("buildingDepth", buildingDepth.value!!.toDouble())
                    InputGuard.positive("topographyFactor", topographyFactor.value?.toDoubleOrNull() ?: 0.0)
                    InputGuard.positive("numberOfFloors", numberOfFloors.value!!.toInt().toDouble())
                val calculator = WindLoadCalculator()
                val input = buildInput()
                val res = calculator.calculate(input)
                lastInput = input
                _inputsUsed.postValue(input)
                _result.postValue(res)
            } catch (e: IllegalArgumentException) {
                lastInput = null
                _inputsUsed.postValue(null)
                _result.postValue(null)
                _error.postValue("مدخلات غير صالحة: ${e.message}")
                _errorMessage.postValue(LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message))
            } catch (e: ArithmeticException) {
                lastInput = null
                _inputsUsed.postValue(null)
                _result.postValue(null)
                _error.postValue("خطأ حسابي: ${e.message}")
                _errorMessage.postValue(LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message))
            } catch (e: Exception) {
                lastInput = null
                _inputsUsed.postValue(null)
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
        buildingHeight.postValue("")
        buildingWidth.postValue("")
        buildingDepth.postValue("")
        roofType.postValue(RoofType.FLAT)
        roofSlope.postValue("")
        topographyFactor.postValue("")
        numberOfFloors.postValue("")
        openingsInWindward.postValue(null)
        isFlexibleStructure.postValue(false)
        naturalFrequency.postValue("")
        dampingRatio.postValue("")
        _result.postValue(null)
        lastInput = null
        _inputsUsed.postValue(null)
    }

    // ------------------------------------------------------------------
    // Selection handlers
    // ------------------------------------------------------------------

    fun onTerrainSelected(terrain: TerrainCategory) {
        terrainCategory.postValue(terrain)
    }

    fun onRoofTypeSelected(type: RoofType) {
        roofType.postValue(type)
        // A flat roof has one slope and it is zero; a pitched roof's pitch is the user's, so the field opens empty
        // and the page refuses to compute until it is entered. It used to arrive at 15 or 20 degrees, which is a
        // roof nobody chose and it moves the pressure coefficients.
        roofSlope.postValue(if (type == RoofType.FLAT) "0.0" else "")
    }

    // ------------------------------------------------------------------
    // Presets
    // ------------------------------------------------------------------

    /**
     * Apply a quick preset for a common building type.
     *
     * The preset fills the building only: the wind speed, the terrain category, the topography factor, the opening
     * state and - for a flexible building - the first mode and damping ratio stay as they are, because they are the
     * site's and the structure's facts and this page refuses to default them (see WindPresetFields).
     *
     * Returns the fields it filled so the screen can put them in its text fields: the screen holds the strings it
     * edits, and a preset that only wrote the ViewModel left the page showing the old values - which is what the
     * chip did before, with the exposure as the only thing that reached the calculation.
     */
    fun applyPreset(preset: WindPreset): WindPresetFields {
        val fields = windPresetFields(preset)
        buildingHeight.postValue(fields.buildingHeight)
        buildingWidth.postValue(fields.buildingWidth)
        buildingDepth.postValue(fields.buildingDepth)
        roofType.postValue(fields.roofType)
        roofSlope.postValue(fields.roofSlope)
        numberOfFloors.postValue(fields.numberOfFloors)
        isFlexibleStructure.postValue(fields.isFlexibleStructure)
        _result.postValue(null)
        lastInput = null
        _inputsUsed.postValue(null)
        return fields
    }

    /**
     * The sheet as geometry, for the DXF beside the PDF and for the page's own DXF export.
     *
     * Null until there is a result: a drawing of a wind load that was never computed would print the inputs and no
     * answer, which is a sheet claiming a design it does not have.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        // The input that produced this result, not the fields as they stand now.
        val input = lastInput ?: return null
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
            summaryLines = lines,
            // The per-floor pressures the result was computed at, so the sheet's elevation carries the storeys.
            floorHeightsM = res.pressureDistribution.map { it.height },
            floorNetPressuresKpa = res.pressureDistribution.map { it.netPressure }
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
                val input = lastInput ?: return@launch
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateWindLoadDrawing(
                    basicSpeed = input.basicWindSpeed,
                    height = input.buildingHeight,
                    width = input.buildingWidth,
                    depth = input.buildingDepth,
                    qzMax = res.designWindPressure,
                    baseShear = res.totalBaseShear
                )

                val inputsMap = com.civileg.app.utils.windReportInputs(input)

                // The report's result lines live in one function so the bases it discloses can be pinned by a test.
                val resultsMap = com.civileg.app.utils.windReportResults(res)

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
