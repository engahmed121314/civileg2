package com.civileg.app.utils.exporters

import com.itextpdf.io.font.constants.StandardFonts
import com.itextpdf.kernel.colors.DeviceRgb
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.geom.PageSize
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.layout.Document
import com.itextpdf.layout.borders.SolidBorder
import com.itextpdf.layout.element.Cell
import com.itextpdf.layout.element.Paragraph
import com.itextpdf.layout.element.Table
import com.itextpdf.layout.properties.UnitValue
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The record of a stair the app refused to design: one page, and visibly not a design.
 *
 * The app blocks every export for a case it did not analyse, so before this record an engineer
 * whose stair was refused had nothing to file and had to explain the refusal from memory - which
 * is how a number the app never computed gets written down. This is the document that closes that
 * door. It carries the engine's own reason string, the same one the results page prints, and it
 * deliberately has no title block, no safety verdict, no reinforcement, no bar schedule and no
 * quantities: those belong to a design, and there is no design here.
 */
object StairRefusalRecord {

    data class Entry(val label: String, val value: String)

    private val INK = DeviceRgb(20, 20, 20)
    private val MUTED = DeviceRgb(90, 90, 90)
    private val REFUSAL = DeviceRgb(150, 30, 30)

    const val NOT_A_DESIGN =
        "THIS IS NOT A DESIGN. It records a refusal. It carries no reinforcement, no quantities, " +
            "no safety verdict and no approval, and nothing in it may be used to build."

    fun write(
        outputPath: String,
        title: String,
        asked: List<Entry>,
        analysed: List<Entry>,
        reason: String
    ): File? {
        return try {
            val file = File(outputPath)
            file.parentFile?.mkdirs()
            val writer = com.civileg.app.trial.TrialQuota.pdfWriter { FileOutputStream(outputPath) }
            val pdf = PdfDocument(writer)
            pdf.documentInfo.title = "Stair refusal record - no design produced"
            pdf.documentInfo.subject = "Record of a stair the app declined to design"
            val document = Document(pdf, PageSize.A4)
            document.setMargins(56f, 56f, 56f, 56f)
            val font = PdfFontFactory.createFont(StandardFonts.HELVETICA)
            val bold = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD)

            // A banner with a heavy rule, so the page cannot be mistaken for a design sheet at a glance.
            val banner = Table(UnitValue.createPercentArray(floatArrayOf(100f))).useAllAvailableWidth()
            banner.addCell(
                Cell().setPadding(14f).setBorder(SolidBorder(INK, 2f))
                    .add(Paragraph(title).setFont(bold).setFontSize(20f).setFontColor(INK))
                    .add(Paragraph("NO DESIGN WAS PRODUCED FOR THIS STAIR").setFont(bold).setFontSize(11f).setFontColor(REFUSAL))
            )
            document.add(banner)

            document.add(
                Paragraph(NOT_A_DESIGN).setFont(bold).setFontSize(9.5f).setFontColor(REFUSAL)
                    .setMarginTop(12f).setMarginBottom(4f)
            )
            document.add(
                Paragraph("Every number below is either what was entered or what the engine derived before it stopped. None of them is a design result.")
                    .setFont(font).setFontSize(8.5f).setFontColor(MUTED).setMarginBottom(2f)
            )

            document.add(section("What was asked", bold))
            for (entry in asked) {
                document.add(line(entry, font, bold))
            }

            document.add(section("What the app analysed", bold))
            for (entry in analysed) {
                document.add(line(entry, font, bold))
            }

            document.add(section("Why it stopped", bold))
            val reasonBox = Table(UnitValue.createPercentArray(floatArrayOf(100f))).useAllAvailableWidth()
            reasonBox.addCell(
                Cell().setPadding(10f).setBorder(SolidBorder(REFUSAL, 1f))
                    .add(Paragraph(reason).setFont(font).setFontSize(10.5f).setFontColor(INK))
            )
            document.add(reasonBox)
            document.add(
                Paragraph("The reason above is the engine's own text, the same one the results page prints. It is not reworded for this page.")
                    .setFont(font).setFontSize(8.5f).setFontColor(MUTED).setMarginTop(4f)
            )

            document.add(section("What this record is for", bold))
            document.add(
                Paragraph("File it with the design file. It states what was asked for, what the app did and did not analyse, and what the design of this stair still requires before it can be issued.")
                    .setFont(font).setFontSize(10f).setFontColor(INK)
            )

            val stamp = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date())
            document.add(
                Paragraph("Generated $stamp from the app's own result. No design was computed or approved.")
                    .setFont(font).setFontSize(8f).setFontColor(MUTED).setMarginTop(18f)
            )

            document.close()
            file
        } catch (e: Exception) {
            android.util.Log.e("StairRefusalRecord", "refusal record failed: ${e.message}", e)
            null
        }
    }

    private fun section(title: String, bold: com.itextpdf.kernel.font.PdfFont): Paragraph =
        Paragraph(title).setFont(bold).setFontSize(12f).setFontColor(INK)
            .setMarginTop(14f).setMarginBottom(3f)

    private fun line(entry: Entry, font: com.itextpdf.kernel.font.PdfFont, bold: com.itextpdf.kernel.font.PdfFont): Paragraph =
        Paragraph().add(com.itextpdf.layout.element.Text("${entry.label}: ").setFont(bold).setFontSize(9.5f).setFontColor(MUTED))
            .add(com.itextpdf.layout.element.Text(entry.value).setFont(font).setFontSize(10f).setFontColor(INK))
            .setMarginBottom(2f)
}
