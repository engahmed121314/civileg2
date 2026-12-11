package com.civileg.app

import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * One page, one artifact set: the screenshot, the PDF the page exports, the DXF drawing, the view dump
 * and a run where an input is changed and the page responds, all written under
 * files/drawing-samples/page/<page>/ so CI can pull them and upload one named artifact per page.
 *
 * This is the fifth condition of done on a page, produced by the build of record. It runs only when a
 * page is requested through the instrumentation argument `pageArtifact`, so the normal android.yml
 * instrumentation run gains one skipped case and asserts nothing new.
 *
 * A page is added here as one branch of [page] plus one matrix entry in
 * .github/workflows/page-artifacts.yml. The tools are SampleKit's, so a page already covered by a
 * sample test costs a few lines.
 */
class PageArtifactTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val page: String get() = InstrumentationRegistry.getArguments().getString(PAGE_ARG) ?: ""

    @Before fun onlyWhenRequested() {
        Assume.assumeTrue(
            "page artifacts run only for a requested page: " +
                "-Pandroid.testInstrumentationRunnerArguments.$PAGE_ARG=<page>",
            page.isNotEmpty()
        )
    }

    @Test fun page() {
        val k = SampleKit(rule, "page/$page")
        k.step("page $page") {
            when (page) {
                "stairs" -> stairs(k)
                "footing" -> footing(k)
                "seismic" -> seismic(k)
                "frame" -> frame(k)
                else -> pageCase(k, page, specFor(page))
            }
        }
        k.step("manifest") { manifest(k) }
        k.finish()
    }

    /**
     * Staircases. The page id is the app's own route ("stairs", Screen.kt) and the sweep's pageId, so a
     * page closes under one name everywhere. The field tags are the ones DrawingSampleUiTest already
     * drives on a device; this adds the drawing the page exports and the input-change run beside them.
     */
    private fun stairs(k: SampleKit) {
        k.open("home_stair")
        for ((id, value) in listOf(
            "span" to "4.0", "riser" to "150", "tread" to "300", "deadLoad" to "5.0",
            "liveLoad" to "4.0", "fcu" to "25", "fy" to "360", "stairWidth" to "1200"
        )) setTaggedField(id, value)
        k.hideKeyboard()
        k.tap(k.R_("stair_design_now"))
        k.waitVisible(k.R_("stair_drawing_title"))
        k.dump("01-page")
        k.shot("01-page")

        k.step("pdf") {
            val pdf = k.export("02-report", k.R_("pdf_report"))
            if (pdf != null) {
                val pages = pdfPageCount(pdf)
                val readable = pdf.length() > 1000 && pages > 0
                k.write("02-report.txt",
                    "file=" + pdf.name + "\nbytes=" + pdf.length() + "\npdf_pages=" + pages +
                        "\nreadable=" + readable + "\n"
                )
                if (!readable) k.failures += "PDF: not a readable PDF (bytes=" + pdf.length() + ", pages=" + pages + ")"
            }
        }

        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", k.RD("drawing_export_dxf_desc"))) return@step
            val dxf = exportDxf(k, "03-drawing", k.RD("drawing_export_dxf_desc"))
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder"
            } else {
                val s = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                        "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + s.layers.joinToString("|") +
                        "\nparse_error=" + (s.parseError ?: "none") + "\n"
                )
                if (s.parseError != null || s.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (s.parseError ?: "0 entities") + ")"
                }
            }
        }

        k.step("input change") {
            val before = k.dump("04-before-input-change")
            val beforeLines = before.lines().filter { it.isNotBlank() }.toSet()
            setTaggedField("span", "5.0")
            k.hideKeyboard()
            k.tap(k.R_("stair_design_now"))
            k.waitVisible(k.R_("stair_drawing_title"))
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=span\nfrom=4.0\nto=5.0\nlines_before=" + beforeLines.size +
                    "\nlines_changed=" + changed.size + "\nresponded=" + changed.isNotEmpty() +
                    "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "input change: span 4.0 -> 5.0 left every visible line of the page unchanged"
            }
        }

        k.step("declared continuity") {
            // The page's own support chip, set to continuous over landing, then recalculated. A declared
            // support that the analysis does not use has to be visible in the artifact: the page, the report
            // and the drawing for that declaration are the evidence, not the branch that ignores it.
            k.tapClickable(k.R_("st_sup_cont"))
            k.hideKeyboard()
            val beforeRecalc = k.screenTexts()
            k.tap(k.R_("stair_design_now"))
            k.waitTextChanged(beforeRecalc, 90000)
            k.dump("08-continuous")
            k.shot("08-continuous")
            k.write("08-continuity.txt",
                "chip=st_sup_cont (continuous over landing)\n" +
                    "step=the support-condition chip was set to continuous over landing and the page recalculated\n"
            )
        }

        k.step("declared continuity report") { pdfStep(k, "08-continuity-report", "pdf_report", null, "stairs") }
    }

    /**
     * Isolated footings. The page reported for a notes block drawn on top of itself and a schedule
     * total row overlapping a bar row, in both the DXF and the PDF. These artifacts are the evidence;
     * reading them is check-sheet-overlaps.py's job, not this case's.
     */
    private fun footing(k: SampleKit) {
        k.open("home_footing")
        // The one place the case's inputs are stated. fcu 37 is deliberate: the two plan directions step to
        // different bar diameters only between 35.36 and 37.84 at fy 360 on a 600 mm depth, and 37 sits 0.75
        // and 0.84 MPa from those edges. The first version of this case used 39.5, which is outside the
        // window: the code gives dia 18 on both marks there, so that case could not have shown two diameters
        // at all. The plan size follows the service load, so Ps is what sets the bar counts; the two bar
        // preferences are left at the page defaults because the engine ignores a preference once it has its
        // own selection.
        val typed = listOf(
            "colWidth" to "300", "colLength" to "600", "fcu" to "37", "fy" to "360",
            "soilCapacity" to "150", "axialLoad" to "1260", "axialServiceLoad" to "840"
        )
        for ((id, value) in typed) setTaggedField(id, value)
        k.hideKeyboard()
        val beforeDesign = k.screenTexts()
        k.tap(k.R_("footing_design_now"))
        k.waitTextChanged(beforeDesign, 60000)
        k.dump("01-page")
        k.shot("01-page")

        k.step("drawing frame") {
            // 01-page is the top of the form. The drawing is a card further down and the two marks are
            // the whole question on this page, so the card gets its own frame rather than being left
            // out of the artifact set and read from a text dump instead.
            k.shotCard("08-drawing", k.R_("footing_drawing_title"))
        }

        k.step("08 fields") {
            // What the page kept, not what the case typed. A field the page coerces or resets on the
            // tap looks accepted in a frame; the read-back is the only artifact that shows it.
            val text = StringBuilder()
            text.appendLine("# id typed shows_after_design_tap")
            for ((id, value) in typed) text.appendLine(id + " " + value + " " + fieldShows(id))
            k.write("08-fields.txt", text.toString())
        }

        k.step("pdf") {
            val pdf = k.export("02-report", k.R_("pdf_report"))
            if (pdf != null) {
                val pages = pdfPageCount(pdf)
                val readable = pdf.length() > 1000 && pages > 0
                k.write("02-report.txt",
                    "file=" + pdf.name + "\nbytes=" + pdf.length() + "\npdf_pages=" + pages +
                        "\nreadable=" + readable + "\n"
                )
                if (!readable) k.failures += "PDF: not a readable PDF (bytes=" + pdf.length() + ", pages=" + pages + ")"
            }
        }

        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", k.RD("drawing_export_dxf_desc"))) return@step
            val dxf = exportDxf(k, "03-drawing", k.RD("drawing_export_dxf_desc"))
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder"
            } else {
                val s = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                        "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + s.layers.joinToString("|") +
                        "\nparse_error=" + (s.parseError ?: "none") + "\n"
                )
                if (s.parseError != null || s.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (s.parseError ?: "0 entities") + ")"
                }
                k.write("08-direction.txt", directionStatement(dxf, typed))
            }
        }

        k.step("input change") {
            val before = k.dump("04-before-input-change")
            val beforeLines = before.lines().filter { it.isNotBlank() }.toSet()
            setTaggedField("axialLoad", "1800")
            k.hideKeyboard()
            val beforeDesign = k.screenTexts()
            k.tap(k.R_("footing_design_now"))
            k.waitTextChanged(beforeDesign, 60000)
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=axialLoad\nfrom=1500\nto=1800\nlines_before=" + beforeLines.size +
                    "\nlines_changed=" + changed.size + "\nresponded=" + changed.isNotEmpty() +
                    "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "input change: axialLoad 1500 -> 1800 left every visible line of the page unchanged"
            }
        }
    }

    /**
     * Seismic, equivalent lateral force (ECP 201 / ASCE 7-16 / SBC 301). This page's inputs carry no test
     * tags, so the input-change step uses the page's own first numeric field the way the sweep's probe
     * does: it reads the value the page shipped with, steps it, recalculates, and puts the original back.
     * No engineering input is invented, and 06-input-change.txt names the field by its position and value
     * rather than by an id the page does not have.
     */
    private fun seismic(k: SampleKit) {
        k.open("home_seismic")
        k.hideKeyboard()
        val beforeDesign = k.screenTexts()
        k.tap(k.R_("seismic_calc_button"))
        k.waitTextChanged(beforeDesign, 90000)
        k.dump("01-page")
        k.shot("01-page")

        // The drawing first, then the report: the report's export opens the platform share sheet, and a
        // DXF click that lands on that sheet writes nothing and reads as a page that cannot export. Each
        // export also starts from a settled foreground, so no step inherits the previous step's sheet.
        k.step("dxf") { dxfStep(k, hasText("DXF")) }
        k.settleForeground()
        k.step("pdf") { pdfStep(k, "02-report", "pdf_report", null, "seismic") }

        k.step("input change") {
            // Re-open the page before probing it. The export steps recover the foreground by going back,
            // which can leave the app on the hub; a probe that measures another screen finds no field.
            k.settleForeground()
            k.open("home_seismic")
            k.waitVisible(k.R_("seismic_calc_button"))
            // By tag, never by position. Run 48076371437 typed into "editable #2", a node picked out of the
            // page's editable list, and could not type into it: the page tagged none of its inputs, so the
            // case had nothing to name and nothing to read back. The five numeric inputs carry field_<id>
            // now, and this reads the field before typing and after, so the record prints the value the
            // page held instead of a literal.
            val field = "numFloors"
            val before = fieldShows(field)
            val v = before.trim().toDoubleOrNull()
            if (v == null) {
                k.write("06-input-change.txt",
                    "field=field_" + field + "\nshows=" + before + "\nresult=the field does not hold a number\n"
                )
                k.failures += "input change: field_" + field + " shows \"" + before + "\", which is not a number"
            } else {
                val stepped = (v + 1.0).toLong().toString()
                val beforeLines = k.dump("04-before-input-change").lines().filter { it.isNotBlank() }.toSet()
                val typed = runCatching { setTaggedField(field, stepped); true }.getOrDefault(false)
                k.hideKeyboard()
                val shows = fieldShows(field)
                if (!typed || shows.trim() != stepped) {
                    k.write("06-input-change.txt",
                        "field=field_" + field + "\nfrom=" + before + "\nto=" + stepped +
                            "\nshows_after_typing=" + shows + "\nresult=the field did not take the value\n"
                    )
                    k.failures += "input change: field_" + field + " held " + before + ", was typed " + stepped +
                        ", and shows " + shows
                } else {
                    val beforeRecalc = k.screenTexts()
                    k.tap(k.R_("seismic_calc_button"))
                    k.waitTextChanged(beforeRecalc, 90000)
                    val after = k.dump("05-after-input-change")
                    val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
                    k.write("06-input-change.txt",
                        "field=field_" + field + " (tagged, typed by tag)\n" +
                            "from=" + before + "\nto=" + stepped + "\nlines_before=" + beforeLines.size +
                            "\nlines_changed=" + changed.size + "\nresponded=" + changed.isNotEmpty() +
                            "\n\n" + changed.joinToString("\n")
                    )
                    k.shot("07-input-change")
                    runCatching { setTaggedField(field, before) }
                    k.hideKeyboard()
                    if (changed.isEmpty()) {
                        k.failures += "input change: " + before + " -> " + stepped +
                            " left every visible line of the page unchanged"
                    }
                }
            }
        }
    }

    /**
     * The frames canvas (route "frame_analysis", Screen.kt; page id "frame", the name the contract and the
     * matrix already use for it).
     *
     * The screen this case exists for is the canvas before a model exists: the design-code chips and the two
     * template cards are the only things on it, and that is what a first-time user meets. It is opened at zero
     * nodes on purpose - a case that loaded a template first would photograph a drawing and never show the start
     * panel at all.
     *
     * The code selector and the panel sit on the page's "View & results" editor mode. The page opens in "Draw
     * model", which draws the modeler and shows neither, so the mode chip is the first tap. The page has no tagged
     * form field, so the input change is the template card: at zero nodes the card is the only input there is, and
     * what it changes is an empty canvas into a model.
     *
     * Both of this page's exporters (FrameAnalysisPdfExporter, FrameDxfExporter) write to
     * getExternalFilesDir(null), one folder above the Documents folder the other pages' exporters use, which is why
     * the PDF and DXF searches name that folder as well.
     */
    private fun frame(k: SampleKit) {
        k.open("home_frame")
        k.hideKeyboard()
        k.tap(k.RN("frame_modeler_view_tab"))
        // The panel scrolls, so its second card is reachable; a capture of the top of it shows the first card's
        // Create and not the second's, and a capture that does not show a control is not proof the control is
        // there. The end of the panel is what 01-page.png has to show, so it is scrolled there first, and the top
        // of the screen is kept as its own frame.
        k.shot("09-start-panel-top")
        scrollStartPanel(k, toEnd = true)
        k.shot("01-page")
        k.dump("01-page")

        k.step("start panel") {
            // Presence, not layout: both card titles are in the tree. Whether the cards are on the glass with the
            // hint above them is what 01-page.png answers, and no assertion over the semantics tree can answer it.
            for (name in listOf("frame_start_portal", "frame_start_two_story")) {
                if (!k.exists(k.RN(name))) k.failures += "START PANEL: " + name + " is not on the canvas"
            }
        }

        k.step("input change") {
            // Back to the top of the panel first: the first card's Create is the control at the top of it, and a
            // press on a control the panel has scrolled past lands at coordinates the panel no longer shows.
            scrollStartPanel(k, toEnd = false)
            val beforeDump = k.dump("04-before-input-change")
            val beforeLines = beforeDump.lines().filter { it.isNotBlank() }.toSet()
            val before = k.screenTexts()
            k.tap(k.RN("frame_start_use") and hasClickAction() and hasAnyAncestor(startPanel(k)))
            val responded = runCatching { k.waitTextChanged(before, 60000) }.isSuccess
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=the start panel's single-storey portal card, Create\n" +
                    "from=no model: the canvas holds the start panel\n" +
                    "to=the single-storey portal that card creates\n" +
                    "lines_before=" + beforeLines.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + responded + "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (!responded || changed.isEmpty()) {
                k.failures += "INPUT CHANGE: the single-storey portal card left every visible line of the page unchanged"
            }
        }

        k.step("dxf") {
            k.settleForeground()
            dismissStrayDialog(k)
            // The modeler is where this page exports its drawing, and it is the editor mode the page opens in.
            k.tap(k.RN("frame_modeler_tab"))
            bringIntoView(k.RD("frame_export_dxf"))
            dxfStep(k, k.RD("frame_export_dxf"))
        }

        k.step("pdf") {
            k.settleForeground()
            dismissStrayDialog(k)
            k.tap(k.RN("frame_modeler_view_tab"))
            // Solve is a chip in the toolbar row, and that row scrolls horizontally: a chip scrolled out of view is
            // still in the tree, and a press on it lands at coordinates the window does not have. The press is
            // anchored on the row - the label the page prints for Solve, a click action, and a scrollable ancestor
            // - and the row is scrolled to it first.
            val solve = k.RN("frame_solve") and hasClickAction() and hasAnyAncestor(hasScrollAction())
            bringIntoView(solve)
            k.tap(solve)
            // The page offers Export PDF only once it has results. A wait that ends in a timeout and writes nothing
            // sends the next reader into the code, so what the toolbar held at that moment is recorded.
            val exportPdf = k.RN("frame_export_pdf") and hasAnyAncestor(hasScrollAction())
            if (!runCatching { k.waitVisible(exportPdf, 120000) }.isSuccess) {
                k.write("08-toolbar.txt",
                    "Export PDF did not appear on the toolbar after Solve. The page's text at that moment:\n\n" +
                        k.screenTexts().joinToString("\n")
                )
                k.failures += "PDF: the toolbar offered no Export PDF after Solve; its text at that moment is in 08-toolbar.txt"
                return@step
            }
            bringIntoView(exportPdf)
            pdfStep(k, "02-report", label = "frame_export_pdf")
        }
    }

    /**
     * Closes a page dialog left open over the toolbar, and records that it did.
     *
     * Run 149588793210 failed a step on a two-minute wait for a control a dialog was covering: a dialog is a window
     * of its own, and the toolbar behind it is not what the case is pressing. Back closes it, and the file says the
     * case did that, so the artifact never reads as a run where no dialog was there.
     */
    private fun dismissStrayDialog(k: SampleKit) {
        if (!k.exists(k.RN("frame_open_design"))) return
        runCatching { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
        rule.waitForIdle()
        k.write("08-dialog.txt",
            "the saved-model dialog was open over the page at the start of this step and was closed with Back\n"
        )
    }

    /**
     * The frames start panel's scroll container, found by its own title.
     *
     * Not by being the tallest scrollable: the toolbar pill row and the view-mode tab row scroll too, and a swipe on
     * one of those leaves the panel where it was.
     */
    private fun startPanel(k: SampleKit): SemanticsMatcher =
        hasScrollAction() and hasAnyDescendant(k.RN("frame_start_title"))

    /**
     * Scrolls the frames start panel to its end, or back to its top.
     *
     * It stops when the page's text stops changing, so a panel whose content already fits costs one swipe and moves
     * nothing, and a panel that scrolls ends where a reader would end it.
     */
    private fun scrollStartPanel(k: SampleKit, toEnd: Boolean) {
        val panel = startPanel(k)
        var last: Set<String>? = null
        for (i in 0 until 12) {
            val moved = runCatching {
                rule.onAllNodes(panel)[0].performTouchInput { if (toEnd) swipeUp() else swipeDown() }
            }.isSuccess
            if (!moved) return
            rule.waitForIdle()
            val now = k.screenTexts()
            if (now == last) return
            last = now
        }
    }

    /**
     * Brings a control that is composed but outside the viewport into view.
     *
     * The frames page's action bar is a horizontal scroll row, so Export PDF is composed and past the right edge:
     * a click on it lands outside the window and the export never starts. scrollTo only reaches for a scrollable
     * node when the matcher finds nothing at all, so a node that exists off-screen is left where it is; this asks
     * every scrollable on the page to scroll to it, and the one that carries it is the one that moves.
     */
    private fun bringIntoView(m: SemanticsMatcher) {
        val n = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
        for (i in 0 until n) runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m) }
        rule.waitForIdle()
    }

    /** The page's exported PDF: taps the shared report button and records whether the file is readable. */
    private fun pdfStep(
        k: SampleKit,
        name: String = "02-report",
        label: String? = null,
        literal: String? = null,
        id: String = ""
    ) {
        // No default label. The fallback that used to be here read PageLabels by the artifact case id, missed for
        // every case whose id is not the sweep's page id, and then spent 20 s waiting for "pdf_report" on a page
        // that never had it - so the run reported the strip page had no export while both its buttons were on
        // screen. A case that names nothing now says so in one line, with what the sweep's table knows.
        if (label == null && literal == null) {
            k.failures += "PDF: the case for \"" + id + "\" names no report control, so the step looked for nothing " +
                "and waited for nothing. Name it in the spec's pdfRes or pdfText." + pageLabelsHint(id)
            return
        }
        val pdf = k.export(name, if (literal != null) k.L(literal) else k.R_(label!!))
        if (pdf != null) {
            val pages = pdfPageCount(pdf)
            val readable = pdf.length() > 1000 && pages > 0
            k.write(name + ".txt",
                "file=" + pdf.name + "\nbytes=" + pdf.length() + "\npdf_pages=" + pages +
                    "\nreadable=" + readable + "\n"
            )
            if (!readable) k.failures += "PDF: not a readable PDF (bytes=" + pdf.length() + ", pages=" + pages + ")"
        }
    }

    /**
     * True when the page offers no export control at all, in which case the failure is recorded here.
     *
     * A page with no export button is a different failure from an export that ran and wrote nothing, and
     * tapping a matcher that matches nothing surfaces as a matcher error, which reads as a broken test
     * rather than as a page that cannot produce the drawing its contract asks for. Run 48076371437 is the
     * case this is written for: seismic had a button that wrote nothing, and once that button came off the
     * same absence would have been reported as a matcher error inside the tap.
     *
     * The page is walked to the control before its absence is decided. The control sits on the drawing card,
     * which is a lazy item, and the step before this one taps the PDF export control, which sits above that
     * card, so the card is not composed at the moment this is asked. Reading the tree where the previous step
     * left the page reported a control that exists as a control that is not there on run 48534849969: the beam
     * job wrote its 08-drawing frame from this same matcher, and then recorded "file=none, reason=the page
     * offers no export button" while the page was carrying the control.
     *
     * The absent case stays reachable: [SampleKit.scrollTo] walks the page and throws when the walk ends
     * without the control, and that throw is caught here, so a page with no export control records this
     * failure exactly as before. waffle_slab, hordi_slab, post_tensioned and steel carry no DXF control on the
     * page at all, and one of them is the negative case for this check.
     */
    private fun dxfButtonMissing(
        k: SampleKit, name: String, button: SemanticsMatcher,
        what: String = "the shared drawing toolbar icon (drawing_export_dxf_desc)"
    ): Boolean {
        // The walk, not a look: scrollTo throws when it reaches the end of the page without finding the control.
        runCatching { k.scrollTo(button) }
        rule.waitForIdle()
        if (rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()) return false
        k.write(name + ".txt",
            "file=none\nreason=the page offers no export button, and its contract still asks for " + name +
                "\nlooked_for=" + what + "\n"
        )
        k.failures += "DXF: the page offers no export button, and its contract still asks for " + name +
            ". Looked for " + what + "."
        return true
    }

    /** What the sweep's own table says about a page id, so a failure can name the label it looked for. */
    private fun pageLabelsHint(id: String): String {
        val res = PageLabels.pdfRes[id]?.firstOrNull()
        val lit = PageLabels.pdfLiteral[id]?.firstOrNull()
        return when {
            res != null -> " PageLabels carries \"" + res + "\" under \"" + id + "\"."
            lit != null -> " PageLabels carries the literal \"" + lit + "\" under \"" + id + "\"."
            else -> " PageLabels has no entry for \"" + id + "\" either, so this page's report button has never been named anywhere."
        }
    }

    /** The page's exported DXF: taps its export button and records what the drawing contains. */
    private fun dxfStep(k: SampleKit, button: SemanticsMatcher, what: String = "the shared drawing toolbar icon (drawing_export_dxf_desc)") {
        if (dxfButtonMissing(k, "03-drawing", button, what)) return
        val dxf = exportDxf(k, "03-drawing", button)
        if (dxf == null) {
            k.failures += "DXF: no .dxf file appeared in the app documents folder"
        } else {
            val s = DxfSummary.parse(dxf)
            k.write("03-drawing.txt",
                "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                    "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                    "\nlayers=" + s.layers.joinToString("|") +
                    "\nparse_error=" + (s.parseError ?: "none") + "\n"
            )
            if (s.parseError != null || s.entities <= 0) {
                k.failures += "DXF: the drawing has no readable entities (" + (s.parseError ?: "0 entities") + ")"
            }
        }
    }

    /**
     * What a tagged form field shows now, read from its own semantics node.
     *
     * The tag is the page's own (field_<id>, FormValidationUi), the same one [setTaggedField] types
     * into, so this reads the field the case actually set and not a neighbour with the same value.
     */
    private fun fieldShows(id: String): String {
        val tag = hasTestTag("field_" + id)
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(tag) }
        rule.waitForIdle()
        val shown = runCatching {
            rule.onAllNodes(tag)[0].fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.EditableText)?.text
        }.getOrNull()
        return if (shown == null) "<field_" + id + " not on screen>" else shown
    }

    /** Every group-1 text value the DXF carries for a TEXT or MTEXT entity, in file order. */
    private fun dxfTexts(f: File): List<String> {
        val texts = ArrayList<String>()
        val lines = runCatching { f.readLines() }.getOrNull() ?: return texts
        var entity = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            if (code == "0") entity = value
            else if (code == "1" && (entity == "TEXT" || entity == "MTEXT")) texts.add(value)
        }
        return texts
    }

    /**
     * The statements a two-direction sheet is judged on, each carrying the artifact it came from: what
     * the case typed and what the page kept, the frame mapping the sheet was built to, quoted from the
     * commit that introduced it, the words the exported sheet itself uses to name each mark, the
     * pre-registration the image is checked against, and the two causes a difference against an older
     * sheet may be credited to.
     *
     * The third is the one that settles the second. A mapping is a claim about the sheet until the
     * sheet's own text names the direction, and a reader who takes mark 1 for the long bars places the
     * heavy steel across the wrong way on a drawing whose screen showed the opposite.
     */
    private fun directionStatement(dxf: File, typed: List<Pair<String, String>>): String {
        val texts = dxfTexts(dxf)
        val named = texts.filter { t ->
            val u = t.uppercase(Locale.ROOT)
            u.contains("MARK") || u.contains("SHORT") || u.contains("LONG") || u.contains("DIRECTION")
        }
        val barRows = texts.filter { it.contains("@") }
        val text = StringBuilder()
        text.appendLine("sha=" + (InstrumentationRegistry.getArguments().getString(SHA_ARG) ?: "unknown"))
        text.appendLine("dxf=" + dxf.name + " bytes=" + dxf.length())
        text.appendLine("")
        text.appendLine("# 1. what the case typed, and what the page shows in the same field after the design tap")
        for ((id, value) in typed) text.appendLine(id + " typed=" + value + " shows=" + fieldShows(id))
        text.appendLine("")
        text.appendLine("# 2. the mapping the sheet was built to, quoted from the commit that introduced it")
        text.appendLine("mapping_commit=e64b8e45f31a0a1a2c51fa47afbeb23acf5f5d97")
        text.appendLine("mapping_commit_subject=footing sheet: each mark carries the direction it belongs to, and the three frames are named")
        text.appendLine("mapping_engine=reinfX is the short plan direction (the moment bending across B), reinfY the long one (across L)")
        text.appendLine("mapping_compose=X is the footing length L, Y is the width B")
        text.appendLine("mapping_sheet=mark 1 runs along the width (short direction, spaced across the length), mark 2 runs along the length (long direction, spaced across the width), the reverse of the Compose frame")
        text.appendLine("")
        text.appendLine("# 3. what the exported sheet says itself: every text entity naming a mark or a direction")
        text.appendLine("named_lines=" + named.size)
        for (t in named) text.appendLine("  " + t)
        text.appendLine("bar_rows=" + barRows.size)
        for (t in barRows) text.appendLine("  " + t)
        if (named.isEmpty()) {
            text.appendLine("NOTE: the sheet names no mark and no direction, so statement 2 cannot be checked against it")
        }
        text.appendLine("")
        text.appendLine("# 4. the pre-registration this image is checked against, quoted with the commit that holds it")
        text.appendLine("prediction_commit=475870b66, in this base. Its body carries the superseded numbers: fcu 39.5, 26 bars of dia 18 at 125 mm, 21 of dia 16 at 100 mm, and the 38.13 to 40.90 window. Read the amendment below before reading that body")
        text.appendLine("prediction_engine_commit=93e003818, footing sheet: each mark carries the direction it belongs to, and the three frames are named. It introduces barDiaMmMark2 and yb2 = cover + dia1 + dia2 / 2.0, and it is an ancestor of the base a96fcd398")
        text.appendLine("prediction_inputs=colWidth 300, colLength 600, fcu 37, fy 360, soilCapacity 150, axialLoad 1260, axialServiceLoad 840, rebar diameter and spacing chosen by the engine, which the page takes as no input and prints on the result card")
        text.appendLine("prediction_plan=2050 by 3150 mm at a net 135 kPa")
        text.appendLine("prediction_mark1=29 bars of dia 18 at 111 mm: the short direction, running along the width and spaced across the length")
        text.appendLine("prediction_mark2=21 bars of dia 16 at 100 mm: the long direction, running along the length and spaced across the width")
        text.appendLine("prediction_load_window=zero up to about 1470 kN gives the same two diameters; the load moves the plan and the counts only. Above 1500 the long direction's bending passes its minimum and it also steps to dia 18")
        text.appendLine("prediction_fcu_window=35.36 to 37.84 at fy 360 on a 600 mm depth; 37 sits 0.75 MPa from the lower edge and 0.84 from the upper")
        text.appendLine("prediction_amendment=the first version of this prediction said 26 bars of dia 18 at 125 mm and 21 of dia 16 at 100 mm at fcu 39.5. It was wrong. It used a cover of 70 mm, which is the cover the sheet test passes to the drawing, where the design uses getMinCover() = 50: twenty millimetres on both effective depths moves the bars. At 39.5 the code gives 29 of dia 18 at 111 on both marks, so the original case could not have shown two diameters at all, and a frame from it would have looked like a regression in the fix. Corrected against the code at 475870b66 before any frame existed")
        text.appendLine("prediction_at_fcu25=at fcu 25 both directions independently land on 16 at 111, so that case never distinguished the directions either")
        text.appendLine("")
        text.appendLine("# 5. what a difference against an older sheet may be credited to: two causes, not one")
        text.appendLine("cause_1=each mark carries its own diameter, spacing and count. The sheet before it printed one governing selection on both marks, which is the defect the two-direction series fixes")
        text.appendLine("cause_2=the count basis changed as well. It was ceil((span - 100) / spacing) and is now ceil(span / spacing), and CalculatorEngine's own comment says why: the old count is short by up to half a bar per metre, and a 1500 mm footing at 12 mm @ 200 mm gave 7 bars, 528 mm2/m against the 565.5 mm2/m the engine's own minimum requires. On this case's 2750 mm at 111 mm that is 24 bars before and 25 after with nothing else touched")
        text.appendLine("baseline=the older sheet this is compared against was built before both changes, so a difference in the marks is not evidence of cause 1 alone")
        return text.toString()
    }

    /**
     * Writes what this run is, so an artifact folder says which page, which build and which device
     * made it. Without the build, a screenshot cannot prove anything six months later: the sha is the
     * one CI passed in, and the version name and code are read from the installed app itself.
     */
    private fun manifest(k: SampleKit) {
        val files = k.out.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }
        val sha = InstrumentationRegistry.getArguments().getString(SHA_ARG)
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        @Suppress("DEPRECATION")
        val versionCode = info?.versionCode ?: 0
        val text = StringBuilder()
        text.appendLine("page=" + page)
        text.appendLine("sha=" + (sha ?: "unknown"))
        text.appendLine("sha_source=" + (if (sha != null) "instrumentation argument $SHA_ARG" else "not supplied: CI did not pass GITHUB_SHA"))
        text.appendLine("version_name=" + (info?.versionName ?: "unknown"))
        text.appendLine("version_code=" + versionCode)
        text.appendLine("package=" + context.packageName)
        text.appendLine("device=" + Build.MANUFACTURER + " " + Build.MODEL)
        text.appendLine("sdk=" + Build.VERSION.SDK_INT)
        text.appendLine("locale=" + Locale.getDefault().toLanguageTag())
        text.appendLine("timestamp_ms=" + System.currentTimeMillis())
        text.appendLine("files=" + files.size)
        for (f in files) text.appendLine("  " + f.name + " " + f.length() + " bytes")
        k.write("manifest.txt", text.toString())
    }

    /** Types into a form field by its test tag, the way the page's own sample test does. */
    // ---------------------------------------------------------------------------------------------
    // The batch: one case per page, in the shape the stairs and footing cases established. Same step
    // names, so every page's artifacts land in the same files and the same gate reads them.
    //
    // A page is declared here by what the case needs to drive it, and nothing is filled in to make a
    // page look finished: where the form exposes no tagged input and no existing test drives it by
    // label, the case says so and the input-change step is red, which is the finding rather than a
    // reason to leave the step out.
    // ---------------------------------------------------------------------------------------------

    /**
     * How one page is driven. [tagged] are the field_<id> tags a FormValidationUi form exposes;
     * [labels] are the visible labels of a page that predates that form; [rows] are the repeated
     * column rows on the strip and raft pages, addressed by label and index. [changeTag] or
     * [changeLabel] names the single input this case changes for the before/after pair.
     */
    private class PageSpec(
        val open: String,
        val design: String? = null,
        val designText: String? = null,
        val tagged: List<Pair<String, String>> = emptyList(),
        /**
         * For a page that shows its fields in tabs: the test tag of the tab that holds each tagged field.
         *
         * A tab composes only its own fields, so a field on another tab is not in the tree at all and scrolling
         * to it times out. A field with no entry here is expected on the tab the page opens with.
         */
        val taggedTabs: Map<String, String> = emptyMap(),
        val labels: List<Pair<String, String>> = emptyList(),
        val labelsSub: List<Pair<String, String>> = emptyList(),
        val rows: List<Triple<String, Int, String>> = emptyList(),
        val pickLabel: String? = null,
        val pickOption: String? = null,
        val changeTag: String? = null,
        val changeLabel: String? = null,
        val changeSub: Boolean = false,
        val changeFrom: String = "",
        val changeTo: String = "",
        /** The steel grade to pick when the page's grade is a picker rather than a typed field. */
        val grade: Int? = null,
        /** For a page whose grade picker sits on an input tab: the tag of that tab. */
        val gradeTab: String? = null,
        /**
         * The DXF control, by the text it shows, for a page that exports from an ordinary button. Null means the
         * shared drawing toolbar icon, whose content description is drawing_export_dxf_desc.
         */
        val dxfText: String? = null,
        /**
         * The page's report control, named by the case rather than looked up: the string resource name, or the
         * literal text for a page that labels its button in the screen source. Null on both means the case has
         * not named one, and the PDF step fails saying so instead of guessing.
         *
         * The fallback this replaces read PageLabels.pdfRes[id], missed for every case whose id is not the
         * sweep's page id ("strip" against "strip_foundation", and the same for raft and pile), fell back to
         * "pdf_report", and then waited 20 s for a label the page never had. Run 48817203927 reported the strip
         * page had no export while both its buttons were in the dump at top=11022.
         */
        val pdfRes: String? = null,
        /** The report control's literal text, for a page whose button carries no string resource. */
        val pdfText: String? = null,
        /**
         * What the drawing frame is captured around. Null anchors it on the DXF control, which sits on the
         * drawing card of the interactive pages. A page whose drawing is a card in the result list names a text
         * that sits on that card instead.
         */
        val drawingAnchor: String? = null
    )

    /**
     * Every page the artifact matrix runs, in the matrix's own order (.github/workflows/page-artifacts.yml
     * PAGES). Stairs, footing and seismic have their own case functions rather than a PageSpec, and their report
     * controls are named there; the rest are checked against specFor below.
     */
    private val CASE_IDS = listOf(
        "stairs", "footing", "seismic", "beam", "column", "slab", "strip", "raft", "strap_footing", "pile",
        "retaining_wall", "shear_wall", "tank", "steel", "hordi_slab", "flat_slab", "waffle_slab", "post_tensioned"
    )
    private val DEDICATED_CASES = setOf("stairs", "footing", "seismic")

    /**
     * Every case names the report control it drives.
     *
     * The lookup this replaces read PageLabels.pdfRes[caseId], which keys the sweep's page ids: "strip" against
     * "strip_foundation", "raft" against "raft_foundation", "pile" against "pile_foundation". Every one of those
     * missed, fell back to "pdf_report", and waited 20 s for a label the page never had, so run 48817203927
     * reported the strip page had no export while its own dump carried both buttons. A fallback that lands on
     * something real for one page (steel, whose button does say pdf_report) is not evidence that it lands for
     * another, so no case may lean on one.
     */
    @Test
    fun everyArtifactCaseNamesItsOwnReportControl() {
        val problems = ArrayList<String>()
        for (id in CASE_IDS) {
            if (id in DEDICATED_CASES) continue
            val s = runCatching { specFor(id) }.getOrNull()
            if (s == null) { problems += id + ": no PageSpec, and not one of the dedicated cases"; continue }
            if (s.pdfRes == null && s.pdfText == null) problems += id + ": names no report control." + pageLabelsHint(id)
        }
        assertEquals("every artifact case must name the report control it drives:\n" + problems.joinToString("\n"),
            emptyList<String>(), problems)
    }

    /**
     * The artifact case ids and the sweep's page ids are two name spaces, and the three places they differ are
     * declared here rather than left to a fallback. A case id added to the matrix without either an entry in
     * PageLabels or a line in this map fails here, before a run spends twenty minutes finding out.
     */
    @Test
    fun theArtifactIdsAndTheSweepIdsAreDeclaredNotGuessed() {
        val sweepIdOf = mapOf("strip" to "strip_foundation", "raft" to "raft_foundation", "pile" to "pile_foundation")
        val problems = ArrayList<String>()
        for (id in CASE_IDS) {
            if (sweepIdOf.containsKey(id)) continue
            if (PageLabels.pdfRes.containsKey(id) || PageLabels.pdfLiteral.containsKey(id)) continue
            problems += id + ": no PageLabels entry and no declared sweep id"
        }
        for ((artifact, sweep) in sweepIdOf) {
            if (!PageLabels.pdfRes.containsKey(sweep) && !PageLabels.pdfLiteral.containsKey(sweep))
                problems += artifact + ": declared as \"" + sweep + "\", which PageLabels does not carry"
        }
        assertEquals("the two id sets must be joined by a declared map, not by a fallback:\n" + problems.joinToString("\n"),
            emptyList<String>(), problems)
    }

    /** The page ids of this batch, each with the recipe its case runs. */
    private fun specFor(id: String): PageSpec = when (id) {
        // Tagged forms (ValidatedNumberField): the same tags the footing and stairs cases use.
        "beam" -> PageSpec(
            pdfRes = "pdf_report",
            open = "home_beam", design = "beam_design_now",
            tagged = listOf(
                "span" to "6.0", "width" to "300", "height" to "500", "deadLoad" to "15",
                "liveLoad" to "10", "fcu" to "30", "barDiameter" to "16"
            ),
            changeTag = "span", changeFrom = "6.0", changeTo = "6.5",
            // The beam page keeps its fields on four input tabs and a tab composes only its own, so each
            // field is typed on the tab that holds it, which is how the page is used.
            taggedTabs = mapOf(
                "width" to "beam_tab_main_bars", "height" to "beam_tab_main_bars",
                "span" to "beam_tab_main_bars", "barDiameter" to "beam_tab_main_bars",
                "deadLoad" to "beam_tab_additional", "liveLoad" to "beam_tab_additional",
                "fcu" to "beam_tab_additional"
            ),
            gradeTab = "beam_tab_main_bars",
            grade = 420
        )
        "column" -> PageSpec(
            pdfRes = "pdf_report",
            open = "home_column_biaxial", design = "column_design_now",
            tagged = listOf(
                "width" to "300", "depth" to "300", "height" to "3.0", "deadLoad" to "350",
                "liveLoad" to "350", "fcu" to "30", "fy" to "420"
            ),
            changeTag = "deadLoad", changeFrom = "350", changeTo = "450"
        )
        "slab" -> PageSpec(
            pdfRes = "pdf_report",
            open = "home_slab", design = "slab_design_now",
            tagged = listOf(
                "shortSpan" to "4.0", "longSpan" to "5.0", "thickness" to "150", "deadLoad" to "6.0",
                "liveLoad" to "3.0", "fcu" to "30", "fy" to "420"
            ),
            changeTag = "shortSpan", changeFrom = "4.0", changeTo = "4.5"
        )
        // Label-driven forms: the labels and values StripSampleUiTest, RaftSampleUiTest, TankSampleUiTest
        // and FlatSlabSampleUiTest already drive on a device, reused here rather than guessed.
        "strip" -> PageSpec(
            pdfRes = "export_pdf",
            dxfText = "DXF",
            open = "strip_title", design = "calculate",
            labels = listOf(
                "Width B (mm, across)" to "1000", "Thickness (mm)" to "700",
                "Allowable soil (kPa)" to "250", "fcu (MPa)" to "30", "fy (MPa)" to "400",
                "Cover (optional)" to "50"
            ),
            changeLabel = "Thickness (mm)", changeFrom = "700", changeTo = "800"
        )
        "raft" -> PageSpec(
            pdfRes = "export_pdf",
            open = "raft_title", design = "calculate",
            labels = listOf("Length L (mm, y)" to "3000", "Cover (optional)" to "50"),
            rows = listOf(
                Triple("x (mm)", 0, "1000"), Triple("x (mm)", 1, "5000"),
                Triple("y (mm)", 0, "1500"), Triple("y (mm)", 1, "1500"),
                Triple("Pu (kN)", 0, "1200"), Triple("Pu (kN)", 1, "1200"),
                Triple("Ps (kN)", 0, "800"), Triple("Ps (kN)", 1, "800")
            ),
            changeLabel = "Length L (mm, y)", changeFrom = "3000", changeTo = "3600"
        )
        "tank" -> PageSpec(
            pdfRes = "pdf_report",
            open = "home_tank", design = "tank_start_design",
            labels = listOf("Height (m)" to "3.5", "Steel fy (MPa)" to "400"),
            changeLabel = "Height (m)", changeFrom = "3.5", changeTo = "4.0"
        )
        "flat_slab" -> PageSpec(
            pdfText = "PDF Report",
            open = "home_flat_slab", design = "fs_design_button",
            labels = listOf("Slab Thk (mm)" to "250"),
            changeLabel = "Slab Thk (mm)", changeFrom = "250", changeTo = "200"
        )
        // Label-driven, second group: pages whose fields are labelled OutlinedTextFields behind a shared
        // component (DesignInputField, StrapInputField, NumberField) rather than a tagged form. The label
        // text below is the English string each screen passes to that component.
        "retaining_wall" -> PageSpec(
            pdfRes = "pdf_report",
            open = "home_retaining_wall", design = "rw_analyze",
            labels = listOf(
                "Height (m)" to "3.0", "Wall Length (m)" to "6.0", "Soil Density (kN/m\u00b3)" to "18",
                "Friction Angle (\u00b0)" to "30", "Surcharge (kN/m\u00b2)" to "10",
                "Concrete fcu (MPa)" to "25", "Steel fy (MPa)" to "360"
            ),
            changeLabel = "Height (m)", changeFrom = "3.0", changeTo = "4.0"
        )
        "waffle_slab" -> PageSpec(
            pdfText = "Export PDF",
            open = "home_waffle_slab", design = "waffle_slab_design_button",
            labels = listOf("Lx (mm)" to "5000", "Ly (mm)" to "6000"),
            changeLabel = "Lx (mm)", changeFrom = "5000", changeTo = "5500"
        )
        // The strap page labels its fields through lbl_p1_edge, lbl_p2_int, lbl_distance_cc, lbl_width_b1 and its
        // siblings, steel_fcu_mpa and steel_fy_mpa. The "fcu (MPa)" this case used to ask for is another resource's
        // text and matched nothing on this page in either locale, which is why the first strap run timed out on the
        // first field it tried.
        //
        // Every input is set here rather than left to the page's defaults. The defaults (1200 and 1800 kN over 5 m
        // at 150 kPa on 300 mm columns) are a footing that cannot carry the load: the engine reports "Footing 1:
        // K > K_bal, increase the depth" and then prints 587 dia16 at 10.1 mm, so an artifact run on them would be
        // a sheet of numbers no one can read, and the refusal this case exists to show would be lost among them.
        // These are the pinned medium-case inputs, the same ones StrapFootingBarSelectionRegressionTest uses: on
        // them the footings design and exactly one row is refused, the strap beam top mat.
        //
        // Its exports are ordinary buttons on the result list, not the interactive drawing toolbar whose icon
        // carries drawing_export_dxf_desc: the report button is export_pdf (PageLabels already records that), the
        // DXF button is the literal "DXF", and the drawing the case frames is the card the view-mode chips sit on.
        "strap_footing" -> PageSpec(
            pdfRes = "export_pdf",
            open = "home_strap_footing", design = "calculate",
            labels = listOf(
                "P1 (Edge) kN" to "600", "P2 (Int) kN" to "900", "Distance C/C (m)" to "4.0",
                "Width (b1)" to "350", "Depth (a1)" to "450", "Width (b2)" to "400", "Depth (a2)" to "500",
                "Soil Capacity (kPa)" to "180", "Concrete fcu (MPa)" to "28", "Steel fy (MPa)" to "420",
                "Strap Beam Width (mm)" to "400", "Main Bar Diameter (mm)" to "18", "Cover (mm)" to "75"
            ),
            changeLabel = "Concrete fcu (MPa)", changeFrom = "28", changeTo = "30",
            dxfText = "DXF", drawingAnchor = "Plan"
        )
        "shear_wall" -> PageSpec(
            pdfRes = "sw_export_pdf",
            dxfText = "DXF",
            open = "home_shear_wall", design = "sw_design_button",
            labels = listOf(
                "Wall Length (mm)" to "3000", "Wall Thk (mm)" to "200",
                "Story Height (m)" to "3.0", "No. of Stories" to "5"
            ),
            changeLabel = "Wall Thk (mm)", changeFrom = "200", changeTo = "250"
        )
        // The post-tensioned page's labels are one literal bilingual string per field ("Span (m) / \u0627\u0644\u0628\u062d\u0631"),
        // so it is matched on the English half, and its design control is a literal too.
        "post_tensioned" -> PageSpec(
            pdfText = "PDF",
            dxfText = "DXF",
            open = "home_post_tensioned", designText = "Calculate",
            labelsSub = listOf(
                "Span (m)" to "8.0", "Width (mm)" to "3000", "Depth (mm)" to "250",
                "Cover (mm)" to "40", "fcu (MPa)" to "30", "fy (MPa)" to "420"
            ),
            changeLabel = "Span (m)", changeSub = true, changeFrom = "8.0", changeTo = "9.0"
        )
        // The hordi page has no numeric field to change: its inputs are dropdowns. The input change is a
        // selection, which is still a change of input the page has to respond to.
        "hordi_slab" -> PageSpec(
            pdfRes = "hordi_btn_export_pdf",
            open = "home_hordi_slab", design = "hordi_slab_design_button",
            pickLabel = "Support condition (deflection check)", pickOption = "Simply supported",
            changeFrom = "the page default support condition", changeTo = "Simply supported"
        )
        // Left for the first run's dumps: the steel page is seventeen fields with labels split between
        // stringResource and a literal parameter, and the pile page keeps its selectors in read-only
        // dropdowns and its numbers in PileInputField. A read against a real 01-page dump beats a guess.
        "pile" -> PageSpec(open = "home_pile", design = "pile_design_button",
            pdfRes = "pile_pdf_report")
        // The steel page names pdf_report because that is the label the old fallback resolved to and its
        // step passed on; it is named here rather than looked up, so a change on the page shows up as a
        // failing case instead of as a fallback that happens to keep working.
        "steel" -> PageSpec(open = "home_steel", design = "steel_design_warehouse",
            pdfRes = "pdf_report")
        else -> throw AssertionError(
            "no artifact case is wired for page '" + id + "': add it to specFor() in PageArtifactTest " +
                "and to the matrix in .github/workflows/page-artifacts.yml"
        )
    }

    /** One page, one artifact set, in the shape the stairs and footing cases established. */
    private fun pageCase(k: SampleKit, id: String, s: PageSpec) {
        k.open(s.open)
        for ((tag, value) in s.tagged) {
            s.taggedTabs[tag]?.let { openTab(k, it) }
            setTaggedField(tag, value)
        }
        for ((label, value) in s.labels) k.setField(label, value)
        for ((label, value) in s.labelsSub) setFieldSub(k, label, value)
        for ((label, index, value) in s.rows) setFieldAt(k, label, index, value)
        k.hideKeyboard()
        // A page whose steel grade is a picker needs one chosen before Design, or the page refuses to design.
        s.grade?.let {
            s.gradeTab?.let { tab -> openTab(k, tab) }
            BeamGradePicker.select(rule, it)
        }

        val design = designMatcher(k, s)
        val beforeDesign = k.screenTexts()
        if (design != null) {
            k.tap(design)
            val moved = runCatching { k.waitTextChanged(beforeDesign, 120000) }.isSuccess
            if (!moved) {
                k.failures += "DESIGN " + (s.design ?: s.designText) +
                    ": the page showed the same text after the design tap within 120s"
            }
        } else {
            k.failures += "DESIGN: no design control is declared for this page, so the case could not ask it to design"
        }
        k.dump("01-page")
        k.shot("01-page")

        // Where this page puts its export controls, named by the page rather than assumed from the drawing pages:
        // the interactive ones carry drawing_export_dxf_desc on a toolbar icon, the label-driven ones export from
        // buttons of their own, and a page whose drawing is a card in the result list anchors the frame on it.
        val dxfButton = s.dxfText?.let { hasText(it) and hasClickAction() } ?: k.RD("drawing_export_dxf_desc")
        val dxfWhat = s.dxfText?.let { "the button whose text is \"" + it + "\"" }
            ?: "the shared drawing toolbar icon (drawing_export_dxf_desc)"
        val drawingAnchor = s.drawingAnchor?.let { k.L(it) } ?: dxfButton

        k.step("drawing frame") {
            k.shotCard("08-drawing", drawingAnchor)
        }

        // The PDF control comes from PageLabels, the table the sweep already drives every page with: the strap,
        // strip and raft pages export through export_pdf rather than the drawing pages' pdf_report, and a few
        // pages label the button with a literal instead of a resource. Reading the table here is what keeps this
        // case and the sweep from disagreeing about where a page's report button is.
        k.step("pdf") {
            pdfStep(k, "02-report", s.pdfRes, s.pdfText, id)
        }

        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", dxfButton, dxfWhat)) return@step
            val dxf = exportDxf(k, "03-drawing", dxfButton)
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder"
            } else {
                val st = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + st.entities +
                        "\ntypes=" + st.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + st.layers.joinToString("|") +
                        "\nparse_error=" + (st.parseError ?: "none") + "\n"
                )
                if (st.parseError != null || st.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (st.parseError ?: "0 entities") + ")"
                }
            }
        }

        k.step("input change") {
            val tag = s.changeTag
            val label = s.changeLabel
            val pick = s.pickLabel
            if (design == null || (tag == null && label == null && pick == null)) {
                k.failures += "INPUT CHANGE: no driven input is declared for this page yet, so the " +
                    "before/after pair was not run. The page's own 01-page dump is what that recipe is " +
                    "written from; leaving the step out would score the page as if it had one."
                return@step
            }
            val beforeDump = k.dump("04-before-input-change")
            val beforeLines = beforeDump.lines().filter { it.isNotBlank() }.toSet()
            if (tag != null) {
                s.taggedTabs[tag]?.let { openTab(k, it) }
                setTaggedField(tag, s.changeTo)
            } else if (label != null) {
                if (s.changeSub) setFieldSub(k, label, s.changeTo) else k.setField(label, s.changeTo)
            } else if (pick != null) {
                k.pick(pick, s.pickOption ?: "")
            }
            k.hideKeyboard()
            k.tap(design)
            runCatching { k.waitTextChanged(beforeLines, 120000) }
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            val field = tag ?: label ?: pick ?: ""
            k.write("06-input-change.txt",
                "field=" + field + "\nfrom=" + s.changeFrom + "\nto=" + s.changeTo +
                    "\nlines_before=" + beforeLines.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + changed.isNotEmpty() + "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "INPUT CHANGE: " + field + " " + s.changeFrom + " -> " + s.changeTo +
                    " left every visible line of the page unchanged"
            }
        }
    }

    /** The page's design control, whether it is a string resource or a literal label. */
    private fun designMatcher(k: SampleKit, s: PageSpec): SemanticsMatcher? {
        if (s.design != null) return k.R_(s.design)
        val text = s.designText ?: return null
        return hasText(text, substring = true) and hasClickAction()
    }

    /** The field whose label merely contains [label], for a label that carries more than the English text. */
    private fun setFieldSub(k: SampleKit, label: String, value: String) {
        val m = (hasText(label, substring = true) and hasSetTextAction()) or
            (hasSetTextAction() and hasAnyDescendant(hasText(label, substring = true)))
        var tries = 0
        while (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty() && tries++ < 40) {
            k.smallUp()
            rule.waitForIdle()
        }
        k.scrollTo(m)
        if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
            k.failures += "FIELD " + label + " (substring): no match on the page"
            return
        }
        rule.onAllNodes(m)[0].performTextReplacement(value)
        rule.waitForIdle()
    }

    /** The nth field carrying [label], for the repeated column rows on the strip and raft pages. */
    private fun setFieldAt(k: SampleKit, label: String, index: Int, value: String) {
        val m = (k.L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(k.L(label)))
        var tries = 0
        while (rule.onAllNodes(m).fetchSemanticsNodes().size <= index && tries++ < 40) {
            k.smallUp()
            rule.waitForIdle()
        }
        k.scrollTo(m)
        if (rule.onAllNodes(m).fetchSemanticsNodes().size <= index) {
            k.failures += "FIELD " + label + "[" + index + "]: not enough matches"
            return
        }
        rule.onAllNodes(m)[index].performTextReplacement(value)
        rule.waitForIdle()
    }

    /**
     * Open an input tab by its test tag, for a page whose fields live behind tabs.
     *
     * The page composes only the open tab's fields, so a field on another tab is not in the tree at all and
     * scrolling to it would time out. Tapping the tab first is what a person does, and it keeps the artifact a
     * picture of the page as it is used rather than of every tab at once.
     */
    private fun openTab(k: SampleKit, tabTag: String) {
        k.tap(hasTestTag(tabTag))
    }

    private fun setTaggedField(id: String, value: String) {
        val tag = hasTestTag("field_" + id)
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(tag) }
            rule.onAllNodes(tag).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodes(tag)[0].performTextReplacement(value)
        rule.waitForIdle()
    }

    /** Every .dxf the app has written, by absolute path, in the folders its exporters use. */
    private fun dxfFiles(): Map<String, File> {
        val documents = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
        // The frames page's exporter writes to getExternalFilesDir(null), one folder above Documents, so that
        // folder is searched as well: without it the DXF is written and reported as a page that wrote none.
        return listOf(documents, File(documents, "DXF"), context.getExternalFilesDir(null) ?: context.cacheDir, context.cacheDir)
            .flatMap { d -> d.listFiles().orEmpty().filter { it.extension.equals("dxf", true) } }
            .associateBy { it.absolutePath }
    }

    /**
     * Taps the page's DXF button and copies the file the app writes, as <name>.dxf.
     *
     * DxfQuickExport writes the file first and then opens the platform share sheet, so the file exists
     * whether or not a share target is there; the sheet is what breaks a test, not the export. Both
     * chooser and send are intercepted so the sheet never takes the foreground, and the foreground is
     * recovered anyway in case a device still shows it.
     */
    private fun exportDxf(k: SampleKit, name: String, button: SemanticsMatcher, waitMs: Long = 60000): File? {
        val before = dxfFiles().keys
        val chooser = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CHOOSER), null, true)
        val send = instrumentation.addMonitor(IntentFilter(Intent.ACTION_SEND), null, true)
        fun newest(): File? = dxfFiles().filterKeys { it !in before }.values
            .filter { it.length() > 100 }.maxByOrNull { it.lastModified() }
        try {
            for (attempt in 1..2) {
                if (attempt == 2) { k.settleForeground(); k.heal() }
                k.tapClickable(button)
                val deadline = System.currentTimeMillis() + waitMs / 2
                while (System.currentTimeMillis() < deadline) {
                    if (newest() != null) {
                        android.os.SystemClock.sleep(1500)
                        val written = newest() ?: return null
                        val copy = File(k.out, name + ".dxf")
                        written.copyTo(copy, overwrite = true)
                        k.settleForeground()
                        return copy
                    }
                    android.os.SystemClock.sleep(1000)
                }
            }
            return null
        } finally {
            instrumentation.removeMonitor(chooser)
            instrumentation.removeMonitor(send)
        }
    }

    private fun pdfPageCount(f: File): Int = runCatching {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { it.pageCount }
        }
    }.getOrDefault(0)

    companion object {
        const val PAGE_ARG = "pageArtifact"
        const val SHA_ARG = SampleKit.SHA_ARG
    }
}
