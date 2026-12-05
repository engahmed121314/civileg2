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
import com.civileg.app.domain.entities.GenericSafetyCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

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

    private val _validationReport = MutableLiveData<String?>()
    val validationReport: LiveData<String?> = _validationReport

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
        columnDepth: Double,      // mm
        fcu: Double,              // MPa
        fy: Double,               // MPa
        liveLoad: Double,         // kN/m2
        deadLoad: Double,         // kN/m2
        clearCover: Double,       // mm
        designCode: String = "ECP",
        supportCase: WaffleSlabDesign.SupportCase = WaffleSlabDesign.SupportCase.UNSPECIFIED,
        spanBasis: WaffleSlabDesign.SpanBasis = WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE,
        supportWidthMm: Double = 0.0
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

                val code = DesignCode.valueOf(designCode)
                val input = WaffleSlabDesign.WaffleSlabInput(
                    lx = lx,
                    ly = ly,
                    ribSpacing = ribSpacing,
                    ribWidth = ribWidth,
                    ribHeight = ribHeight,
                    toppingThickness = toppingThickness,
                    solidHeadSize = solidHeadSize,
                    columnWidth = columnWidth,
                    columnDepth = columnDepth,
                    fcu = fcu,
                    fy = fy,
                    liveLoad = liveLoad,
                    deadLoad = deadLoad,
                    clearCover = clearCover,
                    spanBasis = spanBasis,
                    supportWidthMm = supportWidthMm,
                    designCode = code,
                    supportCase = supportCase
                )
                lastInput = input

                val designer: WaffleSlabDesign = CalculationFactory.getWaffleSlabDesign(code)
                val result = designer.design(input)
                _result.value = result
            } catch (e: Exception) {
                _error.value = "Error: ${e.message}"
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
        // No supported geometry/anchorage/fabrication schedule for the current page.
        return null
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
                )

                val resultsMap = mutableMapOf("Status" to res.verdict)
                // A row whose value was never computed is not a result: it leaves the table and is
                // named once, under it, with the reason. Neither the demand nor the capacity exists on
                // this page, so there is no real number to keep next to an empty cell.
                val notRun = mutableListOf<String>()
                res.ribDesign?.let { rib ->
                    resultsMap["Internal rib X, calculated flexure only"] = WaffleSlabDesign.ribBarText(rib)
                    resultsMap["Rib X utilization"] = "${(rib.utilizationRatio * 100).toInt()}%" + if (rib.shearReinforcement.concreteShearCapacity.isFinite()) "" else " (flexure only, shear did not run)"
                    resultsMap["Rib X As provided / required, mm2"] = "${"%.0f".format(rib.flexureReinforcement.providedArea)} / ${"%.0f".format(rib.flexureReinforcement.requiredArea)}"
                    resultsMap["Rib X effective depth d, mm"] = "%.1f".format(rib.ribEffectiveDepthMm)
                    listOf(
                        "Rib X shear demand Vu, kN" to rib.shearDemandKn,
                        "Rib X concrete shear capacity Vc, kN" to rib.shearReinforcement.concreteShearCapacity
                    ).forEach { (label, v) -> if (v.isFinite()) resultsMap[label] = "%.1f".format(v) else notRun.add(label) }
                }
                res.ribDesignY?.let { rib ->
                    resultsMap["Internal rib Y, calculated flexure only"] = WaffleSlabDesign.ribBarText(rib)
                    resultsMap["Rib Y utilization"] = "${(rib.utilizationRatio * 100).toInt()}%" + if (rib.shearReinforcement.concreteShearCapacity.isFinite()) "" else " (flexure only, shear did not run)"
                    resultsMap["Rib Y As provided / required, mm2"] = "${"%.0f".format(rib.flexureReinforcement.providedArea)} / ${"%.0f".format(rib.flexureReinforcement.requiredArea)}"
                    resultsMap["Rib Y effective depth d, mm"] = "%.1f".format(rib.ribEffectiveDepthMm)
                    listOf(
                        "Rib Y shear demand Vu, kN" to rib.shearDemandKn,
                        "Rib Y concrete shear capacity Vc, kN" to rib.shearReinforcement.concreteShearCapacity
                    ).forEach { (label, v) -> if (v.isFinite()) resultsMap[label] = "%.1f".format(v) else notRun.add(label) }
                }
                if (notRun.isNotEmpty()) {
                    resultsMap["Not run"] = notRun.joinToString(", ") +
                        ": rib shear did not run, because no admissible shear model applies to this rib at these inputs"
                }
                if (res.concreteVolume > 0.0) resultsMap["Actual geometry concrete volume, not a complete BOQ"] = "${"%.3f".format(res.concreteVolume)} m3"
                res.safetyChecks.forEach { resultsMap[it.name] = "${it.calculated} / ${it.limit} ${it.unit}: ${if (it.passed) "PASS" else "FAIL"}" }
                res.warnings.forEachIndexed { i, text -> resultsMap["Scope ${i + 1}"] = text }
                res.codeNotes.forEachIndexed { i, text -> resultsMap["Calculation ${i + 1}"] = text }

                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(
                        name = it.name, calculated = it.calculated,
                        limit = it.limit, unit = it.unit, passed = it.passed
                    )
                }

                pendingDrawingBitmap = null

                val codeName = if (input.designCode == DesignCode.ACI) com.civileg.app.domain.calculations.base.SBCWaffleReview.ACI_LABEL else input.designCode.displayName
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير فحص أعصاب بلاطة وافل",
                    titleEn = "Waffle Slab Design Report",
                    subtitle = "Code: $codeName    Lx=${input.lx/1000.0}m x Ly=${input.ly/1000.0}m",
                    designType = "Waffle Slab",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    incompleteReview = !res.assessed,
                    assessmentPending = !res.assessed && !res.hasFailedChecks,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generateWaffleSlabBbs(
                            "WS1", res, input.lx, input.ly, input.ribSpacing,
                            input.solidHeadSize, input.clearCover
                        )
                    }.getOrDefault(emptyList()),
                    boqRows = com.civileg.app.domain.calculations.utils.BoqEstimator.waffleSlabRows(
                        res, input.lx / 1000.0, input.ly / 1000.0, "WS1"
                    ),
                    drawingBitmap = null,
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
