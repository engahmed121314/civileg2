package com.civileg.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.civileg.app.R
import com.civileg.app.domain.entities.CalculationStep as DomainCalculationStep
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ExportUtils
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.civileg.app.domain.calculations.utils.BbsEntry

/**
 * Unified Export Manager — Single entry point for all exports (PDF, DXF, IFC, CSV).
 *
 * ADR-004: DXF canonical line = detailing/V7 (DxfWriter AC1027 + DrawingValidator + CalculatorCadExporterV7)
 * ADR-005: Reports English-only unified path (PdfDrawingGenerator bitmaps attached)
 * ADR-009: Arabic FORBIDDEN in PDF/DXF exports; translation at export time only
 *
 * Supported formats:
 * - PDF: ProfessionalEnglishPdfReporter (iText) — EN-only
 * - DXF: DxfWriter AC1027 R2007+ — layers, blocks, BBS
 * - IFC: IfcWriter (IFC4) — BIM export for Revit/Navisworks/Tekla
 * - CSV: ExcelExporter (RFC-4180)
 *
 * Every PDF path goes through iText. The Android-native
 * android.graphics.pdf.PdfDocument + Canvas pipeline was removed because it can
 * fail with an uncatchable Skia SIGSEGV; nothing in the app may reintroduce it.
 *
 * Usage: every report goes through exportReportAndDxf, which requires the caller to state its
 * verdict and the checks the report prints.
 */
class ExportManager(private val context: Context) {

