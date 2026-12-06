package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Wind load page evidence: open the page on a fixed input set, run it, and leave the screen capture, the page's own
 * exported report and the page's text in files/drawing-samples/windload. The CI job pulls that whole folder and
 * publishes it as the actual-drawing-samples artifact, so the evidence survives the run.
 *
 * This test asserts nothing about the design values or the layout: the job is to produce the artifact for a human to
 * read. What it does check is that the artifact exists, because a missing or empty file is not an artifact.
 *
 * The page exports no DXF. WindLoadViewModel.exportToPdf passes drawingBitmap to ExportManager.exportReportAndDxf and
 * no DxfDrawable (app/src/main/java/com/civileg/app/viewmodel/WindLoadViewModel.kt:349), so ExportManager writes the
 * report and no .dxf sibling (app/src/main/java/com/civileg/app/utils/ExportManager.kt:268). The page's drawing is the
 * three-section image inside windload-report.pdf. That is recorded in notes.txt, not worked around.
 */
class WindLoadSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "windload") }

    /** The export button's label is hardcoded Arabic in the screen (WindLoadScreen.kt:302), so it reads the same in both locales. */
    private val exportLabel = "تصدير تقرير PDF برو (3 قطاعات)"

    /**
     * What this test set, and what it left at the page's own defaults. The defaults are the ViewModel's initial values
     * (app/src/main/java/com/civileg/app/viewmodel/WindLoadViewModel.kt:56-70), named here so the artifact does not rest
     * on them silently.
     */
    private val inputsLine = "set by this test: Basic Speed 45, Building Height (m) 30, Building Width (m) 20, " +
        "Building Depth (m) 15, No. of Floors 10. Not set, page defaults from WindLoadViewModel.kt:56-70: " +
        "terrain SUBURBAN, shape RECTANGULAR, roof FLAT, roof slope 0.0, importance factor 1.0, topography 1.0, " +
        "windward openings off, flexible structure off, natural frequency 1.0 Hz, damping ratio 0.02"

    /**
     * Wind load is a home quick tool, not a design-hub card (HomeScreen.kt:173), so SampleKit.open() cannot reach it:
     * open() walks home -> design hub -> hub card, and this page has no hub card. Bending open() to look on home would
     * weaken the one open check the whole suite rests on, so the open is done here with the same proof open() uses -
     * the page's own title on a screen that did not carry it before the tap - plus a record of whether the title was
     * already up, which would make the title alone inconclusive.
     */
    private fun openFromHomeCard(cardRes: String, titleRes: String, page: String): Boolean {
        k.declineDonation()
        val title = k.R_(titleRes)
        val titleWasUp = k.exists(title)
        if (!k.tapClickable(hasTestTag("nav_home"), tag = "nav_home")) {
            k.failures += page + ": the home nav item could not be tapped, so the page was never opened"
            return false
        }
        val card = k.R_(cardRes)
        val cardDeadline = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < cardDeadline && !k.exists(card)) {
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        if (!k.exists(card)) {
            k.failures += page + ": its home card is not on the home screen, so the page was never opened. " +
                "Text on screen: [" + k.screenTexts().take(20).joinToString(" | ") + "]"
            runCatching { k.shot("FAILED-open-" + page) }
            runCatching { k.dump("FAILED-open-" + page) }
            return false
        }
        if (!k.tapClickable(card)) {
            k.failures += page + ": the home card is on screen but carries no click action, so the page was never opened"
            runCatching { k.shot("FAILED-open-" + page) }
            runCatching { k.dump("FAILED-open-" + page) }
            return false
        }
        var opened = false
        val deadline = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < deadline) {
            if (k.exists(title)) { opened = true; break }
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        if (!opened) {
            k.failures += page + ": the screen did not change to the page after tapping its home card; the page's " +
                "own title is not on screen. Text on screen: [" + k.screenTexts().take(20).joinToString(" | ") + "]"
            runCatching { k.shot("FAILED-open-" + page) }
            runCatching { k.dump("FAILED-open-" + page) }
            return false
        }
        k.notes += page + ": opened from its home quick-tool card; its title " +
            (if (titleWasUp) "was already on the screen the case started from, so the title alone does not prove the open" else "is new to this screen")
        return true
    }

    /** The page's own report, read back as text with the same iText the app writes it with. */
    private fun pdfText(name: String): String {
        val f = File(k.out, name + ".pdf")
        if (!f.isFile || f.length() == 0L) {
            k.failures += "PDF " + name + ": no file was written, so the page's own report is unverified"
            return ""
        }
        val sb = StringBuilder()
        runCatching {
            val doc = com.itextpdf.kernel.pdf.PdfDocument(com.itextpdf.kernel.pdf.PdfReader(f.absolutePath))
            for (i in 1..doc.numberOfPages) {
                sb.append(com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(doc.getPage(i)))
                    .append('\n')
            }
            doc.close()
        }.onFailure {
            k.failures += "PDF " + name + ": could not be read (" + it.javaClass.simpleName + ": " + (it.message ?: "") + ")"
        }
        val text = sb.toString().replace(Regex("\\s+"), " ")
        File(k.out, name + "-pdf.txt").writeText(text)
        return text
    }

    @Test fun windLoadEvidence() {
        if (!openFromHomeCard("home_wind_load", "wind_title", "windload")) { k.finish(); return }
        k.step("inputs") {
            k.setField("Basic Speed", "45")
            k.setField("Building Height (m)", "30")
            k.setField("Building Width (m)", "20")
            k.setField("Building Depth (m)", "15")
            k.setField("No. of Floors", "10")
            File(k.out, "windload-inputs.txt").writeText(inputsLine + "\n")
            k.notes += "windload: " + inputsLine
        }
        k.step("calculate") {
            val before = k.screenTexts()
            k.tapClickable(k.R_("wind_calc_button"))
            k.waitTextChanged(before)
            val results = k.R_("wind_results_summary")
            if (!runCatching { k.waitVisible(results, 20000) }.isSuccess) {
                k.failures += "windload: the results summary never appeared after Calculate, so the run produced no result to export"
            }
            k.toTop()
            k.shot("windload-screen")
            k.dump("windload-result")
        }
        k.step("export") {
            k.export("windload-report", k.L(exportLabel))
            val text = pdfText("windload-report")
            if (text.isNotBlank()) {
                k.notes += "windload-report.pdf: " + File(k.out, "windload-report.pdf").length() + " bytes, " +
                    text.length + " characters of extracted text"
            }
            k.notes += "windload: the drawing is inside windload-report.pdf as the three-section image; " +
                "the page passes a drawingBitmap and no DxfDrawable, so no .dxf is written"
        }
        k.finish()
    }
}
