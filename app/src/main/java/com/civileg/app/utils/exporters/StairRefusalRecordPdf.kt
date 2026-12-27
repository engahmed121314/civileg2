// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.stair.StairRefusalRecord
import com.itextpdf.io.font.constants.StandardFonts
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.geom.PageSize
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.canvas.draw.SolidLine
import com.itextpdf.layout.Document
import com.itextpdf.layout.element.Cell
import com.itextpdf.layout.element.LineSeparator
import com.itextpdf.layout.element.Paragraph
import com.itextpdf.layout.element.Table
import com.itextpdf.layout.properties.UnitValue
import java.io.File

/**
 * Writes [StairRefusalRecord] as one A4 page. The banner is the first element on the page - no title block above it, no
 * header, nothing a reader could take for a sheet heading - and the reason follows it before any number.
 *
 * Deliberately not the report shape: `ExportManager.exportReportAndDxf` prints a title, a subtitle, an inputs table, a
 * results table and a safety section, and a refusal rendered in that shape is exactly what the record must not look like.
 *
 * EN only, like every PDF in the app (ADR-005/009), and it goes through the trial quota's writer like every other export,
 * so a refusal record cannot become a free way round the report limit.
 */
object StairRefusalRecordPdf {

    /** Writes the record to [file]. Returns the file, or null when it could not be written. */
    fun write(record: StairRefusalRecord.Record, file: File): File? = try {
        file.parentFile?.mkdirs()
        val pdf = PdfDocument(com.civileg.app.trial.TrialQuota.pdfWriter { java.io.FileOutputStream(file) })
        pdf.documentInfo.title = "Stair refusal record - no design produced"
        val doc = Document(pdf, PageSize.A4)
        doc.setMargins(50f, 50f, 50f, 50f)
        val bold = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD)
        val regular = PdfFontFactory.createFont(StandardFonts.HELVETICA)

        // 1. The banner, first element on the page.
        doc.add(Paragraph(StairRefusalRecord.BANNER).setFont(bold).setFontSize(20f))
        doc.add(LineSeparator(SolidLine(2f)))
        // 2. The engine's reason, verbatim.
        doc.add(Paragraph(com.civileg.app.utils.SheetGlyphs.printable(record.reason)).setFont(bold).setFontSize(12f))
        // 3. What the numbers are, and what is absent.
        doc.add(Paragraph(StairRefusalRecord.NOTE).setFont(regular).setFontSize(10f))
        doc.add(Paragraph(StairRefusalRecord.ABSENT).setFont(regular).setFontSize(10f))
        // 4. Entered values and the few numbers derived before the stop, each labelled with which it is.
        val table = Table(UnitValue.createPercentArray(floatArrayOf(38f, 42f, 20f))).useAllAvailableWidth()
        for (line in record.lines) {
            table.addCell(Cell().add(Paragraph(com.civileg.app.utils.SheetGlyphs.printable(line.label)).setFont(regular).setFontSize(9f)))
            table.addCell(Cell().add(Paragraph(com.civileg.app.utils.SheetGlyphs.printable(line.value)).setFont(regular).setFontSize(9f)))
            val basis = if (line.basis == StairRefusalRecord.Basis.ENTERED) "ENTERED" else "DERIVED BEFORE STOP"
            table.addCell(Cell().add(Paragraph(basis).setFont(regular).setFontSize(8f)))
        }
        doc.add(table)
        doc.close()
        file
    } catch (e: Exception) {
        null
    }
}
