package com.civileg.app

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The combined footing page's own report, written and read back on a device.
 *
 * This proof lives here and not in CombinedFootingStaleArtifactTest because Robolectric has no
 * android.graphics.pdf writer: there the export coroutine finishes and calls back with a null file whatever the page
 * did, so a unit test can only prove the callback fired. The artifact itself needs a real PDF writer, which is what
 * this class uses: it presses the page's own PDF button through SampleKit.export and reads the file the app wrote.
 *
 * Two states, because a report proves nothing without the refusal beside it: a legal footing must produce a readable
 * report, and a footing the width guard refuses must produce none at all.
 */
class CombinedFootingSampleUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val k by lazy { SampleKit(rule, "combinedfooting") }

    private fun field(id: String, value: String) {
        val m = hasTestTag("field_$id")
        k.scrollTo(m)
        rule.onNodeWithTag("field_$id").performTextReplacement(value)
    }

    /** The type is a dropdown holding the current value; tapping that value opens the list. */
    private fun selectCombinedType() {
        val current = k.L("Isolated")
        k.scrollTo(current)
        rule.onAllNodes(current).onFirst().performClick()
        rule.waitForIdle()
        k.tapClickable(k.L("Combined"))
        rule.waitForIdle()
    }

    private fun design() {
        val before = k.screenTexts()
        k.tapClickable(k.R_("footing_design_now"))
        k.waitTextChanged(before)
    }

    /** The report's own text, read with the same iText the app writes it with. */
    private fun reportText(f: File): String {
        val sb = StringBuilder()
        runCatching {
            val doc = com.itextpdf.kernel.pdf.PdfDocument(com.itextpdf.kernel.pdf.PdfReader(f.absolutePath))
            for (i in 1..doc.numberOfPages) {
                sb.append(com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(doc.getPage(i)))
                    .append('\n')
            }
            doc.close()
        }.onFailure {
            k.failures += "REPORT: the exported file could not be read as a PDF (" +
                it.javaClass.simpleName + ": " + (it.message ?: "") + ")"
        }
        return sb.toString().replace(Regex("\\s+"), " ")
    }

    /** 1500 + 2000 kN on 400 mm columns 5000 mm apart on 200 kPa: a legal width, so the page designs it. */
    private var before: Set<String> = emptySet()

    private fun designALegalFooting() {
        selectCombinedType()
        field("colLength", "400")
        field("colWidth", "400")
        field("fcu", "25")
        field("fy", "360")
        field("axialLoad", "1500")
        field("soilCapacity", "200")
        field("axialLoad2", "2000")
        field("colDistance", "5000")
        field("combinedThickness", "500")
        design()
        before = reportNames()
    }

    private fun reportNames(): Set<String> = File(
        k.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: k.context.cacheDir,
        ""
    ).listFiles().orEmpty().filter { it.extension == "pdf" }.map { it.name }.toSet()

    @Test
    fun theLegalFootingPageWritesAReadableReport() {
        k.open("home_footing")
        designALegalFooting()
        k.dump("1-legal-result")

        val exported = k.export("1-legal-report", k.R_("pdf_report"))
        if (exported == null) {
            k.failures += "REPORT: the page's PDF button produced no file on a design it had just shown"
        } else {
            k.shot("1-legal-page")
            val text = reportText(exported)
            File(k.out, "1-legal-report.txt").writeText(text)
            if (text.length < 200) {
                k.failures += "REPORT: the exported report carries almost no text (${text.length} chars), " +
                    "so what it says cannot be checked"
            }
        }
        if (k.failures.isNotEmpty()) throw AssertionError(k.failures.joinToString("\n"))
    }

    /**
     * The same page, a footing the width guard refuses: 600 + 200 kN, 2000 mm apart, 400 mm columns on 800 kPa
     * leaves a bearing width narrower than the column. The result is cleared, so the PDF control goes with it, and
     * pressing what remains must not write a file.
     */
    @Test
    fun theRefusedFootingPageWritesNoReport() {
        k.open("home_footing")
        designALegalFooting()

        field("axialLoad", "600")
        field("axialLoad2", "200")
        field("colDistance", "2000")
        field("soilCapacity", "800")
        design()
        k.dump("2-refused-result")

        // Absence, not a press: SampleKit.export records a failure when it finds no control to press, and on this
        // page a missing PDF control is the correct state. So read the control and the export folder directly.
        val controls = rule.onAllNodes(k.R_("pdf_report")).fetchSemanticsNodes().size
        if (controls != 0) {
            k.failures += "REFUSAL: the refused footing still shows the PDF control ($controls node(s)), so the " +
                "page is offering to export a design it does not have"
        }
        val docs = File(
            k.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: k.context.cacheDir,
            ""
        )
        val after = docs.listFiles().orEmpty().filter { it.extension == "pdf" }.map { it.name }.toSet()
        val strays = after - before
        if (strays.isNotEmpty()) {
            k.failures += "REFUSAL: the refused footing left a report behind: $strays"
        }
        if (k.failures.isNotEmpty()) throw AssertionError(k.failures.joinToString("\n"))
    }
}
