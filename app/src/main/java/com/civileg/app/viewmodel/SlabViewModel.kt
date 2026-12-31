package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculationValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.civileg.app.domain.calculations.ecp.EcpLoadBasis

@HiltViewModel
class SlabViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.SlabResult?>()
    val result: LiveData<CalculatorEngine.SlabResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()

    // The rows belong to the design on screen, not to the fields under the editor: produced once per solve, on the compute dispatcher.
    private val _boqRows = MutableStateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>>(emptyList())
    val boqRows: StateFlow<List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow>> = _boqRows
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    // Store actual inputs for PDF export
    private var lastInputs: SlabStoredInputs? = null
    private val _solvedInputs = MutableLiveData<SlabStoredInputs?>()
    /** Exactly what the shown result was solved with. Screen drawing/BBS/BOQ read this, never live fields. */
    val solvedInputs: LiveData<SlabStoredInputs?> = _solvedInputs

    /** Drop the shown result and its inputs (any edit, toggle or new attempt makes them stale). */
    fun clearResult() {
        _result.value = null
        _validationReport.value = null
        _error.value = null
        lastInputs = null
        _solvedInputs.value = null
        pendingDrawingBitmap = null
    }

    data class SlabStoredInputs(
        val lx: Double, val ly: Double, val deadLoad: Double, val liveLoad: Double,
        val fcu: Double, val fy: Double, val ts: Double, val preferredDiameter: Int,
        val code: DesignCode, val type: CalculatorEngine.SlabType,
        val prestressForce: Double, val dropPanelThickness: Double, val columnSize: Double,
        val openingWidth: Double, val openingLength: Double,
        val ribWidth: Double, val ribSpacing: Double,
        val exposureClass: Int = 1,
        val deflectionConditionsConfirmed: Boolean = false,
        /** The user's declared support system; UNSPECIFIED means none was stated (nothing is presumed). */
        val supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED
    )

    fun calculateSlabPro(
        lx: Double,
        ly: Double,
        deadLoad: Double,
        liveLoad: Double,
        fcu: Double,
        fy: Double,
        ts: Double,
        preferredDiameter: Int,
        code: DesignCode,
        type: CalculatorEngine.SlabType = CalculatorEngine.SlabType.SOLID,
        prestressForce: Double,
        dropPanelThickness: Double,
        columnSize: Double,
        openingWidth: Double,
        openingLength: Double,
        ribWidth: Double,
        ribSpacing: Double,
        exposureClass: Int = 1,
        deflectionConditionsConfirmed: Boolean = false,
        unitPriceConcrete: Double? = null,
        unitPriceSteel: Double? = null,
        supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED
    ) {

        this.slabSupportCondition = supportCondition
        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            try {
                InputGuard.positive("lx", lx)
                InputGuard.positive("ly", ly)
                InputGuard.nonNegative("deadLoad", deadLoad)
                InputGuard.nonNegative("liveLoad", liveLoad)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("ts", ts)
                InputGuard.positive("preferredDiameter", preferredDiameter)
                // Store inputs for PDF export
                val stored = SlabStoredInputs(
                    lx, ly, deadLoad, liveLoad, fcu, fy, ts, preferredDiameter,
                    code, type, prestressForce, dropPanelThickness, columnSize,
                    openingWidth, openingLength, ribWidth, ribSpacing, exposureClass, deflectionConditionsConfirmed,
                    supportCondition
                )

                val res = withContext(Dispatchers.Default) { calculatorEngine.designSlab(
                    lxM = lx, lyM = ly, deadLoad = deadLoad, liveLoad = liveLoad,
                    fcu = fcu, fy = fy, ts = ts, preferredDiameter = preferredDiameter,
                    code = code, type = type, prestressForce = prestressForce,
                    dropPanelThickness = dropPanelThickness, columnSize = columnSize,
                    openingWidth = openingWidth, openingLength = openingLength,
                    ribWidth = ribWidth, ribSpacing = ribSpacing, exposureClass = exposureClass,
                    deflectionConditionsConfirmed = deflectionConditionsConfirmed,
                    unitPriceConcrete = unitPriceConcrete, unitPriceSteel = unitPriceSteel,
                    supportCondition = supportCondition
                ) }
                
                // Validate consistency & Dead Load logic
                val report = CalculationValidator.validateSlab(res)
                val dlReport = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to ts), deadLoad)
                
                val combinedWarnings = report.warnings + dlReport.warnings
                _validationReport.value = report.copy(warnings = combinedWarnings)
                
                lastInputs = stored
                _solvedInputs.value = stored
                _result.value = res
                _boqRows.value = withContext(Dispatchers.Default) { runCatching { BoqEstimator.slabRows(res, stored.lx, stored.ly, "S1") }.getOrDefault(emptyList()) }
                _error.value = null
            } catch (e: Exception) {
                _boqRows.value = emptyList()  // a failed solve must not leave the last design's rows standing
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في الحساب: ", "Calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same slab's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L
    private var savedSlabId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L; savedSlabId = 0L }
        return savedDesignId to savedSlabId
    }

    fun saveSlab(projectId: Long, name: String, result: CalculatorEngine.SlabResult) {
        // The record may only be written from the inputs the shown result was solved with. Without them the store falls
        // back to its own defaults - spanX 4.0, spanY 5.0, fcu 25.0, fy 360.0 - and writes a slab whose span and grade
        // nobody entered, which reads on reopen as though the engineer had. Refused, and said out loud, the way
        // FootingViewModel refuses a save with no solved inputs: a save that quietly does nothing is worse than the wrong
        // record, because the engineer believes it saved.
        //
        // This branch is a fence, not a fix for a live number: lastInputs is assigned only beside _result (see
        // calculateSlabPro) and cleared only in clearResult(), which nulls the result on the line before, so no result can
        // reach here without its inputs today.
        val inputs = lastInputs
        if (inputs == null) {
            _error.value = com.civileg.app.domain.calculations.fsT(
                "أعد التصميم قبل الحفظ",
                "No solved inputs for this result; design again before saving"
            )
            return
        }
        viewModelScope.launch {
            val (designId, slabId) = rowsFor(projectId)
            val rows = repository.saveSlabDesign(projectId, name, result, inputs.lx, inputs.ly, inputs.fcu, inputs.fy, designId, slabId)
            savedDesignId = rows.designId
            savedSlabId = rows.detailId
        }
    }

    /** Save this slab as a new record instead of replacing the one this page wrote last. */
    fun saveSlabAsNew(projectId: Long, name: String, result: CalculatorEngine.SlabResult) {
        savedDesignId = 0L
        savedSlabId = 0L
        saveSlab(projectId, name, result)
    }

    /**
     * The cover the design ran on: [CalculatorEngine.SlabResult.coverMm] when it was recorded, and the code's own
     * minimum when the record says 0.
     *
     * Written once, because this page had three different answers for one number. The solid-slab branch and the
     * report read the field and fell back to the code minimum, the section that every other slab type draws passed a
     * literal 25.0, and the schedule fell back to 25.0 as well - so a slab designed at the code minimum was drawn at
     * 25, measured at 25, and its bar lengths came out of a cover the calculation never used. SlabResult.coverMm
     * documents 0 as "not recorded, the drawing must use this value", so the zero falls back to the code's minimum
     * and never to a number the drawing owns.
     */
    private fun coverOf(res: CalculatorEngine.SlabResult): Double =
        if (res.coverMm > 0.0) res.coverMm
        else com.civileg.app.domain.calculations.CalculationFactory.getSlabDesign(res.code).getMinCover()

    /**
     * The design's own bar schedule for this slab, from BbsGenerator: the same list the PDF's schedule prints,
     * with the spans in the order the sheet draws them (short span first, the direction the calc designs as main).
     *
     * Its counts are the numbers the sheet states beside a mark, so one mark carries one number wherever it is
     * printed - report row, schedule, plan callout.
     */
    private fun slabBbsEntries(
        res: CalculatorEngine.SlabResult,
        inputs: SlabStoredInputs,
        // Handed in rather than read here: one cover for the schedule, the plan, the section and the report, from
        // coverOf(). A second copy of the expression is how the schedule and the sheet beside it come to state
        // different numbers for the same bar.
        coverMm: Double
    ): List<com.civileg.app.domain.calculations.utils.BbsEntry> = runCatching {
        val lxMm = minOf(inputs.lx, inputs.ly) * 1000.0
        val lyMm = maxOf(inputs.lx, inputs.ly) * 1000.0
        BbsGenerator.generateSlabBbs(
            "S1", res, lxMm, lyMm,
            coverMm = coverMm,
            lapContext = com.civileg.app.domain.calculations.utils.SlabLapContext.of(
                inputs.code, inputs.fcu, inputs.fy, inputs.ts
            ),
            crank = if (crankBottomBars && res.coverMm > 0.0)
                BbsGenerator.slabCrank(
                    res.thickness, res.coverMm, res.reinforcementMain.diameter,
                    lxMm - inputs.columnSize,
                    slabSupportCondition
                )
            else null
        )
    }.getOrDefault(emptyList())

    /** The bars the schedule states for one mark: its pieces added up, because a stock split prints a mark twice. */
    private fun markCount(
        entries: List<com.civileg.app.domain.calculations.utils.BbsEntry>,
        mark: String
    ): Int = entries.filter { it.barMark == mark }.sumOf { it.count }

    /** Standalone DXF sheet for the current slab design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if(res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK && !res.engineeringAcceptance) return null
        // A waffle the engine did not design has no member to export: the file would be a drawing of a slab nobody
        // designed. The screen shows the engine's reason where the sheet was; this refuses the file the same way.
        if (res.type == CalculatorEngine.SlabType.WAFFLE && res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED) return null
        val inputs = lastInputs ?: return null
        // Computed before either path, because both draw the same cover: this function used to compute it inside the
        // solid-slab branch only, and the section below - the path every other slab type takes - passed a literal
        // 25.0 instead. A slab designed at the code minimum was therefore drawn at a cover the calculation never used,
        // on the same sheet whose schedule printed the design's own number.
        val cover = coverOf(res)
        if (res.type == CalculatorEngine.SlabType.SOLID && inputs.lx > 0.0 && inputs.ly > 0.0 && res.reinforcementMain.spacing > 0.0) {
            val slabBbs = slabBbsEntries(res, inputs, cover)
            val coverNote = if (res.code == DesignCode.ECP)
                "Cover ${cover.toInt()} mm is the value used in the calculation (ECP 203 Table 4-13, slab, exposure class ${res.exposureClass}), chosen on the page"
            else "Cover ${cover.toInt()} mm is the value used in the calculation"
            return com.civileg.app.utils.ElementDxfDrawings.slabSheet(
                title = "SLAB ${inputs.type.displayNameEn}",
                // The calc designs the SHORT span as the main direction whatever order the user typed the spans in.
                lxMm = minOf(inputs.lx, inputs.ly) * 1000.0,
                lyMm = maxOf(inputs.lx, inputs.ly) * 1000.0,
                thicknessMm = res.thickness,
                coverMm = cover,
                mainDiaMm = res.reinforcementMain.diameter.toDouble(),
                mainSpacingMm = res.reinforcementMain.spacing,
                secDiaMm = res.reinforcementSecondary.diameter.toDouble(),
                secSpacingMm = res.reinforcementSecondary.spacing,
                fyMpa = inputs.fy,
                fcuMpa = inputs.fcu,
                fcCylMpa = if (res.code == DesignCode.ECP) 0.0 else inputs.fcu,   // ECP: no cube-to-cylinder factor, so no lap lengths
                // A result reloaded from an older save has no top mesh field (Gson leaves it null), hence the nullable view.
                topDiaMm = if ((res.topMeshBar as CalculatorEngine.ReinforcementBar?)?.let { it.spacing > 0.0 } == true) res.topMeshBar.diameter.toDouble() else 0.0,
                topSpacingMm = (res.topMeshBar as CalculatorEngine.ReinforcementBar?)?.spacing ?: 0.0,
                // The counts the schedule states, so the callout on the plan is the schedule's number and not one
                // this drawing worked out from the spacing.
                mainBarCount = markCount(slabBbs, "01"),
                secBarCount = markCount(slabBbs, "02"),
                code = res.code,
                reviewNotes = (if (res.code == DesignCode.ACI) listOf("ACI 318 evaluated from SBC 304 text") else emptyList()) + listOf(
                    "Bottom mesh of a simply supported slab only, as calculated; support top steel, continuity, curtailment and bent-up bars are not designed or drawn",
                    coverNote,
                    if (res.code == DesignCode.ECP) "Bars straight, clear length less cover; a bar longer than the 12 m stock length (an app assumption, not a code requirement) splits with ECP lap splices (ECP 203 4-2-5-4-1), drawn in the BAR SHAPES panel"
                    else "Bars straight, clear length less cover; laps only above the 12 m stock length (an app assumption, not a code requirement), SBC 304 Table 25.5.2.1",
                    // Never claim "not issued" next to a number: with both user unit prices the line is the cost; without them the original wording stays.
                    if (res.unitPriceConcrete != null && res.unitPriceSteel != null)
                        "Cost " + String.format(java.util.Locale.US, "%,.2f", res.cost) + " from user-entered unit prices (concrete " + String.format(java.util.Locale.US, "%,.2f", res.unitPriceConcrete) + " per m3, steel " + String.format(java.util.Locale.US, "%,.2f", res.unitPriceSteel) + " per kg)"
                    else "Steel cost NOT ISSUED"
                // The engine's warnings change how a reader uses this sheet, so they print here; the sheet is
                // English-only, so it reads the English projection. With no pair list (a branch not migrated, or a
                // design restored from before the field) exportWarnings prints what this line printed before.
                ) + com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
            )
        }
        return com.civileg.app.utils.ElementDxfDrawings.slabSection(
            title = "SLAB ${inputs.type.displayNameEn}",
            spanMm = inputs.lx * 1000.0,
            thicknessMm = res.thickness.toDouble(),
            coverMm = cover,
            mainBarDiaMm = res.reinforcementMain.diameter.toDouble(),
            mainSpacingMm = res.reinforcementMain.spacing.toDouble()
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        val drawing = buildDxfDrawing()
        val res = _result.value
        if (drawing == null && res != null && res.type == CalculatorEngine.SlabType.WAFFLE &&
            res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED
        ) {
            // Refused for the same reason the sheet is: nothing was designed to draw. DxfQuickExport reports a null
            // drawing to the page, and the page had no message of its own for it, so the reason goes here.
            _error.value = res.warningsEn?.firstOrNull { it.startsWith("Not designed: ") }
                ?: res.warnings.firstOrNull { it.startsWith("Not designed: ") }
            onComplete(null)
            return
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = drawing,
            baseName = "Slab",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    /** Screen-declared field-crank option for the solid slab schedule; the PDF must build the same rows. */
    private var crankBottomBars = false

    /** The last declared support system, so the PDF builds the same crank ends and minimum thickness. */
    private var slabSupportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition =
        com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED

    fun setCrankBottomBars(enabled: Boolean) {
        crankBottomBars = enabled
    }

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        // A design that is drawn on the screen must produce its sheet. The hordi acceptance flag cannot be true on
        // this engine's hordi path - serviceabilityAssessed is set false there because the 50 mm topping is an assumed
        // input - so gating the export on it refused every hordi design the page could produce, and one English
        // sentence in a snackbar was the whole explanation. The items that are not complete are printed on the sheet
        // now (HordiExportNotes), and the screen names the first one in Arabic.
        val res = _result.value ?: run {
            _error.value = "لا يوجد تصميم لتصديره: احسب البلاطة أولاً."
            onComplete(null)
            return
        }
        val inputs = lastInputs ?: run {
            _error.value = "مدخلات التصميم غير محفوظة: أعد الحساب ثم أعد التصدير."
            onComplete(null)
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { _isExporting.value = true }
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                // The old NativePdfExporter (android.graphics.pdf + Canvas) was removed:
                // it can SIGSEGV inside Skia with no catchable exception.
                val fileName = "Slab_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, fileName)

                // Generate drawing bitmap (bilingual, type-aware)
                // Use captured Compose drawing bitmap if available, otherwise fallback to PdfDrawingGenerator
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap ?: try {
                    com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSlabDrawingByType(
                        slabType = inputs.type,
                        spanX = inputs.lx, spanY = inputs.ly, thickness = res.thickness,
                        mainDia = res.reinforcementMain.diameter.toDouble(),
                        mainSpacing = res.reinforcementMain.spacing,
                        distDia = res.reinforcementSecondary.diameter.toDouble(),
                        distSpacing = res.reinforcementSecondary.spacing,
                        // The cover the design ran on, by the same expression the DXF paths use. Omitted, this took
                        // PdfDrawingGenerator's own 25.0 default; written here as its own fallback, it was a second
                        // answer to a question the page already answered - a record with no cover drew at 25 in the
                        // report while the section beside it drew the code minimum.
                        cover = coverOf(res),
                        // Slab screen has no plan-size input: plan size stays absent (0.0), not invented.
                        dropPanelThickness = inputs.dropPanelThickness,
                        ribWidth = inputs.ribWidth,
                        ribSpacing = inputs.ribSpacing,
                        columnSize = inputs.columnSize
                    )
                } catch (e: Exception) { e.printStackTrace(); null }
                pendingDrawingBitmap = null  // consume after use

                // Language fix (2026-08-04): ProfessionalEnglishPdfReporter uses Helvetica (English-only).
                // Always pass English keys — Arabic keys would appear garbled.
                val codeName = when(inputs.code) {
                    DesignCode.ACI -> "ACI 318 evaluated from SBC 304 text"
                    DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }
                val inputsMap = mapOf(
                    "Slab Type" to inputs.type.displayNameEn,
                    "Design Code" to codeName,
                    "Short Span Lx" to "${inputs.lx} m",
                    "Long Span Ly" to "${inputs.ly} m",
                    "Dead Load" to "${inputs.deadLoad} kN/m²",
                    "Live Load" to "${inputs.liveLoad} kN/m²",
                    (if (res.code == DesignCode.ECP) "f'cu" else "f'c (cylinder)") to "${inputs.fcu} MPa",
                    "fy" to "${inputs.fy} MPa",
                    "Thickness" to "${res.thickness} mm",
                    "Bar Diameter" to "${inputs.preferredDiameter} mm"
                )
                // One schedule for this export: its counts feed the report rows, and the same list is the
                // PDF's schedule section.
                val bbs = slabBbsEntries(res, inputs, coverOf(res))
                val resultsMap = mutableMapOf(
                    "Moment Mx" to "${String.format("%.2f", res.momentX)} kN.m",
                    "Moment My" to (if (res.longAsMinGoverns) "As,min governs" else if (res.momentY <= 0.0) "-" else "${String.format("%.2f", res.momentY)} kN.m"),
                    // The count is the schedule's, so the report row and the plan callout state one number for one
                    // mark. The callout shape is what the sheet gate reads; barString is the fallback when the
                    // schedule gave no count.
                    "Main Reinforcement" to (res.reinforcementMain.barCallout(markCount(bbs, "01"))
                        ?: res.reinforcementMain.barString),
                    "Secondary Reinforcement" to (res.reinforcementSecondary.barCallout(markCount(bbs, "02"))
                        ?: res.reinforcementSecondary.barString),
                    "Min Thickness" to "${String.format("%.0f", res.minThickness)} mm",
                    "Punching Safe" to if (res.punchingSafe) "PASS" else "FAIL",
                    "Utilization" to com.civileg.app.domain.calculations.utils.UtilizationDisplay.reportText(res),
                    "Concrete Volume" to "${String.format("%.2f", res.concreteVolume)} m³",
                    "Steel Weight (${if (res.type == com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.WAFFLE) com.civileg.app.domain.calculations.base.SlabSteelBasis.NOTE_NONE else com.civileg.app.domain.calculations.base.SlabSteelBasis.NOTE})" to "${String.format("%.1f", res.steelWeight)} kg"
                )
                if (res.punchingStressAtDrop > 0.0) {
                    resultsMap["Punching Stress at Drop"] = "${String.format("%.2f", res.punchingStressAtDrop)} MPa"
                }
                val safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(
                        name = chk.name,
                        calculated = chk.value,
                        limit = chk.limit,
                        unit = chk.unit,
                        passed = chk.isSafe,
                        notAssessed = chk.notAssessed,  // a not-assessed row is not a failure: the PDF banner must say PRELIMINARY, not UNSAFE
                        reason = chk.reason,
                        direction = chk.direction
                    )
                }

                // The dead-load consistency warning is computed when the slab is designed. The PDF is
                // the artifact the engineer files, so it carries the same comparison the screen shows.
                val inputWarnings = _validationReport.value?.warningsEn.orEmpty()
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم البلاطة - ${inputs.type.displayNameAr}",
                    titleEn = "Slab Design Report - ${inputs.type.displayNameEn}",
                    subtitle = "Code: $codeName  •  Lx=${inputs.lx}m, Ly=${inputs.ly}m",
                    designType = inputs.type.displayNameEn,
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    assessmentPending = safetyChecks.any { it.notAssessed },
                    basis = EcpLoadBasis.EN_ROWS,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = bbs,
                    boqRows = BoqEstimator.slabRows(res, inputs.lx, inputs.ly, "S1"),
                    inputWarnings = inputWarnings,
                    // The engine's findings, in their English projection: the report is English-only and prints them
                    // in their own section, so a check that failed on the page is a line in the filed report too.
                    designWarnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn) +
                        (if (res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK)
                            com.civileg.app.domain.calculations.utils.HordiExportNotes.itemsEn(
                                serviceabilityAssessed = res.serviceabilityAssessed,
                                bondClassAssessed = res.bondClassAssessed,
                                barBondClassKnown = res.barBondClass != null &&
                                    res.barBondClass != com.civileg.app.domain.entities.BarBondClass.UNKNOWN,
                                isSafe = res.isSafe
                            )
                        else emptyList()),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    // The sheet carried the incomplete items; the screen says the first of them in Arabic, so the
                    // engineer does not have to read the report to learn what it did not check.
                    if (res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) {
                        com.civileg.app.domain.calculations.utils.HordiExportNotes.itemsAr(
                            serviceabilityAssessed = res.serviceabilityAssessed,
                            bondClassAssessed = res.bondClassAssessed,
                            barBondClassKnown = res.barBondClass != null &&
                                res.barBondClass != com.civileg.app.domain.entities.BarBondClass.UNKNOWN,
                            isSafe = res.isSafe
                        ).firstOrNull()?.let { _error.value = it }
                    }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _error.value = "PDF export failed: ${e.message ?: "Unknown error"}"
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message ?: "Unknown error")
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }
}

data class SlabInputData(
    val spanX: Double,
    val spanY: Double,
    val load: Double,
    /** ECP reads this as cube strength fcu; SBC and ACI read it as cylinder strength f'c (the screen label switches with the code). */
    val fcu: Double,
    val fy: Double,
    val type: CalculatorEngine.SlabType
)