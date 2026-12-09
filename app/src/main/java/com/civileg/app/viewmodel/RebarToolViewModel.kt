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
    // The inputs each tab's result was solved from: a sheet draws the solved case, not the current fields.
    private var weightArgs: com.civileg.app.utils.RebarToolSheets.WeightArgs? = null
    private var devArgs: com.civileg.app.utils.RebarToolSheets.DevArgs? = null
    private var lapArgs: com.civileg.app.utils.RebarToolSheets.LapArgs? = null
    private var crackArgs: com.civileg.app.utils.RebarToolSheets.CrackArgs? = null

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
            weightArgs = com.civileg.app.utils.RebarToolSheets.WeightArgs(diameter, length, quantity)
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
            devArgs = com.civileg.app.utils.RebarToolSheets.DevArgs(diameter, fy, fcu, isTopBar, excessRatio)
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
            lapArgs = com.civileg.app.utils.RebarToolSheets.LapArgs(diameter, fy, fcu, lapType, spliceClass)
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

            crackArgs = com.civileg.app.utils.RebarToolSheets.CrackArgs(steelStress, barDiameter, barSpacing, coverToBarCenter)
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

    /**
     * The one drawing of the tab that is showing: the screen shows it, the PDF embeds it and the DXF sibling
     * carries it. Each tab's sheet holds that tab's calculation and nothing from the other four, and the report
     * follows the same rule through [exportSpec].
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? =
        com.civileg.app.utils.RebarToolSheets.sheetFor(
            _selectedTab.value,
            com.civileg.app.utils.RebarToolSheets.Solved(
                weight = _weightResult.value,
                weightArgs = weightArgs,
                dev = _devLengthResult.value,
                devArgs = devArgs,
                lap = _lapResult.value,
                lapArgs = lapArgs,
                schedule = _scheduleResult.value,
                crack = _crackResult.value,
                crackArgs = crackArgs
            )
        )

    // ── Bar table ──
    fun getBarTable(): List<BarProperties> = RebarCalculator.getAllBarProperties()

    fun clearResults() {
        weightArgs = null; devArgs = null; lapArgs = null; crackArgs = null
        _weightResult.value = null
        _devLengthResult.value = null
        _lapResult.value = null
        _scheduleResult.value = null
        _crackResult.value = null
    }

    /** Export Rebar Calculations report to PDF with 3-view engineering drawings. */
    /**
     * What the report says for the tab that is showing. The report follows the active tab: its title, its sheet and
     * its numbers, and nothing from a tab that is not showing.
     */
    private data class ExportSpec(
        val titleAr: String,
        val titleEn: String,
        val subtitle: String,
        val designType: String,
        val filePrefix: String,
        val inputs: Map<String, String>,
        val results: Map<String, String>,
        val notes: List<String>
    )

    private fun exportSpec(tab: Int): ExportSpec? {
        fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)
        return when (tab) {
            0 -> {
                val r = _weightResult.value ?: return null
                val a = weightArgs ?: return null
                ExportSpec(
                    titleAr = "تقرير أوزان حديد التسليح",
                    titleEn = "Rebar Weight Report",
                    subtitle = "Bar Weight Take-off",
                    designType = "Rebar Weight",
                    filePrefix = "Rebar_Weight_Report",
                    inputs = mapOf(
                        "Bar Diameter (Ø)" to "${f0(a.diameterMm)} mm",
                        "Bar Length" to "${f2(a.lengthM)} m",
                        "Quantity" to "${a.quantity}"
                    ),
                    results = mapOf(
                        "Mass per Metre" to "${f3(r.weightPerMeter)} kg/m",
                        "Total Length" to "${f2(r.totalLength)} m",
                        "Total Mass" to "${f2(r.totalWeight)} kg"
                    ),
                    notes = listOf("The mass is the nominal mass per metre (d²/162.2) times the length, not a weighed mass.")
                )
            }
            1 -> {
                val r = _devLengthResult.value ?: return null
                val a = devArgs ?: return null
                ExportSpec(
                    titleAr = "تقرير طول التماسك",
                    titleEn = "Rebar Development Length Report",
                    subtitle = "Development Length",
                    designType = "Rebar Detailing",
                    filePrefix = "Rebar_Development_Report",
                    inputs = mapOf(
                        "Design Code" to r.code.name.replace('_', ' '),
                        "Bar Diameter (Ø)" to "${f0(a.diameterMm)} mm",
                        "f_y" to "${f0(a.fyMpa)} MPa",
                        "f_cu" to "${f0(a.fcuMpa)} MPa",
                        "Top Bar" to if (a.isTopBar) "Yes" else "No",
                        "Excess Reinforcement Ratio" to f2(a.excessRatio)
                    ),
                    results = mapOf(
                        "Basic L_d" to "${f0(r.basicLd)} mm",
                        "Modified L_d" to "${f0(r.modifiedLd)} mm",
                        "Top Bar Modifier" to "×${f2(r.topBarModifier)}",
                        "Confinement Modifier" to "×${f2(r.confinementModifier)}",
                        "Excess Modifier" to "×${f2(r.excessRebarModifier)}"
                    ),
                    notes = r.notes
                )
            }
            2 -> {
                val r = _lapResult.value ?: return null
                val a = lapArgs ?: return null
                ExportSpec(
                    titleAr = "تقرير طول التراكب",
                    titleEn = "Rebar Lap Splice Report",
                    subtitle = "Lap Splice Length",
                    designType = "Rebar Detailing",
                    filePrefix = "Rebar_Lap_Report",
                    inputs = mapOf(
                        "Design Code" to r.code.name.replace('_', ' '),
                        "Bar Diameter (Ø)" to "${f0(a.diameterMm)} mm",
                        "f_y" to "${f0(a.fyMpa)} MPa",
                        "f_cu" to "${f0(a.fcuMpa)} MPa",
                        "Splice Type" to r.lapType.name,
                        "Splice Class" to a.spliceClass
                    ),
                    results = mapOf(
                        "Basic L_d" to "${f0(r.basicLd)} mm",
                        "Modifier" to f2(r.modifier),
                        "Lap Length (L_s)" to "${f0(r.lapLength)} mm"
                    ),
                    notes = listOf("The lap is the code's splice length for this bar and type; it carries no bend allowance.")
                )
            }
            3 -> {
                val r = _scheduleResult.value ?: return null
                ExportSpec(
                    titleAr = "تقرير جدول حديد التسليح",
                    titleEn = "Bar Bending Schedule",
                    subtitle = "Bar Bending Schedule",
                    designType = "Rebar Schedule",
                    filePrefix = "Rebar_Schedule_Report",
                    inputs = mapOf("Element" to r.elementType.name),
                    results = buildMap {
                        r.items.forEach { item ->
                            put(
                                "${item.mark} (Ø${item.diameter} x ${item.numberOfBars})",
                                "${f2(item.barLength)} m each, ${f2(item.totalLength)} m total, ${f2(item.totalWeight)} kg"
                            )
                        }
                        put("Total Bars", "${r.totalBars}")
                        put("Total Mass", "${f2(r.totalWeight)} kg")
                    },
                    notes = listOf(
                        "Bars are scheduled, not cut: no cutting length, bend deduction or lap allowance is included.",
                        "REVIEW ONLY - A SCHEDULE, NOT A CUTTING LIST"
                    )
                )
            }
            4 -> {
                val r = _crackResult.value ?: return null
                val a = crackArgs ?: return null
                ExportSpec(
                    titleAr = "تقرير عرض الشروخ",
                    titleEn = "Crack Width Report",
                    subtitle = "Crack Width Check",
                    designType = "Crack Width",
                    filePrefix = "Rebar_Crack_Report",
                    inputs = mapOf(
                        "Bar Diameter (Ø)" to "${f0(a.diameterMm)} mm",
                        "Bar Spacing" to "${f0(a.spacingMm)} mm",
                        "Cover to Bar Centre" to "${f0(a.coverMm)} mm",
                        "Limiting Width" to "${f2(r.limitingCrackWidth)} mm"
                    ),
                    results = mapOf(
                        "Code Applied" to com.civileg.app.utils.RebarToolSheets.codeLabel(r.code),
                        "Steel Stress" to "${f0(r.steelStress)} MPa",
                        "Calculated w_k" to "${f2(r.crackWidth)} mm",
                        "Limit Applied" to "${f2(r.limitingCrackWidth)} mm",
                        "Within the Limit" to if (r.isAcceptable) "Yes" else "No"
                    ),
                    notes = r.notes + listOf(
                        "The crack width equation and the spacing and diameter limits applied are ECP 203's. " +
                            "The page's design code selector does not change this calculation, and no ACI 318 or " +
                            "SBC 304 crack width rule is implemented here."
                    )
                )
            }
            else -> null
        }
    }

    /** Exports the tab that is showing: its title, its numbers and its sheet, and nothing from another tab. */
    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val spec = exportSpec(_selectedTab.value) ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // One drawing, and only one: the sheet of the tab that is showing.
                val sheet = buildDxfDrawing()
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(sheet)

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "${spec.filePrefix}_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = spec.titleAr,
                    titleEn = spec.titleEn,
                    subtitle = spec.subtitle,
                    designType = spec.designType,
                    inputs = spec.inputs,
                    results = spec.results,
                    // No check list: this report asserts no verdict, and the reporter prints no safety section when
                    // the checks are empty. False states "not asserted safe" rather than claiming one.
                    isSafe = false,
                    // A report with no drawing says so in its own words, so a reader is never left guessing whether
                    // the drawing failed or was never made.
                    designNotes = if (sheet == null) {
                        listOf("NO DRAWING WAS PRODUCED FOR THIS RESULT: the page holds no solved input to draw it from.") + spec.notes
                    } else spec.notes,
                    drawingBitmap = drawingBitmap,
                    drawing = sheet,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: these tabs carry no calculation steps.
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
