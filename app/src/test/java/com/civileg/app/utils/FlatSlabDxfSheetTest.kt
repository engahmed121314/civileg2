package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.FlatSlabStuds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Flat slab typical-panel DXF sheet: ECP default case, ASCII-only output with the fixed callouts. */
class FlatSlabDxfSheetTest {

    private fun defaultInput() = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    @Test
    fun ecpDefaultSheetContainsFixedCallouts() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })
        File("build/reports/tests/dxf").mkdirs()
        File("build/reports/tests/dxf/flatslab-typical-panel.dxf.txt").writeText(dxf)
        listOf(
            "FLAT SLAB - TYPICAL DESIGNED PANEL (INTERIOR PANEL)",
            "COLUMN STRIP X = 3000", "COLUMN STRIP Y = 3000",
            "C1: 400 x 400",
            // The office's bar-mark grammar: <count> <T><dia>-<spacing>, T their letter for a deformed high-grade bar.
            "CS-X BOT: 22 T10-135", "MS-X BOT: 34 T8-130",
            "CS-Y BOT: 30 T10-100", "MS-Y BOT: 28 T8-105",
            "CS-X TOP: 28 T12-105 (0.30 LN)", "MS-X TOP: 34 T8-130 (0.22 LN)",
            "CS-Y TOP: 30 T14-100 (0.30 LN)", "MS-Y TOP: 28 T8-105 (0.22 LN)",
            // Item 6 of 4-2-2-3 sets the stud extension from the column axes: at least one-sixth
            // of the larger bay, at most one-quarter of the smaller. On this panel the larger bay is 7500, so the
            // floor is 7500/6 = 1250 mm from the axis; the stud lines sit at k x 105 from the column face, so the
            // zone reaches 200 + 105k and ten lines give 200 + 1050 = 1250 exactly. The capacity basis of the same
            // item, concrete alone per Eq 4-46 at d/2 beyond the zone, is met with three lines - that is where the
            // old 48 came from - so the floor, not the capacity, sets this count.
            "PUNCHING STUDS: 240%%c8@105 (SCHEMATIC)",
            // One section per direction, and each shows the steel its cut actually crosses: A-A runs along X, so its dots
            // are the Y-direction bars and the callouts under it are the Y set; B-B runs along Y and carries the X set.
            // The section callouts state the strip their count belongs to, and the middle strip's count is the two bands
            // together - the engine designs it as one width spanning both sides of the column strip.
            "SECTION A-A (Y-DIRECTION BARS)", "SECTION B-B (X-DIRECTION BARS)",
            "BOT: 30 T10-100 (COLUMN STRIP 3000)",
            "BOT: 28 T8-105 (MIDDLE STRIP 3000 BOTH BANDS",
            "BOT: 22 T10-135 (COLUMN STRIP 3000)",
            "BOT: 34 T8-130 (MIDDLE STRIP 4500 BOTH BANDS",
            // This panel used to print a verdict line saying the punching section d/2 beyond the reinforced zone
            // (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14) had not been assessed. That section is built and checked now
            // and carries Vu here (846.1 kN against 1812.8 kN), so the sheet states a verdict. The incomplete-verdict
            // line itself is still exercised below, with a reason that carries its clause.
            "VERDICT: SAFE",
            "NO OPENINGS IN THIS DESIGN. OPENINGS NEAR COLUMNS REQUIRE A PUNCHING RECHECK."
        ).forEach { needle -> assertTrue("missing: $needle", dxf.contains(needle)) }
    }

    /**
     * Every bar row the sheet draws is drawn at the pitch its callout prints.
     *
     * A count can be right while the drawing is impossible. The first run of the section rework drew fourteen T8 bars
     * into 180 mm - 11.9 mm centres - under a callout that printed T8-105, and every count on the sheet was correct:
     * the number was the design's, the extent it was drawn over was not. So the assertion is on the gaps between the
     * circles, not on the counts, and it compares them with the pitches the sheet itself prints rather than with a
     * list kept here. A gap wider than the widest printed pitch is the boundary between two strips, not a pitch.
     */
    @Test
    fun everyDrawnBarRowIsDrawnAtThePitchItsCalloutPrints() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        val printed = Regex("""T\d{1,2}-(\d{1,3})""").findAll(dxf).map { it.groupValues[1].toDouble() }.toSet()
        assertTrue("the sheet printed no bar pitch to check the drawing against", printed.isNotEmpty())
        val widest = printed.max()
        val (polys, _, dots) = readSheetEntities(dxf)
        val bodies = sectionBodies(polys, input)
        assertEquals("the sheet draws ${bodies.size} section bodies, not two", 2, bodies.size)
        for (key in listOf("0_REBAR_BOTTOM", "0_REBAR_TOP")) {
            val layer = OfficeLayers.nameOf(key)
            for (body in bodies) {
                val xs = barCentres(dots, body, key)
                val where = "$layer, the section at y ${"%.0f".format(Locale.US, body.minY)}"
                assertTrue("$where: the sheet draws no bars", xs.size >= 2)
                for (i in 1 until xs.size) {
                    val gap = xs[i] - xs[i - 1]
                    if (gap > widest + 1.0) continue // the boundary between two strips, not a pitch
                    assertTrue(
                        "$where: two bars are ${"%.1f".format(Locale.US, gap)} mm apart, which is none of the pitches " +
                            "the sheet prints (${printed.sorted().joinToString(", ") { "%.0f".format(Locale.US, it) }})",
                        printed.any { kotlin.math.abs(gap - it) <= 1.0 }
                    )
                }
            }
        }
    }

    /**
     * The x centres of one section's bars on one layer, the concentric pair of each dot collapsed to one bar.
     *
     * Two scopes, and both are load-bearing. The layer, because the sheet names its layers by the app's keys and the
     * exporter writes the office's name for each one (OfficeLayers.nameOf), which is what a reader of the exported
     * file sees: a key that stops resolving finds no circle and the caller says so, rather than asserting over an
     * empty list. And the section, because both sections are drawn from the same x origin (FlatSlabDxfSheet.kt:283,
     * secX0) - A-A over lx and B-B over ly, differing only in y - so collecting x across the whole sheet merges them,
     * and interleaving a 105 run with a 130 run from the same origin leaves gaps of exactly 25 mm that no callout
     * prints. Only the y band tells the two sections apart.
     */
    private fun barCentres(dots: List<SheetDot>, body: SheetPoly, layerKey: String): List<Double> {
        val layer = OfficeLayers.nameOf(layerKey)
        return dots.filter {
            it.layer == layer && it.x >= body.minX - 1.0 && it.x <= body.maxX + 1.0 &&
                it.y >= body.minY - 5.0 && it.y <= body.maxY + 5.0
        }.map { it.x }.distinct().sorted()
    }

    /**
     * The two section bodies the sheet draws, in the order A-A then B-B.
     *
     * A section is a slab band on paper: its body is the four-point polyline whose height is the slab thickness and
     * whose length is the span that cut crosses. The plan's own outline is the same four points on the same layer,
     * and only its height tells it apart.
     */
    private fun sectionBodies(polys: List<SheetPoly>, input: FlatSlabInput): List<SheetPoly> =
        listOf(input.lx, input.ly).mapNotNull { span ->
            polys.firstOrNull {
                it.points.size == 4 && it.layer == OfficeLayers.nameOf("SLABS") &&
                    kotlin.math.abs(it.maxY - it.minY - input.slabThickness) <= 1.0 &&
                    kotlin.math.abs(it.maxX - it.minX - span) <= 1.0
            }
        }

    /**
     * A design that carries a not-assessed reason still prints it on the sheet, in the clause's own words and with
     * the clause named. The case is built from the same design so only the verdict line differs: the engine no
     * longer produces this reason for this panel, but the sheet's duty to state what is missing has not gone away.
     */
    @Test
    fun aNotAssessedReasonIsPrintedOnTheSheetWithItsClause() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val reason = "the punching section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Fig 4-14) is not assessed"
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(
                input, res.copy(isSafe = false, notAssessedReason = reason, notAssessedReasonEn = reason),
                "ECP 203-2025", "fcu = 30.0 MPa (cube)"
            )
        )
        // The concrete line, verbatim: the verdict word, then what did not run in the clause's own words. The sheet
        // never prints the phrase that used to label these rows, and never a verdict word on its own. The word
        // is NOT CALCULATED because it says what the reader is holding; INCOMPLETE described the app, not the sheet.
        assertTrue("missing verdict line", dxf.contains("VERDICT: NOT CALCULATED - " + reason))
        assertFalse("the retired label must not appear on a sheet", dxf.contains("NOT ASSESSED"))
    }

    /**
     * The schedule belongs on the sheet, inside the frame: the DXF file, the PDF drawing page and
     * the app's DXF view all render the drawing alone, so a block appended below the border by
     * DxfExporter would sit outside the sheet and never reach the PDF page.
     */
    @Test
    fun scheduleIsDrawnOnTheSheetOnceWhenEntriesAreGiven() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val entries = BbsGenerator.generateFlatSlabBbs(
            "FS1", res, input.lx, input.ly, input.clearCover, input.columnWidth, input.columnDepth,
            input.dropThickness > 0.0, sourceSupported = true
        )
        assertTrue("the ECP schedule must issue rows", entries.isNotEmpty())
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)", entries)
        )
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })
        val total = String.format(Locale.US, "%.2f", entries.sumOf { it.totalWeightKg })
        assertTrue("missing schedule banner", dxf.contains("BAR BENDING SCHEDULE (BBS)"))
        assertTrue("missing schedule total", dxf.contains("TOTAL STEEL WEIGHT = $total kg"))
        assertEquals("schedule must be drawn once, on the sheet", 1, dxf.split("BAR BENDING SCHEDULE (BBS)").size - 1)
    }

    @Test
    fun ecpSheetNamesTheEmpiricalAnalysisAndTheAciSheetIsUnchanged() {
        // The method label is per code. ECP 203 has no "Direct Design Method": its empirical analysis is
        // 6-2-5-5, and that is what the ECP sheet names. The ACI and SBC surfaces keep the enum's own name,
        // character for character, which the assertions on their strings below pin down.
        val input = defaultInput()
        assertEquals("Direct Design Method", DesignMethod.DDM.displayNameFor(DesignCode.ACI))
        assertEquals("Direct Design Method", DesignMethod.DDM.displayNameFor(DesignCode.SBC))
        assertEquals("Equivalent Frame Method", DesignMethod.EFM.displayNameFor(DesignCode.SBC))

        val ecpRes = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val ecpDxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(
                input, ecpRes, "ECP 203-2025", "fcu = 30.0 MPa (cube)",
                methodLabel = input.designMethod.displayNameFor(DesignCode.ECP)
            )
        )
        assertTrue(
            "the ECP sheet must name 6-2-5-5",
            ecpDxf.contains("METHOD: Assumed (empirical) analysis (6-2-5-5); PANEL: Interior Panel")
        )
        assertFalse("the ECP sheet must not print the ACI label", ecpDxf.contains("Direct Design Method"))

        // The ACI path is untouched: the engine note and the sheet line read exactly as they did before.
        val aciRes = CalculationFactory.getFlatSlabDesign(DesignCode.ACI).design(input)
        assertTrue(aciRes.codeNotes.any { it == "Method: Direct Design Method" })
        val aciDxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(
                input, aciRes, "ACI 318-14 from SBC 304-CR-18 text", "f'c = 30.0 MPa (cylinder)",
                methodLabel = input.designMethod.displayNameFor(DesignCode.ACI)
            )
        )
        assertTrue(aciDxf.contains("METHOD: Direct Design Method; PANEL: Interior Panel"))
    }

    /**
     * The section rows are symmetric about their own centre, and each band carries the count its callout prints.
     *
     * The pitch test above proves the dots sit at the printed spacing, and it passed on a drawing whose right-hand band
     * was 85 mm short of its face: every run started at its band's inner edge and the leftover went to the outer end, so
     * the section read 25 mm of cover on the left and 110 on the right, and the strip boundary landed exactly one
     * printed pitch from the last strip bar, which made thirty bars in the column strip read as thirty-one. A count and
     * a pitch can both be right while the row is not the row the design drew. So the assertion is on the ends: the
     * outermost bar sits at the cover the design used, at both faces; the two gaps either side of the column strip are
     * equal; and the dots between each band's edges are the number that band's callout prints.
     */
    @Test
    fun everySectionBarRowIsSymmetricAndCarriesItsCalloutCount() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        val (polys, texts, dots) = readSheetEntities(dxf)
        val barLayers = setOf(OfficeLayers.nameOf("0_REBAR_BOTTOM"), OfficeLayers.nameOf("0_REBAR_TOP"))
        // A-A runs along X, so it crosses the Y strips and is drawn over lx; B-B the other way about.
        val sections = listOf(
            Triple("SECTION A-A (Y-DIRECTION BARS)", input.lx, printedStripWidth(dxf, "COLUMN STRIP Y")),
            Triple("SECTION B-B (X-DIRECTION BARS)", input.ly, printedStripWidth(dxf, "COLUMN STRIP X"))
        )
        val bodies = sectionBodies(polys, input)
        assertEquals("the sheet draws ${bodies.size} section bodies, not two", 2, bodies.size)
        for ((i, section) in sections.withIndex()) {
            val (tag, span, stripWidth) = section
            val body = bodies[i]
            assertEquals("$tag: the body is not $span long", span, body.maxX - body.minX, 1.0)
            val faceL = body.minX
            val faceR = body.maxX
            val y0 = body.minY
            val stub = polys.firstOrNull {
                it.points.size == 4 && it.layer == OfficeLayers.nameOf("COLUMNS") &&
                    kotlin.math.abs(it.maxX - it.minX - input.columnWidth) <= 1.0 &&
                    it.minX >= faceL - 1.0 && it.maxY <= y0 + 1.0 && it.minY >= y0 - 1200.0
            } ?: error("$tag: no column stub under the section")
            val colX = (stub.minX + stub.maxX) / 2.0
            val stripL = colX - stripWidth / 2.0
            val stripR = colX + stripWidth / 2.0
            val rows = barRows(
                dots.filter {
                    it.layer in barLayers && it.x >= faceL - 1.0 && it.x <= faceR + 1.0 &&
                        it.y >= y0 - 5.0 && it.y <= y0 + input.slabThickness + 5.0
                }
            )
            assertEquals("$tag: the section draws ${rows.size} bar rows, not two", 2, rows.size)
            for (row in rows) {
                val xs = row.map { it.x }.distinct().sorted()
                val rowY = row.map { it.y }.average()
                val rowTag = if (rowY > y0 + input.slabThickness / 2.0) "TOP" else "BOT"
                val callouts = texts.filter {
                    it.text.startsWith("$rowTag: ") && kotlin.math.abs(it.y - rowY) <= 1500.0
                }
                val colText = callouts.firstOrNull { it.text.contains("(COLUMN STRIP") }
                    ?: error("$tag $rowTag: no column-strip callout beside the row")
                val midText = callouts.firstOrNull { it.text.contains("(MIDDLE STRIP") }
                    ?: error("$tag $rowTag: no middle-strip callout beside the row")
                val colCount = Regex("""^\w+: (\d+) T\d+-\d+""").find(colText.text)!!.groupValues[1].toInt()
                val colPitch = Regex("""T\d+-(\d+)""").find(colText.text)!!.groupValues[1].toDouble()
                val midPitch = Regex("""T\d+-(\d+)""").find(midText.text)!!.groupValues[1].toDouble()
                val shares = Regex("""BOTH BANDS, (\d+) \+ (\d+)""").find(midText.text)
                    ?: error("$tag $rowTag: the middle-strip callout does not state its two shares: ${midText.text}")
                val shareL = shares.groupValues[1].toInt()
                val shareR = shares.groupValues[2].toInt()

                val left = xs.filter { it < stripL }
                val middle = xs.filter { it > stripL && it < stripR }
                val right = xs.filter { it > stripR }
                assertEquals("$tag $rowTag: the left band draws ${left.size}, not the $shareL its callout prints",
                    shareL, left.size)
                assertEquals("$tag $rowTag: the column strip draws ${middle.size}, not the $colCount its callout prints",
                    colCount, middle.size)
                assertEquals("$tag $rowTag: the right band draws ${right.size}, not the $shareR its callout prints",
                    shareR, right.size)

                assertEquals("$tag $rowTag: the first bar is not at the cover from the left face",
                    input.clearCover, xs.first() - faceL, 0.5)
                assertEquals("$tag $rowTag: the last bar is not at the cover from the right face",
                    input.clearCover, faceR - xs.last(), 0.5)
                val gapLeft = middle.first() - left.last()
                val gapRight = right.first() - middle.last()
                assertEquals(
                    "$tag $rowTag: the gap into the column strip is ${"%.1f".format(Locale.US, gapLeft)} mm on the left " +
                        "and ${"%.1f".format(Locale.US, gapRight)} on the right",
                    gapLeft, gapRight, 0.5
                )
                for ((band, pitch) in listOf(left to midPitch, middle to colPitch, right to midPitch)) {
                    for (i in 1 until band.size) {
                        assertEquals(
                            "$tag $rowTag: two bars are ${"%.1f".format(Locale.US, band[i] - band[i - 1])} mm apart " +
                                "in a row its callout prints at ${"%.0f".format(Locale.US, pitch)}",
                            pitch, band[i] - band[i - 1], 0.5
                        )
                    }
                }
            }
        }
    }

    private data class SheetText(val text: String, val x: Double, val y: Double)

    private data class SheetDot(val x: Double, val y: Double, val layer: String)

    private data class SheetPoly(val layer: String, val points: List<Pair<Double, Double>>) {
        val minX: Double get() = points.minOf { it.first }
        val maxX: Double get() = points.maxOf { it.first }
        val minY: Double get() = points.minOf { it.second }
        val maxY: Double get() = points.maxOf { it.second }
    }

    /** The strip width the plan prints, e.g. "COLUMN STRIP Y = 3000". */
    private fun printedStripWidth(dxf: String, label: String): Double =
        Regex(Regex.escape(label) + """ = (\d+)""").find(dxf)?.groupValues?.get(1)?.toDouble()
            ?: error("the sheet does not print $label")

    /** LWPOLYLINE vertices, TEXT insertions and CIRCLE centres, in one pass over the code/value pairs. */
    private fun readSheetEntities(dxf: String): Triple<List<SheetPoly>, List<SheetText>, List<SheetDot>> {
        val lines = dxf.split("\n")
        val polys = mutableListOf<SheetPoly>()
        val texts = mutableListOf<SheetText>()
        val dots = mutableListOf<SheetDot>()
        var type = ""
        var layer = ""
        var x = 0.0
        var y = 0.0
        var text = ""
        val points = mutableListOf<Pair<Double, Double>>()
        fun flush() {
            when (type) {
                "LWPOLYLINE" -> if (points.isNotEmpty()) polys.add(SheetPoly(layer, points.toList()))
                "CIRCLE" -> dots.add(SheetDot(x, y, layer))
                "TEXT" -> texts.add(SheetText(text, x, y))
            }
            points.clear()
            layer = ""
            x = 0.0
            y = 0.0
            text = ""
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            if (code == "0") {
                flush()
                type = value
            } else {
                when {
                    code == "8" -> layer = value
                    code == "10" -> x = value.toDoubleOrNull() ?: x
                    code == "20" -> {
                        y = value.toDoubleOrNull() ?: y
                        if (type == "LWPOLYLINE") points.add(x to y)
                    }
                    code == "1" && type == "TEXT" -> text = value
                }
            }
            i += 2
        }
        flush()
        return Triple(polys, texts, dots)
    }

    /** Rows of bars: dots whose y agree within a bar radius, because each diameter sits at its own cover + d/2. */
    private fun barRows(dots: List<SheetDot>): List<List<SheetDot>> {
        val rows = mutableListOf<MutableList<SheetDot>>()
        for (dot in dots.sortedBy { it.y }) {
            val last = rows.lastOrNull()
            if (last == null || dot.y - last.last().y > 5.0) rows.add(mutableListOf(dot)) else last.add(dot)
        }
        return rows
    }
    /**
     * The stud note is longer than the sheet is wide. Printed as one string it was 302 characters, the frame had to
     * grow to hold it, and the sheet came out wider than its content. It is wrapped now by the same rule every other
     * note block uses, and the allowance it is wrapped to is the sheet's own width, so a narrow panel gets shorter
     * lines rather than a wider sheet.
     *
     * Measured on the drawing the exporter writes, not on the string: the note lines and the sheet border are read
     * back out of the DXF, and the width of a line is the app's own glyph metric (DxfLayoutLint.GLYPH_WIDTH), which
     * is the metric the sheet notes are budgeted with.
     */
    @Test
    fun theStudNoteIsWrappedToTheSheetWidth() {
        // A panel designs studs when Vu > Vc, and only then is the note printed at all.
        fun studSheet(lx: Double, ly: Double, column: Double, live: Double): Triple<FlatSlabInput, com.civileg.app.domain.FlatSlabResult, String> {
            val input = FlatSlabInput(
                panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
                lx = lx, ly = ly, slabThickness = 250.0,
                dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
                columnWidth = column, columnDepth = column, fcu = 30.0, fy = 400.0,
                liveLoad = live, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
            )
            val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
            assertTrue("this case must design studs, or the note under test is never printed",
                res.punchingReinforcement != null && res.punchingReinforcement!!.bars > 0)
            val dxf = DxfExporter().renderToString(
                FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203", "fcu = 30.0 MPa (cube)")
            )
            return Triple(input, res, dxf)
        }

        // The stud note lines of one sheet, with the border they have to stay inside.
        fun studNote(dxf: String): Pair<List<DxfLayoutLint.TextItem>, Double> {
            val parsed = DxfLayoutLint.parse(dxf)
            val border = parsed.polys
                .filter { it.layer.equals("SHEET", true) && it.closed }
                .maxOfOrNull { it.box.x1 }
                ?: throw AssertionError("the sheet carries no closed SHEET border")
            // The design notes are the text on the note layer at the notes' left margin, top line first.
            val notes = parsed.texts
                .filter { it.layer.equals("TEXT", true) && Math.abs(it.x - 1200.0) < 1.0 && it.y <= 2100.0 }
                .sortedByDescending { it.y }
            val start = notes.indexOfFirst { it.text.startsWith("STUD STEEL IS IN THE TOTAL:") }
            assertTrue("the sheet prints no stud note on a panel that designs studs", start >= 0)
            return notes.drop(start).takeWhile { !it.text.startsWith("VERDICT") } to border
        }

        val (wideInput, wideRes, wideDxf) = studSheet(6000.0, 7500.0, 400.0, 3.0)
        val (narrowInput, narrowRes, narrowDxf) = studSheet(4500.0, 4500.0, 300.0, 12.0)

        for ((input, res, dxf) in listOf(
            Triple(wideInput, wideRes, wideDxf), Triple(narrowInput, narrowRes, narrowDxf)
        )) {
            val (lines, border) = studNote(dxf)
            assertTrue(
                "the stud note is one ${lines.firstOrNull()?.text?.length ?: 0}-character line again: " +
                    "it has to be emitted in wrapped segments",
                lines.size > 1
            )
            lines.forEach { line ->
                assertTrue(
                    "a stud note line ends at x ${line.box.x1} against a border at $border: '${line.text}'",
                    line.box.x1 <= border
                )
            }
            // Wrapping moves the breaks and nothing else: the words are the engine's, in order, unaltered.
            val printed = lines.joinToString(" ") { it.text }.replace("%%c", "\u03c6")
            assertEquals(
                "the wrap changed the note's words",
                FlatSlabStuds.noteEn(res, input.slabThickness, input.clearCover),
                printed
            )
        }

        // The allowance follows the sheet: the narrow panel wraps to a shorter line than the wide one. A fixed count
        // of characters would print the same line on both, which is how the note came to be cut for one panel only.
        val wideLongest = studNote(wideDxf).first.maxOf { it.text.length }
        val narrowLongest = studNote(narrowDxf).first.maxOf { it.text.length }
        assertTrue(
            "the note wraps to $narrowLongest characters on the narrow panel and $wideLongest on the wide one: " +
                "the allowance is not coming from the sheet",
            narrowLongest < wideLongest
        )
    }

    /**
     * No callout leader runs through a label on this sheet.
     *
     * Found by looking at the artifact's own render, not by a counter: in SECTION B-B the middle-strip TOP leader
     * passed through `TOP: 28 T12-105 (COLUMN STRIP 3000)` at the `12-105`, and in A-A the same leader through
     * `30 T14-100 (COLUMN STRIP 3000)`. The cause was placement and not an advance constant: the column-strip label
     * is 3900 mm wide and starts 334 mm to the right of its own anchor, and the middle-strip leader has to climb
     * through that same x range to reach its own label above it, so any leader that stayed inside the section's
     * width crossed it.
     *
     * The check is the repository's own layout lint on the emitted DXF, filtered to crossings of a bar callout
     * label. It is a guard and not a proof: a label moved to the wrong side of its elbow would pass it, and only a
     * render shows that, so the raster from CI is what settles how the sheet looks.
     */
    @Test
    fun `no callout leader crosses a label on the typical panel sheet`() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        val crossings = DxfLayoutLint.lint(dxf).filter { issue ->
            issue.kind == DxfLayoutLint.Kind.LINE_CROSSES_TEXT &&
                (issue.message.contains("'TOP: ") || issue.message.contains("'BOT: "))
        }
        assertTrue(
            "a callout leader crosses a label: " + crossings.size + " case(s)\n" +
                crossings.joinToString("\n") { it.toString() },
            crossings.isEmpty()
        )
    }

    /**
     * No leader runs through a label or a section heading, on either panel.
     *
     * Found by the layout lint on the 4.5 x 4.5 m typical panel: the column-strip TOP leader at
     * 15010,5525 -> 15310,5950 ran through `SECTION B-B (X-DIRECTION BARS)`, and the middle-strip BOT leader at
     * 15775,5525 -> 16275,6171 ran through `BOT: 15 T10-150 (COLUMN STRIP 2250)`. Both are the same shape as the
     * 6.0 x 7.5 m panel's TOP crossings: a label wider than the space to the right of its elbow, and a heading
     * wider than the gap between the section's edge and the leaders that climb over it.
     *
     * Both panels are checked because a placement that clears one and crosses on the other still reads red, and the
     * heading is 4464 mm wide against a 4500 mm section on the smaller panel - it is the panel that decides.
     *
     * The check is the repository's own lint on the emitted DXF, filtered to crossings of a bar callout label or a
     * section heading. It is a guard and not a proof: a heading moved into empty space would pass it and only a
     * render shows how the sheet looks, so the raster from CI is what settles that.
     */
    @Test
    fun `no leader crosses a label or a section heading, on either panel`() {
        listOf(
            "6.0 x 7.5 m" to defaultInput(),
            "4.5 x 4.5 m" to defaultInput().copy(lx = 4500.0, ly = 4500.0)
        ).forEach { (name, input) ->
            val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
            val dxf = DxfExporter().renderToString(
                FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
            )
            val crossings = DxfLayoutLint.lint(dxf).filter { issue ->
                issue.kind == DxfLayoutLint.Kind.LINE_CROSSES_TEXT && (
                    issue.message.contains("'TOP: ") || issue.message.contains("'BOT: ") ||
                        issue.message.contains("'SECTION ")
                    )
            }
            assertTrue(
                name + ": a leader crosses a label or a heading, " + crossings.size + " case(s)\n" +
                    crossings.joinToString("\n") { it.toString() },
                crossings.isEmpty()
            )
        }
    }

    /**
     * A section heading is involved in no layout issue, on either panel size.
     *
     * The heading was drawn on the section's own top row at its left edge, then right-aligned to the left of the
     * section, and both failed for the same reason: that row is occupied. The callout column starts at
     * planX0 + lx + 900 and its widest label runs 4638 mm, ending 228 mm before secX0, while the heading is
     * 4464 mm wide - so it does not fit to the left of the section on any panel. Above the slab it sits between the
     * section's own two TOP callout rows. Below, the gap between the two sections is 1450 mm on the 4.5 m panel with
     * 750 mm of it reserved for their interleaved callouts, so it lands on the lower section's slab. It is now drawn
     * to the right of the section on the same row, where everything else on that row is left of secX0.
     *
     * The assertion is the repository's lint on the emitted DXF, filtered to the issues that name a section tag: a
     * property - nothing touches a heading - and not a count of what one run happened to find.
     */
    @Test
    fun `a section heading is involved in no layout issue on either panel`() {
        val tags = listOf("SECTION A-A", "SECTION B-B")
        for (input in listOf(defaultInput(), defaultInput().copy(lx = 4500.0, ly = 4500.0))) {
            val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
            val dxf = DxfExporter().renderToString(
                FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
            )
            val hits = DxfLayoutLint.lint(dxf).filter { issue -> tags.any { issue.message.contains(it) } }
            assertTrue(
                "a section heading is involved in " + hits.size + " layout issue(s) on " +
                    input.lx.toInt() + " x " + input.ly.toInt() + "\n" + hits.joinToString("\n") { it.toString() },
                hits.isEmpty()
            )
        }
    }
}
