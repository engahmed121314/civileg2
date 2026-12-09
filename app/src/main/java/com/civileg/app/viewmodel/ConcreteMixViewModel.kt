package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.ConcreteMixDesigner
import com.civileg.app.utils.ConcreteMixDesigner.CementType
import com.civileg.app.utils.ConcreteMixDesigner.Exposure
import com.civileg.app.utils.ConcreteMixDesigner.STANDARD_GRADES
import com.civileg.app.utils.ConcreteMixDesigner.MixResult
import com.civileg.app.utils.ConcreteMixDesigner.MixInput
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ConcreteMixViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    // ── Error message ──
    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // ── Tab state ──
    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    fun selectTab(index: Int) { _selectedTab.value = index }

    // ── Results ──
    private val _mixResult = MutableStateFlow<MixResult?>(null)
    val mixResult: StateFlow<MixResult?> = _mixResult.asStateFlow()

    /** The input the shown result was calculated from: the sheet must draw the solved case, not the current fields. */
    private var solvedMix: MixInput? = null

    // ── Quick grade results ──
    private val _gradeResults = MutableStateFlow<List<Pair<Int, MixResult>>>(emptyList())
    val gradeResults: StateFlow<List<Pair<Int, MixResult>>> = _gradeResults.asStateFlow()

    // Full design
    fun designMix(
        targetStrength: Double,
        standardDeviation: Double,
        maxAggSize: Double,
        slump: Double,
        exposure: Exposure,
        cementType: CementType,
        fm: Double,
        hasAdmixture: Boolean,
        admixtureType: String,
        admixtureDosage: Double,
        isPumpable: Boolean,
        weatherCondition: String,
        useNoTestData: Boolean,
        fineAggSG: Double,
        coarseAggSG: Double
    ) {
        _errorMessage.value = null
        _mixResult.value = null
        try {
            InputGuard.positive("targetStrength", targetStrength)
            InputGuard.positive("standardDeviation", standardDeviation)
            InputGuard.positive("maxAggSize", maxAggSize)
            InputGuard.positive("slump", slump)
            InputGuard.positive("fm", fm)
            InputGuard.positive("fineAggSG", fineAggSG)
            InputGuard.positive("coarseAggSG", coarseAggSG)

            val input = MixInput(
                targetStrength = targetStrength,
                standardDeviation = standardDeviation,
                maxAggregateSize = maxAggSize,
                slump = slump,
                exposure = exposure,
                cementType = cementType,
                finenessModulus = fm,
                hasAdmixture = hasAdmixture,
                admixtureType = admixtureType,
                admixtureDosage = admixtureDosage,
                isPumpable = isPumpable,
                weatherCondition = weatherCondition,
                useNoTestData = useNoTestData,
                fineAggSG = fineAggSG,
                coarseAggSG = coarseAggSG
            )
            _mixResult.value = ConcreteMixDesigner.designMix(input)
            solvedMix = input
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
        } catch (e: ArithmeticException) {
            _errorMessage.value = "Arithmetic error / خطأ حسابي: ${e.message}"
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
        }
    }

    // Quick design for all standard grades
    fun designAllGrades(exposure: Exposure, cementType: CementType) {
        try {
            val results = STANDARD_GRADES.map { grade ->
                grade to ConcreteMixDesigner.quickDesign(grade, exposure, cementType)
            }
            _gradeResults.value = results
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
        }
    }

    // Quick design for single grade
    fun quickDesignGrade(grade: Int, exposure: Exposure, cementType: CementType) {
        // No MixInput is held for a quick grade: its sheet is not built rather than built from guessed inputs.
        solvedMix = null
        try {
            _mixResult.value = ConcreteMixDesigner.quickDesign(grade, exposure, cementType)
        } catch (e: IllegalArgumentException) {
            _errorMessage.value = "Invalid input / مدخلات غير صالحة: ${e.message}"
        } catch (e: Exception) {
            _errorMessage.value = "Calculation error / خطأ في الحساب: ${e.message}"
        }
    }

    fun clearResults() {
        _mixResult.value = null
        solvedMix = null
        _gradeResults.value = emptyList()
        _errorMessage.value = null
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _mixResult.value ?: return
        viewModelScope.launch {
            repository.saveConcreteMixDesign(projectId, name, res)
        }
    }

    /**
     * The one drawing of this page: the screen shows it, the PDF embeds it and the sibling DXF file contains it.
     * Null until a mix has been designed from entered inputs, and the screen then falls back to its Compose chart.
     *
     * Every fact the sheet needs to say where a number came from is computed here from the same table functions the
     * design used, so the sheet cannot describe a different calculation from the one that produced the result.
     */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _mixResult.value ?: return null
        val inp = solvedMix ?: return null
        val tableWc = ConcreteMixDesigner.selectWCRatio(res.requiredStrength)
        val maxWc = inp.exposure.maxWCRatio
        val effectiveTableWc = minOf(tableWc, maxWc)
        val bracket = ConcreteMixDesigner.wcRatioBracket(res.requiredStrength)?.let { (lo, hi) ->
            com.civileg.app.utils.ElementDxfDrawings.MixTableBracket(lo.first, lo.second, hi.first, hi.second)
        }
        val waterBeforeLimit = ConcreteMixDesigner.waterContentUnclamped(inp.slump, inp.maxAggregateSize)
            .takeIf { kotlin.math.abs(it - res.waterContent) > 1e-9 }
        val cementQuotient = res.waterContent / effectiveTableWc
        val tb = res.trialBatch
        return com.civileg.app.utils.ElementDxfDrawings.concreteMixSheet(
            title = "CONCRETE MIX DESIGN",
            // The code whose tables the engine applies, named on the sheet so a proportion on it has an owner.
            codeLabel = "ACI 211.1",
            targetStrengthMpa = res.targetStrength,
            requiredStrengthMpa = res.requiredStrength,
            waterCementRatio = res.waterCementRatio,
            effectiveWcRatio = res.wCmRatio,
            wcBracket = bracket,
            wcLimitedByExposureTo = if (maxWc < tableWc) maxWc else null,
            cementRaisedToExposureMinimum = if (cementQuotient < inp.exposure.minCement) inp.exposure.minCement else null,
            waterContentBeforeLimit = waterBeforeLimit,
            coarseSizeTabulated = ConcreteMixDesigner.COARSE_TABLE_SIZES.any {
                kotlin.math.abs(it - inp.maxAggregateSize) < 1e-9
            },
            cementContent = res.cementContent,
            waterContent = res.waterContent,
            fineAggContent = res.fineAggContent,
            coarseAggContent = res.coarseAggContent,
            airContentPct = res.airContent,
            admixtureContent = res.admixtureContent,
            unitWeight = res.unitWeight,
            mixRatio = res.mixRatio,
            cementTypeLabel = res.cementType,
            exposureLabel = res.exposure,
            slumpMm = inp.slump,
            // The result was built from the entered slump: a quick grade holds no input and gets no sheet.
            slumpEntered = true,
            batch = com.civileg.app.utils.ElementDxfDrawings.ConcreteMixBatch(
                batchSizeM3 = tb.batchSize, cement = tb.cement, water = tb.water,
                fineAgg = tb.fineAgg, coarseAgg = tb.coarseAgg,
                admixture = tb.admixture, waterCorrection = tb.waterCorrection
            ),
            notes = res.notes + listOf(
                "REVIEW ONLY - NOT A FABRICATION OR A BATCHING INSTRUCTION",
                "The exposure class, the slump and the target strength are the values entered on the page; the w/c, " +
                    "the air content, the cement content and the aggregate contents are the calculation's."
            )
        )
    }

    /** Export Concrete Mix Design report to PDF with 3-view drawings. */
    fun exportToPdf(context: android.content.Context, slump: Double = 100.0, onComplete: (java.io.File?) -> Unit = {}) {
        val res = _mixResult.value ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // The sheet the screen shows. The page's own PdfDrawingGenerator bitmap remains only as the fallback
                // for a result the sheet cannot be built for, so the PDF and the DXF file carry the same drawing.
                val sheet = buildDxfDrawing()
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(sheet)
                    ?: com.civileg.app.shared.reporting.PdfDrawingGenerator.generateConcreteMixDrawing(
                        targetFc = res.targetStrength,
                        cement = res.cementContent,
                        water = res.waterContent,
                        fineAgg = res.fineAggContent,
                        coarseAgg = res.coarseAggContent,
                        wcRatio = res.waterCementRatio,
                        slump = slump
                    )

                val inputsMap = mapOf(
                    "Target Strength (f_c')" to "${res.targetStrength} MPa",
                    "Required Strength (f_cr')" to "${"%.1f".format(res.requiredStrength)} MPa",
                    "Cement Type" to res.cementType,
                    "Exposure" to res.exposure,
                    "W/C Ratio" to "${"%.2f".format(res.waterCementRatio)}"
                )

                val resultsMap = mapOf(
                    "Cement Content" to "${"%.1f".format(res.cementContent)} kg/m³",
                    "Water Content" to "${"%.1f".format(res.waterContent)} kg/m³",
                    "Fine Aggregate" to "${"%.1f".format(res.fineAggContent)} kg/m³",
                    "Coarse Aggregate" to "${"%.1f".format(res.coarseAggContent)} kg/m³",
                    "Mix Ratio (C:S:G)" to res.mixRatio,
                    "Unit Weight" to "${"%.0f".format(res.unitWeight)} kg/m³"
                )

                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, "Concrete_Mix_Report_${System.currentTimeMillis()}.pdf")

                val bundle = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم الخلطة الخرسانية",
                    titleEn = "Concrete Mix Design Report",
                    subtitle = "Proportioning & Volumetric Yield Analysis",
                    designType = "Concrete Mix",
                    inputs = inputsMap,
                    results = resultsMap,
                    // The engine's own notes - the exposure limit it applied, the cement it raised to the minimum,
                    // the w/c it dropped to the exposure maximum - are the real content of this report now that a
                    // page with no checks prints no verdict.
                    designNotes = res.notes,
                    // No check list: this report asserts no verdict, and the reporter prints no safety section when
                    // the checks are empty. False states "not asserted safe" rather than claiming one.
                    isSafe = false,
                    drawingBitmap = drawingBitmap,
                    drawing = sheet,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: a mix design here carries no calculation steps.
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
