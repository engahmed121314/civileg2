package com.civileg.app.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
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
    data class Page(val id: String, val mode: Mode, val note: String, val sheet: () -> Drawn)

    /** One sheet as it is written: the DXF, and the boxes file the same exporter's placements produce. */
    data class Drawn(val dxf: String, val boxes: String)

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
        // The two flat slab panels, as the page's own page-artifact cases draw them: the defaults the page opens on,
        // and the 4.5 m square the short-panel case sets. They are registered together because the question is a
        // comparison - the four callouts in the gap between SECTION A-A and SECTION B-B are placed from each
        // section's own base, A-A's is planY0 + ly - 1900 and B-B's is fixed at planY0 + 900
        // (FlatSlabDxfSheet.kt:554 and :562), so the pairs converge as ly shrinks and one panel alone says nothing
        // about where they meet. check-sheet-overlaps.py answers it from the two files without an emulator.
        Page(
            "flat_slab", Mode.DIRECT,
            "FlatSlabDxfSheet.typicalPanelSheet on the page's defaults (Lx 6.0 m, Ly 7.5 m, 250 mm, ECP 203) with the " +
                "result ECPFlatSlab().design returns. The viewmodel's buildDxfDrawing() is NOT exercised here, and " +
                "bbsEntries is empty, so the sheet's bar schedule is absent: this is the drawing half without its table.",
            ::flatSlabDefaultSheet
        ),
        Page(
            "flat_slab_short", Mode.DIRECT,
            "The same builder and the same design path on the 4.5 m square panel the flat_slab_short page-artifact " +
                "case sets. Same limits as the entry above: no viewmodel wire, no bar schedule.",
            ::flatSlabShortSheet
        )
    )

    /** The wall-opening sheet: the same builder and the same numbers as WallOpeningDxfDrawingTest. */
    private fun wallOpeningSheet(): Drawn = drawn("wall_opening") { ex -> ex.renderToString(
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
    ) }

    /** The soil-structure sheet: the section, the plan, the pressure diagram and the results rows. */
    private fun soilStructureSheet(): Drawn = drawn("soil_structure") { ex -> ex.renderToString(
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
    ) }

    /**
     * The flat slab sheet at one panel: the design the page runs, then the builder the page draws.
     *
     * The two spans are the only thing that changes between the entries. Everything else is [FlatSlabInput]'s own
     * default, which is what the page opens on, and the code label is the one the viewmodel passes for ECP.
     */
    private fun flatSlabSheet(id: String, lxMm: Double, lyMm: Double): Drawn {
        val input = FlatSlabInput(lx = lxMm, ly = lyMm)
        val res = ECPFlatSlab().design(input)
        return drawn(id) { ex -> ex.renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(
                input = input,
                res = res,
                codeLabel = "ECP 203",
                concreteLabel = "fcu = " + input.fcu + " MPa (cube)"
            )
        ) }
    }

    /** The panel the page opens on: 6.0 x 7.5 m, the sheet the 28 Dec device run drew. */
    private fun flatSlabDefaultSheet(): Drawn = flatSlabSheet("flat_slab", 6000.0, 7500.0)

    /** The short panel: 4.5 m square, where the two callout pairs in the gap are expected to meet. */
    private fun flatSlabShortSheet(): Drawn = flatSlabSheet("flat_slab_short", 4500.0, 4500.0)

    /**
     * One sheet through a fresh exporter, with the boxes file the same exporter's placements produce.
     *
     * A fresh exporter per sheet is what makes the boxes file this sheet's: [DxfExporter] accumulates its placements
     * for its own lifetime, so a shared instance would write every sheet's strings into one file.
     */
    private fun drawn(page: String, render: (DxfExporter) -> String): Drawn {
        val ex = DxfExporter()
        val dxf = render(ex)
        return Drawn(dxf, SheetBoxesFile.of(ex, dxf, page))
    }

    /**
     * Writes every page's sheet under [root], one folder per page, and returns the page ids with the file written.
     *
     * A page whose builder throws is reported with the throw rather than as a page that drew nothing: the two are
     * different findings and the gate's own exit codes keep them apart.
     */
    fun writeAll(root: File): List<Triple<String, File?, String?>> {
        val out = ArrayList<Triple<String, File?, String?>>()
        for (page in pages) {
            val dir = File(root, page.id)
            try {
                val drawn = page.sheet()
                dir.mkdirs()
                val file = File(dir, "03-drawing.dxf")
                file.writeText(drawn.dxf)
                // Beside the drawing, in the format the device path writes: the boxes are the exporter's own
                // placements, and the hash in the header is the DXF above, so a checker can tell which sheet it holds.
                File(dir, "03-drawing-boxes.txt").writeText(drawn.boxes)
                File(dir, "03-drawing-source.txt").writeText(
                    "page=" + page.id + "\n" +
                        "mode=" + page.mode.name + "\n" +
                        "note=" + page.note + "\n" +
                        "bytes=" + drawn.dxf.length + "\n"
                )
                out.add(Triple(page.id, file, null))
            } catch (t: Throwable) {
                out.add(Triple(page.id, null, t.javaClass.simpleName + ": " + (t.message ?: "")))
            }
        }
        return out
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
            if (failed > 0) System.exit(1)
        }
    }
}
