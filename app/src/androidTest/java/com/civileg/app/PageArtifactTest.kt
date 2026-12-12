package com.civileg.app

import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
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

        k.step("declared continuity report") { pdfStep(k, "08-continuity-report") }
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

        // The engine states this on every isolated footing it designs: the punching check is the interior case, and an
        // edge or corner column is not checked. It is scope, not a fault, so it belongs where the verdict is. Both
        // surfaces owe it: the page in the language it is showing, resolved from the resource, and the report in the
        // engine's English. Until the engine's field reached FootingResult, neither printed it and every structural
        // check stayed green, which is why the sentence is asserted by name rather than left to a screenshot.
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        requireStrings(
            k, "footing",
            onPage = listOf(context.getString(com.civileg.app.R.string.footing_punching_interior_only)),
            inReport = listOf(com.civileg.app.domain.calculations.ecp.ECPFooting.PUNCHING_INTERIOR_ONLY)
        )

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
        k.step("pdf") { pdfStep(k) }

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
     * The device's own clocks, written beside the artifact so a suspended emulator is visible in the run.
     *
     * Both completed frames runs stopped at the solve step with the app on the design hub, and the wall clock across one
     * of them jumped about 65 minutes inside a three-and-a-half minute test. A suspension that re-creates the activity
     * explains that, and nothing in the artifact said when it happened. These stamps make the next occurrence a fact in
     * the folder rather than an inference from a dump.
     */
    private fun stamp(k: SampleKit, name: String) {
        k.write("clock-" + name + ".txt",
            "wall_ms=" + System.currentTimeMillis() +
                "\nelapsed_ms=" + android.os.SystemClock.elapsedRealtime() +
                "\nuptime_ms=" + android.os.SystemClock.uptimeMillis() + "\n"
        )
    }

    /**
     * The frames page: empty canvas with the start panel, a template pressed, a solve, the two exports and the tables.
     *
     * The page must still be the frames page at the solve step. Two runs found it back on the design hub there, at the
     * hub's own scroll position, with the device clock jumped - which is what an activity re-creation does to a
     * navigation graph. So the case checks the page is still there, and if it is not it re-opens it once and says so in
     * 12-recreated.txt. That is not a silent retry: a case that quietly recovers reports green over a defect.
     */
    private fun frame(k: SampleKit) {
        k.open("home_frame")
        k.hideKeyboard()
        stamp(k, "01-open")
        // The page opens on its canvas with the start panel over it. At zero nodes the two template cards are the only
        // input there is, so they are what the first frame has to show.
        k.shot("09-start-panel-top")
        scrollStartPanel(k, toEnd = true)
        k.shot("01-page")
        k.dump("01-page")

        k.step("start panel") {
            // Presence, not layout: both card titles are in the tree. Whether the cards are on the glass with the
            // canvas behind them is what 01-page.png answers, and no assertion over the semantics tree can answer it.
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
            stamp(k, "02-after-input-change")
        }

        k.step("model on the page") {
            // A model is proved by the page's own summary chip, which is drawn only when one exists, and never by the
            // absence of something else: the tool hint beside it ("start with joint, then support, then member") is
            // drawn on any unsolved page, with or without a model, and the Solve control is drawn on an empty page too,
            // only disabled. Asking for a label that is drawn either way is what let an earlier guard pass on a page
            // with nothing on it and leave the failure to surface three steps later.
            if (!k.exists(k.RD("frame_model_summary"))) {
                val here = k.screenTexts().take(12).joinToString(" | ")
                k.shot("12-recreated-before")
                if (!k.exists(k.R_("frame_title"))) {
                    k.open("home_frame")
                    k.hideKeyboard()
                }
                scrollStartPanel(k, toEnd = false)
                // Three failures wear the same face here and the artifact has to name which one it was: a Create control
                // that is not on the canvas, a card that ignores the press, and a card that takes the press and creates
                // nothing. Only the last is a page defect.
                val target = k.RN("frame_start_use") and hasClickAction() and hasAnyAncestor(startPanel(k))
                val targetFound = rule.onAllNodes(target).fetchSemanticsNodes().isNotEmpty()
                val before = k.screenTexts()
                var responded = false
                if (targetFound) {
                    runCatching {
                        k.tap(target)
                        responded = runCatching { k.waitTextChanged(before, 60000) }.isSuccess
                    }
                }
                rule.waitForIdle()
                val after = k.screenTexts()
                val changed = after - before
                val modelNow = k.exists(k.RD("frame_model_summary"))
                k.write("12-recreated.txt",
                    "page_before: " + here + "\n" +
                        "create_control_found=" + targetFound + "\n" +
                        "press_registered=" + responded + "\n" +
                        "lines_changed=" + changed.size + "\n" +
                        "model_present_after=" + modelNow + "\n" +
                        "changed: " + changed.take(8).joinToString(" | ") + "\n" +
                        "action=re-opened the page if it was not the frames page, then pressed the same template card again\n"
                )
                k.shot("12-recreated-after")
                stamp(k, "03-after-recreate")
                when {
                    !targetFound ->
                        k.failures += "MODEL: the start panel's Create control was not on the canvas, so nothing could be created"
                    !responded ->
                        k.failures += "MODEL: the template card ignored the press - the page's text did not change at all"
                    !modelNow ->
                        k.failures += "MODEL: the card was pressed and the page changed, but no model appeared (no summary chip)"
                }
            }
        }

        k.step("solve") {
            // Solve only. Every condition here is about the model that is on the glass, and none of them is satisfied
            // by text changing anywhere on the page: a snackbar, a hint that clears, or a redraw of the summary would
            // all pass a "the page changed" wait while the analysis never ran.
            //
            // Before the press: the frames workspace is on the glass, exactly one model summary is displayed, and the
            // member strip is still showing its unsolved line. The press is made on the control itself, never through
            // the kit's tap: that tap scrolls the matcher into view first, and scrollTo() heals a page that reports no
            // scrollable by pressing Back. This canvas has no scrollable by design, so the heal can leave the page for
            // the design hub before the press lands, which is one of the two ways a run has been found on the hub at
            // this step. The attempt is written before the click and the outcome only after the click returns, so the
            // artifact cannot claim a press that never happened.
            stamp(k, "04-before-solve")
            val workspaceBefore = frameWorkspaceOnGlass(k)
            val summaryBefore = frameSummary(k)
            val placeholderBefore = existsText(frameUnsolvedLine)
            val stripBefore = frameResultsStripTag()
            k.write("08-solve-before.txt",
                "workspace_displayed=" + workspaceBefore + "\n" +
                    "model_summaries_displayed=" + summaryBefore.first + "\n" +
                    "model_summary_content=" + summaryBefore.second + "\n" +
                    "unsolved_placeholder=" + placeholderBefore + "\n" +
                    "results_strip_tag=" + stripBefore + "\n" +
                    "screen=" + frameScreenMark(k) + "\n"
            )
            val notReady = when {
                !workspaceBefore -> "the frames workspace is not displayed"
                summaryBefore.first != 1 ->
                    "there are " + summaryBefore.first + " displayed model summaries, and exactly one is required"
                summaryBefore.second.isBlank() -> "the displayed model summary carries no text, so the model cannot be identified"
                !placeholderBefore ->
                    "the strip is not showing its unsolved line, so the page is not in the state this step starts from"
                stripBefore != FRAME_STRIP_UNSOLVED ->
                    "the results strip reports \"" + stripBefore + "\" before the press, not the unsolved tag, so " +
                        "there is already a result on the page that this press would not have produced"
                else -> ""
            }
            if (notReady.isNotEmpty()) {
                k.failures += "SOLVE: " + notReady + " before the press, so no press was made. 08-solve-before.txt holds the screen"
                runCatching { k.dump("FAILED-solve-before") }
                runCatching { k.shot("FAILED-solve-before") }
                return@step
            }

            val control = frameSolveControl()
            val unpressable = frameControlState(control)
            k.write("08-solve-press-attempted.txt",
                "control=" + control.description + "\n" +
                    "state=" + (if (unpressable.isEmpty()) "displayed and enabled" else unpressable) + "\n" +
                    "screen=" + frameScreenMark(k) + "\n" +
                    "press=attempted, not yet performed\n"
            )
            if (unpressable.isNotEmpty()) {
                k.failures += "PRESS solve: " + unpressable + ", so no press was made. 08-solve-press-attempted.txt holds the screen"
                runCatching { k.dump("FAILED-solve-press") }
                runCatching { k.shot("FAILED-solve-press") }
                return@step
            }
            val clicked = runCatching { rule.onAllNodes(control)[0].performClick() }
            rule.waitForIdle()
            k.write("08-solve-press-performed.txt",
                "press=performed=" + clicked.isSuccess + "\n" +
                    "error=" + (clicked.exceptionOrNull()?.javaClass?.simpleName ?: "none") + "\n" +
                    "screen=" + frameScreenMark(k) + "\n" +
                    "note=a performed press is not a result: the result is asserted below, on the same workspace\n"
            )

            // After the press: still in this workspace, the same one model summary carrying the same content, both of
            // the strip's placeholder lines gone, a result whose own member and node ids are this fixture's, and a
            // designed card for a member that result designed. What this proves is a fresh Solve of this fixture's
            // model: the ids do not change when an input changes, so it does not claim which revision was solved.
            // The
            // summary's content is the model's identity (joints, members, code), so an equal before and after says the
            // page solved the model it was showing and did not swap to another. The strip's "no designed members" line
            // is a distinct failure, not a slow one: it says the solve ran and designed nothing.
            var workspace = false
            var summaryCount = 0
            var summaryText = ""
            var stripTag = ""
            var cardIds: List<String> = emptyList()
            var unsolved = true
            var noCards = false
            val deadline = System.currentTimeMillis() + 180000
            while (System.currentTimeMillis() < deadline) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
                workspace = frameWorkspaceOnGlass(k)
                val summary = frameSummary(k)
                summaryCount = summary.first
                summaryText = summary.second
                stripTag = frameResultsStripTag()
                cardIds = frameDesignedCardIds()
                unsolved = existsText(frameUnsolvedLine)
                noCards = existsText(frameNoCardsLine)
                if (!workspace || noCards) break
                if (summaryCount == 1 && summaryText == summaryBefore.second && !unsolved &&
                    frameStripIdentity(stripTag) != null && cardIds.isNotEmpty()
                ) break
                android.os.SystemClock.sleep(1000)
            }
            val identity = frameStripIdentity(stripTag)
            val resultMembers = identity?.first ?: emptyList()
            val resultNodes = identity?.second ?: emptyList()
            // A card belongs to the result strip when its member is one the result designed. An empty identity cannot
            // vouch for any card, so it vouches for none.
            val strayCards = cardIds.filter { id -> resultMembers.none { it.toString() == id } }
            k.write("08-solve-result.txt",
                "press_performed=" + clicked.isSuccess + "\n" +
                    "workspace_displayed=" + workspace + "\n" +
                    "model_summaries_displayed=" + summaryCount + "\n" +
                    "model_summary_content=" + summaryText + "\n" +
                    "same_model=" + (summaryText == summaryBefore.second) + "\n" +
                    "unsolved_placeholder=" + unsolved + "\n" +
                    "empty_placeholder=" + noCards + "\n" +
                    "results_strip_tag=" + stripTag + "\n" +
                    "result_member_ids=" + resultMembers + "\n" +
                    "result_node_ids=" + resultNodes + "\n" +
                    "designed_cards_displayed=" + cardIds.size + "\n" +
                    "designed_card_member_ids=" + cardIds + "\n" +
                    "cards_outside_the_result=" + strayCards + "\n" +
                    "identity_note=the ids are the result's own, and this fixture's portal is nodes " +
                    FRAME_PORTAL_NODE_IDS + " and members " + FRAME_PORTAL_MEMBER_IDS +
                    ". They name the fixture model, not an edited revision: an edit that keeps the ids keeps the " +
                    "tag, so this is a fresh Solve smoke test on this model and not proof that a particular " +
                    "edited revision was the one solved\n" +
                    "screen=" + frameScreenMark(k) + "\n"
            )
            stamp(k, "05-after-solve")
            k.shot("10-solved-canvas")
            when {
                !workspace ->
                    k.failures += "SOLVE: the case was not on the frames workspace after the press, so no result can " +
                        "be attributed to it. 08-solve-result.txt holds the screen"
                noCards ->
                    k.failures += "SOLVE: the strip reports no designed members after the press, so the solve ran and " +
                        "designed nothing. 08-solve-result.txt holds the screen"
                summaryCount != 1 ->
                    k.failures += "SOLVE: the model summary is not displayed exactly once after the press (" +
                        summaryCount + "), so the workspace no longer shows the model it was solved for"
                summaryText != summaryBefore.second ->
                    k.failures += "SOLVE: the model summary changed from \"" + summaryBefore.second + "\" to \"" +
                        summaryText + "\", so the page is no longer showing the model it solved"
                unsolved ->
                    k.failures += "SOLVE: the strip's unsolved line is still displayed after the press, so no " +
                        "calculated result replaced it in this workspace"
                identity == null ->
                    k.failures += "SOLVE: the results strip reports \"" + stripTag + "\", not a solved result with " +
                        "member and node ids, so no result is behind the page's solved state"
                resultMembers.sorted() != FRAME_PORTAL_MEMBER_IDS ->
                    k.failures += "SOLVE: the result behind the page designs members " + resultMembers +
                        ", and this fixture's portal is members " + FRAME_PORTAL_MEMBER_IDS +
                        ", so the result does not belong to the model this case built"
                resultNodes.sorted() != FRAME_PORTAL_NODE_IDS ->
                    k.failures += "SOLVE: the result behind the page carries nodes " + resultNodes +
                        ", and this fixture's portal is nodes " + FRAME_PORTAL_NODE_IDS +
                        ", so the result does not belong to the model this case built"
                cardIds.isEmpty() ->
                    k.failures += "SOLVE: no designed member card was displayed within 180 s, so no calculated result " +
                        "replaced the unsolved line in this workspace. 08-solve-result.txt holds the screen"
                strayCards.isNotEmpty() ->
                    k.failures += "SOLVE: displayed member cards " + strayCards +
                        " are for members the result behind the strip did not design (" + resultMembers + "), so a " +
                        "card on the glass does not belong to that result"
            }
            if (!clicked.isSuccess) {
                k.failures += "PRESS solve: the click on the displayed, enabled control did not return normally (" +
                    (clicked.exceptionOrNull()?.javaClass?.simpleName ?: "unknown") + ")"
            }
            if (!k.exists(k.RD("frame_tab_results"))) {
                k.failures += "SOLVE: the result-tables control is not on the page after Solve"
            }
        }

        k.step("dxf") {
            // The exporters live in the page's app-bar menu; both run against the model the solve read.
            k.settleForeground()
            dismissStrayDialog(k)
            if (!framePressInPlace(k, frameControl(k, k.RD("frame_more_actions")), "09-dxf-more")) return@step
            val dxf = frameControl(k, k.R_("frame_export_dxf"))
            bringIntoView(dxf)
            dxfStep(k, dxf)
            stamp(k, "06-after-dxf")
        }

        k.step("pdf") {
            k.settleForeground()
            dismissStrayDialog(k)
            if (!framePressInPlace(k, frameControl(k, k.RD("frame_more_actions")), "09-pdf-more")) return@step
            val pdf = frameControl(k, k.R_("frame_export_pdf"))
            bringIntoView(pdf)
            pdfStep(k, "02-report", label = "frame_export_pdf", control = pdf)
            stamp(k, "07-after-pdf")
        }

        k.step("result tables") {
            // Last, because the sheet covers the app bar and the exports above need it. The drawing and the cards are
            // already captured, so a failure here cannot cost the frames Ahmed has to see.
            k.settleForeground()
            if (!framePressInPlace(k, frameControl(k, k.RD("frame_tab_results")), "09-tables-open")) return@step
            k.settleForeground()
            k.shot("11-result-tables")
            k.dump("11-result-tables")
            stamp(k, "08-after-tables")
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

    /** The two tag prefixes the frames page sets on its results strip; see frameResultsTag in FrameWorkspaceScreen. */
    private val FRAME_STRIP_UNSOLVED = "frame_results_strip_unsolved"
    private val FRAME_STRIP_SOLVED_PREFIX = "frame_results_strip_solved:"

    /**
     * The ids the start-panel portal actually has, from FrameAnalysisEngine.createSimplePortalFrame: nodes 1..4 and
     * members 1..3. The solved strip tag carries the ids of the result on the screen, so comparing it to these says
     * the result belongs to this fixture model rather than to some other frame that happens to have the same counts.
     * They do not say which revision of the inputs was solved: an edit that keeps the ids keeps the tag, so the run is
     * a fresh Solve on this fixture, not proof that a particular edited revision was the one solved.
     */
    private val FRAME_PORTAL_NODE_IDS = listOf(1, 2, 3, 4)
    private val FRAME_PORTAL_MEMBER_IDS = listOf(1, 2, 3)

    /** The strip's line before a solve has produced anything, and the line it shows when a solve designed nothing. */
    private val frameUnsolvedLine = "\u0635\u0641 \u0627\u0644\u0646\u062a\u0627\u0626\u062c \u2014 \u064a\u0638\u0647\u0631 \u0628\u0639\u062f \u0627\u0644\u062d\u0644"
    private val frameNoCardsLine = "\u0644\u0627 \u062a\u0648\u062c\u062f \u0623\u0639\u0636\u0627\u0621 \u0645\u0635\u0645\u0645\u0629 \u0628\u0639\u062f"

    private fun existsText(text: String, substring: Boolean = false): Boolean =
        runCatching { rule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }
            .getOrDefault(false)

    /** How many nodes matching this matcher are on the glass, not merely composed. */
    private fun displayedCount(m: SemanticsMatcher): Int {
        val viewport = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull() ?: return 0
        return runCatching {
            rule.onAllNodes(m).fetchSemanticsNodes().count { n ->
                val b = n.boundsInRoot
                b.width > 0f && b.height > 0f && b.top >= viewport.top - 1f && b.bottom <= viewport.bottom + 1f
            }
        }.getOrDefault(0)
    }

    /**
     * The frames workspace is on the glass: its title and the Solve label are both drawn there, nowhere else.
     *
     * Both are counted as displayed, not as composed. A page that has scrolled its app bar away, or a hub behind a
     * window that still answers the semantics tree, is not the workspace this step is about.
     */
    private fun frameWorkspaceOnGlass(k: SampleKit): Boolean =
        displayedCount(k.R_("frame_title")) >= 1 && displayedCount(frameSolveLabel()) >= 1

    private fun frameSolveLabel(): SemanticsMatcher = hasText("Solve") or hasText("\u062d\u0644")

    /** Every text under a node, its own included, in the merged tree. */
    private fun textsUnder(node: SemanticsNode): List<String> {
        val out = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
            n.children.forEach { walk(it) }
        }
        walk(node)
        return out
    }

    /**
     * The displayed model summary: how many chips are on the glass, and the text the one chip carries.
     *
     * The chip is a Surface with a content description of its own (frame_model_summary) and the summary as its child
     * text, so the count comes from the described node and the content from the text underneath it. The content is the
     * model's shape - bay and storey counts, node and member counts, the design code - which is what lets the step say
     * the page still shows the same shape of model after the press. It is not a revision: two models with the same
     * counts and code read the same here, which is why the strip's ids are checked too.
     */
    private fun frameSummary(k: SampleKit): Pair<Int, String> {
        val viewport = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
            ?: return 0 to ""
        val shown = runCatching {
            rule.onAllNodes(k.RD("frame_model_summary")).fetchSemanticsNodes().filter { isDisplayed(it, viewport) }
        }.getOrDefault(emptyList())
        return shown.size to (if (shown.size == 1) textsUnder(shown[0]).joinToString(" | ") else "")
    }

    private fun isDisplayed(node: SemanticsNode, viewport: Rect): Boolean {
        val b = runCatching { node.boundsInRoot }.getOrNull() ?: return false
        return b.width > 0f && b.height > 0f &&
            b.top >= viewport.top - 1f && b.bottom <= viewport.bottom + 1f
    }

    /**
     * The displayed results strip's own tag, or an empty string when exactly one strip is not on the glass.
     *
     * The strip sets this tag itself, from the result that is on the screen (see frameResultsTag in
     * FrameWorkspaceScreen): "frame_results_strip_unsolved" with no result behind the page, and
     * "frame_results_strip_solved:<member ids>|<node ids>" when there is one. So the tag is not the page's opinion that
     * it is solved: it is built from the result's own member and node ids, and the case can compare those to the ids
     * this fixture's model has.
     */
    private fun frameResultsStripTag(): String {
        val viewport = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull() ?: return ""
        val m = SemanticsMatcher("the results strip's own tag") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("frame_results_strip") == true
        }
        val shown = runCatching {
            rule.onAllNodes(m).fetchSemanticsNodes().filter { isDisplayed(it, viewport) }
        }.getOrDefault(emptyList())
        if (shown.size != 1) return ""
        return shown[0].config.getOrNull(SemanticsProperties.TestTag) ?: ""
    }

    /**
     * How many designed member cards are displayed.
     *
     * Each card is tagged with the member the result designed for it, so a card on the glass is a member the solve
     * designed, not a row the strip drew to fill the space. Displayed, not composed: a card in a strip scrolled off the
     * page is not a result a reader has seen.
     */
    private fun frameDesignedCardIds(): List<String> {
        val viewport = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull() ?: return emptyList()
        val m = SemanticsMatcher("a designed member card") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("frame_result_member_") == true
        }
        return runCatching {
            rule.onAllNodes(m).fetchSemanticsNodes().filter { isDisplayed(it, viewport) }
                .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag)?.removePrefix("frame_result_member_") }
        }.getOrDefault(emptyList())
    }

    /**
     * The solved strip tag's two id lists, or null when the tag is not a solved one carrying both.
     *
     * The format is the one frameResultsTag writes: "frame_results_strip_solved:<member ids>|<node ids>", ids comma
     * separated. Parsing rather than prefix-matching is what lets the case compare the ids to the fixture's own.
     */
    private fun frameStripIdentity(tag: String): Pair<List<Int>, List<Int>>? {
        if (!tag.startsWith(FRAME_STRIP_SOLVED_PREFIX)) return null
        val parts = tag.removePrefix(FRAME_STRIP_SOLVED_PREFIX).split("|")
        if (parts.size != 2) return null
        fun ids(part: String) = part.split(",").filter { it.isNotBlank() }.mapNotNull { it.trim().toIntOrNull() }
        val members = ids(parts[0])
        val nodes = ids(parts[1])
        if (members.isEmpty() || nodes.isEmpty()) return null
        return members to nodes
    }

    /**
     * Which screen the app is on, as the page's own texts.
     *
     * A route is not readable from outside the app, so the mark is what the glass shows. It is written beside every
     * press so an artifact says which screen the press happened on instead of leaving it to be inferred.
     */
    private fun frameScreenMark(k: SampleKit): String {
        val texts = k.screenTexts()
        val onWorkspace = frameWorkspaceOnGlass(k)
        return (if (onWorkspace) "frame_workspace" else "NOT the frame workspace") +
            " | texts=" + texts.take(8).joinToString(" / ")
    }

    /**
     * The frames Solve control: the app-bar surface that takes the press, with its label on the child text.
     *
     * Matched by the two words the control can print rather than by a string resource, because the page prints this
     * label through its own t("Solve", "Solve") helper. Either shape is accepted - the label on the clickable node or
     * on a child of it - because which one a Surface with a child AppText produces is the composable's business.
     */
    private fun frameSolveControl(): SemanticsMatcher {
        val label = hasText("Solve") or hasText("\u062d\u0644")
        return (label and hasClickAction()) or (hasClickAction() and hasAnyDescendant(label))
    }

    /**
     * Why the Solve control cannot be pressed as it stands, or an empty string when it can.
     *
     * Three faults, three sentences: no node carries it, several do, or the one that does is off the glass or disabled.
     * A disabled Solve is the page's own statement that the model has nothing to run, which is a different finding from
     * a press that never landed, and a scroll timeout would have reported neither.
     */
    private fun frameControlState(control: SemanticsMatcher): String {
        val nodes = runCatching { rule.onAllNodes(control).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) return "no node on the page carries the control"
        if (nodes.size > 1) return nodes.size.toString() + " nodes carry the control, so it does not name one"
        val n = nodes[0]
        val viewport = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
            ?: return "the page has no root to measure against"
        val b = runCatching { n.boundsInRoot }.getOrNull() ?: return "the control reports no bounds"
        val displayed = b.width > 0f && b.height > 0f && b.top >= viewport.top - 1f && b.bottom <= viewport.bottom + 1f
        if (!displayed) return "the control is composed but outside the viewport"
        if (n.config.contains(SemanticsProperties.Disabled)) {
            return "the control is displayed but disabled, so the page has nothing to run"
        }
        return ""
    }

    /**
     * Press a displayed control where it stands, and say where the press happened and what it changed.
     *
     * The kit's tap() scrolls the matcher into view first, and scrollTo() heals a page that reports no scrollable by
     * pressing Back. This canvas has no scrollable by design, so that heal can leave the workspace for the design hub
     * before the press lands - which is what the run after the first passing Solve capture did: all three later steps
     * timed out inside scrollTo and every capture was the hub. The route is written before the press and after it, so an
     * artifact says which screen the press happened on and whether the page changed, instead of leaving it inferred.
     * Back is what the code path and the timing support, not something this run observed directly.
     */
    private fun framePressInPlace(k: SampleKit, control: SemanticsMatcher, label: String): Boolean {
        val routeBefore = frameScreenMark(k)
        val state = frameControlState(control)
        k.write(label + "-press-attempted.txt",
            "control=" + control.description + "\n" +
                "state=" + (if (state.isEmpty()) "displayed and enabled" else state) + "\n" +
                "route=" + routeBefore + "\n" +
                "press=attempted, not yet performed\n"
        )
        if (state.isNotEmpty()) {
            k.failures += label + ": " + state + ", so no press was made. " + label +
                "-press-attempted.txt holds the route"
            runCatching { k.dump("FAILED-" + label) }
            runCatching { k.shot("FAILED-" + label) }
            return false
        }
        val clicked = runCatching { rule.onAllNodes(control)[0].performClick() }
        rule.waitForIdle()
        val routeAfter = frameScreenMark(k)
        k.write(label + "-press-performed.txt",
            "press=performed=" + clicked.isSuccess + "\n" +
                "error=" + (clicked.exceptionOrNull()?.javaClass?.simpleName ?: "none") + "\n" +
                "route_before=" + routeBefore + "\n" +
                "route_after=" + routeAfter + "\n" +
                "route_changed=" + (routeAfter != routeBefore) + "\n"
        )
        if (!clicked.isSuccess) {
            k.failures += label + ": the click on the displayed, enabled control did not return normally (" +
                (clicked.exceptionOrNull()?.javaClass?.simpleName ?: "unknown") + ")"
        }
        return clicked.isSuccess
    }

    /**
     * The clickable control that carries this label, whichever node the label ended up on.
     *
     * A label and its press are not always one node. An Icon's description inside an IconButton may be merged into the
     * button's node or stay on the icon, and a Text inside a clickable row is a child of the node that takes the press.
     * A matcher that demands both on one node therefore times out on a control that is on screen and works - which is
     * what happened to Solve and to the two app-bar icons on the first frames artifact run. This asks for either shape
     * and never for the page to be rearranged to suit a test.
     */
    private fun frameControl(k: SampleKit, label: SemanticsMatcher): SemanticsMatcher =
        (label and hasClickAction()) or (hasClickAction() and hasAnyDescendant(label))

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
        label: String = "pdf_report",
        literal: String? = null,
        tag: String? = null,
        control: SemanticsMatcher? = null
    ) {
        // A tag names one control; a label names every control that carries it. Steel has eight pdf_report buttons, so
        // its case matches by tag and the rest keep matching by label.
        val pdf = k.export(
            name,
            control ?: if (tag != null) hasTestTag(tag) else if (literal != null) k.L(literal) else k.R_(label)
        )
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
    private fun dxfButtonMissing(k: SampleKit, name: String, button: SemanticsMatcher): Boolean {
        if (rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()) return false
        // The walk, not a look: scrollTo throws when it reaches the end of the page without finding the control.
        runCatching { k.scrollTo(button) }
        rule.waitForIdle()
        if (rule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()) return false
        k.write(name + ".txt",
            "file=none\nreason=the page offers no export button, and its contract still asks for " + name + "\n"
        )
        k.failures += "DXF: the page offers no export button, and its contract still asks for " + name
        return true
    }

    /** The page's exported DXF: taps its export button and records what the drawing contains. */
    private fun dxfStep(k: SampleKit, button: SemanticsMatcher) {
        if (dxfButtonMissing(k, "03-drawing", button)) return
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
         * Dropdowns to set before the design tap, as (the text the field is showing, the option to pick).
         *
         * The field is named by its own value rather than by its caption because on some pages the caption is a
         * separate label above a read-only field, so a pick by label taps the caption and nothing opens. The first
         * element is therefore the page's default value: if the default moves, this pick fails loudly instead of
         * silently leaving the page on a pattern the case did not intend.
         */
        val initialPicks: List<Pair<String, String>> = emptyList(),
        /**
         * The DXF control, by the text it shows, for a page that exports from an ordinary button. Null means the
         * shared drawing toolbar icon, whose content description is drawing_export_dxf_desc.
         */
        val dxfText: String? = null,
        /**
         * The test tag of the page's DXF control, for a page whose control carries neither the shared drawing icon's
         * content description nor a label the case can name.
         */
        val dxfTag: String? = null,
        /**
         * What the drawing frame is captured around, by string resource NAME. Null anchors it on the DXF
         * control, which sits on the drawing card of the interactive pages.
         *
         * A resource name and never a literal: a literal English title stops matching the moment the label
         * changes or the app is in Arabic, and then the frame silently captures nothing while the case still
         * reports green. R_ resolves the name in both locales and throws on a name this build does not have,
         * so a wrong anchor is a red case rather than an empty picture.
         *
         * A page whose drawing card carries no resource-backed text cannot anchor here yet; leave it null and
         * name the reason in the page's own entry rather than passing a literal.
         */
        val drawingAnchorRes: String? = null,
        /**
         * Strings this page must print, on the screen and in the report it exports.
         *
         * For a sentence an engine states as scope rather than as a verdict. A reason that is computed and then
         * dropped between the engine and the page leaves every structural check green - the artifact case still
         * finds its files and its input-change pair - so a page owes the sentence by name, not just a screenshot.
         * The page side is asserted against the dump; the report side is written to 07-required-strings.txt and
         * checked by the workflow after pdftotext has read the PDF back, because a PDF has no text on the device.
         */
        val requiredStrings: List<String> = emptyList(),
        /** Strings the page's exported report must print. The report is English-only, so these are its own list. */
        val requiredReportStrings: List<String> = emptyList()
    )

    /**
     * The strings a page must print, asserted on the page and declared for the report.
     *
     * The page side is asserted here, against the dump just taken. The report side cannot be asserted here: the
     * PDF's text is produced by pdftotext in the workflow, not on the device, so the list is written to
     * 07-required-strings.txt and the workflow checks both files against it.
     */
    private fun requireStrings(
        k: SampleKit,
        page: String,
        onPage: List<String> = emptyList(),
        inReport: List<String> = emptyList()
    ) {
        if (onPage.isEmpty() && inReport.isEmpty()) return
        if (onPage.isNotEmpty()) {
            k.expect(page + " required strings", *onPage.toTypedArray())
            k.write("07-required-strings.txt",
                "# strings " + page + " must print on the page, in the language the page is showing, one per line\n" +
                    onPage.joinToString("\n") + "\n")
        }
        if (inReport.isNotEmpty()) {
            k.write("07-required-report-strings.txt",
                "# strings " + page + " must print in the exported report, one per line\n" +
                    inReport.joinToString("\n") + "\n")
        }
    }

    /** The page ids of this batch, each with the recipe its case runs. */
    private fun specFor(id: String): PageSpec = when (id) {
        // Tagged forms (ValidatedNumberField): the same tags the footing and stairs cases use.
        "beam" -> PageSpec(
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
            open = "home_column_biaxial", design = "column_design_now",
            tagged = listOf(
                "width" to "300", "depth" to "300", "height" to "3.0", "deadLoad" to "350",
                "liveLoad" to "350", "fcu" to "30", "fy" to "420"
            ),
            changeTag = "deadLoad", changeFrom = "350", changeTo = "450"
        )
        "slab" -> PageSpec(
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
            open = "strip_title", design = "calculate",
            labels = listOf(
                "Width B (mm, across)" to "1000", "Thickness (mm)" to "700",
                "Allowable soil (kPa)" to "250", "fcu (MPa)" to "30", "fy (MPa)" to "400",
                "Cover (optional)" to "50"
            ),
            changeLabel = "Thickness (mm)", changeFrom = "700", changeTo = "800"
        )
        "raft" -> PageSpec(
            open = "raft_title", design = "calculate",
            labels = listOf("Length L (mm, y)" to "3000", "Cover (optional)" to "50"),
            rows = listOf(
                Triple("x (mm)", 0, "1000"), Triple("x (mm)", 1, "5000"),
                Triple("y (mm)", 0, "1500"), Triple("y (mm)", 1, "1500"),
                Triple("Pu (kN)", 0, "1200"), Triple("Pu (kN)", 1, "1200"),
                Triple("Ps (kN)", 0, "800"), Triple("Ps (kN)", 1, "800")
            ),
            changeLabel = "Length L (mm, y)", changeFrom = "3000", changeTo = "3600",
            // The raft page's DXF control is a plain "DXF" button with no content description, so neither the shared
            // drawing icon's description nor a label the case carries can find it. It is named by tag.
            dxfTag = "raft_dxf_export"
        )
        "tank" -> PageSpec(
            open = "home_tank", design = "tank_start_design",
            labels = listOf("Height (m)" to "3.5", "Steel fy (MPa)" to "400"),
            changeLabel = "Height (m)", changeFrom = "3.5", changeTo = "4.0"
        )
        "flat_slab" -> PageSpec(
            open = "home_flat_slab", design = "fs_design_button",
            labels = listOf("Slab Thk (mm)" to "250"),
            changeLabel = "Slab Thk (mm)", changeFrom = "250", changeTo = "200"
        )
        // Label-driven, second group: pages whose fields are labelled OutlinedTextFields behind a shared
        // component (DesignInputField, StrapInputField, NumberField) rather than a tagged form. The label
        // text below is the English string each screen passes to that component.
        "retaining_wall" -> PageSpec(
            open = "home_retaining_wall", design = "rw_analyze",
            labels = listOf(
                "Height (m)" to "3.0", "Wall Length (m)" to "6.0", "Soil Density (kN/m\u00b3)" to "18",
                "Friction Angle (\u00b0)" to "30", "Surcharge (kN/m\u00b2)" to "10",
                "Concrete fcu (MPa)" to "25", "Steel fy (MPa)" to "360"
            ),
            changeLabel = "Height (m)", changeFrom = "3.0", changeTo = "4.0"
        )
        "waffle_slab" -> PageSpec(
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
            open = "home_strap_footing", design = "calculate",
            labels = listOf(
                "P1 (Edge) kN" to "600", "P2 (Int) kN" to "900", "Distance C/C (m)" to "4.0",
                "Width (b1)" to "350", "Depth (a1)" to "450", "Width (b2)" to "400", "Depth (a2)" to "500",
                "Soil Capacity (kPa)" to "180", "Concrete fcu (MPa)" to "28", "Steel fy (MPa)" to "420",
                "Strap Beam Width (mm)" to "400", "Main Bar Diameter (mm)" to "18", "Cover (mm)" to "75"
            ),
            changeLabel = "Concrete fcu (MPa)", changeFrom = "28", changeTo = "30",
            dxfText = "DXF"
            // No drawing anchor: this card's only text is the four view chips, and they are hardcoded English
            // literals in StrapFootingScreen.kt ("All", "Plan", "Section", "Detail"), so there is no resource
            // to anchor on. The frame anchors on the DXF control until this page carries the sheet and a titled
            // card, which is its own commit; a literal anchor here would stop matching in Arabic and frame nothing.
        )
        "shear_wall" -> PageSpec(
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
            open = "home_hordi_slab", design = "hordi_slab_design_button",
            pickLabel = "Support condition (deflection check)", pickOption = "Simply supported",
            changeFrom = "the page default support condition", changeTo = "Simply supported"
        )
        // The pile page: its numbers are PileInputFields labelled from string resources, its selectors are read-only
        // dropdowns. The case is the one-pile cap, because a single pile is the only layout on this page whose critical
        // section can leave the cap on three or more sides: with the pile at the centroid the section at d/2 is
        // 2 x (0.4431 D + d/2) square against a cap of D + 2 x max(D/2 + 100, 200). At D 1000 that is 2301 mm at the
        // 1500 mm thickness a 4.5-diameter spacing starts from, 51 mm past each edge of the 2200 mm cap. Two or four
        // piles cannot reach three cut sides: the pile offsets and the cap they size grow together, so the section
        // stays inside on every side at every spacing the field accepts.
        //
        // The driven change is the spacing, 3.0 to 4.5 diameters, and it moves two printed things: the cap rule line
        // flips (3 diameters or less leaves the cap rows out of the verdict, above 3 applies the beam-shear and
        // flexure checks), and pile punching goes from a computed stress against a capacity to the refusal that says
        // no closed perimeter exists. The 3.0 is written out rather than left to the page default, so a changed
        // default cannot quietly move what this case compares. Axial 300 kN on a D1000 pile in the default clay is
        // inside the pile's own allowable capacity, so the sheet's verdict is not carried by an unrelated failure.
        "pile" -> PageSpec(
            open = "home_pile", design = "pile_design_button",
            labels = listOf(
                "Pile Diameter (mm)" to "1000", "Number of Piles" to "1",
                "Spacing (x Dia)" to "3", "Axial Load (kN)" to "300"
            ),
            initialPicks = listOf("2x2" to "1x1"),
            changeLabel = "Spacing (x Dia)", changeFrom = "3", changeTo = "4.5",
            drawingAnchorRes = "pile_detail_drawing"
        )
        // Left for the first run's dump: the steel page is seventeen fields with labels split between
        // stringResource and a literal parameter. A read against a real 01-page dump beats a guess.
        "steel" -> PageSpec(open = "home_steel", design = "steel_design_warehouse")
        // The two rows that closed on the ViewModel's own flag: their reports assert no verdict, and the question that
        // remained was whether the rendered screen still paints a green one somewhere else. The capture is the check.
        "wind_load" -> PageSpec(open = "home_wind_load", design = "wind_calc_button")
        "concrete_mix" -> PageSpec(open = "home_concrete_mix", design = "mix_calc_button")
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
        for ((showing, option) in s.initialPicks) k.pick(showing, option)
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
        requireStrings(k, id, s.requiredStrings, s.requiredReportStrings)

        // Where this page puts its export controls, named by the page rather than assumed from the drawing pages:
        // the interactive ones carry drawing_export_dxf_desc on a toolbar icon, the label-driven ones export from
        // buttons of their own, and a page whose drawing is a card in the result list anchors the frame on it.
        val dxfButton = s.dxfTag?.let { hasTestTag(it) }
            ?: s.dxfText?.let { hasText(it) and hasClickAction() }
            ?: k.RD("drawing_export_dxf_desc")
        val drawingAnchor = s.drawingAnchorRes?.let { k.R_(it) } ?: dxfButton

        k.step("drawing frame") {
            k.shotCard("08-drawing", drawingAnchor)
        }

        // The PDF control comes from PageLabels, the table the sweep already drives every page with: the strap,
        // strip and raft pages export through export_pdf rather than the drawing pages' pdf_report, and a few
        // pages label the button with a literal instead of a resource. Reading the table here is what keeps this
        // case and the sweep from disagreeing about where a page's report button is.
        k.step("pdf") {
            pdfStep(
                k, "02-report",
                label = PageLabels.pdfRes[id]?.firstOrNull() ?: "pdf_report",
                literal = PageLabels.pdfLiteral[id]?.firstOrNull(),
                tag = PageLabels.pdfTag[id]?.firstOrNull()
            )
        }

        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", dxfButton)) return@step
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
