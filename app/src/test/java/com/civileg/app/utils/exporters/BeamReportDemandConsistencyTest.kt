package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfReader
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The report must print the demand the engine computed, on the same case the engine computed it for.
 *
 * A report is a filing, and the number a reader checks first is the demand on the safety page against the load in
 * the parameters. Those lines are produced from different arguments - the results map, the check rows, the step list -
 * so nothing inside the builder can notice when one of them was handed a different number. This test runs the engine,
 * hands its result to the real builder through the same mapping the app uses, reads the page back, and compares.
 *
 * It is deliberately not a test of the builder against a fixture: a fixture types its numbers by hand and can invent
 * a defect as easily as hide one.
 *
 * What it can and cannot prove: this is an export fidelity guard. Both sides of every comparison come from the engine,
 * so it catches anything that goes wrong between the engine and the sheet - a demand read from the wrong field, a
 * stale row, a check table built from a different object - and it cannot catch the engine computing the wrong demand,
 * because the number it checks against is the engine's own output. A value
 * pinned to a hand calculation is a different test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamReportDemandConsistencyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // The engine is a class with a repository dependency the beam design path does not touch, so a relaxed mock is
    // enough to construct it: the mock satisfies the constructor only, and every number below comes from the engine.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The case the page's device artifact exports: 6.0 m span, 300 x 500, DL 15, LL 10, fcu 30, fy 420. */
    private fun artifactBeam() = engine.designBeam(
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

    /**
     * The check rows as BeamViewModel builds them for the export: the engine's value becomes the printed computed
     * amount, and the direction travels with it so a minimum row cannot be read as a ceiling.
     */
    private fun reportChecks(res: CalculatorEngine.BeamResult) = res.safetyChecks.map { chk ->
        GenericSafetyCheck(
            name = chk.name,
            calculated = chk.value,
            limit = chk.limit,
            unit = chk.unit,
            passed = chk.isSafe,
            reference = null,
            direction = chk.direction
        )
    }

    /** The step rows as ExportManager builds them, so the printed steps are the ones the app prints. */
    private fun reportSteps(res: CalculatorEngine.BeamResult) = res.calculationSteps.map { step ->
        ProfessionalEnglishPdfReporter.CalculationStep(
            stepNumber = step.stepNumber,
            description = step.title,
            equation = step.formulaWithValues.ifBlank { step.formula },
            reference = step.codeReference.ifBlank { null },
            result = listOf(
                step.result,
                step.unit.takeUnless { u ->
                    u.isNotBlank() && (step.result.trimEnd().endsWith(u.trim()) ||
                        step.result.none { c -> c.isDigit() } || step.result.contains('Ø'))
                } ?: ""
            ).filter { it.isNotBlank() }.joinToString(" ")
        )
    }

    /** The app font, read the way ExportManager reads it: from assets, as bytes. */
    private fun reportFonts(): ProfessionalEnglishPdfReporter.ReportFonts {
        val assets = RuntimeEnvironment.getApplication().assets
        return ProfessionalEnglishPdfReporter.ReportFonts(
            assets.open("fonts/ibm_plex_sans_arabic_regular.ttf").use { it.readBytes() },
            assets.open("fonts/ibm_plex_sans_arabic_bold.ttf").use { it.readBytes() }
        )
    }

    private fun textOf(file: java.io.File): String {
        PdfDocument(PdfReader(file.absolutePath)).use { pdf ->
            val out = StringBuilder()
            for (page in 1..pdf.numberOfPages) out.append(PdfTextExtractor.getTextFromPage(pdf.getPage(page)))
            return out.toString()
        }
    }

    private fun two(value: Double) = String.format(Locale.US, "%.2f", value)

    /** Cell text wraps in a table, so a name is looked for with its line breaks closed up. */
    private fun flat(text: String) = text.replace("\n", " ").replace(Regex(" +"), " ")

    @Test
    fun `the printed demand and the printed check rows are the engine's numbers`() {
        val res = artifactBeam()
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
            safetyChecks = reportChecks(res),
            isSafe = res.isSafe,
            drawingBitmap = null,
            outputPath = file.absolutePath,
            calculationSteps = reportSteps(res),
            // The basis lines the sheet must carry, fed the way BeamViewModel feeds them.
            designNotes = res.shearCodeReview?.basisNotes ?: emptyList(),
            // A caller that tracks its renderers says so on the sheet, one fact per line, instead of the generic
            // sentence that tells the engineer to do something he already did.
            drawingNotes = listOf("The DXF renderer produced no drawing image for this beam."),
            assessmentPending = !res.codeAcceptanceComplete,
            fonts = reportFonts()
        )
        assertTrue("the builder produced no file", generated != null)
        val text = textOf(generated!!)
        val flatText = flat(text)

        // The demand on the safety page is the moment the engine says it designed for.
        assertTrue(
            "the report does not print the engine's design moment ${two(res.mu)}: the reader cannot tie the " +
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
                flatText.contains(flat(chk.name).take(16))
            )
            assertTrue(
                "check '${chk.name}' prints no value matching the engine's ${two(chk.value)}",
                text.contains(two(chk.value))
            )
        }

        // A number that rests on an assumption has to say so on the sheet, not only in a general band. This case is
        // ECP with no link steel declared, so the plain-steel floor is behind its minimum web steel row.
        val openBasis = res.shearCodeReview?.basisNotes.orEmpty()
        assertTrue("this case should leave at least one caveat open", openBasis.isNotEmpty())
        openBasis.forEach { note ->
            assertTrue(
                "the sheet does not carry the basis line: $note",
                flatText.contains(flat(note).take(60))
            )
        }

        // An export that could not draw says which renderer produced nothing, not that no image was "supplied".
        assertTrue(
            "the drawing section kept its generic sentence over a failed render",
            flatText.contains("The DXF renderer produced no drawing image for this beam.")
        )
        assertTrue(
            "the drawing section still tells the engineer to export from the element screen",
            !flatText.contains("Export from the element screen")
        )
    }

    @Test
    fun `the report does not claim compliance over a check the engine did not pass`() {
        val res = artifactBeam()
        val file = tmp.newFile("beam-report-verdict.pdf")
        val generated = ProfessionalEnglishPdfReporter.generateReportLegacy(
            titleAr = "",
            titleEn = "Beam Design Report",
            subtitle = "Span=6.0m",
            designType = "Beam",
            inputs = emptyMap(),
            results = emptyMap(),
            safetyChecks = reportChecks(res),
            isSafe = res.isSafe,
            drawingBitmap = null,
            outputPath = file.absolutePath,
            assessmentPending = !res.codeAcceptanceComplete,
            fonts = reportFonts()
        )
        assertTrue("the builder produced no file", generated != null)
        val text = textOf(generated!!)

        val failedRow = res.safetyChecks.any { !it.isSafe && !it.notAssessed }
        if (failedRow || !res.isSafe) {
            assertTrue(
                "an unsafe design printed the compliance sentence",
                !text.contains("Design Complies with Code")
            )
        }
    }
}
