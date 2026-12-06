package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Concrete mix page evidence: open the page on a fixed input set, run it, and leave the screen capture, the page's own
 * exported report and the page's text in files/drawing-samples/concretemix. The CI job pulls that whole folder and
 * publishes it as the actual-drawing-samples artifact, so the evidence survives the run.
 *
 * This test asserts nothing about the design values or the layout: the job is to produce the artifact for a human to
 * read. What it does check is that the artifact exists, because a missing or empty file is not an artifact.
 *
 * The page exports no DXF. ConcreteMixViewModel.exportToPdf passes drawingBitmap to ExportManager.exportReportAndDxf and
 * no DxfDrawable (app/src/main/java/com/civileg/app/viewmodel/ConcreteMixViewModel.kt:176), so ExportManager writes the
 * report and no .dxf sibling (app/src/main/java/com/civileg/app/utils/ExportManager.kt:268). The page's drawing is the
 * three-section image inside concretemix-report.pdf. That is recorded in notes.txt, not worked around.
 */
class ConcreteMixSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "concretemix") }

    /** The export button's label is hardcoded Arabic in the screen (ConcreteMixScreen.kt:439), so it reads the same in both locales. */
    private val exportLabel = "تصدير تقرير PDF برو (3 قطاعات)"

    /**
     * What this test set, and what it left at the page's own defaults. The defaults are the values the screen composes
     * with (app/src/main/java/com/civileg/app/ui/compose/screens/ConcreteMixScreen.kt:78-90), named here so the artifact
     * does not rest on them silently.
     */
    private val inputsLine = "set by this test: Target fc' 35, Std. Deviation 4.0. Not set, page defaults from " +
        "ConcreteMixScreen.kt:78-90: exposure MODERATE, max aggregate 20.0 mm, fineness modulus 2.70, " +
        "fine aggregate SG 2.65, coarse aggregate SG 2.70, slump 75-100 mm, cement OPC, admixtures off, dosage 1.0 %"

    /**
     * Concrete mix is a home quick tool, not a design-hub card (HomeScreen.kt:172), so SampleKit.open() cannot reach it:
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

    @Test fun concreteMixEvidence() {
        if (!openFromHomeCard("home_concrete_mix", "mix_title", "concretemix")) { k.finish(); return }
        k.step("inputs") {
            k.setField("Target fc'", "35")
            k.setField("Std. Deviation", "4.0")
            File(k.out, "concretemix-inputs.txt").writeText(inputsLine + "\n")
            k.notes += "concretemix: " + inputsLine
        }
        k.step("design") {
            val before = k.screenTexts()
            k.tapClickable(k.R_("mix_calc_button"))
            k.waitTextChanged(before)
            val results = k.R_("mix_results_title")
            if (!runCatching { k.waitVisible(results, 20000) }.isSuccess) {
                k.failures += "concretemix: the results card never appeared after Design Concrete Mix, so the run produced no result to export"
            }
            k.toTop()
            k.shot("concretemix-screen")
            k.dump("concretemix-result")
        }
        k.step("export") {
            k.export("concretemix-report", k.L(exportLabel))
            val text = pdfText("concretemix-report")
            if (text.isNotBlank()) {
                k.notes += "concretemix-report.pdf: " + File(k.out, "concretemix-report.pdf").length() + " bytes, " +
                    text.length + " characters of extracted text"
            }
            k.notes += "concretemix: the drawing is inside concretemix-report.pdf as the three-section image; " +
                "the page passes a drawingBitmap and no DxfDrawable, so no .dxf is written"
        }
        k.finish()
    }
}
