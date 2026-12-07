package com.civileg.app.utils.exporters

import com.civileg.app.domain.entities.DesignCode

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.itextpdf.io.font.constants.StandardFonts
import com.itextpdf.io.image.ImageDataFactory
import com.itextpdf.kernel.colors.DeviceRgb
import com.itextpdf.kernel.font.PdfFont
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfWriter
import com.itextpdf.kernel.pdf.canvas.draw.SolidLine
import com.itextpdf.layout.Document
import com.itextpdf.layout.element.*
import com.itextpdf.layout.properties.HorizontalAlignment
import com.itextpdf.layout.properties.TextAlignment
import com.itextpdf.layout.properties.UnitValue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

/**
 * Professional English PDF Report Generator
 *
 * Generates comprehensive, professional structural design reports in English only.
 * Uses Helvetica font exclusively — no Arabic fonts, no RTL, no shaping needed.
 * This completely eliminates Arabic encoding issues that caused garbled text.
 *
 * Reports include:
 * - Professional cover page with project info
 * - Design Parameters section
 * - Calculation Methodology, only when the engine supplied the steps it ran
 * - Detailed Results section
 * - Safety Checks (PASS/FAIL) table
 * - Engineering Drawing attachment
 * - Footer with page numbers and disclaimer
 */
object ProfessionalEnglishPdfReporter {

    private const val TAG = "EnglishPdfReporter"

    // Color Palette
    private val PRIMARY = DeviceRgb(21, 101, 192)
    private val PRIMARY_LIGHT = DeviceRgb(227, 242, 253)
    private val SECONDARY = DeviceRgb(55, 71, 79)
    private val SUCCESS = DeviceRgb(27, 94, 32)
    private val ERROR = DeviceRgb(183, 28, 28)
    private val WARNING = DeviceRgb(230, 81, 0)
    private val HEADER_BG = DeviceRgb(21, 101, 192)
    private val ROW_ALT = DeviceRgb(245, 245, 245)
    private val LIGHT_GRAY = DeviceRgb(220, 220, 220)
    private val CALC_BG = DeviceRgb(248, 248, 255)
    private val EQUATION_COLOR = DeviceRgb(0, 0, 139)

    // ==================== Data Classes ====================

    data class SafetyCheck(
        val name: String,
        val calculated: Double,
        val limit: Double,
        val unit: String,
        val passed: Boolean,
        val reference: String? = null,
        val notAssessed: Boolean = false,
        /** true = informational comparison row, not a verdict: prints INFO and never counts as PASS or FAIL. */
        val informational: Boolean = false,
        /** Which way the row passes against [limit]: a minimum-type row prints its limit with the direction. */
        val direction: com.civileg.app.domain.entities.CheckDirection =
            com.civileg.app.domain.entities.CheckDirection.CAPACITY
    )

    data class BbsRow(
        val memberMark: String,
        val barMark: String,
        val diameter: Int,
        val shapeCode: Int,
        val count: Int,
        val totalLengthMm: Double,
        val weightKg: Double
    )

    data class BoqRow(
        val item: String,
        val description: String,
        val unit: String,
        val quantity: Double
    )

    data class CalculationStep(
        val stepNumber: Int,
        val description: String,
        val equation: String,
        val reference: String? = null,
        val result: String? = null
    )

