package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.utils.DesignNumberFormat
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.InputGuard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.withContext
import com.civileg.app.domain.calculations.ecp.EcpLoadBasis

@HiltViewModel
class FlatSlabViewModel @Inject constructor(
    private val repository: DesignRepository
) : ViewModel() {

    private val _result = MutableLiveData<FlatSlabResult?>()
    val result: LiveData<FlatSlabResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // Store last input for PDF export
    private var lastInput: FlatSlabInput? = null
    /** Unit prices typed by the user (null = not entered). There is no built-in rate. */
    private var unitPriceConcrete: Double? = null
    private var unitPriceSteel: Double? = null
    fun setUnitPrices(concrete: Double?, steel: Double?) { unitPriceConcrete = concrete; unitPriceSteel = steel }
    private var lastCode: DesignCode = DesignCode.ECP   // code the shown result was computed with; the PDF header names it

    // Pending drawing bitmap for PDF export (set by UI before export)
    var pendingDrawingBitmap: android.graphics.Bitmap? = null


    /**
     * Main calculation entry point.
     * @param designCode "ECP" or "ACI"
     */
    fun calculateFlatSlab(
        panelType: PanelType,
        designMethod: DesignMethod,
        lx: Double,            // mm
        ly: Double,            // mm
        slabThickness: Double, // mm
        dropThickness: Double, // mm
        dropSizeX: Double,     // mm
        dropSizeY: Double,     // mm
        columnWidth: Double,   // mm
        columnDepth: Double,   // mm
        fcu: Double,           // MPa
        fy: Double,            // MPa
        liveLoad: Double,      // kN/m2
        floorFinish: Double,   // kN/m2
        numberOfFloors: Int,
        clearCover: Double,    // mm
        storyHeight: Double,   // m
        designCode: String = "ECP",
        /** Clear distance from the column face to the free edge, for the edge and corner outer punching section
         *  (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14). Null is the engineer's own answer - nothing entered - and the
         *  engine then builds the outline on the column face and says so on the row. It is never a default value. */
        edgeOffsetMm: Double? = null,
        /** ECP 203-2025 6-2-5-7-2(a): the adjacent span, mm. The clause prints no base for its 20%, so the difference
         *  is formed on the shorter of the two spans and both readings print. Null = not answered, and the waiver then
         *  cannot be taken. Never a zero by default. */
        adjacentSpanMm: Double? = null,
        /** 6-2-5-7-2(b): the depth of a rigid edge beam, mm. Null = not answered. */
        edgeBeamDepthMm: Double? = null,
        /** 6-2-5-7-2(b): the cantilever slab's projection beyond the column, mm. Null = not answered. */
        cantileverBeyondColumnMm: Double? = null
    ) {
        if (edgeOffsetMm != null) InputGuard.positive("edgeOffsetMm", edgeOffsetMm)
        if (adjacentSpanMm != null) InputGuard.positive("adjacentSpanMm", adjacentSpanMm)
        if (edgeBeamDepthMm != null) InputGuard.positive("edgeBeamDepthMm", edgeBeamDepthMm)
        if (cantileverBeyondColumnMm != null) InputGuard.positive("cantileverBeyondColumnMm", cantileverBeyondColumnMm)

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _error.value = null
            _errorMessage.value = null
            try {
                InputGuard.positive("lx", lx)
                InputGuard.positive("ly", ly)
                InputGuard.positive("slabThickness", slabThickness)
                InputGuard.nonNegative("dropThickness", dropThickness)
                InputGuard.nonNegative("dropSizeX", dropSizeX)
                InputGuard.nonNegative("dropSizeY", dropSizeY)
                InputGuard.positive("columnWidth", columnWidth)
                InputGuard.positive("columnDepth", columnDepth)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.nonNegative("liveLoad", liveLoad)
                InputGuard.nonNegative("floorFinish", floorFinish)
                InputGuard.positive("numberOfFloors", numberOfFloors)
                InputGuard.positive("clearCover", clearCover)
                InputGuard.positive("storyHeight", storyHeight)
                val input = FlatSlabInput(
                    panelType = panelType,
                    designMethod = designMethod,
                    lx = lx, ly = ly,
                    slabThickness = slabThickness,
                    dropThickness = dropThickness,
                    dropSizeX = dropSizeX, dropSizeY = dropSizeY,
                    columnWidth = columnWidth, columnDepth = columnDepth,
                    fcu = fcu, fy = fy,
                    liveLoad = liveLoad, floorFinish = floorFinish,
                    numberOfFloors = numberOfFloors,
                    clearCover = clearCover, storyHeight = storyHeight,
                    edgeOffsetMm = edgeOffsetMm,
                    adjacentSpanMm = adjacentSpanMm,
                    edgeBeamDepthMm = edgeBeamDepthMm,
                    cantileverBeyondColumnMm = cantileverBeyondColumnMm
                )
                lastInput = input

                val domainCode = when (designCode) {
                    "ACI" -> DesignCode.ACI
                    "SBC" -> DesignCode.SBC
                    else -> DesignCode.ECP
                }
                lastCode = domainCode
                val designer = CalculationFactory.getFlatSlabDesign(domainCode)

                val result = withContext(Dispatchers.Default) { designer.design(input) }
                _result.value = result
            } catch (e: Exception) {
                _result.value = null  // a failed attempt must not leave the previous design on screen
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في حساب البلاطة المسطحة: ", "Flat slab calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * Export results to PDF report.
     */
    /** Standalone DXF sheet for the current flat slab design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val input = lastInput ?: return null
        return buildDxfDrawing(flatSlabBbsEntries(res, input))
    }

    /** Same drawing with the schedule rows already computed, so an export runs the detailing once. */
    private fun buildDxfDrawing(
        bbsEntries: List<com.civileg.app.domain.calculations.utils.BbsEntry>
    ): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        val input = lastInput ?: return null
        return com.civileg.app.utils.FlatSlabDxfSheet.typicalPanelSheet(
            input = input,
            res = res,
            codeLabel = when (lastCode) {
                DesignCode.ACI -> "ACI 318 from SBC 304 text"
                DesignCode.SBC -> "SBC 304"
                else -> "ECP 203"
            },
            concreteLabel = if (lastCode == DesignCode.ECP)
                "fcu = ${input.fcu} MPa (cube)" else "f'c = ${input.fcu} MPa (cylinder)",
            // The schedule is part of the sheet, so the DXF file, the PDF drawing page and the
            // app's DXF view all show it. DxfExporter's appended block is not used here.
            bbsEntries = bbsEntries,
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn),
            // The method under the governing code's own name; the ACI and SBC strings are unchanged.
            methodLabel = input.designMethod.displayNameFor(lastCode)
        )
    }

    /**
     * Lap and stock-length context for the bar schedule: the shared detailing helper needs the concrete
     * and steel grades to size a lap. Null when a grade is missing, and then no lap is applied.
     */
    private fun lapContext(input: FlatSlabInput): com.civileg.app.domain.calculations.detailing.SlabBarDetailing.CodeContext? =
        com.civileg.app.domain.calculations.utils.FlatSlabDetailing.codeContext(
            lastCode, input.fcu, input.fy, input.slabThickness
        )

    /** Real schedule rows from BbsGenerator; empty when the code's bar-length rules are not implemented. */
    private fun flatSlabBbsEntries(
        res: com.civileg.app.domain.FlatSlabResult,
        input: FlatSlabInput
    ): List<com.civileg.app.domain.calculations.utils.BbsEntry> = runCatching {
        com.civileg.app.domain.calculations.utils.BbsGenerator.generateFlatSlabBbs(
            "FS1", res, input.lx, input.ly, input.clearCover, input.columnWidth, input.columnDepth,
            input.dropThickness > 0.0, sourceSupported = lastCode == DesignCode.ECP,
            lapContext = lapContext(input),
            // The stud length is the slab thickness between covers; without it the schedule has no stud row.
            slabThicknessMm = input.slabThickness
        )
    }.getOrDefault(emptyList())

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "FlatSlab",
            scope = viewModelScope,
            // The schedule is drawn on the sheet itself (FlatSlabDxfSheet), so the exporter must
            // not append a second copy below the border.
            bbsEntries = emptyList(),
            onComplete = onComplete
        )
    }

    fun exportToPdf(
        context: android.content.Context,
        onComplete: (java.io.File?) -> Unit
    ) {
        val res = _result.value ?: return
        val input = lastInput ?: return
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.withContext(Dispatchers.Main) { _isExporting.value = true }
            try {
                val fileName = "FlatSlab_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, fileName)

                val inputsMap = mapOf(
                    "Panel Type" to input.panelType.displayName,
                    "Method" to input.designMethod.displayNameFor(lastCode),
                    "Lx" to "${input.lx / 1000.0} m",
                    "Ly" to "${input.ly / 1000.0} m",
                    "Thickness" to "${input.slabThickness} mm",
                    "Column" to "${input.columnWidth}×${input.columnDepth} mm",
                    (if (lastCode == DesignCode.ECP) "fcu (cube)" else "f'c (cylinder)") to "${input.fcu} MPa",
                    "fy" to "${input.fy} MPa",
                    "DL (finish)" to "${input.floorFinish} kN/m²",
                    "LL" to "${input.liveLoad} kN/m²",
                    "Wu" to "${"%.2f".format(res.totalFactoredLoad)} kN/m²",
                    "Design Code" to when (lastCode) {
                        DesignCode.ACI -> "ACI 318 evaluated from SBC 304 text"
                        DesignCode.SBC -> "SBC 304 (clause numbers as ACI 318)"
                        else -> "ECP 203"
                    }   // the app names the code family; no edition is claimed beyond what each cited check states
                )

                // The schedule total, the same figure the BOQ row prints: the engine value is an upper bound and is not reported.
                val scheduleSteelKg = if (lastCode == DesignCode.ECP)
                    com.civileg.app.domain.calculations.utils.FlatSlabDetailing.scheduleSteelKg(res, input.lx, input.ly, input.clearCover, input.columnWidth, input.columnDepth, lapContext(input), slabThicknessMm = input.slabThickness) else null
                // A refused panel has no bar to print: its rebar rows are left out of the schedule rather than
                // carried as a zero bar the sheet would read as a design.
                val resultsMap = listOfNotNull(
                    "MoX" to "${"%.1f".format(res.panelMomentX)} kN.m",
                    "MoY" to "${"%.1f".format(res.panelMomentY)} kN.m",
                    "Col Strip +M" to "${"%.1f".format(res.columnStripMomentPos)} kN.m",
                    "Col Strip -M" to "${"%.1f".format(res.columnStripMomentNeg)} kN.m",
                    res.columnStripTopBarLabel?.let { "Col Top Rebar" to it },
                    res.columnStripBotBarLabel?.let { "Col Bot Rebar" to it },
                    "Punching Vu" to "${"%.1f".format(res.punchingShearVu)} kN",
                    "Punching Vc (concrete only)" to "${"%.1f".format(res.punchingShearVc)} kN"
                ).toMap() + listOfNotNull(
                    // The ring the card shows as four rows and the sheet prints as one callout, from the same fields:
                    // the report was the only one of the three surfaces that said nothing about the studs.
                    com.civileg.app.domain.calculations.utils.FlatSlabStuds.text(res)?.let { "Punching Studs" to it }
                ) + listOfNotNull(
                    // ECP 203 6-2-5-5 item هـ: the moment each column takes out of the column-strip negative moment.
                    // The label carries the clause and the fact that the figure is the column's total, because the
                    // report prints label and value as one row: no number reaches this page without saying that the
                    // upper and lower split was not made. Absent when the engine formed none, never a zero.
                    com.civileg.app.domain.calculations.utils.FlatSlabColumnMoments.interior(res)?.let {
                        com.civileg.app.domain.calculations.utils.FlatSlabColumnMoments.labelEn(interior = true) to it
                    },
                    com.civileg.app.domain.calculations.utils.FlatSlabColumnMoments.exterior(res)?.let {
                        com.civileg.app.domain.calculations.utils.FlatSlabColumnMoments.labelEn(interior = false) to it
                    }
                ) + mapOf(
                    "Deflection" to "${"%.2f".format(res.deflection)} mm",
                    "Concrete Vol" to "${"%.3f".format(res.concreteVolumePerPanel)} m³",
                    "Steel Wt (${com.civileg.app.domain.calculations.base.FlatSlabSteelBasis.note(scheduleSteelKg)})" to (scheduleSteelKg?.let { "${"%.1f".format(it)} kg" } ?: "not issued"),
                    // Same label as the on-screen gauge and the same value the engine computed once; the engine's own
                    // basis phrase follows verbatim, so the report cannot print a "utilisation" that divides
                    // something else, nor call a check governing when another check was not assessed.
                    "Utilization Ratio" to (
                        com.civileg.app.domain.calculations.utils.UtilizationDisplay.displayRatio(res)?.let { DesignNumberFormat.percent(it, 1) }
                            ?: ("n/a - a check failed (see Verdict): " + (com.civileg.app.domain.calculations.utils.UtilizationDisplay.markerCheckName(res) ?: "check not named by the engine"))
                        ) + (res.utilizationBasis?.let { " ($it)" } ?: "")
                )

                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(
                        name = it.name, calculated = it.calculated, limit = it.limit,
                        unit = it.unit, passed = it.passed, informational = it.informational,
                        direction = it.direction
                    )
                } + listOfNotNull(res.notAssessedReasonEn?.let {
                    // The unassessed item as a row of the same table, with the engine's sentence in the reason
                    // column: a check that did not run, no invented numbers (the table prints "---"), and never
                    // counted as a failure or a pass in the banner logic. The card lists the same row.
                    GenericSafetyCheck(
                        name = "Not assessed", calculated = Double.NaN, limit = Double.NaN,
                        unit = "", passed = false, notAssessed = true, reason = it
                    )
                })

                // One detailing pass per export: the same rows feed the sheet and the report's BBS page.
                val bbsEntries = flatSlabBbsEntries(res, input)
                // The drop the report may print: the design's own decision, not the entered fields. A drop the design
                // refused is drawn nowhere, which is what the page's own sheet already does.
                val pdfDrop = flatSlabPdfDrop(
                    dropSizeX = input.dropSizeX,
                    dropSizeY = input.dropSizeY,
                    enteredThicknessMm = input.dropThickness,
                    designThicknessMm = res.dropThickness,
                    dropTaken = res.dropTaken
                )
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing(bbsEntries)) ?: pendingDrawingBitmap ?: runCatching {
                    com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSlabDrawingByType(
                        slabType = com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.FLAT,
                        spanX = input.lx, spanY = input.ly, spansInMm = true, thickness = input.slabThickness,
                        mainDia = res.columnStripBotRebar.diameter.toDouble(),
                        mainSpacing = res.columnStripBotRebar.spacing.toDouble(),
                        distDia = res.middleStripBotRebar.diameter.toDouble(),
                        distSpacing = res.middleStripBotRebar.spacing.toDouble(),
                        cover = input.clearCover,
                        // The design's drop, or none. This line used to pass the entered sizes unconditionally, so a
                        // drop that failed 6-2-5-2-d was still drawn in the report.
                        dropPanelSize = pdfDrop.sizeMm,
                        dropPanelThickness = pdfDrop.thicknessMm,
                        columnSize = input.columnWidth
                    )
                }.getOrNull()

                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم البلاطة المسطحة",
                    titleEn = "Flat Slab Design Report",
                    subtitle = "${input.panelType.displayName} - ${input.designMethod.displayNameFor(lastCode)}",
                    designType = input.panelType.displayName,
                    inputs = inputsMap, results = resultsMap,
                    safetyChecks = safetyChecks, isSafe = res.isSafe,
                    // NOT ASSESSED (reason set, or deflection not computed) must read PRELIMINARY, never SAFE.
                    // Open unassessed items keep the banner PRELIMINARY, never plain SAFE. The example that used to
                    // be named here - the punching section d/2 beyond the studs, ECP 203-2025 4-2-2-3 item 3-b - is a
                    // check now, so it no longer sets a reason; what remains is the empirical method not applying,
                    // which sets notAssessedReason on the result itself.
                    // An open assessment reads PRELIMINARY, never SAFE: the result's own flags say so -
                    // notAssessedReason is set when a check could not be formed, and deflectionAssessed when
                    // the deflection was not computed. The codeNotes scan for "NOT ASSESSED" that used to be
                    // the third term was a phrase standing in for those two flags.
                    assessmentPending = res.notAssessedReason != null || !res.deflectionAssessed,
                    basis = EcpLoadBasis.EN_ROWS,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = bbsEntries,
                    // The stud-length note, in the report's own language: the schedule now carries stud steel, and a
                    // reader has to be able to check the length the weight was built on and see what it leaves out.
                    bbsNotes = listOfNotNull(
                        com.civileg.app.domain.calculations.utils.FlatSlabStuds.noteEn(res, input.slabThickness, input.clearCover)
                    ),
                    boqRows = boqRowsWithCost(res, input),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile
                pendingDrawingBitmap = null  // consume after use

                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    generated?.let { com.civileg.app.utils.ExportUtils.openPdf(context, it) }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    _error.value = "PDF export failed: ${e.message}"
                    _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message)
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    private fun boqRowsWithCost(res: com.civileg.app.domain.FlatSlabResult, input: FlatSlabInput): List<com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow> {
        val kg = if (lastCode == DesignCode.ECP)
            com.civileg.app.domain.calculations.utils.FlatSlabDetailing.scheduleSteelKg(res, input.lx, input.ly, input.clearCover, input.columnWidth, input.columnDepth, lapContext(input), slabThicknessMm = input.slabThickness) else null
        val rows = BoqEstimator.flatSlabRows(res, input.lx / 1000.0, input.ly / 1000.0, "FS1", kg)
        val cost = BoqEstimator.flatSlabCost(res.concreteVolumePerPanel, kg, unitPriceConcrete, unitPriceSteel)
        return if (cost == null) rows else rows + com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow(
            (rows.size + 1).toString(),
            "Cost from user-entered unit prices (concrete ${"%,.2f".format(java.util.Locale.US, unitPriceConcrete)} per m3, steel ${"%,.2f".format(java.util.Locale.US, unitPriceSteel)} per kg)",
            "cost", cost
        )
    }

    /** Surface an input problem found by the screen; no result is shown and nothing is calculated. */
    fun reportInputError(message: String) {
        _result.value = null
        _error.value = message
    }

    fun clearResult() {
        _result.value = null
        _error.value = null
    }

    // The rows this page wrote last. A recalculation replaces them; saving as new clears them so the next save
    // appends a second record. Without this the same panel's concrete and steel are counted twice in the BOQ, in
    // ProjectSummary and in the design count.
    private var savedProjectId: Long = 0L
    private var savedDesignId: Long = 0L

    private fun rowsFor(projectId: Long): Pair<Long, Long> {
        if (projectId != savedProjectId) { savedProjectId = projectId; savedDesignId = 0L }
        return savedDesignId to 0L
    }

    fun saveDesign(projectId: Long, name: String) {
        val res = _result.value ?: return
        viewModelScope.launch {
            try {
                val li = lastInput
                val kg = if (li != null && lastCode == DesignCode.ECP)
                    com.civileg.app.domain.calculations.utils.FlatSlabDetailing.scheduleSteelKg(res, li.lx, li.ly, li.clearCover, li.columnWidth, li.columnDepth, lapContext(li), slabThicknessMm = li.slabThickness) else null
                val cost = BoqEstimator.flatSlabCost(res.concreteVolumePerPanel, kg, unitPriceConcrete, unitPriceSteel)
                val (designId, _) = rowsFor(projectId)
                val rows = repository.saveFlatSlabDesign(projectId, name, res, lastCode.name, kg,
                    if (cost != null) unitPriceConcrete else null, if (cost != null) unitPriceSteel else null, cost ?: 0.0, id = designId)
                savedDesignId = rows.designId
            } catch (e: Exception) {
                _errorMessage.value = LocaleHelper.errorText("فشل الحفظ: ", "Save failed: ", e.message)
            }
        }
    }

    /** Save this panel as a new record instead of replacing the one this page wrote last. */
    fun saveDesignAsNew(projectId: Long, name: String) {
        savedDesignId = 0L
        saveDesign(projectId, name)
    }
}
