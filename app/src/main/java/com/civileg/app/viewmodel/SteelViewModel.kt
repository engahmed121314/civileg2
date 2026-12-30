package com.civileg.app.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.ecp.EcpWeldJoint
import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign
import com.civileg.app.domain.calculations.steel.SteelCodeEdition
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.DesignVerdict
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.utils.ExportUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Overall status label for a steel member result, shared by the PDF export.
 *
 * The wording is [DesignVerdict]'s, not this file's: a pass is PRELIMINARY and says what it rests on - here that the
 * steel code edition behind the checks is not verified - and a failure is the app's own verdict word, UNSAFE. The label
 * used to print a bare "CHECK PASSES (PRELIMINARY)", which told a reader the design was not finished and nothing about
 * what it had been checked against. A refusal keeps its own sentence, because that sentence IS the basis.
 */
internal fun steelMemberPdfStatus(res: SteelMemberResult): String = when {
    res.refusal != null -> "NOT DESIGNED: " + (res.warningsEn.firstOrNull() ?: "the code does not cover this member")
    else -> DesignVerdict.steel(assessed = true, isSafe = res.isSafe)
}

/**
 * Profiles whose name, type label or code reference contains every word of [query], ignoring case. The profile
 * name ("IPE 300") is sectionName; displayName is only the type label ("I/H Section"), the same for every I profile.
 */
internal fun steelSectionMatches(sections: List<SteelSectionType>, query: String): List<SteelSectionType> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return sections.filter { s ->
        val hay = "${s.sectionName} ${s.displayName} ${s.codeReference}"
        words.all { hay.contains(it, ignoreCase = true) }
    }
}

/**
 * The end plate the sheet draws: the thickness the connection design states, and 0.0 when it states none.
 *
 * The export used to hand the drawing [SteelViewModel]'s own default here, so a designed 20 mm plate printed at 12 and
 * a member with no connection design at all still got a 12 mm plate drawn on it. 0.0 draws no plate, which is what
 * "nothing was designed" looks like on a sheet; a default draws a plate the design never earned, in the same figure as
 * the capacities that were computed.
 */
internal fun steelEndPlateThickness(designed: Double?): Double = designed ?: 0.0