    data class ReportConfig(
        val projectName: String = "Civil EG Project",
        val engineerName: String = "Structural Engineer",
        val companyName: String = "Civil EG",
        val projectNumber: String = "",
        val date: String = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date()),
        val revision: String = "Rev. A",
        val showSignature: Boolean = false,
        val incompleteReview: Boolean = false,
        val includeDiagnosticDrawing: Boolean = false,
        /** Component checks are shown, but the overall verdict is "not confirmed" (neither SAFE nor UNSAFE). */
        val assessmentPending: Boolean = false,
        /** Disclosure notes printed under the Bar Bending Schedule (EN only). The caller passes the same text the screen shows. */
        val bbsNotes: List<String> = emptyList(),
        /** Input-consistency warnings printed above the results (EN only). The caller passes the same
         *  text the screen shows, so a warning on the screen is never missing from the filed report. */
        val inputWarnings: List<String> = emptyList(),
        /** The validator's findings on this result (EN only), contradictions first. Its own section, because
         *  these are findings about the result, not about the inputs, and the two must not be read as one list. */
        val designWarnings: List<String> = emptyList()
    )

    // ==================== Font Helpers (English Only) ====================

    /** Get a FRESH Helvetica regular font. Never cache across PdfDocuments. */
    private fun getFont(bold: Boolean = false): PdfFont {
        return try {
            if (bold) PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD)
            else PdfFontFactory.createFont(StandardFonts.HELVETICA)
        } catch (e: Exception) {
            Log.e(TAG, "Font creation failed: ${e.message}")
            try { PdfFontFactory.createFont(StandardFonts.HELVETICA) }
            catch (_: Exception) { throw RuntimeException("No font available") }
        }
    }

    // ==================== Element Helpers ====================

    private fun createDocument(outputPath: String): Triple<PdfDocument, Document, PdfFont> {
        val outputFile = File(outputPath)
        outputFile.parentFile?.mkdirs()
        val writer = com.civileg.app.trial.TrialQuota.pdfWriter { FileOutputStream(outputPath) }
        val pdf = PdfDocument(writer)
        val document = Document(pdf, com.itextpdf.kernel.geom.PageSize.A4)
        document.setMargins(50f, 50f, 50f, 50f)
        return Triple(pdf, document, getFont())
    }

    private fun createPdfFont(): PdfFont = getFont()

    private fun createBoldFont(): PdfFont = getFont(bold = true)

    private fun text(text: String, font: PdfFont, size: Float = 10f, color: DeviceRgb? = null): Text {
        // Android's Arabic locale formats numbers with Arabic-Indic digits.
        // Reports are English-only; normalize digits before passing to Latin fonts.
        val latinText = text.map { ch -> when (ch) {
            in '\u0660'..'\u0669' -> ('0'.code + ch.code - '\u0660'.code).toChar()
            in '\u06F0'..'\u06F9' -> ('0'.code + ch.code - '\u06F0'.code).toChar()
            '\u066B' -> '.'
            '\u066C' -> ','
            else -> ch
        } }.joinToString("")
        val t = Text(latinText).setFont(font).setFontSize(size)
        color?.let { t.setFontColor(it) }
        return t
    }

    private fun paragraph(text: String, fontSize: Float = 10f, bold: Boolean = false,
                          color: DeviceRgb? = null, alignment: TextAlignment? = null): Paragraph {
        val font = if (bold) createBoldFont() else createPdfFont()
        val p = Paragraph().add(text(text, font, fontSize, color))
        alignment?.let { p.setTextAlignment(it) } ?: p.setTextAlignment(TextAlignment.LEFT)
        return p
    }

    private fun emptyLine(): Paragraph = Paragraph(" ")

    private fun headerCell(text: String, colSpan: Int = 1): Cell {
        val font = createBoldFont()
        return Cell(colSpan, 1)
            .setPadding(6f)
            .setBackgroundColor(HEADER_BG)
            .setTextAlignment(TextAlignment.CENTER)
            .add(Paragraph().add(text(text, font, 9f, DeviceRgb(255, 255, 255))).setTextAlignment(TextAlignment.CENTER))
    }

    private fun dataCell(text: String, fontSize: Float = 9f, bold: Boolean = false,
                         bg: DeviceRgb? = null, align: TextAlignment = TextAlignment.CENTER): Cell {
        val font = if (bold) createBoldFont() else createPdfFont()
        val cell = Cell().setPadding(4f).setTextAlignment(align)
        cell.add(Paragraph().add(text(text, font, fontSize)).setTextAlignment(align))
        bg?.let { cell.setBackgroundColor(it) }
        return cell
    }

    private fun labelCell(text: String, bg: DeviceRgb? = null): Cell {
        return dataCell(text, 9f, bold = true, bg = bg, align = TextAlignment.LEFT)
    }

    private fun valueCell(text: String, bg: DeviceRgb? = null): Cell {
        return dataCell(text, 9f, false, bg = bg, align = TextAlignment.LEFT)
    }

    private fun sectionTitle(title: String): Paragraph {
        return Paragraph().add(text(title, createBoldFont(), 13f, PRIMARY))
            .setTextAlignment(TextAlignment.LEFT)
            .setMarginTop(12f)
            .setMarginBottom(4f)
    }

    private fun subTitle(title: String): Paragraph {
        return Paragraph().add(text(title, createBoldFont(), 11f, SECONDARY))
            .setTextAlignment(TextAlignment.LEFT)
            .setMarginTop(8f)
            .setMarginBottom(2f)
    }

    private fun separator(): LineSeparator {
        return LineSeparator(SolidLine(0.5f)).setMarginTop(4f).setMarginBottom(8f)
    }

    // ==================== Document Sections ====================

    private fun addCoverPage(document: Document, config: ReportConfig,
                             reportTitle: String, subtitle: String, designCode: String) {
        val font = createPdfFont()
        val boldFont = createBoldFont()

        // Company Name
        document.add(Paragraph().add(text(config.companyName, boldFont, 28f, PRIMARY))
            .setTextAlignment(TextAlignment.CENTER).setMarginTop(60f))
        document.add(emptyLine())

        // Report Type Title
        document.add(Paragraph().add(text(reportTitle, boldFont, 20f, SECONDARY))
            .setTextAlignment(TextAlignment.CENTER))
        document.add(emptyLine())

        // Subtitle
        document.add(Paragraph().add(text(subtitle, font, 12f, SECONDARY))
            .setTextAlignment(TextAlignment.CENTER))
        document.add(emptyLine())

        // Design Code Badge
        document.add(Paragraph().add(text(if (config.incompleteReview) "Selected Reference Basis: $designCode" else "Design Code: $designCode", boldFont, 11f, PRIMARY))
            .setTextAlignment(TextAlignment.CENTER))

        // Line separator
        document.add(LineSeparator(SolidLine(2f)).setMarginTop(20f).setMarginBottom(20f))

        // Project Info Table
        val infoTable = Table(UnitValue.createPercentArray(floatArrayOf(40f, 60f))).useAllAvailableWidth()
        infoTable.addCell(labelCell("Project Name:")).addCell(valueCell(config.projectName))
        infoTable.addCell(labelCell("Engineer:")).addCell(valueCell(config.engineerName))
        infoTable.addCell(labelCell("Date:")).addCell(valueCell(config.date))
        infoTable.addCell(labelCell("Revision:")).addCell(valueCell(config.revision))
        if (config.projectNumber.isNotEmpty()) {
            infoTable.addCell(labelCell("Project No.:")).addCell(valueCell(config.projectNumber))
        }
        document.add(infoTable)

        document.add(emptyLine())
        document.add(LineSeparator(SolidLine(1f)).setMarginTop(20f).setMarginBottom(10f))
        document.add(Paragraph().add(text("Generated by Civil EG Pro Application", font, 9f, SECONDARY))
            .setTextAlignment(TextAlignment.CENTER))
    }

    private fun addDesignParameters(document: Document, inputs: Map<String, String>, sectionNumber: Int) {
        document.add(sectionTitle("$sectionNumber. Design Parameters"))
        document.add(separator())

        val table = Table(UnitValue.createPercentArray(floatArrayOf(45f, 55f))).useAllAvailableWidth()
        var rowIndex = 0
        for ((key, value) in inputs) {
            val bg = if (rowIndex % 2 == 0) null else ROW_ALT
            table.addCell(labelCell(key, bg))
            table.addCell(valueCell(value, bg))
            rowIndex++
        }
        document.add(table)
        document.add(emptyLine())
    }

    /**
     * The methodology section, printed only when the engine that produced this report handed over the steps it
     * actually ran. A report with no steps prints no methodology section at all: an absent section is a fact,
     * while a canned list would claim a verification no engine performed for this design.
     */
    private fun addCalculationMethodology(document: Document, designCode: String,
                                          steps: List<CalculationStep>,
                                          sectionNumber: Int) {
        if (steps.isEmpty()) return
        document.add(sectionTitle("$sectionNumber. Calculation Methodology & Verification"))
        document.add(separator())
        document.add(Paragraph().add(text("Applicable design basis: $designCode", createPdfFont(), 10f, SECONDARY)))
        document.add(emptyLine())

        for (step in steps) {
            addCalculationStep(document, step)
        }
        document.add(emptyLine())
    }

    private fun addCalculationStep(document: Document, step: CalculationStep) {
        val font = createPdfFont()
        val boldFont = createBoldFont()
        val stepTable = Table(UnitValue.createPercentArray(floatArrayOf(100f))).useAllAvailableWidth()
        stepTable.setBackgroundColor(CALC_BG)

        // Step number and description
        val descPara = Paragraph()
            .add(text("Step ${step.stepNumber}: ", boldFont, 10f, PRIMARY))
            .add(text(step.description, boldFont, 10f, SECONDARY))
        stepTable.addCell(Cell().setPadding(6f).add(descPara))

        // Equation
        if (step.equation.isNotEmpty()) {
            val eqPara = Paragraph()
                .add(text("  ", font, 9f))
                .add(text(step.equation, font, 10f, EQUATION_COLOR))
                .add(text("  ", font, 9f))
            stepTable.addCell(Cell().setPadding(4f).add(eqPara))
        }

        // Reference
        if (step.reference != null && step.reference.isNotEmpty()) {
            val refPara = Paragraph()
                .add(text("  Ref: ", boldFont, 8f, DeviceRgb(150, 150, 150)))
                .add(text(step.reference, font, 8f, DeviceRgb(150, 150, 150)))
            stepTable.addCell(Cell().setPadding(4f).add(refPara))
        }

        // Result
        if (step.result != null && step.result.isNotEmpty()) {
            val resPara = Paragraph()
                .add(text("  Result: ", boldFont, 9f, SUCCESS))
                .add(text(step.result, font, 9f, SUCCESS))
            stepTable.addCell(Cell().setPadding(4f).add(resPara))
        }

        document.add(stepTable)
        document.add(Paragraph(" "))  // spacing
    }

    private fun addResultsSection(document: Document, results: Map<String, String>,
                                  sectionNumber: Int, methodologySection: Int?) {
        document.add(sectionTitle("$sectionNumber. Design Results"))
        document.add(separator())

        // Some reports print every number in the design parameters section and the steps in the methodology
        // section and pass no results. An empty heading reads as missing data, so say where the numbers are -
        // naming the methodology section only when that section was actually printed.
        if (results.isEmpty()) {
            val stepsClause = methodologySection?.let { " and in the calculation steps of section $it" } ?: ""
            document.add(Paragraph("The calculated results are listed in section 1 (Design Parameters)$stepsClause."))
            document.add(emptyLine())
            return
        }

        val table = Table(UnitValue.createPercentArray(floatArrayOf(50f, 50f))).useAllAvailableWidth()
        var rowIndex = 0
        for ((key, value) in results) {
            val bg = if (rowIndex % 2 == 0) null else ROW_ALT
            table.addCell(labelCell(key, bg))
            table.addCell(valueCell(value, bg))
            rowIndex++
        }
        document.add(table)
        document.add(emptyLine())
    }

    internal enum class SafetyBannerState { SAFE, UNSAFE, PENDING }

    /** Priority: a known failed check (passed=false and not notAssessed) is UNSAFE; then pending; then the isSafe flag. */
    internal fun safetyBannerState(safetyChecks: List<SafetyCheck>, isSafe: Boolean, assessmentPending: Boolean): SafetyBannerState {
        val knownFailure = safetyChecks.any { !it.passed && !it.notAssessed && !it.informational }
        return if (knownFailure) SafetyBannerState.UNSAFE else if (assessmentPending) SafetyBannerState.PENDING else if (isSafe) SafetyBannerState.SAFE else SafetyBannerState.UNSAFE
    }

    /** Same priority as [safetyBannerState]; "FAIL" marks a listed, assessed failure (as opposed to an unqualified UNSAFE flag). */
    internal fun statusBannerKind(safetyChecks: List<SafetyCheck>, isSafe: Boolean, assessmentPending: Boolean): String =
        if (safetyChecks.any { !it.passed && !it.notAssessed && !it.informational }) "FAIL"
        else safetyBannerState(safetyChecks, isSafe, assessmentPending).name

    internal fun statusBannerText(safetyChecks: List<SafetyCheck>, isSafe: Boolean, assessmentPending: Boolean): String =
        when (statusBannerKind(safetyChecks, isSafe, assessmentPending)) {
            "FAIL" -> if (assessmentPending) "STATUS: FAIL - a checked limit is not met. Other required checks are also not assessed." else "STATUS: UNSAFE - Design Review Required"
            "PENDING" -> "STATUS: PRELIMINARY - NOT FULLY CHECKED. The overall result is not confirmed; individual checks below are shown as calculated."
            "SAFE" -> "STATUS: SAFE - Design Complies with Code"
            else -> "STATUS: UNSAFE - Design Review Required"
        }

    /**
     * The limit cell as printed. A minimum-type row carries its direction in the cell, so the number cannot
     * be read as a ceiling and "0.23 | >= 0.21 PASS" is not an arithmetic contradiction. A capacity row
     * keeps the bare number under the "Limit" header.
     */
    internal fun limitCellText(check: SafetyCheck): String =
        if (check.limit.isNaN() || check.limit.isInfinite()) "---"
        else check.direction.symbol + String.format(Locale.US, "%.2f", check.limit)

    /** The heading carries its own number, because a failed-check sub-table is numbered under its parent section. */
    private fun addSafetyChecks(document: Document, safetyChecks: List<SafetyCheck>, isSafe: Boolean, assessmentPending: Boolean = false, heading: String) {
        document.add(sectionTitle(heading))
        document.add(separator())

        // Status Banner: one helper decides, a listed failed check outranks pending and safe.
        val statusText = statusBannerText(safetyChecks, isSafe, assessmentPending)
        val statusColor = when (statusBannerKind(safetyChecks, isSafe, assessmentPending)) { "PENDING" -> SECONDARY; "SAFE" -> SUCCESS; else -> ERROR }
        val banner = Paragraph().add(text(statusText, createBoldFont(), 11f, statusColor))
            .setTextAlignment(TextAlignment.CENTER)
            .setPadding(8f)
            .setBorder(com.itextpdf.layout.borders.SolidBorder(statusColor, 2f))
        document.add(banner)
        document.add(emptyLine())

        if (safetyChecks.isNotEmpty()) {
            val table = Table(UnitValue.createPercentArray(floatArrayOf(35f, 18f, 18f, 10f, 19f))).useAllAvailableWidth()

            // Keep a short check table together instead of orphaning its last rows.
            table.setKeepTogether(true)
            // Header Row
            table.addHeaderCell(headerCell("Check"))
            // "Value", not "Calculated": the first cell is a computed demand on a capacity row but the provided
            // amount on a minimum row, so only a neutral word is true of every row in this table.
            table.addHeaderCell(headerCell("Value"))
            table.addHeaderCell(headerCell("Limit"))
            table.addHeaderCell(headerCell("Unit"))
            table.addHeaderCell(headerCell("Status"))

            // Data Rows
            safetyChecks.forEachIndexed { i, check ->
                val bg = if (i % 2 == 0) null else ROW_ALT
                val nameCell = dataCell(check.name, 9f, false, bg, TextAlignment.LEFT)
                if (!check.reference.isNullOrBlank()) {
                    nameCell.add(Paragraph().add(text(check.reference, createPdfFont(), 7f, SECONDARY))
                        .setTextAlignment(TextAlignment.LEFT))
                }
                table.addCell(nameCell)

                val calcStr = if (check.calculated.isNaN() || check.calculated.isInfinite()) "---"
                else String.format(Locale.US, "%.2f", check.calculated)
                table.addCell(dataCell(calcStr, 9f, false, bg))

                val limitStr = limitCellText(check)
                table.addCell(dataCell(limitStr, 9f, false, bg))

                table.addCell(dataCell(check.unit, 8f, false, bg))

                val statusStr = if (check.informational) "INFO" else if (check.notAssessed) "NOT ASSESSED" else if (check.passed) "PASS" else "FAIL"
                val statusClr = if (check.informational) SECONDARY else if (check.notAssessed) WARNING else if (check.passed) SUCCESS else ERROR
                val statusCell = Cell().setPadding(4f)
                    .add(Paragraph().add(text(statusStr, createBoldFont(), 9f, statusClr))
                        .setTextAlignment(TextAlignment.CENTER))
                if (bg != null) statusCell.setBackgroundColor(bg)
                table.addCell(statusCell)
            }
            document.add(table)
        }
        // A spacer paragraph here spilled onto a new page when the table ended at the page bottom, and the page break
        // before the drawing then left a blank page. A bottom margin cannot spill.
        document.add(Paragraph().setMargin(0f).setPadding(0f).setFixedLeading(0f))
    }

    /** Input-consistency warnings printed directly under the results. Unnumbered so the report's
     *  section numbering is unchanged; each warning carries its own comparison. */
    private fun addInputWarnings(document: Document, warnings: List<String>) {
        if (warnings.isEmpty()) return
        document.add(Paragraph().add(text("Input Warnings - check these against the numbers above", createBoldFont(), 10f, DeviceRgb(180, 83, 9))))
        warnings.forEach { w ->
            document.add(Paragraph().add(text(w, createPdfFont(), 9f, PRIMARY)))
        }
        document.add(emptyLine())
    }

    /** The validator's findings on the result - the app's own consistency check, not a code check. Unnumbered,
     *  like the input warnings, so the report's section numbering is unchanged. A result that contradicts itself
     *  leads the list, because [com.civileg.app.domain.calculations.ValidationNotes.english] puts contradictions
     *  first; each line already carries its own basis, so this prints the text and labels nothing itself. */
    private fun addDesignWarnings(document: Document, warnings: List<String>) {
        if (warnings.isEmpty()) return
        document.add(Paragraph().add(text("Design warnings", createBoldFont(), 10f, DeviceRgb(180, 83, 9))))
        warnings.forEach { w ->
            document.add(Paragraph().add(text(w, createPdfFont(), 9f, PRIMARY)))
        }
        document.add(emptyLine())
    }

    /** Prints the schedule only when there are rows, and reports that it printed so the caller can number it. */
    private fun addBbsSection(document: Document, rows: List<BbsRow>, incompleteReview: Boolean = false, bbsNotes: List<String> = emptyList(), sectionNumber: Int): Boolean {
        if (rows.isEmpty()) return false
        document.add(AreaBreak())
        document.add(sectionTitle(if (incompleteReview) "$sectionNumber. Partial Bar Review Schedule" else "$sectionNumber. Bar Bending Schedule"))
        document.add(separator())

        val table = Table(UnitValue.createPercentArray(floatArrayOf(12f, 12f, 9f, 9f, 9f, 20f, 14f, 15f)))
            .useAllAvailableWidth()
        table.addHeaderCell(headerCell("Member"))
        table.addHeaderCell(headerCell("Bar"))
        table.addHeaderCell(headerCell("Dia (mm)"))
        table.addHeaderCell(headerCell("Shape"))
        table.addHeaderCell(headerCell("Qty"))
        table.addHeaderCell(headerCell("Length/bar (mm)"))
        table.addHeaderCell(headerCell("Weight (kg)"))
        table.addHeaderCell(headerCell("Total (kg)"))

        var totalWeight = 0.0
        rows.forEachIndexed { index, row ->
            val bg = if (index % 2 == 0) null else ROW_ALT
            totalWeight += row.weightKg
            table.addCell(dataCell(row.memberMark, 8f, false, bg, TextAlignment.LEFT))
            table.addCell(dataCell(row.barMark, 8f, false, bg, TextAlignment.LEFT))
            table.addCell(dataCell(row.diameter.toString(), 8f, false, bg))
            table.addCell(dataCell(row.shapeCode.toString(), 8f, false, bg))
            table.addCell(dataCell(row.count.toString(), 8f, false, bg))
            table.addCell(dataCell(String.format(Locale.US, "%.0f", row.totalLengthMm), 8f, false, bg))
            val perBar = if (row.count > 0) row.weightKg / row.count else row.weightKg
            table.addCell(dataCell(String.format(Locale.US, "%.2f", perBar), 8f, false, bg))
            table.addCell(dataCell(String.format(Locale.US, "%.2f", row.weightKg), 8f, false, bg))
        }
        document.add(table)
        document.add(Paragraph().add(
            text(String.format(Locale.US, if (incompleteReview) "Partial weight of the listed bars only (includes laps, hooks and ties where listed; not reconciled with the net BOQ steel): %.2f kg" else "Total steel: %.2f kg", totalWeight), createBoldFont(), 9f, PRIMARY)
        ).setTextAlignment(TextAlignment.RIGHT))
        // Disclosure notes (the same text the screen shows); each note is one small line under the table.
        bbsNotes.forEach { note ->
            document.add(Paragraph().add(text(note, createPdfFont(), 8f, SECONDARY)))
        }
        document.add(emptyLine())
        return true
    }

    private fun addBoqSection(document: Document, rows: List<BoqRow>, incompleteReview: Boolean = false, sectionNumber: Int) {
        if (rows.isEmpty()) return
        document.add(sectionTitle("$sectionNumber. Bill of Quantities").setKeepWithNext(true))
        document.add(separator().setKeepWithNext(true))

        val table = Table(UnitValue.createPercentArray(floatArrayOf(10f, 55f, 15f, 20f))).useAllAvailableWidth()
        table.addHeaderCell(headerCell("Item"))
        table.addHeaderCell(headerCell("Description"))
        table.addHeaderCell(headerCell("Unit"))
        table.addHeaderCell(headerCell("Quantity"))

        rows.forEachIndexed { index, row ->
            val bg = if (index % 2 == 0) null else ROW_ALT
            table.addCell(dataCell(row.item, 8f, false, bg, TextAlignment.LEFT))
            table.addCell(dataCell(row.description, 8f, false, bg, TextAlignment.LEFT))
            table.addCell(dataCell(row.unit, 8f, false, bg))
            table.addCell(dataCell(String.format(Locale.US, if (incompleteReview) "%.3f" else "%.2f", row.quantity), 8f, false, bg))
        }
        document.add(table)
        document.add(emptyLine())
    }

    private fun addDrawingSection(document: Document, bitmap: Bitmap?, title: String, diagnostic: Boolean = false, sectionNumber: Int) {
        document.add(sectionTitle(if(diagnostic) "Captured Screen Review" else "$sectionNumber. Engineering Drawing"))
        document.add(separator())

        if (bitmap == null) {
            document.add(Paragraph().add(text(
                "No drawing image was supplied for this report. Export from the element screen to include the generated detail drawing.",
                createPdfFont(), 9f, SECONDARY
            )).setTextAlignment(TextAlignment.CENTER))
            document.add(emptyLine())
            return
        }

        try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            val img = Image(ImageDataFactory.create(stream.toByteArray()))
            // Reserve room for the section heading, caption and page footer.
            // AutoScale previously filled the page then orphaned its caption.
            img.scaleToFit(480f, 620f)
            img.setHorizontalAlignment(HorizontalAlignment.CENTER)
            document.add(img)
            document.add(Paragraph().add(text(title, createPdfFont(), 9f, SECONDARY))
                .setTextAlignment(TextAlignment.CENTER))
        } catch (e: Exception) {
            Log.e(TAG, "Drawing render error: ${e.message}")
            document.add(Paragraph().add(text("[Drawing render error: ${e.message}]",
                createPdfFont(), 9f, SECONDARY)).setTextAlignment(TextAlignment.CENTER))
        }
        document.add(emptyLine())
    }

    private fun addFooter(document: Document, config: ReportConfig) {
        document.add(emptyLine())
        document.add(separator())
        val font = createPdfFont()
        document.add(Paragraph().add(text("Generated by ${config.companyName} Pro Application - ${config.date}",
            font, 8f, SECONDARY)).setTextAlignment(TextAlignment.CENTER))
        document.add(Paragraph().add(
            text("This report is for reference only and must be reviewed by a qualified engineer before construction.",
            font, 7.5f, SECONDARY)).setTextAlignment(TextAlignment.CENTER))
    }

    private fun addPhotoGallery(document: Document, photos: List<Bitmap>, title: String = "Site Inspection Photographs") {
        if (photos.isEmpty()) return
        document.add(AreaBreak())
        document.add(sectionTitle("Site Inspection Photographs"))
        document.add(separator())
        photos.forEachIndexed { i, bitmap ->
            try {
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                val img = Image(ImageDataFactory.create(stream.toByteArray()))
                img.setAutoScale(true)
                img.setMaxWidth(380f)
                img.setHorizontalAlignment(HorizontalAlignment.CENTER)
                document.add(img)
                document.add(Paragraph().add(text("Figure ${i + 1}", createPdfFont(), 8f, SECONDARY))
                    .setTextAlignment(TextAlignment.CENTER))
                document.add(emptyLine())
            } catch (e: Exception) {
                Log.e(TAG, "Photo render error: ${e.message}")
            }
        }
    }

    private fun addSignatureBlock(document: Document, config: ReportConfig) {
        document.add(emptyLine())
        document.add(sectionTitle("Approval & Signature"))
        document.add(separator())
        val table = Table(UnitValue.createPercentArray(floatArrayOf(50f, 50f))).useAllAvailableWidth()
        table.addCell(signatureCell("Prepared by (Inspector)", config.engineerName))
        table.addCell(signatureCell("Reviewed / Approved by (Engineer)", ""))
        document.add(table)
    }

    private fun signatureCell(role: String, name: String): Cell {
        val cell = Cell().setPadding(8f).setBorder(com.itextpdf.layout.borders.SolidBorder(LIGHT_GRAY, 0.5f))
        cell.add(Paragraph().add(text(role, createBoldFont(), 9f, PRIMARY)))
        cell.add(Paragraph().add(text("Name: $name", createPdfFont(), 9f)))
        cell.add(Paragraph().add(text("\n________________________", createPdfFont(), 9f)))
        cell.add(Paragraph().add(text("Signature / Date", createPdfFont(), 8f, SECONDARY)))
        return cell
    }

    // ==================== Main Report Generation Method ====================

    /**
     * Generate a comprehensive professional PDF report in English.
     *
     * @param title Report title (e.g., "Reinforced Concrete Beam Design Report")
     * @param subtitle Subtitle line
     * @param designCode Design code name (e.g., "ACI 318-19")
     * @param inputs Map of design input parameters
     * @param results Map of design result values
     * @param safetyChecks List of safety verification checks
     * @param isSafe Overall design safety status
     * @param drawingBitmap Optional engineering drawing bitmap
     * @param calculationSteps The steps the engine actually ran. Empty means the report prints no calculation
     *   methodology section at all: an absent section is a fact, a canned one would be a falsehood.
     * @param config Report configuration (project name, date, etc.)
     * @param outputPath Absolute path for output PDF file
     * @return Generated File or null on failure
     */
    fun generateReport(
        title: String,
        subtitle: String,
        designCode: String,
        inputs: Map<String, String>,
        results: Map<String, String>,
        safetyChecks: List<SafetyCheck>,
        isSafe: Boolean,
        drawingBitmap: Bitmap? = null,
        photos: List<Bitmap> = emptyList(),
        calculationSteps: List<CalculationStep> = emptyList(),
        bbsRows: List<BbsRow> = emptyList(),
        boqRows: List<BoqRow> = emptyList(),
        config: ReportConfig = ReportConfig(),
        outputPath: String
    ): File? {
        return try {
            val (pdfDoc, document, _) = createDocument(outputPath)

            // Add page numbers
            addPageNumbers(pdfDoc)

            // Cover Page
            addCoverPage(document, config, title, subtitle, designCode)
            document.add(AreaBreak())  // New page

            // Section numbers follow what the page actually prints: a report whose engine supplied no calculation
            // steps has no methodology section, so no number is skipped and none is left without content.
            var sectionNumber = 1

            // Design Parameters
            addDesignParameters(document, inputs, sectionNumber)
            sectionNumber++

            // Calculation Methodology - only when the engine supplied the steps it actually ran
            var methodologySection: Int? = null
            if (config.incompleteReview) {
                document.add(sectionTitle("$sectionNumber. Calculation Scope - Incomplete Review"))
                document.add(Paragraph("Legacy engine results are not verified to the selected reference edition. No design compliance or construction detailing is issued."))
                sectionNumber++
            } else if (calculationSteps.isNotEmpty()) {
                methodologySection = sectionNumber
                addCalculationMethodology(document, designCode, calculationSteps, sectionNumber)
                sectionNumber++
            }

            // Results
            addResultsSection(document, results, sectionNumber, methodologySection)
            sectionNumber++

            // Input warnings sit with the numbers they are about, not in a note at the back.
            addInputWarnings(document, config.inputWarnings)

            // The validator's findings sit next to them, in their own section: they are about the result the
            // numbers above describe, not about the inputs, and merging the two would make one list read as both.
            addDesignWarnings(document, config.designWarnings)

            // Safety Checks
            if (config.incompleteReview) {
                document.add(sectionTitle("$sectionNumber. Engineering Status: NOT ISSUED"))
                document.add(Paragraph("Required design, serviceability and detailing checks remain incomplete. Engine PASS/FAIL is not engineering approval."))
                // A real failed check must never disappear behind the incomplete label: list the checks with the UNSAFE banner.
                if (safetyChecks.any { !it.passed && !it.notAssessed && !it.informational }) {
                    addSafetyChecks(document, safetyChecks, false, false, "$sectionNumber.1 Failed Safety Checks")
                }
                sectionNumber++
            } else {
                addSafetyChecks(document, safetyChecks, isSafe, config.assessmentPending, "$sectionNumber. Safety Verification")
                sectionNumber++
            }

            // Engineering Drawing
            if (drawingBitmap != null) {
                document.add(AreaBreak())
            }
            if (config.incompleteReview) {
                document.add(sectionTitle("$sectionNumber. Construction Drawing: NOT ISSUED"))
                document.add(Paragraph("No adopted reinforcement geometry has been verified. No construction design is issued."))
                if(config.includeDiagnosticDrawing && drawingBitmap != null) {
                    document.add(Paragraph("Captured screen review only. Unverified geometry and reinforcement, not for fabrication or construction."))
                    addDrawingSection(document,drawingBitmap,"Captured screen review - NOT FOR CONSTRUCTION",diagnostic=true, sectionNumber=sectionNumber)
                }
                sectionNumber++
            } else {
                addDrawingSection(document, drawingBitmap, "$title - Engineering Detail", sectionNumber = sectionNumber)
                sectionNumber++
            }

            // Bar Bending Schedule - printed only when it has rows, so it takes a number only then
            if (addBbsSection(document, bbsRows, config.incompleteReview, config.bbsNotes, sectionNumber)) sectionNumber++

            // Keep the diagnostic capture and quantity table as separate readable pages.
            if(config.includeDiagnosticDrawing && drawingBitmap != null && boqRows.isNotEmpty()) document.add(AreaBreak())
            // Bill of Quantities
            addBoqSection(document, boqRows, config.incompleteReview, sectionNumber)

            // Site Photographs (optional)
            addPhotoGallery(document, photos)

            // Approval & Signature (optional)
            if (config.showSignature && !config.incompleteReview) {
                addSignatureBlock(document, config)
            }

            // Footer
            addFooter(document, config)

            document.close()
            File(outputPath)
        } catch (e: Exception) {
            Log.e(TAG, "Report generation failed: ${e.message}", e)
            try {
                Log.e(TAG, "Stack trace:", e)
            } catch (_: Exception) {}
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Report generation crashed: ${t.message}", t)
            null
        }
    }

    /**
     * Convenience method — generates report using the same signature as the old
     * ComprehensivePdfExporter.exportGenericReport for easy migration.
     */
    fun generateReportLegacy(
        titleAr: String,  // Ignored (English only)
        titleEn: String,
        subtitle: String,
        designType: String,  // Kept for the call sites; it no longer selects anything the report prints
        inputs: Map<String, String>,
        results: Map<String, String>,
        safetyChecks: List<GenericSafetyCheck>,
        isSafe: Boolean,
        drawingBitmap: Bitmap?,
        outputPath: String,
        calculationSteps: List<CalculationStep> = emptyList(),
        bbsRows: List<BbsRow> = emptyList(),
        boqRows: List<BoqRow> = emptyList(),
        /** Disclosure notes printed under the Bar Bending Schedule (the same text the screen shows). */
        bbsNotes: List<String> = emptyList(),
        /** Input-consistency warnings printed with the results (the same text the screen shows). */
        inputWarnings: List<String> = emptyList(),
        /** The validator's findings printed with the results (the same text the screen shows), contradictions first. */
        designWarnings: List<String> = emptyList(),
        incompleteReview: Boolean = false,
        includeDiagnosticDrawing: Boolean = false,
        assessmentPending: Boolean = false
    ): File? {
        val convertedChecks = safetyChecks.map {
            SafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, it.reference, it.notAssessed, it.informational, it.direction)
        }

        // Extract design code from inputs if available
        val defaultCode = "Not specified"
        val codeStr = inputs["Selected Reference Basis"] ?: inputs["Design Code"]
            ?: defaultCode

        return generateReport(
            title = titleEn,
            subtitle = subtitle,
            designCode = codeStr,
            inputs = inputs,
            results = results,
            safetyChecks = convertedChecks,
            isSafe = isSafe,
            drawingBitmap = drawingBitmap,
            calculationSteps = calculationSteps,
            bbsRows = bbsRows,
            boqRows = boqRows,
            config = ReportConfig(incompleteReview = incompleteReview, includeDiagnosticDrawing=includeDiagnosticDrawing, assessmentPending = assessmentPending, bbsNotes = bbsNotes, inputWarnings = inputWarnings, designWarnings = designWarnings),
            outputPath = outputPath
        )
    }

    // ==================== Page Number Handler ====================

    private fun addPageNumbers(pdfDoc: PdfDocument) {
        val font = try {
            PdfFontFactory.createFont(StandardFonts.HELVETICA)
        } catch (_: Exception) {
            return
        }
        val footerColor = DeviceRgb(120, 120, 120)
        pdfDoc.addEventHandler(com.itextpdf.kernel.events.PdfDocumentEvent.END_PAGE) { event ->
            val docEvent = event as? com.itextpdf.kernel.events.PdfDocumentEvent ?: return@addEventHandler
            val page = docEvent.page ?: return@addEventHandler
            try {
                val pageSize = page.pageSize
                val canvas = com.itextpdf.kernel.pdf.canvas.PdfCanvas(
                    page.newContentStreamAfter(),
                    page.resources,
                    docEvent.document
                )
                val pageNumber = docEvent.document.getPageNumber(page)
                canvas.beginText()
                    .setFontAndSize(font, 8f)
                    .setColor(footerColor, true)
                    .moveText((pageSize.width - 70f).toDouble(), 20.0)
                    .showText("Page $pageNumber")
                    .endText()
                canvas.beginText()
                    .setFontAndSize(font, 8f)
                    .setColor(footerColor, true)
                    .moveText((pageSize.width / 2f - 60f).toDouble(), 20.0)
                    .showText("CivilEG - Structural Design")
                    .endText()
                canvas.release()
            } catch (_: Exception) {
            }
        }
    }
}
