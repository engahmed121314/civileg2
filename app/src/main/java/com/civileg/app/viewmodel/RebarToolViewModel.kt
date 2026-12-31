package com.civileg.app.viewmodel


import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.RebarCalculator
import com.civileg.app.domain.calculations.beam.EcpCrackWidth
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.CrackWidthCheckResult
import com.civileg.app.utils.RebarCalculator.WeightResult
import com.civileg.app.utils.RebarCalculator.DevelopmentLengthResult
import com.civileg.app.utils.RebarCalculator.LapSpliceResult
import com.civileg.app.utils.RebarCalculator.RebarScheduleResult
import com.civileg.app.utils.RebarCalculator.CrackWidthResult
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.LapType
import com.civileg.app.utils.RebarCalculator.BarProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.civileg.app.utils.LocaleHelper

/**
 * ViewModel for the Rebar Tool module.
 * Manages state for weight, development length, lap splice,
 * rebar schedule, and crack width calculations.
 */
class RebarToolViewModel : ViewModel() {

    // ── Error message ──
    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // ── Loading state ──
    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    // ── Tab state ──
    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    fun selectTab(index: Int) { _selectedTab.value = index }

    /**
     * A tap that cannot calculate names the field that is not a number.
     *
     * It goes through the same error channel the page already shows in a snackbar, so the reader sees the reason where
     * every other error from this page appears. Before, the handlers parsed inside the button's call arguments and
     * returned, which left the tap with no message and nothing changed.
     */
    fun reportUnreadableField(label: String) {
        _errorMessage.value = LocaleHelper.errorText("أدخل رقمًا صحيحًا في: ", "Enter a valid number in: ", label)
    }

    // ═══════════════════════════════════════════════════════════════
    //  WEIGHT CALCULATOR
    // ══════════════════════════════════════════════════════════════
    /** The bar diameter the page last calculated with. The report prints the section the user calculated, so it reads
     *  this rather than a number re-parsed from the field - and rather than a 16 mm nobody entered. */
    private var lastBarDiameter: Double? = null

    private val _weightResult = MutableStateFlow<WeightResult?>(null)
    val weightResult: StateFlow<WeightResult?> = _weightResult.asStateFlow()

