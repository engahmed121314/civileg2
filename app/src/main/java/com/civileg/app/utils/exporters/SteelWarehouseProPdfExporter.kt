package com.civileg.app.utils.exporters

import android.content.Context
import android.graphics.Bitmap
import com.civileg.app.domain.entities.*
import com.civileg.app.shared.reporting.PdfDrawingGenerator
import com.itextpdf.io.image.ImageDataFactory
import com.itextpdf.kernel.colors.ColorConstants
import com.itextpdf.kernel.colors.DeviceRgb
import com.itextpdf.kernel.font.PdfFont
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.io.font.constants.StandardFonts
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfWriter
import com.itextpdf.kernel.pdf.canvas.draw.SolidLine
import com.itextpdf.layout.Document
import com.itextpdf.layout.borders.SolidBorder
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
 * Professional English PDF Exporter for Steel Warehouse Projects
 */
class SteelWarehouseProPdfExporter(private val context: Context) {

    private val PRIMARY = DeviceRgb(21, 101, 192)
    private val SUCCESS = DeviceRgb(46, 125, 50)
    private val ERROR = DeviceRgb(198, 40, 40)
    private val HEADER_BG = DeviceRgb(33, 37, 41)
    private val LIGHT_BLUE = DeviceRgb(227, 242, 253)
    private val ROW_ALT = DeviceRgb(248, 249, 250)
    private val WHITE = DeviceRgb(255, 255, 255)
    private val NOT_ASSESSED_GRAY = DeviceRgb(128, 128, 128)
    private val MUTED = NOT_ASSESSED_GRAY

    private fun helvetica(bold: Boolean = false): PdfFont = PdfFontFactory.createFont(
        if (bold) StandardFonts.HELVETICA_BOLD else StandardFonts.HELVETICA
    )

    private fun headerCell(text: String): Cell {
        return Cell().setPadding(5f).setBackgroundColor(HEADER_BG)
            .add(Paragraph(text).setFont(helvetica(true)).setFontSize(8f).setFontColor(WHITE).setTextAlignment(TextAlignment.CENTER))
    }

    private fun dataCell(text: String, bold: Boolean = false, bg: DeviceRgb? = null, color: DeviceRgb? = null): Cell {
        val p = Paragraph(text).setFont(helvetica(bold)).setFontSize(8f).setTextAlignment(TextAlignment.CENTER)
        color?.let { p.setFontColor(it) }
        val cell = Cell().setPadding(3f).add(p)
        bg?.let { cell.setBackgroundColor(it) }
        return cell
    }

    private fun Double.fmt(decimals: Int = 2): String = String.format(Locale.US, "%.${decimals}f", this)

    fun exportToDownload(
        inputs: SteelWarehouseInputs,
        result: SteelWarehouseAnalysisResult,
        clientName: String,
        projectName: String,
        drawingBitmap: Bitmap? = null
    ): File {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Steel_Warehouse_Report_${timestamp}.pdf"
        val outputDir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = File(outputDir, fileName)

        val writer = PdfWriter(FileOutputStream(file))
        val pdf = PdfDocument(writer)
        val document = Document(pdf)
        document.setMargins(30f, 30f, 30f, 30f)

        // 1. Cover
        addCoverPage(document, inputs, result, clientName, projectName)
        // No page break here: the cover block and the summary are each about a third of a page, and a
        // forced break left page 2 mostly blank.
        document.add(Paragraph("\n"))

        // 2. Summary & Analysis
        addProjectSummary(document, inputs, result)
        document.add(AreaBreak())

        // 3. Drawings
        addDrawingsPage(document, inputs, result, drawingBitmap)
        document.add(AreaBreak())

        // 4. Schedules
        addMemberSchedule(document, inputs, result)
        addBracingSection(document, result)
        addConnectionSchedule(document, result)
        
        // 5. BOQ & Cost
        addMaterialTakeoff(document, result, inputs)
        
        addTitleBlock(document, clientName, projectName, inputs)

        document.close()
        return file
    }

