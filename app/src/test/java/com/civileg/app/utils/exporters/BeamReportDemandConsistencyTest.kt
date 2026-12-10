package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfReader
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/**
 * The report must print the demand the engine computed, on the same case the engine computed it for.
 *
 * A report is a filing, and the number a reader checks first is the demand on the safety page against the load in
 * the parameters. Those two lines are produced from different arguments - the results and check rows from the
 * engine's own objects, the steps from the engine's own step list - so nothing in the builder can notice when one
 * of them was handed a different number. This test runs the engine, hands its result to the real builder, reads the
 * page back, and compares.
 *
 * It is deliberately not a test of the builder against a fixture: a fixture types its numbers by hand and can invent
 * a defect as easily as hide one.
 */
@RunWith(RobolectricTestRunner::class)
class BeamReportDemandConsistencyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** The case the page's device artifact exports: 6.0 m span, 300 x 500, DL 15, LL 10, fcu 30, fy 420. */
    private fun artifactBeam() = CalculatorEngine.designBeam(
        width = 300.0,
        height = 500.0,
        span = 6.0,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 15.0,
        liveLoad = 10.0,
        preferredDiameter = 16,
        code = DesignCode.ECP
    )

    private fun textOf(file: java.io.File): String {
        PdfDocument(PdfReader(file.absolutePath)).use { pdf ->
            val out = StringBuilder()
            for (page in 1..pdf.numberOfPages) out.append(PdfTextExtractor.getTextFromPage(pdf.getPage(page)))
            return out.toString()
        }
    }

    private fun two(value: Double) = String.format(Locale.US, "%.2f", value)

    @Test
    fun `the printed demand and the printed check rows are the engine's numbers`() {
        val res = artifactBeam()
        val checks = res.safetyChecks.map { chk ->
            GenericSafetyCheck(
                name = chk.name,
                calculated = chk.calculated,
                limit = chk.limit,
                unit = chk.unit,
                passed = chk.isSafe,
                reference = chk.codeRef.ifBlank { null },
                direction = chk.direction
            )
        }
        val file = tmp.newFile("beam-report.pdf")
        val generated = ProfessionalEnglishPdfReporter.generateReportLegacy(
            titleAr = "",
            titleEn = "Beam Design Report",
            subtitle = "Span=6.0m, 300.0x500.0mm",
            designType = "Beam",
            inputs = mapOf("Span" to "6.0 m", "Width" to "300.0 mm", "Depth" to "500.0 mm"),
            results = mapOf(
                "Max Moment Mu" to "${two(res.mu)} kN.m",
                "Max Shear Vu" to "${two(res.vu)} kN"
            ),
            safetyChecks = checks,
            isSafe = res.isSafe,
            drawingBitmap = null,
            outputPath = file.absolutePath,
            calculationSteps = res.calculationSteps,
            assessmentPending = !res.codeAcceptanceComplete
        )
        assertTrue("the builder produced no file", generated != null)
        val text = textOf(generated!!)

        // The demand on the safety page is the moment the engine says it designed for.
        assertTrue(
            "the report does not print the engine's applied moment ${two(res.mu)}: the reader cannot tie the " +
                "safety page to the load the parameters state",
            text.contains(two(res.mu))
        )
        assertTrue(
            "the report does not print the engine's applied shear ${two(res.vu)}",
            text.contains(two(res.vu))
        )

        // Every check row the engine produced appears with the value the engine produced for it.
        res.safetyChecks.forEach { chk ->
            assertTrue(
                "check '${chk.name}' is missing from the report",
                text.contains(chk.name.take(18))
            )
            assertTrue(
                "check '${chk.name}' prints no value matching the engine's ${two(chk.calculated)}",
                text.contains(two(chk.calculated))
            )
        }
    }

    @Test
    fun `the report does not claim compliance over a check the engine did not pass`() {
        val res = artifactBeam()
        val text = textOf(
            ProfessionalEnglishPdfReporter.generateReportLegacy(
                titleAr = "",
                titleEn = "Beam Design Report",
                subtitle = "Span=6.0m",
                designType = "Beam",
                inputs = emptyMap(),
                results = emptyMap(),
                safetyChecks = res.safetyChecks.map { chk ->
                    GenericSafetyCheck(chk.name, chk.calculated, chk.limit, chk.unit, chk.isSafe,
                        chk.codeRef.ifBlank { null }, direction = chk.direction)
                },
                isSafe = res.isSafe,
                drawingBitmap = null,
                outputPath = tmp.newFile("beam-report-verdict.pdf").absolutePath,
                assessmentPending = !res.codeAcceptanceComplete
            )!!
        )
        if (!res.isSafe) {
            assertTrue(
                "an unsafe design printed the compliance sentence",
                !text.contains("Design Complies with Code")
            )
        }
    }
}