    fun calculateWeight(diameter: Double, length: Double, quantity: Int) {
        lastBarDiameter = diameter
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("diameter", diameter)
            InputGuard.positive("length", length)
            InputGuard.positive("quantity", quantity.toDouble())

            val result = RebarCalculator.totalWeight(diameter, length, quantity)
            _weightResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _weightResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _weightResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  DEVELOPMENT LENGTH
    // ══════════════════════════════════════════════════════════════
    private val _devLengthResult = MutableStateFlow<DevelopmentLengthResult?>(null)
    val devLengthResult: StateFlow<DevelopmentLengthResult?> = _devLengthResult.asStateFlow()

    fun calculateDevelopmentLength(
        diameter: Double,
        fy: Double,
        fcu: Double,
        isTopBar: Boolean,
        clearCoverMm: Double?,
        clearSpacingMm: Double?,
        excessRatio: Double,
        code: DesignCode
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            lastBarDiameter = diameter
            InputGuard.positive("diameter", diameter)
            InputGuard.positive("fy", fy)
            InputGuard.positive("fcu", fcu)
            InputGuard.nonNegative("excessRatio", excessRatio)
            InputGuard.inRange("excessRatio", excessRatio, 0.0, 10.0)

            if (clearCoverMm != null) InputGuard.positive("clearCover", clearCoverMm)
            if (clearSpacingMm != null) InputGuard.positive("clearSpacing", clearSpacingMm)

            val result = when (code) {
                DesignCode.ECP_203 -> RebarCalculator.developmentLengthECP(
                    diameter, fy, fcu, isTopBar, excessRatio
                )
                DesignCode.ACI_318, DesignCode.SBC_304 -> RebarCalculator.developmentLengthAciSbc(
                    diameter, fy, fcu, code, isTopBar, clearCoverMm, clearSpacingMm, excessRatio
                )
            }
            _devLengthResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _devLengthResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message)
            _devLengthResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _devLengthResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  LAP SPLICE
    // ══════════════════════════════════════════════════════════════
    private val _lapResult = MutableStateFlow<LapSpliceResult?>(null)
    val lapResult: StateFlow<LapSpliceResult?> = _lapResult.asStateFlow()

    fun calculateLapSplice(
        diameter: Double,
        fy: Double,
        fcu: Double,
        lapType: LapType,
        code: DesignCode,
        isTopBar: Boolean,
        spliceClass: String
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            lastBarDiameter = diameter
            InputGuard.positive("diameter", diameter)
            InputGuard.positive("fy", fy)
            InputGuard.positive("fcu", fcu)
            InputGuard.notBlank("spliceClass", spliceClass)

            val result = RebarCalculator.lapSpliceLength(
                diameter, fy, fcu, lapType, code, isTopBar, spliceClass
            )
            _lapResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _lapResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message)
            _lapResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _lapResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  REBAR SCHEDULE
    // ══════════════════════════════════════════════════════════════
    private val _scheduleResult = MutableStateFlow<RebarScheduleResult?>(null)
    val scheduleResult: StateFlow<RebarScheduleResult?> = _scheduleResult.asStateFlow()

    fun generateBeamSchedule(
        width: Double, depth: Double, length: Double, spans: Int,
        topDia: Int, topCount: Int, botDia: Int, botCount: Int,
        stirrupDia: Int, stirrupSpacing: Double, cover: Double
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("width", width)
            InputGuard.positive("depth", depth)
            InputGuard.positive("length", length)
            InputGuard.positive("spans", spans.toDouble())
            InputGuard.positive("topDia", topDia.toDouble())
            InputGuard.positive("topCount", topCount.toDouble())
            InputGuard.positive("botDia", botDia.toDouble())
            InputGuard.positive("botCount", botCount.toDouble())
            InputGuard.positive("stirrupDia", stirrupDia.toDouble())
            InputGuard.positive("stirrupSpacing", stirrupSpacing)
            InputGuard.nonNegative("cover", cover)

            _scheduleResult.value = RebarCalculator.generateBeamSchedule(
                width, depth, length, spans, topDia, topCount, botDia, botCount,
                stirrupDia, stirrupSpacing, cover
            )
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _scheduleResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    fun generateSlabSchedule(
        slabL: Double, slabW: Double, thickness: Double,
        botShortDia: Int, botShortSp: Double,
        botLongDia: Int, botLongSp: Double,
        topShortDia: Int, topShortSp: Double, cover: Double
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("slabL", slabL)
            InputGuard.positive("slabW", slabW)
            InputGuard.positive("thickness", thickness)
            InputGuard.positive("botShortDia", botShortDia.toDouble())
            InputGuard.positive("botShortSp", botShortSp)
            InputGuard.positive("botLongDia", botLongDia.toDouble())
            InputGuard.positive("botLongSp", botLongSp)
            InputGuard.nonNegative("cover", cover)

            _scheduleResult.value = RebarCalculator.generateSlabSchedule(
                slabL, slabW, thickness, botShortDia, botShortSp,
                botLongDia, botLongSp, topShortDia, topShortSp, cover
            )
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _scheduleResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    fun generateColumnSchedule(
        colW: Double, colD: Double, height: Double,
        mainDia: Int, mainCount: Int,
        tieDia: Int, tieSp: Double, cover: Double
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("colW", colW)
            InputGuard.positive("colD", colD)
            InputGuard.positive("height", height)
            InputGuard.positive("mainDia", mainDia.toDouble())
            InputGuard.positive("mainCount", mainCount.toDouble())
            InputGuard.positive("tieDia", tieDia.toDouble())
            InputGuard.positive("tieSp", tieSp)
            InputGuard.nonNegative("cover", cover)

            _scheduleResult.value = RebarCalculator.generateColumnSchedule(
                colW, colD, height, mainDia, mainCount, tieDia, tieSp, cover
            )
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _scheduleResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  CRACK WIDTH
    // ══════════════════════════════════════════════════════════════
    private val _crackResult = MutableStateFlow<CrackWidthCheckResult?>(null)
    val crackResult: StateFlow<CrackWidthCheckResult?> = _crackResult.asStateFlow()

    /**
     * ECP 203 4-3-2 crack width, from the printed terms and nothing else.
     *
     * The tool no longer takes a steel stress, a bar spacing, a distance to the bar centre or a limiting width
     * from the engineer. The print derives the stress from the service moment and the section, s_rm from rho_r
     * and phi, and the limit from the exposure class on Table 4-12. What the page asks for is exactly what the
     * clause reads: section, steel, concrete, moment and class.
     */
    fun calculateCrackWidth(
        sectionWidthMm: Double,
        sectionDepthMm: Double,
        effectiveDepthMm: Double,
        steelAreaMm2: Double,
        barDiameter: Double,
        fcuMpa: Double,
        serviceMomentKnm: Double,
        exposureClass: EcpExposureClass
    ) {
        // Deliberately not recorded as lastBarDiameter: the crack-width result is not one of the three sections the
        // PDF bundles, so recording it would overwrite the diameter those sections were calculated with and print it
        // against their numbers. A page where only crack width has run has no report to write, and the export says so
        // by returning on a null diameter.
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("sectionWidthMm", sectionWidthMm)
            InputGuard.positive("sectionDepthMm", sectionDepthMm)
            InputGuard.positive("effectiveDepthMm", effectiveDepthMm)
            InputGuard.nonNegative("steelAreaMm2", steelAreaMm2)
            InputGuard.positive("barDiameter", barDiameter)
            InputGuard.positive("fcuMpa", fcuMpa)
            InputGuard.nonNegative("serviceMomentKnm", serviceMomentKnm)

            _crackResult.value = EcpCrackWidth.check(
                EcpCrackWidth.Inputs(
                    sectionWidthMm = sectionWidthMm,
                    sectionDepthMm = sectionDepthMm,
                    effectiveDepthMm = effectiveDepthMm,
                    steelAreaMm2 = steelAreaMm2,
                    barDiameterMm = barDiameter,
                    fcuMpa = fcuMpa,
                    serviceMomentKnm = serviceMomentKnm,
                    exposureClass = exposureClass
                )
            )
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = LocaleHelper.errorText("مدخلات غير صالحة: ", "Invalid input: ", e.message)
            _crackResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = LocaleHelper.errorText("خطأ حسابي: ", "Arithmetic error: ", e.message)
            _crackResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            _crackResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ── Bar table ──
    fun getBarTable(): List<BarProperties> = RebarCalculator.getAllBarProperties()

    fun clearResults() {
        _weightResult.value = null
        _devLengthResult.value = null
        _lapResult.value = null
        _scheduleResult.value = null
        _crackResult.value = null
    }

    /** Export Rebar Calculations report to PDF with 3-view engineering drawings. */
    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val dev = _devLengthResult.value
        val lap = _lapResult.value
        val weight = _weightResult.value

        // The report prints the diameter the page calculated with. It used to take one from the caller, which the
        // page filled with `diameter.toDoubleOrNull() ?: 16.0` - a 16 mm bar nobody entered, printed on a bar-bending
        // schedule. No diameter calculated means no report: there is nothing to report it against.
        val barDia = lastBarDiameter ?: return
        // Null, not 0.0, when that length was not computed: a lap calculated on its own used to print a development
        // length of 0 mm beside the real lap. The sheet says "not calculated" instead.
        val devL = dev?.modifiedLd
        val lapL = lap?.lapLength
        // The unit weight off the weight result when the page computed one; otherwise the standard d^2/162 derived
        // from the diameter that was entered, labelled as derived so the sheet does not read as a table value.
        val wFromTable = weight?.weightPerMeter
        val wPerM = wFromTable ?: (barDia * barDia / 162.0)
        // The code the results were computed under. No result, no code: the sheet names none rather than ECP 203.
        val codeName = dev?.code?.name ?: lap?.code?.name

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val drawingBitmap = com.civileg.app.shared.reporting.PdfDrawingGenerator.generateRebarToolDrawing(
                    barDia = barDia,
                    devLength = devL,
                    lapLength = lapL,
                    weightPerM = wPerM,
                    codeName = codeName,
                    weightDerived = wFromTable == null
                )

                val inputsMap = mutableMapOf(
                    "Bar Diameter (Ø)" to "$barDia mm",
                    "Design Code" to (codeName ?: "Not recorded"),
                    "Unit Weight" to if (wFromTable != null) {
                        "${"%.3f".format(wPerM)} kg/m"
                    } else {
                        "${"%.3f".format(wPerM)} kg/m (derived from d^2/162)"
                    }
                )

                val resultsMap = mutableMapOf<String, String>()
                dev?.let {
                    resultsMap["Basic L_d"] = "${"%.0f".format(it.basicLd)} mm"
                    resultsMap["Modified L_d"] = "${"%.0f".format(it.modifiedLd)} mm"
                }
                lap?.let {
                    resultsMap["Lap Splice Length (L_s)"] = "${"%.0f".format(it.lapLength)} mm"
                    resultsMap["Lap Type"] = it.lapType.name
                }
                weight?.let {
                    resultsMap["Total Bar Weight"] = "${"%.2f".format(it.totalWeight)} kg"
                }

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "Rebar_Tool_Report_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير حسابات حديد التسليح",
                    titleEn = "Rebar Development & Lap Splice Report",
                    subtitle = "Rebar Detailing & Weight Takeoff",
                    designType = "Rebar Detailing",
                    inputs = inputsMap,
                    results = resultsMap,
                    // No check list: this report asserts no verdict, and the reporter prints no safety section when
                    // the checks are empty. False states "not asserted safe" rather than claiming one.
                    isSafe = false,
                    drawingBitmap = drawingBitmap,
                    // The sheet beside the bitmap: the same two maps the report prints, drawn as geometry so the DXF
                    // carries a drawing rather than a picture of one.
                    drawing = com.civileg.app.utils.DataSheetDxf.draw(
                        title = "REBAR DEVELOPMENT AND LAP SPLICE",
                        subtitle = "Rebar Detailing & Weight Takeoff",
                        inputs = inputsMap,
                        results = resultsMap
                    ),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: a bar schedule computes no calculation steps.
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
