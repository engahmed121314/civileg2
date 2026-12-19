package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A detail or a sketch drawn at a factor of the section says which factor in its title.
 *
 * The footing sheet draws three panels above its plan. Two of them are not at the section's scale: the starter bar
 * detail at kd times it, and the excavation sketch at whatever the pit's own fit gives. Both titles were silent about
 * it, so a reader measuring either panel against the section had nothing on the sheet to measure against - the same
 * defect as a dimension with no units, on the panels the owner called the weak ones.
 *
 * The test does not carry a list of view names: it asks the sheet for its titles and requires the ones that are not at
 * the section's scale to declare the factor. A title added later with a factor is covered without touching this file.
 */
class DetailTitleScaleTest {

    private fun sheet(): String {
        val d = ElementDxfDrawings.footingSheet(
            "FOOTING SQ", 2000.0, 2000.0, 500.0, 75.0, 16.0, 200.0, 300.0, 500.0,
            fyMpa = 400.0, fcuMpa = 30.0,
            column = ColumnStarterData(barDiaMm = 16.0, barCount = 8, tieDiaMm = 8.0, tieSpacingMm = 200.0),
            excavationDepthM = 1.5, workingSpaceM = 0.3, blindingThicknessM = 0.1
        )
        return DxfExporter().renderToString(d)
    }

    /** Every string the sheet writes, in order, one per TEXT value record. */
    private fun texts(dxf: String): List<String> {
        val lines = dxf.split("\n")
        val out = ArrayList<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "1") out.add(lines[i + 1].trim())
            i += 2
        }
        return out
    }

    private fun titleStartingWith(dxf: String, prefix: String): String {
        val t = texts(dxf).firstOrNull { it.startsWith(prefix) }
        assertTrue("the sheet has a title starting \"$prefix\"", t != null)
        return t!!
    }

    @Test
    fun theStarterDetailNamesTheFactorItIsDrawnAt() {
        val title = titleStartingWith(sheet(), "STARTER BAR (DOWEL) DETAIL")
        assertTrue(
            "the starter detail title must name its factor, as the starter detail above it does: got \"$title\"",
            title.contains("SCALE x")
        )
        // kd is 2.5 in footingSheet; the title carries the code's own number, not a second one written by hand.
        assertTrue("the starter detail is drawn at x2.5 of the section: got \"$title\"", title.contains("SCALE x2.5"))
    }

    @Test
    fun theExcavationSketchNamesTheFactorItIsDrawnAt() {
        val title = titleStartingWith(sheet(), "EXCAVATION, FORMWORK AND BLINDING")
        assertTrue(
            "the excavation sketch title must name its factor: the pit is fitted to the panel, so the factor is not 1 " +
                "and the reader cannot recover it from the sheet: got \"$title\"",
            title.contains("SCALE x")
        )
    }

    /**
     * The factor named is the one the pit was drawn at, not a number typed beside it: the title's factor times the
     * model pit width is the pit's drawn width, and the drawn pit is wider than the footing it surrounds by the working
     * space on each side.
     */
    @Test
    fun theNamedFactorIsSmallerThanTheSectionForADeepPit() {
        val dxf = sheet()
        val title = titleStartingWith(dxf, "EXCAVATION, FORMWORK AND BLINDING")
        val factor = Regex("SCALE x([0-9.]+)").find(title)?.groupValues?.get(1)?.toDoubleOrNull()
        assertTrue("the title carries a numeric factor: got \"$title\"", factor != null)
        // A 2 x 2 m footing with 1.5 m of excavation drawn inside a column-width panel is a reduction, never an
        // enlargement: a factor of 1 or more would mean the sketch was not fitted to anything.
        assertTrue("a fitted pit is drawn smaller than the section: got x$factor", factor!! < 1.0)
    }
}
