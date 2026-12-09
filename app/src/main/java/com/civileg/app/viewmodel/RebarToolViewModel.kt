package com.civileg.app.viewmodel


import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.RebarCalculator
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

    // ═══════════════════════════════════════════════════════════════
    //  WEIGHT CALCULATOR
    // ══════════════════════════════════════════════════════════════
    private val _weightResult = MutableStateFlow<WeightResult?>(null)
    val weightResult: StateFlow<WeightResult?> = _weightResult.asStateFlow()

    fun calculateWeight(diameter: Double, length: Double, quantity: Int) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.positive("diameter", diameter)
            InputGuard.positive("length", length)
            InputGuard.positive("quantity", quantity.toDouble())

            val result = RebarCalculator.totalWeight(diameter, length, quantity)
            weightDiameterMm = diameter
            weightBarLengthM = length
            _weightResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _weightResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            devDiameterMm = diameter
            _devLengthResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _devLengthResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = "Arithmetic error / خطأ حسابي: ${e.message}"
            _devLengthResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            InputGuard.positive("diameter", diameter)
            InputGuard.positive("fy", fy)
            InputGuard.positive("fcu", fcu)
            InputGuard.notBlank("spliceClass", spliceClass)

            val result = RebarCalculator.lapSpliceLength(
                diameter, fy, fcu, lapType, code, isTopBar, spliceClass
            )
            lapDiameterMm = diameter
            _lapResult.value = result
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _lapResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = "Arithmetic error / خطأ حسابي: ${e.message}"
            _lapResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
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
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _scheduleResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
            _scheduleResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  CRACK WIDTH
    // ══════════════════════════════════════════════════════════════
    private val _crackResult = MutableStateFlow<CrackWidthResult?>(null)
    val crackResult: StateFlow<CrackWidthResult?> = _crackResult.asStateFlow()

    fun calculateCrackWidth(
        steelStress: Double,
        barDiameter: Double,
        barSpacing: Double,
        coverToBarCenter: Double,
        limitingWidth: Double
    ) {
        _isLoading.value = true
        _errorMessage.value = null
        try {
            InputGuard.nonNegative("steelStress", steelStress)
            InputGuard.positive("barDiameter", barDiameter)
            InputGuard.positive("barSpacing", barSpacing)
            InputGuard.nonNegative("coverToBarCenter", coverToBarCenter)
            InputGuard.positive("limitingWidth", limitingWidth)

            _crackResult.value = RebarCalculator.crackWidth(
                steelStress, barDiameter, barSpacing, coverToBarCenter,
                limitingWidth = limitingWidth
            )
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
            _crackResult.value = null
        } catch (e: ArithmeticException) {
            _errorMessage.value = "Arithmetic error / خطأ حسابي: ${e.message}"
            _crackResult.value = null
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
            _crackResult.value = null
        } finally {
            _isLoading.value = false
        }
    }

    // ── The inputs each result was computed from ──
    // The report and the sheet draw these, not the text fields. A field cleared after a calculation used to make the
    // export fall back to 16 mm and print a development length for a bar nobody entered.
    private var weightDiameterMm: Double? = null
    private var weightBarLengthM: Double? = null
    private var devDiameterMm: Double? = null
    private var lapDiameterMm: Double? = null

    // ── Bar table ──
    fun getBarTable(): List<BarProperties> = RebarCalculator.getAllBarProperties()

    fun clearResults() {
        weightDiameterMm = null
        weightBarLengthM = null
        devDiameterMm = null
        lapDiameterMm = null
        _weightResult.value = null
        _devLengthResult.value = null
        _lapResult.value = null
        _scheduleResult.value = null
        _crackResult.value = null
    }

    /**
     * The page's sheet: the lengths this page computed, as one drawing for the screen, the PDF and the DXF file. Null
     * when nothing has been calculated, so no surface can print a sheet for a run that did not happen.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val dev = _devLengthResult.value
        val lap = _lapResult.value
        val weight = _weightResult.value
        val schedule = _scheduleResult.value
        val crack = _crackResult.value
        if (dev == null && lap == null && weight == null && schedule == null && crack == null) return null
        val devDia = devDiameterMm
        val lapDia = lapDiameterMm
        return com.civileg.app.utils.ElementDxfDrawings.rebarSheet(
            title = "REBAR DETAILING",
            dev = if (dev != null && devDia != null) com.civileg.app.utils.ElementDxfDrawings.RebarDevBlock(
                diameterMm = devDia,
                basicLdMm = dev.basicLd,
                modifiedLdMm = dev.modifiedLd,
                topBarModifier = dev.topBarModifier,
                confinementModifier = dev.confinementModifier,
                excessRebarModifier = dev.excessRebarModifier,
                codeName = dev.code.name
            ) else null,
            lap = if (lap != null && lapDia != null) com.civileg.app.utils.ElementDxfDrawings.RebarLapBlock(
                diameterMm = lapDia,
                lapLengthMm = lap.lapLength,
                basicLdMm = lap.basicLd,
                modifier = lap.modifier,
                lapTypeName = lap.lapType.name,
                codeName = lap.code.name
            ) else null,
            weight = weight?.let {
                com.civileg.app.utils.ElementDxfDrawings.RebarWeightBlock(
                    diameterMm = it.diameter,
                    barLengthM = weightBarLengthM ?: 0.0,
                    quantity = it.quantity,
                    weightPerMeterKg = it.weightPerMeter,
                    totalLengthM = it.totalLength,
                    totalWeightKg = it.totalWeight
                )
            },
            schedule = schedule?.items?.map {
                com.civileg.app.utils.ElementDxfDrawings.RebarScheduleRow(
                    mark = it.mark, diameterMm = it.diameter, count = it.numberOfBars,
                    barLengthM = it.barLength, totalLengthM = it.totalLength,
                    totalWeightKg = it.totalWeight, shape = it.shape
                )
            } ?: emptyList(),
            scheduleElement = schedule?.elementType?.name ?: "",
            scheduleTotalBars = schedule?.totalBars ?: 0,
            scheduleTotalKg = schedule?.totalWeight ?: 0.0,
            crack = crack?.let {
                com.civileg.app.utils.ElementDxfDrawings.RebarCrackBlock(
                    crackWidthMm = it.crackWidth, limitMm = it.limitingCrackWidth,
                    steelStressMpa = it.steelStress, barSpacingMm = it.barSpacing,
                    coverToCentreMm = it.coverToBarCenter, acceptable = it.isAcceptable
                )
            },
            notes = listOf(
                "Every length on this sheet is the calc result for the diameter printed beside it. A block that did not run is not drawn: an empty section means that calculation was not made, not that its answer is zero.",
                "Bar shapes are not detailed here. This app computes development, lap and takeoff lengths; it does not compute a hook tail or a bend diameter for a longitudinal bar, so none is drawn.",
                "Weights are the calc's: unit weight from the bar diameter, totals from the lengths and counts printed."
            )
        )
    }

    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context, drawing = buildDxfDrawing(), baseName = "Rebar", scope = viewModelScope, onComplete = onComplete
        )
    }

    /** Export this page's sheet as a PDF: the page's own drawing, rendered into the report. */
    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val dev = _devLengthResult.value
        val lap = _lapResult.value
        val weight = _weightResult.value
        val schedule = _scheduleResult.value
        val crack = _crackResult.value
        val codeName = dev?.code?.name ?: lap?.code?.name

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val drawing = buildDxfDrawing()

                // Only what was entered: no default code, no diameter nobody typed, no unit weight derived from a
                // fallback bar. A row that would have to be invented is left out.
                val inputsMap = mutableMapOf<String, String>()
                codeName?.let { inputsMap["Design Code"] = it }
                (devDiameterMm ?: lapDiameterMm ?: weightDiameterMm)?.let { inputsMap["Bar Diameter (Ø)"] = "$it mm" }
                weight?.let { inputsMap["Unit Weight"] = "%.3f".format(it.weightPerMeter) + " kg/m" }
                schedule?.let { inputsMap["Schedule Element"] = it.elementType.name }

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
                schedule?.let {
                    resultsMap["Schedule Total Bars"] = "${it.totalBars}"
                    resultsMap["Schedule Total Weight"] = "${"%.2f".format(it.totalWeight)} kg"
                }
                crack?.let {
                    resultsMap["Crack Width"] = "${"%.3f".format(it.crackWidth)} mm"
                    resultsMap["Limiting Crack Width"] = "${"%.3f".format(it.limitingCrackWidth)} mm"
                    resultsMap["Crack Verdict"] = if (it.isAcceptable) "Within the limit" else "Exceeds the limit"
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
                    drawing = drawing,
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