    private fun addCoverPage(document: Document, inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult, client: String, project: String) {
        val banner = Table(UnitValue.createPercentArray(floatArrayOf(100f))).useAllAvailableWidth()
        banner.addCell(Cell().setPadding(20f).setBackgroundColor(PRIMARY).setBorder(null)
            .add(Paragraph("STRUCTURAL DESIGN & ANALYSIS REPORT").setFont(helvetica(true)).setFontSize(20f).setFontColor(WHITE).setTextAlignment(TextAlignment.CENTER))
            .add(Paragraph("INDUSTRIAL STEEL WAREHOUSE SYSTEM").setFont(helvetica()).setFontSize(14f).setFontColor(WHITE).setTextAlignment(TextAlignment.CENTER)))
        document.add(banner)

        document.add(Paragraph("\n"))

        val info = Table(UnitValue.createPercentArray(floatArrayOf(40f, 60f))).useAllAvailableWidth()
        fun addRow(l: String, v: String) {
            info.addCell(Cell().add(Paragraph(l).setBold().setFontSize(10f)).setPadding(5f).setBackgroundColor(LIGHT_BLUE))
            info.addCell(Cell().add(Paragraph(v).setFontSize(10f)).setPadding(5f))
        }
        addRow("Project Name", project)
        addRow("Client Name", client)
        run {
            val sel = result.resultsByCode
            val ref = when (sel) {
                com.civileg.app.domain.entities.DesignCode.ECP.displayName -> "steel reference ECP 205 LRFD 2008 (tension and slenderness of bracing only)"
                com.civileg.app.domain.entities.DesignCode.ACI.displayName -> "steel reference AISC 360-10 (14th ed. Manual) D2 (bracing tension only)"
                else -> "no sourced steel code text: code checks not computed"
            }
            addRow("Design Code", "$sel, $ref")
        }
        addRow("Span / Length", "${inputs.span.fmt()}m / ${inputs.length.fmt()}m")
        addRow("Eave / Ridge Height", "${inputs.eaveHeight.fmt()}m / ${inputs.ridgeHeight.fmt()}m")
        addRow("Report Date", SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date()))
        document.add(info)

