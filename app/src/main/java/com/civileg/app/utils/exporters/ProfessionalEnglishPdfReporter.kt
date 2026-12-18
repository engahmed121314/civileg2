package com.civileg.app.utils.exporters

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.civileg.app.domain.calculations.utils.checkReasonText
import com.civileg.app.domain.entities.CalculationStep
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
 * - Calculation Methodology with code-specific equations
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

    /** Printed in the reason column when a check did not run and no engine sentence came with it. */
    internal val NO_REASON_RECORDED = "no reason is recorded for this check"

    /**
     * Printed where a string reached the report in Arabic with no English side. The sheet is English-only, so the
     * sentence cannot be printed; the row is not dropped, because a dropped reason reads as a check that passed.
     */
    internal val NO_ENGLISH_TEXT = "not recorded in English on this sheet - read the reason on the design page"


    // ==================== Data Classes ====================

    enum class ReportType {
        BEAM, COLUMN, SLAB, FOOTING, TANK, RETAINING_WALL, STAIR, STEEL, FRAME_ANALYSIS, SEISMIC, GENERIC
    }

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
        /** Why a not-assessed check did not run (the clause that could not be read, or the input that is missing). */
        val reason: String? = null,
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


    data class ReportConfig(
        /** Empty when nobody supplied one. The app never signs its own name into a client-facing field. */
        val projectName: String = "",
        val engineerName: String = "",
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
        /** The engine's own design notes, printed under the results. */
        val designNotes: List<String> = emptyList(),
        /** The validator's findings on this result (EN only), contradictions first. Its own section, because
         *  these are findings about the result, not about the inputs, and the two must not be read as one list. */
        val designWarnings: List<String> = emptyList(),
        /** The end connection's own notes (EN only), printed under the results beside the connection verdict.
         *  The caller passes the same text the member card shows, so a connection that fails on screen cannot
         *  leave the building silent. */
        val connectionNotes: List<String> = emptyList()
    )

    // ==================== Font Helpers (English Only) ====================

    /**
     * The sheet's font: IBM Plex Sans, embedded, with Identity-H so every glyph it carries reaches the page.
     *
     * A fresh PdfFont per document, because iText 8 binds one to the first PdfDocument that uses it. The parsed
     * FontProgram is cached inside SheetFonts, which is the expensive half.
     */
    private fun getFont(bold: Boolean = false): PdfFont = com.civileg.app.utils.SheetFonts.font(bold)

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
        // Two things happen here, and they are different problems.
        // The sheet is English (the owner's rule for exports), so a sentence that carries Arabic is printed from its
        // English side, and a sentence that has no English side prints the row that says a reason exists and is not
        // recorded here - never the Arabic prose a checker cannot read.
        // Then SheetGlyphs maps the few glyphs the embedded typeface does not carry and reports the control bytes,
        // which have no glyph in any font.
        val english = com.civileg.app.utils.SheetGlyphs.englishOnly(text) ?: NO_ENGLISH_TEXT
        val body = com.civileg.app.utils.SheetGlyphs.forSheet(english)
        val t = Text(body.text).setFont(font).setFontSize(size)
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

    /**
     * The section numbers of one report.
     *
     * A number is taken when a section is printed, so a report that prints no safety section runs 1, 2, 3, 4 for its
     * BBS instead of 1, 2, 3, 6 - a gap in a filed sheet reads as a page that lost a section.
     */
    internal class SectionCounter {
        private var last = 0
        fun take(): Int = ++last
        fun label(title: String): String = "${take()}. $title"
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
        infoTable.addCell(labelCell("Project Name:")).addCell(valueCell(config.projectName.ifBlank { "[ project not set ]" }))
        infoTable.addCell(labelCell("Engineer:")).addCell(valueCell(config.engineerName.ifBlank { "[ engineer not set ]" }))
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

    private fun addDesignParameters(document: Document, inputs: Map<String, String>, heading: String) {
        document.add(sectionTitle(heading))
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

    private fun addCalculationMethodology(document: Document, designCode: String,
                                          reportType: ReportType,
                                          steps: List<CalculationStep>,
                                          allowDefaultSteps: Boolean = false,
                                          /** Steps an engine wrote as text lines. Printed as text: splitting a line into a
                                           *  formula and a value would be a guess about which half is which. */
                                          notes: List<String> = emptyList(),
                                          /** The report's section counter. The number is taken inside, after the check that
                                           *  decides whether this section prints at all: a caller that numbered it first
                                           *  spent a number on a heading nobody wrote, and the report ran 1 then 3. */
                                          sections: SectionCounter) {
        // A report whose engine ran none of the default steps gets no methodology section at all,
        // rather than an empty heading or a list of steps that were never executed.
        val defaults = if (steps.isEmpty() && allowDefaultSteps) getDefaultCalculationSteps(reportType, designCode) else emptyList()
        if (steps.isEmpty() && notes.isEmpty() && defaults.isEmpty()) return
        document.add(sectionTitle(sections.label("Calculation Methodology & Verification")))
        document.add(separator())
        // The basis names the code family. The edition qualifier is stated once, in the notice below it, so the
        // section does not say the same thing twice in two different voices.
        document.add(
            Paragraph().add(
                text(
                    "Applicable design basis: " + com.civileg.app.domain.entities.StepsBasisNotice.familyOf(designCode),
                    createPdfFont(), 10f, SECONDARY
                )
            )
        )
        // One statement of the edition, above the step table, instead of the same suffix on every row. What is
        // unverified is the edition behind the whole sheet, not forty independent facts, and a qualifier repeated on
        // every row is one a reader stops reading - which hides the row that genuinely has no basis.
        document.add(
            Paragraph().add(
                text(com.civileg.app.domain.entities.StepsBasisNotice.english(designCode), createPdfFont(), 9f, SECONDARY)
            )
        )
        document.add(emptyLine())

        // One reference for the whole section prints once. Repeating it under every step is noise a reader skips,
        // and the sentence is a property of the report, not of the step.
        val sharedReference = steps.map { it.codeReference }.filter { it.isNotBlank() }.distinct().singleOrNull().orEmpty()
        if (sharedReference.isNotEmpty()) {
            document.add(Paragraph().add(text(sharedReference, createPdfFont(), 9f, SECONDARY)))
            document.add(emptyLine())
        }

        if (steps.isNotEmpty()) {
            // Use provided custom steps
            for (step in steps) {
                addCalculationStep(document, step, sharedReference)
            }
        } else if (notes.isNotEmpty()) {
            // The engine's own lines, verbatim. No step table, because there is no formula/value
            // split to put in it that the engine did not state.
            val font = createPdfFont()
            for (line in notes) {
                if (line.isBlank()) continue
                document.add(Paragraph().add(text(line, font, 10f)))
                document.add(emptyLine())
            }
        } else {
            for (step in defaults) {
                addCalculationStep(document, step)
            }
        }
        document.add(emptyLine())
    }

    private fun addCalculationStep(document: Document, step: CalculationStep, sharedReference: String = "") {
        val font = createPdfFont()
        val boldFont = createBoldFont()
        val stepTable = Table(UnitValue.createPercentArray(floatArrayOf(100f))).useAllAvailableWidth()
        stepTable.setBackgroundColor(CALC_BG)

        // Step number and description
        val descPara = Paragraph()
            .add(text("Step ${step.stepNumber}: ", boldFont, 10f, PRIMARY))
            .add(text(step.title, boldFont, 10f, SECONDARY))
        stepTable.addCell(Cell().setPadding(6f).add(descPara))

        // The rows the engine's own step gives: the equation in symbols, the substitution with its numbers, the result
        // with its unit, and the check it answers to. CalculationStepRows builds them, so the screen and the report read
        // one list and a field cannot be dropped on the way to the page.
        for (row in com.civileg.app.domain.entities.CalculationStepRows.rows(step)) {
            val colour = when (row.label) {
                com.civileg.app.domain.entities.CalculationStepRows.EQUATION -> EQUATION_COLOR
                com.civileg.app.domain.entities.CalculationStepRows.RESULT -> SUCCESS
                com.civileg.app.domain.entities.CalculationStepRows.CHECK -> SUCCESS
                else -> SECONDARY
            }
            val size = if (row.label == com.civileg.app.domain.entities.CalculationStepRows.EQUATION) 10f else 9f
            val rowPara = Paragraph()
                .add(text("  ${row.label}: ", boldFont, size, colour))
                .add(text(row.text, font, size, colour))
            stepTable.addCell(Cell().setPadding(4f).add(rowPara))
        }

        // The reference belongs to the report, not to each step. It prints once, above the steps, when every step
        // carries the same one; a step whose reference differs prints its own.
        if (step.codeReference.isNotBlank() && step.codeReference != sharedReference) {
            val refPara = Paragraph()
                .add(text("  Ref: ", boldFont, 8f, DeviceRgb(150, 150, 150)))
                .add(text(step.codeReference, font, 8f, DeviceRgb(150, 150, 150)))
            stepTable.addCell(Cell().setPadding(4f).add(refPara))
        }

        document.add(stepTable)
        document.add(Paragraph(" "))  // spacing
    }

    /**
     * The gravity pair the report's code label names, from CodeProvisions, or null when the label names no code.
     *
     * These default steps used to print "Wu = 1.4*DL + 1.6*LL" under a design-code Load Factors label for every
     * report type and every code, so an ACI or an SBC sheet stated a combination nothing in the design applied.
     * A row that cannot resolve the code names the pair symbolically rather than inventing numbers for it.
     */
    private fun gravityPairFor(designCode: String): Pair<Double, Double>? =
        DesignCode.entries.firstOrNull { designCode.contains(it.name, ignoreCase = true) }
            ?.let { CodeProvisions.forCode(it) }
            ?.let { it.loadFactorDead to it.loadFactorLive }

    private fun gravityFormula(designCode: String, suffix: String = "", lead: String = "Wu"): String {
        val pair = gravityPairFor(designCode)
            ?: return lead + " = gamma_D*DL + gamma_L*LL" + suffix
        return lead + " = " + String.format(Locale.US, "%.1f", pair.first) + "*DL + " +
            String.format(Locale.US, "%.1f", pair.second) + "*LL" + suffix
    }

    /**
     * A canned step for a report whose engine wrote none. The equation is the symbols and there is no substitution,
     * because no run produced these numbers: the printer says so on the row rather than the report inventing one.
     */
    private fun defaultStep(n: Int, title: String, equation: String, reference: String, result: String) =
        CalculationStep(
            stepNumber = n, title = title, formula = equation, formulaWithValues = "",
            result = result, unit = "", codeReference = reference
        )

    private fun getDefaultCalculationSteps(reportType: ReportType, designCode: String): List<CalculationStep> {
        return when (reportType) {
            ReportType.BEAM -> listOf(
                defaultStep(1, "Load Combination",
                    gravityFormula(designCode), "$designCode Load Factors",
                    "Factored load per unit length"),
                defaultStep(2, "Design Moment",
                    "Mu = wu * L^2 / 8 (simply supported)", "$designCode Flexure Design",
                    "Maximum design moment at midspan"),
                defaultStep(3, "Effective Depth",
                    "d = h - cover - stirrup - db/2", "$designCode Section Properties",
                    "Effective depth for flexure"),
                defaultStep(4, "Required Reinforcement",
                    "As = Mu / (phi * fy * (d - a/2))", "$designCode Eq. for Tension Reinforcement",
                    "phi = 0.9 for flexure"),
                defaultStep(5, "Min. Reinforcement Check",
                    "As_min = 0.25 * sqrt(f'c) / fy * b * d >= As_req",
                    "$designCode Min. Steel Requirement",
                    "Minimum steel ratio check"),
                defaultStep(6, "Shear Design",
                    "Vc = 0.17 * sqrt(f'c) * b * d", "$designCode Shear Provision",
                    "Concrete shear capacity"),
                defaultStep(7, "Shear Reinforcement",
                    "Vs = Vu - phi*Vc ; Av/s = Vs / (phi * fy * d)",
                    "$designCode Shear Reinforcement",
                    "Required stirrup area per spacing"),
                defaultStep(8, "Deflection Check",
                    "delta_L = 5 * w * L^4 / (384 * E * I)", "$designCode Serviceability",
                    "Immediate deflection under service loads")
            )
            ReportType.COLUMN -> listOf(
                defaultStep(1, "Effective Length Factor (K)",
                    "K = f(end conditions) -- from alignment charts or code table",
                    "$designCode Slenderness Criteria",
                    "K depends on end restraint conditions"),
                defaultStep(2, "Slenderness Ratio",
                    "lambda = K * Lu / r ; r = sqrt(I / Ag)",
                    "$designCode Slenderness Limit",
                    "Short column if lambda < limit"),
                defaultStep(3, "Eccentricity",
                    "e = M / P ; e_min = max(0.6h + 0.03D, 20mm)",
                    "$designCode Minimum Eccentricity",
                    "Minimum eccentricity requirement"),
                defaultStep(4, "Axial Load Capacity",
                    "Pn = 0.85 * f'c * Ag + As * (fy - 0.85*f'c)",
                    "$designCode Axial Strength",
                    "phi = 0.65 for tied columns"),
                defaultStep(5, "Interaction Diagram",
                    "Plot Pn vs. Mn for combined axial + flexure",
                    "$designCode Biaxial Bending",
                    "Check design point within interaction surface"),
                defaultStep(6, "Reinforcement Ratio",
                    "rho = As / Ag ; rho_min = 0.01 ; rho_max = 0.08",
                    "$designCode Reinforcement Limits",
                    "Code limits on steel ratio"),
                defaultStep(7, "Tie/Stirrup Design",
                    "s = min(16db, 48dtie, b) ; spacing requirements",
                    "$designCode Lateral Ties",
                    "Tie spacing and diameter requirements")
            )
            ReportType.SLAB -> listOf(
                defaultStep(1, "Load Combination",
                    gravityFormula(designCode, " (kN/m^2)"), "$designCode Load Factors",
                    "Factored load per unit area"),
                defaultStep(2, "Span Ratio & Direction",
                    "Lx/Ly = ratio ; One-Way if < 0.5, Two-Way otherwise",
                    "$designCode Slab Classification",
                    "Determine bending direction"),
                defaultStep(3, "Moment Coefficients",
                    "Mx = alpha_x * wu * Lx^2 ; My = alpha_y * wu * Ly^2",
                    "$designCode Moment Coefficients",
                    "Coefficients depend on edge conditions"),
                defaultStep(4, "Effective Depth",
                    "d = t - cover - db/2", "$designCode Effective Depth",
                    "Effective depth for flexure"),
                defaultStep(5, "Required Reinforcement",
                    "As = M / (phi * fy * (d - a/2)) per meter width",
                    "$designCode Flexural Reinforcement",
                    "Reinforcement per unit width"),
                defaultStep(6, "Min. Steel & Spacing",
                    "As_min = 0.0018 * b * d (for fy=420 MPa); s_max = min(3h, 450mm)",
                    "$designCode Shrinkage & Temperature",
                    "Minimum reinforcement for shrinkage"),
                defaultStep(7, "Shear Check",
                    "Vu = wu * Ly / 2 (one-way) ; Vc = 0.17*sqrt(f'c)*b*d",
                    "$designCode One-Way Shear",
                    "Concrete shear capacity check"),
                defaultStep(8, "Deflection Check",
                    "delta = L / (20 to 30) typical limits",
                    "$designCode Deflection Limits",
                    "Span-to-depth ratio check")
            )
            ReportType.FOOTING -> listOf(
                defaultStep(1, "Bearing Pressure Check",
                    "q = P / A <= q_all (allowable soil pressure)",
                    "$designCode Bearing Capacity",
                    "Soil pressure verification"),
                defaultStep(2, "Footing Dimensions",
                    "A_required = P / q_all ; B x L dimensions",
                    "$designCode Dimensioning",
                    "Required plan area"),
                defaultStep(3, "Net Upward Pressure",
                    "qu = (P/A) - gamma_c * tf (net soil pressure)",
                    "$designCode Net Pressure",
                    "Net pressure for bending calculation"),
                defaultStep(4, "Cantilever Moment",
                    "Mu = qu * (L_col/2)^2 * B (one-way bending)",
                    "$designCode Bending in Footing",
                    "Critical section at column face"),
                defaultStep(5, "Footing Reinforcement",
                    "As = Mu / (phi * fy * (df - a/2))",
                    "$designCode Footing Flexure",
                    "phi = 0.9 for footing flexure"),
                defaultStep(6, "Shear Check (One-Way)",
                    "Vu = qu * B * (L - L_col) ; Vc = 0.17*sqrt(f'c)*B*d",
                    "$designCode Footing Shear",
                    "Critical at distance d from column face"),
                defaultStep(7, "Punching Shear Check",
                    "Vu = Pu - qu * (b_col+2d)^2 ; Vc = 0.33*sqrt(f'c)*bo*d",
                    "$designCode Two-Way Shear",
                    "Critical perimeter at d/2 from column"),
                defaultStep(8, "Development Length",
                    "Ld = (0.02 * db * fy) / sqrt(f'c) per code",
                    "$designCode Development",
                    "Bar development in footing")
            )
            ReportType.TANK -> listOf(
                defaultStep(1, "Hydrostatic Pressure",
                    "p = gamma_w * H (at base of wall)", "$designCode Liquid Pressure",
                    "Maximum water pressure at base"),
                defaultStep(2, "Wall Moment",
                    "M = (1/6) * gamma_w * H^3 (cantilever wall)",
                    "$designCode Wall Bending",
                    "Design moment at wall base"),
                defaultStep(3, "Wall Reinforcement",
                    "As = M / (phi * fy * (d - a/2)) per meter",
                    "$designCode Wall Flexure",
                    "Vertical reinforcement for bending"),
                defaultStep(4, "Crack Width Control",
                    "wk = 3 * epsilon_s * (d - c) / (1 + 2*(d-c)/(h-d))",
                    "$designCode Serviceability",
                    "Max crack width = 0.2mm (water-retaining)"),
                defaultStep(5, "Base Slab Design",
                    "M_base = wu * L^2 / 8 or cantilever moment",
                    "$designCode Base Design",
                    "Base slab bending from soil/water pressure"),
                defaultStep(6, "Waterproofing Requirements",
                    "Min. cover = 40mm ; wk <= 0.2mm",
                    "$designCode Durability",
                    "Enhanced durability for water-retaining")
            )
            ReportType.RETAINING_WALL -> listOf(
                defaultStep(1, "Active Earth Pressure Coefficient",
                    "Ka = (1 - sin(phi)) / (1 + sin(phi)) (Rankine)",
                    "$designCode Lateral Earth Pressure",
                    "Active pressure coefficient"),
                defaultStep(2, "Total Active Force",
                    "Pa = 0.5 * Ka * gamma * H^2 + Ka * q * H",
                    "$designCode Earth Force",
                    "Total lateral force including surcharge"),
                defaultStep(3, "Overturning Stability",
                    "FS_OT = Sum(Mresist) / Sum(Moverturn) >= 2.0",
                    "$designCode Stability Requirements",
                    "Factor of safety against overturning"),
                defaultStep(4, "Sliding Stability",
                    "FS_SL = (mu * W) / Pa >= 1.5",
                    "$designCode Sliding Resistance",
                    "Factor of safety against sliding"),
                defaultStep(5, "Bearing Pressure",
                    "q_max = (W/B)(1 + 6e/B) <= q_all",
                    "$designCode Bearing Check",
                    "Maximum soil pressure under toe"),
                defaultStep(6, "Stem Design",
                    "M_stem = Pa * H/3 at base ; As = M / (phi*fy*d)",
                    "$designCode Stem Reinforcement",
                    "Main vertical reinforcement in stem"),
                defaultStep(7, "Heel & Toe Design",
                    "M_heel = w_net * L_heel^2 / 2",
                    "$designCode Base Design",
                    "Heel slab as cantilever"),
                defaultStep(8, "Shear Key Design",
                    "V_key = Pa_passive - V_active",
                    "$designCode Shear Key",
                    "Passive resistance from shear key")
            )
            // No canned derivation for stairs. The stair engine writes its own steps with this run's
            // substituted numbers (geometry, wu, Mu with the coefficient it actually used, As provided),
            // and the page shows the same list. A run that produced no steps - a refusal, or a case the
            // page does not design - prints no methodology section rather than a generic one that
            // belongs to no run. The old list here printed "Mu = wu*L^2/10 (fixed ends) or L^2/8" under
            // a result it did not produce.
            ReportType.STAIR -> emptyList()
            ReportType.STEEL -> listOf(
                defaultStep(1, "Section Classification",
                    "Check flange/web slenderness (compact/noncompact/slender)",
                    "AISC 360 Table B4.1b",
                    "Section classification for local buckling"),
                defaultStep(2, "Flexural Strength",
                    "Mn = Mp (compact) ; Mn = Fy*Zx (plastic)",
                    "AISC 360 Ch. F",
                    "phi = 0.9 for flexure"),
                defaultStep(3, "Shear Strength",
                    "Vn = 0.6*Fy*Aw*Cv (web shear)",
                    "AISC 360 Ch. G",
                    "phi = 1.0 for shear"),
                defaultStep(4, "Compression Strength",
                    "Pn = Fcr * Ag ; Fcr = min(Fy, Fe) based on KL/r",
                    "AISC 360 Ch. E",
                    "phi = 0.9 for compression"),
                defaultStep(5, "Combined Forces",
                    "Pu/(phi*Pn) + Mu/(phi*Mn) <= 1.0",
                    "AISC 360 H1-1",
                    "Interaction equation for combined loading"),
                defaultStep(6, "Lateral-Torsional Buckling",
                    "Lp < Lb < Lr (inelastic LTB region)",
                    "AISC 360 F2",
                    "Unbraced length check for beams"),
                defaultStep(7, "Connection Design",
                    "Based on bolt/weld capacity and eccentricity",
                    "AISC 360 Ch. J",
                    "Connection verification")
            )
            ReportType.FRAME_ANALYSIS -> listOf(
                defaultStep(1, "Assembly of Global Stiffness Matrix",
                    "[K] = sum of [Ke] for each member in global coordinates",
                    "Matrix Stiffness Method",
                    "Global stiffness matrix assembly"),
                defaultStep(2, "Load Vector Assembly",
                    "{F} = [T]^T * {fe} (transform member loads to global)",
                    "Equivalent Nodal Loads",
                    "Fixed-end forces + direct nodal loads"),
                defaultStep(3, "Solution of Equations",
                    "{U} = [K]^-1 * {F}", "Gauss Elimination / LU Decomposition",
                    "Displacement at all nodes"),
                defaultStep(4, "Member End Forces",
                    "{fe} = [ke]*{ue} + {fe_fixed} (member forces in local coords)",
                    "Element Force Recovery",
                    "Axial, shear, moment at each end"),
                defaultStep(5, "Bending Moment Diagram",
                    "M(x) = M_end + V*x - w*x^2/2",
                    "Equilibrium Equations",
                    "Moment distribution along each member"),
                defaultStep(6, "Shear Force Diagram",
                    "V(x) = V_end - w*x",
                    "Equilibrium Equations",
                    "Shear distribution along each member")
            )
            ReportType.SEISMIC -> listOf(
                defaultStep(1, "Design Spectral Acceleration",
                    "SDS = (2/3) * Sa (design spectral acceleration)",
                    "Building Code Seismic Provisions",
                    "Site-adjusted spectral acceleration"),
                defaultStep(2, "Seismic Response Coefficient",
                    "Cs = SDS / (R/I)", "Equivalent Lateral Force Procedure",
                    "R = Response modification factor"),
                defaultStep(3, "Base Shear",
                    "V = Cs * W", "ELF Method",
                    "Total design base shear force"),
                defaultStep(4, "Vertical Distribution",
                    "Fx = V * (wi * hi^k) / sum(wj * hj^k)",
                    "Force Distribution",
                    "Lateral force at each floor level"),
                defaultStep(5, "Story Drift Check",
                    "delta <= 2.0% * hs (for occupancy category II)",
                    "Drift Limitation",
                    "Inter-story drift verification")
            )
            else -> listOf(
                defaultStep(1, "Design Parameters",
                    "Verify all input parameters per code requirements",
                    designCode,
                    "Parameter verification")
            )
        }
    }

    private fun addResultsSection(document: Document, results: Map<String, String>, heading: String) {
        document.add(sectionTitle(heading))
        document.add(separator())

        // Some reports print every number in section 1 and the steps in section 2 and pass no results.
        // An empty heading reads as missing data, so say where the numbers are.
        if (results.isEmpty()) {
            document.add(Paragraph("The calculated results are listed in section 1 (Design Parameters) and in the calculation steps of section 2."))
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
            // A verdict that says only "UNSAFE" makes the reader hunt the table for which row failed, and a reader who
            // does not hunt reads the pass lines above it. The band names every failed row and, where the check carries
            // one, the engine's sentence for it, so the verdict itself is the finding.
            "FAIL" -> {
                val failed = safetyChecks.filter { !it.passed && !it.notAssessed && !it.informational }
                val named = failed.joinToString("; ") { c ->
                    val why = checkReasonText(c.reason.orEmpty())
                    if (why.isBlank()) c.name else c.name + " - " + why
                }
                val lead = "STATUS: " + (if (assessmentPending) "FAIL" else "UNSAFE") + " - " +
                    (if (failed.size == 1) "1 check failed: " else failed.size.toString() + " checks failed: ") +
                    named + "."
                if (assessmentPending) lead + " Other required checks did not run; each one gives its reason below."
                else lead + " Design Review Required."
            }
            // Two different situations shared one sentence, so the band read the same whether a check never ran or every
            // check ran and only the standing basis hedge kept the result unconfirmed - which taught a reader to skip the
            // one case that matters. The band now says which of the two it is, and names the checks that did not run.
            "PENDING" -> {
                val didNotRun = safetyChecks.filter { it.notAssessed }.map { it.name }
                if (didNotRun.isNotEmpty())
                    "STATUS: PRELIMINARY - SOME CHECKS DID NOT RUN (" + didNotRun.joinToString(", ") +
                        "). The overall result is not confirmed; each of those checks gives its reason below."
                else
                    "STATUS: PRELIMINARY - EVERY CHECK RAN; THE BASIS IS NOT YET AUDITED. The overall result is not confirmed: the constants and demand model behind these checks are not yet audited, and the checks below are shown as calculated."
            }
            "SAFE" -> "STATUS: SAFE - Design Complies with Code"
            else -> "STATUS: UNSAFE - Design Review Required"
        }

    /** Whether the report carries a Safety Verification section at all. A page with no checks carries none. */
    internal fun printsSafetySection(safetyChecks: List<SafetyCheck>): Boolean = safetyChecks.isNotEmpty()

    /** The Status cell's word. A check that did not run is its own state: never a pass, never a failure. */
    internal fun safetyStatusLabel(check: SafetyCheck): String =
        if (check.informational) "INFO" else if (check.notAssessed) "DID NOT RUN" else if (check.passed) "PASS" else "FAIL"

    /**
     * The Reason cell's text. A check that did not run must say why; an assessed row prints the engine's sentence when
     * it has one (a failed row's own explanation, such as the refusal that decides a bar placement row) and an empty
     * cell when it has none, so an assessed row never invents a reason it was not given. The empty cell is the point:
     * a dash is a value a reader can take for content, where a blank says the column has nothing to say.
     */
    internal fun safetyReasonLabel(check: SafetyCheck): String =
        checkReasonText(check.reason.orEmpty()).ifBlank {
            if (check.notAssessed) NO_REASON_RECORDED else ""
        }

    /**
     * The limit cell as printed. A minimum-type row carries its direction in the cell, so the number cannot
     * be read as a ceiling and "0.23 | >= 0.21 PASS" is not an arithmetic contradiction. A capacity row
     * keeps the bare number under the "Limit" header.
     */
    internal fun limitCellText(check: SafetyCheck): String =
        if (check.limit.isNaN() || check.limit.isInfinite()) "---"
        else check.direction.symbol + String.format(Locale.US, "%.2f", check.limit)

    private fun addSafetyChecks(document: Document, safetyChecks: List<SafetyCheck>, isSafe: Boolean, assessmentPending: Boolean = false, heading: String) {
        // A report with no checks has no safety section: no heading, no verdict banner, no line explaining what was
        // not assessed. The section either carries checks or it does not exist - a banner over an empty table is a
        // claim nothing produced, and a sentence about what was not assessed is still a hedge on a filed sheet.
        if (!printsSafetySection(safetyChecks)) return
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
            val table = Table(UnitValue.createPercentArray(floatArrayOf(29f, 14f, 14f, 8f, 15f, 20f))).useAllAvailableWidth()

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
            table.addHeaderCell(headerCell("Reason"))

            // Data Rows
            safetyChecks.forEachIndexed { i, check ->
                val bg = if (i % 2 == 0) null else ROW_ALT
                val nameCell = dataCell(check.name, 9f, false, bg, TextAlignment.LEFT)
                if (!check.reference.isNullOrBlank()) {
                    nameCell.add(Paragraph().add(text(check.reference, createPdfFont(), 7f, SECONDARY))
                        .setTextAlignment(TextAlignment.LEFT))
                }
                table.addCell(nameCell)

                // A check that did not run compared nothing, so it prints no numbers: the engine's 0.00 / 0.00 flag
                // beside DID NOT RUN would read as a comparison that was made.
                val calcStr = if (check.notAssessed || check.calculated.isNaN() || check.calculated.isInfinite()) "---"
                else String.format(Locale.US, "%.2f", check.calculated)
                table.addCell(dataCell(calcStr, 9f, false, bg))

                val limitStr = limitCellText(check)
                table.addCell(dataCell(limitStr, 9f, false, bg))

                table.addCell(dataCell(check.unit, 8f, false, bg))

                // A check that did not run is its own state, not a failed one: it says so and gives its reason.
                val statusStr = safetyStatusLabel(check)
                val statusClr = if (check.informational) SECONDARY else if (check.notAssessed) WARNING else if (check.passed) SUCCESS else ERROR
                val statusCell = Cell().setPadding(4f)
                    .add(Paragraph().add(text(statusStr, createBoldFont(), 9f, statusClr))
                        .setTextAlignment(TextAlignment.CENTER))
                if (bg != null) statusCell.setBackgroundColor(bg)
                table.addCell(statusCell)

                // The engine's own sentence for why the check did not run. Assessed rows leave the column empty of claim.
                table.addCell(dataCell(safetyReasonLabel(check), 8f, false, bg, TextAlignment.LEFT))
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

    /** The engine's own design notes (for example "Exposure requires min cement = 300 kg/m3"): what the procedure
     *  adjusted and why. Real content, printed unnumbered under the results, so a page with no checks still carries
     *  the facts its calculation produced. */
    private fun addDesignNotes(document: Document, notes: List<String>) {
        if (notes.isEmpty()) return
        document.add(Paragraph().add(text("Design Notes", createBoldFont(), 10f, PRIMARY)))
        notes.forEach { n ->
            document.add(Paragraph().add(text(n, createPdfFont(), 9f, PRIMARY)))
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

    /** The end connection's notes - the same list the member card prints under its connection verdict. Its own
     *  section so the connection's warnings are not read as the validator's findings about the member. */
    private fun addConnectionNotes(document: Document, notes: List<String>) {
        if (notes.isEmpty()) return
        document.add(Paragraph().add(text("Connection notes", createBoldFont(), 10f, DeviceRgb(180, 83, 9))))
        notes.forEach { n ->
            document.add(Paragraph().add(text(n, createPdfFont(), 9f, PRIMARY)))
        }
        document.add(emptyLine())
    }

    private fun addBbsSection(document: Document, rows: List<BbsRow>, sectionNumber: Int, incompleteReview: Boolean = false, bbsNotes: List<String> = emptyList()) {
        if (rows.isEmpty()) return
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

    private fun addDrawingSection(document: Document, bitmap: Bitmap?, title: String, diagnostic: Boolean = false, heading: String) {
        document.add(sectionTitle(if (diagnostic) "Captured Screen Review" else heading))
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
        // A signature line with nothing under it is worse than a placeholder: there is nothing there to read at all.
        table.addCell(signatureCell("Prepared by (Inspector)", config.engineerName.ifBlank { "[ engineer not set ]" }))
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
     * @param reportType Type of structural element being designed
     * @param title Report title (e.g., "Reinforced Concrete Beam Design Report")
     * @param subtitle Subtitle line
     * @param designCode Design code name (e.g., "ACI 318-19")
     * @param inputs Map of design input parameters
     * @param results Map of design result values
     * @param safetyChecks List of safety verification checks
     * @param isSafe Overall design safety status
     * @param drawingBitmap Optional engineering drawing bitmap
     * @param calculationSteps Optional detailed calculation steps (if empty, defaults are used)
     * @param config Report configuration (project name, date, etc.)
     * @param outputPath Absolute path for output PDF file
     * @return Generated File or null on failure
     */
    /**
     * The inventory reading's three figures, carried as results-map keys so the reporter's signature does not ripple
     * through every caller. Declared here, next to the reader, so a caller cannot mistype one end of a string pair.
     *
     * The block is all-or-nothing: none of the three means no inventory was entered and nothing prints, which is the
     * normal case for most reports; one or two of the three is a caller bug and the report says so rather than
     * printing a partial reading, because a sheet carrying two of three figures reads as though the third were zero.
     */
    object InventoryKeys {
        const val ADDITIONAL_BARS = "inventory.additionalBarsNeeded"
        const val ADDITIONAL_WEIGHT = "inventory.additionalWeightTon"
        const val WASTE_PERCENT = "inventory.wastePercent"
        /** Optional: present only when a price was entered for the stock the analysis used. */
        const val ADDITIONAL_COST = "inventory.additionalCost"

        val required = listOf(ADDITIONAL_BARS, ADDITIONAL_WEIGHT, WASTE_PERCENT)
    }

    /**
     * The inventory reading, printed after the design results and only when the caller supplied one.
     *
     * Writes nothing when there was nothing to write. A partial set of the three required figures throws instead of
     * printing: a half reading on a sheet that leaves the office is worse than no report, and an error message printed
     * on paper is a liability rather than a guard.
     */
    /**
     * The rows the inventory reading prints, or none.
     *
     * Split out of [addInventoryReading] so the all-or-nothing rule is testable without a PDF. The guard is the
     * reason this block exists, and a guard that can only be reached by building a document is a guard nothing
     * exercises. Empty when no inventory was entered, which is the normal case for most reports; a partial set of the
     * three required figures throws, naming the ones that are missing.
     */
    internal fun inventoryRows(results: Map<String, String>): List<Pair<String, String>> {
        val present = InventoryKeys.required.filter { results.containsKey(it) }
        if (present.isEmpty()) return emptyList()
        if (present.size != InventoryKeys.required.size) {
            // A hard failure, not a printed notice: this sheet leaves the office, so a half reading must not exist on
            // paper at all. The caller surfaces this as an export failure on screen, which is where a caller bug
            // belongs. Naming the missing keys is what makes it fixable.
            val missing = InventoryKeys.required - present.toSet()
            throw IllegalStateException(
                "Inventory reading is incomplete: the report was given ${present.size} of " +
                    "${InventoryKeys.required.size} figures and is missing ${missing.joinToString(", ")}. " +
                    "No report is written from a partial reading."
            )
        }
        return listOf(
            "Additional bars needed" to results.getValue(InventoryKeys.ADDITIONAL_BARS),
            "Additional weight to buy (t)" to results.getValue(InventoryKeys.ADDITIONAL_WEIGHT),
            "Waste (%)" to results.getValue(InventoryKeys.WASTE_PERCENT)
        ) + listOfNotNull(
            results[InventoryKeys.ADDITIONAL_COST]?.let { "Additional cost" to it }
        )
    }

    /**
     * The inventory reading, printed after the design results and only when the caller supplied one.
     *
     * Writes nothing when there was nothing to write. What a partial reading does is [inventoryRows]'s rule, and it
     * throws before this function touches the document.
     */
    private fun addInventoryReading(document: Document, results: Map<String, String>, sections: SectionCounter) {
        val rows = inventoryRows(results)
        if (rows.isEmpty()) return
        document.add(sectionTitle(sections.label("Inventory Reading")))
        val table = Table(UnitValue.createPercentArray(floatArrayOf(0.62f, 0.38f))).useAllAvailableWidth()
        for ((label, value) in rows) {
            table.addCell(labelCell(label))
            table.addCell(valueCell(value))
        }
        document.add(table)
        if (!results.containsKey(InventoryKeys.ADDITIONAL_COST)) {
            document.add(Paragraph("No price was entered for the stock this analysis used, so no cost is shown."))
        }
    }

    fun generateReport(
        reportType: ReportType,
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
        /** The fixed per-report-type derivation, OFF unless a caller asks for it: a report whose engine wrote no
         *  steps prints no calculation methodology rather than a generic list the engine never executed. */
        defaultCalculationSteps: Boolean = false,
        /** Steps the engine wrote as text lines, printed under the methodology heading as text. Distinct
         *  from [calculationSteps] on purpose: a text line has no formula/value split to fill a step row. */
        calculationNotes: List<String> = emptyList(),
        bbsRows: List<BbsRow> = emptyList(),
        boqRows: List<BoqRow> = emptyList(),
        config: ReportConfig = ReportConfig(),
        outputPath: String
    ): File? {
        return try {
            val (pdfDoc, document, _) = createDocument(outputPath)

            // Add page numbers
            addPageNumbers(pdfDoc)

            // 1. Cover Page
            addCoverPage(document, config, title, subtitle, designCode)
            document.add(AreaBreak())  // New page

            // Design Parameters
            val sections = SectionCounter()
            addDesignParameters(document, inputs, sections.label("Design Parameters"))

            // Calculation Methodology, or the scope notice that replaces it on an incomplete review
            if (config.incompleteReview) {
                document.add(sectionTitle(sections.label("Calculation Scope - Incomplete Review")))
                document.add(Paragraph("Legacy engine results are not verified to the selected reference edition. No design compliance or construction detailing is issued."))
            } else {
                addCalculationMethodology(document, designCode, reportType, calculationSteps,
                    defaultCalculationSteps, calculationNotes,
                    sections)
            }

            // Results
            addResultsSection(document, results, sections.label("Design Results"))

            // The inventory reading, when the caller supplied one: after the results, because it is a reading of the
            // design and not a design result of its own.
            addInventoryReading(document, results, sections)

            // Input warnings sit with the numbers they are about, not in a note at the back.
            addInputWarnings(document, config.inputWarnings)

            // The engine's design notes belong with the results too.
            addDesignNotes(document, config.designNotes)

            // The validator's findings sit next to them, in their own section: they are about the result the
            // numbers above describe, not about the inputs, and merging the two would make one list read as both.
            addDesignWarnings(document, config.designWarnings)

            // The end connection's notes sit under the results they qualify, in their own section: they belong to the
            // connection the member carries, not to the member's own checks above.
            addConnectionNotes(document, config.connectionNotes)

            // Safety Checks
            if (config.incompleteReview) {
                val statusNumber = sections.take()
                document.add(sectionTitle("$statusNumber. Engineering Status: NOT ISSUED"))
                document.add(Paragraph("Required design, serviceability and detailing checks remain incomplete. Engine PASS/FAIL is not engineering approval."))
                // A real failed check must never disappear behind the incomplete label: list the checks with the UNSAFE banner.
                if (safetyChecks.any { !it.passed && !it.notAssessed && !it.informational }) {
                    addSafetyChecks(document, safetyChecks, false, false, "$statusNumber.1 Failed Safety Checks")
                }
            } else {
                // A section that will not be printed does not take a number.
                val safetyHeading = if (printsSafetySection(safetyChecks)) sections.label("Safety Verification") else ""
                addSafetyChecks(document, safetyChecks, isSafe, config.assessmentPending, safetyHeading)
            }

            // Engineering Drawing
            if (drawingBitmap != null) {
                document.add(AreaBreak())
            }
            if (config.incompleteReview) {
                document.add(sectionTitle("${sections.take()}. Construction Drawing: NOT ISSUED"))
                document.add(Paragraph("No adopted reinforcement geometry has been verified. No construction design is issued."))
                if(config.includeDiagnosticDrawing && drawingBitmap != null) {
                    document.add(Paragraph("Captured screen review only. Unverified geometry and reinforcement, not for fabrication or construction."))
                    // A capture for review, not a numbered section of the report: it prints its own title, and taking a
                    // number here would leave a gap on the page for a section that was never written.
                    addDrawingSection(document,drawingBitmap,"Captured screen review - NOT FOR CONSTRUCTION",diagnostic=true,
                        heading = "Captured Screen Review")
                }
            } else {
                // The drawing section prints its heading even with no image, so it always takes a number.
                addDrawingSection(
                    document, drawingBitmap, "$title - Engineering Detail",
                    heading = sections.label("Engineering Drawing")
                )
            }

            // Bar Bending Schedule
            addBbsSection(
                document, bbsRows,
                if (bbsRows.isEmpty()) 0 else sections.take(),
                config.incompleteReview, config.bbsNotes
            )

            // Keep the diagnostic capture and quantity table as separate readable pages.
            if(config.includeDiagnosticDrawing && drawingBitmap != null && boqRows.isNotEmpty()) document.add(AreaBreak())
            // Bill of Quantities
            addBoqSection(
                document, boqRows, config.incompleteReview,
                if (boqRows.isEmpty()) 0 else sections.take()
            )

            // Site Photographs (optional)
            addPhotoGallery(document, photos)

            // Approval & Signature (optional)
            if (config.showSignature && !config.incompleteReview) {
                addSignatureBlock(document, config)
            }

            // 9. Footer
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
        designType: String,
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
        designNotes: List<String> = emptyList(),
        /** Input-consistency warnings printed with the results (the same text the screen shows). */
        inputWarnings: List<String> = emptyList(),
        /** The validator's findings printed with the results (the same text the screen shows), contradictions first. */
        designWarnings: List<String> = emptyList(),
        /** The end connection's notes printed with the results (the same text the screen shows). */
        connectionNotes: List<String> = emptyList(),
        incompleteReview: Boolean = false,
        includeDiagnosticDrawing: Boolean = false,
        assessmentPending: Boolean = false,
        /** The fixed per-report-type derivation, OFF unless a caller asks for it: a report whose engine wrote no
         *  steps prints no methodology section rather than a canned list that belongs to no run. */
        defaultCalculationSteps: Boolean = false,
        /** Steps the engine wrote as text lines, printed under the methodology heading as text. Distinct
         *  from [calculationSteps] on purpose: a text line has no formula/value split to fill a step row. */
        calculationNotes: List<String> = emptyList()
    ): File? {
        val convertedChecks = safetyChecks.map {
            SafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, it.reference, it.notAssessed, it.informational, reason = it.reason, direction = it.direction)
        }

        // Determine report type from designType string
        val reportType = when {
            designType.contains("Beam", true) -> ReportType.BEAM
            designType.contains("Column", true) -> ReportType.COLUMN
            designType.contains("Slab", true) -> ReportType.SLAB
            designType.contains("Footing", true) -> ReportType.FOOTING
            designType.contains("Tank", true) -> ReportType.TANK
            designType.contains("Retaining", true) -> ReportType.RETAINING_WALL
            designType.contains("Stair", true) -> ReportType.STAIR
            designType.contains("Steel", true) -> ReportType.STEEL
            designType.contains("Frame", true) -> ReportType.FRAME_ANALYSIS
            designType.contains("Seismic", true) -> ReportType.SEISMIC
            else -> ReportType.GENERIC
        }

        // Extract design code from inputs if available
        val defaultCode = "Not specified"
        val codeStr = inputs["Selected Reference Basis"] ?: inputs["Design Code"]
            ?: defaultCode

        return generateReport(
            reportType = reportType,
            title = titleEn,
            subtitle = subtitle,
            designCode = codeStr,
            inputs = inputs,
            results = results,
            safetyChecks = convertedChecks,
            isSafe = isSafe,
            drawingBitmap = drawingBitmap,
            calculationSteps = calculationSteps,
            defaultCalculationSteps = defaultCalculationSteps,
            calculationNotes = calculationNotes,
            bbsRows = bbsRows,
            boqRows = boqRows,
            config = ReportConfig(incompleteReview = incompleteReview, includeDiagnosticDrawing=includeDiagnosticDrawing, assessmentPending = assessmentPending, bbsNotes = bbsNotes, inputWarnings = inputWarnings, designNotes = designNotes, designWarnings = designWarnings, connectionNotes = connectionNotes),
            outputPath = outputPath
        )
    }

    // ==================== Page Number Handler ====================

    private fun addPageNumbers(pdfDoc: PdfDocument) {
        val font = try {
            com.civileg.app.utils.SheetFonts.font(false)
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
