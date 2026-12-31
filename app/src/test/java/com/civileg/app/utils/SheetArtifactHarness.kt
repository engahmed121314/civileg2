package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The drawing a page exports, produced without a device.
 *
 * A page's sheet is a text file and a builder is a plain Kotlin object, so nothing about producing one needs an
 * emulator: this harness renders each registered page's sheet through its builder and writes it to the folder shape
 * the page-artifact gate already reads, `build/page-artifacts/<page>/03-drawing.dxf`. `tools/ci/run-sheet-artifacts.sh`
 * then runs the sheet checkers on that folder.
 *
 * WHAT THIS PROVES, AND WHAT IT DOES NOT. Read this before reading a green run as a finished page:
 *
 *   - It proves the SHEET: the paper, the border, the title block, the scale, the text heights, the margins and
 *     whether any string is stacked on another. Those are the questions check-sheet-paper.py and
 *     check-sheet-overlaps.py answer from the file.
 *   - It does not prove the WIRING. Every entry below says whether it called the builder directly with plain data
 *     ([Mode.DIRECT]) or reached the page's own build path ([Mode.PAGE_PATH]). A sheet that is correct in isolation
 *     and never wired to the page is a defect this row has already shipped once: the seismic page exported no DXF
 *     because nothing called its builder, and no sheet-level check could see that.
 *   - It does not produce 02-report.pdf or 01-page.png, so it cannot answer the glyph question: check-sheet-glyphs.py
 *     is run on the report and the drawing together, and a callout that lost its diameter sign only shows up there.
 *   - The PDF is NOT signable from a script. PdfGenerator is iText and would render on the JVM, but the drawing it
 *     embeds comes from PdfDrawingGenerator through android.graphics Canvas and Bitmap, which Robolectric shadows
 *     rather than renders: a scripted PDF would be the real report with a blank drawing in it. Nobody should sign
 *     that, and nothing here produces it.
 *
 * So: a scripted DXF is not a scripted page. It turns one of the five conditions from a waiting job into a runnable
 * one; the screen, the exported report and the input-change pair still need the device.
 *
 * Adding a page is one line in [pages]. The fixture each entry uses is the one that page's own test or page-artifact
 * case already designs, so the sheet measured here is the sheet those runs will measure.
 */
class SheetArtifactHarness {

    /** How the sheet in this entry was produced. Printed with every verdict, and never inferred from a green run. */
    enum class Mode { DIRECT, PAGE_PATH }

    /**
     * One page's sheet.
     *
     * @param id the page-artifact page id, which is the folder name the gate reads.
     * @param mode [Mode.DIRECT] when this harness called the builder with plain data, [Mode.PAGE_PATH] when it went
     *   through the method the screen calls. A DIRECT entry leaves the page's own wiring to the device run.
     * @param note one line saying what the entry does and does not reach, in the caller's own words.
     * @param sheet the builder call, returning the DXF as text.
     */
    data class Page(val id: String, val mode: Mode, val note: String, val sheet: () -> String)

    /**
     * The pages this harness can draw.
     *
     * The wall-opening fixture is the page-artifact case's own: a 4000 x 3000 wall, a 1200 x 1800 opening 900 above
     * the base, so the lintel over it is 300 mm. The soil-structure fixture is that page's unit-test result: statics
     * pressures, no settlement (NaN, as the engine returns it), no groundwater.
     */
    private val pages: List<Page> = listOf(
        Page(
            "wall_opening", Mode.DIRECT,
            "WallOpeningDxfDrawing.build with the page-artifact case's fixture. The viewmodel's buildDxfDrawing() is " +
                "the wire the screen uses and is NOT exercised here; the device run is what proves it.",
            ::wallOpeningSheet
        ),
        Page(
            "soil_structure", Mode.DIRECT,
            "SoilStructureDxfDrawing.build with a hand-built Result, the same shape as the page's unit test. The " +
                "viewmodel's exportDxf() is NOT exercised here.",
            ::soilStructureSheet
        ),
        Page(
            "footing", Mode.DIRECT,
            "ElementDxfDrawings.footingSheet with the page case's typed inputs (300 x 600 column, fcu 37, fy 360, " +
                "150 kPa, 1260 kN) and a pad stated here rather than computed. The page's own export path is NOT " +
                "exercised: this proves the sheet's layout, and the device run proves the wiring.",
            ::footingSheet
        ),
        Page(
            "strip", Mode.DIRECT,
            "ElementDxfDrawings.stripSheet with a 12 m strip on two 400 mm columns, the thickness and cover the page " +
                "case enters. The page's own export path is NOT exercised here.",
            ::stripSheet
        ),
        Page(
            "raft", Mode.DIRECT,
            "ElementDxfDrawings.raftSheet with a 12 x 9 m raft on two columns and one band per direction. The page's " +
                "own export path is NOT exercised here.",
            ::raftSheet
        ),
        Page(
            "strap_footing", Mode.DIRECT,
            "ElementDxfDrawings.strapFootingSheet with the page case's own columns and spacing. The page's own export " +
                "path is NOT exercised here.",
            ::strapFootingSheet
        )
    )

