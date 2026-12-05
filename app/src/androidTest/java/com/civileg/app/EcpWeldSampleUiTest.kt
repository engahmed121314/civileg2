package com.civileg.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfReader
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * ECP fillet-weld page proof: the connection tab of the steel screen, under ECP, three cases.
 *
 * KIND: case 1 is a HAND-PINNED CORRECTNESS check of the page's own ECP 205 LRFD chapter 9 strength step, case 2
 * is the Table 9.6 minimum-size refusal, and case 3 is the card's own PDF read back against the screen. Neither number comes from calling the engine here - both are
 * written out below by hand, so a page that changes its arithmetic cannot move its own expected value with it.
 *
 * Case 1, s = 6 mm, L = 200 mm, both joined parts 10 mm, Fu = 362.85 MPa (ECP 205 LRFD chapter 9, printed pages
 * 9-16 to 9-22):
 *   Eq 9.7, design strength per mm of weld:  0.7 s (0.4 Fu) = 0.7 x 6 x (0.4 x 362.85) = 609.588 N/mm
 *   9.6.4.2, effective length:                L - 2 s = 200 - 12 = 188 mm
 *   capacity:                                 609.588 x 188 = 114 602.5 N = 114.6 kN
 *   effective throat area:                    0.7 s x effective length = 4.2 x 188 = 789.6 mm2
 *   Table 9.6 on the thicker part (10 mm):     minimum size 5 mm, so s = 6 mm is admissible
 *   9.6.3 c on the thinner part (10 mm):       maximum size 8.5 mm, so s = 6 mm is admissible
 *   9.6.3 d:                                    effective length 188 mm is over max(4 s, 50) = 50 mm
 *   9.6.4.1 with Table 9.2:                    Fu 362.85 MPa = 3.70 t/cm2 is the St 37 band, whose matching
 *                                              deposit is 4.15 t/cm2 = 406.98 MPa; E70XX is 482 MPa, so the
 *                                              filler metal matches and the check passes
 *
 * Case 2, the same input with the other joined part at 20 mm: the thicker part is now 20 mm, Table 9.6 asks for
 * 8 mm there, and s = 6 mm is refused. Nothing else about the case changes.
 *
 * The AISC form the page prints for ACI and SBC is a different strength statement - Fw = 0.60 FEXX on a 0.707
 * throat - so case 1 asserts the ECP lines are there and those two AISC lines are not. The page never prints the
 * token "J2"; the AISC branch is those two formulas (SteelDesignScreen.kt, the else branch of the formula block).
 *
 * Case 3 exports the weld card's own PDF on the case-1 input and reads its text back with the same iText the app
 * writes it with: the report must carry the screen's capacity, the ECP code and the passing status, and must not
 * carry the AISC formula. This is the surface where an export can quietly print a number the screen never showed.
 *
 * Judged against fix/ecp-weld-full f485ce8c9 ("ECP weld path completed: joint type, both connected parts,
 * matching filler metal"). The joint type, the second joined part and the Fu field only exist from that commit;
 * on master before it the form has one thickness and no Fu, and this test cannot run.
 */
class EcpWeldSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "ecp-weld") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = android.content.res.Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    /**
     * Taps a tab in the screen's scrollable tab row. The row composes every tab, so the node exists even when it
     * is clipped at the row's edge; performScrollTo brings it into view first, the same way ReachabilityUiTest
     * reaches every tab, and only then is it clicked.
     */
    private fun tapTab(name: String) {
        val m = k.R_(name)
        k.scrollTo(m)
        runCatching { rule.onAllNodes(m)[0].performScrollTo() }
        rule.waitForIdle()
        k.tapClickable(m)
    }

    /**
     * Taps the connection card's own design button and records what the page did with the tap.
     *
     * The first device run of this test on c39aeaf64 failed every case with "text not found" and no results card
     * anywhere in the tree, with no step error and no demand-error line either: the tap was a silent no-op. So the
     * tap is instrumented here. The button is resolved by its label AND its click action before anything is
     * clicked, the keyboard is dismissed first, and when the results card does not appear the text the tap added to
     * the page is written into failures. An empty delta means the click never reached the page; a non-empty one is
     * the page's own refusal, quoted.
     */
    /** Every required-input message the page can print under the design button, in this build's language. */
    private fun demandErrorTexts(): List<String> = listOf(
        R.string.steel_err_bolt_shear, R.string.steel_err_bolt_tension, R.string.steel_err_bolt_zero_load,
        R.string.steel_err_weld_force, R.string.steel_err_bolt_diameter, R.string.steel_err_bolt_count,
        R.string.steel_err_plate_thickness, R.string.steel_err_fu_plate, R.string.steel_err_weld_size,
        R.string.steel_err_weld_length
    ).map { en(it) }

    /** The demand-error lines present in a set of texts, or "none". */
    private fun demandErrorsIn(texts: Set<String>): String {
        val wanted = demandErrorTexts()
        val hit = texts.filter { t -> wanted.any { w -> t.contains(w) } }
        return if (hit.isEmpty()) "none" else hit.joinToString(" | ")
    }

    /**
     * Invokes the connection card's design handler and records what the page did with it.
     *
     * Revision 2 of this test found the tap was a silent no-op on the first device run, and revision 3 fixed the
     * kit so the page scrolls and a click target is brought into view first. On run 47572004164 the page scrolled
     * (the button is on screen with the list's empty bottom below it) and the tap still added nothing, so this
     * revision removes touch delivery from the question: the button's OnClick semantics action is invoked directly.
     * That splits page from click delivery in one run:
     *   - card appears: the handler was always fine and touch delivery is the whole fault;
     *   - a demand-error line and no card: the handler runs and the page's own required-input gate refused, which
     *     is a page finding and the line names the field;
     *   - nothing at all: the OnClick action is not the button's handler, or the node resolved by label is not the
     *     button.
     *
     * The scroll is kept and the node's bounds are checked against the root before the action is invoked, so a
     * genuinely off-screen button still fails loudly instead of quietly passing.
     *
     * The text added by the tap is read twice: right after the action, and again after the results-card scroll,
     * because a refusal rendered below the fold is not composed at the first read and would otherwise be reported
     * as the tap adding nothing.
     */
    private fun design(case: String) {
        val before = k.screenTexts()
        val label = k.R_("steel_design_connection")
        k.scrollTo(label)
        val clickable = label and hasClickAction()
        if (!k.exists(clickable)) {
            k.failures += "DESIGN $case: the design button label is on the page but no node carrying it has a click action, so nothing was clicked"
            k.shot("FAILED-design-$case"); k.dump("FAILED-design-$case")
            return
        }
        k.hideKeyboard()
        val node = rule.onAllNodes(clickable)[0]
        runCatching { node.performScrollTo() }
        rule.waitForIdle()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val root = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
        val inside = root == null || (bounds.left >= root.left - 1f && bounds.top >= root.top - 1f &&
            bounds.right <= root.right + 1f && bounds.bottom <= root.bottom + 1f)
        if (!inside) {
            k.failures += "DESIGN $case: the design button is outside the window before the tap, node " + bounds +
                " against root " + root + ", so this case cannot be verified"
            k.shot("FAILED-design-$case"); k.dump("FAILED-design-$case")
            return
        }
        node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        k.waitTextChanged(before, 3000)
        val afterTap = k.screenTexts()
        val appeared = runCatching { k.waitVisible(k.R_("steel_welded_results"), 15000) }.isSuccess
        if (!appeared) {
            val deltaTap = (afterTap - before).take(12).joinToString(" | ")
            val deltaScroll = (k.screenTexts() - before).take(12).joinToString(" | ")
            val errsNow = demandErrorsIn(k.screenTexts())
            k.shot("FAILED-design-$case"); k.dump("FAILED-design-$case")
            val errsDump = demandErrorsIn(k.lastDump.lines().toSet())
            k.failures += "DESIGN $case: no weld results card after the design action; text added right after it: [" +
                deltaTap + "]; text added after the results-card scroll: [" + deltaScroll + "]; demand-error on screen: [" +
                errsNow + "]; demand-error in dump: [" + errsDump + "]"
        }
        k.toTop(); k.shot("$case-view"); k.dump("$case-result")
    }

    /** Every page's text, read with the same iText the app writes the report with. */
    private fun pdfText(file: File): String {
        val reader = PdfReader(file.absolutePath)
        val doc = PdfDocument(reader)
        try {
            val sb = StringBuilder()
            for (i in 1..doc.numberOfPages) sb.append(PdfTextExtractor.getTextFromPage(doc.getPage(i))).append('\n')
            return sb.toString()
        } finally {
            runCatching { doc.close() }
            runCatching { reader.close() }
        }
    }

    /**
     * Taps the weld card's own PDF Report button and copies the file the app wrote.
     *
     * Two PDF buttons can be on this page - the bolt card has one too - so the weld one is taken as the last PDF
     * button in the tree, with the weld results card scrolled into view first: the whole card is one LazyColumn
     * item, so its button is composed with its header, and nothing below the weld card exports. The weld report is
     * written to the app's cache dir (SteelViewModel.exportWeldToPdf builds it there), not to Documents, so a new
     * file is looked for in both.
     */
    private fun exportWeldPdf(name: String): File? {
        val dirs = listOfNotNull(context.cacheDir, context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS))
        fun pdfs() = dirs.flatMap { d -> d.listFiles().orEmpty().filter { it.extension == "pdf" }.map { it.absolutePath } }.toSet()
        val before = pdfs()
        // A missing card is a named failure here, not a 20 s scroll timeout that hides the reason.
        if (!runCatching { k.scrollTo(k.R_("steel_welded_results")) }.isSuccess) {
            k.failures += "EXPORT " + name + ": the weld results card is not on the page, so there is nothing to export"
            return null
        }
        val m = k.R_("pdf_report") and hasClickAction()
        val count = rule.onAllNodes(m).fetchSemanticsNodes().size
        if (count == 0) { k.failures += "EXPORT " + name + ": no PDF Report button on the page"; return null }
        runCatching { rule.onAllNodes(m)[count - 1].performScrollTo() }
        rule.waitForIdle()
        k.settleForeground()
        rule.onAllNodes(m)[count - 1].performClick()
        rule.waitForIdle()
        val deadline = System.currentTimeMillis() + 90000
        while (System.currentTimeMillis() < deadline) {
            val f = (pdfs() - before).map { File(it) }.filter { it.length() > 100 }.maxByOrNull { it.lastModified() }
            if (f != null) {
                android.os.SystemClock.sleep(1500)
                val copy = File(k.out, name + ".pdf")
                f.copyTo(copy, overwrite = true)
                k.settleForeground()
                return copy
            }
            android.os.SystemClock.sleep(1000)
        }
        k.failures += "EXPORT " + name + ": no new .pdf appeared in the cache dir or Documents within 90s"
        return null
    }

    @Test fun ecpWeldConnectionCases() {
        k.open("home_steel")

        k.step("0-connection-tab-under-ecp") {
            tapTab("steel_connections_tab")
            k.tapClickable(k.L("ECP"))
            k.tapClickable(k.R_("steel_conn_welded"))
            k.toTop()
            k.dump("0-form")
            // The three inputs chapter 9 needs and the AISC form does not: the base metal Fu (Eq 9.7 and
            // 9.6.4.2), the second joined part (Table 9.6 on the thicker, 9.6.3 c on the thinner) and the joint
            // type (9.6.3 f and g). Without these labels on the form the page is not on the ECP weld path and
            // every number asserted below would be the AISC one.
            k.expect("0",
                en(R.string.steel_weld_size_hint),
                en(R.string.steel_weld_length_hint),
                en(R.string.steel_fu_plate_hint),
                en(R.string.steel_other_part_thickness_hint),
                en(R.string.steel_weld_joint))
        }

        k.step("1-capacity-eq-9-7") {
            k.setField(en(R.string.steel_weld_size_hint), "6")
            k.setField(en(R.string.steel_weld_length_hint), "200")
            k.setField(en(R.string.steel_applied_force_hint), "100")
            k.setField(en(R.string.steel_plate_thickness_hint), "10")
            k.setField(en(R.string.steel_fu_plate_hint), "362.85")
            k.setField(en(R.string.steel_other_part_thickness_hint), "10")
            design("1")
            k.expect("1",
                "114.6 kN",       // capacity, hand: 609.588 N/mm x 188 mm
                "609.6 N/mm",     // Eq 9.7 per mm, hand: 0.7 x 6 x (0.4 x 362.85)
                "789.6",          // effective throat area, hand: 4.2 x 188
                "188 مم",         // effective length, hand: 200 - 2 x 6
                "Eq 9.7",
                "9.6.4.2",
                en(R.string.steel_status_safe))
            // The ACI and SBC branch of the same card prints these two lines instead. Neither may be here.
            k.expectAbsent("1", "0.60 × FEXX", "0.707 × weld size")
        }

        k.step("2-table-9-6-minimum-size") {
            val before = k.lastDump
            k.setField(en(R.string.steel_other_part_thickness_hint), "20")
            design("2")
            // Table 9.6, read on the thicker part joined: over 18 mm asks 8 mm. s is still 6 mm, so the page
            // must refuse the size and name both numbers and the part the table was read on.
            k.expect("2",
                "حجم اللحام (6 مم) أقل من الحد الأدنى (8 مم) حسب ECP 205 LRFD Table 9.6 لسماكة الجزء الأسمك (20 مم)",
                en(R.string.steel_status_unsafe))
            // A capacity printed beside a refused size reads as a pass. The card prints the refusal and the size it
            // requires and withholds the capacity, so the number a user takes away cannot be the strength of a weld
            // the code does not allow. Until the card is changed this assertion is the one that fails, by design.
            k.expectAbsent("2", "114.6 kN")
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the thicker part went from 10 to 20 mm"
        }

        k.step("3-pdf-carries-the-same-capacity") {
            // Back to the case-1 input, so the screen is showing the number the report must agree with.
            k.setField(en(R.string.steel_other_part_thickness_hint), "10")
            design("3")
            k.expect("3", "114.6 kN")
            val pdf = exportWeldPdf("3-exported-report")
            if (pdf != null) {
                val text = pdfText(pdf)
                File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + text)
                val flat = text.replace(Regex("\\s+"), "")
                if (!text.contains("Welded Connection")) k.failures += "PDF 3: the exported report is not the weld report - its text has no \"Welded Connection\""
                if (!flat.contains("114.6kN")) k.failures += "PDF 3: the report does not carry the screen's capacity, 114.6 kN"
                if (!flat.contains("ECP205")) k.failures += "PDF 3: the report does not name the ECP 205 code the screen designed under"
                if (!flat.contains("Capacitycheckpassed")) k.failures += "PDF 3: the report's status line is not the pass the screen showed"
                if (flat.contains("FEXX")) k.failures += "PDF 3: the report prints the AISC Fw = 0.60 FEXX formula, which the ECP card does not"
            }
        }

        k.finish()
    }
}
