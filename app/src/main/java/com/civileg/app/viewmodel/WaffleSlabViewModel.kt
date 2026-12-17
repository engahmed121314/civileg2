package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.DesignCodeStore
import com.civileg.app.domain.entities.GenericSafetyCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.withContext

@HiltViewModel
class WaffleSlabViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _result = MutableLiveData<WaffleSlabDesign.WaffleSlabResult?>()
    val result: LiveData<WaffleSlabDesign.WaffleSlabResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    // Store last input for PDF export
    private var lastInput: WaffleSlabDesign.WaffleSlabInput? = null
    val lastCalculatedInput: WaffleSlabDesign.WaffleSlabInput?
        get() = lastInput

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null


    /**
     * Main calculation entry point for waffle slab design.
     */
    fun calculateWaffleSlab(
        lx: Double,               // mm (shorter span)
        ly: Double,               // mm (longer span)
        ribSpacing: Double,       // mm (center-to-center)
        ribWidth: Double,         // mm
        ribHeight: Double,        // mm
        toppingThickness: Double, // mm
        solidHeadSize: Double,    // mm
        columnWidth: Double,      // mm
        fcu: Double,              // MPa
        fy: Double,               // MPa
        liveLoad: Double,         // kN/m2
        deadLoad: Double,         // kN/m2
        clearCover: Double,       // mm
        designCode: String = "ECP",
        supportCase: WaffleSlabDesign.SupportCase = WaffleSlabDesign.SupportCase.UNSPECIFIED,
        spanBasis: WaffleSlabDesign.SpanBasis = WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE,
        supportWidthMm: Double = 0.0,
        // The SBC page has no panel analysis behind it, so the rib demand and the adopted section are entered.
        // Null means the engineer left the field empty: the page then stays unassessed and names what it needs,
        // rather than the engine inventing a moment or defaulting one to zero.
        demandMomentKnMPerM: Double? = null,
        demandEffectiveDepthMm: Double? = null,
        demandSteelAreaMm2PerRib: Double? = null,
        demandShearKnPerM: Double? = null
    ) {
        clearResult()
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                InputGuard.positive("lx", lx)
                InputGuard.positive("ly", ly)
                InputGuard.positive("ribSpacing", ribSpacing)
                InputGuard.positive("ribWidth", ribWidth)
                InputGuard.positive("ribHeight", ribHeight)
                InputGuard.positive("toppingThickness", toppingThickness)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.nonNegative("liveLoad", liveLoad)
                InputGuard.nonNegative("deadLoad", deadLoad)
                InputGuard.positive("clearCover", clearCover)
                InputGuard.nonNegative("supportWidthMm", supportWidthMm)
                // An entered demand is a value the engineer wrote, so it is held to the same rule as any other
                // entered positive quantity; a blank field stays null and is never turned into a number here.
                demandMomentKnMPerM?.let { InputGuard.positive("factored positive moment kN.m/m", it) }
                demandEffectiveDepthMm?.let { InputGuard.positive("adopted effective depth d mm", it) }
                demandSteelAreaMm2PerRib?.let { InputGuard.positive("adopted steel area As mm2 per rib", it) }
                demandShearKnPerM?.let { InputGuard.positive("factored shear Vu kN per m", it) }

                val code = runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCodeStore.current())
                val input = WaffleSlabDesign.WaffleSlabInput(
                    lx = lx,
                    ly = ly,
                    ribSpacing = ribSpacing,
                    ribWidth = ribWidth,
                    ribHeight = ribHeight,
                    toppingThickness = toppingThickness,
                    solidHeadSize = solidHeadSize,
                    columnWidth = columnWidth,
                    fcu = fcu,
                    fy = fy,
                    liveLoad = liveLoad,
                    deadLoad = deadLoad,
                    clearCover = clearCover,
                    spanBasis = spanBasis,
                    supportWidthMm = supportWidthMm,
                    designCode = code,
                    supportCase = supportCase,
                    analysisMomentKnMPerM = demandMomentKnMPerM,
                    adoptedEffectiveDepthMm = demandEffectiveDepthMm,
                    adoptedSteelAreaMm2PerRib = demandSteelAreaMm2PerRib,
                    analysisShearKnPerM = demandShearKnPerM
                )
                lastInput = input

                val designer: WaffleSlabDesign = CalculationFactory.getWaffleSlabDesign(code)
                val result = withContext(Dispatchers.Default) { designer.design(input) }
                _result.value = result
            } catch (e: Exception) {
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * Export results to PDF report.
     */
    /** Standalone DXF sheet for the current waffle slab design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val input = lastInput ?: return null
        // Review sheet from the calculated layout and ribs only; the sheet states what is not designed.
        return com.civileg.app.utils.WaffleDxfDrawing.build(input, res)
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "WaffleSlab",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(
        context: Context,
        onComplete: (File?) -> Unit
    ) {
        val res = _result.value ?: return
        val input = lastInput ?: return
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.withContext(Dispatchers.Main) { _isExporting.value = true }
            try {
                val fileName = "WaffleSlab_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, fileName)

                val inputsMap = mapOf(
                    "Lx" to "${input.lx / 1000.0} m",
                    "Ly" to "${input.ly / 1000.0} m",
                    "Rib Spacing" to "${input.ribSpacing} mm",
                    "Rib Width" to "${input.ribWidth} mm",
                    "Rib Height" to "${input.ribHeight} mm",
                    "Topping Thickness" to "${input.toppingThickness} mm",
                    "Support case" to input.supportCase.name,
                    (if (input.designCode == DesignCode.ECP) "fcu cube" else "f'c cylinder, entered directly") to "${input.fcu} MPa",
                    "fy" to "${input.fy} MPa",
                    "Superimposed Dead Load" to "${input.deadLoad} kN/m²",
                    "Live Load" to "${input.liveLoad} kN/m²",
                    "Clear Cover" to "${input.clearCover} mm",
                    "Design Code" to if (input.designCode == DesignCode.ACI) com.civileg.app.domain.calculations.base.SBCWaffleReview.ACI_LABEL else input.designCode.displayName,
                    // The rib span drives every moment and shear on the page, so the basis is printed with the inputs.
                    "Span basis" to if (input.spanBasis == WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE) "centre-to-centre, as entered" else "clear, effective span per ECP 203-2025 6-2-1-1-1(a)",
                    "Support width each side" to "${input.supportWidthMm} mm"
                ) + listOfNotNull(
                    input.analysisMomentKnMPerM?.let { "Factored positive moment from analysis, entered not derived" to "$it kN.m/m" },
                    input.adoptedEffectiveDepthMm?.let { "Adopted effective depth d" to "$it mm" },
                    input.adoptedSteelAreaMm2PerRib?.let { "Adopted tensile steel As" to "$it mm2 per rib" },
                    input.analysisShearKnPerM?.let { "Factored shear Vu at the same section, entered" to "$it kN/m of width" }
                )

                val resultsMap = mutableMapOf("Status" to res.verdict)
                res.ribDesign?.let { rib ->
                    resultsMap["Internal rib X, calculated flexure only"] = WaffleSlabDesign.ribBarText(rib)
                    resultsMap["Rib X utilization"] = "${(rib.utilizationRatio * 100).toInt()}%" + if (rib.shearReinforcement.concreteShearCapacity.isFinite()) "" else " (flexure only; the shear gate failure is on its own row)"
                    resultsMap["Rib X As provided / required, mm2"] = "${"%.0f".format(rib.flexureReinforcement.providedArea)} / ${"%.0f".format(rib.flexureReinforcement.requiredArea)}"
                    resultsMap["Rib X effective depth d, mm"] = "%.1f".format(rib.ribEffectiveDepthMm)
                    if (rib.shearDemandKn.isFinite()) resultsMap["Rib X shear demand Vu, kN"] = "%.1f".format(rib.shearDemandKn)
                    if (rib.shearReinforcement.concreteShearCapacity.isFinite()) resultsMap["Rib X concrete shear capacity Vc, kN"] = "%.1f".format(rib.shearReinforcement.concreteShearCapacity)
                }
                // No rib design means the row is stated, not omitted: an omitted row reads as a page with nothing to say.
                if (res.ribDesign == null) {
                    resultsMap["Rib X reinforcement"] = res.ribDesignNotComputedReason
                        ?: "not calculated: the engine produced no rib design for this case"
                }
                res.ribDesignY?.let { rib ->
                    resultsMap["Internal rib Y, calculated flexure only"] = WaffleSlabDesign.ribBarText(rib)
                    resultsMap["Rib Y utilization"] = "${(rib.utilizationRatio * 100).toInt()}%" + if (rib.shearReinforcement.concreteShearCapacity.isFinite()) "" else " (flexure only; the shear gate failure is on its own row)"
                    resultsMap["Rib Y As provided / required, mm2"] = "${"%.0f".format(rib.flexureReinforcement.providedArea)} / ${"%.0f".format(rib.flexureReinforcement.requiredArea)}"
                    resultsMap["Rib Y effective depth d, mm"] = "%.1f".format(rib.ribEffectiveDepthMm)
                    if (rib.shearDemandKn.isFinite()) resultsMap["Rib Y shear demand Vu, kN"] = "%.1f".format(rib.shearDemandKn)
                    if (rib.shearReinforcement.concreteShearCapacity.isFinite()) resultsMap["Rib Y concrete shear capacity Vc, kN"] = "%.1f".format(rib.shearReinforcement.concreteShearCapacity)
                }
                if (res.ribDesignY == null) {
                    resultsMap["Rib Y reinforcement"] = res.ribDesignNotComputedReason
                        ?: "not calculated: the engine produced no rib design for this case"
                }
                // The solid head has no design here or in any engine: no interface and no implementation declares a
                // solid-head calculation, and the page path is design(), which does not mention one. So the page states
                // the absence rather than leaving a reader to infer it from a missing row.
                resultsMap["Solid head reinforcement"] = "not designed: no solid-head flexure calculation runs on this page, so no head bars are drawn or scheduled"
                if (res.concreteVolume > 0.0) resultsMap["Actual geometry concrete volume, not a complete BOQ"] = "${"%.3f".format(res.concreteVolume)} m3"
                res.safetyChecks.forEach { resultsMap[it.name] = "${it.calculated} / ${it.limit} ${it.unit}: ${if (it.passed) "PASS" else "FAIL"}" }
                res.warnings.forEachIndexed { i, text -> resultsMap["Scope ${i + 1}"] = text }
                res.codeNotes.forEachIndexed { i, text -> resultsMap["Calculation ${i + 1}"] = text }

                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(
                        name = it.name, calculated = it.calculated,
                        limit = it.limit, unit = it.unit, passed = it.passed,
                        direction = it.direction
                    )
                }

                pendingDrawingBitmap = null

                val codeName = if (input.designCode == DesignCode.ACI) com.civileg.app.domain.calculations.base.SBCWaffleReview.ACI_LABEL else input.designCode.displayName
                val reviewSheet = buildDxfDrawing()
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير فحص أعصاب بلاطة وافل",
                    titleEn = "Waffle Slab Design Report",
                    subtitle = "Code: $codeName  •  Lx=${input.lx/1000.0}m x Ly=${input.ly/1000.0}m",
                    designType = "Waffle Slab",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    incompleteReview = !res.assessed,
                    assessmentPending = !res.assessed && !res.hasFailedChecks,
                    // This review runs geometry limits and topping steel. It runs no factored load, no
                    // moment coefficient, no shear and no deflection, so the PDF prints no calculation
                    // methodology instead of the generic slab list.
                    defaultCalculationSteps = false,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generateWaffleSlabBbs(
                            "WS1", res, input.lx, input.ly, input.ribSpacing,
                            input.solidHeadSize, input.clearCover
                        )
                    }.getOrDefault(emptyList()),
                    boqRows = com.civileg.app.domain.calculations.utils.BoqEstimator.waffleSlabRows(
                        res, input.lx / 1000.0, input.ly / 1000.0, "WS1"
                    ),
                    drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(reviewSheet),
                    drawing = reviewSheet,
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _error.value = "PDF export failed: ${e.message}"
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun clearResult() {
        _result.value = null
        lastInput = null
        pendingDrawingBitmap = null
        _error.value = null
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _result.value ?: return
        viewModelScope.launch {
            repository.saveWaffleSlabDesign(projectId, name, res)
        }
    }
}
