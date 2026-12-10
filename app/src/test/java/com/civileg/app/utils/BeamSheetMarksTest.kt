package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.BeamBentUpBars
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One mark sequence: the elevation callout, the bar-shape schedule and the takeoff name the same bar with the
 * same number.
 *
 * The collision this pins, on the beam sheet as it stood: the elevation called the bent-up bars 4, the schedule
 * printed them as MARK 5 and printed the internal legs of the four-leg stirrup as 5 INTERNAL LEGS, and the takeoff
 * weighed the legs as mark 4 and the bent-up bars as mark 5. The two bars that carry the beam's shear, the legs
 * and the cranked bars, were the two that swapped, so a reader who took a number off the elevation landed on the
 * other bar in the schedule. The case below carries both at once, which is the only case where a shared number
 * shows.
 *
 * The numbers come from [BeamSteelTakeoff.Marks], and the takeoff is built here the way the engine builds it for
 * this beam: the bottom bars that stay straight are the full bottom layer less the ones that left it
 * (CalculatorEngine passes bottomCount - bentUpCount).
 */
class BeamSheetMarksTest {

    private val cover = BeamSteelTakeoff.SHEET_COVER_MM
    private val bottomCount = 5
    private val bentUpN = 2
    private val legs = 4
    private val sSup = 150.0
    private val sMid = 200.0
    private val zone = 1000.0

    /** Two bent-up bars, shaped as BeamBentUpBars.design returns a designed case. */
    private fun bentUp(n: Int) = BeamBentUpBars.Result(
        status = BeamBentUpBars.Status.DESIGNED,
        bentBars = (1..n).map { i ->
            BeamBentUpBars.BentBar(
                index = i,
                startMm = 500.0 + 100.0 * i,
                midDepthMm = 700.0 + 100.0 * i,
                endMm = 900.0 + 100.0 * i,
                latestStartForFlexureMm = 2400.0
            )
        },
        barDiaMm = 16.0,
        angleDeg = 45.0,
        riseMm = 500.0,
        ends = BeamBentUpBars.BentEnds.BOTH
    )

    private fun sheet(part: BeamSheetPart) = DxfExporter().renderToString(
        ElementDxfDrawings.beamSheet(
            title = "BEAM 250x600",
            widthMm = 250.0, depthMm = 600.0, spanMm = 6000.0, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = bottomCount,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0,
            supportSpacingMm = sSup, midSpacingMm = sMid, supportZoneMm = zone,
            fyMpa = 360.0, fcuMpa = 30.0,
            part = part, stirrupLegs = legs, code = "ECP", bentUp = bentUp(bentUpN)
        )
    )

    /** The texts of the DXF's TEXT entities, in the order the sheet emitted them. */
    private fun texts(dxf: String): List<String> {
        val lines = dxf.lines()
        val out = ArrayList<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "0" && lines[i + 1].trim() == "TEXT") {
                var j = i + 2
                var text: String? = null
                while (j + 1 < lines.size && lines[j].trim() != "0") {
                    if (lines[j].trim() == "1") text = lines[j + 1]
                    j += 2
                }
                if (text != null) out += text
                i = j
            } else {
                i += 2
            }
        }
        return out
    }

    /** The MARK / DIA / CUT LEN / SPACING / COUNT / KG rows of the sheet's bar schedule, in the order drawn. */
    private fun scheduleRows(dxf: String): List<List<String>> {
        val t = texts(dxf)
        val h = t.indexOf("MARK")
        assertTrue("the sheet must print its bar schedule: no MARK header in the drawing", h >= 0)
        assertEquals("the schedule's columns", "MARK/DIA/CUT LEN/SPACING/COUNT/KG", t.subList(h, h + 6).joinToString("/"))
        val rows = ArrayList<List<String>>()
        var i = h + 6
        while (i + 6 <= t.size && t[i] != "TOTAL (PRELIMINARY)") {
            rows += t.subList(i, i + 6)
            i += 6
        }
        assertTrue("the schedule printed no rows", rows.isNotEmpty())
        return rows
    }

    @Test fun theMarksOnTheSheetAreTheMarksInTheTakeoff() {
        val dxf = sheet(BeamSheetPart.ALL)
        val rows = scheduleRows(dxf)
        val marks = rows.map { it[0] }
        assertEquals("one mark, one row: $marks", marks.size, marks.toSet().size)

        val takeoff = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 250.0, depthMm = 600.0, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = bottomCount - bentUpN,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = legs,
            supportSpacingMm = sSup, midSpacingMm = sMid, supportZoneMm = zone,
            code = "ECP", fyMpa = 360.0, fcuMpa = 30.0,
            bentUpCount = bentUpN, bentUpDiaMm = 16.0, bentUpExtraMm = 0.0
        )
        assertEquals(
            "the set of marks on the sheet is the set of marks in the takeoff",
            takeoff.lines.map { it.mark }.toSet(), marks.toSet()
        )
        // The DXF carries a diameter as the AutoCAD code %%c, so the cell reads "%%c16".
        for (l in takeoff.lines) {
            val row = rows.first { it[0] == l.mark }
            assertEquals(
                "mark ${l.mark}: the sheet prints a different bar size than the takeoff weighs",
                l.diameterMm, row[1].removePrefix("%%c").toDouble(), 1e-9
            )
            assertEquals(
                "mark ${l.mark}: the sheet prints a different count than the takeoff weighs",
                l.count.toString(), row[4]
            )
        }
    }

    @Test fun theElevationScheduleNamesTheLegsAsFourAndTheBentBarsAsFive() {
        val t = texts(sheet(BeamSheetPart.ELEVATION))
        val legLines = t.filter { it.contains("INTERNAL LEGS") }
        assertTrue(
            "the internal legs of the four-leg stirrup are mark ${BeamSteelTakeoff.Marks.INTERNAL_LEGS}: $legLines",
            t.any { it.contains("${BeamSteelTakeoff.Marks.INTERNAL_LEGS} INTERNAL LEGS") }
        )
        assertFalse(
            "no line may print the internal legs under the bent-up mark: $legLines",
            t.any { it.contains("${BeamSteelTakeoff.Marks.BENT_UP} INTERNAL LEGS") }
        )
        assertTrue(
            "the bent-up bars are mark ${BeamSteelTakeoff.Marks.BENT_UP}: ${t.filter { it.contains("BENT-UP") }}",
            t.any { it.contains("MARK ${BeamSteelTakeoff.Marks.BENT_UP} - BENT-UP") }
        )
    }
}