@HiltViewModel
class SteelViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine,
    private val settingsManager: com.civileg.app.utils.SettingsManager
) : ViewModel() {

    private val _result = MutableLiveData<SteelMemberResult?>()
    val result: LiveData<SteelMemberResult?> = _result

    private val _warehouseResult = MutableLiveData<SteelWarehouseAnalysisResult?>()
    val warehouseResult: LiveData<SteelWarehouseAnalysisResult?> = _warehouseResult

    private val _warehouseProResult = MutableLiveData<SteelWarehouseProResult?>()
    val warehouseProResult: LiveData<SteelWarehouseProResult?> = _warehouseProResult

    private var lastWarehouseInputs: SteelWarehouseInputs? = null
    val getLastWarehouseInputs: SteelWarehouseInputs?
        get() = lastWarehouseInputs

    // Store actual steel member inputs for PDF export
    private var lastMemberInputs: SteelMemberStoredInputs? = null

    private data class SteelMemberStoredInputs(
        val section: SteelSectionType,
        val memberType: SteelMemberType,
        val inputs: SteelInputs,
        val code: DesignCode,
        /**
         * The connection the design was run on, when one was stated. Null is a design that had no connection - either a
         * compressive member, which ignores it, or a tensile one, which was refused and never reached the sheet. The
         * sheet prints this only when it is not null and only for a tensile member, so a design saved before the field
         * existed prints exactly what it printed then: no new line, no claim.
         */
        val connection: SteelMemberConnection? = null
    )

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _isExporting = MutableLiveData(false)

    // ── The bolt layout, hoisted out of the Connections tab ──
    // The tension design forms the net area, the shear-lag factor and the J4.3 plane from three of these numbers, and
    // two places to enter a connection is how the two drift apart and how a member gets designed on numbers nobody
    // typed on that page. So there is one layout, it lives here, and both the Connections tab and the design page read
    // it. The starting values are the ones the Connections tab has always shown - moved, not invented: the user sees
    // them and edits them there, and the design page echoes what it used.
    private val _boltDiameterMm = MutableLiveData("20")
    val boltDiameterMm: LiveData<String> = _boltDiameterMm
    private val _boltCount = MutableLiveData("4")
    val boltCount: LiveData<String> = _boltCount
    private val _boltPattern = MutableLiveData(BoltPattern.DOUBLE_ROW)
    val boltPattern: LiveData<BoltPattern> = _boltPattern
    private val _boltGrade = MutableLiveData(BoltGrade.GRADE_8_8)
    val boltGrade: LiveData<BoltGrade> = _boltGrade

    fun setBoltDiameterMm(value: String) { _boltDiameterMm.value = value }
    fun setBoltCount(value: String) { _boltCount.value = value }
    fun setBoltPattern(value: BoltPattern) { _boltPattern.value = value }
    fun setBoltGrade(value: BoltGrade) { _boltGrade.value = value }

    /**
     * The bolted connection the design page hands the tension design, from the same numbers the Connections tab shows.
     * Null when those numbers do not describe a connection, and the member is then refused rather than designed on a
     * number nobody typed.
     */
    fun boltedConnection(): SteelMemberConnection? = steelBoltedConnection(
        diameterMm = _boltDiameterMm.value ?: "",
        count = _boltCount.value ?: "",
        pattern = _boltPattern.value,
        grade = _boltGrade.value ?: BoltGrade.GRADE_8_8
    )
    val isExporting: LiveData<Boolean> = _isExporting

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    var pendingDrawingBitmap: Bitmap? = null

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val _validationReport = MutableLiveData<CalculationValidator.ValidationReport?>()
    val validationReport: LiveData<CalculationValidator.ValidationReport?> = _validationReport

    val sectionLibrary: Map<String, List<SteelSectionType>> = calculatorEngine.getSteelSectionLibrary()

    // Configurable connection design defaults (mm). Override via constructor or
    // update from actual connection design results before PDF export.
    var defaultBoltGauge: Double = 90.0
    var defaultBoltPitch: Double = 75.0
    var defaultHasStiffener: Boolean = false

    private val _searchResults = MutableLiveData<List<SteelSectionType>>()
    val searchResults: LiveData<List<SteelSectionType>> = _searchResults

    fun searchSections(query: String) {
        if (query.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }
        val all = sectionLibrary.values.flatten()
        _searchResults.value = steelSectionMatches(all, query)
    }

    fun calculateSteelMember(
        section: SteelSectionType,
        memberType: SteelMemberType,
        inputs: SteelInputs,
        code: DesignCode,
        /**
         * The connection at the member end the tension design is asked for, or null when the page has not been told.
         *
         * Null is not a default connection and must not become one: a tensile member is then refused, because the net
         * area, the shear-lag factor and the block-shear plane are all formed from the connection, and a design on the
         * gross area alone would be a verdict on the limit that does not govern. A compressive member ignores it, and
         * the omitted argument can only ever produce a refusal - never a design.
         */
        connection: SteelMemberConnection? = null
    ) {

        // Store actual inputs for PDF export
        lastMemberInputs = SteelMemberStoredInputs(section, memberType, inputs, code, connection)

        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _errorMessage.value = null
            try {
                InputGuard.notNull("section", section)
                InputGuard.notNull("inputs", inputs)
                InputGuard.positive("inputs.unbracedLength", inputs.unbracedLength)
                InputGuard.positive("inputs.length", inputs.length)
                val res = withContext(Dispatchers.Default) { calculatorEngine.calculateSteelMember(section, memberType, inputs, code, connection) }
                
                // Validate Steel Member
                val report = CalculationValidator.validate(res)
                _validationReport.value = report
                
                _result.value = res
            } catch (e: Exception) {
                // The report describes the member result, so it goes when the result goes: a reader must never find a
                // finding about a design that is no longer on the screen.
                _validationReport.value = null
                _result.value = null
                _errorMessage.value = "Error in Steel calculation: ${e.localizedMessage}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun calculateWarehouse(inputs: SteelWarehouseInputs) {

        lastWarehouseInputs = inputs
        viewModelScope.launch {
            _isLoading.value = true
            pendingDrawingBitmap = null  // Reset stale bitmap from previous calculation
            _errorMessage.value = null
            try {
                InputGuard.notNull("inputs", inputs)
                InputGuard.positive("inputs.span", inputs.span)
                InputGuard.positive("inputs.length", inputs.length)
                InputGuard.positive("inputs.eaveHeight", inputs.eaveHeight)
                InputGuard.positive("inputs.ridgeHeight", inputs.ridgeHeight)
                InputGuard.positive("inputs.baySpacing", inputs.baySpacing)
                val res = withContext(Dispatchers.Default) { calculatorEngine.designSteelWarehouse(inputs) }
                _warehouseResult.value = res

                // Also trigger the Pro calculation for better drawings/report
                val proRes = withContext(Dispatchers.Default) { calculatorEngine.calculateSteelWarehousePro(inputs) }
                _warehouseProResult.value = proRes
            } catch (e: Exception) {
                _warehouseResult.value = null
                _errorMessage.value = "Error in Warehouse calculation: ${e.localizedMessage}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun exportWarehouseProToPdf(
        context: android.content.Context,
        clientName: String, projectName: String,
        onComplete: (java.io.File?) -> Unit
    ) {
        val res = _warehouseResult.value ?: return
        val inputs = lastWarehouseInputs ?: return
        // Consume the on-screen drawing captured by SteelDesignScreen just before this call,
        // so a later export can never show a stale view.
        val capturedDrawing = pendingDrawingBitmap
        pendingDrawingBitmap = null

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { _isExporting.value = true }
            try {
                val exporter = com.civileg.app.utils.exporters.SteelWarehouseProPdfExporter(context)
                val file = exporter.exportToDownload(inputs, res, clientName, projectName, capturedDrawing)

                // DXF companion with a compact result summary on the drawing sheet.
                try {
                    com.civileg.app.utils.DxfExporter.writeSibling(
                        file,
                        com.civileg.app.utils.ElementDxfDrawings.generic(
                            title = "STEEL WAREHOUSE ${inputs.span.toInt()}x${inputs.length.toInt()} m",
                            widthMm = 600.0,
                            heightMm = 400.0,
                            summaryLines = listOf(
                                "Span = ${inputs.span} m  Length = ${inputs.length} m",
                                "Eave height = ${inputs.eaveHeight} m  Bay spacing = ${inputs.baySpacing} m",
                                "Column: ${res.mainFrame.columnSection ?: "not designed (no section entered)"}",
                                "Rafter: ${res.mainFrame.rafterSection}  Purlin: ${res.secondaryMembers.purlinSection ?: "not designed"}",
                                "Steel weight = ${"%.1f".format(res.totalWeight)} t  (${"%.1f".format(res.weightPerM2)} kg/m2)"
                            )
                        )
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    com.civileg.app.utils.ExportUtils.openPdf(context, file)
                    onComplete(file)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _errorMessage.value = "Warehouse PDF export failed: ${e.message ?: "Unknown error"}"
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun saveSteelMemberDesign(projectId: Long, name: String, result: SteelMemberResult) {
        if (result.refusal != null) return // nothing was designed: no zero-valued design goes into the project
        viewModelScope.launch { repository.saveSteelMemberDesign(projectId, name, result) }
    }

    fun saveSteelWarehouseDesign(projectId: Long, name: String, result: SteelWarehouseAnalysisResult) {
        viewModelScope.launch { repository.saveSteelWarehouseDesign(projectId, name, result) }
    }

    /**
     * Why this member has no sheet, in one sentence, or null when it has one.
     *
     * The page disables the export with this sentence beside it and the export logs the same words. A member whose
     * shape the sheet cannot draw - a built-up section, which is a composite and not one rolled shape - is refused
     * here and named, rather than falling back to an I-section: a fallback is how a channel came to be exported as an
     * I, and a wrong drawing is worse than none.
     */
    fun dxfUnavailableReason(): String? {
        if (_result.value?.refusal != null) return "no sheet for a refused member: nothing was designed to draw"
        val stored = lastMemberInputs ?: return "no sheet before a design has run"
        return com.civileg.app.utils.steelSheetRefusal(stored.section)
    }

    /** Standalone DXF sheet for the current steel member design, drawn as the shape the member is. */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val res = _result.value ?: return null
        if (res.refusal != null) return null // a refused member has no sheet: it would print 0 kN capacities and "0% - CHECK FAILS"
        val stored = lastMemberInputs ?: return null
        val memberTypeLabel = stored.memberType.name
        return com.civileg.app.utils.ElementDxfDrawings.steelSheet(
            title = "${stored.section.sectionName} - $memberTypeLabel",
            section = stored.section,
            summaryLines = listOfNotNull(
                steelDemandLine(stored.inputs.axialLoad, res.axialCapacity),
                // What the capacity rests on, when a connection was stated: a welded capacity is the gross area with
                // U = 1.0, and a sheet that prints the number without that says nothing about the assumption.
                steelConnectionSummaryLine(stored.connection, stored.inputs.axialLoad),
                steelMomentLine(stored.inputs.moment, res.flexuralCapacity),
                steelShearLine(stored.inputs.shear, res.shearCapacity),
                "Utilization = ${(res.utilizationRatio * 100).toInt()}% - ${DesignVerdict.steel(assessed = true, isSafe = res.isSafe)}"
            ),
            // Warnings change how a reader uses the sheet; the code notes stay in the report.
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: android.content.Context, onComplete: (java.io.File?) -> Unit = {}) {
        // A refusal said out loud. The export used to hand the drawing builder whatever it had and let a null file be
        // the whole answer; the log now carries the reason the page prints.
        dxfUnavailableReason()?.let { reason ->
            android.util.Log.i("SteelViewModel", "DXF export refused: $reason")
            onComplete(null)
            return
        }
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "SteelMember",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: android.content.Context, onComplete: (java.io.File?) -> Unit) {
        val res = _result.value ?: return
        if (res.refusal != null) { onComplete(null); return } // no report for a member the code does not cover
        val stored = lastMemberInputs ?: return
        // Consume the on-screen drawing captured by SteelSectionTab just before this call,
        // so a later export can never show a stale view.
        val capturedDrawing = pendingDrawingBitmap
        pendingDrawingBitmap = null
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { _isExporting.value = true }
            try {
                // PDF + DXF via ExportManager.exportReportAndDxf (iText, EN-only per ADR-005/009).
                // The old NativePdfExporter (android.graphics.pdf + Canvas) was removed:
                // it can SIGSEGV inside Skia with no catchable exception.
                val fileName = "Steel_Report_${System.currentTimeMillis()}.pdf"
                val directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
                    ?: context.cacheDir
                directory.mkdirs()
                val file = java.io.File(directory, fileName)

                // Connection parameters must match the on-screen drawing: read the actual
                // bolt diameter/count and weld size from the connection design, deriving
                // gauge/pitch from the bolt diameter (AISC 360 J3.3), falling back to defaults.
                // The connection is drawn from the design alone: no caller may supply a bolt the design did not state.
                val connParams = com.civileg.app.utils.SteelConnectionDrawing.from(connectionDesign = res.connectionDesign)

                // Prefer the captured on-screen drawing (ProfessionalSteelDrawing) so the PDF
                // shows exactly what the user is looking at; fall back to the independent
                // renderer, which reads the actual section/connection properties.
                val drawingBitmap = capturedDrawing ?: try {
                    PdfDrawingGenerator.generateSteelDrawing(
                        sectionName = stored.section.sectionName,
                        sectionHeight = stored.section.depth,
                        flangeWidth = stored.section.width,
                        webThickness = stored.section.webThickness,
                        flangeThickness = stored.section.flangeThickness,
                        memberLength = stored.inputs.length,
                        isSafe = res.isSafe,
                        utilizationRatio = res.utilizationRatio * 100,
                        // New parameters matching on-screen ProfessionalSteelDrawing
                        sectionType = stored.section.displayName,
                        radius = stored.section.rootRadius,
                        area = stored.section.area,
                        ix = stored.section.ix,
                        sx = stored.section.sx,
                        zx = stored.section.zx,
                        weightPerMeter = stored.section.weight,
                        // Connection parameters — from actual connection design (matches on-screen drawing)
                        boltDia = connParams.boltDia,
                        boltCount = connParams.boltCount,
                        boltGauge = connParams.boltGauge,
                        boltPitch = connParams.boltPitch,
                        // From the connection design, not from this ViewModel: the plate is a designed number and the
                        // bolts beside it already come from the design alone.
                        endPlateThickness = steelEndPlateThickness(res.connectionDesign?.endPlateThickness),
                        hasStiffener = defaultHasStiffener,
                        weldSize = connParams.weldSize,
                        isColumn = stored.memberType == com.civileg.app.domain.entities.SteelMemberType.COLUMN
                    )
                } catch (e: Exception) { e.printStackTrace(); null }

                // Language fix (2026-08-04): ProfessionalEnglishPdfReporter uses Helvetica (English-only).
                // Always pass English keys — Arabic keys would appear garbled.
                // One edition string for every steel report, from the code the engine actually ran on.
                val codeName = SteelCodeEdition.of(stored.code)

                val inputsMap = mapOf(
                    "Section Type" to stored.section.displayName,
                    "Member Type" to when (stored.memberType) {
                        com.civileg.app.domain.entities.SteelMemberType.COLUMN -> "Column"
                        com.civileg.app.domain.entities.SteelMemberType.BEAM -> "Beam"
                        com.civileg.app.domain.entities.SteelMemberType.BRACING -> "Bracing"
                        com.civileg.app.domain.entities.SteelMemberType.TRUSS_MEMBER -> "Truss"
                        com.civileg.app.domain.entities.SteelMemberType.GIRDERS -> "Girder"
                    },
                    "Design Code" to codeName,
                    "Length" to "${stored.inputs.length / 1000.0} m",
                    "Axial Load" to "${stored.inputs.axialLoad} kN",
                    "Moment" to "${stored.inputs.moment} kN.m",
                    "Shear Force" to "${stored.inputs.shear} kN"
                )
                val resultsMap = buildMap {
                    put("Axial Capacity", "${sheetNumber2(res.axialCapacity)} kN")
                    put("Moment Capacity", "${sheetNumber2(res.flexuralCapacity)} kN.m")
                    put("Shear Capacity", "${sheetNumber2(res.shearCapacity)} kN")
                    put("Utilization", "${(res.utilizationRatio * 100).toInt()}%")
                    put("Status", steelMemberPdfStatus(res))
                    // The end connection the engine designed, with its own numbers, so a connection that fails does not
                    // reach the report as a drawing with no verdict beside it.
                    res.connectionDesign?.let { conn ->
                        put(
                            "Connection Design",
                            com.civileg.app.utils.ConnectionReportNotes.verdict(
                                conn.capacity,
                                conn.appliedForce,
                                conn.isSafe,
                                "SAFE",
                                "CHECK FAILS",
                                safeWithGapText = "SAFE ON THE CHECKS THAT RAN",
                                gapText = com.civileg.app.utils.ConnectionReportNotes.englishGap(conn.uncheckedChecksEn)
                            )
                        )
                    }
                }
                val memberTypeLabel = when (stored.memberType) {
                    com.civileg.app.domain.entities.SteelMemberType.COLUMN -> "Column"
                    com.civileg.app.domain.entities.SteelMemberType.BEAM -> "Beam"
                    com.civileg.app.domain.entities.SteelMemberType.BRACING -> "Bracing"
                    com.civileg.app.domain.entities.SteelMemberType.TRUSS_MEMBER -> "Truss"
                    com.civileg.app.domain.entities.SteelMemberType.GIRDERS -> "Girder"
                }
                val safetyChecks = mutableListOf<GenericSafetyCheck>()
                if (stored.inputs.axialLoad > 0) {
                    safetyChecks.add(
                        GenericSafetyCheck(
                            name = "Axial Capacity",
                            calculated = stored.inputs.axialLoad,
                            limit = res.axialCapacity,
                            unit = "kN",
                            passed = stored.inputs.axialLoad <= res.axialCapacity
                        )
                    )
                }
                if (stored.inputs.moment > 0) {
                    safetyChecks.add(
                        GenericSafetyCheck(
                            name = "Flexural Capacity",
                            calculated = stored.inputs.moment,
                            limit = res.flexuralCapacity,
                            unit = "kN.m",
                            passed = stored.inputs.moment <= res.flexuralCapacity
                        )
                    )
                }
                if (stored.inputs.shear > 0) {
                    safetyChecks.add(com.civileg.app.domain.entities.GenericSafetyCheck(
                        name = "Shear Capacity",
                        calculated = stored.inputs.shear,
                        limit = res.shearCapacity,
                        unit = "kN",
                        passed = stored.inputs.shear <= res.shearCapacity
                    ))
                }
                res.bucklingCheck?.let { buckling ->
                    safetyChecks.add(com.civileg.app.domain.entities.GenericSafetyCheck(
                        name = "Buckling Check",
                        calculated = buckling.slendernessRatio,
                        limit = 200.0,
                        unit = "-",
                        passed = buckling.isSafe
                    ))
                }
                val memberDeflection = res.deflectionCheck
                if (memberDeflection != null) {
                    safetyChecks.add(com.civileg.app.domain.entities.GenericSafetyCheck(
                        name = "Deflection Check",
                        calculated = memberDeflection.calculatedDeflection,
                        limit = memberDeflection.allowableDeflection,
                        unit = "mm",
                        passed = memberDeflection.isSafe
                    ))
                } else if (res.refusal == null) {
                    // A check that did not run is a row of its own, with its reason: a report that simply leaves
                    // the row out lets a reader take serviceability as covered.
                    safetyChecks.add(com.civileg.app.domain.entities.GenericSafetyCheck(
                        name = "Deflection Check",
                        calculated = 0.0,
                        limit = 0.0,
                        unit = "mm",
                        passed = false,
                        notAssessed = true,
                        reason = com.civileg.app.domain.entities.SteelDeflectionNotes.NOT_RUN_EN
                    ))
                }

                // A connection check the engine could not run is a row of its own: not a pass, not a failure, and the
                // banner above the table names it, so the report cannot carry a capacity with a verdict that reads
                // as a pass while a check behind it never ran.
                res.connectionDesign?.uncheckedChecksEn.orEmpty().forEach { gap ->
                    safetyChecks.add(com.civileg.app.domain.entities.GenericSafetyCheck(
                        name = gap.substringBefore(':').trim(),
                        calculated = 0.0,
                        limit = 0.0,
                        unit = "-",
                        passed = false,
                        notAssessed = true,
                        reason = gap
                    ))
                }

                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قطاع معدني - ${stored.section.displayName}",
                    // The validator's findings, in English, in the section the screen's card mirrors:
                    // contradictions first, then the warnings, each with the basis the card prints.
                    designWarnings = ValidationNotes.of(_validationReport.value).english(),
                    // The connection's own notes, in the report's language: the PDF prints English, so it asks for the
                    // English page of the same rule the card uses. A connection whose notes carry no twin prints none
                    // here, exactly as the English screen shows none.
                    connectionNotes = com.civileg.app.utils.ConnectionReportNotes.forPage(
                        warnings = res.connectionDesign?.warnings.orEmpty() +
                            res.connectionDesign?.uncheckedChecks.orEmpty(),
                        warningsEn = res.connectionDesign?.warningsEn.orEmpty() +
                            res.connectionDesign?.uncheckedChecksEn.orEmpty(),
                        isArabic = false
                    ),
                    titleEn = "Steel Member Design Report — ${stored.section.displayName}",
                    subtitle = "Code: $codeName  •  $memberTypeLabel",
                    designType = "Steel — ${stored.section.displayName}",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    drawingBitmap = drawingBitmap,
                    // The page draws a sheet, and the report was handed a screen capture in its place: the same buildDxfDrawing()
                    // the DXF control exports is what belongs on the paper. Passing it here is the whole change - the sheet was
                    // already produced one button away and the report never asked for it.
                    drawing = buildDxfDrawing(),
                    outputPath = file.absolutePath,
                    // The methodology section is this run's own notes, in the order the engine wrote them: the
                    // steps it actually executed, with this member's substituted numbers. No canned list, and a
                    // run that produced no notes prints no section.
                    defaultCalculationSteps = false,
                    calculationNotes = res.codeNotes,
                    // The member's own result carries no incompleteness state; its end connection can, and when a
                    // check did not run the banner says so and names the row instead of printing a clean pass.
                    assessmentPending = res.connectionDesign?.uncheckedChecksEn?.isNotEmpty() == true,
                ).pdfFile

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (generated != null) {
                        com.civileg.app.utils.ExportUtils.openPdf(context, generated)
                    }
                    onComplete(generated)
                    _isExporting.value = false
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    _errorMessage.value = "Steel PDF export failed: ${e.message ?: "Unknown error"}"
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun resetResult() {
        _result.value = null
        _validationReport.value = null   // the report describes the member result; it goes with it
        _warehouseResult.value = null
        _errorMessage.value = null
    }

    fun calculateWeldCapacity(
        size: Double,
        length: Double,
        electrode: ElectrodeType,
        code: DesignCode,
        baseMetalFuMpa: Double? = null,
        joint: EcpWeldJoint = EcpWeldJoint.LAP
    ): Double {
        return calculatorEngine.calculateWeldCapacity(size, length, electrode, code, baseMetalFuMpa, joint)
    }

    fun calculateBoltCapacity(diameter: Double, grade: BoltGrade, count: Int, code: DesignCode): Double {
        return calculatorEngine.calculateBoltCapacity(diameter, grade, count, code)
    }

    /**
     * [utilizationRatio] and [designIsSafe] come from a full design run that had a real applied force.
     * When they are null the export is a capacity-only report: no demand was supplied, so nothing
     * is assessed and the report must not say SAFE.
     */
    fun exportWeldToPdf(context: Context, size: Double, length: Double, electrode: ElectrodeType, code: DesignCode, capacity: Double?, utilizationRatio: Double? = null, designIsSafe: Boolean? = null, withheldReason: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "Weld_Report_${System.currentTimeMillis()}.pdf"
                val file = File(context.cacheDir, fileName)
                
                val inputsMap = mapOf(
                    "Weld Size" to "${size} mm",
                    "Weld Length" to "${length} mm",
                    "Electrode" to electrode.displayName,
                    // The basis, not the selection: this report prints the ECP weld rules when ECP was selected and the
                    // AISC J2 form otherwise, so the sheet names the reference the numbers follow.
                    "Design Basis" to SteelCodeEdition.weldedBasisOf(code)
                )
                // A refused weld has no capacity to report: the refusal carries the size that is required instead.
                val resultsMap = buildMap<String, String> {
                    capacity?.let { put("Total Capacity", "${sheetNumber(it)} kN") }
                    put("Status", withheldReason ?: ConnectionExportStatus.statusText(utilizationRatio, designIsSafe))
                }
                val safetyChecks = capacity
                    ?.let { ConnectionExportStatus.checks("Weld Capacity", it, utilizationRatio, designIsSafe) }
                    ?: emptyList()

                val exported = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم وصلة ملحومة",
                    titleEn = "Welded Connection Design Report",
                    subtitle = "Basis: ${SteelCodeEdition.weldedBasisOf(code)}  •  Electrode: ${electrode.displayName}",
                    designType = "Welded Connection",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = withheldReason == null && ConnectionExportStatus.isSafe(utilizationRatio, designIsSafe),
                    assessmentPending = withheldReason == null && !ConnectionExportStatus.isAssessed(utilizationRatio, designIsSafe),
                    drawingBitmap = null,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the steel member and connection results carry no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                withContext(Dispatchers.Main) {
                    exported?.let { ExportUtils.openPdf(context, it) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun exportBoltToPdf(context: Context, dia: Double, grade: BoltGrade, count: Int, code: DesignCode, capacity: Double, utilizationRatio: Double? = null, designIsSafe: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "Bolt_Report_${System.currentTimeMillis()}.pdf"
                val file = File(context.cacheDir, fileName)
                
                // The basis, not the selection: this report's numbers are the AISC J3 form whichever code was selected,
                // so the sheet names the reference they follow and the code that is missing from it.
                val basis = SteelCodeEdition.boltedBasisOf(code)
                val inputsMap = mapOf(
                    "Bolt Diameter" to "${dia} mm",
                    "Bolt Grade" to grade.displayName,
                    "Number of Bolts" to "$count",
                    "Design Basis" to basis
                )
                val resultsMap = mapOf(
                    "Total Capacity" to "${sheetNumber(capacity)} kN",
                    "Status" to ConnectionExportStatus.statusText(utilizationRatio, designIsSafe)
                )
                val safetyChecks = ConnectionExportStatus.checks("Bolt Capacity", capacity, utilizationRatio, designIsSafe)

                val exported = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم وصلة مسمارية",
                    titleEn = "Bolted Connection Design Report",
                    subtitle = "Basis: $basis  •  Grade: ${grade.displayName}",
                    designType = "Bolted Connection",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = ConnectionExportStatus.isSafe(utilizationRatio, designIsSafe),
                    assessmentPending = !ConnectionExportStatus.isAssessed(utilizationRatio, designIsSafe),
                    drawingBitmap = null,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the steel member and connection results carry no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                withContext(Dispatchers.Main) {
                    exported?.let { ExportUtils.openPdf(context, it) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun exportBasePlateToPdf(
        context: Context,
        result: SteelBasePlateDesign.BasePlateResult,
        colSection: String,
        bf: Double,
        dc: Double,
        onComplete: (File?) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "BasePlate_Report_${System.currentTimeMillis()}.pdf"
                val file = File(context.cacheDir, fileName)
                
                val drawing = PdfDrawingGenerator.generateBasePlateDrawing(
                    plateWidth = result.plateWidth,
                    plateLength = result.plateLength,
                    plateThickness = result.plateThickness,
                    colBf = bf,
                    colDepth = dc,
                    boltDiameter = result.anchorBolts.boltDiameter,
                    boltCount = result.anchorBolts.numberOfBolts,
                    isSafe = result.isSafe,
                    // The basis the anchor capacities are computed on, carried on the anchor result by the engine.
                    notes = result.anchorBolts.notes
                )
                
                val inputsMap = mapOf(
                    "Column Section" to colSection,
                    "Plate Width" to "${result.plateWidth} mm",
                    "Plate Length" to "${result.plateLength} mm",
                    "Plate Thickness" to "${result.plateThickness} mm",
                    // The basis the ECP 8.10.6 factor followed, printed with the inputs so the paper says which
                    // anchor the capacities beside it were computed for.
                    "Anchor Fabrication" to result.anchorBolts.anchorFabrication.displayNameEn
                )
                val resultsMap = mapOf(
                    "Plate Width" to "${sheetNumber(result.plateWidth)} mm",
                    "Plate Length" to "${sheetNumber(result.plateLength)} mm",
                    "Plate Thickness" to "${sheetNumber(result.plateThickness)} mm",
                    "Bearing phi" to sheetNumber2(result.bearingPhi),
                    "A2/A1" to sheetNumber2(result.a2OverA1),
                    "Anchor Bolt Dia" to "${result.anchorBolts.boltDiameter} mm",
                    "Anchor Hole Dia" to "Ø${result.anchorBolts.holeDiameter} mm",
                    "Number of Bolts" to "${result.anchorBolts.numberOfBolts}",
                    "Status" to DesignVerdict.steel(assessed = true, isSafe = result.isSafe)
                )
                val safetyChecks = listOf(
                    GenericSafetyCheck("Base plate bearing pressure", result.maxBearingPressure, result.concreteCapacity, "MPa", result.maxBearingPressure <= result.concreteCapacity)
                )
                val exported = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة معدنية",
                    titleEn = "Steel Base Plate Design Report",
                    subtitle = "Column: $colSection",
                    designType = "Base Plate",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = result.isSafe,
                    drawingBitmap = drawing,
                    outputPath = file.absolutePath,
                    // No methodology section rather than a canned one: the steel member and connection results carry no calculation steps.
                    defaultCalculationSteps = false,
                ).pdfFile

                withContext(Dispatchers.Main) {
                    exported?.let { ExportUtils.openPdf(context, it) }
                    onComplete(exported)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) { onComplete(null) }
            }
        }
    }
}
/**
 * The one line the sheet prints for the connection a tension design rested on, or null when there is nothing to say.
 *
 * Null in three cases, all of them deliberate: no connection was stated (an older design, or one that never ran the
 * tension path), the member is not in tension (compression ignores the connection, and a line about it would claim it
 * did something), or the design was refused (no sheet is produced at all). The sheet is EN-only, so these are literals.
 */
fun steelConnectionSummaryLine(connection: SteelMemberConnection?, axialLoadKn: Double): String? {
    if (connection == null || axialLoadKn >= 0.0) return null
    return when (val type = connection.type) {
        is ConnectionType.Welded ->
            "Connection: welded - Ae = Ag with U = 1.0 (AISC D3.1, transverse weld); weld length and direction not read"
        is ConnectionType.Pressed ->
            "Connection: pressed fitting - Ae = Ag with U = 1.0; no bolt holes, so J4.3 does not apply"
        is ConnectionType.Bolted ->
            "Connection: bolted - d ${type.boltDiameter} mm, ${type.numberOfBolts} bolts, ${type.boltPattern.displayName}"
        is ConnectionType.Hybrid ->
            "Connection: hybrid - the bolted portion governs: d ${type.bolted.boltDiameter} mm, ${type.bolted.numberOfBolts} bolts, ${type.bolted.boltPattern.displayName}"
    }
}

/**
 * The demand as the sheet states it: the magnitude, with the sense named when the force is tensile.
 *
 * The engine is fed a negative axial force for tension and takes its magnitude, but that is how the engine is fed, not
 * how a member is described. The sheet used to print the signed number - "Pu = -500.0 kN / 1120.6 kN" - which asks the
 * reader to decode a sign, and it now prints the magnitude and says which sense it is. A compressive member prints
 * exactly what it printed before. Locale.US because the sheet is EN-only: an Arabic device must not put Arabic-Indic
 * digits on an English sheet.
 */
fun steelDemandLine(axialLoadKn: Double, capacityKn: Double): String {
    val magnitude = if (axialLoadKn < 0.0) -axialLoadKn else axialLoadKn
    val sense = if (axialLoadKn < 0.0) " in tension" else ""
    return "Pu = ${sheetNumber(magnitude)} kN$sense / ${sheetNumber(capacityKn)} kN"
}

/**
 * Every number the sheet prints goes through here.
 *
 * The sheet is EN-only (ADR-005/009), so its digits are ASCII whatever the device locale is. Default-locale formatting
 * does not guarantee that: on an Arabic-locale device String.format("%.1f", 1120.6) can produce Arabic-Indic digits, and
 * this is a sheet an engineer hands over, not a screen. Locale.US is the sheet's own convention, not an American one.
 */
fun sheetNumber(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)

/** Two decimals, on the same digits: the capacity lines and the base-plate geometry print to 2 dp. */
fun sheetNumber2(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

/** The moment line, on the sheet's digits. */
fun steelMomentLine(momentKnM: Double, capacityKnM: Double): String =
    "Mu = ${sheetNumber(momentKnM)} kN.m / ${sheetNumber(capacityKnM)} kN.m"

/** The shear line, on the sheet's digits. */
fun steelShearLine(shearKn: Double, capacityKn: Double): String =
    "Vu = ${sheetNumber(shearKn)} kN / ${sheetNumber(capacityKn)} kN"

/**
 * The bolted connection for the numbers the Connections tab holds, or null when they do not describe one.
 *
 * The tension design reads exactly three of them - the diameter, the count and the pattern - and forms the net area,
 * the shear-lag factor and the J4.3 plane from them, so a blank, a zero or a non-number is not a connection: null is
 * returned and the member is refused rather than designed on a number nobody typed. The grade is carried because the
 * connection object has one; the tension path does not read it. The bolt connection type is BEARING for the same
 * reason - it reaches no number in D2/D3/J4.3 - and nothing prints it.
 */
fun steelBoltedConnection(
    diameterMm: String,
    count: String,
    pattern: BoltPattern?,
    grade: BoltGrade
): SteelMemberConnection? {
    val d = diameterMm.trim().replace(',', '.').toDoubleOrNull() ?: return null
    val n = count.trim().toIntOrNull() ?: return null
    if (d <= 0.0 || n <= 0 || pattern == null) return null
    return SteelMemberConnection(
        ConnectionType.Bolted(
            boltDiameter = d,
            boltGrade = grade,
            numberOfBolts = n,
            boltPattern = pattern,
            connectionType = BoltConnectionType.BEARING
        )
    )
}
