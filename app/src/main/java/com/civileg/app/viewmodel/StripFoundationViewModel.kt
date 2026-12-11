package com.civileg.app.viewmodel

import android.content.Context
import android.os.Environment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.utils.StripFootingEngine
import com.civileg.app.domain.calculations.utils.StripTakeoff
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.utils.ElementDxfDrawings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.domain.entities.CheckDirection

@HiltViewModel
class StripFoundationViewModel @Inject constructor() : ViewModel() {

    private val _result = MutableLiveData<StripFootingEngine.Result?>()
    val result: LiveData<StripFootingEngine.Result?> = _result

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    /** What the shown result was solved with: the drawing, DXF and PDF read this, never the live fields. */
    private var solved: StripFootingEngine.Input? = null

    fun reportInputError(message: String) {
        _result.value = null
        solved = null
        _error.value = message
    }

    fun clearResult() {
        _result.value = null
        _error.value = null
        solved = null
    }

    fun calculate(input: StripFootingEngine.Input) {
        try {
            val res = StripFootingEngine.design(input)
            solved = input
            _result.value = res
            _error.value = null
        } catch (e: IllegalArgumentException) {
            solved = null
            _result.value = null
            _error.value = e.message ?: fsT("تحقق من المدخلات", "Check the inputs")
        }
    }

    private fun barText(r: ReinforcementResult): String =
        if (r.spacing > 0.0) "D${r.barDiameter.toInt()} @ ${r.spacing.toInt()} mm/m" else "${r.barString} /m"

