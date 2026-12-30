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
import com.civileg.app.domain.plan2d.RaftPageFields
import com.civileg.app.domain.plan2d.pageFields
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.utils.ElementDxfDrawings
import com.civileg.app.utils.sheetRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.civileg.app.domain.entities.CheckDirection

@HiltViewModel
class RaftFoundationViewModel @Inject constructor(
    private val planRepository: com.civileg.app.db.Plan2DRepository,
    private val designRepository: com.civileg.app.db.DesignRepository
) : ViewModel() {

    /**
     * The raft type this project's plan carries, as the fields this page reads.
     *
     * The type holds the plan dimensions, the thickness, the bearing capacity and the two strengths; the column
     * layout, the cover, the modulus and the stock length are not on the plan and stay the engineer's to enter here.
     * Nothing is designed: the page fills its inputs and he presses Design.
     */
    suspend fun planTypeFields(projectId: Long, typeId: String = "", elementId: Int = -1): RaftPageFields? {
        // The block this page was opened on. A save records it against the design, so the plan can state that this
        // element has one; without it the element reads "not linked yet" after it has been designed and saved.
        planElementId = elementId
        val loaded = planRepository.load(projectId)
        if (loaded !is com.civileg.app.db.Plan2DRepository.Load.Loaded) return null
        val state = loaded.state
        val resolvedTypeId = typeId.ifBlank { state.elements.firstOrNull { it.id == elementId }?.typeId.orEmpty() }
        val type = state.raftType(resolvedTypeId) ?: return null
        return type.pageFields()
    }

    private val _result = MutableLiveData<RaftFoundationEngine.Result?>()
    val result: LiveData<RaftFoundationEngine.Result?> = _result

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
        _error.value = message
    }

    fun clearResult() {
        _result.value = null
        _error.value = null
        solved = null
        pendingDrawingBitmap = null
    }

    fun calculate(input: RaftFoundationEngine.Input) {
        try {
            val res = RaftFoundationEngine.design(input)
            solved = input
            _result.value = res
            _error.value = null
        } catch (e: IllegalArgumentException) {
            solved = null
            _result.value = null   // a failed attempt must not leave the previous design on screen
            _error.value = e.message ?: fsT("تحقق من المدخلات", "Check the inputs")
        }
    }

    /** The record this page wrote last, so a second Save replaces it instead of stacking a copy of the same raft. */
    private var savedDesignId = 0L

    /** The plan block this page was opened on, or -1 when it was opened on its own. */
    private var planElementId: Int = -1

    /**
     * Save the shown raft into a project.
     *
     * The solved inputs go with the result. The result states the checks, the strips and the quantities, and it states
     * neither the raft's plan nor the columns it carries, so a record built from the result alone could not say what it
     * was designed for. [solved] is the snapshot the shown result was computed from, never the live fields.
     */
    fun saveRaft(projectId: Long, name: String) {
        val res = _result.value ?: return
        val inp = solved
        if (inp == null) {
            _error.value = fsT("أعد التصميم قبل الحفظ", "No solved inputs for this result; design again before saving")
            return
        }
        viewModelScope.launch {
            val rows = designRepository.saveRaftDesign(projectId, name, inp, res, id = savedDesignId)
            savedDesignId = rows.designId
            linkToPlan(projectId, rows.designId)
        }
    }

    /**
     * Records the saved design against the plan block this page was opened on.
     *
     * The design belongs to the block it was opened on, and a page opened on its own has none - the same rule the beam
     * and column pages follow. A function rather than an `if` inside the save because the seam is the thing that was
     * missing, and a seam is what a test can hold.
     */
    internal suspend fun linkToPlan(projectId: Long, designId: Long) {
        if (planElementId >= 0) planRepository.linkDesign(projectId, planElementId, designId)
    }

    /** Save this raft as a new record instead of replacing the one this page wrote last. */
    fun saveRaftAsNew(projectId: Long, name: String) {
        savedDesignId = 0L
        saveRaft(projectId, name)
    }

    /**
     * The sheet's one changing line, and the worst true thing about the drawing.
     *
     * A detailer reads the sheet, not the report, so a design that must not be built from cannot carry the same
     * line as one that is merely preliminary. Each case names the condition in a line that fits the sheet; the
     * sentence behind it stays in the report.
     */
    private fun statusLine(res: RaftFoundationEngine.Result): String = when {
        !res.contactOk -> "NOT VALID: CONTACT LOST - RESULTANT OUTSIDE MIDDLE THIRD"
        res.stripRefusal != null -> "NOT VALID: STRIP DESIGN WITHHELD - SEE THE REPORT"
        res.rigidity.status == RaftFoundationEngine.RigidStatus.NOT_RIGID ->
            "NOT VALID: RIGID METHOD DOES NOT APPLY - 6-7-3-3 NEEDS ELASTIC ANALYSIS"
        !res.checksOk -> "NOT SAFE: A CHECK FAILS - SEE THE REPORT"
        else -> "REVIEW ONLY - NOT A FABRICATION DETAIL"
    }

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
                    top = ElementDxfDrawings.SheetBar(it.top.barDiameter, RaftFoundationEngine.barCount(it.top, it.bandWidthMm), it.top.spacing)
                )
            },
            // One line, and it is the sheet's status line: the same place the review warning sits, saying the worst
            // true thing about this drawing. A design that is wrong to build from must not look merely preliminary.
            // Everything the sheet used to print beyond this is in the report - the method, the clause and the
            // rigidity sentence are the engine's own notes (RaftFoundationEngine:294-324, printed as Note 1..n), and
            // the arrangement sentence moves there below. The owner's rule: a few lines on the drawing, the rest in
            // the report, and a line that repeats is deleted rather than shortened.
            notes = listOfNotNull(statusLine(res), RaftTakeoff.lapBasis(inp, res)),
            // The sheet draws its joints and prints its STOCK line from the same call the bar schedule prices, so a sheet can
            // never show a splice the schedule does not cut.
            // The lap row is the bar's own: the strip's spacing and the design's cover decide the Table 25.4.2.2 row, and the
            // sheet states the top layer's lap because psi_t is 1.3 there and 1.0 on the bottom - the governing of the two.
            cutOf = { len, dia ->
                val band = res.strips.firstOrNull()
                RaftTakeoff.barCut(len, dia, inp, band?.bottom?.spacing ?: 0.0, res.coverMm, topBar = true)
            }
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
                ) + (inp.stockLengthMm?.let { mapOf("Stock bar length" to "$it mm") } ?: emptyMap()) +
                    (inp.esoilMpa?.let { mapOf("Soil modulus Esoil" to "$it MPa") } ?: emptyMap()) +
                    (inp.subgradeKnM3?.let { mapOf("Subgrade modulus K" to "$it kN/m3") } ?: emptyMap()) +
                    inp.columns.mapIndexed { i, c ->
                    "Column ${i + 1}" to "x=${c.xMm.toInt()} y=${c.yMm.toInt()} ${c.widthMm.toInt()}x${c.depthMm.toInt()} mm, Pu=${c.puKn} kN, Ps=${c.psKn} kN"
                }
                // A verdict is rendered only when one exists: SAFE, or NOT SAFE on a known numeric failure. Checks passing
                // with the rigid method not shown to apply (blank soil values or 6-7-3-2 unmet) is carried by the notes instead.
                val results = linkedMapOf(
                    "Service pressure corners" to res.serviceCornerPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa",
                    "Allowable net of self-weight" to "%.1f kPa".format(res.allowableNetKpa),
                    "Concrete Volume" to "%.2f m3".format(res.concreteVolumeM3),
                    // With no strip design or no stock length there is no schedule, and a tonnage is priced off the schedule.
                    "Steel Weight (estimate)" to if (res.strips.isEmpty() || inp.stockLengthMm == null) "withheld - see the note" else "%.0f kg".format(res.steelWeightKg)
                ) + (if (res.isSafe || !res.checksOk) mapOf("Verdict" to (if (res.isSafe) "SAFE" else "NOT SAFE")) else emptyMap<String, String>()
                ) + res.strips.map {
                    "Strip ${it.axis.name}${it.index} (b=${it.bandWidthMm.toInt()} mm)" to "bottom ${it.bottom.sheetRow()}, top ${it.top.sheetRow()}, M+ ${"%.0f".format(it.mBottomKnM)} / M- ${"%.0f".format(it.mTopKnM)} kN.m"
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
                    boqRows = com.civileg.app.domain.calculations.utils.RaftTakeoff.boq(inp, res),
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the raft result carries no calculation steps.
                    defaultCalculationSteps = false,
                    // The one line the sheet used to print that is not the engine's: it describes the drawing's
                    // arrangement, so it belongs in the report body now that the sheet carries only the warning.
                    calculationNotes = listOf(
                        "Bottom bars under the columns, top bars between the columns, per metre width of the band, " +
                            "from the calc result."
                    ),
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
