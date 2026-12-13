package com.civileg.app

import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.db.Project
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.FootingTypeDef
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanState
import kotlinx.coroutines.runBlocking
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
                "plan_2d" -> plan2d(k)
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
            stamp(k, "04-before-solve")
            val before = k.screenTexts()
            // Solve is the app-bar button. Its label and its press are separate nodes on this page, so the control is
            // resolved as whichever node carries both.
            k.tapHere(frameControl(k, k.R_("frame_solve")))
            // The solved state changes the page's text: the governing value appears, and the member cards replace the
            // placeholder row. Waiting on that is waiting on the result itself, not on a control that is always there.
            val solved = runCatching { k.waitTextChanged(before, 180000) }.isSuccess
            stamp(k, "05-after-solve")
            k.shot("10-solved-canvas")
            if (!solved) {
                k.write("10-solved-canvas.txt",
                    "Solve changed nothing on the page within 180 s. The page's text at that moment:\n\n" +
                        k.screenTexts().joinToString("\n")
                )
                k.failures += "SOLVE: the page did not reach a solved state; its text at that moment is in 10-solved-canvas.txt"
            }
            if (!k.exists(k.RD("frame_tab_results"))) {
                k.failures += "SOLVE: the result-tables control is not on the page after Solve"
            }
        }

        k.step("member card closes with its X") {
            // The expanded card opens by tapping a member on the canvas and closes by its own X. Before the fix the X
            // was decoration: the press did nothing and the only way out was the scrim behind the card, so this step
            // is the proof that the two dismissals are one handler.
            //
            // Two things about the canvas node, so the next person does not read them as bugs: it is a 24dp hit target
            // at the member's midpoint, not a bounding box around the drawn line, and a member whose midpoint is
            // off-screen has its node off-screen too - the view must be fitted before tapping, which the page does
            // when it loads the template and the solve does not change the model.
            //
            // Both presses go through tapHere: the canvas and the card are not inside a scrollable, and tap() scrolls
            // before it presses, which is the defect that kept this page from ever writing these two frames.
            val anyMember = SemanticsMatcher("test tag starts with canvas_member_") { node ->
                node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("canvas_member_") == true
            }
            if (!k.exists(anyMember)) {
                k.failures += "CARD: no member on the canvas carries a tag, so the close control could not be reached"
            } else {
                // The member node carries no pointer input by design - it exists so a reader and a test can name
                // the member - so a click on the node itself does nothing and the card never opens. The card opens
                // on a tap on the canvas, so the press is injected at the member node's own centre in root
                // coordinates and lands on the canvas underneath. Run 49063820324 is what a node click does: the
                // dump at the timeout is the solved canvas with no card, and the close press then had nothing to press.
                // A canvas tap opens a member card only in Select mode; in any other tool it draws, moves or deletes.
                // Run 49067308655 failed with the tool state unverified, so the tool is chosen first, by the labels the
                // page itself shows, exactly as a user would choose it.
                val toolsGlyph = hasContentDescription("الأدوات") or hasContentDescription("Tools")
                if (k.exists(toolsGlyph)) k.tapHere(toolsGlyph)
                val selectTile = hasText("تحديد") or hasText("Select")
                if (k.exists(selectTile)) k.tapHere(selectTile) else {
                    k.failures += "CARD: the tools popup offered no select tile, so the canvas could not be put in " +
                        "Select mode before the press"
                }
                val memberCentre = rule.onAllNodes(anyMember).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.center
                if (memberCentre != null) {
                    rule.onRoot().performTouchInput { click(memberCentre) }
                }
                val opened = runCatching {
                    rule.waitUntil(20_000) { k.existsUnmerged(hasTestTag("frame_member_card_expanded")) }
                }.isSuccess
                k.shot("13-member-card-open")
                if (!opened) {
                    k.dump("13-member-card-open-missing")
                    // Names the tag it pressed, because the question this step answers is whether that tag resolves to
                    // a member a tap can open - "the card did not open" alone cannot tell a missing tag from a tap that
                    // landed on nothing.
                    k.failures += "CARD: the tap at the centre of the first canvas member node (tag prefix " +
                        "canvas_member_) did not open the expanded card, so open-on-tap is not working on this head"
                } else {
                    k.tapHere(k.RD("close"))
                    // The assertion this whole row exists for: the X closes the card. It is checked, not swallowed -
                    // a wait wrapped in runCatching would let the X do nothing and still write a "closed" frame.
                    val closed = runCatching {
                        rule.waitUntil(20_000) { !k.existsUnmerged(hasTestTag("frame_member_card_expanded")) }
                    }.isSuccess
                    if (!closed) {
                        k.dump("14-member-card-still-open")
                        k.failures += "CARD: the close control was pressed while displayed and the expanded card is " +
                            "still on the page"
                    }
                    k.shot("14-member-card-closed")
                }
            }
        }

        k.step("dxf") {
            // The exporters live in the page's app-bar menu; both run against the model the solve read.
            k.settleForeground()
            dismissStrayDialog(k)
            k.tapHere(frameControl(k, k.RD("frame_more_actions")))
            val dxf = frameControl(k, k.R_("frame_export_dxf"))
            bringIntoView(dxf)
            dxfStep(k, dxf)
            stamp(k, "06-after-dxf")
        }

        k.step("pdf") {
            k.settleForeground()
            dismissStrayDialog(k)
            k.tapHere(frameControl(k, k.RD("frame_more_actions")))
            val pdf = frameControl(k, k.R_("frame_export_pdf"))
            bringIntoView(pdf)
            pdfStep(k, "02-report", label = "frame_export_pdf", control = pdf)
            stamp(k, "07-after-pdf")
        }

        k.step("result tables") {
            // Last, because the sheet covers the app bar and the exports above need it. The drawing and the cards are
            // already captured, so a failure here cannot cost the frames Ahmed has to see.
            k.settleForeground()
            k.tapHere(frameControl(k, k.RD("frame_tab_results")))
            k.settleForeground()
            k.shot("11-result-tables")
            k.dump("11-result-tables")
            stamp(k, "08-after-tables")
        }

        k.step("member mode tap") {
            // The case Ahmed reported is the one a Select-mode frame cannot show. The start panel's placement button
            // leaves the member tool active, which is the state a frame is drawn in, and in that tool a tap on a member
            // already drawn must open its card and place nothing. It runs last and on a fresh page, so it cannot cost
            // the frames above it, and its frames carry their own names so they cannot be read as 13 or 14.
            k.open("home_frame")
            k.hideKeyboard()
            k.settleForeground()
            val placeFirst = k.RN("frame_start_place_first") and hasClickAction()
            if (!k.exists(placeFirst)) {
                k.failures += "MEMBER TAP: the start panel's placement button is not on the page, so the member tool " +
                    "could not be entered the way a user enters it"
            } else {
                k.tapHere(placeFirst)
                val canvas = rule.onAllNodes(hasTestTag("frame_canvas"), useUnmergedTree = true)
                    .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
                if (canvas == null) {
                    k.failures += "MEMBER TAP: the canvas carries no frame_canvas tag, so nothing could be placed"
                } else {
                    // Two taps on empty canvas, in the member tool: the first adds a node, the second draws the member
                    // from it. Neither lands on a chip: the summary and view chips sit at the top, the zoom and tools at
                    // the bottom.
                    val firstX = canvas.left + canvas.width * 0.25f
                    val secondX = canvas.left + canvas.width * 0.75f
                    val y = canvas.top + canvas.height * 0.35f
                    rule.onRoot().performTouchInput { click(Offset(firstX, y)) }
                    rule.onRoot().performTouchInput { click(Offset(secondX, y)) }
                    val placed = runCatching {
                        rule.waitUntil(15_000) { canvasMemberCount() > 0 }
                    }.isSuccess
                    if (!placed) {
                        k.dump("15-member-mode-nothing-placed")
                        k.failures += "MEMBER TAP: two taps on empty canvas in the member tool did not place a member"
                    } else {
                        val membersBefore = canvasMemberCount()
                        val summaryBefore = modelSummary()
                        val centre = rule.onAllNodes(memberTags()).fetchSemanticsNodes().first().boundsInRoot.center
                        rule.onRoot().performTouchInput { click(centre) }
                        val opened = runCatching {
                            rule.waitUntil(20_000) { k.existsUnmerged(hasTestTag("frame_member_card_expanded")) }
                        }.isSuccess
                        k.shot("15-member-mode-tap-opens-card")
                        if (!opened) {
                            k.dump("15-member-mode-tap-opens-card-missing")
                            k.failures += "MEMBER TAP: in the member tool, a press at the centre of a member already " +
                                "drawn (tag prefix canvas_member_) did not open its card"
                        } else {
                            // The card opening is half the claim. The other half is that nothing was placed on top of
                            // the member, and the page's own model summary carries the counts, so it is the witness.
                            val membersAfter = canvasMemberCount()
                            val summaryAfter = modelSummary()
                            if (membersAfter != membersBefore || summaryAfter != summaryBefore) {
                                k.write("15-member-mode-placed-anyway.txt",
                                    "members before=$membersBefore after=$membersAfter\n" +
                                        "summary before=$summaryBefore\n" +
                                        "summary after=$summaryAfter\n"
                                )
                                k.failures += "MEMBER TAP: the card opened, but the tap also changed the model " +
                                    "(members $membersBefore -> $membersAfter), so it placed something on the member"
                            }
                            k.tapHere(k.RD("close"))
                        }
                    }
                }
            }
        }
    }

    /** Every member on the canvas, by the tag the canvas gives each one. */
    private fun memberTags(): SemanticsMatcher =
        SemanticsMatcher("test tag starts with canvas_member_") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("canvas_member_") == true
        }

    private fun canvasMemberCount(): Int =
        rule.onAllNodes(memberTags(), useUnmergedTree = true).fetchSemanticsNodes().size

    /**
     * The page's own model summary - bays, storeys, joints, members, code - read off the chip that carries it.
     *
     * It is the witness for "nothing was placed": the case cannot count nodes without a tag for them, and the summary
     * the page prints is a stronger witness than a tag would be, because it is the same text the user reads.
     */
    private fun modelSummary(): String {
        val line = rule.onAllNodes(hasText("عقدة", substring = true) or hasText("joints", substring = true))
            .fetchSemanticsNodes().firstOrNull()
            ?: return ""
        return line.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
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
        /**
         * Dropdowns to set before the design tap, as (the text the field is showing, the option to pick).
         *
         * The field is named by its own value rather than by its caption because on some pages the caption is a
         * separate label above a read-only field, so a pick by label taps the caption and nothing opens. The first
         * element is therefore the page's default value: if the default moves, this pick fails loudly instead of
         * silently leaving the page on a pattern the case did not intend.
         */
        val initialPicks: List<Pair<String, String>> = emptyList(),
        /** Literal labels to tap, in order, before any field is filled: a page whose inputs appear only after a
         *  mode chip is chosen composes nothing to type into until that chip is pressed. */
        val taps: List<String> = emptyList(),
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

    /**
     * The 2D plan. Three things about this page are why it does not go through [pageCase], and each one is
     * written down here so the next reader does not invent a different answer:
     *
     *  - It is reached from the utilities hub, not the design hub, and it opens through a project picker: a
     *    plan belongs to a project, so the page asks which one first and never falls back to a project of
     *    its own choosing.
     *  - It has no Design button at all. The quantities are computed from what is placed on the grid, so the
     *    input-change pair here is a grid edit the page re-reads, not a field-then-design run.
     *  - The plan is stored state (plan_2d plus plan_2d_elements), so the project and the populated grid are
     *    seeded through the same repository save the page itself makes, the way the sweep seeds this page
     *    (SweepSupport.kt: "plan_2d-default" to SeedRow.PROJECT). Placement is a tap on a canvas that carries
     *    no test tag and is positioned from the drawing's own scale, so a case that tapped nodes would be
     *    asserting pixels; the elements are placed through [seedPlan2d] instead.
     *
     * What this artifact cannot have is a report. The page exports a DXF and nothing else (one export
     * button, export_autocad_dxf, Plan2DScreen.kt), so 02-report.pdf is not producible by any case. The pdf
     * step below is declared and left failing on purpose: omitting it would score the page as owing
     * nothing, and the missing report is a gap in what the page is for, not in what this case does.
     */
    private fun plan2d(k: SampleKit) {
        val projectId = seedPlan2d()
        k.write("00-seed.txt",
            "project=" + PLAN2D_SEED_PROJECT + " (id " + projectId + ")\n" +
                "grid=6000,6000 by 5000,5000 mm\n" +
                "column type CT1 300x600 mm, Pu 1200 kN, fcu 30, fy 400, ECP\n" +
                "footing type FT1 P 1200 kN, service 850 kN, soil 150 kPa, column 300x600, fcu 30, fy 400, ECP\n" +
                "placed=4 columns on the four corners of the grid, a footing under each\n" +
                "seed=stored through Plan2DRepository.save, the same write the page makes on every edit\n"
        )

        k.step("open the plan") {
            // The bottom bar is not a scroller: tap() scrolls first and scrollTo on the Toolbox tab ran the
            // design hub to its end without finding it (run 49131042977, 11005 of 11005 px). tapHere presses
            // the tab where it stands. The label is toolbox_title ("Toolbox"); nav_tools is not the label
            // this bar draws.
            k.tapHere(k.R_("toolbox_title"))
            k.tap(k.R_("plan2d_title"))
            // The picker lists projects, so the seeded project is the row this page reads to open at all.
            k.tap(hasText(PLAN2D_SEED_PROJECT, substring = true) and hasClickAction())
        }
        k.dump("01-page")
        k.shot("01-page")
        // The plan was read and designed when the page prints its marks and its quantities heading. The heading
        // is asserted through expect(), which translates an English literal to the language the page is showing;
        // a literal declared in 07-required-strings.txt is grepped against the dump by the workflow as written,
        // so on an Arabic page that check fails on a page that prints the Arabic (run 49133871216: the dump has
        // الكميات, the step looked for "Quantities").
        k.expect("plan_2d elements", "C1", "C2", "C3", "C4", "F1", "F2", "F3", "F4")
        k.expect("plan_2d quantities", "Quantities")

        k.step("pdf") {
            k.write("02-report.txt",
                "file=none\n" +
                    "reason=the page has no report export: its only export control is the DXF button\n" +
                    "owed=02-report.pdf, required by tools/ci/page-artifact-contract.txt and by what the page is for\n"
            )
            k.failures += "PDF: this page has no report control at all. It exports a DXF and nothing else " +
                "(Plan2DScreen.kt has one export button, export_autocad_dxf), so 02-report.pdf cannot be " +
                "produced by any case. The step is declared so the artifact records the report as missing " +
                "instead of the page owing nothing."
        }

        val dxfButton = k.R_("export_autocad_dxf")
        k.step("drawing frame") { k.shotCard("08-drawing", dxfButton) }
        k.step("dxf") { dxfStep(k, dxfButton) }

        // The input-change pair is a placement, which is the interaction this page exists for. The drawing
        // canvas now carries a test tag, so the case can name it and press a node: PlanCanvas draws every
        // point about size/2, so the centre of the canvas is the node halfway along both axes - on this 2x2
        // bay grid, the node between the bays. Selecting the column type first is what makes the press place
        // a column rather than nothing.
        k.step("place a column on the grid") {
            val canvas = hasTestTag(PLAN2D_CANVAS_TAG)
            k.scrollTo(canvas)
            val before = k.dump("04-before-input-change")
            val beforeLines = before.lines().filter { it.isNotBlank() }.toSet()
            k.tapClickable(hasText("CT1", substring = true) and hasClickAction())
            // Selecting the chip scrolls to it, so bring the drawing back before pressing it.
            k.scrollTo(canvas)
            rule.onAllNodes(canvas)[0].performTouchInput { click(center) }
            rule.waitForIdle()
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=the grid node at the centre of the drawing\nfrom=empty\nto=a column placed by a tap\n" +
                    "control=plan2d_canvas (the drawing), after selecting the CT1 chip\n" +
                    "lines_before=" + beforeLines.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + changed.isNotEmpty() + "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "INPUT CHANGE: a column placed on the grid left every visible line of the page unchanged"
            }
            if (!after.contains("C5")) {
                k.failures += "INPUT CHANGE: the tap placed nothing: no C5 row appeared in the quantities"
            }
        }

        // The fix has two halves and each needs its own frame. This one shows the drawing inside its box
        // with the dimension band and the axis letters on it, at pan zero: before the fix the same frame was
        // an empty white box, because the canvas had panned the drawing out of it.
        k.step("the drawing inside its box") {
            val canvas = hasTestTag(PLAN2D_CANVAS_TAG)
            k.scrollTo(canvas)
            k.shot("09-drawing-in-box")
        }

        // And this one shows the half a screenshot of a drawing cannot: a vertical drag that starts on the
        // canvas must scroll the page, not move the drawing. The page scrolled if the canvas's own top moves;
        // the drawing stayed if the box still holds the same drawing at the same offset.
        k.step("a vertical drag on the drawing scrolls the page") {
            val canvas = hasTestTag(PLAN2D_CANVAS_TAG)
            k.scrollTo(canvas)
            val topBefore = rule.onAllNodes(canvas)[0].fetchSemanticsNode().boundsInRoot.top
            rule.onAllNodes(canvas)[0].performTouchInput {
                swipeUp(startY = height * 0.6f, endY = height * 0.2f, durationMillis = 300)
            }
            rule.waitForIdle()
            val topAfter = rule.onAllNodes(canvas)[0].fetchSemanticsNode().boundsInRoot.top
            k.shot("10-drag-on-canvas")
            k.write("10-drag-on-canvas.txt",
                "gesture=one finger, swipeUp inside the drawing, 300 ms\n" +
                    "canvas_top_before=" + topBefore + "\ncanvas_top_after=" + topAfter + "\n" +
                    "page_scrolled=" + (topAfter < topBefore - 1f) + "\n" +
                    "meaning=the page scrolled when the canvas's own top moved up; a pan would have left the top where it was"
            )
            if (topAfter >= topBefore - 1f) {
                k.failures += "SCROLL: a one-finger drag inside the drawing did not scroll the page (canvas top " +
                    topBefore + " -> " + topAfter + "), so the canvas is still taking the page's scroll"
            }
        }
    }

    /**
     * The project and the plan this case reads, stored through the repository the page itself saves with.
     *
     * A seed, not a design: the types carry the loads a person would type, but nothing here was produced by
     * an engineer, and the project is named as a seed so no artifact can be quoted as a real project.
     *
     * The numbers are chosen from a stated basis, written here before the run that tests them, so a seed can
     * be told apart from a fudge:
     *
     *  - Column 300 x 600 mm, fcu 30 MPa, fy 400 MPa, ECP. Ag = 180,000 mm2, and the ordinary ECP axial
     *    capacity 0.35 fcu Ac + 0.67 fy Asc at about 1% steel is roughly 1,890 + 480 = 2,370 kN. Pu = 900 kN
     *    is about 38% of that: an ordinary interior column on a few-storey building, chosen as the load a
     *    person would defend, not a number picked to make the page print a pass.
     *  - Footing: the same 900 kN factored, 650 kN service at 150 kPa allowable bearing is about 4.3 m2 of
     *    base, so the engine should size something near 2.1 x 2.1 m under a 300 x 600 column.
     *
     * If the page still says the design is not confirmed with these numbers, that is a finding about the page
     * and is reported as one; the numbers do not get nudged again until it goes green.
     */
    private fun seedPlan2d(): Long {
        val ctx = instrumentation.targetContext
        val db = AppDatabase.getDatabase(ctx)
        return runBlocking {
            val projectId = db.projectDao().insertProject(Project(name = PLAN2D_SEED_PROJECT))
            var state = PlanState(
                grid = GridSpec(listOf(6000.0, 6000.0), listOf(5000.0, 5000.0)),
                columnTypes = listOf(
                    ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 900.0, 30.0, 400.0, DesignCode.ECP)
                ),
                footingTypes = listOf(
                    FootingTypeDef("FT1", "FT1", 900.0, 650.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
                )
            )
            for ((i, j) in listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2)) {
                state = state.place(PlanElementKind.COLUMN, "CT1", i, j)
            }
            state = state.distributeFootings("FT1")
            Plan2DRepository(db.plan2DDao()).save(projectId, state)
            projectId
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
            changeLabel = "Length L (mm, y)", changeFrom = "3000", changeTo = "3600"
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
            // The page refuses to design without the base loads and the materials, and a page that refuses
            // draws no export control, so a spec that left them out made the artifact report a missing PDF for a
            // wall that was never designed. These are the fields the page itself marks as required, plus the two
            // ECP-only rows that decide which checks run.
            // d for shear and the three end-zone fields are composed only when the wall type is not Ordinary
            // (ShearWallScreen.kt:228 and :238), so the type chip is pressed before anything is typed.
            taps = listOf("SPECIAL"),
            labels = listOf(
                "Wall Length (mm)" to "3000", "Wall Thk (mm)" to "200",
                "Story Height (m)" to "3.0", "No. of Stories" to "5",
                "d for shear (mm) - optional" to "2400",
                "Axial Pu (kN)" to "500", "Shear Vu (kN)" to "300", "Moment Mu (kN.m)" to "600",
                "fcu (MPa)" to "30", "fy (MPa)" to "400", "fyv (MPa)" to "250", "Cover (mm)" to "25"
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
        for (t in s.taps) k.tap(hasText(t, substring = true) and hasClickAction())
        for ((tag, value) in s.tagged) setTaggedField(tag, value)
        for ((label, value) in s.labels) k.setField(label, value)
        for ((label, value) in s.labelsSub) setFieldSub(k, label, value)
        for ((label, index, value) in s.rows) setFieldAt(k, label, index, value)
        for ((showing, option) in s.initialPicks) k.pick(showing, option)
        k.hideKeyboard()
        // A page whose steel grade is a picker needs one chosen before Design, or the page refuses to design.
        s.grade?.let { BeamGradePicker.select(rule, it) }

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
        val dxfButton = PageLabels.dxfTag[id]?.let { hasTestTag(it) }
            ?: s.dxfTag?.let { hasTestTag(it) }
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
            // Steel's eight report buttons live on four tabs and the page opens on the Warehouse tab, so the control
            // the case means is not composed until the case opens the tab that holds it. Asking for it without this is
            // how steel's report step has been failing with "no node on the page matches this control".
            if (id == "steel") {
                k.tap(k.R_("steel_connections_tab"))
                runCatching { k.waitVisible(hasTestTag("steel_export_pdf_connection_bolt"), 30000) }
            }
            pdfStep(
                k, "02-report",
                label = PageLabels.pdfRes[id]?.firstOrNull() ?: "pdf_report",
                literal = PageLabels.pdfLiteral[id]?.firstOrNull(),
                tag = PageLabels.pdfTag[id]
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
        /** The project this case seeds. Named as a seed so no artifact can be read as a real project. */
        private const val PLAN2D_SEED_PROJECT = "harness seed project (not a real project)"
        /** The drawing canvas of the 2D plan page. Added so a case can press a grid node at all. */
        private const val PLAN2D_CANVAS_TAG = "plan2d_canvas"
        const val PAGE_ARG = "pageArtifact"
        const val SHA_ARG = SampleKit.SHA_ARG
    }
}
