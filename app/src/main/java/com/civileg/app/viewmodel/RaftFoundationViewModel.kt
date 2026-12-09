package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.domain.calculations.utils.RaftTakeoff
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
class RaftFoundationViewModel @Inject constructor() : ViewModel() {

    private val _result = MutableLiveData<RaftFoundationEngine.Result?>()
    val result: LiveData<RaftFoundationEngine.Result?> = _result

    /** The input the shown result was solved with, so a surface can print a number derived from it rather than from the live fields. */
    private val _solvedInput = MutableLiveData<RaftFoundationEngine.Input?>()
    val solvedInput: LiveData<RaftFoundationEngine.Input?> = _solvedInput

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    /** What the shown result was solved with: the drawing, DXF and PDF read this, never the live fields. */
    private var solved: RaftFoundationEngine.Input? = null

    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    fun reportInputError(message: String) {
        _result.value = null
        solved = null
        _solvedInput.value = null
        _error.value = message
    }

    fun clearResult() {
        _result.value = null
        _error.value = null
        solved = null
        _solvedInput.value = null
        pendingDrawingBitmap = null
    }

    fun calculate(input: RaftFoundationEngine.Input) {
        try {
            val res = RaftFoundationEngine.design(input)
            solved = input
            _solvedInput.value = input
            _result.value = res
            _error.value = null
        } catch (e: IllegalArgumentException) {
            solved = null
            _solvedInput.value = null
            _result.value = null   // a failed attempt must not leave the previous design on screen
            _error.value = e.message ?: fsT("تحقق من المدخلات", "Check the inputs")
        }
    }