    /**
     * The pages that owe a sheet and that this harness does not draw, with the reason in the caller's words.
     *
     * A page that is neither registered above nor declared here is a page nobody has answered for: the gate reads the
     * folders that exist, so a page missing from both lists would be measured by nothing and would read exactly like a
     * page whose sheet is clean. [everyPageThatOwesASheetIsRegisteredOrDeclared] is what makes the absence loud, and it
     * is why this list exists rather than a comment saying the coverage is partial.
     *
     * The reason is the honest one: no fixture in this file constructs the page's design result yet, so its sheet is
     * drawn only in the device run. That is a statement of what has not been done, not a claim that the page cannot be
     * added, and it is what a reader needs before trusting a green.
     */
    data class Undrawn(val id: String, val why: String)

    val undrawn: List<Undrawn> = listOf(
        Undrawn("beam", "no fixture here constructs a beam design result yet; the device run draws this sheet"),
        Undrawn("beam_unanswered", "no fixture here constructs the unanswered-input beam state yet"),
        Undrawn("beam_fixed_fixed", "no fixture here constructs a fixed-fixed beam design result yet"),
        Undrawn("beam_fixed_hinged", "no fixture here constructs a fixed-hinged beam design result yet"),
        Undrawn("column", "no fixture here constructs a column design result yet; the device run draws this sheet"),
        Undrawn("slab", "no fixture here constructs a slab design result yet"),
        Undrawn("pile", "no fixture here constructs a pile design result yet"),
        Undrawn("retaining_wall", "no fixture here constructs a retaining wall design result yet"),
        Undrawn("shear_wall", "no fixture here constructs a shear wall design result yet"),
        Undrawn("stairs", "no fixture here constructs a stair design result yet"),
        Undrawn("tank", "no fixture here constructs a tank design result yet"),
        Undrawn("steel", "no fixture here constructs a steel member design result yet"),
        Undrawn("hordi_slab", "no fixture here constructs a hordi slab design result yet"),
        Undrawn("flat_slab", "no fixture here constructs a flat slab design result yet"),
        Undrawn("waffle_slab", "no fixture here constructs a waffle slab design result yet"),
        Undrawn("post_tensioned", "no fixture here constructs a post-tensioned design result yet"),
        Undrawn("seismic", "no fixture here constructs a seismic design result yet"),
        Undrawn("frame", "no fixture here constructs a frame analysis result yet"),
        Undrawn("plan2d", "no fixture here constructs a plan drawing yet"),
        Undrawn("quality_engineer", "no fixture here constructs this page's result yet"),
        Undrawn("advanced_design", "no fixture here constructs this page's result yet")
    )

    /** The wall-opening sheet: the same builder and the same numbers as WallOpeningDxfDrawingTest. */
    private fun wallOpeningSheet(): String = DxfExporter().renderToString(
        WallOpeningDxfDrawing.build(
            title = "WALL OPENING",
            wallLengthMm = 4000.0, wallHeightMm = 3000.0,
            openingWidthMm = 1200.0, openingHeightMm = 1800.0,
            openingFromBaseMm = 900.0, openingOffsetLeftMm = 1400.0,
            openingBarDiaMm = 16.0, openingBarCount = 2,
            verticalBarDiaMm = 12.0, verticalSpacingMm = 200.0,
            sillBarDiaMm = 12.0, sillBarCount = 2,
            lintelDepthMm = 300.0, stirrupDiaMm = 10.0, stirrupSpacingMm = 150.0,
            notes = listOf(
                "LINTEL 300 mm DEEP, STIRRUPS 10 @ 150 mm.",
                "COVER 25 mm.",
                "STATUS: PASS."
            )
        )
    )

