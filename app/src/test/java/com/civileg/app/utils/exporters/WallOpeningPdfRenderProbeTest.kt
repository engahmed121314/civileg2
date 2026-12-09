package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.wallopenings.ECPWallOpening
import com.itextpdf.kernel.pdf.PdfReader
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64

/**
 * Scratch probe, not a lane test and not for merge: renders the Wall Opening report on the default
 * ECP code, whose calculation step lines are Arabic, and prints what a reader actually gets on the
 * page. The printed text is what the PDF carries; PROBE_B64 carries the file itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WallOpeningPdfRenderProbeTest {

    private val inputs = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1000.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 4000.0,
        fcu = 25.0,
        fy = 360.0,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true
    )

    @Test
    fun renderEcpWallOpeningReport() {
        val res = ECPWallOpening().design(inputs)
        println("PROBE_STATUS=${res.status}")
        println("PROBE_STEPS_COUNT=${res.calculationSteps.size}")
        res.calculationSteps.forEachIndexed { i, s -> println("PROBE_STEP_$i=$s") }

        val out = File("build/probe/wallopening_ecp.pdf")
        out.parentFile?.mkdirs()
        val file = ProfessionalEnglishPdfReporter.generateReportLegacy(
            titleAr = "",
            titleEn = "Wall Opening Design Report",
            subtitle = "Structural Lintels & Opening Detailing",
            designType = "Wall Opening",
            inputs = linkedMapOf(
                "Wall height" to "3000 mm",
                "Wall thickness" to "200 mm",
                "Opening width" to "1000 mm",
                "Opening height" to "1200 mm",
                "Opening from base" to "900 mm",
                "Wall length" to "4000 mm",
                "f'cu" to "25 MPa",
                "fy" to "360 MPa",
                "Load above opening" to "50 kN/m",
                "Load basis confirmed" to "yes"
            ),
            results = linkedMapOf(
                "Header depth" to "900 mm",
                "Effective depth" to "861 mm",
                "Effective span" to "1050 mm",
                "Design moment" to "6.89 kN.m",
                "Design shear" to "26.25 kN",
                "Status" to res.status.name
            ),
            safetyChecks = emptyList(),
            isSafe = res.isSafe,
            drawingBitmap = null,
            outputPath = out.absolutePath,
            assessmentPending = res.status == WallOpeningDesign.Status.NOT_ASSESSED,
            calculationNotes = res.calculationSteps
        )
        requireNotNull(file) { "generateReportLegacy returned null" }
        println("PROBE_PDF_PATH=${file.absolutePath}")
        println("PROBE_PDF_BYTES=${file.length()}")

        val reader = PdfReader(file.absolutePath)
        val pdfDoc = com.itextpdf.kernel.pdf.PdfDocument(reader)
        println("PROBE_PAGES=${pdfDoc.numberOfPages}")
        for (p in 1..pdfDoc.numberOfPages) {
            println("PROBE_PAGE_${p}_BEGIN")
            println(PdfTextExtractor.getTextFromPage(pdfDoc.getPage(p)))
            println("PROBE_PAGE_${p}_END")
        }
        pdfDoc.close()
        println("PROBE_B64_BEGIN")
        println(Base64.getEncoder().encodeToString(file.readBytes()))
        println("PROBE_B64_END")
    }
}