    companion object {
        private const val TAG = "ExportManager"
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API: DXF Export
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Export a structural drawing to DXF using DxfWriter (AC1027/R2007+).
     * The drawing parameter must implement DxfDrawable.
     *
     * @param drawing The drawing data (must implement DxfDrawable)
     * @param outputPath Output file path
     * @param onComplete Callback with File? (null if failed)
     */
    fun exportDxf(
        drawing: DxfDrawable,
        outputPath: String,
        onComplete: (File?) -> Unit
    ) {
        val exporter = DxfExporter.forExport(context)
        exporter.exportDxf(drawing, outputPath)?.let { file ->
            ExportUtils.openFile(context, file, "application/dxf")
            onComplete(file)
        } ?: onComplete(null)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API: Combined PDF + DXF export & packaging
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Export a design result to BOTH PDF and DXF in one call.
     *
     * PDF is generated with ProfessionalEnglishPdfReporter (iText, EN-only, ADR-005/009).
     * DXF is generated with DxfExporter (AC1027/R2007+, ADR-004) when a
     * [DxfDrawable] is supplied; otherwise only the PDF is produced.
     *
     * Files are written into [outputDir] as `<baseName>.pdf` and `<baseName>.dxf`.
     *
     * @return [ExportBundle] holding whichever artifacts were produced (never throws).
     */
    fun exportBoth(
        title: String,
        subtitle: String = "",
        designType: String = "",
        inputs: Map<String, String> = emptyMap(),
        results: Map<String, String> = emptyMap(),
        safetyChecks: List<ProfessionalEnglishPdfReporter.SafetyCheck> = emptyList(),
        isSafe: Boolean = true,
        drawingBitmap: Bitmap? = null,
        drawing: DxfDrawable? = null,
        outputDir: File,
        baseName: String,
        openPdfOnComplete: Boolean = false
    ): ExportBundle {
        outputDir.mkdirs()

        // The reporter catches its own throwable and reports the reason through this hook. Without it the bundle could
        // only say "the report was not written", which is the absence restated rather than a reason.
        var reportFailure: String? = null
        val pdfFile = ProfessionalEnglishPdfReporter.generateReport(
            reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
            title = title,
            subtitle = subtitle,
            designCode = "",
            inputs = inputs,
            results = results,
            safetyChecks = safetyChecks,
            isSafe = isSafe,
            drawingBitmap = drawingBitmap,
            outputPath = File(outputDir, "$baseName.pdf").absolutePath,
            onFailure = { reason -> reportFailure = reason }
        )

        val dxfFile = drawing?.let {
            DxfExporter.forExport(context).exportDxf(it, File(outputDir, "$baseName.dxf").absolutePath)
        }

        // The same rule as exportReportAndDxf: a report that failed leaves no file, and the reason travels with the
        // bundle instead of being inferred from an absence.
        val failure = if (pdfFile == null) {
            val path = File(outputDir, "$baseName.pdf")
            runCatching { path.delete() }
            Log.e(TAG, "PDF export failed for ${path.name}: ${reportFailure ?: "no reason given"}; no file kept")
            reportFailure ?: "the report was not written"
        } else null
        if (failure != null) notifyExportFailed(failure)

        if (openPdfOnComplete && pdfFile != null) {
            ExportUtils.openFile(context, pdfFile, "application/pdf")
        }
        return ExportBundle(pdfFile = pdfFile, dxfFile = dxfFile, failure = failure)
    }

    /**
     * Export a design report to BOTH PDF and DXF in one call, using the
     * professional English reporter for the PDF (the path all element screens use).
     *
     * This is the single migration target for ViewModels that previously called
     * `ProfessionalEnglishPdfReporter.generateReportLegacy(...)` and then wrote a
     * DXF companion by hand (P2-11).
     *
     * The PDF is EN-only (ADR-005/009); the DXF is AC1027/EN-only (ADR-004/009).
     * A DXF failure never fails the PDF — [ExportBundle.dxfFile] is simply null.
     * When a DXF is produced the user is notified with a toast, so the companion
     * drawing is never written silently (P2-11 surfacing).
     *
     * @param drawing optional [DxfDrawable] companion; null ⇒ PDF only.
     * @param openPdfOnComplete opens the PDF when it was produced successfully.
     * @return [ExportBundle]; never throws.
     */
    fun exportReportAndDxf(
        titleAr: String,
        titleEn: String,
        subtitle: String = "",
        designType: String = "",
        inputs: Map<String, String> = emptyMap(),
        results: Map<String, String> = emptyMap(),
        safetyChecks: List<GenericSafetyCheck> = emptyList(),
        /** Required on purpose. A default here is a verdict: with [safetyChecks] empty it used to mean the report
         *  printed "STATUS: SAFE" over nothing. Every caller now states what it asserts, and the reporter prints no
         *  safety section at all when the check list is empty. */
        isSafe: Boolean,
        drawingBitmap: Bitmap? = null,
        drawing: DxfDrawable? = null,
        calculationSteps: List<DomainCalculationStep> = emptyList(),
        /** Steps the engine wrote as text lines (no formula/value split). Printed as text under the
         *  methodology heading. Distinct from [calculationSteps] so a text line cannot be handed to the
         *  step shape and silently mangled. */
        calculationNotes: List<String> = emptyList(),
        bbsEntries: List<BbsEntry> = emptyList(),
        /** Disclosure notes printed under the PDF's Bar Bending Schedule. EN only (the PDF is EN-only, ADR-005/009).
         *  Pass the same note list the screen shows (for example BbsGenerator.slabBbsWithheld) so the PDF never differs from the screen. */
        bbsNotes: List<String> = emptyList(),
        /** Input-consistency warnings the screen shows (for example a dead load below the slab's own weight).
         *  Printed with the report's own numbers so the PDF never differs from the screen. */
        inputWarnings: List<String> = emptyList(),
        /** The engine's own design notes (what the procedure adjusted and why), printed under the results. */
        designNotes: List<String> = emptyList(),
        /** The validator's findings on this result, in English, contradictions first - the same list the page's
         *  card draws. Printed in its own section so the PDF never differs from the screen. */
        designWarnings: List<String> = emptyList(),
        /** The end connection's own notes, the same list the member card prints under the connection verdict.
         *  English only, like the rest of the report; the caller applies the page rule so paper and screen agree. */
        connectionNotes: List<String> = emptyList(),
        /** What the design assumes, printed as a basis block above the safety verdict. */
        basis: List<String> = emptyList(),
        boqRows: List<ProfessionalEnglishPdfReporter.BoqRow> = emptyList(),
        outputPath: String,
        openPdfOnComplete: Boolean = false,
        incompleteReview: Boolean = false,
        includeDiagnosticDrawing: Boolean = false,
        assessmentPending: Boolean = false,
        /** The fixed per-report-type derivation, OFF unless a caller asks for it: a report whose engine wrote no
         *  steps prints no methodology section rather than a canned list that belongs to no run. */
        defaultCalculationSteps: Boolean = false
    ): ExportBundle {
        var reportFailure: String? = null
        val pdfFile = try {
            ProfessionalEnglishPdfReporter.generateReportLegacy(
                titleAr = titleAr,
                titleEn = titleEn,
                subtitle = subtitle,
                designType = designType,
                inputs = inputs,
                results = results,
                safetyChecks = safetyChecks,
                isSafe = isSafe,
                drawingBitmap = drawingBitmap,
                outputPath = outputPath,
                boqRows = boqRows,
                bbsNotes = bbsNotes,
                inputWarnings = inputWarnings,
                designNotes = designNotes,
                designWarnings = designWarnings,
                connectionNotes = connectionNotes,
                basis = basis,
                incompleteReview = incompleteReview,
                includeDiagnosticDrawing=includeDiagnosticDrawing,
                assessmentPending = assessmentPending,
                defaultCalculationSteps = defaultCalculationSteps,
                calculationNotes = calculationNotes,
                bbsRows = bbsEntries.map { entry ->
                    ProfessionalEnglishPdfReporter.BbsRow(
                        memberMark = entry.memberMark,
                        barMark = entry.barMark,
                        diameter = entry.diameter,
                        shapeCode = entry.shapeCode,
                        count = entry.count,
                        totalLengthMm = entry.totalLengthPerBar,
                        weightKg = entry.totalWeightKg
                    )
                },
                // The engine's own steps pass through untouched: the report prints them, and a copy that only
                // renames fields is how the substitution and the unit were lost before.
                calculationSteps = calculationSteps,
                // The reporter catches its own throwable, so this hook is the only path the reason has out of it.
                onFailure = { reason -> reportFailure = reason },
            )
        } catch (e: Exception) {
            // The reporter deletes its own partial document; this is the same rule one level up, because a report that
            // failed has to be absent rather than truncated, and a page that finds a file believes it has a report.
            runCatching { File(outputPath).delete() }
            Log.e(TAG, "PDF export failed: ${e.message}", e)
            reportFailure = com.civileg.app.utils.exporters.PdfReportFailure.reason(e)
            null
        }

        val dxfFile = if (pdfFile != null && drawing != null) {
            DxfExporter.writeSibling(pdfFile, drawing, bbsEntries)
        } else null

        // A report path handed no drawing writes the PDF, no DXF, and said nothing: beam shipped that way, its own
        // DXF button working while its report returned a bundle with a null dxfFile, and the loss was found only by
        // looking for a file that was never written. Which of the two reasons applies is a fact about the call site,
        // so it is logged rather than left to be inferred.
        if (dxfFile == null && pdfFile != null) {
            Log.w(TAG, "DXF not written beside ${pdfFile.name}: " + if (drawing == null) {
                "this call site supplied no drawing (the drawing argument defaults to null)"
            } else {
                "the drawing was supplied but DxfExporter returned no file"
            })
        }

        if (openPdfOnComplete && pdfFile != null) {
            ExportUtils.openPdf(context, pdfFile)
        }
        if (dxfFile != null) notifyDxfSaved(dxfFile)
        if (reportFailure != null) notifyExportFailed(reportFailure)

        return ExportBundle(pdfFile = pdfFile, dxfFile = dxfFile, failure = reportFailure)
    }

    /**
     * An export that produced no document says so, and says why, on the page that asked for it.
     *
     * `ExportBundle.failure` has carried the reason since it was added, and every call site drops it: the page takes
     * `bundle.pdfFile`, finds it null and does nothing, so a report that failed is indistinguishable from a tap that
     * never registered, and the only evidence is a logcat line nobody reads on a phone. That is the same defect
     * wherever it sits, so it is closed here rather than in twenty view models: the reason is shown from the one place
     * every export passes through, with the same main-thread toast this class already uses for a DXF it saved.
     *
     * The sentence is the reason the reporter gave - the throwable's class and message, via [PdfReportFailure.reason]
     * - not a generic "export failed": a page that says only that leaves the reader with nothing to act on and the
     * next reader with nothing to search for.
     *
     * A page that grows an inline card reads the same [ExportBundle.failure] and prints it there; this is what every
     * page gets until then.
     */
    private fun notifyExportFailed(reason: String) {
        val message = try {
            context.getString(R.string.export_pdf_failed, reason)
        } catch (e: Exception) {
            "Report not generated: $reason"
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(context.applicationContext, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun notifyDxfSaved(dxfFile: File) {
        val message = try {
            context.getString(R.string.export_dxf_created, dxfFile.name)
        } catch (e: Exception) {
            "DXF drawing saved: ${dxfFile.name}"
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(context.applicationContext, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Package the artifacts of an [ExportBundle] into a single ZIP archive.
     *
     * @return the ZIP [File] if at least one artifact existed, else null.
     */
    fun exportPackage(bundle: ExportBundle, outputZip: File): File? =
        exportPackage(listOfNotNull(bundle.pdfFile, bundle.dxfFile), outputZip)

    /**
     * Package an arbitrary list of files into a single ZIP archive.
     * Non-existent files are skipped.
     *
     * @return the ZIP [File] if at least one file existed, else null.
     */
    fun exportPackage(files: List<File>, outputZip: File): File? {
        val present = files.filter { it.isFile }
        if (present.isEmpty()) return null
        outputZip.parentFile?.mkdirs()
        return try {
            ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
                present.forEach { f ->
                    zos.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            Log.i(TAG, "Export package created: ${outputZip.absolutePath} (${outputZip.length()} bytes)")
            outputZip
        } catch (e: Exception) {
            // A half-written ZIP is worse than none: it opens, lists some entries, and fails on the one the reader
            // wanted.
            runCatching { outputZip.delete() }
            Log.e(TAG, "Export packaging failed: ${e.message}", e)
            null
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API: IFC Export (BIM)
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Export a structural model to IFC 4×3 format for BIM workflows.
     * Creates IfcProject, IfcSite, IfcBuilding, IfcBuildingStorey,
     * IfcBeam, IfcColumn, IfcSlab, IfcFooting, IfcReinforcingBar entities.
     *
     * @param projectName Project name
     * @param elements List of structural elements (beams, columns, slabs, etc.)
     * @param outputPath Output file path (e.g., "/storage/.../model.ifc")
     * @param onComplete Callback with File? (null if failed)
     */
    fun exportIfc(
        projectName: String,
        elements: List<IfcElement>,
        outputPath: String,
        onComplete: (File?) -> Unit
    ) {
        val writer = IfcWriter(context)
        writer.writeIfc(
            projectName = projectName,
            elements = elements,
            outputPath = outputPath
        )?.let { file ->
            ExportUtils.openFile(context, file, "application/octet-stream")
            onComplete(file)
        } ?: onComplete(null)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API: CSV Export
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Export data to RFC-4180 compliant CSV.
     */
    fun exportCsv(
        headers: List<String>,
        rows: List<List<String>>,
        outputPath: String,
        onComplete: (File?) -> Unit
    ) {
        ExcelExporter.exportTextCsv(context, "export", buildCsv(headers, rows))
            ?.let { file ->
                ExportUtils.openFile(context, file, "text/csv")
                onComplete(file)
            } ?: onComplete(null)
    }

    private fun buildCsv(headers: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append(headers.joinToString(",")).append("\n")
        rows.forEach { row ->
            sb.append(row.joinToString(",")).append("\n")
        }
        return sb.toString()
    }
}

// ───────────────────────────────────────────────────────────────────────────────
// INTERFACES & DATA CLASSES
// ───────────────────────────────────────────────────────────────────────────────

/**
 * Result of a combined export — holds whichever artifacts were produced.
 * Any field may be null if that artifact failed or was not requested.
 */
data class ExportBundle(
    val pdfFile: File? = null,
    val dxfFile: File? = null,
    val zipFile: File? = null,
    /**
     * Why the PDF is missing, when it is. A bundle with a null [pdfFile] and no reason is the shape that let a page
     * ship a missing report with nothing anyone could read; the reason travels with the bundle now, so a caller can
     * show it instead of inferring it from an absence.
     */
    val failure: String? = null
) {
    val isEmpty: Boolean get() = pdfFile == null && dxfFile == null && zipFile == null
}

/**
 * Interface for objects that can be exported to DXF.
 * Implement this in your drawing data classes.
 */
fun interface DxfDrawable {
    /**
     * Export this drawing to the given DxfExporter.
     */
    fun exportToDxf(exporter: DxfExporter)
}

/**
 * Interface for objects that can be exported to IFC.
 */
interface IfcElement {
    /**
     * Get the IFC entity type name (e.g., "IfcBeam", "IfcColumn").
     */
    val entityType: String

    /**
     * Get the GlobalId for this element (compressed GUID).
     */
    val globalId: String

    /**
     * Get the name/description of the element.
     */
    val name: String

    /**
     * Get the placement matrix (local to global).
     */
    val placementMatrix: DoubleArray

    /**
     * Get the geometric representation (mesh, extrusion, etc.).
     */
    val geometry: IfcGeometry
}

/**
 * Geometric representation for IFC export.
 */
data class IfcGeometry(
    val extrusionProfile: IfcProfile? = null,
    val extrusionDepth: Double = 0.0,
    val mesh: IfcMesh? = null,
    val representations: List<IfcRepresentation> = emptyList()
)

/**
 * Profile definition for extruded elements (beams, columns).
 */
data class IfcProfile(
    val profileType: IfcProfileType,
    val dimensions: DoubleArray, // profile-specific dimensions
    val materialName: String = "Concrete"
)

enum class IfcProfileType {
    RECTANGLE,      // width, height
    CIRCLE,         // radius
    I_SECTION,      // h, b, tw, tf
    T_SECTION,      // h, b, tf, tw
    L_SECTION,      // h, b, t
    PIPE            // outer_radius, wall_thickness
}

/**
 * Mesh representation for complex geometries.
 */
data class IfcMesh(
    val vertices: DoubleArray, // flat array: x, y, z, x, y, z, ...
    val faces: IntArray,       // face indices (triangles)
    val normals: DoubleArray? = null
)

/**
 * Representation context for IFC.
 */
data class IfcRepresentation(
    val context: String, // "Body", "Axis", "FootPrint"
    val items: List<IfcRepresentationItem>
)

sealed interface IfcRepresentationItem {
    data class Extrusion(
        val profile: IfcProfile,
        val depth: Double,
        val direction: DoubleArray = doubleArrayOf(0.0, 0.0, 1.0)
    ) : IfcRepresentationItem

    data class Mesh(val mesh: IfcMesh) : IfcRepresentationItem
}