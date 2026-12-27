// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.BbsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The office drafting standard, checked against the values the nine ASD element templates store.
 *
 * Every expected number in this file is copied from the extraction of those files
 * (`docs/reference/asd-templates-extracted.md`), so a change to the exporter that moves a colour, a lineweight,
 * a dimension proportion or a schedule column has to disagree with this file first.
 */
class OfficeDrawingStandardTest {

    // ── Layers ────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun bottomReinforcementIsCyanAndTopReinforcementMagenta() {
        val bottom = OfficeLayers.forKey("0_REBAR_BOTTOM")
        val top = OfficeLayers.forKey("0_REBAR_TOP")
        assertNotNull(bottom)
        assertNotNull(top)
        assertEquals("SD-Lower RFT", bottom!!.name)
        assertEquals("bottom reinforcement is cyan (ACI 4)", 4, bottom.color)
        assertEquals("SD-Upper RFT", top!!.name)
        assertEquals("top reinforcement is magenta (ACI 6)", 6, top.color)
        assertEquals("ACAD_ISO02W100", top.linetype)
        assertEquals(0.30, bottom.lineweightMm!!, 1e-9)
        assertEquals(0.30, top.lineweightMm!!, 1e-9)
    }

    @Test
    fun theOfficeWorkingLayersCarryTheirRecordedColourLinetypeAndWeight() {
        val expected = mapOf(
            "AXES" to Triple("SD-Axes", 1, "ACAD_ISO10W100"),
            "COLUMNS" to Triple("SD-Column", 4, "CONTINUOUS"),
            "BEAMS" to Triple("SD-Beam", 2, "CONTINUOUS"),
            "SLABS" to Triple("SD-Slab", 3, "CONTINUOUS"),
            "WALLS" to Triple("Walls", 7, "CONTINUOUS"),
            "HATCH" to Triple("SD-Hatch", 6, "CONTINUOUS")
        )
        expected.forEach { (key, spec) ->
            val layer = OfficeLayers.forKey(key)
            assertNotNull("no office layer for $key", layer)
            assertEquals(key, spec.first, layer!!.name)
            assertEquals(key, spec.second, layer.color)
            assertEquals(key, spec.third, layer.linetype)
        }
        assertEquals(0.09, OfficeLayers.forKey("AXES")!!.lineweightMm!!, 1e-9)
        assertEquals(0.15, OfficeLayers.forKey("SLABS")!!.lineweightMm!!, 1e-9)
        assertEquals(0.30, OfficeLayers.forKey("COLUMNS")!!.lineweightMm!!, 1e-9)
        assertEquals(0.09, OfficeLayers.forKey("HATCH")!!.lineweightMm!!, 1e-9)
    }

    @Test
    fun aKeyTheTemplatesDoNotNameKeepsItsOwnName() {
        // The generic reinforcement key, the dowels and the sheet frame have no office counterpart: mapping them
        // onto a layer with a different meaning would colour or label the steel wrongly.
        assertNull(OfficeLayers.forKey("REBAR"))
        assertNull(OfficeLayers.forKey("0_DOWEL"))
        assertNull(OfficeLayers.forKey("SHEET"))
        assertEquals("REBAR", OfficeLayers.nameOf("REBAR"))
        // Text and dimensions wait for a layout lint that can tell a dimension from a note: the office draws both
        // on SD-Text & Dim, and the lint uses the layer to decide what may sit on a dimension line.
        assertNull(OfficeLayers.forKey("TEXT"))
        assertNull(OfficeLayers.forKey("DIMENSIONS"))
        assertNull(OfficeLayers.forKey("DIMS"))
    }

    @Test
    fun theExporterDefaultStirrupKeyIsTheOfficeStirrupLayer() {
        // addStirrupWithHooks defaults to 0_STIRRUPS_OUTER, so a stirrup drawn without an explicit layer used to
        // land on a name this app invented. The office layer for a stirrup is SD-Stirrups, and that is where it goes.
        val stirrups = OfficeLayers.forKey("0_STIRRUPS_OUTER")
        assertNotNull(stirrups)
        assertEquals("SD-Stirrups", stirrups!!.name)
        assertEquals(OfficeLayers.stirrups, stirrups)
    }

    @Test
    fun aScheduleTheTemplatesDoNotCarryGetsALayerOfItsOwn() {
        // The templates carry no splice layer, and their A-SYMB holds the office's own symbols: a splice mark on
        // A-SYMB would select together with their symbols in their AutoCAD. So the splice schedule gets its own
        // layer instead of borrowing one, and A-SYMB keeps a single meaning.
        val splices = OfficeLayers.forKey("SPLICES")
        assertNotNull(splices)
        assertEquals("SPLICES", splices!!.name)
        assertEquals(OfficeLayers.splices, splices)
        assertTrue("SPLICES must not borrow the office's symbol layer", splices != OfficeLayers.aSymb)
        assertTrue(OfficeLayers.all.any { it.name == "SPLICES" })
        assertEquals("SPLICES", OfficeLayers.nameOf("SPLICES"))
    }

    @Test
    fun everyOfficeLayerInTheFamilyIsListedOnce() {
        val names = OfficeLayers.all.map { it.name }
        assertEquals(names.size, names.distinct().size)
        // The eighteen layers common to all nine files, by their recorded names.
        listOf(
            "SD-Axes", "SD-Column", "SD-Beam", "SD-Slab", "SD-Lower RFT", "SD-Upper RFT", "SD-Hatch",
            "SD-Text & Dim", "SLAB ROUND", "SLAB-XY", "S-RBAR-TEXT", "Axes", "Walls", "A-TEXT", "A-SYMB",
            "04 columns", "04 wall", "04 hatch-col"
        ).forEach { assertTrue("missing $it", names.contains(it)) }
    }

    // ── Linetypes ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theOfficeLinetypesKeepTheirStoredPattern() {
        val dashDot = OfficeLinetypes.isoDashDot
        assertEquals("ACAD_ISO10W100", dashDot.name)
        assertEquals(listOf(12.0, -3.0, 0.0, -3.0), dashDot.pattern)
        assertEquals(4, dashDot.elementCount)
        assertEquals(18.0, dashDot.totalLength, 1e-9)
        val dash = OfficeLinetypes.isoDash
        assertEquals("ACAD_ISO02W100", dash.name)
        assertEquals(listOf(12.0, -3.0), dash.pattern)
        assertEquals(15.0, dash.totalLength, 1e-9)
    }

    // ── Dimension and text styles ─────────────────────────────────────────────────────────────────

    @Test
    fun everyRbctDimStyleGivesTwoPointFiveMillimetresOnPaperAtItsScale() {
        assertEquals(listOf(10, 20, 25, 33, 50), RbctDimStyles.family.map { it.scale })
        RbctDimStyles.family.forEach { dim ->
            assertEquals("RBCT DIM ${dim.scale}", dim.name)
            assertEquals("2.5 mm on paper at 1:${dim.scale}", 2.5, dim.textHeight / dim.scale, 1e-9)
        }
    }

    @Test
    fun theRbctDimFamilyReproducesTheRecordedTable() {
        // dimtxt, dimasz, dimexo, dimexe, dimgap, dimdli, dimcen as the nine files store them.
        val recorded = mapOf(
            10 to doubleArrayOf(25.0, 25.0, 75.0, 1.25, 12.5, 3.5, 25.0),
            20 to doubleArrayOf(50.0, 50.0, 150.0, 2.5, 25.0, 7.0, 50.0),
            25 to doubleArrayOf(62.5, 62.5, 187.5, 3.125, 31.25, 8.75, 62.5),
            33 to doubleArrayOf(82.5, 82.5, 247.5, 4.125, 41.25, 11.55, 82.5),
            50 to doubleArrayOf(125.0, 125.0, 375.0, 6.25, 62.5, 17.5, 125.0)
        )
        recorded.forEach { (scale, v) ->
            val dim = RbctDimStyles.at(scale)
            assertEquals("dimtxt at 1:$scale", v[0], dim.textHeight, 1e-9)
            assertEquals("dimasz at 1:$scale", v[1], dim.arrow, 1e-9)
            assertEquals("dimexo at 1:$scale", v[2], dim.offsetFromOrigin, 1e-9)
            assertEquals("dimexe at 1:$scale", v[3], dim.extensionBeyond, 1e-9)
            assertEquals("dimgap at 1:$scale", v[4], dim.gap, 1e-9)
            assertEquals("dimdli at 1:$scale", v[5], dim.baselineSpacing, 1e-9)
            assertEquals("dimcen at 1:$scale", v[6], dim.centreMark, 1e-9)
        }
    }

    @Test
    fun theWorkingTextStyleIsArial5AtVariableHeightAndRomansIsTheTitleStyle() {
        val standard = OfficeTextStyles.standard
        assertEquals("Standard", standard.name)
        assertEquals("arial_5.ttf", standard.fontFile)
        assertEquals(35.0, standard.height, 1e-9)
        val working = OfficeTextStyles.working
        assertEquals("style1", working.name)
        assertEquals("arial_5.ttf", working.fontFile)
        assertEquals("a fixed height on the working style would override every entity's own", 0.0, working.height, 1e-9)
        assertEquals("style1", OfficeTextStyles.WORKING)
        val romans = OfficeTextStyles.romans
        assertEquals("ROMANS", romans.name)
        assertEquals("romans.shx", romans.fontFile)
        assertEquals(0.8, romans.widthFactor, 1e-9)
    }

    // ── Bar mark grammar ──────────────────────────────────────────────────────────────────────────

    @Test
    fun theGrammarReproducesEveryStringTheTemplatesPrint() {
        // Real strings from the nine files, and the parts each one carries.
        assertEquals("14 T22-01-VL", BarMarkGrammar.format(14, 'T', 22, "01", null, "VL"))
        assertEquals("14 T16-05-VL", BarMarkGrammar.format(14, 'T', 16, "05", null, "VL"))
        assertEquals("28 T12-06-125-B1", BarMarkGrammar.format(28, 'T', 12, "06", "125", "B1"))
        assertEquals("19 T16-01-200-ADD.X", BarMarkGrammar.format(19, 'T', 16, "01", "200", "ADD.X"))
        assertEquals("21 T16-02-ADD.Y", BarMarkGrammar.format(21, 'T', 16, "02", null, "ADD.Y"))
        assertEquals("33 T10-02-100/150-", BarMarkGrammar.format(33, 'T', 10, "02", "100/150", ""))
        assertEquals("T10-04-STR", BarMarkGrammar.format(null, 'T', 10, "04", null, "STR"))
        assertEquals("20 T16-09-DOWEL", BarMarkGrammar.format(20, 'T', 16, "09", null, "DOWEL"))
        // The empty spacing slot the office prints as a double dash.
        assertEquals("20 T16-02--VL", BarMarkGrammar.format(20, 'T', 16, "02", "", "VL"))
    }

    @Test
    fun aPartTheCallerDoesNotHaveIsNotPrinted() {
        // No grade known: the size is the diameter alone, and no letter is invented for it.
        assertEquals("4 16-01-200", BarMarkGrammar.format(4, null, 16, "01", "200", null))
        // No count: the mark starts at the size.
        assertEquals("T12-03-STR", BarMarkGrammar.format(null, 'T', 12, "03", null, "STR"))
        // Nothing but a size.
        assertEquals("T16", BarMarkGrammar.format(null, 'T', 16, null, null, null))
    }

    @Test
    fun theGradeLetterIsTheOfficeLetterForTheBarType() {
        // T is the office's letter for a deformed high-grade bar, Y for a plain round one; it names the bar type,
        // not its strength (their own database writes T with 460 MPa, ECP's high grade is 400/450).
        assertEquals('T', BarMarkGrammar.gradeLetter(400.0))
        assertEquals('T', BarMarkGrammar.gradeLetter(460.0))
        assertEquals('Y', BarMarkGrammar.gradeLetter(250.0))
        // A strength the office has no letter for gets none, and an unknown grade gets none.
        assertNull(BarMarkGrammar.gradeLetter(300.0))
        assertNull(BarMarkGrammar.gradeLetter(0.0))
        assertNull(BarMarkGrammar.gradeLetter(null))
        // Every bar this app draws is a deformed high-grade bar, so the drawings' callouts use T.
        assertEquals('T', BarMarkGrammar.HIGH_YIELD)
    }

    // ── Bar bending schedule ─────────────────────────────────────────────────────────────────────

    @Test
    fun theScheduleColumnsAreTheOfficeColumnOrder() {
        assertEquals(
            listOf(
                "Bar mark", "Size", "Symbol (mm)", "A (mm)", "B (mm)", "C (mm)", "D (mm)",
                "Number in the element", "Number of elements", "total", "Total length (mm)",
                "Unit weight (kg/m)", "Total weight (kg)"
            ),
            OfficeBbs.columns
        )
        assertEquals("Subtotal by steel grade and bar diameter (mm)", OfficeBbs.SUBTOTAL_TITLE)
        assertEquals("Total (kg)", OfficeBbs.TOTAL_LABEL)
    }

    @Test
    fun unitWeightsAreTheValuesWrittenIntoTheTemplates() {
        assertEquals("0.62", OfficeBbs.unitWeightText(10))
        assertEquals("0.89", OfficeBbs.unitWeightText(12))
        assertEquals("1.58", OfficeBbs.unitWeightText(16))
        assertEquals("2.98", OfficeBbs.unitWeightText(22))
        // A diameter the templates do not list keeps the app's own unit weight, the same quantity the four
        // written values are rounded from.
        assertEquals(8.0 * 8.0 * 0.006165, OfficeBbs.unitWeight(8), 1e-9)
    }

    // ── The exported file ────────────────────────────────────────────────────────────────────────

    private fun sampleDxf(): String {
        val drawing = DxfDrawable { ex ->
            ex.addLine2D(0.0, 0.0, 1000.0, 0.0, "0_REBAR_BOTTOM")
            ex.addLine2D(0.0, 200.0, 1000.0, 200.0, "0_REBAR_TOP")
            ex.addText(0.0, 300.0, "NOTE", 40.0, "TEXT")
        }
        return DxfExporter().renderToString(drawing)
    }

    @Test
    fun theExportedFileCarriesTheOfficeLayerWithItsColourLinetypeAndWeight() {
        val dxf = sampleDxf()
        assertTrue(dxf.contains("2\nSD-Lower RFT\n70\n0\n62\n4\n6\nCONTINUOUS\n370\n30\n"))
        assertTrue(dxf.contains("2\nSD-Upper RFT\n70\n0\n62\n6\n6\nACAD_ISO02W100\n370\n30\n"))
        // Every entity is on the office layer, not on the app's own key.
        assertTrue(dxf.contains("\n8\nSD-Lower RFT\n"))
        assertTrue(dxf.contains("\n8\nSD-Upper RFT\n"))
        assertTrue(!dxf.contains("0_REBAR_BOTTOM") && !dxf.contains("0_REBAR_TOP"))
    }

    @Test
    fun theExportedFileDefinesTheOfficeLinetypesStylesAndDimensionStyles() {
        val dxf = sampleDxf()
        assertTrue("ISO dash dot for the axes", dxf.contains("2\nACAD_ISO10W100\n"))
        assertTrue("ISO dash for top reinforcement", dxf.contains("2\nACAD_ISO02W100\n"))
        assertTrue("arial_5.ttf", dxf.contains("3\narial_5.ttf\n"))
        assertTrue("ROMANS for view titles, levels and section marks", dxf.contains("3\nromans.shx\n"))
        assertTrue(dxf.contains("2\nstyle1\n"))
        listOf("RBCT DIM 10", "RBCT DIM 20", "RBCT DIM 25", "RBCT DIM 33", "RBCT DIM 50").forEach {
            assertTrue("missing $it", dxf.contains("2\n$it\n"))
        }
        // RBCT DIM 25: 2.5 mm text at 1:25, scaled by DIMSCALE to 62.5 mm on the model. The record holds
        // the paper values and declares its scale, which is the DIMSTYLE contract: DIMSCALE multiplies every
        // variable that sizes a dimension, so a reader that honours it gets 62.5 mm of text, and one that
        // does not still has the scale in front of it. Baking the scale into the variables and writing
        // DIMSCALE 0, as this record did, reads as 62.5 on the model and scales a second time on a layout.
        val block = dxf.substringAfter("2\nRBCT DIM 25\n").substringBefore("0\nDIMSTYLE")
        assertTrue(block.contains("40\n25\n"))
        assertTrue(block.contains("41\n2.5\n"))
        assertTrue(block.contains("42\n0.125\n"))
        assertTrue(block.contains("43\n0.35\n"))
        assertTrue(block.contains("44\n7.5\n"))
        assertTrue(block.contains("140\n2.5\n"))
        assertTrue(block.contains("147\n1.25\n"))
        assertTrue(block.contains("141\n2.5\n"))
        // The number the sheet is judged by is the product: 2.5 mm of text at 1:25 is 62.5 mm on the model.
        // The raw values above catch a record that drifts; these catch a scale that drifts.
        fun dimValue(code: String): Double = block.substringAfter("\n$code\n").substringBefore("\n").toDouble()
        assertEquals(62.5, dimValue("40") * dimValue("140"), 1e-9)
        assertEquals(62.5, dimValue("40") * dimValue("41"), 1e-9)
        // Green dimension and extension lines, yellow text.
        assertTrue(block.contains("176\n3\n") && block.contains("177\n3\n") && block.contains("178\n2\n"))
    }

    @Test
    fun aViewTitleIsSetInRomansAndANoteStaysInTheWorkingStyle() {
        // The office keeps two styles on its sheets: arial_5.ttf for notes and dimensions, ROMANS for view titles,
        // levels and section marks. The style names the role of the text, so it is chosen at the call site.
        val drawing = DxfDrawable { ex ->
            ex.addViewTitle(0.0, 500.0, "SECTION A-A", 50.0, "TEXT")
            ex.addText(0.0, 400.0, "NOTE", 40.0, "TEXT")
        }
        val dxf = DxfExporter().renderToString(drawing)
        assertTrue("the view title is ROMANS", dxf.contains("1\nSECTION A-A\n50\n0\n7\nROMANS\n"))
        assertTrue("a note stays on the working style", dxf.contains("1\nNOTE\n50\n0\n7\nstyle1\n"))
        assertTrue(
            "a title must not also be written in the working style",
            !dxf.contains("1\nSECTION A-A\n50\n0\n7\nstyle1\n")
        )
    }

    @Test
    fun aLayerTheTemplatesDoNotCarryIsWrittenWithItsOwnName() {
        val drawing = DxfDrawable { ex -> ex.addText(0.0, 0.0, "SPLICE 1", 40.0, "SPLICES") }
        val dxf = DxfExporter().renderToString(drawing)
        assertTrue(dxf.contains("2\nSPLICES\n70\n0\n62\n7\n6\nCONTINUOUS\n370\n-3\n"))
        assertTrue(dxf.contains("\n8\nSPLICES\n"))
    }

    @Test
    fun theExportedScheduleUsesTheOfficeColumnsAndSubtotalTable() {
        val entries = listOf(
            BbsEntry(
                memberMark = "B1", barMark = "01", diameter = 16, shapeCode = 1,
                count = 4, lengthA = 6000.0, totalLengthPerBar = 6300.0, totalWeightKg = 4 * 6300.0 / 1000.0 * (16.0 * 16.0 / 162.0)
            ),
            BbsEntry(
                memberMark = "B1", barMark = "02", diameter = 10, shapeCode = 51,
                count = 20, lengthA = 200.0, lengthB = 500.0, totalLengthPerBar = 1400.0, totalWeightKg = 20 * 1400.0 / 1000.0 * (10.0 * 10.0 / 162.0)
            )
        )
        val drawing = DxfDrawable { ex -> ex.addLine2D(0.0, 0.0, 1000.0, 0.0, "0_REBAR_BOTTOM") }
        val dxf = DxfExporter().renderToString(drawing, entries)

        assertTrue(dxf.contains("BAR BENDING SCHEDULE"))
        OfficeBbs.columns.forEach { assertTrue("missing column $it", dxf.contains(it)) }
        assertTrue(dxf.contains(OfficeBbs.SUBTOTAL_TITLE))
        assertTrue(dxf.contains(OfficeBbs.TOTAL_LABEL))
        assertTrue("unit weight of a 10 mm bar", dxf.contains("0.62"))
        assertTrue("unit weight of a 16 mm bar", dxf.contains("1.58"))
        // The schedule is drawn on the office's reinforcement-tables layer, not on an app key.
        assertTrue(dxf.contains("\n8\nAutoCAD_Structural_Detailing_Reinforcement tables\n"))
        assertTrue(!dxf.contains("0_BBS_TABLE"))
    }
}