    /** The soil-structure sheet: the section, the plan, the pressure diagram and the results rows. */
    private fun soilStructureSheet(): String = DxfExporter().renderToString(
        SoilStructureDxfDrawing.build(
            foundationLengthMm = 3000.0, foundationWidthMm = 2000.0, foundationThicknessMm = 500.0,
            embedmentDepthMm = 1500.0, waterTableDepthM = null,
            result = SoilStructureInteraction.Result(
                bearing = SoilStructureInteraction.BearingResult(
                    maxPressureKpa = 180.0, minPressureKpa = 120.0, averagePressureKpa = 150.0,
                    allowablePressureKpa = 200.0, isSafe = true
                ),
                // What the engine returns: nothing on this page computes a settlement.
                settlement = SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, false),
                stability = SoilStructureInteraction.StabilityResult(2.5, 1.8, 1.1, false),
                maxSoilPressureKpa = 180.0, minSoilPressureKpa = 120.0, isSafe = false,
                bearingChecksPass = true, verdict = "OK"
            ),
            columnWidthMm = 400.0, columnDepthMm = 600.0
        )
    )

    /** The footing sheet: the page case's typed inputs, with the pad they produce stated rather than computed. */
    private fun footingSheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.footingSheet(
            title = "ISOLATED FOOTING",
            widthMm = 2000.0, lengthMm = 2400.0, thicknessMm = 500.0,
            coverMm = 25.0, barDiaMm = 16.0, barSpacingMm = 150.0,
            columnWidthMm = 300.0, columnDepthMm = 600.0,
            fyMpa = 360.0, fcuMpa = 37.0, code = "ECP",
            soilPressureKpa = 150.0, codeLabel = "ECP",
            reviewNotes = listOf(
                "Bearing pressure 148.3 kPa against the 150 kPa allowable: OK",
                "One-way shear at the column face: OK",
                "Punching shear on the interior perimeter: OK"
            )
        )
    )

    /** The strip sheet: a 12 m strip on two 400 mm columns, the thickness and cover the page case enters. */
    private fun stripSheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.stripSheet(
            title = "STRIP FOOTING",
            lengthMm = 12000.0, widthMm = 1000.0, thicknessMm = 700.0, coverMm = 50.0,
            columns = listOf(Triple(3000.0, 400.0, 400.0), Triple(9000.0, 400.0, 400.0)),
            wallThicknessMm = 250.0,
            bottomBar = ElementDxfDrawings.SheetBar(16.0, 32, 200.0),
            topBar = ElementDxfDrawings.SheetBar(12.0, 16, 200.0),
            transverseBar = ElementDxfDrawings.SheetBar(12.0, 24, 200.0),
            notes = listOf(
                "Bearing pressure 142.0 kPa against the 150 kPa allowable: OK",
                "Longitudinal steel is the clause's minimum, not the flexural requirement",
                "Transverse distribution steel runs the full width at the same spacing"
            ),
            fyMpa = 400.0, fcuMpa = 30.0, code = "ECP"
        )
    )

    /** The raft sheet: a 12 x 9 m raft on two columns, one band in each direction. */
    private fun raftSheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.raftSheet(
            title = "RAFT FOUNDATION",
            widthMm = 12000.0, lengthMm = 9000.0, thicknessMm = 600.0, coverMm = 75.0,
            columns = listOf(
                Triple(3000.0, 3000.0, 500.0 to 500.0),
                Triple(9000.0, 6000.0, 500.0 to 500.0)
            ),
            bands = listOf(
                ElementDxfDrawings.RaftBand(
                    "B1", true, 0.0, 3000.0,
                    ElementDxfDrawings.SheetBar(16.0, 40, 200.0),
                    ElementDxfDrawings.SheetBar(12.0, 20, 200.0)
                ),
                ElementDxfDrawings.RaftBand(
                    "B2", false, 0.0, 3000.0,
                    ElementDxfDrawings.SheetBar(16.0, 30, 200.0),
                    ElementDxfDrawings.SheetBar(12.0, 15, 200.0)
                )
            ),
            notes = listOf(
                "Bearing pressure 96.4 kPa against the 150 kPa allowable: OK",
                "Punching shear is checked on the interior perimeter of every column",
                "The raft is rigid for the pressure distribution: the rigidity check is met"
            )
        )
    )

    /** The strap footing sheet: the page case's columns, spacing and cover. */
    private fun strapFootingSheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.strapFootingSheet(
            title = "STRAP FOOTING",
            distanceMm = 4000.0,
            col1WidthMm = 350.0, col1DepthMm = 450.0,
            col2WidthMm = 400.0, col2DepthMm = 500.0,
            pad1 = ElementDxfDrawings.StrapPad(2000.0, 1500.0, 500.0, 12, 16.0, 150.0),
            pad2 = ElementDxfDrawings.StrapPad(1800.0, 1800.0, 500.0, 12, 16.0, 150.0),
            strapWidthMm = 400.0, strapDepthMm = 700.0, coverMm = 75.0,
            topBars = 6, topDiaMm = 18.0, bottomBars = 8, bottomDiaMm = 18.0,
            stirrupDiaMm = 10.0, stirrupSpacingMm = 150.0,
            fyMpa = 420.0, fcuMpa = 28.0, code = "ECP"
        )
    )

    /**
     * Writes every page's sheet under [root], one folder per page, and returns the page ids with the file written.
     *
     * A page whose builder throws is reported with the throw rather than as a page that drew nothing: the two are
     * different findings and the gate's own exit codes keep them apart.
     */
    fun writeAll(root: File): List<Triple<String, File?, String?>> {
        val out = ArrayList<Triple<String, File?, String?>>()
        // What this run did NOT draw, beside what it did: a folder that is absent is otherwise indistinguishable
        // from a page whose sheet is clean, and that is the reading this file exists to prevent.
        root.mkdirs()
        File(root, "00-undrawn.txt").writeText(
            "# pages that owe a sheet and that this harness does not draw, with the reason\n" +
                undrawn.joinToString("") { it.id + " " + it.why + "\n" }
        )
        for (page in pages) {
            val dir = File(root, page.id)
            try {
                val dxf = page.sheet()
                dir.mkdirs()
                val file = File(dir, "03-drawing.dxf")
                file.writeText(dxf)
                File(dir, "03-drawing-source.txt").writeText(
                    "page=" + page.id + "\n" +
                        "mode=" + page.mode.name + "\n" +
                        "note=" + page.note + "\n" +
                        "bytes=" + dxf.length + "\n"
                )
                out.add(Triple(page.id, file, null))
            } catch (t: Throwable) {
                out.add(Triple(page.id, null, t.javaClass.simpleName + ": " + (t.message ?: "")))
            }
        }
        return out
    }

    /**
     * Every page that owes a sheet is either drawn here or declared with a reason.
     *
     * The gate reads the folders that exist, so a page in neither list is measured by nothing and reads exactly like
     * a clean sheet. This is the only place that can tell the difference, because the contract file is what says
     * which pages owe a sheet at all.
     */
    @Test
    fun everyPageThatOwesASheetIsRegisteredOrDeclared() {
        val contract = listOf(
            File("tools/ci/page-artifact-contract.txt"),
            File("../tools/ci/page-artifact-contract.txt"),
            File("../../tools/ci/page-artifact-contract.txt")
        ).firstOrNull { it.isFile }
        assertTrue(
            "the page artifact contract was not found from " + File(".").absolutePath +
                ": without it this guard cannot say which pages owe a sheet, and a guard that cannot read its own" +
                " input must not pass",
            contract != null
        )
        val owing = contract!!.readLines()
            .filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
            .map { it.trim().split(Regex("\\s+")) }
            .filter { it.size > 1 && "03-drawing.dxf" in it.drop(1) }
            .map { it.first() }
        val drawn = pages.map { it.id }.toSet()
        val declared = undrawn.map { it.id }.toSet()
        val both = drawn intersect declared
        assertTrue("a page is both drawn and declared undrawn: " + both.sorted(), both.isEmpty())
        val neither = owing.filter { it !in drawn && it !in declared }
        assertTrue(
            "these pages owe a 03-drawing.dxf and are neither drawn by this harness nor declared undrawn with a" +
                " reason: " + neither.sorted(),
            neither.isEmpty()
        )
        for (u in undrawn) {
            assertTrue("page " + u.id + " is declared undrawn with no reason", u.why.isNotBlank())
        }
    }

    @Test
    fun everyRegisteredPageWritesItsSheet() {
        val root = File(System.getenv("SHEET_ARTIFACT_DIR") ?: "build/page-artifacts")
        val written = writeAll(root)
        for ((id, file, error) in written) {
            assertTrue("page " + id + " produced no sheet: " + error, file != null && file.length() > 0L)
        }
    }

    companion object {
        /**
         * The same work, callable from a plain JVM run (tools/harness/beam-harness.sh) where there is no Gradle and no
         * Android SDK. Prints one line per page: the id, the mode, and the file or the reason there is none.
         */
        @JvmStatic
        fun main(args: Array<String>) {
            val root = File(if (args.isNotEmpty()) args[0] else (System.getenv("SHEET_ARTIFACT_DIR") ?: "build/page-artifacts"))
            val harness = SheetArtifactHarness()
            var failed = 0
            for ((id, file, error) in harness.writeAll(root)) {
                val page = harness.pages.first { it.id == id }
                if (file == null) {
                    failed++
                    println("page=" + id + " mode=" + page.mode.name + " file=none reason=" + error)
                } else {
                    println("page=" + id + " mode=" + page.mode.name + " file=" + file.path + " bytes=" + file.length())
                }
            }
            for (u in harness.undrawn) println("page=" + u.id + " mode=UNDRAWN reason=" + u.why)
            println("drawn=" + harness.pages.size + " undrawn=" + harness.undrawn.size)
            if (failed > 0) System.exit(1)
        }
    }
}
