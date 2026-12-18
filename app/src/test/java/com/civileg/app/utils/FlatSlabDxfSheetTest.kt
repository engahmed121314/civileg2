package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.BbsGenerator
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
        for (layer in listOf("REBAR_BOTTOM", "REBAR_TOP")) {
            val xs = barDotCentres(dxf, layer)
            assertTrue("$layer: the sheet draws no bars", xs.size >= 2)
            val sorted = xs.sorted()
            for (i in 1 until sorted.size) {
                val gap = sorted[i] - sorted[i - 1]
                if (gap > widest + 1.0) continue // the boundary between two strips, not a pitch
                assertTrue(
                    "$layer: two bars are ${"%.1f".format(Locale.US, gap)} mm apart, which is none of the pitches the " +
                        "sheet prints (${printed.sorted().joinToString(", ") { "%.0f".format(Locale.US, it) }})",
                    printed.any { kotlin.math.abs(gap - it) <= 1.0 }
                )
            }
        }
    }

    /** The x centres of the rebar circles on one layer, the concentric pair of each dot collapsed to one bar. */
    private fun barDotCentres(dxf: String, layer: String): List<Double> {
        val lines = dxf.split("\n")
        val out = LinkedHashSet<Double>()
        var inCircle = false
        var thisLayer = ""
        var x: Double? = null
        fun flush() {
            val at = x
            if (inCircle && thisLayer.contains(layer) && at != null) out.add(at)
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            if (code == "0") {
                flush()
                inCircle = value == "CIRCLE"
                thisLayer = ""
                x = null
            } else if (inCircle) {
                when (code) {
                    "8" -> thisLayer = value
                    "10" -> x = value.toDoubleOrNull()
                }
            }
            i += 2
        }
        flush()
        return out.toList()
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
}
