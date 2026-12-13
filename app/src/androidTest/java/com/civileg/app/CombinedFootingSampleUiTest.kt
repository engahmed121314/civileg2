package com.civileg.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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

    /**
     * The type is a dropdown holding the current value; tapping that value opens the list.
     *
     * The two labels are the enum's own display names ("منفصلة" / "مشتركة"), not string resources, so they cannot be
     * looked up by their English text the way the rest of this kit resolves labels - matching "Isolated" found nothing
     * and every case here timed out on the scroll before it started.
     */
    private fun selectCombinedType() {
        val current = hasText("منفصلة", substring = true)
        k.scrollTo(current)
        rule.onAllNodes(current).onFirst().performClick()
        rule.waitForIdle()
        val combined = hasText("مشتركة", substring = true)
        rule.waitUntil(15_000) { rule.onAllNodes(combined).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(combined).onFirst().performClick()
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


    /**
     * The page as Ahmed reads it: one frame per viewport at the device's own resolution, walked to the bottom, plus the
     * text dump the row-by-row audit is written from. No assertions here - the two cases above hold the behaviour, and
     * this one produces the evidence: a compressed screenshot cannot be audited, and a dump alone cannot show an empty
     * block or a row whose unit sits under the wrong label.
     */
    @Test
    fun thePageIsCapturedAtRealResolutionForTheRowAudit() {
        k.open("home_footing")
        designALegalFooting()
        k.toTop()
        // Two identical frames in a row are not the end of this page: the results are a lazy list and the next
        // swipe composes rows the previous viewport never held. Only three quiet frames in a row stop the walk.
        var quiet = 0
        var previous = ""
        for (i in 1..16) {
            k.shot("audit-%02d".format(i))
            rule.onAllNodes(hasScrollAction())[0].performTouchInput {
                swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 250)
            }
            rule.waitForIdle()
            val now = k.screenTexts().joinToString("|")
            if (now == previous) quiet++ else quiet = 0
            previous = now
            if (quiet >= 3) break
        }
        k.dump("audit-rows")
        File(k.out, "audit-note.txt").writeText(
            "Frames audit-01 upward, top to bottom, at device resolution. audit-rows.txt is the whole page's text with " +
                "its positions. Case: combined footing 1500/2000 kN, 400 mm columns, 5000 mm apart, 200 kPa, 500 mm, ECP."
        )
    }

    @Test
    fun theLegalFootingPageWritesAReadableReport() {
        k.open("home_footing")
        designALegalFooting()
        k.dump("1-legal-result")

        // The control is far down a lazy list, so it does not exist until the list is scrolled to it. Scrolling by the
        // button's own label composes it; asking SampleKit to press a node that is not there reports "nothing to press".
        k.scrollTo(k.R_("pdf_report"))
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