    private fun barText(r: ReinforcementResult): String =
        if (r.spacing > 0.0) "D${r.barDiameter.toInt()} @ ${r.spacing.toInt()} mm/m" else "${r.barString} /m"

    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val inp = solved ?: return null
        return ElementDxfDrawings.raftSheet(
            title = "RAFT FOUNDATION (${inp.code.name})",
            widthMm = inp.raftWidthMm, lengthMm = inp.raftLengthMm, thicknessMm = inp.thicknessMm, coverMm = res.coverMm,
            columns = inp.columns.map { Triple(it.xMm, it.yMm, Pair(it.widthMm, it.depthMm)) },
            bands = res.strips.map {
                ElementDxfDrawings.RaftBand(
                    tag = (if (it.axis == RaftFoundationEngine.Axis.X) "X" else "Y") + it.index,
                    alongX = it.axis == RaftFoundationEngine.Axis.X,
                    startMm = it.bandStartMm, widthMm = it.bandWidthMm,
                    bottom = ElementDxfDrawings.SheetBar(it.bottom.barDiameter, RaftFoundationEngine.barCount(it.bottom, it.bandWidthMm), it.bottom.spacing),
                    top = ElementDxfDrawings.SheetBar(it.top.barDiameter, RaftFoundationEngine.barCount(it.top, it.bandWidthMm), it.top.spacing),
                    bottomSplicesMm = RaftTakeoff.spliceCentres(inp, if (it.axis == RaftFoundationEngine.Axis.X) inp.raftWidthMm - 2 * res.coverMm else inp.raftLengthMm - 2 * res.coverMm, it.bottom.barDiameter, false),
                    topSplicesMm = RaftTakeoff.spliceCentres(inp, if (it.axis == RaftFoundationEngine.Axis.X) inp.raftWidthMm - 2 * res.coverMm else inp.raftLengthMm - 2 * res.coverMm, it.top.barDiameter, true)
                )
            },
            notes = listOf(
                "REVIEW ONLY - NOT A FABRICATION DETAIL",
                "Conventional strip method. X strips: bars along X, outer layer; Y strips: bars along Y, inner layer. Strip tags X1.. (by Y) and Y1.. (by X).",
                "Bottom bars under the columns, top bars between the columns, per metre width of the band, from the calc result." +
                    // The calc is the rigid (linear pressure) method for every code; the sheet must not claim the ECP applicability
                    // conditions when they are unmet, still waiting for an input, or do not apply to the selected code.
                    when (res.rigidity.status) {
                        RaftFoundationEngine.RigidStatus.RIGID -> " Rigid method: ECP 203-2025 6-7-5-2 conditions met."
                        RaftFoundationEngine.RigidStatus.NOT_RIGID -> " Neither ECP 203-2025 6-7-5-2 condition is met: the raft is flexible and 6-7-5-3 requires an elastic-foundation analysis."
                        RaftFoundationEngine.RigidStatus.NOT_ASSESSED -> " Enter " + when {
                            res.rigidity.krX == null && res.rigidity.needsK && res.rigidity.beta == null -> "Esoil and K"
                            res.rigidity.krX == null -> "Esoil"
                            else -> "K"
                        } + " to complete the ECP 203-2025 6-7-5-2 rigidity check (the rigid method applies when either condition is met)."
                        RaftFoundationEngine.RigidStatus.NOT_REQUIRED -> ""
                    }
            ) + res.notes
        )
    }

    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context, drawing = buildDxfDrawing(), baseName = "Raft", scope = viewModelScope, onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        val inp = solved ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                val file = File(dir, "Raft_${System.currentTimeMillis()}.pdf")
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap
                pendingDrawingBitmap = null
                val codeName = when (inp.code) { DesignCode.ACI -> "ACI 318"; DesignCode.SBC -> "SBC 304"; else -> "ECP 203" }
                val inputs = linkedMapOf(
                    "Design Code" to codeName,
                    "Raft" to "${inp.raftWidthMm.toInt()} x ${inp.raftLengthMm.toInt()} x ${inp.thicknessMm.toInt()} mm",
                    "Allowable Soil Pressure" to "${inp.soilAllowableKpa} kPa",
                    "fcu / fy" to "${inp.fcu} / ${inp.fy} MPa"
                ) + (inp.esoilMpa?.let { mapOf("Soil modulus Esoil" to "$it MPa") } ?: emptyMap()) +
                    (inp.subgradeKnM3?.let { mapOf("Subgrade modulus K" to "$it kN/m3") } ?: emptyMap()) +
                    inp.columns.mapIndexed { i, c ->
                    "Column ${i + 1}" to "x=${c.xMm.toInt()} y=${c.yMm.toInt()} ${c.widthMm.toInt()}x${c.depthMm.toInt()} mm, Pu=${c.puKn} kN, Ps=${c.psKn} kN"
                }
                // A verdict is rendered only when one exists: SAFE, or NOT SAFE on a known numeric failure. Checks passing
                // with the rigid method not shown to apply (blank soil values or 6-7-5-2 unmet) is carried by the notes instead.
                val results = linkedMapOf(
                    "Service pressure corners" to res.serviceCornerPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa",
                    "Allowable net of self-weight" to "%.1f kPa".format(res.allowableNetKpa),
                    "Concrete Volume" to "%.2f m3".format(res.concreteVolumeM3),
                    // One weight on the report too: the schedule's total with its laps once a stock length is entered,
                    // the plan-length estimate when none was.
                    (if (inp.stockLengthMm != null) "Steel Weight (includes lap splices)" else "Steel Weight (estimate)") to
                        "%.0f kg".format(if (inp.stockLengthMm != null) RaftTakeoff.bbs(inp, res).sumOf { it.totalWeightKg } else res.steelWeightKg)
                ) + (if (res.isSafe || !res.checksOk) mapOf("Verdict" to (if (res.isSafe) "SAFE" else "NOT SAFE")) else emptyMap<String, String>()
                ) + res.strips.map {
                    "Strip ${it.axis.name}${it.index} (b=${it.bandWidthMm.toInt()} mm)" to "bottom ${barText(it.bottom)}, top ${barText(it.top)}, M+ ${"%.0f".format(it.mBottomKnM)} / M- ${"%.0f".format(it.mTopKnM)} kN.m"
                } + res.notes.mapIndexed { i, n -> "Note ${i + 1}" to n }
                val checks = ArrayList<GenericSafetyCheck>()
                checks += GenericSafetyCheck("Soil bearing (service, max)", res.serviceCornerPressuresKpa.max(), res.allowableNetKpa, "kPa", res.bearingOk)
                checks += GenericSafetyCheck("Contact (q min >= 0)", res.serviceCornerPressuresKpa.min(), 0.0, "kPa", res.contactOk, direction = CheckDirection.MINIMUM)
                res.punching.forEach { checks += GenericSafetyCheck("Punching C${it.columnIndex}", it.appliedMpa, it.capacityMpa, "MPa", it.ok) }
                res.strips.forEach { checks += GenericSafetyCheck("One-way shear ${it.axis.name}${it.index}", it.vMaxKn, it.oneWayCapacityKn, "kN", it.oneWayOk) }
                checks += GenericSafetyCheck("Thickness", res.thicknessMm, res.minThicknessMm, "mm", res.thicknessOk, direction = CheckDirection.MINIMUM)
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم لبشة", titleEn = "Raft Foundation Design Report",
                    subtitle = "Code: $codeName", designType = "Raft Foundation",
                    inputs = inputs, results = results, safetyChecks = checks, isSafe = res.isSafe,
                    drawingBitmap = drawingBitmap,
                    bbsEntries = com.civileg.app.domain.calculations.utils.RaftTakeoff.bbs(inp, res),
                    boqRows = com.civileg.app.domain.calculations.utils.RaftTakeoff.boq(
                        inp, res,
                        steelNote = if (inp.stockLengthMm != null) context.getString(com.civileg.app.R.string.raft_boq_steel_includes_laps) else null
                    ),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the raft result carries no calculation steps.
                    defaultCalculationSteps = false,
                    assessmentPending = res.checksOk && !res.isSafe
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