    private fun sheetBar(r: ReinforcementResult, bandMm: Double) = ElementDxfDrawings.SheetBar(
        r.barDiameter, com.civileg.app.domain.calculations.utils.RaftFoundationEngine.barCount(r, bandMm), r.spacing
    )

    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val inp = solved ?: return null
        return sheetFor(res, inp)
    }

    /**
     * The sheet for one design, built from the result and the inputs it was solved with. The export calls this with
     * the pair it read at the start, so an input change during the export cannot take the drawing out from under it -
     * which is the one thing the captured bitmap used to cover for.
     */
    private fun sheetFor(
        res: StripFootingEngine.Result,
        inp: StripFootingEngine.Input
    ): com.civileg.app.utils.DxfDrawable = ElementDxfDrawings.stripSheet(
            title = "STRIP FOOTING (${inp.code.name})",
            lengthMm = inp.lengthMm, widthMm = inp.widthMm, thicknessMm = inp.thicknessMm, coverMm = res.coverMm,
            columns = inp.columns.map { Triple(it.xMm, it.widthMm, it.depthMm) },
            wallThicknessMm = inp.wall?.thicknessMm,
            bottomBar = sheetBar(res.longitudinal.bottom, inp.widthMm),
            topBar = sheetBar(res.longitudinal.top, inp.widthMm),
            transverseBar = sheetBar(res.transverse.bars, inp.lengthMm),
            // the sheet's ECP stock-split laps engage only with the real design values; the strip page's fcu is the cube strength on the ECP lane (cylinder f'c on the others, unused by the sheet there)
            fyMpa = inp.fy,
            fcuMpa = if (inp.code == DesignCode.ECP) inp.fcu else 0.0,
            code = inp.code.name,
            notes = listOf(
                "REVIEW ONLY - NOT A FABRICATION DETAIL",
                // The calc is the rigid (linear pressure) method for every code; the sheet must not claim the ECP applicability
                // conditions when they are unmet, still waiting for an input, or do not apply to the selected code.
                "Longitudinal bars over the whole strip width, from the calc result." + when (res.rigidity.status) {
                    StripFootingEngine.RigidStatus.RIGID -> " Rigid method: ECP 203-2025 6-7-3-2 conditions met."
                    StripFootingEngine.RigidStatus.NOT_RIGID -> " Neither ECP 203-2025 6-7-3-2 condition is met: the strip is flexible and 6-7-3-3 requires an elastic-foundation analysis."
                    StripFootingEngine.RigidStatus.NOT_ASSESSED -> " Enter " + when {
                        res.rigidity.kr == null && res.rigidity.needsK && res.rigidity.beta == null -> "Esoil and K"
                        res.rigidity.kr == null -> "Esoil"
                        else -> "K"
                    } + " to complete the ECP 203-2025 6-7-3-2 rigidity check (the rigid method applies when either condition is met)."
                    StripFootingEngine.RigidStatus.NOT_REQUIRED -> ""
                }
            ) + res.notes
        )

    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context, drawing = buildDxfDrawing(), baseName = "Strip", scope = viewModelScope, onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        val inp = solved ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                val file = File(dir, "Strip_${System.currentTimeMillis()}.pdf")
                // The report carries the sheet, or it says it could not. There is no captured bitmap behind this:
                // the page has no capture, so the field this used to fall back to was never set by anything.
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(sheetFor(res, inp))
                if (drawingBitmap == null) {
                    _error.value = "PDF not produced: the drawing could not be rendered. The design is unaffected"
                    onComplete(null)
                    return@launch
                }
                val codeName = when (inp.code) { DesignCode.ACI -> "ACI 318"; DesignCode.SBC -> "SBC 304"; else -> "ECP 203" }
                val inputs = linkedMapOf(
                    "Design Code" to codeName,
                    "Strip (L x B x h)" to "${inp.lengthMm.toInt()} x ${inp.widthMm.toInt()} x ${inp.thicknessMm.toInt()} mm",
                    "Allowable Soil Pressure" to "${inp.soilAllowableKpa} kPa",
                    "fcu / fy" to "${inp.fcu} / ${inp.fy} MPa"
                ) + (inp.esoilMpa?.let { mapOf("Soil modulus Esoil" to "$it MPa") } ?: emptyMap()) +
                    (inp.subgradeKnM3?.let { mapOf("Subgrade modulus K" to "$it kN/m3") } ?: emptyMap()) + (inp.wall?.let { mapOf("Wall" to "${it.thicknessMm.toInt()} mm, Pu=${it.puKnPerM} kN/m, Ps=${it.psKnPerM} kN/m") } ?: emptyMap()) +
                    inp.columns.mapIndexed { i, c ->
                        "Column ${i + 1}" to "x=${c.xMm.toInt()} ${c.widthMm.toInt()}x${c.depthMm.toInt()} mm, Pu=${c.puKn} kN, Ps=${c.psKn} kN"
                    }
                val results = linkedMapOf(
                    "Service pressure (ends)" to res.serviceEndPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa",
                    "Allowable net of self-weight" to "%.1f kPa".format(res.allowableNetKpa),
                    "Longitudinal bottom / top" to "${res.longitudinal.bottom.barString} / ${res.longitudinal.top.barString}",
                    "Transverse" to barText(res.transverse.bars),
                    "Concrete Volume" to "%.2f m3".format(res.concreteVolumeM3),
                    "Steel Weight (estimate)" to "%.0f kg".format(res.steelWeightKg)
                // A verdict is rendered only when one exists: SAFE, or NOT SAFE on a known numeric failure. Checks passing
                // with the rigid method not shown to apply (blank soil values or 6-7-3-2 unmet) is carried by the notes instead.
                ) + (if (res.isSafe || !res.checksOk) mapOf("Verdict" to (if (res.isSafe) "SAFE" else "NOT SAFE")) else emptyMap<String, String>()
                ) + res.notes.mapIndexed { i, n -> "Note ${i + 1}" to n }
                val checks = ArrayList<GenericSafetyCheck>()
                checks += GenericSafetyCheck("Soil bearing (service, max)", res.serviceEndPressuresKpa.max(), res.allowableNetKpa, "kPa", res.bearingOk)
                checks += GenericSafetyCheck("Contact (q min >= 0)", res.serviceEndPressuresKpa.min(), 0.0, "kPa", res.contactOk, direction = CheckDirection.MINIMUM)
                res.punching.forEach { checks += GenericSafetyCheck("Punching C${it.columnIndex}", it.appliedMpa, it.capacityMpa, "MPa", it.ok) }
                checks += GenericSafetyCheck("One-way shear (longitudinal)", res.longitudinal.vMaxKn, res.longitudinal.oneWayCapacityKn, "kN", res.longitudinal.oneWayOk)
                checks += GenericSafetyCheck("One-way shear (transverse)", res.transverse.vKnPerM, res.transverse.oneWayCapacityKnPerM, "kN/m", res.transverse.oneWayOk)
                checks += GenericSafetyCheck("Thickness", res.thicknessMm, res.minThicknessMm, "mm", res.thicknessOk, direction = CheckDirection.MINIMUM)
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة شريطية", titleEn = "Strip Footing Design Report",
                    subtitle = "Code: $codeName", designType = "Strip Footing",
                    inputs = inputs, results = results, safetyChecks = checks, isSafe = res.isSafe,
                    drawingBitmap = drawingBitmap,
                    bbsEntries = StripTakeoff.bbs(inp, res),
                    boqRows = StripTakeoff.boq(inp, res),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the strip result carries no calculation steps.
                    defaultCalculationSteps = false,
                    // All numeric checks pass but the rigidity check is unmet or still waiting for an input: the banner reads PENDING, not UNSAFE.
                    assessmentPending = res.verdictIncomplete
                ).pdfFile
                onComplete(generated)
            } catch (e: Exception) {
                onComplete(null)
                _error.value = fsT("فشل تصدير PDF: ", "PDF export failed: ") + (e.message ?: "")
            } finally {
                _isExporting.value = false
            }
        }
    }
}