        // safetyStatus currently reflects the deflection check only (see CalculatorEngine);
        // member capacity is not confirmed, so a pass must not read as an overall approval.
        val statusColor = if (result.safetyStatus) DeviceRgb(239, 108, 0) else ERROR
        document.add(Paragraph("\n"))
        document.add(Paragraph(if (result.safetyStatus) "STATUS: PRELIMINARY - deflection check passes; member capacity not computed" else "STATUS: REVIEW REQUIRED")
            .setFont(helvetica(true)).setFontSize(12f).setFontColor(statusColor).setTextAlignment(TextAlignment.CENTER)
            .setPadding(10f).setBorder(SolidBorder(statusColor, 1f)))
    }

    private fun addProjectSummary(document: Document, inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult) {
        document.add(Paragraph("Design Summary & Parameters").setFontSize(14f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(1f)).setMarginBottom(10f))

        val data = Table(UnitValue.createPercentArray(floatArrayOf(50f, 50f))).useAllAvailableWidth()
        data.addCell(dataCell("Total Steel Weight", true, LIGHT_BLUE)).addCell(dataCell("${result.totalWeight.fmt(1)} Tons"))
        data.addCell(dataCell("Weight per Area", true)).addCell(dataCell("${result.weightPerM2.fmt(1)} kg/m\u00B2"))
        data.addCell(dataCell("Total Cladding Area", true, LIGHT_BLUE)).addCell(dataCell("${result.totalCladdingArea.fmt(1)} m\u00B2"))
        data.addCell(dataCell("Estimated Total Cost", true)).addCell(dataCell("NOT ISSUED (no verified price source)", true, null, MUTED))
        document.add(data)
        
        result.footingPreliminary?.let { f ->
            val txt = if (f.issued) "PRELIMINARY column footing plan: ${f.squareSideMm.toInt()} x ${f.squareSideMm.toInt()} mm (service load ${f.serviceLoadPerColumnKn.fmt(1)} kN per column incl. steel self-weight, allowable bearing ${f.allowableBearingKnM2.fmt(0)} kN/m2 as entered, gravity only). Wind uplift, horizontal thrust, overturning, sliding, thickness and reinforcement: NOT ASSESSED."
                      else "Footing plan: ${f.reason}"
            document.add(Paragraph(txt).setFontSize(9f).setBold())
        }
        if (result.calculationTrace.isEmpty()) {
            document.add(Paragraph("\nCalculation trace: none recorded for this design.").setFontSize(8f).setFontColor(ColorConstants.GRAY))
        } else {
            document.add(Paragraph("\nCalculation Trace:").setBold().setUnderline())
            result.calculationTrace.forEach { step ->
                document.add(Paragraph("• $step").setFontSize(8f).setFontColor(ColorConstants.GRAY))
            }
        }
    }

    private fun addDrawingsPage(
        document: Document,
        inputs: SteelWarehouseInputs,
        result: SteelWarehouseAnalysisResult,
        drawingBitmap: Bitmap? = null
    ) {
        document.add(Paragraph("Structural Engineering Sketches").setFontSize(14f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(1f)).setMarginBottom(10f))

        try {
            // Prefer the captured on-screen view (ProfessionalWarehouseDrawing) so the PDF
            // matches what the user is looking at; fall back to the independent renderer.
            val bitmap = cropToContent(drawingBitmap ?: PdfDrawingGenerator.generateWarehouseDrawing(inputs, result))
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            document.add(Image(ImageDataFactory.create(stream.toByteArray())).setAutoScale(true).setHorizontalAlignment(HorizontalAlignment.CENTER))
            
            document.add(Paragraph("\n3D Isometric Model").setBold().setTextAlignment(TextAlignment.CENTER))
            val bitmap3d = PdfDrawingGenerator.generateWarehouse3DDrawing(inputs, result)
            val stream3d = ByteArrayOutputStream()
            bitmap3d.compress(Bitmap.CompressFormat.PNG, 100, stream3d)
            document.add(Image(ImageDataFactory.create(stream3d.toByteArray())).setAutoScale(true).setHorizontalAlignment(HorizontalAlignment.CENTER))
        } catch (e: Exception) {
            document.add(Paragraph("Drawing Generation Error: ${e.message}").setFontColor(ERROR))
        }
    }

    /**
     * Removes long empty horizontal bands from a captured view (a small drawing in a tall canvas) by collapsing every run of
     * background-only rows longer than [maxGap] to [keepGap] rows. Pixels are copied unchanged; nothing is scaled or redrawn.
     */
    private fun cropToContent(input: Bitmap): Bitmap {
        // Captured views can be HARDWARE bitmaps, whose pixels cannot be read: work on a software copy.
        val src = if (input.config == Bitmap.Config.HARDWARE) (input.copy(Bitmap.Config.ARGB_8888, false) ?: return input) else input
        val w = src.width; val h = src.height
        if (w < 16 || h < 16) return src
        val bg = src.getPixel(2, 2)
        val row = IntArray(w)
        val blank = BooleanArray(h)
        for (y in 0 until h) {
            src.getPixels(row, 0, w, 0, y, w, 1)
            blank[y] = row.all { it == bg }
        }
        val maxGap = (h * 0.06f).toInt().coerceAtLeast(24)
        val keepGap = (maxGap / 3).coerceAtLeast(8)
        // Source row ranges to keep, in order.
        val keep = mutableListOf<IntArray>()
        var y = 0
        while (y < h) {
            if (!blank[y]) { val s0 = y; while (y < h && !blank[y]) y++; keep.add(intArrayOf(s0, y)); continue }
            val s0 = y; while (y < h && blank[y]) y++
            val len = y - s0
            keep.add(intArrayOf(s0, s0 + if (len > maxGap) keepGap else len))
        }
        val outH = keep.sumOf { it[1] - it[0] }
        if (outH >= h || outH < 32) return src
        val out = Bitmap.createBitmap(w, outH, Bitmap.Config.ARGB_8888)
        var oy = 0
        for (r in keep) {
            for (yy in r[0] until r[1]) { src.getPixels(row, 0, w, 0, yy, w, 1); out.setPixels(row, 0, w, 0, oy++, w, 1) }
        }
        return out
    }

    private fun addMemberSchedule(document: Document, inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult) {
        document.add(Paragraph("Steel Member Schedule").setFontSize(14f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(1f)).setMarginBottom(5f))

        val table = Table(UnitValue.createPercentArray(floatArrayOf(8f, 20f, 27f, 23f, 22f))).useAllAvailableWidth()
        table.addHeaderCell(headerCell("MARK")).addHeaderCell(headerCell("MEMBER")).addHeaderCell(headerCell("SECTION")).addHeaderCell(headerCell("QTY / COUNT")).addHeaderCell(headerCell("WEIGHT (kg)"))

        val numBays = (inputs.length / inputs.baySpacing).toInt().coerceAtLeast(1)
        val members = mutableListOf(Triple("C1", "Main Columns", result.mainFrame.columnSection), Triple("R1", "Main Rafters", result.mainFrame.rafterSection))
        result.mainFrame.floorBeamSection?.let { members.add(Triple("FB1", "Floor Beams", it)) }
        members.add(Triple("P1", "Roof Purlins", result.secondaryMembers.purlinSection))
        members.add(Triple("G1", "Side Girts", result.secondaryMembers.girtSection))
        members.add(Triple("B1", "X-Bracing System", result.secondaryMembers.bracingSection))

        members.forEachIndexed { i, m ->
            val bg = if (i % 2 != 0) ROW_ALT else null
            table.addCell(dataCell(m.first, true, bg))
            table.addCell(dataCell(m.second, false, bg))
            table.addCell(dataCell(m.third.sectionName, true, bg))
            
            val qtyText = when(m.first) {
                "C1" -> "${(numBays + 1) * 2} Units"
                "R1" -> "${(numBays + 1) * 2} Units"
                "FB1" -> "${numBays + 1} Units"
                "P1" -> "${result.secondaryMembers.purlinCount} Lines"
                "G1" -> "${(inputs.length / inputs.baySpacing).toInt() * 4} Units"
                else -> result.bracing?.takeIf { it.issued }?.let { "${it.braceCount} diagonals" } ?: "not issued"
            }
            table.addCell(dataCell(qtyText, false, bg))
            // Weights come from the design takeoff (section area x length x 7850, tons). A member without a computed weight
            // reads "not computed". No per-member capacity check backs this schedule; do not print SAFE.
            val tons = result.materialTakeoff.entries.firstOrNull { e ->
                when (m.first) { "C1" -> e.key.startsWith("Columns"); "R1" -> e.key.startsWith("Rafters"); "P1" -> e.key.startsWith("Purlins"); else -> false }
            }?.value
            val bracing = if (m.first == "B1") result.bracing?.takeIf { it.issued } else null
            if (bracing != null) table.addCell(dataCell("${bracing.totalWeightKg.fmt(0)} (geometry only)", true, bg))
            else if (tons != null) table.addCell(dataCell((tons * 1000.0).fmt(0), true, bg))
            else table.addCell(dataCell("not computed", true, bg, NOT_ASSESSED_GRAY))
        }
        document.add(table)
    }

    private fun addBracingSection(document: Document, result: SteelWarehouseAnalysisResult) {
        val b = result.bracing ?: return
        document.add(Paragraph("\nX-Bracing (B1)").setFontSize(12f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(0.5f)).setMarginBottom(5f))
        if (!b.issued) { document.add(Paragraph(b.reason ?: "NOT ISSUED").setFontSize(9f)); return }
        val american = result.resultsByCode == com.civileg.app.domain.entities.DesignCode.ACI.displayName
        val ecp = result.resultsByCode == com.civileg.app.domain.entities.DesignCode.ECP.displayName
        document.add(Paragraph(if (ecp) "Selected design code: ${result.resultsByCode}. Steel reference: ECP 205 LRFD 2008, tension yielding/fracture (3.1.1, p.3-1) and slenderness limit (Table 2.3, p.2-8) only. Load combinations, connections, bolts, block shear and frame stability are not computed." else if (american) "Selected design code: ${result.resultsByCode}. Steel reference: AISC 360-10 (14th ed. Manual), Section D2 tension yielding and rupture only (Specification p.16.1-26). Load combinations, slenderness limit, connections (J3, J4.3) and frame stability are not computed." else "Selected design code: ${result.resultsByCode}. Code-specific bracing checks (load combinations, brace slenderness limit, capacity, connections) are not computed: no sourced steel code text is available for this code. The lines below are geometry and statics only.").setFontSize(8f).setBold())
        b.lines.forEach { document.add(Paragraph(it).setFontSize(8f)) }
        try {
            val bmp = PdfDrawingGenerator.generateBracingDrawing(b)
            val st = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, st)
            document.add(Image(ImageDataFactory.create(st.toByteArray())).setAutoScale(true).setHorizontalAlignment(HorizontalAlignment.CENTER))
        } catch (e: Exception) {
            document.add(Paragraph("Bracing drawing error: ${e.message}").setFontColor(ERROR))
        }
    }

    private fun addConnectionSchedule(document: Document, result: SteelWarehouseAnalysisResult) {
        document.add(Paragraph("\nConnection, Plates & Anchor Bolt Schedule").setFontSize(12f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(0.5f)).setMarginBottom(5f))
        
        val table = Table(UnitValue.createPercentArray(floatArrayOf(25f, 40f, 15f, 20f))).useAllAvailableWidth()
        table.addHeaderCell(headerCell("COMPONENT")).addHeaderCell(headerCell("SPECIFICATIONS / DETAILING")).addHeaderCell(headerCell("UNIT")).addHeaderCell(headerCell("STATUS"))
        
        // These rows mix result values with typical placeholders and no capacity check is
        // run behind them, so none may carry PASS/SAFE.
        table.addCell(dataCell("Base Plates (PL)", true)).addCell(dataCell("Thickness: ${result.mainFrame.basePlateThickness.toInt()}mm, Grade: S355")).addCell(dataCell("mm")).addCell(dataCell("NOT ASSESSED", true, null, NOT_ASSESSED_GRAY))
        table.addCell(dataCell("Anchor Bolts", true, ROW_ALT)).addCell(dataCell("Type: M24 Grade 8.8, Qty: ${result.mainFrame.basePlateBoltsCount} per base", false, ROW_ALT)).addCell(dataCell("Nos", false, ROW_ALT)).addCell(dataCell("NOT ASSESSED", true, ROW_ALT, NOT_ASSESSED_GRAY))
        table.addCell(dataCell("End Plates (PL)")).addCell(dataCell("Thickness: 20mm, Grade: S355, High-Strength Bolted (typical, not designed)")).addCell(dataCell("mm")).addCell(dataCell("NOT ASSESSED", true, null, NOT_ASSESSED_GRAY))

        // The note is the last row of the table so it cannot be orphaned onto the next page.
        table.addCell(Cell(1, 4).setBorder(null).add(Paragraph("Connection details above are typical values, not designed against the calculated forces.").setFontSize(7f).setFontColor(ColorConstants.GRAY)))
        document.add(table)
    }

    private fun addMaterialTakeoff(document: Document, result: SteelWarehouseAnalysisResult, inputs: SteelWarehouseInputs) {
        document.add(Paragraph("\nQuantity Take-off (weights from section area x length x 7850 kg/m3)").setFontSize(12f).setBold().setFontColor(PRIMARY))
        document.add(LineSeparator(SolidLine(0.5f)).setMarginBottom(5f))

        val table = Table(UnitValue.createPercentArray(floatArrayOf(6f, 54f, 20f, 20f))).useAllAvailableWidth()
        table.addHeaderCell(headerCell("#")).addHeaderCell(headerCell("ITEM DESCRIPTION")).addHeaderCell(headerCell("QTY")).addHeaderCell(headerCell("UNIT"))
        // materialTakeoff values are TONS (CalculatorEngine).
        var idx = 1
        result.materialTakeoff.forEach { (k, v) ->
            val bg = if (idx % 2 == 0) ROW_ALT else null
            table.addCell(dataCell("${idx++}", false, bg)).addCell(dataCell("Structural Steel: $k", false, bg)).addCell(dataCell((v * 1000.0).fmt(0), false, bg)).addCell(dataCell("kg", false, bg))
        }
        table.addCell(dataCell("${idx++}")).addCell(dataCell("Roof & Wall Cladding area")).addCell(dataCell(result.totalCladdingArea.fmt(0))).addCell(dataCell("m\u00B2"))
        table.addCell(Cell(1, 2).add(Paragraph("TOTAL (columns, rafters, purlins in this take-off; bracing listed in schedule, not included)").setBold().setTextAlignment(TextAlignment.RIGHT)).setBackgroundColor(LIGHT_BLUE))
        table.addCell(dataCell((result.materialTakeoff.values.sum() * 1000.0).fmt(0), true, LIGHT_BLUE)).addCell(dataCell("kg", true, LIGHT_BLUE))
        document.add(table)
        document.add(Paragraph("Cost: NOT ISSUED. No verified, dated unit-price source is available, so no rates or totals are printed. Plates, bolts and bracing are not designed and are not included in the weights.").setFontSize(8f).setFontColor(ColorConstants.GRAY))
    }

    private fun addTitleBlock(document: Document, client: String, project: String, inputs: SteelWarehouseInputs) {
        document.add(Paragraph("\n"))
        val tb = Table(UnitValue.createPercentArray(floatArrayOf(30f, 30f, 20f, 20f))).useAllAvailableWidth().setBorder(
            SolidBorder(1f)
        )
        fun addC(l: String, v: String) = tb.addCell(Cell().setPadding(5f).add(Paragraph(l).setFontSize(6f).setBold().setFontColor(ColorConstants.GRAY)).add(Paragraph(v).setFontSize(8f).setBold()))
        addC("PROJECT", project.ifBlank { "Not entered" }); addC("CLIENT", client.ifBlank { "Not entered" }); addC("DESIGNER", "Civil EG Pro"); addC("CODE", inputs.code.version)
        document.add(tb)
        document.add(Paragraph("Generated by Civil EG Pro Engine - Corporate Structural Design Report").setFontSize(7f).setTextAlignment(TextAlignment.CENTER).setFontColor(ColorConstants.GRAY))
    }
}