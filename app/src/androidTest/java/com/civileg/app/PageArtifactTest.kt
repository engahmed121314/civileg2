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
                else -> pageCase(k, specFor(page))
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

    /** The page's exported PDF: taps the shared report button and records whether the file is readable. */
    private fun pdfStep(k: SampleKit, name: String = "02-report") {
        val pdf = k.export(name, k.R_("pdf_report"))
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
     */
    private fun dxfButtonMissing(k: SampleKit, name: String, button: SemanticsMatcher): Boolean {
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
    private fun manifest(k: SampleKit, extra: List<String> = emptyList()) {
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
        for (line in extra) text.appendLine(line)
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
         * The feature this case exists to exercise, in words, or null when the page has no case that
         * exercises one. The manifest prints it beside the sheet, so a reader can tell what the
         * artifact is evidence for without reading this file.
         */
        val feature: String? = null,
        /** How the manifest reads that feature's value back out of what this run produced. */
        val probe: FeatureProbe? = null
    )

    /**
     * How a page's declared feature is read back out of the artifacts. A probe reads the files this
     * run wrote, never the inputs the case set, so a case where the feature does nothing shows up as
     * a zero in the manifest instead of as a green sheet.
     */
    private enum class FeatureProbe { BEAM_STIRRUP_ZONES, HORDI_DEFLECTION_CHECK }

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
            grade = 420,
            feature = "stirrup zone spacing", probe = FeatureProbe.BEAM_STIRRUP_ZONES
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
        "strap_footing" -> PageSpec(
            open = "home_strap_footing", design = "calculate",
            labels = listOf("fcu (MPa)" to "30", "fy (MPa)" to "420"),
            changeLabel = "fcu (MPa)", changeFrom = "30", changeTo = "35"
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
            changeFrom = "the page default support condition", changeTo = "Simply supported",
            feature = "deemed deflection check", probe = FeatureProbe.HORDI_DEFLECTION_CHECK
        )
        // Left for the first run's dumps: the steel page is seventeen fields with labels split between
        // stringResource and a literal parameter, and the pile page keeps its selectors in read-only
        // dropdowns and its numbers in PileInputField. A read against a real 01-page dump beats a guess.
        "pile" -> PageSpec(open = "home_pile", design = "pile_design_button")
        "steel" -> PageSpec(open = "home_steel", design = "steel_design_warehouse")
        else -> throw AssertionError(
            "no artifact case is wired for page '" + id + "': add it to specFor() in PageArtifactTest " +
                "and to the matrix in .github/workflows/page-artifacts.yml"
        )
    }

    /** One page, one artifact set, in the shape the stairs and footing cases established. */
    private fun pageCase(k: SampleKit, s: PageSpec) {
        k.open(s.open)
        for ((id, value) in s.tagged) setTaggedField(id, value)
        for ((label, value) in s.labels) k.setField(label, value)
        for ((label, value) in s.labelsSub) setFieldSub(k, label, value)
        for ((label, index, value) in s.rows) setFieldAt(k, label, index, value)
        k.hideKeyboard()
        // A page whose steel grade is a picker needs one chosen before Design, or the page refuses to design.
        s.grade?.let { BeamGradePicker.select(rule, it) }

        val design = designMatcher(k, s)
        val driven = s.changeTag != null || s.changeLabel != null || s.pickLabel != null
        var beforeLines: Set<String>? = null
        if (design == null) {
            k.failures += "DESIGN: no design control is declared for this page, so the case could not ask it to design"
        } else if (driven) {
            // The declared input change is applied before anything is captured, so the published set
            // is the case the feature is meant to act on. Capturing first and changing afterwards
            // published the before state as the page of record: the artifact showed the feature off,
            // and the before/after pair was the only evidence it did anything. A page whose feature is
            // switched on by a picked input therefore shipped a sheet that contradicted its own
            // schedule. 04- is the before state and stays for the comparison; 01- onwards is the case.
            val beforeDesign = k.screenTexts()
            k.tap(design)
            val moved = runCatching { k.waitTextChanged(beforeDesign, 120000) }.isSuccess
            if (!moved) {
                k.failures += "DESIGN " + (s.design ?: s.designText) +
                    ": the page showed the same text after the design tap within 120s"
            }
            beforeLines = k.dump("04-before-input-change").lines().filter { it.isNotBlank() }.toSet()
            applyInputChange(k, s)
            k.hideKeyboard()
            designAndWait(k, design)
        } else {
            val beforeDesign = k.screenTexts()
            k.tap(design)
            val moved = runCatching { k.waitTextChanged(beforeDesign, 120000) }.isSuccess
            if (!moved) {
                k.failures += "DESIGN " + (s.design ?: s.designText) +
                    ": the page showed the same text after the design tap within 120s"
            }
        }
        k.dump("01-page")
        k.shot("01-page")

        k.step("drawing frame") {
            // The drawing card sits below the form on every one of these pages, and its own export
            // control is the one text on the card rather than on the form above it.
            k.shotCard("08-drawing", k.RD("drawing_export_dxf_desc"))
        }

        k.step("pdf") { pdfStep(k, "02-report") }

        var dxfFile: File? = null
        k.step("dxf") {
            if (dxfButtonMissing(k, "03-drawing", k.RD("drawing_export_dxf_desc"))) return@step
            val dxf = exportDxf(k, "03-drawing", k.RD("drawing_export_dxf_desc"))
            if (dxf == null) {
                k.failures += "DXF: no .dxf file appeared in the app documents folder"
            } else {
                dxfFile = dxf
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

        k.step("feature") { featureStep(k, s, dxfFile) }

        k.step("input change") {
            val tag = s.changeTag
            val label = s.changeLabel
            val pick = s.pickLabel
            val before = beforeLines
            if (design == null || before == null) {
                k.failures += "INPUT CHANGE: no driven input is declared for this page yet, so the " +
                    "before/after pair was not run. The page's own 01-page dump is what that recipe is " +
                    "written from; leaving the step out would score the page as if it had one."
                return@step
            }
            // The change itself was applied before the capture; this reads the published state back
            // against the 04- dump so the pair still says whether the input moved anything.
            val after = k.dump("05-after-input-change")
            val changed = after.lines().filter { it.isNotBlank() && it !in before }
            val field = tag ?: label ?: pick ?: ""
            k.write("06-input-change.txt",
                "field=" + field + "\nfrom=" + s.changeFrom + "\nto=" + s.changeTo +
                    "\nlines_before=" + before.size + "\nlines_changed=" + changed.size +
                    "\nresponded=" + changed.isNotEmpty() +
                    "\ncapture_order=the change was applied before 01-page, 02-report and 03-drawing\n\n" +
                    changed.joinToString("\n")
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

    /**
     * Prints what the declared feature produced on this run, beside the sheet it produced it on. The
     * value is read back from the artifacts, not from the inputs the case set, so a case that has
     * silently degenerated reads as a zero. A page with no case that exercises anything says so in
     * words rather than publishing the degenerate case as if it were evidence.
     */
    private fun featureStep(k: SampleKit, s: PageSpec, dxf: File?) {
        val name = s.feature
        val value = when (s.probe) {
            FeatureProbe.BEAM_STIRRUP_ZONES -> beamStirrupSpacings(dxf)
            FeatureProbe.HORDI_DEFLECTION_CHECK -> hordiDeflectionCheck(k)
            null -> if (name == null) {
                "no feature declared: this case renders the page and claims no feature, so the sheet is evidence for nothing"
            } else {
                "not computed: the case names " + name + " but nothing reads it back, so this run says nothing about it"
            }
        }
        k.write("09-feature.txt",
            "feature=" + (name ?: "none declared") + "\nvalue=" + value +
                "\nread_from=" + (if (s.probe == null) "nothing: no probe is declared" else "the artifacts this run wrote") + "\n"
        )
        manifest(k, listOf("feature=" + (name ?: "none declared"), "feature_value=" + value))
    }

    /**
     * The stirrup spacing labels the beam drawing carries, read from the DXF's own text entities.
     * BeamStirrupZonesTest puts three zones on the beam, a 144 mm face spacing and a 200 mm mid-span
     * cap, so a drawing that prints one label is a drawing where the feature did nothing, whatever
     * the schedule beside it says.
     */
    private fun beamStirrupSpacings(dxf: File?): String {
        if (dxf == null || !dxf.exists()) return "0 spacing labels: no drawing was exported"
        val lines = dxf.readLines()
        val texts = ArrayList<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "0" && lines[i + 1].trim() == "TEXT") {
                var j = i + 2
                while (j + 1 < lines.size && lines[j].trim() != "0") {
                    if (lines[j].trim() == "1") { texts.add(lines[j + 1].trim()); break }
                    j += 2
                }
            }
            i += 2
        }
        val labels = texts.mapNotNull { t ->
            Regex("@\\s*([0-9]+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
        }.distinct().sorted()
        return if (labels.isEmpty()) {
            "0 spacing labels: the drawing's text entities carry no @ spacing, so the zones did not reach the sheet"
        } else {
            labels.size.toString() + " spacing label(s): " + labels.joinToString(", ") { "@ " + it }
        }
    }

    /**
     * The deemed deflection check's lines on the hordi slab page, read from the page dump. The check
     * does not run until a support condition is chosen, so a case rendered on the page default reads
     * as a zero here.
     */
    private fun hordiDeflectionCheck(k: SampleKit): String {
        val f = File(k.out, "01-page.txt")
        if (!f.exists()) return "0 lines: the page dump was not written"
        val hits = f.readLines().map { it.trim() }.filter { it.contains("eflection") }
        return if (hits.isEmpty()) {
            "0 deflection lines on the page: the deemed check did not run on this case"
        } else {
            hits.size.toString() + " deflection line(s): " + hits.first()
        }
    }

    /** Taps the design control and waits for the page to redraw; the caller decides what a stall means. */
    private fun designAndWait(k: SampleKit, design: SemanticsMatcher) {
        val before = k.screenTexts()
        k.tap(design)
        runCatching { k.waitTextChanged(before, 120000) }
    }

    /** Applies the one input this case changes for the before/after pair. */
    private fun applyInputChange(k: SampleKit, s: PageSpec) {
        val tag = s.changeTag
        val label = s.changeLabel
        val pick = s.pickLabel
        if (tag != null) {
            setTaggedField(tag, s.changeTo)
        } else if (label != null) {
            if (s.changeSub) setFieldSub(k, label, s.changeTo) else k.setField(label, s.changeTo)
        } else if (pick != null) {
            k.pick(pick, s.pickOption ?: "")
        }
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
        return listOf(documents, File(documents, "DXF"), context.cacheDir)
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
