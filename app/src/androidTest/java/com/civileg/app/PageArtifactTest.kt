package com.civileg.app

import com.civileg.app.ui.compose.components.drawings.CanvasTextRecorder
import com.civileg.app.ui.compose.components.drawings.SheetTextRecorder
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.calculations.base.SeismicStoreyModel
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingRowNotes
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanDrawing
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.utils.PageDumpRows
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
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
/**
 * What a page says when its spec does not name the rows its input-change pair must move.
 *
 * The pair's verdict used to be "some visible line changed", which a page that only re-echoed the field it was given
 * would satisfy: a gate-shaped formality rather than a gate. A page now names the rows that must move, and a page that
 * has none named yet says so here, in its own spec, so the absence is a declared state with a name in a list that
 * should only shrink, rather than a silence that reads as a pass.
 */
private const val CHANGE_ROWS_NOT_YET_NAMED =
    "no row is named for this page yet: the pair is recorded, and naming the row that must move is a row of its own"

class PageArtifactTest {

    private lateinit var k: SampleKit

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
        // Held on the class so the private helpers below can match a label through the locale map: SampleKit.L is
        // what turns an English label into a matcher that also accepts its Arabic, and it needs the instance.
        k = SampleKit(rule, "page/$page")
        // Armed for every page, not for one: a case that never returns must end with its stacks in the artifact
        // rather than with the job cancelled an hour later and nothing to read. See SampleKit.startCaseDeadline.
        k.startCaseDeadline()
        k.step("page $page") {
            when (page) {
                "stairs" -> stairs(k)
                "footing" -> footing(k)
                "seismic" -> seismic(k)
                "frame" -> frame(k)
                "plan2d" -> plan2d(k)
                "plan2d_section" -> plan2dSection(k)
                else -> pageCase(k, page, specFor(page))
            }
        }
        // No escape hatch here any more. Every page declares a sentence its case reaches, so the file that used to
        // say why a page had none is gone with the last page that used it: a page added later with no declaration now
        // reaches the workflow with no 07-required-strings.txt and fails the checker by name, instead of passing this
        // step silently the way twenty-two pages did.
        writeRequiredStrings(k, page)
        // What this case set, so a refusal can be attributed to the harness or the page without reading the case: an
        // input the page names and this file does not list is a harness defect, and one it lists is a page that did
        // not take it. Written for every page, bespoke cases included, because they run through here.
        k.write(
            "10-inputs.txt",
            "# the inputs this case set, in the order it set them\n" +
                synchronized(k.inputs) { k.inputs.toList() }.joinToString("\n") +
                (if (k.inputs.isEmpty()) "" else "\n")
        )
        k.step("manifest") { manifest(k) }
        k.finish()
    }

    /**
     * Staircases. The page id is the app's own route ("stairs", Screen.kt) and the sweep's pageId, so a
     * page closes under one name everywhere. The field tags are the ones DrawingSampleUiTest already
     * drives on a device; this adds the drawing the page exports and the input-change run beside them.
     */
    private fun stairs(k: SampleKit) {
        // The arrival marker is a control only this page carries: the card that was tapped is on Home, so the
        // page's own title cannot prove arrival and the design control can.
        k.open("home_stair", arrivedAt = k.R_("stair_design_now"))
        for ((id, value) in listOf(
            "span" to "4.0", "riser" to "150", "tread" to "300", "deadLoad" to "5.0",
            "liveLoad" to "4.0", "fcu" to "25", "fy" to "360", "stairWidth" to "1200"
        )) setTaggedField(id, value)
        k.hideKeyboard()
        k.tap(k.R_("stair_design_now"))
        k.waitVisible(k.R_("stair_drawing_title"))
        healIdentity(k, "stairs", "R.string.stair_drawing_title", k.R_("stair_drawing_title"))
        k.dump("01-page")
        k.shot("01-page")
        // The callout classification, in this case's own words: the stair sheet prints its bars as the bar schedule
        // table, whose diameter and count are separate cells, so it prints no count-diameter callout. This case builds
        // no PageSpec, so the declaration is written here rather than through specFor.
        k.write(
            "09-callouts.txt",
            "# stairs declares that its sheet prints no count-diameter callout, and why.\n" +
                "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, " +
                "so the drawing and the report print no count-diameter callout\n"
        )

        k.step("pdf") {
            val pdf = k.export("02-report", hasTestTag("stair_pdf_report"))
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


        // Why this page's sheet is or is not drawn, written down where the run can answer it.
        //
        // The stairs page composes DxfSheetView only when viewModel.buildDxfDrawing() is non-null, and that function has
        // three null paths: no result, StairResultGate.isDesignUsable false, or a cantilever/spiral type. The page swaps
        // its design exports for a refusal control (testTag stair_refusal_record) when the run is refused, so that
        // control's presence is the page's own answer to which path was taken - and it is the answer that decides
        // whether a missing sheet is a refusal to report or a sheet that should have been drawn.
        val stairRefused = rule.onAllNodes(hasTestTag("stair_refusal_record")).fetchSemanticsNodes().isNotEmpty()
        k.write(
            "03b-sheet.txt",
            "# why the stairs page did or did not draw its sheet, read from the page after the design tap.\n" +
                "# buildDxfDrawing() returns null when there is no result, when StairResultGate.isDesignUsable is false,\n" +
                "# or when the type is cantilever/spiral. The page passes SINGLE_FLIGHT and the case sets no type, so the\n" +
                "# type is not the answer here; this file separates a refused run from a sheet that should have been drawn.\n" +
                "refusal_control=" + (if (stairRefused) "present" else "absent") + "\n" +
                "means=" + (if (stairRefused)
                    "the run was refused, so buildDxfDrawing() returns null at the gate and the page drew its fallback canvas"
                else
                    "the design is usable, so a null sheet is not the gate - it is a missing result or a sheet that failed to build") + "\n"
        )

        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", k.RD("drawing_export_dxf_desc"))) return@step
            val attempt = runCatching { exportDxf(k, "03-drawing", k.RD("drawing_export_dxf_desc")) }
            val dxf = attempt.getOrNull()
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s. " +
                    dxfNotIssuedReason(k, "03-drawing", attempt.exceptionOrNull())
            } else {
                val s = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                        "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + s.layers.joinToString("|") +
                        // The sheet's own extent and the scale it fitted at, from the exporter, on every
                        // path that writes this file: a question about why a sheet landed on one scale rather
                        // than another is answered here rather than by a bound derived from the ladder.
                        "\nextent=" + com.civileg.app.utils.SheetFit.extentText() +
                        "\ndenominator=" + com.civileg.app.utils.SheetFit.denominatorText() +
                        "\nparse_error=" + (s.parseError ?: "none") + "\n"
                )
                if (s.parseError != null || s.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (s.parseError ?: "0 entities") + ")"
                }
            }
        }

        k.step("input change") {
            val before = k.dump("04-before-input-change")
            val beforeLines = PageDumpRows.plainLines(before).toSet()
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
            // The page refuses this state and says why: no continuous-flight analysis model exists, so the landing's
            // hogging moment and its top steel are not designed. It offers nothing to export, and that is correct
            // behaviour rather than a missing control - a case that asked for a report here was asking for a PDF of a
            // refused design, which is what made this step red on every run for days.
            k.expect("declared continuity refusal",
                com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL)

            // The refusal is the page's answer in this state, so it is owed by this state and not by a design: it is
            // in the 08-continuous dump taken above and in the refusal record this case exports next, and it is
            // absent from 01-page.txt and 02-report.txt because a refused run produces neither. Declared by name so
            // the gate compares it on both surfaces rather than trusting a sentence the case happened to read once.
            requireStrings(
                k, "stairs",
                onPage = listOf(com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL),
                inReport = listOf(com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL),
                onPageArtifact = "08-continuous.txt",
                inReportArtifact = "08-continuity-report.pdf"
            )
            // The run refused, so this page owes no design report, and the sentence above is owed by the refusal
            // record instead. Written down where the checker reads it: a page that refuses a design must not be made
            // to produce a report to satisfy a check, and the gate needs to know which of the two it is looking at.
            k.write("refused.txt",
                "status=UNSUPPORTED_CASE\n" +
                    "reason=" + com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL + "\n" +
                    "document=08-continuity-report.pdf\n" +
                    "means=this page refused the design, so it owes no 02-report.pdf; the sentence it owes is read " +
                    "from the refusal document named above\n"
            )
        }

        // A refused run still hands one thing over: the record of what was entered and what stopped it. That is a
        // different control from the design report - the page swaps it in - so the case asks for it by its own tag
        // rather than by pdf_report, which is not on the page in this state at all.
        k.step("declared continuity refusal record") {
            pdfStep(k, "08-continuity-report", tag = "stair_refusal_record")
        }
    }

    /**
     * Isolated footings. The page reported for a notes block drawn on top of itself and a schedule
     * total row overlapping a bar row, in both the DXF and the PDF. These artifacts are the evidence;
     * reading them is check-sheet-overlaps.py's job, not this case's.
     */
    /**
     * The count-diameter callouts an exported DXF prints, one per line, read the way the clause-shape checker reads
     * them: a count, a diameter sign and a bar size in one text value, with the sign written as the AutoCAD code
     * %%c in a DXF. This is the sheet's own text, not a sentence about it, so a page that writes this file has the
     * gate reading what the drawing prints rather than a claim about what it prints.
     */
    private fun dxfCallouts(file: File): List<String> {
        val callout = Regex("""(\d{1,3})\s*(?:Ø|Φ|φ|⌀|%%[cC])\s*(\d{1,2})""")
        return callout.findAll(file.readText()).map { it.value.trim() }.distinct().toList()
    }

    /**
     * A case that healed has to prove it is still on its own page.
     *
     * The hand-written cases build no PageSpec, so they pass their own proof. A heal that lands somewhere else is a
     * heal failure - "we were never on the page" - and must not be reported as the page being wrong.
     */
    private fun healIdentity(k: SampleKit, page: String, proof: String, present: SemanticsMatcher) {
        if (k.healAttempts == 0) return
        // The same instrument as the declarative path: the unmerged tree, asked until the deadline. The five
        // hand-written cases passed `{ k.exists(...) }`, which is one look at the merged tree with no wait, so a
        // page whose proof sits inside a merging parent - or which composes it a moment after the last press -
        // was reported as "the case is no longer on that page".
        if (k.waitExistsUnmerged(present)) {
            k.write("00-heal-identity.txt", "heals=" + k.healAttempts + "\nidentity=proven by " + proof + "\n")
        } else {
            k.failures += "HEAL: the heal recovered " + k.healAttempts + " time(s) on " + page +
                " and the case is no longer on that page (proof: " + proof + ") - a heal failure, not a page failure"
        }
    }

    private fun footing(k: SampleKit) {
        // Footing is the page the canvas-overlap row was written from - its canvas printed "SECTION A-A" over the
        // line beneath it - so it records what its canvas draws, through the same helper pageCase uses.
        val canvasText = startCanvasText()
        k.open("home_footing", arrivedAt = k.R_("footing_design_now"))
        // The one place the case's inputs are stated. fcu 37 is deliberate: the two plan directions step to
        // different bar diameters only between 35.36 and 37.84 at fy 360 on a 600 mm depth, and 37 sits 0.75
        // and 0.84 MPa from those edges. The first version of this case used 39.5, which is outside the
        // window: the code gives dia 18 on both marks there, so that case could not have shown two diameters
        // at all. The plan size follows the service load, so Ps is what sets the bar counts; the two bar
        // preferences are left at the page defaults because the engine ignores a preference once it has its
        // own selection.
        // The exposure class and the cover it gives: class 2 at fcu 37 is Table 4-13's 25 mm, and the page floors
        // that at the largest bar (16 mm here), so 25 is the pair the page's own rule produces. The class is the
        // fixture's valid input, not an engineering assumption: a footing's class is the user's judgment and the
        // page has no default for it, so the fixture has to state one or the page correctly refuses.
        val typed = listOf(
            "colWidth" to "300", "colLength" to "600", "fcu" to "37", "fy" to "360",
            "soilCapacity" to "150", "axialLoad" to "1260", "axialServiceLoad" to "840",
            "exposureClass" to "2", "coverMm" to "25"
        )
        for ((id, value) in typed) setTaggedField(id, value)
        // The ECP durability row the cover's floor is read from. No row is preselected on the page, by design - a row
        // nobody chose is a fabricated input - so the fixture states one the way a user would, by pressing its chip.
        runCatching { k.tap(androidx.compose.ui.test.hasText("very dry, relative humidity below 30%", substring = true)) }
        k.hideKeyboard()
        val beforeDesign = k.screenTexts()
        k.tap(k.R_("footing_design_now"))
        healIdentity(k, "footing", "R.string.footing_design, the page title", k.R_("footing_design"))
        k.waitTextChanged(beforeDesign, 60000)
        k.dump("01-page")
        k.shot("01-page")

        // The engine states this on every isolated footing it designs: the punching check is the interior case, and an
        // edge or corner column is not checked. It is scope, not a fault, so it belongs where the verdict is. Both
        // surfaces owe it: the page in the language it is showing, resolved from the resource, and the report in the
        // engine's English. Until the engine's field reached FootingResult, neither printed it and every structural
        // check stayed green, which is why the sentence is asserted by name rather than left to a screenshot.
        // The target context can be English while the activity renders in Arabic. Declare the rendered locale.
        requireStrings(
            k, "footing",
            onPage = listOf(rule.activity.getString(com.civileg.app.R.string.footing_punching_interior_only)),
            inReport = listOf(com.civileg.app.domain.calculations.ecp.ECPFooting.PUNCHING_INTERIOR_ONLY)
        )

        // The band a reader takes as the answer, framed. This frame and the declined one further down are the pair
        // the verdict rule was written for: a text dump proves which sentences the page printed, and cannot show that
        // the band and the card under it are one card a reader reads as one answer. The anchor is the band's own
        // sentence, so a frame that does not contain it fails the capture rather than being written as a picture of
        // the form.
        k.step("verdict band, listed checks passed") {
            k.shotCard("12-band-passed", k.R_("footing_safe_review"))
        }

        k.step("drawing frame") {
            // 01-page is the top of the form. The drawing is a card further down and the two marks are
            // the whole question on this page, so the card gets its own frame rather than being left
            // out of the artifact set and read from a text dump instead.
            k.shotCard("08-drawing", k.R_("footing_drawing_title"))
        }
        drainCanvasText(k, "footing", canvasText)

        k.step("08 fields") {
            // What the page kept, not what the case typed. A field the page coerces or resets on the
            // tap looks accepted in a frame; the read-back is the only artifact that shows it.
            val text = StringBuilder()
            text.appendLine("# id typed shows_after_design_tap")
            for ((id, value) in typed) text.appendLine(id + " " + value + " " + fieldShows(id))
            k.write("08-fields.txt", text.toString())
        }

        k.step("pdf") {
            val pdf = k.export("02-report", hasTestTag("footing_pdf_report"))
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
            val attempt = runCatching { exportDxf(k, "03-drawing", k.RD("drawing_export_dxf_desc")) }
            val dxf = attempt.getOrNull()
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s. " +
                    dxfNotIssuedReason(k, "03-drawing", attempt.exceptionOrNull())
            } else {
                val s = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                        "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + s.layers.joinToString("|") +
                        // The sheet's own extent and the scale it fitted at, from the exporter, on every
                        // path that writes this file: a question about why a sheet landed on one scale rather
                        // than another is answered here rather than by a bound derived from the ladder.
                        "\nextent=" + com.civileg.app.utils.SheetFit.extentText() +
                        "\ndenominator=" + com.civileg.app.utils.SheetFit.denominatorText() +
                        "\nparse_error=" + (s.parseError ?: "none") + "\n"
                )
                if (s.parseError != null || s.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (s.parseError ?: "0 entities") + ")"
                }
                k.write("08-direction.txt", directionStatement(dxf, typed))
                // The callout classification for this page, read off the sheet rather than declared: the footing
                // drawing prints its bars as count-diameter callouts, so the gate is given the ones the DXF
                // carries. A sheet that stopped printing them fails here instead of being excused by a file that
                // says none, which is what this page's sheet would be lying about.
                val callouts = dxfCallouts(dxf)
                if (callouts.isEmpty()) {
                    k.failures += "CALLOUTS: the footing sheet prints no count-diameter callout, and this page's sheet is the one that prints them"
                } else {
                    k.write(
                        "09-callouts.txt",
                        "# footing: the count-diameter callouts its exported DXF prints, read from the drawing itself.\n" +
                            callouts.joinToString("\n") + "\n"
                    )
                }
            }
        }

        // The sheet's boxes are read here, after the export, and not at the drawing frame where the canvas dump
        // runs: the recorder has nothing to describe until the DXF exists.
        drainSheetBoxes(k, "footing", canvasText)

        // No 09-schedule.txt: this page's sheet DOES print a bar schedule, and the declaration that used to stand
        // here said the opposite - "the footing sheet designs no reinforcement and schedules no bars" - which is the
        // soil structure page's sentence, copied onto a page it is not true of. The sheet from run 52303525850 prints
        // MK, DIA, CUT, SPC, NO and KG with two rows (1 | dia 18 | 3009.9 | 111 | 28 | 168.3 and
        // 2 | dia 18 | 4109.9 | 111 | 19 | 156.0), a TOTAL (PRELIMINARY) of 324.3, and the count-diameter callouts
        // 28 dia 18 at 111 and 19 dia 18 at 111. A declaration is only owed by a page that prints no schedule, and
        // the bar-schedule guard reads the DXF's own table rather than this file, so the case declares nothing here.
        k.step("input change") {
            val before = k.dump("04-before-input-change")
            val beforeLines = PageDumpRows.plainLines(before).toSet()
            val fromAxial = fieldText("axialLoad")
            setTaggedField("axialLoad", "1800")
            k.hideKeyboard()
            val beforeDesign = k.screenTexts()
            k.tap(k.R_("footing_design_now"))
            k.waitTextChanged(beforeDesign, 60000)
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=axialLoad\nfrom=" + fromAxial + "\nto=1800\nlines_before=" + beforeLines.size +
                    "\nlines_changed=" + changed.size + "\nresponded=" + changed.isNotEmpty() +
                    "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "input change: axialLoad " + fromAxial + " -> 1800 left every visible line of the page unchanged"
            }
        }

        // The same page designs a combined footing, and a combined footing is the one design here that can hold no top row.
        // It is a mode of this page rather than a route of its own (Screen.kt has no combined entry), so it is driven inside
        // the footing page's case: one page, one artifact set, both modes.
        //
        // The numbers are the unit test's own case (CombinedFootingSheetBarsTest, "an ecp design with no top steel reports a
        // row that draws nothing"): equal column loads, 400 mm square columns 3 m apart, 500 mm deep on 250 kPa soil at
        // fcu 25 / fy 360. Nothing here is picked to force the state. Whichever of the two the design states is recorded in
        // 09-combined-rows.txt, and what the case asserts is that the page and the exported sheet agree about it and that
        // the row which is not drawn is stated on both - a page that prints nothing and a sheet that prints no mark must
        // not both pass.
        k.step("09 combined rows") {
            pickFootingType(CalculatorEngine.FootingType.ISOLATED, CalculatorEngine.FootingType.COMBINED)
            for ((id, value) in listOf(
                "colWidth" to "400", "colLength" to "400", "fcu" to "25", "fy" to "360",
                // The second column is its own input now: the page refuses a combined design without it, and the engine
                // no longer designs column 2 as column 1.
                "col2Width" to "400", "col2Depth" to "400",
                "axialLoad" to "500", "soilCapacity" to "250", "axialLoad2" to "500",
                "colDistance" to "3.0", "combinedThickness" to "500"
            )) setTaggedField(id, value)
            k.hideKeyboard()
            val beforeCombined = k.screenTexts()
            k.tap(k.R_("footing_design_now"))
            if (!k.textChanged(beforeCombined, 60000)) {
                k.failures += "09 combined: the design tap changed nothing on the page"
            }
            // The keyboard is put down again after the design tap: a field the design re-focuses leaves it over the
            // page, and shotCard then walks a viewport it cannot scroll and reports a truncated capture instead of the
            // card. The card is the evidence that this design produced a drawing at all, so it is captured with the
            // whole page visible.
            k.hideKeyboard()
            k.shotCard("09-combined-drawing", k.R_("footing_drawing_title"))
            k.dump("09-combined-page")

            val noteTop = k.textIn(Locale.ENGLISH, "footing_row_note_top")
            val noteTransverse = k.textIn(Locale.ENGLISH, "footing_row_note_transverse")
            val pageSaysTop = k.dumpHas(noteTop)
            val pageSaysTransverse = k.dumpHas(noteTransverse)

            if (dxfButtonMissing(k, "09-combined-drawing", k.RD("drawing_export_dxf_desc"))) return@step
            val dxf = exportDxf(k, "09-combined-drawing", k.RD("drawing_export_dxf_desc"))
            if (dxf == null) {
                // Two different findings wear one message here, and the old one could only say the second: a page that
                // holds no combined design at all, and a page that holds one whose drawing the exporter would not build.
                // The drawing card is drawn from the result, the DXF from buildDxfDrawing(), so a card on the page with
                // no file is the second one. The window it waited opens the sentence in the form the export-window
                // guard reads, and which finding this was follows it: the guard counts one sentence per call site, so
                // the diagnosis is appended rather than written as a second sentence beside it.
                val why = if (k.exists(k.R_("footing_drawing_title")))
                    " The page holds a combined design, so this is a drawing the exporter would not build: the card is" +
                        " drawn from the result and the file from buildDxfDrawing(), which returns null for a refused" +
                        " result or a zero length or column spacing."
                else
                    " The page shows no drawing card after the combined design, so there was no drawing to export -" +
                        " the design was refused or never ran."
                k.failures += "09 combined: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s." +
                    why + " Folders at the tap: " + dxfFolderReport()
                return@step
            }
            // The sheet's own text, joined and whitespace-collapsed before it is searched: a note wraps to the sheet width,
            // so one sentence can arrive as two TEXT entities and a line-by-line contains() would miss it.
            val sheetTexts = dxfTexts(dxf)
            val sheet = sheetTexts.joinToString(" ").replace(Regex("\\s+"), " ")
            val sheetHasTopMark = sheet.contains("3 TOP LONG.")
            val sheetHasTransverseMark = sheet.contains("2 TRANS. BOTTOM")
            // The clause each sentence has to leave on the sheet, taken from the sentence itself rather than retyped: the
            // part before the colon fits one wrapped line at any sheet size, and a reworded sentence is checked as it now
            // reads instead of quietly matching nothing.
            fun clause(row: FootingRowNotes.Row) = row.sentence.substringBefore(": ").removePrefix("The design ")
            val sheetSaysTop = sheet.contains(clause(FootingRowNotes.Row.LONGITUDINAL_TOP))
            val sheetSaysTransverse = sheet.contains(clause(FootingRowNotes.Row.TRANSVERSE_BOTTOM))

            // Both artefacts, both rows: the mark and the sentence are opposites, and each has to be on the artefact that
            // owes it. Either check alone passes a page that says nothing about a row it also does not draw.
            if (sheetHasTopMark) {
                k.expectAbsent("09 combined: a top row is designed", noteTop)
                if (sheetSaysTop) k.failures +=
                    "09 combined: the sheet prints mark 3 and the sentence that says the design holds no top row"
            } else {
                k.expect("09 combined: no top row is designed", noteTop)
                if (!sheetSaysTop) k.failures +=
                    "09 combined: the design holds no top row and the page says so, but the sheet's notes do not"
            }
            if (sheetHasTransverseMark) {
                k.expectAbsent("09 combined: a transverse row is designed", noteTransverse)
                if (sheetSaysTransverse) k.failures +=
                    "09 combined: the sheet prints mark 2 and the sentence that says the design holds no transverse row"
            } else {
                k.expect("09 combined: no transverse row is designed", noteTransverse)
                if (!sheetSaysTransverse) k.failures +=
                    "09 combined: the design holds no transverse row and the page says so, but the sheet's notes do not"
            }
            // The note a row the design does not hold is owed by the combined dump, not by the design dump: it is
            // written only in this run. Declared only for the branch this run took - a page that designs the row
            // prints the row and correctly prints no note, so an unconditional declaration would redden whichever
            // branch the fixture did not take.
            val owedRowNotes = listOfNotNull(
                if (sheetHasTopMark) null
                else rule.activity.getString(com.civileg.app.R.string.footing_row_note_top),
                if (sheetHasTransverseMark) null
                else rule.activity.getString(com.civileg.app.R.string.footing_row_note_transverse)
            )
            if (owedRowNotes.isNotEmpty()) {
                requireStrings(k, "footing", onPage = owedRowNotes, onPageArtifact = "09-combined-page.txt")
            }
            k.write("09-combined-rows.txt",
                "# what the combined design states, and what each artefact says about the rows it does not hold\n" +
                    "sha=" + (InstrumentationRegistry.getArguments().getString(SHA_ARG) ?: "unknown") + "\n" +
                    "dxf=" + dxf.name + " bytes=" + dxf.length() + " text_entities=" + sheetTexts.size + "\n" +
                    "top_row_designed=" + sheetHasTopMark + "\n" +
                    "transverse_row_designed=" + sheetHasTransverseMark + "\n" +
                    "page_says_no_top_row=" + pageSaysTop + "\n" +
                    "page_says_no_transverse_row=" + pageSaysTransverse + "\n" +
                    "sheet_says_no_top_row=" + sheetSaysTop + "\n" +
                    "sheet_says_no_transverse_row=" + sheetSaysTransverse + "\n" +
                    "# the guard is exercised only when a row the design does not hold was drawn nowhere and stated on both\n" +
                    "guard_exercised=" + ((!sheetHasTopMark && pageSaysTop && sheetSaysTop) ||
                        (!sheetHasTransverseMark && pageSaysTransverse && sheetSaysTransverse)) + "\n" +
                    "\n# every text the sheet carries, in file order\n" + sheetTexts.joinToString("\n") + "\n"
            )
        }

        // The incomplete assessment, reached on purpose, and last so every artefact above is the good design's.
        //
        // The header "ASSESSMENT INCOMPLETE - a check was not performed" prints only when a check was declined and no
        // listed check failed (footingAssessmentIncomplete, domain/calculations/base/FootingAssessment.kt), and the card under it is
        // what names the check. The declined check is punching: the critical section at d/2 from the column face has
        // to fit inside the footing, the plan comes from the bearing area and is deliberately never widened to make
        // the check fit, and when it does not fit the check is returned not-assessed with its reason
        // (ECPFooting.kt:265-284). A soil capacity the load does not need is what shrinks the plan without touching
        // the loads: 840 kN of service load over 900 kN/m2 is a plan under the 300 x 600 column plus d, so the
        // section no longer fits.
        //
        // Both sentences are asserted by name: the header, and the card's "Did not run:" label that the declined row
        // carries (SafetyChecksCard.kt:48). If the design fails a check instead, the header goes to the unsafe
        // sentence and this fails here rather than passing on a screenshot.
        k.step("incomplete assessment") {
            setTaggedField("soilCapacity", "900")
            k.hideKeyboard()
            val before = k.screenTexts()
            k.tap(k.R_("footing_design_now"))
            k.waitTextChanged(before, 60000)
            k.dump("11-incomplete-assessment")
            // The two sentences this state owes are owed by this dump, not by 01-page: the design dump is the page as
            // it opens, and a refusal that only appears after the design is pressed is absent from it by design. The
            // declaration said so nowhere, so run 52372209654 declared both against 01-page.txt and the workflow read
            // them there.
            requireStrings(
                k, "footing",
                onPage = listOf(
                    rule.activity.getString(com.civileg.app.R.string.footing_incomplete_review),
                    rule.activity.getString(com.civileg.app.R.string.check_did_not_run)
                ),
                onPageArtifact = "11-incomplete-assessment"
            )
            // Beside the dump, not over it. This used to write "11-incomplete-assessment.txt" - the same name k.dump
            // had just written - so the capture that would have shown whether the page printed the two sentences was
            // replaced by four lines of summary, and the run's own failures say the sentences were not found with
            // nothing left to check that against. The values are the resolved text, not the resource id: the file
            // said "header=2131821279" for a sentence a reader cannot read.
            k.write(
                "11-incomplete-assessment-summary.txt",
                "# the incomplete header, and the row that names the check that did not run\n" +
                    "soil_capacity=900 axial_service=840\n" +
                    "header=" + rule.activity.getString(com.civileg.app.R.string.footing_incomplete_review) + "\n" +
                    "row_label=" + rule.activity.getString(com.civileg.app.R.string.check_did_not_run) + "\n"
            )
            // The declined state's band, framed beside 12-band-passed, and last in the step so every assertion above
            // reads the dump rather than a viewport this frame has scrolled. Until it existed the declined state was a
            // text dump and the passing state was a dump plus a picture of the form, so the one comparison the verdict
            // rule turns on - a reader seeing a different band - had no artifact behind it.
            k.shotCard("11-band-incomplete", k.R_("footing_incomplete_review"))
        }
    }

    /**
     * Picks a footing type from the page's type field.
     *
     * The field's value and the menu items are the enum's own names, which are not string resources: they carry both
     * languages themselves, so the field is found by either and the case works on an English and an Arabic page alike.
     */
    private fun pickFootingType(shown: CalculatorEngine.FootingType, wanted: CalculatorEngine.FootingType) {
        val field = hasText(shown.displayNameEn) or hasText(shown.displayNameAr)
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(field) }
            rule.onAllNodes(field).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodes(field)[0].performClick()
        rule.waitForIdle()
        val item = (hasText(wanted.displayNameEn) or hasText(wanted.displayNameAr)) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(item).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(item).onLast()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /**
     * Seismic, equivalent lateral force (ECP 201 / ASCE 7-16 / SBC 301). This page's inputs carry no test
     * tags, so the input-change step uses the page's own first numeric field the way the sweep's probe
     * does: it reads the value the page shipped with, steps it, recalculates, and puts the original back.
     * No engineering input is invented, and 06-input-change.txt names the field by its position and value
     * rather than by an id the page does not have.
     */
    private fun seismic(k: SampleKit) {
        // The other bespoke case that frames its drawing: recorded the same way, from the same helper.
        val canvasText = startCanvasText()
        k.open("home_seismic", arrivedAt = k.R_("seismic_calc_button"))
        k.hideKeyboard()
        // Every input that decides the base shear is refused until the engineer enters it (SeismicRequiredInputs
        // .ecpMissing): zone, soil, Ct, floors, average floor height, total weight, I and R. Until this case filled
        // them, every seismic artifact in the project was a picture of that refusal - the case tapped the button,
        // the page printed what it was missing, the screen text changed, and the case read as satisfied.
        // The three dropdowns are chosen by the tag the page now carries, the five numeric fields by theirs. The
        // values are an ordinary five-storey reinforced-concrete frame on medium soil in Zone 3, and the case
        // asserts below that the page designs with them rather than refusing.
        k.step("required inputs") {
            pickTagged("field_zone", "Zone 3")
            pickTagged("field_soil", "Class C")
            pickTagged("field_ct", "0.075")
            for ((id, value) in listOf(
                "numFloors" to "5",
                "avgFloorHeight" to "3.0",
                "totalWeight" to "5000",
                "importanceFactor" to "1.0",
                "reductionFactor" to "5.0"
            )) setTaggedField(id, value)
            k.hideKeyboard()
        }
        val beforeDesign = k.screenTexts()
        k.tap(k.R_("seismic_calc_button"))
        k.waitTextChanged(beforeDesign, 90000)
        k.dump("01-page")
        k.shot("01-page")

        // The design these inputs produce, and the drawing it draws. The notes block that #1457 prints is NOT
        // asserted here: this page passes no DrawingResultSummary to ProfessionalSeismicDrawing, so
        // drawSheetAnnotations draws only the north arrow and this sheet has neither the result strip nor the
        // notes under it. That assertion is deferred to the card that gives this page a summary - it cannot be
        // made true by a tag, and a case that asserted it now would be asserting pixels that are not drawn.
        // The refusal check reads the dump taken above, at the form, where a refusal would be printed. The result
        // card is further down the page, so it gets its own scroll and its own dump: an assertion read off a dump
        // taken before the scroll would report a card the page is showing as missing.
        k.step("no refusal") {
            k.expectAbsent(
                "seismic design refused",
                "Select the seismic zone (ECP 201)",
                "Select the soil class (ECP 201)",
                "Select the structural system for Ct (ECP 201)",
                "Enter the importance factor I",
                "Enter the response modification factor R"
            )
        }
        k.step("result card") {
            k.waitVisible(k.R_("seismic_results"))
            k.dump("02-results")
            k.shot("02-results")
            k.expect("seismic result card", "Seismic Analysis Results")
            // Owed by 02-results, the dump taken after the scroll: 01-page is the form above, where the card is not
            // on screen, so a declaration against the default would compare a dump that cannot contain it.
            requireStrings(
                k, "seismic",
                onPage = listOf(rule.activity.getString(com.civileg.app.R.string.seismic_results)),
                onPageArtifact = "02-results.txt"
            )
        }
        // The number, not a typed constant: the case asks the engine the same question the page asked it - the
        // same zone, soil, Ct, floors, height, weight, I and R, the detailing switch left unconfirmed and the
        // spectrum left at Type 1, which is how the page ships - and compares the base shear it gets with the one
        // the page prints, formatted the page's own way. A constant here would be a second spec that drifts from
        // the engine; this cannot. A card that appears with a blank or a zero in it fails here, which is the case
        // this assertion exists for: text changing was never a result.
        k.step("base shear is the engine's") {
            val engineResult = runCatching {
                val storey = SeismicStoreyModel.derive(5000.0, 5, 3.0)
                val engine = ECPSeismic(
                    ct = 0.075,
                    storeys = 5,
                    meetsLimitedDuctilityDetailing = false,
                    spectrumType = SeismicSpectrumType.TYPE_1
                )
                engine.assessStoreyDrift(
                    engine.calculateBaseShear(
                        totalWeight = 5000.0,
                        seismicZone = SeismicZone.ZONE_3,
                        soilType = SoilType.C,
                        importanceFactor = 1.0,
                        responseModificationFactor = 5.0,
                        buildingHeight = storey.buildingHeightM
                    ),
                    storey.storeyWeightsKn,
                    storey.levelHeightsM,
                    null
                )
            }.getOrNull()
            if (engineResult == null) {
                k.failures += "base shear: the engine could not be asked for this design, so the page's number is unchecked"
            } else {
                val shown = "${"%.2f".format(engineResult.baseShear)} kN"
                val onPage = k.dumpHas(shown)
                k.write("02-base-shear.txt",
                    "engine_base_shear_kN=" + "%.2f".format(engineResult.baseShear) +
                        "\npage_line=" + shown +
                        "\npage_shows_it=" + onPage +
                        "\nsource=ECPSeismic asked for exactly the inputs this case typed: Zone 3, Class C, Ct 0.075," +
                        " 5 floors, 3.0 m, W 5000 kN, I 1.0, R 5.0, limited-ductility detailing unconfirmed," +
                        " spectrum Type 1. No constant is asserted; the comparison is against the engine.\n"
                )
                if (engineResult.baseShear <= 0.0) {
                    k.failures += "base shear: the engine returned " + engineResult.baseShear + " for this design"
                }
                if (!onPage) {
                    k.failures += "base shear: the page does not show the engine's number (" + shown + ")"
                }
            }
        }
        k.step("drawing") {
            k.shotCard("08-drawing", hasTestTag("seismic_drawing"))
        }
        drainCanvasText(k, "seismic", canvasText)

        // The drawing first, then the report: the report's export opens the platform share sheet, and a
        // DXF click that lands on that sheet writes nothing and reads as a page that cannot export. Each
        // export also starts from a settled foreground, so no step inherits the previous step's sheet.
        k.step("dxf") { dxfStep(k, hasText("DXF")) }
        // After the export, not at the drawing frame above: the boxes are the export's own drawing.
        drainSheetBoxes(k, "seismic", canvasText)
        k.settleForeground()
        k.step("pdf") { pdfStep(k) }
        // Code-derived, not read from an exported report: the seismic page reports base shear and its
        // distribution and designs no reinforcement, so its report has no bar to call out. The first artifact run
        // that exports this page's PDF confirms or corrects this.
        k.write(
            "09-callouts.txt",
            "# seismic declares that its sheet prints no count-diameter callout, and why.\n" +
                "the seismic page reports base shear and its distribution and designs no reinforcement, so its " +
                "report has no bar to call out\n"
        )
        k.write(
            "09-schedule.txt",
            "# seismic declares that its sheet prints no bar schedule, and why.\n" +
                "the seismic page reports base shear and its distribution, designs no reinforcement and schedules no bars"
        )

        k.step("input change") {
            // Re-open the page before probing it. The export steps recover the foreground by going back,
            // which can leave the app on the hub; a probe that measures another screen finds no field.
            k.settleForeground()
            k.open("home_seismic", arrivedAt = k.R_("seismic_calc_button"))
            k.waitVisible(k.R_("seismic_calc_button"))
        healIdentity(k, "seismic", "R.string.seismic_calc_button", k.R_("seismic_calc_button"))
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
                val beforeLines = PageDumpRows.plainLines(k.dump("04-before-input-change")).toSet()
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

            // The half above compares the screen with itself: the field it typed changed, so visible lines change
            // whether or not the card was recomputed, and a card computed from the previous zone would pass it. This
            // half compares the result with the fields. A change that feeds the base shear must leave no card at all -
            // a stale card is invisible by construction, which is why this page carried one - and the card a re-solve
            // produces must name the zone the field shows, not the one before it.
            val zoneBefore = k.screenTexts()
            pickTagged("field_zone", "Zone 4")
            k.hideKeyboard()
            k.dump("08-after-zone-change")
            val cardGone = !k.dumpHas("Seismic Analysis Results")
            k.expectAbsent("a changed zone leaves no result behind", "Seismic Analysis Results")
            k.tap(k.R_("seismic_calc_button"))
            k.waitTextChanged(zoneBefore, 90000)
            k.waitVisible(k.R_("seismic_results"))
            k.dump("09-zone-resolved")
            val zoneLine = "Zone 4 - Very High"
            val zoneShown = k.dumpHas(zoneLine)
            val staleShown = k.dumpHas("Zone 3 - High")
            k.write("10-input-change-zone.txt",
                "field=field_zone\nfrom=Zone 3\nto=Zone 4\n" +
                    "card_after_change_absent=" + cardGone + "\n" +
                    "card_names_zone_4=" + zoneShown + "\n" +
                    "card_still_names_zone_3=" + staleShown + "\n" +
                    "source=the card prints the zone the result carries (SeismicBaseShearResult.zoneAndAgLabel), " +
                    "so a card that outlived the field would print the old zone here\n"
            )
            k.shot("11-input-change-zone")
            if (!zoneShown) k.failures += "input change: the card does not name Zone 4 after solving with it"
            if (staleShown) k.failures += "input change: the card still names Zone 3 after the zone was set to Zone 4"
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
        k.open("home_frame", arrivedAt = k.RN("frame_start_place_first"))
        k.hideKeyboard()
        stamp(k, "01-open")
        // The page opens on its canvas with the start panel over it. At zero nodes the two template cards are the only
        // input there is, so they are what the first frame has to show.
        k.shot("09-start-panel-top")
        scrollStartPanel(k, toEnd = true)
        k.shot("01-page")
        k.dump("01-page")
        // The start panel is this page's own node: it is composed on the frames page before any analysis runs, so it
        // proves the case is still there even though nothing has been designed yet.
        healIdentity(k, "frame", "testTag frame_start_portal", k.RN("frame_start_portal"))
        // Code-derived, not read from an exported report: the frames page reports member forces from the analysis
        // and designs no reinforcement, so its report has no bar to call out. The first artifact run that exports
        // this page's PDF confirms or corrects this.
        k.write(
            "09-callouts.txt",
            "# frame declares that its sheet prints no count-diameter callout, and why.\n" +
                "the frame page reports member forces from the analysis and designs no reinforcement on it, so its " +
                "report has no bar to call out\n"
        )
        k.write(
            "09-schedule.txt",
            "# frame declares that its sheet prints no bar schedule, and why.\n" +
                "the frame page reports member forces from the analysis, designs no reinforcement on it and schedules no bars"
        )

        // The frames page builds no PageSpec, so its required sentence is declared here, beside the two
        // classifications above and for the same reason: this case is the only place that knows what it drew. The
        // Chapter 18 scope and the per-check reasons the row lists are the engine's sentences and stay with the
        // engine's tests. The declaration itself is below, after the step that puts a frame on the page - it used to
        // stand here, and on run 52253518014 that asserted it against the page as opened.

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
            val beforeLines = PageDumpRows.plainLines(beforeDump).toSet()
            val before = k.screenTexts()
            k.tap(k.RN("frame_start_use") and hasClickAction() and hasAnyAncestor(startPanel(k)))
            val responded = k.textChanged(before, 60000)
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

        // The Results tab is the page's own frame around everything it reports, and this asserted it above, on the page
        // as opened. The dump from run 52253518014 says what that meant: it is the start panel - the page title at
        // top=50, "ابدأ إطاراً" at 630, the two template cards, the material chips, the app's bottom navigation - the
        // walk reached its end at offset 0 of 0, and there is no tab bar of any kind in it. النتائج appears 0 times,
        // and so do Analysis, Design and Results in Latin. So the sentence is declared here, after the step that puts
        // a frame on the page, and owed by the dump that follows that tap.
        //
        // What this does not claim: whether this page ever draws a Results tab is still open. Answering it needs a
        // dump taken after ابدأ إطاراً is tapped, and this case's own dump is the only one that exists. Moving the
        // assertion is the part the artifact proves - the case asserted a sentence on a page that had not been given
        // the chance to print it.
        requireStrings(
            k, "frame",
            onPage = listOf(rule.activity.getString(R.string.frame_tab_results)),
            onPageArtifact = "05-after-input-change"
        )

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
                    k.open("home_frame", arrivedAt = k.RN("frame_start_place_first"))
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
                        responded = k.textChanged(before, 60000)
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

        // The row this case was extended for. A member typed Brace is the one member type this page refuses to design,
        // and a refusal read about in a unit test is not the same claim as a card seen saying it.
        //
        // How the type is chosen is the page's, not a guess, and it took a run to learn: this page has no members tab.
        // The drawing/nodes/members/loads/results tabs belong to FrameAnalysisScreen, which has no call site in the
        // app, so there is nowhere here to re-type a member that already exists. The one control that carries a member
        // type is the tools popup, which is where a user places a member - and its chips are literal labels, "مائل" /
        // "Brace", not the resource the members list would use. Run 52584477263 is the run that said so, in
        // failures.txt, after the first version of this step looked for a tab that does not exist.
        k.step("a member placed as a brace") {
            val toolsGlyph = hasContentDescription("الأدوات") or hasContentDescription("Tools")
            val before = canvasMemberCount()
            if (!k.exists(toolsGlyph)) {
                k.dump("16-tools-missing")
                k.failures += "BRACE: the page draws no tools control, so a member type could not be chosen"
            } else {
                k.tapHere(toolsGlyph)
                val memberTool = hasText("عضو") or hasText("Member")
                if (!k.exists(memberTool)) {
                    k.dump("16-tools-no-member-tool")
                    k.failures += "BRACE: the tools popup offered no member tool, so no member could be placed"
                } else {
                    k.tapHere(memberTool)
                    val braceChip = hasText("مائل") or hasText("Brace")
                    if (!k.exists(braceChip)) {
                        k.dump("16-tools-no-brace-chip")
                        k.failures += "BRACE: the tools popup offered no brace type chip, so a member cannot be placed " +
                            "as a brace on this page at all"
                    } else {
                        k.tapHere(braceChip)
                        k.shot("16-tools-brace-picked")
                        // The popup closes by its own X. Guarded rather than assumed: a popup that dismisses itself on
                        // the type press is not a failure, and pressing a control that is gone would abort the case.
                        val close = hasContentDescription("إغلاق") or hasContentDescription("Close")
                        if (k.exists(close)) k.tapHere(close)
                        // A tap on empty canvas CREATES a joint (FrameWorkspaceScreen:324, `tap.nodeId ?:
                        // addNode(snap(...))`), so two taps below the portal made two free joints and one member
                        // between them: a disconnected mechanism, and the solve that followed never returned. Run
                        // 52588317063 is what that looked like - SOLVE failed at 180 s and the card had no design to
                        // show - and the summary chip is what says it, joints going from four to six.
                        //
                        // A brace connects two joints that already exist, so the taps go on joints. The canvas tags
                        // members and not joints, but three members are enough to find them: the portal's two columns
                        // share a midpoint y, its beam sits above them, and the four joints follow from those
                        // midpoints. Nothing is added but the member.
                        val jointsBefore = jointCount()
                        val mids = rule.onAllNodes(memberTags(), useUnmergedTree = true).fetchSemanticsNodes()
                            .map { it.boundsInRoot.center }
                        if (mids.size < 3) {
                            k.write("16-brace-placed.txt",
                                "The canvas holds " + mids.size + " member nodes, too few to derive the portal's " +
                                    "joints.\nThe page's text at that moment:\n\n" +
                                    k.screenTexts().joinToString("\n"))
                            k.failures += "BRACE: fewer than three member nodes on the canvas, so no joint could be " +
                                "located to brace"
                        } else {
                            // The beam is the highest midpoint; the two columns are the next two, left and right.
                            val byY = mids.sortedBy { it.y }
                            val beam = byY.first()
                            val columns = byY.drop(1).sortedBy { it.x }.take(2)
                            val cy = (columns[0].y + columns[1].y) / 2f
                            // Bottom-right and top-left: a diagonal across the portal, which is what a brace is.
                            val bottomRight = Offset(columns[1].x, 2f * cy - beam.y)
                            val topLeft = Offset(columns[0].x, beam.y)
                            rule.onRoot().performTouchInput { click(bottomRight) }
                            rule.onRoot().performTouchInput { click(topLeft) }
                            val placed = runCatching {
                                rule.waitUntil(15_000) { canvasMemberCount() > before }
                            }.isSuccess
                            val jointsAfter = jointCount()
                            k.shot("16-brace-placed")
                            if (!placed) {
                                k.write("16-brace-placed.txt",
                                    "Two taps on the portal's joints with the member tool and the brace chip selected " +
                                        "placed no member: members before=" + before + " after=" + canvasMemberCount() +
                                        "\nThe page's text at that moment:\n\n" + k.screenTexts().joinToString("\n"))
                                k.failures += "BRACE: the member tool placed no member, so no brace card can be " +
                                    "photographed"
                            } else if (jointsAfter != jointsBefore) {
                                // The check that would have caught the mechanism before the solve spent 180 s on it.
                                k.write("16-brace-joints.txt",
                                    "joints before=" + jointsBefore + " after=" + jointsAfter + "\n" +
                                        "members before=" + before + " after=" + canvasMemberCount() + "\n" +
                                        "A brace connects two joints that already exist; a tap that added a joint " +
                                        "built a mechanism instead, and the solve cannot return a result for it.\n")
                                k.failures += "BRACE: the brace taps added a joint (joints " + jointsBefore + " -> " +
                                    jointsAfter + "), so the member does not connect two existing joints"
                            }
                        }
                    }
                }
            }
        }

        k.step("solve") {
            stamp(k, "04-before-solve")
            // Solve is the app-bar button. Its label and its press are separate nodes on this page, so the control is
            // resolved as whichever node carries both.
            k.tapHere(frameControl(k, k.R_("frame_solve")))
            // A solve is proved by the page's own statement that a result exists: the maximum-value readout carries
            // the tag frame_results_ready and is drawn only when the page is solved (FrameWorkspaceScreen.kt, where
            // maxValue is passed only under `solved`). Waiting on "the page's text changed" was satisfied by the Solve
            // pill repainting itself, which is how a 400 ms "solve" was recorded on a page that had not solved
            // anything. This case used to wait on frame_results_strip_ready, which is set inside FrameMemberCardStrip -
            // a composable with no call site anywhere in the app - so that tag could not appear and the wait could only
            // time out, which read as the frames page being unable to solve when it had already solved.
            // waitUntil returns Unit, so the Result is the proof that the wait finished rather than a Boolean.
            val solved = runCatching {
                rule.waitUntil(180_000) { k.existsUnmerged(hasTestTag("frame_results_ready")) }
            }.isSuccess
            stamp(k, "05-after-solve")
            k.shot("10-solved-canvas")
            if (!solved) {
                k.write("10-solved-canvas.txt",
                    "No frame_results_ready node appeared within 180 s of Solve, so the page never stated that it " +
                    "held a result. The page's text at that moment:\n\n" +
                        k.screenTexts().joinToString("\n")
                )
                k.failures += "SOLVE: no frame_results_ready node appeared within 180 s of Solve, so no result " +
                    "exists; the page's text at that moment is in 10-solved-canvas.txt"
            }
            if (!k.exists(k.RD("frame_tab_results"))) {
                k.failures += "SOLVE: the result-tables control is not on the page after Solve"
            }
        }

        k.step("brace card carries the refusal") {
            // The card is the claim. A member typed Brace must carry the refusal sentence and neither a tick nor a
            // warning mark; the sentence is asserted here and the mark is what the two frames are for, because no
            // assertion over the semantics tree can see a mark drawn inside an icon with no content description.
            val sentence = hasText("A brace is not designed here", substring = true) or
                hasText("لا يصمم هذا التطبيق العنصر المائل", substring = true)
            // A canvas tap opens a member card only in Select mode, and the tools sheet is how a user gets there.
            val toolsGlyph = hasContentDescription("الأدوات") or hasContentDescription("Tools")
            if (k.exists(toolsGlyph)) k.tapHere(toolsGlyph)
            val selectTile = hasText("تحديد") or hasText("Select")
            if (k.exists(selectTile)) k.tapHere(selectTile)
            var found = false
            var openedCount = 0
            val count = canvasMemberCount()
            for (i in 0 until count) {
                // Read the nodes again each pass: a card that is open covers the canvas, and the list is only valid
                // for the frame it was read on.
                val centre = rule.onAllNodes(memberTags(), useUnmergedTree = true).fetchSemanticsNodes()
                    .getOrNull(i)?.boundsInRoot?.center ?: continue
                rule.onRoot().performTouchInput { click(centre) }
                val opened = runCatching {
                    rule.waitUntil(20_000) { k.existsUnmerged(hasTestTag("frame_member_card_expanded")) }
                }.isSuccess
                if (opened) openedCount++
                if (opened && k.existsUnmerged(sentence)) {
                    k.shot("17-brace-card")
                    // The sentence sits under the member's own numbers, so it can be below the card's fold: the second
                    // frame scrolls the card to it rather than leaving the reader to trust the first one.
                    runCatching { bringIntoView(sentence) }
                    k.shot("17-brace-card-sentence")
                    found = true
                    k.tapHere(k.RD("close"))
                    break
                }
                if (opened) {
                    k.tapHere(k.RD("close"))
                    runCatching { rule.waitUntil(10_000) { !k.existsUnmerged(hasTestTag("frame_member_card_expanded")) } }
                }
            }
            if (!found) {
                k.write("17-brace-card.txt",
                    "No member card carried the brace refusal sentence after the solve.\n" +
                        "members on canvas=" + count + " cards opened=" + openedCount +
                        "\nThe page's text at that moment:\n\n" + k.screenTexts().joinToString("\n"))
                k.failures += "BRACE CARD: no member card on the solved canvas carried the brace refusal sentence, so " +
                    "the row's frame was not produced"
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
            k.step("fresh page") {
                // "A fresh page" has to be made, not assumed: the page autosaves its model and restores it in the
                // ViewModel's init, so the portal this run built is already in `nodes` on the first frame of the next
                // open, the start panel - drawn only at zero members - is never composed, and its placement button
                // cannot be found by text or by tag. Entering the member tool from the tools sheet instead would test
                // a different door from the one this step is about, and would hide the fact that a saved draft is what
                // closed this one.
                //
                // The page is left first: the ViewModel that owns the autosave is cleared when its entry pops, and a
                // clear that ran while it was still alive could be overwritten by its pending 600 ms autosave.
                k.tap(k.R_("nav_design_hub"))
                k.hideKeyboard()
                k.clearSavedDraft()
            }
            k.open("home_frame", arrivedAt = k.RN("frame_start_place_first"))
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

    /**
     * The 2D plan. It does not go through pageCase: there is no Design control, because the drawing and its quantities
     * are live, its inputs are a grid typed as two comma lists, and its one action is a tap on the drawing.
     *
     * Two states are asserted against the page's own model, never against a constant: a plan with nothing placed says
     * so and prints no total, and a plan with one column placed prints that column's own numbers and a total. The
     * difference between those two is the whole point of the row this page is on.
     *
     * The page owes no 02-report.pdf yet. It has no report control at all, which is the PDF row's work, and the
     * contract line for this page says so instead of leaving the file silently missing.
     */
    private fun plan2d(k: SampleKit) {
        // The plan lives inside a project, so the page opens on the picker and the case creates the project it reads:
        // a project is also the only way the drawing has a stored grid.
        k.tap(k.R_("toolbox_title"))
        // The tools hub card, named by its subtitle. The bottom tab carries the plan's own name now, so
        // plan2d_title matches two nodes on this screen and [0] would depend on tree order.
        k.tap(k.R_("plan2d_sub"))
        // The name this case gives its project, kept so the reopen step can find the same project again.
        val projectName = "plan-" + k.sha.take(7)
        k.setField("Project name", projectName)
        k.tap(k.R_("plan2d_pick_create"))
        // The page's own grid field, not its quantities heading: a brand-new project has no stored plan, so the page
        // draws no quantities block at all until a grid is applied. Waiting for the heading timed out on a page that was
        // open and correct, which is what run 49706794038 recorded.
        k.waitVisible(k.R_("plan2d_x_spans"))
        healIdentity(k, "plan2d", "R.string.plan2d_x_spans", k.R_("plan2d_x_spans"))
        k.hideKeyboard()
        // The callout classification for this page: the plan prints the quantities and sizes it took from the design
        // results, and the sheet carries a bar bending schedule with marks, a subtotal by grade and diameter and the
        // total steel weight. It draws no reinforcement of its own, so it has no count-diameter callout to print.
        // Written here because this case builds no PageSpec.
        k.write(
            "09-callouts.txt",
            "# plan2d declares that its sheet prints no count-diameter callout, and why.\n" +
                "the plan prints the quantities and sizes taken from the design results, and its sheet carries a bar " +
                "bending schedule with marks, a subtotal by grade and diameter and the total steel weight; it draws no " +
                "reinforcement of its own, so it has no count-diameter callout to print\n"
        )
        // No 09-schedule.txt: this page's sheet does print a bar schedule (PlanDxfBuilder draws the BBS block when the
        // plan has bar quantities), so the case declares nothing here. A declaration is only owed by a page that
        // prints no schedule, and the bar-schedule guard reads the DXF's own table.
        // The page's own standing notice, drawn at the top of the plan screen with no condition in front of it
        // (Plan2DScreen.kt:138). It is the plan's statement of what its quantities are and are not, so it is the
        // sentence this page owes a reader; the per-plan non-completion reason the row lists depends on the plan the
        // case builds and is not pinned by a fixture that does not reach it.
        requireStrings(k, "plan2d", onPage = listOf(rule.activity.getString(R.string.plan2d_disclaimer)))

        k.step("plan opened") {
            // A new project has no stored plan, so the page draws no quantities block at all: nothing has been said
            // about quantities yet, which is a different state from a plan that says nothing is placed.
            if (k.exists(hasTestTag("plan2d_quantities_total"))) {
                k.failures += "OPEN: a total row is printed for a project with no stored plan"
            }
            // Export is pressable before anything is entered, and pressing it says why it cannot draw yet. A disabled
            // button would say nothing, and the engineer would have to guess which input it was waiting for.
            val res = rule.activity.resources
            val noGrid = res.getString(R.string.plan2d_export_no_grid)
            k.tap(k.R_("export_autocad_dxf"))
            // The project name was typed a moment ago and the keyboard can still be animating out over the page, which
            // truncates the dump and reads as "the sentence is not on the page" for a sentence that is (run 49711317554).
            k.hideKeyboard()
            val opened = k.dump("00-export-with-no-grid")
            k.shot("00-export-with-no-grid")
            val printed = opened.contains(noGrid)
            // The summary goes to its own file: k.dump() writes <name>.txt, so writing the summary to the dump's own
            // name replaced the page's text with the case's notes about it - and the notes quote the sentence the
            // page was supposed to print, which would make any declaration pointed at that file true by construction.
            // Five dumps in this case were replaced that way; the summaries keep their step number and gain -check.
            k.write("00-export-with-no-grid-check.txt",
                "pressed=Export AutoCAD (DXF), with no grid entered\n" +
                    "expected=" + noGrid + "\n" +
                    "printed=" + printed + "\n"
            )
            if (!printed) {
                k.failures += "EXPORT: pressing Export with no grid does not say why it cannot draw (\"$noGrid\")"
            }
        }

        k.step("input change") {
            // The grid is the page's first input, and it is also what makes the quantities block exist: the block is
            // drawn from a computed table and a new project has none. Typed rather than left at the page default, so a
            // changed default cannot quietly move what this case compares.
            val beforeDump = k.dump("04-before-input-change")
            val beforeLines = PageDumpRows.plainLines(beforeDump).toSet()
            k.setField("X spans (mm, comma separated)", "5000,5000")
            k.setField("Y spans (mm, comma separated)", "4000,4000")
            k.hideKeyboard()
            k.tap(k.R_("plan2d_apply_grid"))
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            k.write("06-input-change.txt",
                "field=the plan's grid, X and Y spans\n" +
                    "from=no stored plan for a new project\n" +
                    "to=two 5000 mm bays on X and two 4000 mm bays on Y\n" +
                    "lines_before=" + beforeLines.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + changed.isNotEmpty() + "\n\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "INPUT CHANGE: applying a grid left every visible line of the page unchanged"
            }
        }

        k.step("nothing placed") {
            // The page's own sentence, and no total. A measured zero and "nothing has been placed yet" are different
            // statements, and the total row of zeros this page used to print was the third defect on its row.
            k.dump("01-page")
            k.shot("01-page")
            if (!k.exists(hasTestTag("plan2d_quantities_empty"))) {
                k.failures += "EMPTY PLAN: the quantities block does not say that nothing is placed yet"
            }
            if (k.exists(hasTestTag("plan2d_quantities_total"))) {
                k.failures += "EMPTY PLAN: a total row is printed for a plan with nothing placed"
            }
        }

        k.step("one column placed") {
            // A column's height is the storeys it runs through, so the storey is entered before the column type:
            // without it the table is blocked with a reason and the total this case waits for never appears.
            k.setField("Height mm, floor to floor", "3000")
            k.setField("Structural depth mm", "600")
            k.hideKeyboard()
            k.tap(k.R_("plan2d_add_storey"))
            // The three presses a user makes: a column type from the page's own defaults, its chip, then the drawing.
            // The canvas centre is a grid node of a 3 by 2 grid, which is the tap run 49160030200 proved.
            k.tap(k.R_("plan2d_add_column_type"))
            k.tap(k.L("CT1", substring = true) and hasClickAction())
            k.tap(hasTestTag("plan2d_canvas"))
            k.waitVisible(hasTestTag("plan2d_quantities_total"))
            val placed = k.dump("09-placement")
            k.shot("09-placement")
            if (k.exists(hasTestTag("plan2d_quantities_empty"))) {
                k.failures += "PLACED: the page still says nothing is placed after a column was placed"
            }
            // The row is the element's own numbers under its own mark and type, not a constant in the case.
            if (!placed.contains("C1 CT1")) {
                k.failures += "PLACED: no row for the placed column (C1 CT1) in the page dump"
            }
        }

        k.step("reopened") {
            // The grid and the storey are the project's, not the screen's memory. Leaving the page and opening the same
            // project again is the only way to tell a saved plan from a page that still remembers what was typed at it:
            // the screen is gone, its view model with it, and what is left is the row in the database.
            k.tap(k.RD("back"))
            k.waitVisible(k.R_("plan2d_pick_title"))
            k.tap(k.L(projectName, substring = true))
            k.waitVisible(k.R_("plan2d_quantities_title"))
            val again = k.dump("10-reopened")
            k.shot("10-reopened")
            // Every fact asserted here is a number he typed, read back off the page: the two bay lists in the grid fields,
            // the storey's height on its chip, and the column's row carrying the height of the storey it runs through.
            // A page drawing a constant, or a page whose plan was never written, fails on one of these lines.
            // Built with the page's own formatting calls, so the assertions hold in the language the page draws in: the
            // storey chip comes from its string resource with its arguments, and the column's row from the same
            // Locale.US format the table uses.
            val res = rule.activity.resources
            val storeyChip = res.getString(R.string.plan2d_storey_chip_depth, 1, 3.00, 0.60)
            val columnRow = String.format(Locale.US, res.getString(R.string.plan2d_row_storeys_one), "C1", 3.00)
            val missing = ArrayList<String>()
            if (!again.contains("5000,5000")) missing += "the X spans he typed (5000,5000) are not in the X grid field"
            if (!again.contains("4000,4000")) missing += "the Y spans he typed (4000,4000) are not in the Y grid field"
            if (!again.contains(storeyChip)) missing += "the storey he typed is not on the page as \"$storeyChip\""
            if (!again.contains("C1")) missing += "the column he placed is not in the quantities table"
            if (!again.contains(columnRow)) missing += "the column's row does not carry his storey height as \"$columnRow\""
            val missingText = if (missing.isEmpty()) "none" else missing.joinToString(" | ")
            k.write("10-reopened-check.txt",
                "project=" + projectName + "\n" +
                    "reopened_from=the project picker, after leaving the plan page\n" +
                    "missing=" + missingText + "\n"
            )
            missing.forEach { k.failures += "REOPEN: " + it }
        }

        k.step("rooms") {
            // A room is drawn on his grid, on the storey the plan is showing. The page accepts a tap only near a grid
            // node, so the case computes where the drawing puts node (i, j) from the same helpers the canvas uses: a tap
            // anywhere else places nothing and the step would prove nothing about the page.
            val spans = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0))
            k.tap(k.R_("plan2d_draw_rooms"))
            k.tap(k.R_("plan2d_room_bathroom"))
            k.scrollTo(hasTestTag("plan2d_canvas"))

            fun node(i: Int, j: Int) {
                val box = rule.onAllNodes(hasTestTag("plan2d_canvas"))[0].fetchSemanticsNode().boundsInRoot
                val drawing = PlanDrawing.of(PlanState(grid = spans), emptyMap(), emptyMap())
                val margin = 76f * k.context.resources.displayMetrics.density
                val scale = PlanDrawing.fitScale(drawing, box.width, box.height, margin)
                val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
                val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
                val x = box.width / 2f + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
                val y = box.height / 2f - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
                rule.onRoot().performTouchInput { click(Offset(box.left + x, box.top + y)) }
                rule.waitForIdle()
            }

            // The first bay: A1, B1, B2, A2, then the first corner again closes the room.
            node(0, 0); node(1, 0); node(1, 1); node(0, 1); node(0, 0)
            val rooms = k.dump("11-rooms")
            k.shot("11-rooms")
            // His own spans give the area: one 5000 mm bay by one 4000 mm bay is 20 m2, and a bathroom is a room type
            // rather than a separate idea, so the storey counts it as one.
            // The rows are read in the page's own language: the artifact runs in whichever locale the device is set to, and
            // an English literal would report a missing row on a page that prints it in Arabic.
            val res = rule.activity.resources
            val roomRow = String.format(res.getString(R.string.plan2d_room_area), 1, res.getString(R.string.plan2d_room_bathroom), 20.0)
            val storey1Areas = String.format(Locale.US, res.getString(R.string.plan2d_storey_areas), 1, 20.0, 1)
            val wrong = ArrayList<String>()
            // The row carries the area, so this one assertion covers both the type and the 20 m2 his spans give it. A
            // second check on the English literal "20.00 m2" was wrong on a page drawing in Arabic: the number and the
            // unit are the page's to format, and it formats them in its own language (run 49709113090 failed on it).
            if (!rooms.contains(roomRow)) wrong += "the room drawn on the plan is not listed as \"$roomRow\""
            if (!rooms.contains(storey1Areas))
                wrong += "the storey's area and its bathroom count are not carried into the quantities (\"$storey1Areas\")"
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write("11-rooms-check.txt",
                "drawn=one bathroom over the first bay, corners A1 B1 B2 A2, closed on A1\n" +
                    "expected_area_m2=20.00\nmissing=" + wrongText + "\n"
            )
            wrong.forEach { k.failures += "ROOMS: " + it }
        }

        k.step("second storey") {
            // Storeys are defined once and the plan is drawn for one of them: a room belongs to the storey it was drawn
            // on, so the second storey shows none, and storey 1's area is still carried under its own name.
            k.setField("Height mm, floor to floor", "3300")
            k.setField("Structural depth mm", "600")
            k.hideKeyboard()
            k.tap(k.R_("plan2d_add_storey"))
            val res = rule.activity.resources
            val storey2Chip = res.getString(R.string.plan2d_storey_chip_depth, 2, 3.30, 0.60)
            val storey1Chip = res.getString(R.string.plan2d_storey_chip_depth, 1, 3.00, 0.60)
            val storey1Areas = String.format(Locale.US, res.getString(R.string.plan2d_storey_areas), 1, 20.0, 1)
            val roomRow = String.format(res.getString(R.string.plan2d_room_area), 1, res.getString(R.string.plan2d_room_bathroom), 20.0)
            k.tap(k.L(storey2Chip))
            val perStorey = k.dump("12-second-storey")
            k.shot("12-second-storey")
            val wrong = ArrayList<String>()
            if (perStorey.contains(roomRow)) wrong += "the room drawn on storey 1 is listed while storey 2 is shown"
            if (!perStorey.contains(storey1Areas))
                wrong += "storey 1's area and bathrooms are not carried per storey (\"$storey1Areas\")"
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write("12-second-storey-check.txt",
                "second_storey=3300 mm floor to floor, 600 mm structural depth\n" +
                    "shown=storey 2\nmissing=" + wrongText + "\n"
            )
            wrong.forEach { k.failures += "STOREY: " + it }
            // Back to the storey the room is on, so the sheet this page exports is the plan he is looking at.
            k.tap(k.L(storey1Chip))
        }

        k.step("cost") {
            // Nothing is priced until he types a rate. The page says so and prints no total, which is a different
            // statement from a total of zeros over a plan nobody has priced.
            val res = rule.activity.resources
            val unpricedTotal = res.getString(R.string.plan2d_cost_total_unpriced)
            val before = k.dump("13-cost-unpriced")
            k.shot("13-cost-unpriced")
            val wrong = ArrayList<String>()
            if (!before.contains(unpricedTotal)) {
                wrong += "with no rate entered the page does not say the plan is not priced (\"$unpricedTotal\")"
            }

            k.setField("Concrete rate per m3", "2000")
            k.setField("Steel rate per ton", "30000")
            k.setField("Formwork rate per m2", "300")
            k.hideKeyboard()
            k.waitVisible(hasTestTag("plan2d_cost_total"))
            val after = k.dump("13-cost")
            k.shot("13-cost")
            if (after.contains(unpricedTotal)) {
                wrong += "the page still says the plan is not priced after all three rates were entered"
            }
            // The total is held to the page's own row: one column is placed, so exactly two amounts are printed, the
            // element's cost and the plan's total, and they have to be the same number. A total that does not add up
            // from the rows it is printed under is the defect this check exists for.
            val currency = com.civileg.app.pricing.PriceManager.getCurrency(k.context).name
            val amounts = Regex("([0-9][0-9,]*\\.[0-9][0-9]) " + Regex.escape(currency))
                .findAll(after).map { it.groupValues[1] }.toList()
            if (amounts.size != 2) {
                wrong += "the page prints " + amounts.size + " priced amounts for one placed element and a total: " + amounts
            } else if (amounts[0] != amounts[1]) {
                wrong += "the total (" + amounts[1] + ") is not the element's own cost (" + amounts[0] + ")"
            }
            k.write("13-cost-check.txt",
                "rates=concrete 2000 per m3, steel 30000 per ton, formwork 300 per m2\n" +
                    "currency=" + currency + "\n" +
                    "amounts=" + amounts.joinToString(", ") + "\n" +
                    "missing=" + (if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")) + "\n"
            )
            wrong.forEach { k.failures += "COST: " + it }
        }

        k.step("dxf") {
            val button = k.R_("export_autocad_dxf")
            if (dxfButtonMissing(k, "03-drawing", button)) return@step
            val attempt = runCatching { exportDxf(k, "03-drawing", button) }
            val dxf = attempt.getOrNull()
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s. " +
                    dxfNotIssuedReason(k, "03-drawing", attempt.exceptionOrNull())
            } else {
                val st = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + st.entities +
                        "\ntypes=" + st.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + st.layers.joinToString("|") +
                        // The sheet's own extent and the scale it fitted at, from the exporter, on every
                        // path that writes this file: a question about why a sheet landed on one scale rather
                        // than another is answered here rather than by a bound derived from the ladder.
                        "\nextent=" + com.civileg.app.utils.SheetFit.extentText() +
                        "\ndenominator=" + com.civileg.app.utils.SheetFit.denominatorText() +
                        "\nparse_error=" + (st.parseError ?: "none") + "\n"
                )
                if (st.parseError != null || st.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (st.parseError ?: "0 entities") + ")"
                }
                // The room drawn on the plan is on the sheet: the drawing he exports is the plan he is looking at, not
                // a grid with nothing on it.
                if (!st.layers.contains("ROOMS")) {
                    k.failures += "DXF: the exported sheet carries no ROOMS layer, so the room drawn on the plan is not on it"
                }
                // The file has to land where he can find it, not only in the app's cache: the system's Downloads
                // collection is what his Files app and any download list show him.
                val published = awaitPublished("Plan_2D.dxf", 20_000)
                if (published == null) {
                    k.failures += "DXF: the exported file never appeared in the system Downloads collection, so he cannot find it"
                } else {
                    File(k.out, "03-drawing-published.txt").writeText("downloads=" + published + "\n")
                }
            }
        }

        k.step("a stranded room is named") {
            // The bathroom drawn above sits on the first bay, so every grid keeps its corners: index 0 and index 1 exist
            // as soon as there is one span. A room has to sit on a line the new grid will not have for the change to
            // strand it, so this step draws a second room over the second bay first, then retypes the grid one bay
            // shorter. Run 49846443307 asserted against the first room and the page was right to keep it: the room was
            // never stranded, and the case was wrong, not the page.
            val spans2 = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0))
            fun node(i: Int, j: Int) {
                val box = rule.onAllNodes(hasTestTag("plan2d_canvas"))[0].fetchSemanticsNode().boundsInRoot
                val drawing = PlanDrawing.of(PlanState(grid = spans2), emptyMap(), emptyMap())
                val margin = 76f * k.context.resources.displayMetrics.density
                val scale = PlanDrawing.fitScale(drawing, box.width, box.height, margin)
                val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
                val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
                val x = box.width / 2f + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
                val y = box.height / 2f - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
                rule.onRoot().performTouchInput { click(Offset(box.left + x, box.top + y)) }
                rule.waitForIdle()
            }
            // Room mode is a toggle, and the rooms step above left it on. Tapping it blindly turns it off, and then every
            // corner tap lands on the drawing as a placement instead of as a corner: run 49850345216 drew no second room
            // at all. The hint only exists while room mode is on, so the page itself says whether the toggle is needed.
            k.tap(k.R_("plan2d_room_bedroom"))
            val noCorners = rule.activity.resources.getString(R.string.plan2d_room_hint, 0)
            if (!k.exists(k.L(noCorners))) k.tap(k.R_("plan2d_draw_rooms"))
            k.scrollTo(hasTestTag("plan2d_canvas"))
            node(1, 0); node(2, 0); node(2, 1); node(1, 1); node(1, 0)

            // Now the grid loses its third line on X: the bedroom's corners on line 2 have nowhere to sit.
            k.setField("X spans (mm, comma separated)", "5000")
            k.hideKeyboard()
            k.tap(k.R_("plan2d_apply_grid"))
            rule.waitForIdle()
            val dump = k.dump("12-stranded-room")
            k.shot("12-stranded-room")
            val res = rule.activity.resources
            val bedroom = res.getString(R.string.plan2d_room_bedroom)
            val bathroom = res.getString(R.string.plan2d_room_bathroom)
            val strandedRow = res.getString(R.string.plan2d_room_stranded, 2, bedroom)
            val zeroArea = String.format(res.getString(R.string.plan2d_room_area), 2, bedroom, 0.0)
            val keptRow = String.format(res.getString(R.string.plan2d_room_area), 1, bathroom, 20.0)
            val wrong = ArrayList<String>()
            if (!dump.contains(strandedRow)) wrong.add("the stranded room is not named as \"" + strandedRow + "\"")
            if (dump.contains(zeroArea)) wrong.add("the stranded room is printed with a measured zero area (\"" + zeroArea + "\")")
            if (!dump.contains(keptRow)) wrong.add("the room still on the grid lost its area (\"" + keptRow + "\")")
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write(
                "14-stranded-room.txt",
                "change=the grid retyped one bay shorter, so the bedroom corner on line 2 no longer exists\n" +
                    "expected_named_row=" + strandedRow + "\n" +
                    "kept_row=" + keptRow + "\n" +
                    "missing=" + wrongText + "\n"
            )
            wrong.forEach { k.failures += "STRANDED ROOM: " + it }
        }

        k.step("no report control") {
            // The contract line for this page omits 02-report.pdf, and the excuse is the page's to prove. First the
            // form the tree already uses for an absence (BeamValidationUiTest.kt:103): the shared report label is not
            // on this page. Both languages, because the artifact runs in whichever one the device is set to, and an
            // Arabic control would be invisible to an English-only matcher.
            for (locale in listOf(Locale.ENGLISH, Locale("ar"))) {
                rule.onNodeWithText(k.textIn(locale, "pdf_report")).assertDoesNotExist()
            }
            // Then the app's whole PDF vocabulary, so a page-local export control is caught as well as the shared one.
            val labels = PageLabels.pdfRes.values.flatten().toSet()
            val literals = PageLabels.pdfLiteral.values.flatten().toSet()
            val tags = PageLabels.pdfTag.values.toSet()
            val found = ArrayList<String>()
            for (name in labels) {
                if (runCatching { k.exists(k.R_(name)) }.getOrDefault(false)) found += "label " + name
            }
            for (literal in literals) {
                if (k.exists(k.L(literal))) found += "literal " + literal
            }
            for (tag in tags) {
                if (k.exists(hasTestTag(tag))) found += "tag " + tag
            }
            if (k.exists(k.RD("drawing_export_pdf_desc"))) found += "content description drawing_export_pdf_desc"
            if (found.isNotEmpty()) {
                k.failures += "REPORT: this page carries a report control (" + found.joinToString(", ") +
                    "), so it owes 02-report.pdf and its contract line must not omit it"
                return@step
            }
            // Written only after the absence held. The runner and the workflow both require this line before a page may
            // be excused a PDF, so a page that grows a control cannot be excused by editing the contract file.
            k.write("02-report-absent.txt",
                "report_control=absent\n" +
                    "searched=" + labels.size + " report labels, " + literals.size + " literals, " + tags.size +
                    " tags, plus drawing_export_pdf_desc, in English and Arabic\n"
            )
        }
    }

    /**
     * The facade section. It is cut through the plan, so the case builds the plan first: a project, a grid, a storey,
     * and a column on two nodes of the first line, which gives the section a bay to cut through.
     *
     * What is asserted is the page's own claim, not a constant in the case: a tap on the drawing opens a member card
     * carrying that member's safety heading and its cost, and changing the foundation depth in the advanced settings
     * moves the level the page prints. The card and the level are read back off the page's own string resources, so the
     * assertions hold in whichever language the device draws in.
     *
     * The page owes no 02-report.pdf and no 03-drawing.dxf: it has no report control and no export of its own, and its
     * contract line says so. The absence of the report control is proved below rather than taken on trust.
     */
    private fun plan2dSection(k: SampleKit) {
        k.tap(k.R_("toolbox_title"))
        k.tap(k.R_("plan2d_sub"))
        val projectName = "sec-" + k.sha.take(7)
        k.setField("Project name", projectName)
        k.tap(k.R_("plan2d_pick_create"))
        k.waitVisible(k.R_("plan2d_x_spans"))
        // The section page's own standing notice, drawn at the top of its content with no condition in front of it
        // (Plan2DSectionScreen.kt:117): what each size, bar and verdict on the page is. The reason a particular
        // section could not be produced is a branch of this page and needs a fixture that reaches it.
        requireStrings(k, "plan2d_section",
            onPage = listOf(rule.activity.getString(R.string.plan2d_section_disclaimer)))
        k.hideKeyboard()
        k.setField("X spans (mm, comma separated)", "5000,5000")
        k.setField("Y spans (mm, comma separated)", "4000,4000")
        k.hideKeyboard()
        k.tap(k.R_("plan2d_apply_grid"))
        k.setField("Height mm, floor to floor", "3000")
        k.setField("Structural depth mm", "600")
        k.hideKeyboard()
        k.tap(k.R_("plan2d_add_storey"))
        k.tap(k.R_("plan2d_add_column_type"))
        // A footing type as well as a column type: the section draws the footings the plan places, and with none
        // placed there is nothing under the columns at the foundation level to look at.
        k.tap(k.R_("plan2d_add_footing_type"))
        k.tap(k.L("CT1", substring = true) and hasClickAction())

        // Two columns on the first grid line, tapped where the plan's own drawing puts those nodes: the same helpers
        // the plan canvas uses, so a tap lands on a node rather than near one.
        val spans = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0))
        fun planNode(i: Int, j: Int) {
            val box = rule.onAllNodes(hasTestTag("plan2d_canvas"))[0].fetchSemanticsNode().boundsInRoot
            val drawing = PlanDrawing.of(PlanState(grid = spans), emptyMap(), emptyMap())
            val margin = 76f * k.context.resources.displayMetrics.density
            val scale = PlanDrawing.fitScale(drawing, box.width, box.height, margin)
            val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
            val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
            val x = box.width / 2f + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
            val y = box.height / 2f - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
            rule.onRoot().performTouchInput { click(Offset(box.left + x, box.top + y)) }
            rule.waitForIdle()
        }
        k.scrollTo(hasTestTag("plan2d_canvas"))
        planNode(0, 0)
        planNode(1, 0)
        // One footing under each of those two columns, so the section has a designed footing to draw at the
        // foundation level rather than an empty space where one belongs.
        k.tap(k.L("FT1", substring = true) and hasClickAction())
        planNode(0, 0)
        planNode(1, 0)
        k.waitVisible(hasTestTag("plan2d_quantities_total"))

        // The three rates the plan prices with, typed here rather than assumed: a card that shows a cost only because
        // the case left a rate behind would be showing a number nobody entered, and the page is meant to price from
        // his rates and nothing else.
        k.setField("Concrete rate per m3", "2000")
        k.setField("Steel rate per ton", "30000")
        k.setField("Formwork rate per m2", "300")
        k.hideKeyboard()

        k.step("section opened") {
            k.tap(k.R_("plan2d_section_open"))
            k.waitVisible(hasTestTag("plan2d_section_canvas"))
            k.dump("01-page")
            k.shot("01-page")
        }

        k.step("a member answers a tap") {
            // The drawing is a canvas, so the case finds a member the way a reader does: it taps the drawing until a
            // card opens, and records every point it tried. A page whose taps land nowhere fails here with the list.
            val box = rule.onAllNodes(hasTestTag("plan2d_section_canvas"))[0].fetchSemanticsNode().boundsInRoot
            val tried = ArrayList<String>()
            var opened = false
            outer@ for (fx in listOf(0.5f, 0.35f, 0.65f, 0.2f, 0.8f)) {
                for (fy in listOf(0.55f, 0.7f, 0.85f, 0.4f, 0.25f)) {
                    rule.onRoot().performTouchInput {
                        click(Offset(box.left + box.width * fx, box.top + box.height * fy))
                    }
                    rule.waitForIdle()
                    tried.add(String.format(Locale.US, "%.2f/%.2f", fx, fy))
                    if (k.exists(hasTestTag("plan2d_section_card"))) {
                        opened = true
                        break@outer
                    }
                }
            }
            val res = rule.activity.resources
            val safety = res.getString(R.string.plan2d_section_safety)
            val cost = res.getString(R.string.plan2d_cost_title)
            val cardDump = k.dump("02-card")
            k.shot("02-card")
            val missing = ArrayList<String>()
            if (!opened) missing.add("no tap on the drawing opened a member card; points tried: " + tried.joinToString(", "))
            if (!cardDump.contains(safety)) missing.add("the card does not carry its safety heading: " + safety)
            if (!cardDump.contains(cost)) missing.add("the card does not carry its cost line: " + cost)
            val missingText = if (missing.isEmpty()) "none" else missing.joinToString(" | ")
            k.write(
                "02-card.txt",
                "tapped=" + tried.joinToString(", ") + "\n" +
                    "card_opened=" + opened + "\n" +
                    "expected_safety_heading=" + safety + "\n" +
                    "expected_cost_heading=" + cost + "\n" +
                    "missing=" + missingText + "\n"
            )
            missing.forEach { k.failures += "CARD: " + it }
            // A second frame with the card scrolled into view: the page's own point is the design, the verdict and the
            // cost together, and a frame that cuts the card off at the bottom shows none of them.
            if (opened) {
                // Scrolled to the cost heading, not to the card: the card is taller than the screen, and its top rows
                // alone show the size without the verdict and the cost the page exists to put in front of him.
                k.scrollTo(hasText(cost))
                k.shot("03-card-detail")
                k.dump("03-card-detail")
            }
        }

        k.step("the footing at the foundation level") {
            // The page's footing is the plan's footing: designed, drawn at the foundation level, and answering a tap
            // with its own card. A section with no footing under a column says so instead, which is why the note's
            // absence is part of this record: both columns on this line carry one.
            val res = rule.activity.resources
            val footingLabel = res.getString(R.string.plan2d_section_kind_footing)
            // The note's own opening words, with the placeholder taken out: the page joins the marks of every
            // column it has no footing for, so matching a whole sentence would miss the case where both are missing.
            val noFooting = res.getString(R.string.plan2d_section_no_footing, "X").substringBefore("X").trim()
            val notDesigned = res.getString(R.string.plan2d_section_not_designed)
            val page = k.dump("03-footing-page")
            val box = rule.onAllNodes(hasTestTag("plan2d_section_canvas"))[0].fetchSemanticsNode().boundsInRoot
            val tried = ArrayList<String>()
            var opened = false
            var card = ""
            outer@ for (fy in listOf(0.95f, 0.92f, 0.89f, 0.86f, 0.83f)) {
                for (fx in listOf(0.18f, 0.22f, 0.15f, 0.25f, 0.3f, 0.12f)) {
                    rule.onRoot().performTouchInput {
                        click(Offset(box.left + box.width * fx, box.top + box.height * fy))
                    }
                    rule.waitForIdle()
                    tried.add(String.format(Locale.US, "%.2f/%.2f", fx, fy))
                    if (k.exists(hasTestTag("plan2d_section_card"))) {
                        card = k.dump("03-footing-card")
                        if (card.contains(footingLabel)) {
                            opened = true
                            break@outer
                        }
                    }
                }
            }
            if (opened) k.shot("03-footing-card")
            val wrong = ArrayList<String>()
            if (page.contains(noFooting)) wrong.add("the page names a column with no footing, so a footing was not placed under every column on the line")
            // The line the building stands on used to be drawn with no label and no row in المناسيب.
            if (!page.contains("\u00b10.00")) wrong.add("the ground line carries no level label")
            if (!opened) wrong.add("no tap on the drawing opened the footing's card; points tried: " + tried.joinToString(", "))
            if (opened && card.contains(notDesigned)) wrong.add("the footing's card reads not designed, so the plan's footing type was never designed")
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write(
                "03-footing-check.txt",
                "footings=one under each of the two columns on the line\n" +
                    "page_names_missing_footing=" + page.contains(noFooting) + "\n" +
                    "tapped=" + tried.joinToString(", ") + "\n" +
                    "footing_card_opened=" + opened + "\n" +
                    "card_carries_footing_label=" + card.contains(footingLabel) + "\n" +
                    "missing=" + wrongText + "\n"
            )
            wrong.forEach { k.failures += "FOOTING: " + it }
        }

        k.step("input change") {
            // The foundation depth is the page's own advanced setting, and the level it prints is drawn from it. A page
            // that ignores its settings, or a drawing that is not rebuilt when one changes, fails on this comparison.
            val before = k.dump("04-before-input-change")
            k.tap(k.R_("plan2d_section_settings_title"))
            val foundationLabel = rule.activity.resources.getString(R.string.plan2d_section_setting_foundation)
            k.setField(foundationLabel, "1.20")
            k.hideKeyboard()
            val after = k.dump("05-after-input-change")
            val fromLevel = String.format(Locale.US, "-%.2f m", 1.50)
            val toLevel = String.format(Locale.US, "-%.2f m", 1.20)
            val wrong = ArrayList<String>()
            if (!before.contains(fromLevel)) wrong.add("the standard foundation level (" + fromLevel + ") is not on the page before the change")
            if (!after.contains(toLevel)) wrong.add("the foundation level he set (" + toLevel + ") is not on the page after the change")
            if (after == before) wrong.add("the page is unchanged after the foundation depth was changed")
            val wrongText = if (wrong.isEmpty()) "none" else wrong.joinToString(" | ")
            k.write(
                "06-input-change.txt",
                "field=the foundation depth below ground, in advanced settings\n" +
                    "from=1.50 m (the standard)\n" +
                    "to=1.20 m\n" +
                    "level_before=" + fromLevel + "\n" +
                    "level_after=" + toLevel + "\n" +
                    "missing=" + wrongText + "\n"
            )
            wrong.forEach { k.failures += "INPUT CHANGE: " + it }
        }

        k.step("no report control") {
            // The contract line omits 02-report.pdf, and the excuse is the page's to prove: first the shared report
            // label in both languages, then the app's whole PDF vocabulary, so a page-local control is caught too.
            for (locale in listOf(Locale.ENGLISH, Locale("ar"))) {
                rule.onNodeWithText(k.textIn(locale, "pdf_report")).assertDoesNotExist()
            }
            val labels = PageLabels.pdfRes.values.flatten().toSet()
            val literals = PageLabels.pdfLiteral.values.flatten().toSet()
            val tags = PageLabels.pdfTag.values.toSet()
            val found = ArrayList<String>()
            for (name in labels) {
                if (runCatching { k.exists(k.R_(name)) }.getOrDefault(false)) found += "label " + name
            }
            for (literal in literals) {
                if (k.exists(k.L(literal))) found += "literal " + literal
            }
            for (tag in tags) {
                if (k.exists(hasTestTag(tag))) found += "tag " + tag
            }
            if (k.exists(k.RD("drawing_export_pdf_desc"))) found += "content description drawing_export_pdf_desc"
            if (found.isNotEmpty()) {
                k.failures += "REPORT: this page carries a report control (" + found.joinToString(", ") +
                    "), so it owes 02-report.pdf and its contract line must not omit it"
                return@step
            }
            k.write(
                "02-report-absent.txt",
                "report_control=absent\n" +
                    "searched=" + labels.size + " report labels, " + literals.size + " literals, " + tags.size +
                    " tags, plus drawing_export_pdf_desc, in English and Arabic\n"
            )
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

    /** The joint count from the page's own summary chip, so a tap that created a joint can be caught at the step. */
    private fun jointCount(): Int {
        val s = modelSummary()
        val ar = Regex("(\\d+)\\s*عقدة").find(s)?.groupValues?.getOrNull(1)
        val en = Regex("(\\d+)\\s*joints?").find(s)?.groupValues?.getOrNull(1)
        return (ar ?: en)?.toIntOrNull() ?: -1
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
     * failure exactly as before.
     *
     * Which pages carry no export control is not a list kept here. A page that composes no sheet still exports
     * one from a button - waffle_slab, hordi_slab, post_tensioned and steel are all of that kind, and [sheetSurfaceNone]
     * says so for each with its reason - and a page that owes no drawing at all is in [pagesOwingNoDxf]. An earlier
     * version of this comment named the four as carrying no control, which was wrong for every one of them and sent a
     * reader looking for a page defect in a page that has a button: the tables are the answer, and a list beside them
     * is a second answer that can go stale without anything failing.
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

    /**
     * Why a page issued no DXF, written where the artifact keeps it and returned as the failure sentence.
     *
     * A page may refuse the export on purpose: the app's rule is that a PDF is a review document and is issued for the
     * record, while a DXF is a fabrication file and is not issued unless the record is SAFE. That refusal is a real
     * state, not an empty file, so the artifact records it as one - and it is the reason this run can name. Until now
     * the bundle said "no .dxf file appeared", which is the symptom: the beam's export row stayed open for days on a
     * sentence the page was printing on its own screen.
     *
     * The sentence is read from the page dump, where the page's own words are, in either language: both carry the
     * letters DXF. A throw out of the tap or the wait is recorded the same way, because a coroutine that dies leaves
     * nothing on the screen to read.
     */
    private fun dxfNotIssuedReason(k: SampleKit, name: String, thrown: Throwable? = null): String {
        // Read the page again: the dump in hand was taken before the tap, and a refusal is printed after it. Only on
        // this path, so a page that exports normally pays nothing for it.
        val page = if (thrown == null) runCatching { k.dump(name + "-refusal") }.getOrElse { k.lastDump } else k.lastDump
        val said = page.lineSequence().map { it.trim() }
            .filter { it.length > 8 && it.contains("DXF") }
            .maxByOrNull { it.length }
        val reason = when {
            thrown != null -> "the export threw " + (thrown.message ?: thrown.javaClass.simpleName)
            said != null -> "the page refused it in its own words: " + said
            // The window is printed by the call site, once, before this reason: the export-window guard reads one
            // sentence per call site, so the shared helper does not repeat it.
            else -> "the page printed no sentence about why"
        }
        k.write(name + ".txt", "file=none\nreason=" + reason + "\n")
        return reason
    }

    /** The page's exported DXF: taps its export button and records what the drawing contains. */
    private fun dxfStep(k: SampleKit, button: SemanticsMatcher) {
        if (dxfButtonMissing(k, "03-drawing", button)) return
        val attempt = runCatching { exportDxf(k, "03-drawing", button) }
        val dxf = attempt.getOrNull()
        if (dxf == null) {
            k.failures += "DXF: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s. " +
                    dxfNotIssuedReason(k, "03-drawing", attempt.exceptionOrNull())
        } else {
            // The DXF owes the overlap gate a box for every text in it. The recorder writes a box only where the sheet
            // composable drew, and this export does not draw it: a page whose case never opens the sheet writes
            // 03-drawing-boxes.txt with a header and no boxes, the checker refuses to measure it (exit 2, "a sheet
            // nobody read is not a clean sheet"), and the page goes red for a reason that gets filed as a page defect.
            // Nine pages were in that state, and the artifact said so in a header nobody read.
            //
            // The recorder's own accounting cannot catch it: offered == 0 is not a failure there, on the sound grounds
            // that "a drawing made only of lines carries no text, and that is honest at zero" - a sentence that is also
            // true when the sheet was never drawn. This is the place that can tell the two apart, because only here is
            // there a DXF to have drawn text in.
            // Which of the two this page is, is the declaration's question, not a count's: a page that declares no
            // sheet surface composes no DxfSheetView, so its paint loop can never write a box and everWritten == 0 is
            // its normal state rather than a defect. That inference - zero therefore nothing was drawn - is what the
            // old line made, and it charged twelve declared-none pages every night for a month while the DXF beside
            // them held their text. The measurement a declared-none page owes comes from the export's own recorder
            // call in DxfExporter.addText; the boxes header records whether it fired (written=N), was shut
            // (sinkless=N) or was skipped because the sheet had already drawn (missed=N), so this step reports the
            // declaration and does not fail on it.
            val noneWhy = sheetSurfaceNone[page]
            if (SheetTextRecorder.everWritten == 0 && noneWhy == null) {
                k.failures += "SHEET TEXT: " + page + " composes a sheet surface and its export recorded no box for " +
                    "any text in it - 03-drawing-boxes.txt carries a header and no boxes, and the overlap gate has " +
                    "nothing to measure. The header names which half of the recorder was shut."
            } else if (noneWhy != null) {
                k.write("03-drawing-sheet-surface.txt",
                    "page=" + page + "\ndeclared=none\nwhy=" + noneWhy +
                        "\nrecorder_everWritten=" + SheetTextRecorder.everWritten +
                        "\nrecorder_offered=" + SheetTextRecorder.offered +
                        "\nrecorder_sinkless=" + SheetTextRecorder.sinkless +
                        "\nmeasured_by=the boxes header beside this DXF, written by DxfExporter.addText\n"
                )
            }
            val s = DxfSummary.parse(dxf)
            k.write("03-drawing.txt",
                "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + s.entities +
                    "\ntypes=" + s.types.entries.joinToString("|") { it.key + "=" + it.value } +
                    "\nlayers=" + s.layers.joinToString("|") +
                    // The sheet's own extent and the scale it fitted at, from the exporter: a question about why a
                    // sheet landed on one scale rather than another is answered here rather than by a bound derived
                    // from the ladder. "none" means no sheet fitted on this run, which is itself worth reading.
                    "\nextent=" + com.civileg.app.utils.SheetFit.extentText() +
                    "\ndenominator=" + com.civileg.app.utils.SheetFit.denominatorText() +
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
        /**
         * The string resource this page prints as its own title, when it is not the card label the case taps.
         *
         * The arrival check asks whether the page's heading is on screen, and it asked with the card's label: for
         * column that was "Biaxial Column Design" against a page titled "Column Design", so the heading was never
         * found, the case reported "did not open" for a page that was on screen, and the marker-wrong escape hatch
         * below could not fire because it tests the same wrong string.
         */
        val heading: String = open,
        val design: String? = null,
        val designText: String? = null,
    /**
     * A node that exists only once the page holds a design result, by test tag.
     *
     * The design step asserted only that the page's text changed, and a refusal prints text of its own, so a page
     * that refused every run recorded a design. waffle_slab refused on three runs because its support case was never
     * selected, and each run blamed the drawing that then could not exist. A tag named here is read back after the
     * design tap, so a refusal is reported on the page that refused instead of passing as a design.
     */
    val resultTag: String? = null,
        val tagged: List<Pair<String, String>> = emptyList(),
        val labels: List<Pair<String, String>> = emptyList(),
        val labelsSub: List<Pair<String, String>> = emptyList(),
        val rows: List<Triple<String, Int, String>> = emptyList(),
        val pickLabel: String? = null,
        val pickOption: String? = null,
        /**
         * Controls that have to be chosen before the design tap, named by their visible text.
         *
         * A radio group is not a field and carries no tag, so a case that only types the numbers reaches the
         * design tap and gets nothing back: the waffle page refuses with "Not designed: Select the support case
         * explicitly", and then its drawing, its DXF and its schedule cannot exist at all. Tapped through the
         * nearest clickable ancestor, because the label text itself is not the clickable node.
         */
        val preDesignTexts: List<String> = emptyList(),
    /**
     * The controls chosen before the design tap, each by its own test tag, each read back afterwards.
     *
     * [preDesignTexts] taps a label's clickable sibling and asserts nothing about what that did, which is how
     * waffle_slab was asked for a support case, refused on every run, and had the refusal recorded as a design. A page
     * that tags its control is selected by the tag and the selection is read back, so a case that fails to select says
     * so instead of reporting on the page's default.
     *
     * A list, not one tag: the beam page answers two chips before it will design, and a second field for the second
     * control is how the next case picks the wrong one. This replaced the single preDesignTag in the same commit that
     * migrated its only user.
     *
     * Tags rather than labels, for a reason that cost a red run: a one-word label is not unique across the app's
     * strings, and the kit's English-to-Arabic map resolved "first" to the frame page's "start with the first member",
     * so a case naming the exposure chip by its text walked the whole beam page looking for a node that cannot be on
     * it. Anything shorter than about three words should be a tag rather than a label, and that is a rule for whoever
     * writes the next spec.
     */
    val preDesignTags: List<String> = emptyList(),
        val changeTag: String? = null,
        val changeLabel: String? = null,
        val changeSub: Boolean = false,
        val changeFrom: String = "",
        val changeTo: String = "",
        /**
         * The rows that must move when the input changes, named by string resource.
         *
         * The pair's verdict is these rows and not "some line changed": a page that re-echoed the field it was given
         * would satisfy that, and did, on every page, for as long as the step existed. Each named row is read from the
         * before and after dumps the way the dump is meant to be read - the line under a label is the value that label
         * carries - and recorded as moved, unchanged or absent with both values. Anything but moved is a failure that
         * names the row.
         *
         * Resolved from the activity when the case runs, not when the spec is built, for the same reason
         * [requiredPageRes] is: the activity's resources are what the page is drawing in.
         */
        val changeMustMove: List<Int> = emptyList(),
        /**
         * Rows that must move, named by the text the page prints rather than by a string resource.
         *
         * A page whose result rows are labelled by its engine - the shear wall's "Wall shear qu <= qumax (Eq 6-65)"
         * is one - has no resource to point at, and inventing a resource for the label would put a second copy of the
         * engine's wording in the app to satisfy a test. These are matched the same way [changeMustMove] is: the value
         * under the label in each dump, and anything but moved fails and names the row.
         */
        val changeMustMoveText: List<String> = emptyList(),
        /**
         * Rows named by a key the page promises, read from the tree rather than from the dump's sentences.
         *
         * The other two lists name a row by the words it prints, and the shared row component translates those words
         * before drawing them: a label handed over in English does not exist on an Arabic page. That is how the shear
         * wall's four declared rows read "absent" both before and after a change that moved them - a false absence,
         * which is worse than a false presence, because it sends a lane looking for a defect that is not there. A tag
         * on the row's value (DesignResultRow's `testTag`) is a fact the page states; a sentence is a fact about today.
         */
        val changeMustMoveTags: List<String> = emptyList(),
        /**
         * Rows the page must GAIN when the input changes, named by string resource.
         *
         * A check that only runs above a threshold has no row before and one after - the pile cap's punching and beam
         * shear are exactly that, printed only above 3D spacing. The moved / unchanged / absent vocabulary reads that
         * as "absent" and fails, which reddens a page for doing the right thing; naming the row here makes "absent
         * before, present after" the pass and every other state a failure that says which one it was.
         */
        val changeMustAppear: List<Int> = emptyList(),
        /**
         * Why this page names no row that must move, or null when it names one.
         *
         * A page with neither a named row nor a reason would pass the pair on any line changing at all, which is the
         * formality this field exists to end. The declaration is a sentence rather than a flag so that a page which
         * says "no row yet" is a name in a list that should only shrink.
         */
        val changeRowsNoneWhy: String? = null,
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
         * Controls to tap whose label is a string resource rather than a literal.
         *
         * The same tap and the same read-back as [taps], but the label is read from the app's own resource at run time.
         * A case that names a selector's label as a literal is asserting English, and it breaks silently when the label
         * is reworded or translated; a case that has to guess which of two similar labels to tap leaves the page on
         * whichever one the substring matched. These run before [taps], because choosing a code can reset the inputs a
         * later tap depends on.
         */
        val tapsRes: List<Int> = emptyList(),
    /**
     * Switches set before the design tap, each by the string resource of its own label and the state it must end in.
     *
     * A switch is not a selection: `Modifier.toggleable` puts [ToggleableState] on the node, not
     * `SemanticsProperties.Selected`, so [tapsRes]' `isSelected()` read-back is false on one by construction. That is
     * not a defect in the page - it is the wrong instrument for a toggle - and it is why this field exists rather than
     * the page being changed to make a switch look like a chip.
     *
     * [SampleKit.setChecked] does the work: it resolves the toggleable node that belongs to the label, reads the state
     * and clicks only when it differs, so a switch already in the wanted state is not toggled off and back. It throws
     * when no toggleable node can be found, which is the behaviour a case needs: a run that carries on with the switch
     * unflipped designs a member whose governing chapter was never declared and photographs a green page that proves
     * nothing. The throw stops the case inside its own "page <id>" step, so the run reports the page as never measured
     * instead of as a page defect.
     *
     * After it returns, the state is read back here and a switch that did not take is a failure that names the label,
     * the state it should be in and the state it is in - the tap is not the evidence.
     */
        val preDesignSwitches: List<Pair<Int, Boolean>> = emptyList(),
        /** Dropdowns to set before the design tap. See [Select]. */
        val selects: List<Select> = emptyList(),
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
        /**
         * How many places the page prints each required string in, once being the rule.
         *
         * Declared rather than tolerated: a page that prints a sentence twice says so here and says why, so the
         * number is a fact about the page and a third sighting still fails.
         */
        val requiredPlaces: Int = 1,
        /** Strings the page's exported report must print. The report is English-only, so these are its own list. */
        val requiredReportStrings: List<String> = emptyList(),
        /**
         * Why this page's sheet prints no count-diameter callout, or null when it prints one.
         *
         * The clause-shape checker counts callouts in the exported report. A sheet that prints none is not
         * automatically wrong - a section, an elevation or a plate shows its bars graphically, and the strap
         * schedule writes the diameter and the count in separate cells - but the reason has to be declared here,
         * in the page's own case, and the workflow fails a page whose count is zero and whose reason is missing.
         * A default here would be the silent pass this guard exists to prevent, and a second list in tools/ci
         * would be a second place to forget a page.
         */
        val calloutsNoneWhy: String? = null,
        /**
         * Why this page's sheet prints no bar schedule, or null when it prints one.
         *
         * The bar-schedule guard reads every row's printed weight against count x cut length x unit weight, sums the
         * rows to the printed total, and requires every mark to be named somewhere on the sheet outside its own
         * table. A page that schedules no bars is not automatically wrong - a wind load, a steel check and a
         * concrete mix design no reinforcement at all - but the reason has to be declared here, in the page's own
         * case, and the workflow fails a page whose schedule the guard could not read and whose reason is missing.
         * The declaration is a sentence rather than a flag so that a page which says "no schedule" and is wrong
         * reads as a name in a list that should only shrink.
         */
        val scheduleNoneWhy: String? = null,
        /**
         * A sentence the page owes only in the branch this run took, and the marker that says which branch it took.
         *
         * Three of the sentences this row owes are conditional: the retaining wall prints a steel figure that is
         * either the bar schedule's whole-wall total or the per-metre estimate times the length, and it must print
         * the sentence that matches the figure it printed. Declaring one of the two unconditionally reddens the page
         * in the run that took the other branch, which is a page being right and reading red.
         *
         * The marker is a different string in a different place from the sentence it selects, so the pair checks a
         * correspondence rather than restating the dump: a page that prints the schedule's total under the estimate's
         * sentence fails here, and a page that prints both rows fails the absent half.
         */
        val branchSentences: List<BranchSentence> = emptyList(),
        /**
         * A sentence the page owes, named by its string resource.
         *
         * Resolved from the activity when the case runs, not when the spec is built: the spec is built before the
         * page is opened, and the activity's resources are what the page is drawing in. A literal here would be
         * English on an Arabic page, which is the failure #1657 already fixed once on the footing case.
         */
        val requiredPageRes: List<Int> = emptyList(),
        /** The artifact a [requiredPageRes] sentence is owed by. Null is the design dump. */
        val requiredPageResArtifact: String? = null,
        /**
         * A string resource that marks the page's result card, when the page has one.
         *
         * 01-page is the top of the form: the design lands far below the fold, so a frame of the form says nothing
         * about whether the page drew its result - the beam page had a result card that no code called and the
         * artifact set could not tell. Named here, the case scrolls to the card and captures it as 02-results.
         */
        val resultsRes: Int? = null
    )

    /**
     * A value chosen from a dropdown, rather than tapped as a chip.
     *
     * The beam page's support selector is an ExposedDropdownMenuBox: a read-only field labelled by [label] and a menu
     * of items whose text is the model's own name, in both languages, because the enum carries both. It exposes no
     * selected state - a menu item is a row with a click action, not a chip - so what is asserted after the menu
     * closes is the field's own text, which is exactly what the user reads back. Asserting the label instead would
     * pass while the field showed nothing.
     */
    private class Select(
        /** The dropdown field's label resource. */
        val label: Int,
        /** The item to choose, in the enum's own two names. */
        val en: String,
        val ar: String
    )

    /** One conditional sentence: what says which branch ran, and what each branch owes. See [PageSpec.branchSentences]. */
    private class BranchSentence(
        /** A string resource the page prints only when this branch ran. */
        val marker: Int,
        /** Owed when the marker is on the page. */
        val owed: Int,
        /** Owed when it is not. */
        val other: Int,
        /** The artifact the sentence is owed by. Null is the design dump the gate already reads. */
        val artifact: String? = null
    )

    /**
     * The strings a page must print, asserted on the page and declared for the report.
     *
     * The page side is asserted here, against the dump just taken. The report side cannot be asserted here: the
     * PDF's text is produced by pdftotext in the workflow, not on the device, so the list is written to
     * 07-required-strings.txt and the workflow checks both files against it.
     */
    /** What this case has declared, in the order it was declared: (the artifact it is owed by, the sentence, report). */
    private val owedStrings = mutableListOf<Triple<String, String, Boolean>>()

    private fun requireStrings(
        k: SampleKit,
        page: String,
        onPage: List<String> = emptyList(),
        inReport: List<String> = emptyList(),
        /**
         * The artifact a sentence is owed by, when it is not the design's.
         *
         * Null is the default the gate has always read - 01-page.txt on the page side, 02-report.txt on the
         * report side. A sentence owed by a state the page refuses is not in either: the stairs continuity
         * refusal is in 08-continuous.txt and in the refusal record the page hands over, and it is absent from
         * the design dump and the design report on purpose. Naming the artifact is what lets that sentence be
         * declared and compared without asking the page to print a refusal it correctly does not print.
         */
        onPageArtifact: String? = null,
        inReportArtifact: String? = null,
        /**
         * How many places the page prints each of [onPage] on purpose, once being the rule.
         *
         * One page prints a sentence twice by design - flat_slab's "Governing: punching shear" is its utilization
         * row and the safety card beside it - and a case that declares one asserts something about the page that is
         * not true. The default keeps every page that says nothing on the strict rule.
         */
        places: Int = 1
    ) {
        if (onPage.isEmpty() && inReport.isEmpty()) return
        if (onPage.isNotEmpty()) {
            // Not k.expect: a sentence missing from a capture that stopped short is a fact about the walk, and
            // expectMeasured records it as unmeasured instead of reporting it as a page that does not print it.
            k.expectMeasured(page + " required strings", *onPage.toTypedArray())
            // And once each, unless the page says how many places it prints it in. A row that is drawn twice is a
            // number the reader reads as two, so the presence assertion is not enough on its own: it is the half that
            // cannot see a duplicate.
            k.expectPlaces(page + " required strings appear once", places, *onPage.toTypedArray())
            for (sentence in onPage) owedStrings += Triple(onPageArtifact ?: PAGE_ARTIFACT, sentence, false)
        }
        for (sentence in inReport) owedStrings += Triple(inReportArtifact ?: REPORT_ARTIFACT, sentence, true)
    }

    /**
     * Writes the two declaration files once, in the order the case declared them, with a "# artifact:" line
     * wherever the artifact changes.
     *
     * Once, because a page can owe a sentence to more than one file: the footing case owes its punching scope to
     * the design dump and its row notes to the combined dump, and a second write would have truncated the first.
     * Grouped by artifact rather than one file per artifact, because the gate reads two names and the group header
     * is what says which file each sentence is owed by.
     */
    private fun writeRequiredStrings(k: SampleKit, page: String) {
        fun one(name: String, header: String, isReport: Boolean, fallback: String) {
            val groups = owedStrings.filter { it.third == isReport }.groupBy({ it.first }, { it.second })
            if (groups.isEmpty()) return
            val body = StringBuilder(header)
            for ((artifact, sentences) in groups) {
                if (artifact != fallback) body.append("# artifact: ").append(artifact).append("\n")
                body.append(sentences.joinToString("\n")).append("\n")
            }
            k.write(name, body.toString())
        }
        one("07-required-strings.txt",
            "# strings " + page + " must print on the page, in the language the page is showing, one per line\n",
            false, PAGE_ARTIFACT)
        one("07-required-report-strings.txt",
            "# strings " + page + " must print in the exported report, one per line\n", true, REPORT_ARTIFACT)
    }

    /** The language the page is drawing in: what a declaration made of a hardcoded literal has to match. */
    private fun pageIsArabic(): Boolean =
        rule.activity.resources.configuration.locales.get(0).language == "ar"

    /** The page ids of this batch, each with the recipe its case runs. */
    private fun specFor(id: String): PageSpec = when (id) {
        // Tagged forms (ValidatedNumberField): the same tags the footing and stairs cases use.
        "beam" -> PageSpec(
            open = "home_beam", design = "beam_design_now",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "beam_export_pdf",
            tagged = listOf(
                "span" to "5.0", "width" to "300", "height" to "500", "deadLoad" to "15",
                "liveLoad" to "10", "fcu" to "30", "barDiameter" to "16"
            ),
            // 5.0 -> 6.0 m on a 300 x 500 section. The longer span raises the bottom steel and the moment and makes the
            // span/depth ratio worse, so these three rows must move, and each one records which way it did. The card
            // prints the steel as a bar string ("3T16"), not an area, so the reinforcement row is the row to name.
            changeTag = "span", changeFrom = "5.0", changeTo = "6.0",
            changeMustMove = listOf(
                com.civileg.app.R.string.beam_bottom_reinforcement,
                com.civileg.app.R.string.beam_moment_capacity,
                com.civileg.app.R.string.beam_deflection_ratio
            ),
            grade = 420,
            // Both chips are answered, because the page leaves both unselected on purpose and each one can decide the
            // record: the exposure class picks the crack-width limit the check measures against (and a check that
            // cannot run makes the beam not established, so no DXF), and the link steel type picks the web-steel floor
            // of ECP 4-2-2-1-6 item a. "first" is the protected-interior class of Table 4-11, which is the not-exposed
            // case; MILD_PLAIN is the floor the app already assumes when the type is not entered. BOTH ARE FIXTURE
            // CHOICES, not claims about where a real beam sits: this case exists to exercise the answered path, and
            // beam_unanswered below keeps the unanswered path running.
            // By tag, not by label: both chips carry a one-word or near-one-word label, and the kit's locale map
            // resolved "first" to a frame-page string. The tags are the enum names, so a relabel cannot move them.
            preDesignTags = listOf("beam_exposure_FIRST", "beam_link_steel_MILD_PLAIN"),
            // The results section's own header, printed inside result?.let with no condition in front of it, so
            // this case reaches it for any design it produces. What it proves is that the page got to its results
            // and drew them; it does not pin the notes card, whose text depends on what the engine wrote for this
            // fixture, and that pin needs a fixture that produces a note.
            // The result card's own rows, not just the section header: BeamResultCard was declared and never called,
            // so the page drew a verdict and a utilisation and none of its design numbers, and every assertion that
            // stopped at the header passed anyway. These five are the rows an engineer reads off the screen.
            resultsRes = com.civileg.app.R.string.beam_final_results,
            requiredPageRes = listOf(
                com.civileg.app.R.string.beam_results_economy,
                com.civileg.app.R.string.beam_final_results,
                com.civileg.app.R.string.beam_bottom_reinforcement,
                com.civileg.app.R.string.beam_top_reinforcement,
                com.civileg.app.R.string.beam_moment_capacity,
                com.civileg.app.R.string.beam_shear_capacity,
                com.civileg.app.R.string.beam_deflection_ratio
            )
        )
        // The same page with neither chip answered. The verdict work of 25 Dec exists because this state was the only
        // state any automated run ever produced, and a spec that always answers the chips would leave it with no run
        // at all: the card must say the verdict is not established, and the page must reach its results while saying it.
        "beam_unanswered" -> PageSpec(
            open = "home_beam", design = "beam_design_now",
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate " +
                "cells, so the drawing and the report print no count-diameter callout",
            resultTag = "beam_export_pdf",
            tagged = listOf(
                "span" to "5.0", "width" to "300", "height" to "500", "deadLoad" to "15",
                "liveLoad" to "10", "fcu" to "30", "barDiameter" to "16"
            ),
            changeTag = "span", changeFrom = "5.0", changeTo = "6.0",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            grade = 420,
            resultsRes = com.civileg.app.R.string.beam_final_results,
            requiredPageRes = listOf(
                com.civileg.app.R.string.beam_results_economy,
                com.civileg.app.R.string.beam_section_not_established,
                com.civileg.app.R.string.beam_bottom_reinforcement,
                com.civileg.app.R.string.beam_moment_capacity,
                com.civileg.app.R.string.beam_deflection_ratio
            )
        )
        // The two support cases the bent-up-bar row asks for, each with its own page id so each writes its own
        // 03-drawing.dxf: the collector reads one DXF per page folder, so two supports in one folder would leave the
        // first case's geometry nowhere and the run would still read green.
        //
        // "Propped cantilever" is Fixed-Hinged here: fixed at one end and simply supported at the other is what a
        // propped cantilever is, and the page offers it under that name. Roller-Hinged is not offered at all - it is
        // the same statics as Hinged-Hinged, and the page offers one name per model.
        "beam_fixed_fixed" -> PageSpec(
            open = "home_beam", design = "beam_design_now",
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "beam_export_pdf",
            selects = listOf(Select(com.civileg.app.R.string.beam_support_type, "Fixed-Fixed", "\u062a\u062b\u0628\u064a\u062a - \u062a\u062b\u0628\u064a\u062a")),
            tagged = listOf(
                "span" to "5.0", "width" to "300", "height" to "500", "deadLoad" to "15",
                // liveLoad 34, not 10, and the reason is the bent-up row's own gate: a bend is kept only when it lets
                // the SAME link go a step wider than the spacing the design would use without it, so the fixture has to
                // start from links tighter than the 200 mm maximum. At dead 15 the self weight of a 300 x 500 section is
                // 3.75 kN/m and it is in the load, so wu = 1.4 (15 + 3.75) + 1.6 x 34 = 80.65 kN/m and the shear at a fixed
                // end is wu L / 2 = 201.6 kN. On d = 442 mm that section designs two legs of 10 mm at 194 mm - the number
                // ECPBeam.calculateShearReinforcement returns for it, and tighter than the 200 mm maximum - so one 16 mm
                // bar bent at 45 degrees, which takes the link design back to the 200 mm maximum, is a step the row keeps.
                // At live 40 the same section designs 164 mm and the step is two steps, which is a different case.
                "liveLoad" to "34", "fcu" to "30", "barDiameter" to "16"
            ),
            // Both chips answered, for the reasons the beam case above sets out in full: the exposure class decides the
            // crack-width limit the check measures against, and an unanswered check leaves the beam not established and
            // writes no DXF; the link steel type decides the web-steel floor. By tag, because the labels are one word.
            preDesignTags = listOf("beam_exposure_FIRST", "beam_link_steel_MILD_PLAIN"),
            changeTag = "span", changeFrom = "5.0", changeTo = "6.0",
            changeMustMove = listOf(
                com.civileg.app.R.string.beam_bottom_reinforcement,
                com.civileg.app.R.string.beam_moment_capacity,
                com.civileg.app.R.string.beam_deflection_ratio
            ),
            grade = 420,
            requiredPageRes = listOf(com.civileg.app.R.string.beam_results_economy)
        )
        "beam_fixed_hinged" -> PageSpec(
            open = "home_beam", design = "beam_design_now",
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "beam_export_pdf",
            selects = listOf(Select(com.civileg.app.R.string.beam_support_type, "Fixed-Hinged", "\u062a\u062b\u0628\u064a\u062a - \u0645\u0641\u0635\u0644\u064a")),
            tagged = listOf(
                "span" to "5.0", "width" to "300", "height" to "500", "deadLoad" to "15",
                // liveLoad 25: the propped cantilever's fixed end takes 5 wu L / 8, so wu = 1.4 (15 + 3.75) + 1.6 x 25 =
                // 66.25 kN/m puts Vu at 207.0 kN there - the section designs two legs of 10 mm at 187 mm, tighter than the
                // 200 mm maximum, and a bend at the fixed end widens them back to it. The span side takes 3 wu L / 8 and
                // gets no bend, which is the other half of what this case shows. At live 30 the same end designs 158 mm,
                // which is two steps from the maximum and a different case.
                "liveLoad" to "25", "fcu" to "30", "barDiameter" to "16"
            ),
            preDesignTags = listOf("beam_exposure_FIRST", "beam_link_steel_MILD_PLAIN"),
            changeTag = "span", changeFrom = "5.0", changeTo = "6.0",
            changeMustMove = listOf(
                com.civileg.app.R.string.beam_bottom_reinforcement,
                com.civileg.app.R.string.beam_moment_capacity,
                com.civileg.app.R.string.beam_deflection_ratio
            ),
            grade = 420,
            requiredPageRes = listOf(com.civileg.app.R.string.beam_results_economy)
        )
        "column" -> PageSpec(
            open = "home_column_biaxial", heading = "screen_column_title", design = "column_design_now",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "column_export_pdf",
            tagged = listOf(
                // 300 x 300, back at 18.7.2.1(a)'s minimum. The case drove 250 until 29 Dec, to reach the chapter-18
                // refusal - but a 250 column on these loads is refused earlier, on steel layout ("No layout fits: the
                // most steel that can be placed is 4 dia 25 = 1963 mm2 ... below As required = 2062 mm2"), so the page
                // never produced a result and this case never reached the badge it exists for. At 300 the section
                // designs, which is what the PRELIMINARY assertions below need. The 250 refusal is a real subject of
                // its own - "the page refuses a section it cannot place steel in, and says what the widest set
                // carries" - and it belongs in its own case, not folded into this one.
                "width" to "300", "depth" to "300", "height" to "3.0", "deadLoad" to "350",
                "liveLoad" to "350", "fcu" to "30", "fy" to "420"
            ),
            changeTag = "deadLoad", changeFrom = "350", changeTo = "450",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // The page refuses to design until its bracing choice is made, so the case makes it. "Unbraced" is named
            // rather than "Braced" because the harness matches a label as a substring and "Braced" is inside "Unbraced",
            // which would leave the tap ambiguous.
            //
            // No end-condition tap, and not because the case gave up on one: the end-condition chips are inside the ECP
            // branch (ColumnScreen.kt:409, under `ecpSlenderness = designCode == DesignCode.ECP` at :380), and this case
            // selects SBC below, so those chips are never composed and a tap on "Fixed - Fixed" could only fail on a
            // control the page was right not to draw. That is what the column page-artifact run reported on 29 Dec
            // (`scrollTo ... 'Fixed - Fixed' was never displayed`). The end-condition path needs its own case running
            // ECP; it is not this case's subject, which is the PRELIMINARY badge SBC buys.
            taps = listOf("Unbraced"),
            // The code, from the selector's own resource: the moment review is not assessed for any code other than
            // ECP (ColumnMomentReview.kt:44), so choosing SBC is what makes the preliminary badge deterministic instead
            // of something the page happens to open on. Tapped before the slenderness chips, because choosing a code
            // can reset them.
            tapsRes = listOf(com.civileg.app.R.string.column_code_sbc),
            // The seismic-confinement switch, which is the page's own declaration that the member belongs to a seismic
            // frame. Chapter 18 does not govern a member that was never declared one, so without this the column gets
            // the "Chapter 18 not applicable" row and designs on: the case would be green and would have exercised
            // nothing. It is a switch, not a chip, so it goes through preDesignSwitches - a toggleable node carries no
            // `selected` state for tapsRes to read - and the harness reads the state back rather than trusting the tap.
            preDesignSwitches = listOf(com.civileg.app.R.string.column_seismic_confinement_title to true),
            // The results section's header, printed inside the result branch with no condition in front of it.
            // It proves the page reached its results for this design; the per-check reasons the row asks for are
            // separate sentences and need a fixture that makes a check not run.
            // The sway line, required on this page: the case ends on SBC with the unbraced chip, which is exactly the
            // case the engine refuses for a missing sway magnifier, so the sentence that says so must be on the frame
            // this case captures. A page that refused the column and said nothing is the state this row exists to end.
            requiredPageRes = listOf(
                com.civileg.app.R.string.column_results_economy,
                com.civileg.app.R.string.column_sway_not_designed
            ),
            // The badge and the row it promises. PRELIMINARY is reached when a safety check was not assessed
            // (ColumnStatus.of, ColumnOutputModel.kt:46) - the moment review is the one that goes unassessed on this
            // design, because it returns "not assessed" for any code other than ECP (ColumnMomentReview.kt:44) and
            // when the section has no computed moment capacity (:53), and that sets notAssessed on the row
            // (CalculatorEngine.kt:2293). The row then prints "Did not run:" (ColumnScreen.kt:1286).
            //
            // No input is added: the case already makes the two slenderness choices the page refuses without, and the
            // moment review's unassessed state follows from the code the page opens on. That is also why the pair is
            // worth pinning rather than assumed - the badge's own words are "the rows below name what did not run", so
            // a badge with no such row is the page lying, and this fails on it.
            branchSentences = listOf(
                BranchSentence(
                    marker = com.civileg.app.R.string.column_status_preliminary,
                    owed = com.civileg.app.R.string.check_did_not_run,
                    other = com.civileg.app.R.string.column_section_safe
                )
            )
        )
        "slab" -> PageSpec(
            open = "home_slab", design = "slab_design_now",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "slab_export_pdf",
            tagged = listOf(
                "shortSpan" to "4.0", "longSpan" to "5.0", "thickness" to "150", "deadLoad" to "6.0",
                "liveLoad" to "3.0", "fcu" to "30", "fy" to "420"
            ),
            changeTag = "shortSpan", changeFrom = "4.0", changeTo = "4.5",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // The results section's header, printed inside the result branch with no condition in front of it.
            // It proves the page reached its results for this design; the unassessed bond and deflection sentences
            // the row asks for need a fixture that leaves one of them unassessed.
            requiredPageRes = listOf(com.civileg.app.R.string.slab_results)
        )
        // Label-driven forms: the labels and values StripSampleUiTest, RaftSampleUiTest, TankSampleUiTest
        // and FlatSlabSampleUiTest already drive on a device, reused here rather than guessed.
        "strip" -> PageSpec(
            open = "strip_title", design = "calculate",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "strip_export_pdf",
            labels = listOf(
                "Width B (mm, across)" to "1000", "Thickness (mm)" to "700",
                "Allowable soil (kPa)" to "250", "fcu (MPa)" to "30", "fy (MPa)" to "400",
                "Cover (optional)" to "50"
            ),
            changeLabel = "Thickness (mm)", changeFrom = "700", changeTo = "800",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // This fixture enters no soil modulus and no subgrade modulus, so the ECP 203 6-7-3-2 rigidity check
            // cannot be completed and the page says which two values are missing. That sentence is the one that
            // matters here: without it the page prints a SAFE verdict and a set of numbers from a method whose
            // applicability was never established. Verified against the artifact at 5ef01d82b, where the page
            // prints the Arabic prompt and the report prints the rigidity conclusion below.
            requiredPageRes = listOf(com.civileg.app.R.string.strip_rigidity_enter_esoil_k),
            requiredReportStrings = listOf(
                "the met condition is not enough yet; enter the missing soil value to complete the check " +
                    "(the rigid method applies when EITHER 6-7-3-2 condition is met)."
            )
        )
        "raft" -> PageSpec(
            open = "raft_title", design = "calculate",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "raft_export_pdf",
            labels = listOf("Cover (optional)" to "50"),
            rows = listOf(
                Triple("x (mm)", 0, "1000"), Triple("x (mm)", 1, "5000"),
                Triple("y (mm)", 0, "1500"), Triple("y (mm)", 1, "1500"),
                Triple("Pu (kN)", 0, "1200"), Triple("Pu (kN)", 1, "1200"),
                Triple("Ps (kN)", 0, "800"), Triple("Ps (kN)", 1, "800")
            ),
            changeLabel = "Length L (mm, y)", changeFrom = "6000", changeTo = "6600",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // This fixture enters no soil modulus and no subgrade modulus either, so ECP 203 6-7-3-2 cannot be
            // completed and the page prints the prompt naming both. Verified in the before-change dump at
            // 5ef01d82b, which is the dump it is declared against: no raft design dump was in hand, and the prompt
            // is in the state the input-change step reads, not only in the design one.
            requiredPageRes = listOf(com.civileg.app.R.string.raft_rigidity_enter_esoil_k),
            requiredPageResArtifact = "04-before-input-change.txt"
        )
        "tank" -> PageSpec(
            open = "home_tank", design = "tank_start_design",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "tank_export_pdf",
            labels = listOf("Height (m)" to "3.5", "Steel fy (MPa)" to "400"),
            changeLabel = "Height (m)", changeFrom = "3.5", changeTo = "4.0",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // This fixture's assessment is incomplete - a check was not performed - and the page says so on both
            // surfaces: the verdict reads ASSESSMENT INCOMPLETE, and the report's status line says a check was not
            // performed and asks for a review. That is the sentence that stops a utilization of 0.98 being read as
            // a pass: above 1 is only a failure when the assessment is complete, and below 1 is only a pass then
            // too. Verified against the artifacts at 5ef01d82b.
            requiredStrings = listOf(com.civileg.app.domain.calculations.utils.TankVerdict.INCOMPLETE),
            requiredReportStrings = listOf(
                "ASSESSMENT INCOMPLETE - a check was not performed, review design"
            )
        )
        // The soil-structure page's fields are labelled Arabic literals on the screen itself, and its design control is
        // the literal "حساب" rather than a string resource, so this case names both. Its drawing is exported from its
        // own control, the DXF button beside the drawing card.
        "soil_structure" -> PageSpec(
            open = "home_soil_structure", designText = "حساب",
            // The page designs no reinforcement, and its own sheet says so: SoilStructureDxfDrawing draws the
            // footing in plan and section, the groundwater line when a level was entered, and the contact pressure
            // diagram under the base, with no bar anywhere on it.
            calloutsNoneWhy = "the page designs no reinforcement: its sheet draws the footing in plan and section with the contact pressure diagram and says on the sheet that no bar is drawn",
            scheduleNoneWhy = "the page designs no reinforcement and schedules no bars: its sheet draws the footing in plan and section with the contact pressure diagram",
            labels = listOf(
                "طول الأساس (mm)" to "3000", "عرض الأساس (mm)" to "2000",
                "سماكة الأساس (mm)" to "500", "حمل العمود (kN)" to "1200",
                "العزم (kN.m)" to "150", "سعة التربة المسموحة (kPa)" to "200",
                "الوزن النوعي للتربة (kN/m³)" to "18", "زاوية الاحتكاك (درجة)" to "30",
                "مقاومة الخرسانة fcu (MPa)" to "25", "إجهاد الخضوع fy (MPa)" to "360",
                "عرض العمود للرسم فقط (mm)" to "400", "عمق العمود للرسم فقط (mm)" to "600",
                "عمق الدفن (mm)" to "1500"
            ),
            dxfText = "تصدير الرسم DXF",
            // The driven input is the column load, not the embedment depth. Embedment is a drawing input on this page:
            // the statics never see it, so 1500 -> 1800 moved the field's own text and no number the page reports, and
            // a pair that proves only that a text field echoes what was typed into it proves nothing about the design.
            // The load goes through P/A and 6M/(BL^2), so the pressure rows have to move.
            changeLabel = "حمل العمود (kN)", changeFrom = "1200", changeTo = "1500",
            // The three rows the load decides: q_max and q_min through P/A and 6M/(BL^2), and the ratio of the
            // allowable pressure to q_max. Each must move, and each records which way it went.
            changeMustMove = listOf(
                com.civileg.app.R.string.soil_row_qmax,
                com.civileg.app.R.string.soil_row_qmin,
                com.civileg.app.R.string.soil_row_allow_ratio
            ),
        )
        "flat_slab" -> PageSpec(
            open = "home_flat_slab", design = "fs_design_button",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "flat_slab_export_pdf",
            labels = listOf("Slab Thk (mm)" to "250"),
            changeLabel = "Slab Thk (mm)", changeFrom = "250", changeTo = "200",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // The utilization card names the check the ratio belongs to. Without that name 82.8% is a number with
            // no subject, and the reader cannot tell whether the governing check was punching, deflection or a
            // reinforcement ratio. The fixture's governing check is punching shear at 5ef01d82b on both surfaces;
            // if the design changes so another check governs, this declaration changes with it, because it is the
            // sentence this design owes rather than a fixed string.
            // Twice on the page and once in the report, which is the page's own shape: the sentence is the
            // "Utilization Ratio" row and it is also the field the SafetyStatusCard beside it carries, and the card
            // is fed the same string rather than composing a second one. Declared as 2 because that is where the page
            // prints it, not as a tolerance: a third sighting fails.
            requiredStrings = listOf("Governing: punching shear"),
            requiredPlaces = 2,
            requiredReportStrings = listOf("Governing: punching shear")
        )
        // Label-driven, second group: pages whose fields are labelled OutlinedTextFields behind a shared
        // component (DesignInputField, StrapInputField, NumberField) rather than a tagged form. The label
        // text below is the English string each screen passes to that component.
        "retaining_wall" -> PageSpec(
            open = "home_retaining_wall", design = "rw_analyze",
            // Its bars reach the sheet as the bar schedule table, whose diameter and count are separate
            // cells, so the sheet prints no count-diameter callout: the table is how this page states its bars.
            calloutsNoneWhy = "its bars reach the sheet as the bar schedule table, whose diameter and count are separate cells, so the drawing and the report print no count-diameter callout",
            resultTag = "retaining_wall_export_pdf",
            labels = listOf(
                "Height (m)" to "3.0", "Wall Length (m)" to "6.0", "Soil Density (kN/m\u00b3)" to "18",
                "Friction Angle (\u00b0)" to "30", "Surcharge (kN/m\u00b2)" to "10",
                // The page refuses to design without it: a water table assumed below the base is a dry wall, and a
                // site with water in it would be under-designed with nothing on the page saying so.
                "Water Table Depth (m)" to "5.0",
                "Concrete fcu (MPa)" to "25", "Steel fy (MPa)" to "360"
            ),
            changeLabel = "Height (m)", changeFrom = "3.0", changeTo = "4.0",
            // The four stability rows this page's own wall moves when the height goes 3.0 -> 4.0, read off a run of
            // ECPRetainingWall.designRetainingWall on the page's own inputs (soil 18, friction 30, surcharge 10,
            // fcu 25, fy 360; every dimension derived from the height by RetainingWallDerivedGeometry):
            //   Overturning FS  1.4476 -> 1.5396   (the base grows with the height, so the resisting moment grows faster)
            //   Sliding FS      0.9517 -> 0.9650   (more self-weight over the same thrust)
            //   Bearing        159.74 -> 177.26 kPa (the heavier wall presses harder on a wider base)
            //   Shear           0.1977 -> 0.2380 MPa (qu = Vu/(b d) over a thicker stem)
            // They are named by resource, not by text: these rows are the check card's, and the card prints the
            // localized name (RetainingWallScreen.kt:471), so the English engine name would be absent on an Arabic
            // run. The steel rows (Stem, Heel, Toe Flexure, Anchorage) are not named: their printed value is the
            // bars the selector provided, and this run did not pin that the selection changes between the two
            // heights - a row named here must move.
            changeMustMove = listOf(
                com.civileg.app.R.string.check_ot_fs,
                com.civileg.app.R.string.check_sliding_fs,
                com.civileg.app.R.string.check_bearing,
                com.civileg.app.R.string.check_shear
            ),
            // The steel row prints one of two figures and one of two sentences, chosen by whether a bar schedule
            // could be built for this wall. The figure and the sentence have to agree: a page that prints the
            // schedule's whole-wall total under the estimate's sentence, or the estimate under the schedule's, is
            // two numbers on one page that disagree about what the first one is.
            branchSentences = listOf(
                BranchSentence(
                    marker = com.civileg.app.R.string.rw_steel_schedule,
                    owed = com.civileg.app.R.string.rw_steel_basis_schedule,
                    other = com.civileg.app.R.string.rw_steel_basis_estimate
                )
            )
        )
        "waffle_slab" -> PageSpec(
            open = "home_waffle_slab", design = "waffle_slab_design_button",
            labels = listOf("Lx (mm)" to "5000", "Ly (mm)" to "6000"),
            // The page refuses to design until the support case is chosen, and says so in its own report. Without
            // this the design tap returns nothing, the drawing never renders, and the DXF the contract asks for
            // cannot exist - which is exactly what the first run of this page found.
            // Selected by the radio's own tag and read back, not by the label's sibling: the label tap is what left
            // the page on UNSPECIFIED for three runs.
            preDesignTags = listOf("waffle_support_on_beams"),
            // The export block is the results block: it is composed only inside result?.let, so its own button is the
            // node that says a design ran. Its absence is what three runs reported as a missing drawing.
            resultTag = "waffle_slab_export_pdf",
            changeLabel = "Lx (mm)", changeFrom = "5000", changeTo = "5500",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            calloutsNoneWhy = "its result rows carry no bar string, and the rib bars reach the report only through " +
                "the BBS table, whose diameter and count are separate cells",
            // The review card's title, the first item the result branch draws (WaffleSlabScreen.kt:331), so the case
            // reaches it for any design it produces. The verdict inside that card is a branch of four sentences and
            // is not pinned here: which one this fixture earns is the engine's answer, not the page's.
            requiredPageRes = listOf(com.civileg.app.R.string.wfs_review)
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
            resultTag = "strap_footing_export_pdf",
            labels = listOf(
                "P1 (Edge) kN" to "600", "P2 (Int) kN" to "900", "Distance C/C (m)" to "4.0",
                "Width (b1)" to "350", "Depth (a1)" to "450", "Width (b2)" to "400", "Depth (a2)" to "500",
                "Soil Capacity (kPa)" to "180", "Concrete fcu (MPa)" to "28", "Steel fy (MPa)" to "420",
                "Strap Beam Width (mm)" to "400", "Main Bar Diameter (mm)" to "18", "Cover (mm)" to "75"
            ),
            changeLabel = "Concrete fcu (MPa)", changeFrom = "28", changeTo = "30",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            dxfText = "DXF",
            // Its schedule prints the diameter and the count in separate cells, and the only count-diameter text
            // anywhere on the sheet is the engine's own refusal sentence - "9Ø20 leave 6.8 mm clear" - which is
            // prose about a row that was not placed, not a callout. Verified on the exported DXF: 89 text entities,
            // not one of them a callout.
            calloutsNoneWhy = "its bar schedule prints the diameter and the count in separate cells, and its only " +
                "count-diameter text is the engine's refusal sentence for the top mat it did not place",
            // The result card's own header, drawn at the top of the card with no condition in front of it
            // (StrapFootingScreen.kt:461), so this case reaches it for any design it produces. The refusal sentence
            // the row lists is the engine's words and stays with the engine's own test; what the page owes here is
            // that it drew its results card at all.
            requiredPageRes = listOf(com.civileg.app.R.string.lbl_design_results)
            // No drawing anchor: this card's only text is the four view chips, and they are hardcoded English
            // literals in StrapFootingScreen.kt ("All", "Plan", "Section", "Detail"), so there is no resource
            // to anchor on. The frame anchors on the DXF control until this page carries the sheet and a titled
            // card, which is its own commit; a literal anchor here would stop matching in Arabic and frame nothing.
        )
        "shear_wall" -> PageSpec(
            open = "home_shear_wall", design = "sw_design_button",
            resultTag = "shear_wall_export_pdf",
            calloutsNoneWhy = "its result rows carry forces and areas, and the wall bars reach the report only " +
                "through the BBS table, whose diameter and count are separate cells",
            // The page refuses to design without the base loads and the materials, and a page that refuses
            // draws no export control, so a spec that left them out made the artifact report a missing PDF for a
            // wall that was never designed. These are the fields the page itself marks as required, plus the two
            // ECP-only rows that decide which checks run.
            // d for shear and the three end-zone fields are composed only when the wall type is not Ordinary
            // (ShearWallScreen.kt:228 and :238), so the type chip is pressed before anything is typed. The chip is
            // also what lets the design run at all: the page opens with no type chosen and refuses the design until
            // one is, because Ordinary is the least demanding type and detailing a wall to it is the engineer's
            // decision, not the page's default.
            taps = listOf("SPECIAL"),
            labels = listOf(
                "Wall Length (mm)" to "3000", "Wall Thk (mm)" to "200",
                "Story Height (m)" to "3.0", "No. of Stories" to "5",
                "d for shear (mm) - optional" to "2400",
                "Axial Pu (kN)" to "500", "Shear Vu (kN)" to "300", "Moment Mu (kN.m)" to "600",
                "fcu (MPa)" to "30", "fy (MPa)" to "400", "fyv (MPa)" to "250", "Cover (mm)" to "25"
            ),
            changeLabel = "Wall Thk (mm)", changeFrom = "200", changeTo = "250",
            // The rows the engine itself labels, read off a run of this exact wall (SPECIAL, 3000 long, d 2400, Pu 500,
            // Vu 300, Mu 600, fcu 30, fy 400, fyv 250, cover 25) at 200 and at 250 mm:
            //   horizontal steel  0.3927 -> 0.3142 %   (falls: the section area grew, the minimum is a ratio of it)
            //   wall shear qu     0.7813 -> 0.6250 MPa (falls: qu = Q/(bw d) over a thicker bw)
            //   vertical steel    0.3927 -> 0.3142 %   (falls, the same reason)
            //   end-zone steel    1244.07 -> 1539.38 mm2 (rises: As,req follows the axial load over a wider zone)
            // The two bar-spacing rows print 200 mm at both thicknesses, so they are deliberately not named: a row
            // named here must move, and one that cannot would fail the page for being right.
            // Named through the page's own translator rather than in English: the row a reader sees is the one
            // ShearWallNoteArabic.checkName produces for the language the run is drawing in, so this list is the
            // engine's four names put through that same function. Hardcoding either language here is how this pair
            // stopped measuring anything - the English literals it used to carry could not match the Arabic the page
            // printed, and every one of the four was reported absent while its value moved on the page.
            changeMustMoveText = listOf(
                "Horizontal steel, both faces (6-8-3-3-1/2)",
                "Wall shear qu <= qumax (Eq 6-65)",
                "Vertical steel, total of both faces (6-8-3-3-1)",
                "End-zone vertical steel (As,req <= As,prov)"
            ).map { com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic.checkName(it, pageIsArabic()) },
            // The calculation-steps title, printed in both branches of that block - beside "not built" when the
            // steps are empty, as the card's title when they are not (ShearWallScreen.kt:515 and :523) - so the
            // case reaches it whether or not this wall produced steps.
            requiredPageRes = listOf(com.civileg.app.R.string.sw_calc_steps_title)
        )
        // The post-tensioned page's labels are one literal bilingual string per field ("Span (m) / \u0627\u0644\u0628\u062d\u0631"),
        // so it is matched on the English half, and its design control is a literal too.
        "post_tensioned" -> PageSpec(
            open = "home_post_tensioned", designText = "Calculate",
            resultTag = "post_tensioned_export_pdf",
            calloutsNoneWhy = "the strands are reported as a count and an area, with no count-diameter callout",
            labelsSub = listOf(
                "Span (m)" to "8.0", "Width (mm)" to "3000", "Depth (mm)" to "250",
                "Cover (mm)" to "40", "fcu (MPa)" to "30", "fy (MPa)" to "420"
            ),
            changeLabel = "Span (m)", changeSub = true, changeFrom = "8.0", changeTo = "9.0",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // This page's result cards carry hardcoded literals rather than resources - the design card's title is a
            // string in PostTensionedScreen.kt, not a string resource - so the declaration cannot be a resource id and
            // has to carry the half the page prints. This comment used to say the literal carries both languages and
            // that its English half is on the page in either; the artifact says otherwise. On the Arabic run in
            // 52253518014 the tree holds "تصميم الإجهاد المسبق" twice, at top=2170 and top=4530, and
            // "Prestress Design" not once - the eight case-insensitive "prestress" hits are all engine sentences
            // ("Prestress losses (27.6%) exceed 25%"). So the declaration follows the language the page is drawing in,
            // which is what a resource id would have done for it.
            requiredStrings = listOf(if (pageIsArabic()) "تصميم الإجهاد المسبق" else "Prestress Design")
        )
        // The hordi page has no numeric field to change: its inputs are dropdowns. The input change is a
        // selection, which is still a change of input the page has to respond to.
        "hordi_slab" -> PageSpec(
            open = "home_hordi_slab", design = "hordi_slab_design_button",
            // The one tag this page carries is hordi_export_dxf (HordiSlabScreen.kt:694), and it sits inside
            // `result?.let { res -> ... }` (:498) together with the report control. So it answers the question the
            // run could not: was there a result when the export steps ran. Without it, a page that never produced a
            // result and a page whose button is missing fail with the same sentence - "no node on the page matches
            // this control's label" - and the reader cannot tell which page they are looking at. With it, a design
            // that produced nothing fails here, by name, before the export steps are blamed for it.
            resultTag = "hordi_export_dxf",
            calloutsNoneWhy = "its result rows carry no bar string, and the rib bars reach the report only through " +
                "the BBS table, whose diameter and count are separate cells",
            pickLabel = "Support condition (deflection check)", pickOption = "Simply supported",
            changeFrom = "the page default support condition", changeTo = "Simply supported",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // The only artifact this page has ever produced is its input form: no result card, no verdict, no report
            // and no drawing, two nights running. The sentence that is on it, and the one that matters, is the page's
            // own scope notice - "this is a partial review, not a construction drawing" - which the page prints with
            // every form. Without it the numbers on this page read as a construction design.
            requiredPageRes = listOf(com.civileg.app.R.string.hordi_jc_note)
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
            // The bars are drawn on the elevation. This sheet prints no schedule table to carry a count and a
            // diameter in separate cells, so it prints no count-diameter callout either. The sentence that stood
            // here said the bars reached the sheet "as the bar schedule table" - the same sentence eleven other
            // specs carry, and true on those because their sheets print one. On this sheet it described a table
            // pileCapSheet does not draw, which is the gap hiding inside a classification.
            calloutsNoneWhy = "its bars are drawn on the elevation rather than scheduled in a table, so the drawing and the report print no count-diameter callout",
            // The sheet prints no bar schedule, and that is a fact about this page rather than a silence: the
            // guard asks every sheet that draws a DXF to carry one or to say why, and until this line the pile
            // page did neither. What it prints instead is named, because a reason that could be pasted onto any
            // page is not a reason. The schedule itself is its own row: a pile cap is a reinforced element and
            // the sheets beside it schedule their bars.
            scheduleNoneWhy = "the page draws the cap in plan with the pile grid, the pile in elevation with its main bars and ties, and the dimensions; its bars are drawn on the elevation and the sheet prints no bar schedule table",
            resultTag = "pile_export_pdf",
            labels = listOf(
                "Pile Diameter (mm)" to "1000", "Number of Piles" to "4",
                "Spacing (x Dia)" to "3", "Axial Load (kN)" to "300"
            ),
            // The page's own 2x2 pattern with a DRIVEN pile, which is the fixture this case has to use. The 1x1
            // fixture it used before moved nothing that reaches a verdict: at one pile the cap size, the capacity and
            // the group efficiency do not depend on the spacing, so the input-change pair was satisfied by the spacing
            // echo alone - the formality changeRowsNoneWhy exists to flag. DRIVEN is the other half: the group
            // efficiency table only leaves 1.0 for a driven pile in soft clay, and at BORED it is 1.0 at both spacings.
            //
            // Both picks are named by the value their field is showing, not by the caption above it, because the
            // caption is a separate label and a pick by label taps the caption and opens nothing. "Bored Pile" is the
            // page's default, so the first pick is also the assertion that the default has not moved.
            initialPicks = listOf("Bored Pile" to "Driven Pile", "2x2" to "2x2"),
            changeLabel = "Spacing (x Dia)", changeFrom = "3", changeTo = "4.5",
            // The rows that must move, on the engine's own numbers at 6d564e357, 3.0D -> 4.5D:
            //   cap size      5200 x 5200 x 1000 -> 6700 x 6700 x 1500
            //   cap bars      52 T14 @ 101      -> 61 T18 @ 111
            //   efficiency    0.7000            -> 0.8500
            //   group cap     1979.203 kN       -> 2403.318 kN
            changeMustMove = listOf(
                com.civileg.app.R.string.pile_cap_size,
                com.civileg.app.R.string.pile_flexural,
                com.civileg.app.R.string.rebar_excess_mod,
                com.civileg.app.R.string.pile_group_cap
            ),
            // And two rows the page must GAIN: the cap is only shear-checked above 3D spacing, so at 3.0D these rows
            // are not on the page and at 4.5D they are. That is the state changeMustMove cannot express, and
            // changeMustAppear is what it is for. The two strut-and-tie notes disappear at the same threshold; a note
            // is not a row, so they are left to 06-input-change.txt, where the lines the page lost are written.
            changeMustAppear = listOf(
                com.civileg.app.R.string.pile_punching_shear,
                com.civileg.app.R.string.pile_beam_shear
            ),
            drawingAnchorRes = "pile_detail_drawing",
            // This fixture enters no allowable settlement and no soil modulus, so the settlement check cannot run
            // and the page prints the two prompts naming what it needs. Without them the page prints a capacity and
            // says nothing about the settlement check it could not perform, which reads as a pile designed for both.
            // Verified against the page dump at 5ef01d82b; the report side is not declared because no pile report
            // sentence was checked against it.
            requiredStrings = listOf(
                "Enter the soil modulus Es (MPa) for the settlement check",
                "Enter the allowable settlement (mm) for the settlement check"
            )
        )
        // Left for the first run's dump: the steel page is seventeen fields with labels split between
        // stringResource and a literal parameter. A read against a real 01-page dump beats a guess.
        // The third of the three: same duplicate, same effect, the callout reason never written.
        "steel" -> PageSpec(
            open = "home_steel", design = "steel_design_warehouse",
            resultTag = "steel_result_summary",
            calloutsNoneWhy = "a steel section check has no bars: its report carries capacities, not reinforcement",
            scheduleNoneWhy = "a steel section check has no bars and schedules none: its report carries capacities, not reinforcement",
            // The summary's verdict row label, printed unconditionally inside WarehouseResultSummary
            // (SteelDesignScreen.kt:584), which the case's own resultTag says was drawn. The verdict itself is the
            // engine's word and is asserted by the engine's tests; the page owes that it printed the row.
            requiredPageRes = listOf(com.civileg.app.R.string.steel_status),
            // The page's drawing control carries a label and no tag (SteelDesignScreen.kt:3932,
            // stringResource(R.string.steel_export_dxf) = "Export DXF"), so it is named by that label. Until this line
            // the DXF step fell back to the drawing pages' shared content description, found nothing and reported
            // "the page offers no export button" on a page that has one.
            //
            // Naming it is not the same as reaching it: the control lives on the Structure/BOM tab and is enabled only
            // once that tab has a structure result, so the step still needs that tab and its design driven before the
            // press can land. That is the next patch in this series, and this line is what makes the failure say so.
            dxfText = "Export DXF"
        )
        // The two rows that closed on the ViewModel's own flag: their reports assert no verdict, and the question that
        // remained was whether the rendered screen still paints a green one somewhere else. The capture is the check.
        // The same duplicate this commit removes from concrete_mix: the first branch won, so the callout reason was
        // never written for this page either.
        "wind_load" -> PageSpec(
            open = "home_wind_load", design = "wind_calc_button",
            resultTag = "wind_load_export_pdf",
            // The page refuses to calculate without the three site facts it has no default for: the basic speed, the
            // exposure and the windward-opening state (WindLoadViewModel.buildInput names all three in one message).
            // Until this line the case set none of them, so the page printed its "Not calculated. Enter: ..." card and
            // every step after it failed on a page that had correctly refused - the report control, the CP basis
            // string and the input-change pair all sit inside result?.let. The labels are the page's own strings
            // (wind_speed, wind_topo) and the two chips are its own labels (wind_terrain_urban, wind_openings_enclosed).
            labels = listOf(
                "Basic Speed" to "45",
                "Topography Kzt (1.0 = flat ground)" to "1.0"
            ),
            taps = listOf("Urban", "Enclosed, GCpi \u00b10.18"),
            // The speed is the input this page exists to respond to, so the pair drives it. No printed row is named
            // yet: the row that must move is on the summary cards, and naming it from a dump beats guessing a label
            // here - the declaration is a row of its own, and the constant says so rather than passing quietly.
            changeLabel = "Basic Speed", changeFrom = "45", changeTo = "60",
            changeRowsNoneWhy = CHANGE_ROWS_NOT_YET_NAMED,
            // The page draws its building and carries a DXF control of its own (WindLoadScreen.kt:333,
            // tag wind_load_export_dxf), so its sheet is part of what it owes. The case used to fall back to the
            // drawing pages' shared description and report "the page offers no export button" on a page that has one.
            dxfText = "Export DXF",
            calloutsNoneWhy = "the wind load page reports pressures and coefficients and designs no reinforcement",
            scheduleNoneWhy = "the wind load page designs no reinforcement and schedules no bars: it reports pressures and coefficients",
            // The basis card under the pressures names the figure the coefficients were read from. It is printed
            // whenever the page has a result, with no condition in front of it, so this needs no branch. Without it
            // the pressures are numbers whose Cp has no stated source, and a coefficient read from the wrong figure
            // looks exactly like one read from the right one. Code-derived, not read from a dump: the first wind_load
            // artifact must confirm it or the declaration comes out.
            requiredStrings = listOf(com.civileg.app.utils.SbcWind301.CP_BASIS)
        )
        // One entry, not two: this page was listed twice and the first branch won, so the callout reason below was
        // never written and the page was judged as a sheet that prints no callout and does not say why.
        "concrete_mix" -> PageSpec(
            open = "home_concrete_mix", design = "mix_calc_button",
            // The mix result is the section it draws: the export control is composed inside mixResult?.let in
            // ConcreteMixScreen, so its own tag is what says a mix was produced rather than a page that merely
            // changed its text after the tap.
            resultTag = "concrete_mix_export_pdf",
            calloutsNoneWhy = "a concrete mix design carries no reinforcement, so its report has no bar to call out",
            scheduleNoneWhy = "a concrete mix design carries no reinforcement and schedules no bars: it reports a mix proportion",
            // The notice under the result card is what separates a preliminary ACI 211.1 estimate from a mix design
            // someone pours: it names the code basis, the material properties and the trial batch still owed. It is
            // printed whenever the page has a result, with no condition in front of it, so this needs no branch.
            requiredPageRes = listOf(com.civileg.app.R.string.mix_preliminary_notice)
        )
        // wall_opening carries one tag - the status node, inside the uiState null-check - and no field tags at all,
        // so the case reaches its numbers by the labels the page prints. Those labels are unique on this page, which
        // is what makes that safe here and not on advanced_design. Its four chip rows are the reason the code chips had
        // to report a selection before this case could be written: the case taps a chip and reads the selection back,
        // and a chip that paints a selection and exposes none would have had the page blamed for the case's mistake.
        "wall_opening" -> PageSpec(
            open = "home_wall_opening", designText = "Calculate",
            resultTag = "wo_result_status",
            labels = listOf(
                "Wall Height (mm)" to "3000",
                "Wall Thickness (mm)" to "200",
                "Wall Length (mm)" to "4000",
                "Opening Offset from Base (mm)" to "900",
                "Opening Width (mm)" to "1200",
                // 1800, not 2100. With the opening at 900 above the base and 2100 high, the top of the opening is the
                // top of a 3000 mm wall: the lintel depth is 3000 - 900 - 2100 = 0 and the page has nothing to design.
                // A case whose fixture leaves no wall over the opening measures the refusal, not the page. At 1800 the
                // lintel is 300 mm and the design is the one this page exists for.
                "Opening Height (mm)" to "1800",
                "fcu (MPa)" to "30",
                "fy (MPa)" to "420",
                "Factored Load Above Opening incl. Self-weight (kN/m)" to "20",
                "Clear Cover (mm)" to "25"
            ),
            // Surface exposure, the ECP exposure class and the durability row: the three the cover check reads. All
            // three default to nothing, and a page whose cover check refuses because the case never chose them is a
            // case that failed, not a page.
            taps = listOf("Interior", "1 - الأول", "شديد الجفاف، رطوبة نسبية أقل من 30% · 20 mm"),
            // The load-basis confirmation is a toggleable row, which exposes a toggle state rather than a selection,
            // so it is tapped by its label's clickable ancestor the way the waffle support case is.
            preDesignTexts = listOf(
                "I confirm the load above is the factored (ultimate) linear load including self-weight"
            ),
            changeLabel = "Opening Width (mm)", changeFrom = "1200", changeTo = "1500",
            // 1200 -> 1500 widens the opening in the same wall: the clear span grows and the lintel depth does not, so
            // the span/depth ratio the page prints has to move. It is the row that cannot stay put under this change,
            // and it is a string resource, so the case can name it and the run can record which way it went.
            changeMustMoveTags = listOf("row_wo_span_depth"),
            // The results section and the two rows this recipe's design always prints. The fixture is built to
            // produce a lintel - a 1800 mm opening in a 3000 mm wall leaves 300 mm of depth, which is the design
            // this page exists for - so both `res.lintel?.let` rows are reached. Not declared: wo_stirrups, which
            // sits behind `takeIf { stirrupSpacingMm > 0.0 }` and is a branch this fixture may not take, and
            // wo_status_fail, which is the refusal banner and only appears when the design fails.
            requiredPageRes = listOf(
                com.civileg.app.R.string.wo_section_results,
                com.civileg.app.R.string.wo_span_depth,
                com.civileg.app.R.string.wo_wall_v_mesh
            ),
            dxfText = "Export DXF",
        )
        else -> throw AssertionError(
            "no artifact case is wired for page '" + id + "': add it to specFor() in PageArtifactTest " +
                "and to the matrix in .github/workflows/page-artifacts.yml"
        )
    }

    /** One page, one artifact set, in the shape the stairs and footing cases established. */
    /**
     * The text a page's canvas drew, for the overlap gate.
     *
     * One recorder, one drain, and every case that draws calls these two: pageCase for the pages it covers, and the
     * bespoke cases that build no PageSpec. A second mechanism would be a second reading of what the canvas did, and
     * the gate would then measure whichever one it happened to be fed.
     *
     * What the first real dump showed, kept here because it is the evidence that these numbers come from the
     * placement and not from the model: retaining_wall wrote 66 lines including "F.S.(O.T.) = 1.48" and a bare
     * "FAIL" - the page's own verdict, at the box the canvas drew it in. A recorder reading a result object could not
     * produce those two lines, because neither is a field the drawing code passes around; both are composed text.
     */
    private class CanvasTextDump(
        val lines: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf()),
        /** The sheet's own boxes, recorded in the same window: the DXF render is a second surface. */
        val sheetLines: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    )

    /**
     * The pages whose screen draws no sheet, and why.
     *
     * Twelve pages export a DXF their screen never draws: the screen draws a Compose preview and the sheet exists only
     * as the file the export button writes. Their boxes file counted zero on every run and was read as a measurement,
     * so each one now says what it is. The reason names the screen and what it composes, because the next reader's
     * question is whether the page changed, and that is answered by opening one file.
     *
     * A page that grows a sheet fails against its own line here rather than quietly keeping it: the run then records
     * the sheet's text and this map is contradicted by it.
     */
    private val sheetSurfaceNone: Map<String, String> = mapOf(
        "flat_slab" to "FlatSlabScreen draws ProfessionalFlatSlabDrawing, a Compose canvas, and exports the sheet from a button; it composes no DxfSheetView",
        "waffle_slab" to "WaffleSlabScreen draws through InteractiveDrawingScreen, a Compose preview, and exports the sheet from a button; it composes no DxfSheetView",
        "steel" to "SteelDesignScreen draws through InteractiveDrawingScreen, a Compose preview, and exports the sheet from a button; it composes no DxfSheetView",
        "hordi_slab" to "HordiSlabScreen draws its own canvas and exports the sheet from a button; it composes no DxfSheetView",
        "post_tensioned" to "PostTensionedScreen draws its own canvas and exports the sheet from a button; it composes no DxfSheetView",
        "strap_footing" to "StrapFootingScreen draws its own canvas and exports the sheet from a button; it composes no DxfSheetView",
        "shear_wall" to "ShearWallScreen draws through ProfessionalShearWallDrawing and exports the sheet from a button; it composes no DxfSheetView",
        "seismic" to "SeismicScreen draws its own canvas and exports the sheet from a button; it composes no DxfSheetView",
        "soil_structure" to "SoilStructureScreen draws its own canvas and exports the sheet from a button; it composes no DxfSheetView",
        "plan2d" to "Plan2DScreen draws its own plan canvas and exports the sheet from a button; it composes no DxfSheetView",
        "frame" to "FrameWorkspaceScreen draws through the frame canvases and exports the sheet from a button; it composes no DxfSheetView",
    )

    /** The pages the contract says owe no drawing, so a silent boxes file is accounted for by the contract itself. */
    private val pagesOwingNoDxf: Set<String> = setOf("wind_load", "concrete_mix", "plan2d_section")

    private fun startCanvasText(): CanvasTextDump? {
        if (!com.civileg.app.BuildConfig.DEBUG) return null
        val dump = CanvasTextDump()
        CanvasTextRecorder.install { x, y, w, h, text ->
            dump.lines.add(
                String.format(java.util.Locale.US, "%.1f %.1f %.1f %.1f %s", x, y, w, h,
                    text.replace("\n", " "))
            )
        }
        // The sheet renderer, recorded beside the canvas: the overlap checker reads a DXF, and the only honest box for
        // a DXF text is the one the sheet drew it in. Installed in the same window as the canvas sink so one case
        // covers both surfaces and neither can be left out by forgetting a second call site.
        SheetTextRecorder.install { x, y, w, h, sheetW, sheetH, text ->
            dump.sheetLines.add(
                String.format(java.util.Locale.US, "%.1f %.1f %.1f %.1f %.2f %.2f %s", x, y, w, h,
                    sheetW, sheetH, text.replace("\n", " "))
            )
        }
        // Each draw pass replaces the one before it, so the boxes of the replaced pass are dropped rather than kept:
        // keeping them wrote two drawings into one file, at two fitted scales, and the overlap gate compared them with
        // each other. The last pass is the sheet on screen, which is the one the gate should read.
        SheetTextRecorder.onPassStart = { dump.sheetLines.clear() }
        return dump
    }

    private fun drainCanvasText(k: SampleKit, id: String, dump: CanvasTextDump?) {
        if (dump == null) return
        // Deduplicated: a canvas redraws, and a repeated pair is the same pair twice rather than a second finding.
        // The counts are the recorder's own, before the dedupe, so the header can be checked against the lines.
        val drawn = synchronized(dump.lines) { dump.lines.distinct() }
        val offered = CanvasTextRecorder.offered
        val written = CanvasTextRecorder.written
        val sinkless = CanvasTextRecorder.sinkless
        val paths = CanvasTextRecorder.paths?.toList() ?: emptyList()
        val missed = CanvasTextRecorder.misses?.toList() ?: emptyList()
        CanvasTextRecorder.reset()
        k.write(
            "10-canvas-text.txt",
            "# the text the canvas drew on " + id + ", x y w h text, in canvas pixels.\n" +
                "# offered=" + offered + " written=" + written + " missed=" + missed.size +
                " sinkless=" + sinkless + " distinct=" + drawn.size + " paths=" + paths.joinToString(",") + "\n" +
                drawn.joinToString("\n") + (if (drawn.isEmpty()) "" else "\n")
        )
        // The dump is checked against itself. Every text offered is either a line or a miss, and every miss is named:
        // a recorder that quietly stopped writing shows up here as a mismatch, and a drawing that genuinely carries
        // no text shows up as zero and zero, which needs no declaration to be honest.
        if (offered != written + missed.size + sinkless) {
            k.failures += "CANVAS TEXT: " + offered + " text(s) were offered on " + id + ", " + written +
                " were written, " + missed.size + " recorded as missed and " + sinkless + " arrived with no sink - " +
                "the dump does not account for " + (offered - written - missed.size - sinkless) +
                ", so the overlap gate would read a file that is missing lines"
        }
        // The two defects the old header could not tell apart: the hook never reached (offered 0) and the hook firing
        // into nothing (sinkless). Both are failures here, and they name different things to go and look at.
        if (sinkless > 0) {
            k.failures += "CANVAS TEXT: " + sinkless + " text(s) reached the recorder on " + id +
                " while no sink was installed - the canvas drew before the case installed the recorder, or the sink " +
                "was reset before it drew, and the dump is missing those lines"
        }
        // offered == 0 is NOT a failure: a drawing made only of lines carries no text, and that is honest at zero
        // without a declaration. The header carries the number so a reader can tell it apart from a hook that was
        // never reached; the case does not judge it.
        // A text the recorder could not measure is a line missing from the dump, which is the quiet pass this row
        // exists to remove: the case fails by name instead of handing the gate a file that cannot see it.
        if (missed.isNotEmpty()) {
            k.failures += "CANVAS TEXT: " + missed.size + " drawn text(s) could not be measured on " + id +
                ", so the overlap gate would read a dump with those lines missing: " + missed.joinToString("; ")
        }
    }

    /**
     * The sheet's boxes, beside the DXF, and the sheet sink's own reset.
     *
     * Called AFTER the dxf step, and the order is the whole point. This used to run inside [drainCanvasText] at the
     * drawing frame, two steps before the page exported its DXF: the file was written while there was no drawing to
     * describe, and SheetTextRecorder.reset() had already set sink = null by the time the export drew a string. Every
     * page shaped that way read offered=0 written=0 beside a DXF holding its text - flat_slab 134 TEXT entities,
     * seismic 122 - while the pages that read 187 and 226 are the ones whose drain happened to run after their export.
     *
     * One writer of 03-drawing-boxes.txt and one reset of this sink, both here. Nothing after the dxf step reads the
     * sheet recorder; if something ever does, it belongs between the export and this call, not after it.
     */
    private fun drainSheetBoxes(k: SampleKit, id: String, dump: CanvasTextDump?) {
        if (dump == null) return
        val sheetDrawn = synchronized(dump.sheetLines) { dump.sheetLines.distinct() }
        val sheetOffered = SheetTextRecorder.offered
        val sheetWritten = SheetTextRecorder.written
        val sheetSinkless = SheetTextRecorder.sinkless
        val sheetMissed = SheetTextRecorder.misses?.toList() ?: emptyList()
        val sheetPaths = SheetTextRecorder.paths?.toList() ?: emptyList()
        SheetTextRecorder.reset()
        val noneWhy = sheetSurfaceNone[id]
        k.write(
            "03-drawing-boxes.txt",
            "# the box the sheet drew each text in on " + id + ", x y w h sheetW sheetH text, in canvas pixels.\n" +
                "# x y w h is what the screen drew, the legibility floor and any shrink-to-fit included. sheetW sheetH\n" +
                "# is the same string at the height the DXF gives it, so a pair can be told from a renderer artefact.\n" +
                com.civileg.app.utils.SheetSurfaceDeclaration.header(
                    sheetOffered, sheetWritten, sheetMissed.size, sheetSinkless, sheetDrawn.size, sheetPaths, noneWhy
                ) +
                sheetDrawn.joinToString("\n") + (if (sheetDrawn.isEmpty()) "" else "\n")
        )
        // The declaration and the run have to agree, and silence is not a declaration: a page that owes a drawing,
        // draws no sheet and says nothing is a page nobody has answered for, not a page that passed.
        com.civileg.app.utils.SheetSurfaceDeclaration
            .verdict(sheetOffered, noneWhy, id !in pagesOwingNoDxf, sheetPaths)
            ?.let { k.failures += "SHEET SURFACE: " + it + " (" + id + ")" }
        if (sheetOffered != sheetWritten + sheetMissed.size + sheetSinkless) {
            k.failures += "SHEET TEXT: offered " + sheetOffered + " but " + sheetWritten + " written, " +
                sheetMissed.size + " missed, " + sheetSinkless + " with no sink - the sheet dump lost a line"
        }
        for (m in sheetMissed) k.failures += "SHEET TEXT: " + m
        // The tie to the drawing this file measured. The export appends it when the DXF lands, and this write replaces
        // the file, so it is written again here from the DXF that is now beside it: one writer of the file, and the
        // checker can still refuse a boxes file that cannot name its drawing.
        val dxfBeside = File(k.out, "03-drawing.dxf")
        if (dxfBeside.isFile) {
            File(k.out, "03-drawing-boxes.txt").appendText("# dxf-sha256 " + sha256Of(dxfBeside) + "\n")
        }
    }

    private fun pageCase(k: SampleKit, id: String, s: PageSpec) {
        // Recorded before the page opens, because the drawing composes as soon as the design lands.
        val canvasText = startCanvasText()
        // The page's first tagged field is the marker that proves the page actually opened. Without it a case that
        // inherits the previous page's screen runs every step below on the wrong page and reports it as a defect in
        // the page it never reached - which is what the beam case did on 26 Dec.
        // The arrival marker: a control that exists only on the page, never on Home or in the hub. The card the case
        // taps carries the page's own title, so the title cannot prove arrival - on Home it is the card, on the page it
        // is the heading - and a marker true on both is worse than no gate at all: it turns a blind gate into a
        // confidently wrong one. A field tag first, because a form page carries one at the top, then the design control
        // the case is going to press anyway.
        val arrivedAt = s.tagged.firstOrNull()?.let { hasTestTag("field_" + it.first) } ?: designMatcher(k, s)
        k.open(s.open, arrivedAt = arrivedAt, headingStringName = s.heading)
        for (sel in s.selects) {
            // Open the menu by the field's label, choose the item by its own name, then read the closed field back.
            // The read-back is what the user sees; the menu item's click is not evidence that the field took it.
            k.tap(k.RId(sel.label) and hasClickAction())
            val item = hasText(sel.en) or hasText(sel.ar)
            k.tap(item)
            if (!k.exists(item)) {
                k.failures += "SELECT: the field for " + sel.label + " does not read '" + sel.en + "' after choosing it" +
                    " on " + id + " - either the menu item did not take or the field is still showing its default"
            }
        }
        for (res in s.tapsRes) {
            // The label comes from the selector's own resource, so a translation or a reworded chip cannot break the
            // case silently, and the read-back below still proves the control took the selection.
            k.tap(k.RId(res) and hasClickAction())
            if (!k.exists(k.RId(res) and isSelected())) {
                k.failures += "SELECTION: the control for " + res + " is not selected after the tap on " + id +
                    " - either the control exposes no selected state or the tap did not take, and the page is on its default"
            }
        }
        for (t in s.taps) {
            // Matched through the locale map, so a case names a label in English and the tap finds it in whichever
            // language the page is drawing in - Arabic is the default on a fresh install.
            k.tap(k.L(t, substring = true) and hasClickAction())
            // The tap is not the selection: read the control back. A chip that exposes no selected state fails here by
            // name rather than leaving the page on a default the case never chose.
            if (!k.exists(k.L(t, substring = true) and isSelected())) {
                k.failures += "SELECTION: '" + t + "' is not selected after the tap on " + id +
                    " - either the control exposes no selected state or the tap did not take, and the page is on its default"
            }
        }
        for ((res, on) in s.preDesignSwitches) {
            // setChecked reads the state and clicks only when it differs; it throws when the label has no toggleable
            // node, so the case stops here rather than designing on a page whose switch never moved.
            k.setChecked(k.RId(res), on)
            val want = if (on) ToggleableState.On else ToggleableState.Off
            val state = runCatching {
                rule.onAllNodes(k.RId(res)).fetchSemanticsNodes()
                    .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.ToggleableState) }
            }.getOrNull()
            if (state != want) {
                k.failures += "PRE-DESIGN SWITCH: the switch for " + res + " should be " + want + " before the design " +
                    "tap on " + id + ", and it reads " + state + " - either the toggle did not take or the control " +
                    "carries no toggleable state, and the page would design with whatever it defaulted to"
            }
        }
        for (tag in s.preDesignTags) {
            // Tagged controls, not labels: a one-word label is not unique across the app's strings, and the kit's
            // English-to-Arabic map resolved "first" to the frame page's "start with the first member", so a case
            // naming a chip by its text can walk the whole page for a node that cannot be on it.
            k.tap(hasTestTag(tag))
            if (!k.exists(hasTestTag(tag) and isSelected())) {
                k.failures += "PRE-DESIGN: the control tagged '" + tag + "' is not selected after the tap on " + id +
                    ", so the page would design with whatever it defaulted to"
            }
        }
        for ((tag, value) in s.tagged) setTaggedField(tag, value)
        for ((label, value) in s.labels) k.setField(label, value)
        for (text in s.preDesignTexts) {
            // The label is not the control: the waffle page puts a RadioButton and its label side by side in a Row,
            // so the clickable node is the label's SIBLING, not an ancestor. Tapping the text itself is a no-op that
            // fails silently, which is how the first two runs of this page blamed the page for the case's mistake.
            val label = k.L(text)
            val sibling = androidx.compose.ui.test.hasAnySibling(label) and hasClickAction()
            val ancestor = hasClickAction() and hasAnyDescendant(label)
            when {
                k.exists(sibling) -> k.tap(sibling)
                k.exists(ancestor) -> k.tap(ancestor)
                // No clickable node at all: say so and stop. Falling back to a tap on the label is a tap that cannot
                // work, and it fails silently - the page simply never designs and the run blames the page.
                else -> {
                    k.failures += "PRE-DESIGN: '" + text + "' has no clickable node, so the page was never asked to " +
                        "design and nothing after this point is evidence about it"
                    return
                }
            }
        }
        for ((label, value) in s.labelsSub) setFieldSub(k, label, value)
        for ((label, index, value) in s.rows) setFieldAt(k, label, index, value)
        for ((showing, option) in s.initialPicks) {
            k.pick(showing, option)
            if (!k.exists(hasText(option, substring = true))) {
                k.failures += "SELECTION: '" + option + "' is not on the page after picking it in " + id +
                    ", so the field kept the value the case did not intend"
            }
        }
        k.hideKeyboard()
        // A page whose steel grade is a picker needs one chosen before Design, or the page refuses to design.
        s.grade?.let { BeamGradePicker.select(rule, it) }

        val design = designMatcher(k, s)
        val beforeDesign = k.screenTexts()
        if (design != null) {
            k.tap(design)
            val moved = k.textChanged(beforeDesign, 120000)
            if (!moved) {
                k.failures += "DESIGN " + (s.design ?: s.designText) +
                    ": the page showed the same text after the design tap within 120s"
            }
            // The result, not the movement: a refusal changes the page's text too - an error line appears - so a case
            // that only checks for movement records a refused design as a design. This is the assertion waffle needed
            // for three runs: the export block is composed only inside result?.let, so its own node is what says a
            // design ran, and its absence is named rather than left as a page that happened to change.
            s.resultTag?.let { tag ->
                // The result is a state the page reaches, not a fact about the instant its text moved: the tap raises a
                // loading flag, so the text changes at once and the design lands after it. Checking the tag once, with
                // no wait, recorded a rendered result as "no result" on the steel page whose own dump carried the card.
                // So wait for the tag - unmerged, the way the frame page waits for frame_results_ready - and when it
                // never comes, say the wait expired: a timeout is not the same finding as a refusal.
                // The tag is a LazyColumn item far below the form on these screens, and the steel screen scrolls its
                // list back to the first item once a design lands, so the node is never composed where the viewport
                // sits at the tap. Walking the page is what the dump already does; the check asks the same question.
                var found = false
                var lastLookup = TagLookup.ABSENT_AFTER_WALK
                val deadline = System.currentTimeMillis() + 180_000
                while (true) {
                    lastLookup = k.lookForTag(tag)
                    if (lastLookup == TagLookup.FOUND) { found = true; break }
                    if (System.currentTimeMillis() >= deadline) break
                    Thread.sleep(1000)
                }
                k.toTop()
                if (!found) {
                    // A harness that could not search the page and a page that produced nothing are different
                    // findings, and they are reported as different findings.
                    k.failures += if (lastLookup == TagLookup.COULD_NOT_SCROLL) {
                        "DESIGN SEARCH: the page on " + id + " could not be scrolled, so the node tagged '" + tag +
                            "' was never searched for beyond the viewport - this is the harness failing to read the " +
                            "page, not the page failing to produce a result"
                    } else {
                        "DESIGN RESULT: no node tagged '" + tag + "' appeared anywhere on the page within 180s of " +
                            "the design tap on " + id + " - the walk scrolled the whole page, so this is not a node " +
                            "that was merely out of sight: the design either was still running at the deadline or " +
                            "never produced a result"
                    }
                }
            }
        } else {
            k.failures += "DESIGN: no design control is declared for this page, so the case could not ask it to design"
        }
        // A heal that ran during this case may have put something else in front of the app: the waffle run of
        // 50793356845 healed an ANR, landed on the unit-selection screen and reported the page red for a page it was
        // never on. So a case that healed proves its identity before anything else, and says "heal" when it cannot.
        if (k.healAttempts > 0) {
            // Asked on the unmerged tree, and asked until the deadline. exists() is one look at the merged tree
            // with no wait: a tag inside a merging parent - a card, which is most of this app's controls - is on
            // screen and invisible to it, and a page that has just designed composes its export row a moment
            // later. Either way the answer "not here" is about the instrument, and it was being reported as the
            // page having changed under the case.
            val byTag = k.waitExistsUnmerged(hasTestTag(s.open))
            val byString = s.requiredPageRes.isNotEmpty() && k.waitExistsUnmerged(
                s.requiredPageRes.map { k.RId(it) }.reduce { a, b -> a or b })
            when {
                byTag || byString -> k.write("00-heal-identity.txt",
                    "heals=" + k.healAttempts + "\nidentity=proven (" + (if (byTag) "open tag " + s.open else "a required string") + ")\n")
                s.requiredPageRes.isEmpty() -> k.write("00-heal-identity.txt",
                    "heals=" + k.healAttempts + "\nidentity=unproven - this page declares no requiredPageRes, so there is " +
                        "no string to prove it by; the case continues and this line says so\n")
                else -> k.failures += "HEAL: the heal recovered " + k.healAttempts + " time(s) on " + id +
                    " and the case is no longer on that page - no '" + s.open + "' tag and none of its required " +
                    "strings are on the screen, after waiting for both on the unmerged tree. This is a heal " +
                    "failure, not a page failure"
            }
        }
        k.dump("01-page")
        k.shot("01-page")
        s.resultsRes?.let { res ->
            // The card is a LazyColumn item below the form, so it is found by scrolling to it, not by exists(): the
            // viewport is back at the top after the design step. A card that never arrives is a failure by name, and
            // the frame is still written so a reader can see what was on screen when it did not.
            k.step("result card") {
                val visible = runCatching { k.waitVisible(k.RId(res)); true }.getOrDefault(false)
                if (!visible) {
                    k.failures += "RESULT CARD: the card marked by string resource " + res + " never became visible on " +
                        id + ", so 02-results is a frame of the form and the page's result was never captured"
                }
                // The frame is taken before the dump, and the order is the whole point: SampleKit.dump() walks
                // the page and ends with toTop(), so a shot taken after it is the top of the form. That is how run
                // 51926507982 wrote a frame of the form under a name that promises the result card.
                k.shot("02-results")
                k.dump("02-results")
                // Back to the top: the change step and every later capture read the form, and a page left at the
                // result card would make the next assertion about a screen that is not there.
                k.toTop()
            }
        }
        requireStrings(k, id, s.requiredStrings, s.requiredReportStrings, places = s.requiredPlaces)
        if (s.requiredPageRes.isNotEmpty()) {
            requireStrings(
                k, id,
                onPage = s.requiredPageRes.map { rule.activity.getString(it) },
                onPageArtifact = s.requiredPageResArtifact
            )
        }
        // The conditional sentences, decided from the design dump and declared for the branch this run took.
        for (b in s.branchSentences) {
            val marker = rule.activity.getString(b.marker)
            val present = k.dumpHas(marker)
            if (present) k.expect(id + " branch marker", marker) else k.expectAbsent(id + " branch marker", marker)
            requireStrings(
                k, id,
                onPage = listOf(rule.activity.getString(if (present) b.owed else b.other)),
                onPageArtifact = b.artifact
            )
        }
        // The callout classification, in the page's own case: a page that prints no count-diameter callout says
        // why here, and the workflow fails the page when it prints none and says nothing.
        s.calloutsNoneWhy?.let {
            k.write(
                "09-callouts.txt",
                "# " + id + " declares that its sheet prints no count-diameter callout, and why.\n" + it + "\n"
            )
        }
        s.scheduleNoneWhy?.let {
            k.write(
                "09-schedule.txt",
                "# " + id + " declares that its sheet prints no bar schedule, and why.\n" + it + "\n"
            )
        }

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

        drainCanvasText(k, id, canvasText)

        // The PDF control comes from PageLabels, the table the sweep already drives every page with: the strap,
        // strip and raft pages export through export_pdf rather than the drawing pages' pdf_report, and a few
        // pages label the button with a literal instead of a resource. Reading the table here is what keeps this
        // case and the sweep from disagreeing about where a page's report button is.
        k.step("pdf") {
            // Steel's eight report buttons live on four tabs and the page opens on the Warehouse tab, so the control
            // the case means is not composed until the case opens the tab that holds it. Asking for it without this is
            // how steel's report step has been failing with "no node on the page matches this control".
            if (id == "steel") {
                // The connections tab's report control is composed only after a connection is designed: the bolt
                // export button sits inside `boltResult != null` (SteelDesignScreen.kt:2236). Opening the tab and
                // waiting for the control was waiting for something the page does not draw until its own Design
                // Connection button is pressed, so the wait expired and the press found nothing. The page was never
                // at fault; the case was reading a tab it had not designed on.
                k.tap(k.R_("steel_connections_tab"))
                k.tap(k.R_("steel_design_connection"))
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
            if (id == "steel") {
                // The drawing control lives on the Structure & BOM tab, subtab Shop Drawing Preview, and it is enabled
                // only when that tab has a warehouse result and the page has a section to draw
                // (SteelDesignScreen.kt:3109). The step used to press on whatever tab the report step left behind -
                // the connections tab - so the control was not composed at all and the failure read "no node matches".
                // The warehouse result is the one the case's own design step produced, so nothing here designs again.
                k.tap(k.R_("steel_structure_tab"))
                k.tap(k.R_("steel_shop_drawing"))
            }
            if (dxfButtonMissing(k, "03-drawing", dxfButton)) return@step
            val attempt = runCatching { exportDxf(k, "03-drawing", dxfButton) }
            val dxf = attempt.getOrNull()
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder within ${lastDxfWaitMs / 1000}s. " +
                    dxfNotIssuedReason(k, "03-drawing", attempt.exceptionOrNull())
            } else {
                val st = DxfSummary.parse(dxf)
                k.write("03-drawing.txt",
                    "file=" + dxf.name + "\nbytes=" + dxf.length() + "\nentities=" + st.entities +
                        "\ntypes=" + st.types.entries.joinToString("|") { it.key + "=" + it.value } +
                        "\nlayers=" + st.layers.joinToString("|") +
                        // The sheet's own extent and the scale it fitted at, from the exporter, on every
                        // path that writes this file: a question about why a sheet landed on one scale rather
                        // than another is answered here rather than by a bound derived from the ladder.
                        "\nextent=" + com.civileg.app.utils.SheetFit.extentText() +
                        "\ndenominator=" + com.civileg.app.utils.SheetFit.denominatorText() +
                        "\nparse_error=" + (st.parseError ?: "none") + "\n"
                )
                if (st.parseError != null || st.entities <= 0) {
                    k.failures += "DXF: the drawing has no readable entities (" + (st.parseError ?: "0 entities") + ")"
                }
            }
        }
        // The sheet boxes belong to the drawing the dxf step just exported, so they are read here and
        // not at the drawing frame above, where the file did not exist yet.
        drainSheetBoxes(k, id, canvasText)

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
            val beforeLines = PageDumpRows.plainLines(beforeDump).toSet()
            // The rows this page declared must move are read from the page itself, by the tag the page puts on the
            // row, before the change and after it. A row read only after the change cannot tell a move from a row
            // that was never on the page, and a row named by the words it prints is a fact about today's locale
            // rather than about the page: DesignResultRow translates its label before drawing it.
            //
            // The read walks the page to each tag, because a row below the fold is not composed until the page
            // reaches it. That leaves the page at the last row it found, and the change is driven by a control that
            // may sit above it - a press on a control the page has scrolled past lands at coordinates the page no
            // longer shows - so the page is walked back to the top before anything is set.
            val taggedBefore = s.changeMustMoveTags.associateWith { k.tagText(it) }
            if (s.changeMustMoveTags.isNotEmpty()) k.toTop()
            if (tag != null) {
                setTaggedField(tag, s.changeTo)
            } else if (label != null) {
                if (s.changeSub) setFieldSub(k, label, s.changeTo) else k.setField(label, s.changeTo)
            } else if (pick != null) {
                k.pick(pick, s.pickOption ?: "")
                if (!k.exists(hasText(s.pickOption ?: "", substring = true))) {
                    k.failures += "SELECTION: '" + s.pickOption + "' is not on the page after picking it in " + id
                }
            }
            k.hideKeyboard()
            k.tap(design)
            // Deliberately asked rather than asserted: this step's own verdict is the diff it writes below (06-input-
            // change.txt), which names every line the page gained, so a page that answered slowly is reported there
            // rather than failing here. That is the one site that keeps the quiet form, and it says why.
            k.textChanged(beforeLines, 120000)
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in beforeLines }
            // Read after the 05 dump, not before it: the walk moves the page, and the dump is the artifact that says
            // what the page showed when the change landed. Then back to the top, for the same reason as the
            // before-read - the steps after this one press controls, and the read leaves the page at a row.
            val taggedAfter = s.changeMustMoveTags.associateWith { k.tagText(it) }
            if (s.changeMustMoveTags.isNotEmpty()) k.toTop()
            val field = tag ?: label ?: pick ?: ""
            // The rows this page declared must move. Read the way the dump is meant to be read: the line under a label
            // is the value that label carries. "Some line changed" is not a test - a page that re-echoed the field it
            // was handed would satisfy it - so each row is recorded as moved, unchanged or absent with both values,
            // and anything but moved is a failure that names the row.
            val rowLines = ArrayList<String>()
            var rowsNamed = 0
            // A row is named either by a resource or by the text the engine prints; both are read the same way.
            val namedRows = s.changeMustMove.mapNotNull { runCatching { rule.activity.getString(it) }.getOrNull() } +
                s.changeMustMoveText
            for (label in namedRows) {
                rowsNamed++
                // The page translates a row's label before drawing it (DesignResultRow -> AdvancedLocale.loc), so a
                // label given here in English is not the sentence on an Arabic page. Both forms are tried, and the
                // answer is the one the page actually printed.
                val was = valueUnderEitherLanguage(beforeDump, label)
                val now = valueUnderEitherLanguage(after, label)
                val state = when {
                    was == null || now == null -> "absent"
                    was != now -> "moved"
                    else -> "unchanged"
                }
                rowLines.add(label + ": " + state + " (before=" + (was ?: "<row not on the page>") +
                    ", after=" + (now ?: "<row not on the page>") + ")")
                if (state != "moved") {
                    k.failures += "INPUT CHANGE: the row '" + label + "' " + state + " when " + field +
                        " went " + s.changeFrom + " -> " + s.changeTo + " (before=" +
                        (was ?: "<row not on the page>") + ", after=" + (now ?: "<row not on the page>") + ")"
                }
            }
            // The rows the page owes only after the change. Read the same way, with the pass being the one state the
            // moved list above cannot express.
            val appearRows = s.changeMustAppear.mapNotNull { runCatching { rule.activity.getString(it) }.getOrNull() }
            for (label in appearRows) {
                rowsNamed++
                val was = valueUnder(beforeDump, label)
                val now = valueUnder(after, label)
                val state = when {
                    was == null && now != null -> "appeared"
                    was == null -> "still absent"
                    else -> "was already on the page"
                }
                rowLines.add(label + ": " + state + " (before=" + (was ?: "<row not on the page>") +
                    ", after=" + (now ?: "<row not on the page>") + ")")
                if (state != "appeared") {
                    k.failures += "INPUT CHANGE: the row '" + label + "' " + state + " when " + field +
                        " went " + s.changeFrom + " -> " + s.changeTo + " (before=" +
                        (was ?: "<row not on the page>") + ", after=" + (now ?: "<row not on the page>") + ")"
                }
            }
            for (tag in s.changeMustMoveTags) {
                rowsNamed++
                val was = taggedBefore[tag]
                val now = taggedAfter[tag]
                val state = when {
                    was == null || now == null -> "absent"
                    was != now -> "moved"
                    else -> "unchanged"
                }
                rowLines.add("row " + tag + ": " + state + " (before=" + (was ?: "<no node with this tag>") +
                    ", after=" + (now ?: "<no node with this tag>") + ")")
                if (state != "moved") {
                    k.failures += "INPUT CHANGE: the row tagged '" + tag + "' " + state + " when " + field +
                        " went " + s.changeFrom + " -> " + s.changeTo + " (before=" +
                        (was ?: "<no node with this tag>") + ", after=" + (now ?: "<no node with this tag>") + ")" +
                        if (state == "absent") " - a tag the page does not draw is a page that stopped promising the" +
                            " row, and a tag it draws with no text is a row that prints nothing" else ""
                }
            }
            if (namedRows.isEmpty() && s.changeMustMoveTags.isEmpty() && s.changeRowsNoneWhy == null) {
                k.failures += "INPUT CHANGE: " + id + " names no row that must move and gives no reason, so its " +
                    "pair would pass on any line changing at all: name the rows in changeMustMove, or say in " +
                    "changeRowsNoneWhy why this page has none"
            }
            k.write("06-input-change.txt",
                "field=" + field + "\nfrom=" + s.changeFrom + "\nto=" + s.changeTo +
                    "\nlines_before=" + beforeLines.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + changed.isNotEmpty() + "\nrows_named=" + rowsNamed +
                    "\nrows_none_why=" + (s.changeRowsNoneWhy ?: "a row is named for this page") +
                    "\n" + (if (rowLines.isEmpty()) "" else rowLines.joinToString("\n") + "\n") +
                    "\n" + changed.joinToString("\n")
            )
            k.shot("07-input-change")
            if (changed.isEmpty()) {
                k.failures += "INPUT CHANGE: " + field + " " + s.changeFrom + " -> " + s.changeTo +
                    " left every visible line of the page unchanged"
            }
        }
    }

    /**
     * The value the page prints beside [label], from a dump.
     *
     * The row model is [PageDumpRows]: a row is the texts at one top, the label is the first of them by left
     * descending, and the value is what follows it. That is the page's geometry on an RTL row, where the label sits at
     * the larger left and its value to the left of it, so "the line under a label" is the row below it - the reading
     * that paired the beam card's bottom reinforcement with the top row's steel in run 51926507982. Null means the
     * label is not on the page at all, which is a different fact from a value that did not move, and the two are
     * reported apart.
     */
    private fun valueUnder(dump: String, label: String): String? = PageDumpRows.rowValue(dump, label)

    /**
     * The value beside [label], trying the label as given and the form the page draws it in.
     *
     * The shared row component passes every label through AdvancedLocale.loc before drawing it, so an English label
     * that has an Arabic translation is printed in Arabic and never appears in the dump as the English sentence a case
     * named. The shear wall's four rows were declared that way and every one read "absent" on a run where the design
     * moved them - the harness reporting its own search text as a page defect.
     */
    private fun valueUnderEitherLanguage(dump: String, label: String): String? =
        valueUnder(dump, label) ?: runCatching {
            com.civileg.app.ui.compose.screens.AdvancedLocale.loc(label)
        }.getOrNull()?.takeIf { it != label }?.let { valueUnder(dump, it) }

    /** The page's design control, whether it is a string resource or a literal label. */
    private fun designMatcher(k: SampleKit, s: PageSpec): SemanticsMatcher? {
        if (s.design != null) return k.R_(s.design)
        val text = s.designText ?: return null
        return k.L(text, substring = true) and hasClickAction()
    }

    /** The field whose label merely contains [label], for a label that carries more than the English text. */
    private fun setFieldSub(k: SampleKit, label: String, value: String) {
        // k.L, not hasText: the app draws one language, and a label given in English has to match the page's own
        // rendering of it. Matching the English text alone is what made this helper invisible on an Arabic page.
        val m = (k.L(label, substring = true) and hasSetTextAction()) or
            (hasSetTextAction() and hasAnyDescendant(k.L(label, substring = true)))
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
        // A field the harness names by position is a field it cannot name: this one is the nth node that matches a
        // label, and on a page that repeats a row the nth is only the right one by luck. So the write is read back
        // and the record says what the box held. A page that tags its rows is typed into by tag and never here.
        val readBack = runCatching {
            rule.onAllNodes(m)[index].fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        }.getOrNull() ?: "<no text>"
        if (readBack != value) {
            k.failures += "FIELD " + label + "[" + index + "]: typed " + value + " and the field reads " + readBack +
                " - this row is named by position because its page tags no field_<id> for it"
        }
    }

    /**
     * Chooses an option in a dropdown the page tags, naming the field by its tag and the option by the text it
     * shows. The field is scrolled to and tapped to open its menu, then the option is clicked by a substring of
     * its label: the zone label carries its ag value, the soil label its class words, the Ct label its
     * coefficient, so a case names the part that identifies the row instead of the whole of it.
     */
    private fun pickTagged(tag: String, option: String) {
        val field = hasTestTag(tag)
        rule.waitUntil(20000) {
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(field) }
            rule.onAllNodes(field).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodes(field)[0].performClick()
        rule.waitForIdle()
        val item = k.L(option, substring = true) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(item).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(item).onLast()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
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

    /**
     * What the field actually holds, read back from the node rather than from the value the case sent.
     *
     * A literal in this file is not a measurement: "from=1500" was written into the record while the page held
     * whatever it opened with, so a reader could not tell a case that moved a field from one that typed into the
     * wrong one. The record prints this, and so does the sentence a failed input change leaves.
     */
    private fun fieldText(id: String): String {
        val tag = hasTestTag("field_" + id)
        // Scrolled to first: a field below the fold is not composed, and reading an uncomposed field would report
        // "<absent>" for a page that has it, which is the same lie in the other direction.
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(tag) }
        rule.waitUntil(20000) { rule.onAllNodes(tag).fetchSemanticsNodes().isNotEmpty() }
        val nodes = rule.onAllNodes(tag).fetchSemanticsNodes()
        if (nodes.isEmpty()) return "<absent>"
        return nodes[0].config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: "<no text>"
    }

    /**
     * What the folders a DXF export writes to held when it was asked, for the message a failed export leaves.
     *
     * "no .dxf file appeared" without the directory's own contents leaves the next reader unable to tell an export that
     * wrote nothing from a lookup that searched the wrong place. The folders are the ones [dxfFiles] searches, in the
     * same order, and each names its files and their sizes.
     */
    private fun dxfFolderReport(): String {
        val documents = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
        return listOf(documents, File(documents, "DXF"), context.getExternalFilesDir(null) ?: context.cacheDir)
            .joinToString("; ") { folder ->
                val files = folder.listFiles().orEmpty().filter { it.extension.equals("dxf", true) }
                folder.absolutePath + " -> " + if (files.isEmpty()) "no .dxf" else files.joinToString(", ") {
                    it.name + " (" + it.length() + " bytes)"
                }
            }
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
     * The window the last DXF export actually waited, in milliseconds. The four call sites print it, so a failed export
     * says how long it waited instead of naming no window at all.
     */
    private var lastDxfWaitMs = 0L

    /** The sha256 of a file, lower-case hex: how a recorded-boxes header names the drawing it measured. */
    private fun sha256Of(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { String.format(java.util.Locale.US, "%02x", it.toInt() and 0xff) }
    }

    /**
     * Taps the page's DXF button and copies the file the app writes, as <name>.dxf.
     *
     * DxfQuickExport writes the file first and then opens the platform share sheet, so the file exists
     * whether or not a share target is there; the sheet is what breaks a test, not the export. Both
     * chooser and send are intercepted so the sheet never takes the foreground, and the foreground is
     * recovered anyway in case a device still shows it.
     */
    private fun exportDxf(k: SampleKit, name: String, button: SemanticsMatcher, waitMs: Long = SampleKit.EXPORT_WINDOW_MS): File? {
        // The boxes file is named after 03-drawing and tied to its sha, so it has to be 03-drawing's own drawing. The
        // screen's sheet is cleared here and the export's text recorded in its place: the DXF adds the paper frame and
        // the title block, which the screen never draws, so the screen's boxes are short of them. On the column sheet
        // of run 52558287392 the file held 62 boxes for a drawing of 70 texts and the eight it missed were the title
        // block. Both calls are needed and neither is enough alone: beginPass clears the file, beginExport lets the
        // exporter write into it.
        //
        // Only for 03-drawing. A page that also exports 09-combined writes a different drawing, and this file is not
        // that drawing's: leaving the guard in place for it keeps the file describing the sheet the checker reads.
        if (name == "03-drawing") {
            SheetTextRecorder.beginPass()
            SheetTextRecorder.beginExport()
        }
        val before = dxfFiles().keys
        val startedAt = System.currentTimeMillis()
        val chooser = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CHOOSER), null, true)
        val send = instrumentation.addMonitor(IntentFilter(Intent.ACTION_SEND), null, true)
        fun newest(): File? = dxfFiles().filterKeys { it !in before }.values
            .filter { it.length() > 100 }.maxByOrNull { it.lastModified() }
        try {
            // One window, pressed once. This used to be two attempts of waitMs / 2 with heal() between them, and
            // heal() presses Back when the app has a tree but no scrollable node - the state a result page is in - so
            // the retry pressed Back while the first DXF was still being written. See SampleKit.EXPORT_WINDOW_MS.
            k.tapClickable(button)
            val deadline = System.currentTimeMillis() + waitMs
            while (System.currentTimeMillis() < deadline) {
                if (newest() != null) {
                    android.os.SystemClock.sleep(1500)
                    lastDxfWaitMs = System.currentTimeMillis() - startedAt
                    val written = newest() ?: return null
                    val copy = File(k.out, name + ".dxf")
                    written.copyTo(copy, overwrite = true)
                    // The sheet's boxes were recorded before this export: the page drains them at its drawing frame
                    // and exports in a later step, so the header that ties them to this drawing goes on here, the one
                    // place holding both the name and the bytes. The checker refuses a boxes file that cannot name
                    // its drawing, and a file left from an earlier run names the wrong one and reads clean against
                    // this sheet - which is the failure this line removes.
                    val boxes = File(k.out, name + "-boxes.txt")
                    if (boxes.isFile) boxes.appendText("# dxf-sha256 " + sha256Of(copy) + "\n")
                    k.settleForeground()
                    return copy
                }
                android.os.SystemClock.sleep(1000)
            }
            lastDxfWaitMs = System.currentTimeMillis() - startedAt
            // Why the file never came, not only that it did not: the exporter logs a failed render or write under the
            // DxfExporter tag, and without this line the bundle carries only "no .dxf appeared" - the state that kept
            // the beam's export row open for days. The tail is taken here, before the next page runs.
            k.write(name + "-dxf-logcat.txt", dxfLogcatTail())
            return null
        } finally {
            instrumentation.removeMonitor(chooser)
            instrumentation.removeMonitor(send)
        }
    }

    /**
     * The log lines an export failure leaves behind.
     *
     * Read the same way the sweep reads it: this process's own tail, plus the exporter tags, because a failure inside
     * the export is logged and never surfaced to the page. "logcat unavailable" is written rather than an empty file,
     * so a bundle that could not read the log says so instead of looking like an export that failed silently.
     */
    private fun dxfLogcatTail(lines: Int = 200): String = runCatching {
        val ia = instrumentation.uiAutomation
        fun sh(cmd: String): String =
            android.os.ParcelFileDescriptor.AutoCloseInputStream(ia.executeShellCommand(cmd))
                .bufferedReader().use { it.readText() }
        val mine = sh("logcat -d --pid=" + android.os.Process.myPid() + " -t $lines")
        val tags = sh("logcat -d -s DxfExporter:V DxfQuickExport:V ExportManager:V TrialQuota:V BeamExportDiag:V")
        (mine.lines().filter { it.contains("civileg") || it.contains("FATAL") || it.contains("Exception") || it.contains("AndroidRuntime") } +
            tags.lines().filter { it.isNotBlank() })
            .takeLast(40).joinToString("\n")
    }.getOrDefault("logcat unavailable")

    private fun pdfPageCount(f: File): Int = runCatching {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { it.pageCount }
        }
    }.getOrDefault(0)

    companion object {
        const val PAGE_ARG = "pageArtifact"
        const val SHA_ARG = SampleKit.SHA_ARG

        /** The artifact a declared sentence is owed by when the case does not name one. */
        const val PAGE_ARTIFACT = "01-page.txt"
        const val REPORT_ARTIFACT = "02-report.txt"
    }

    /**
     * The row the system's Downloads collection holds for [name], or null when it holds none within [waitMs].
     *
     * A file written only into the app's own folders is not a file the engineer can find. This asks the collection
     * his Files app reads, so "the export lands where he can find it" is checked against that, not against the app's
     * own view of its storage.
     */
    private fun awaitPublished(name: String, waitMs: Long): String? {
        val deadline = System.currentTimeMillis() + waitMs
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE
        )
        while (System.currentTimeMillis() < deadline) {
            val found = runCatching {
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?", arrayOf(name), null
                )?.use { c ->
                    if (c.moveToFirst()) (c.getString(1) ?: "") + name + " (" + c.getLong(2) + " bytes)" else null
                }
            }.getOrNull()
            if (found != null) return found
            Thread.sleep(500)
        }
        return null
    }
}
