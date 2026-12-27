// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The wall's sheet prints the wall's own bar schedule, not a per-metre take-off.
 *
 * Ahmed's finding (23 Dec): one wall carried two steel quantities. The drawing printed a per-metre shape table,
 * 47.7 kg per metre run, and the report printed the wall's schedule, 443.95 kg for a 6.0 m wall. The two tables
 * disagreed bar by bar, and the per-metre one omitted the base longitudinal bars entirely. His ruling: the stem
 * verticals are on both faces («علي وشين»), so the schedule is right and the sheet was wrong. The sheet now reads
 * the same rows the report prints and the BOQ totals, and its total is that list's own total.
 */
class RetainingWallScheduleSheetTest {

    /** The sheet's own number rule (ElementDxfDrawings.fmt): a whole number prints whole, anything else to one decimal. */
    private fun sheetFmt(v: Double) =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString()
        else String.format(Locale.US, "%.1f", v)

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val wallLengthM = 6.0

    private fun result() = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    /**
     * The DXF writes a diameter as the AutoCAD code %%c, not as the glyph: that is what the file holds, and it is what
     * the viewer decodes back to a diameter sign before it draws the sheet (DxfBitmapRenderer). A test that reads the
     * file's text has to decode it the same way before asking what a reader sees, or it fails on a sheet that prints
     * the diameter correctly - which is what this test did on #2120.
     */
    private fun asTheViewerDrawsIt(dxf: String) = dxf.replace("%%c", "\u00D8").replace("%%C", "\u00D8")

    private fun sheet(
        r: CalculatorEngine.RetainingWallResult,
        schedule: List<ElementDxfDrawings.ScheduledBar>
    ) = DxfExporter().renderToString(
        ElementDxfDrawings.retainingWallSection(
            title = "RETAINING WALL",
            baseWidthMm = r.baseWidth,
            baseThicknessMm = r.baseThicknessMm,
            stemHeightMm = r.height * 1000.0 - r.baseThicknessMm,
            stemThicknessMm = r.stemThickness,
            coverMm = r.coverMm,
            barDiaMm = r.stemReinforcement.diameter.toDouble(),
            barSpacingMm = r.stemReinforcement.spacing,
            stemTopThicknessMm = r.stemTopThicknessMm,
            toeLengthMm = r.toeLengthMm,
            toeBars = ElementDxfDrawings.BarsPerM(r.baseReinforcement.diameter.toDouble(), r.baseReinforcement.numBars),
            heelBars = r.heelReinforcement?.let { ElementDxfDrawings.BarsPerM(it.diameter.toDouble(), it.numBars) },
            distBars = r.stemDistribution?.let { ElementDxfDrawings.BarsPerM(it.diameter.toDouble(), it.numBars) },
            innerStemBars = r.stemInnerMesh?.let { ElementDxfDrawings.BarsPerM(it.diameter.toDouble(), it.numBars) },
            wallSchedule = schedule,
            wallLengthMm = wallLengthM * 1000.0
        )
    )

    @Test
    fun theSheetPrintsEveryScheduledBarAndTheSchedulesOwnTotal() {
        val r = result()
        val rows = BbsGenerator.generateRetainingWallBbs("RW1", r, wallLengthM)
        assertTrue("the schedule must have rows to print", rows.size >= 4)
        val s = asTheViewerDrawsIt(sheet(r, ElementDxfDrawings.scheduledBars(rows)))

        rows.forEach { e ->
            assertTrue("mark ${e.barMark} is missing from the sheet", s.contains(e.barMark))
            assertTrue("bar ${e.barMark} diameter is missing from the sheet", s.contains("\u00D8${e.diameter}"))
            assertTrue("bar ${e.barMark} cut length ${e.totalLengthPerBar} is missing", s.contains(sheetFmt(e.totalLengthPerBar)))
            assertTrue("bar ${e.barMark} count ${e.count} is missing", s.contains(e.count.toString()))
        }
        // The wall sheet prints the schedule's weights to two decimals (a4Notes weightDecimals = 2), so its total reads
        // 443.95 on the wall the report was taken from rather than a rounded 444.0. The test reads the precision the
        // sheet prints: asking for one decimal asks for a string the sheet never writes.
        val total = rows.sumOf { it.totalWeightKg }
        assertTrue(
            "the sheet's total must be the schedule's own total ($total kg)",
            s.contains(String.format(Locale.US, "%.2f", total))
        )
        assertTrue("the panel must be called a schedule", s.contains("BAR SCHEDULE"))
        assertTrue("the caption must state the wall length the schedule is for", s.contains("6000 mm LONG"))
        assertFalse("the per-metre take-off must be gone", s.contains("PER 1 m RUN"))
        assertTrue("the section must say the stem is on both faces", s.contains("EACH FACE (TWO FACES)"))
    }

    @Test
    fun aBarOfTheScheduleIsDrawnAtTheCutLengthTheTablePrints() {
        val rows = BbsGenerator.generateRetainingWallBbs("RW1", result(), wallLengthM)
        val bars = ElementDxfDrawings.scheduledBars(rows)
        assertEquals("one shape per scheduled bar", rows.size, bars.size)
        bars.forEachIndexed { i, b ->
            assertEquals("row $i keeps the schedule's cut length", rows[i].totalLengthPerBar, b.cutMm, 1e-9)
            assertEquals("row $i keeps the schedule's own weight", rows[i].totalWeightKg, b.weightKg, 1e-9)
            assertEquals("row $i keeps the schedule's count", rows[i].count, b.count)
            assertEquals("row $i keeps the schedule's mark", rows[i].barMark, b.mark)
            assertEquals("row $i is drawn as its straight length plus its hook leg", rows[i].lengthA + rows[i].lengthC, b.straightMm + b.hookMm, 1e-9)
        }
    }

    @Test
    fun withoutAScheduleTheSheetIsOnlyAShapeStudyAndSaysSo() {
        val r = result()
        val s = sheet(r, emptyList())
        assertTrue("the shape study keeps its per-metre caption", s.contains("PER 1 m RUN"))
        assertTrue("the shape study must say no schedule was available", s.contains("NO SCHEDULE WAS AVAILABLE"))
        assertFalse("a shape study must not claim to be the wall's schedule", s.contains("BAR SCHEDULE"))
    }

    @Test
    fun theStemSteelStepSaysPerFaceAndGivesTheTwoFaceTotal() {
        val r = result()
        val step = r.calculationSteps.first { it.title == "Stem Steel" }
        val perFace = r.stemReinforcement.area
        assertTrue("the provided area must say it is per face: ${step.formulaWithValues}", step.formulaWithValues.contains("per face"))
        assertTrue(
            "the two-face total must be printed: ${step.formulaWithValues}",
            step.formulaWithValues.contains(String.format(Locale.US, "%.0f", 2.0 * perFace))
        )
        assertTrue("the result line must carry the two-face total: ${step.result}", step.result.contains("two faces"))
        // The ruling changed what the sentence says, not the steel: the per-face layer is still the engine's selection.
        assertTrue("the per-face area must be unchanged", step.formulaWithValues.contains(String.format(Locale.US, "%.0f", perFace)))
    }
}
