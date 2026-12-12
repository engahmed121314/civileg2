package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.BeamBarCurtailment
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The curtailed bottom bars reach the sheet and the takeoff, and the sheet says out loud which rule it cannot apply.
 *
 * The case: a 6.00 m 250x600 beam with 5Ø16 bottom bars of which 2 are kept full length and 3 stop 1200 mm from each
 * support axis, so a curtailed bar is 6000 - 2 x 1200 = 3600 mm long. On the sheet as it stood there was no mark for
 * those bars at all, no row for them in the schedule, and the termination note said every bottom bar runs the full
 * length into the supports, which is false the moment a bar is curtailed.
 */
class BeamCurtailmentSheetTest {

    private val cover = BeamSteelTakeoff.SHEET_COVER_MM

    private fun curtailment() = BeamBarCurtailment.Result(
        status = BeamBarCurtailment.Status.CURTAILED,
        barsKeptFullLength = 2,
        barsCurtailed = 3,
        cutFromSupportAxisMm = 1200.0,
        curtailedBarLengthMm = 3600.0,
        extensionMm = 540.0,
        momentAtCutKnM = 60.0,
        maxMomentKnM = 120.0
    )

    private fun sheet(withCurtailment: Boolean) = DxfExporter().renderToString(
        ElementDxfDrawings.beamSheet(
            title = "BEAM HINGED HINGED",
            widthMm = 250.0, depthMm = 600.0, spanMm = 6000.0, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0,
            supportSpacingMm = 150.0, midSpacingMm = 200.0, supportZoneMm = 1000.0,
            fyMpa = 360.0, fcuMpa = 30.0,
            part = BeamSheetPart.ALL, stirrupLegs = 2, code = "ECP",
            curtailment = if (withCurtailment) curtailment() else null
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
        val rows = ArrayList<List<String>>()
        var i = h + 6
        while (i + 6 <= t.size && t[i] != "TOTAL (PRELIMINARY)") {
            rows += t.subList(i, i + 6)
            i += 6
        }
        assertTrue("the schedule printed no rows", rows.isNotEmpty())
        return rows
    }

    @Test fun theCurtailedBarsAreScheduledWithTheirOwnMarkAndTheirOwnLength() {
        val rows = scheduleRows(sheet(true))
        val curtailed = rows.firstOrNull { it[0] == BeamSteelTakeoff.Marks.BOTTOM_CURTAILED }
            ?: error("the schedule must carry the curtailed bars as mark ${BeamSteelTakeoff.Marks.BOTTOM_CURTAILED}: $rows")
        assertEquals("the curtailed bar's cut length", "3600", curtailed[2])
        assertEquals("how many bars are curtailed", "3", curtailed[4])
        val kept = rows.first { it[0] == BeamSteelTakeoff.Marks.BOTTOM }
        assertEquals("how many bars run through", "2", kept[4])
        assertEquals("and the top bars are untouched", "2", rows.first { it[0] == BeamSteelTakeoff.Marks.TOP }[4])
    }

    @Test fun theTakeoffPricesTheCurtailedBarsAndOnlyTheBottomSteelMoves() {
        val curtailed = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 250.0, depthMm = 600.0, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2, stirrupDiaMm = 10.0, stirrupLegs = 2,
            supportSpacingMm = 150.0, midSpacingMm = 200.0, supportZoneMm = 1000.0,
            code = "ECP", fyMpa = 360.0, fcuMpa = 30.0, curtailment = curtailment()
        )
        val full = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 250.0, depthMm = 600.0, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2, stirrupDiaMm = 10.0, stirrupLegs = 2,
            supportSpacingMm = 150.0, midSpacingMm = 200.0, supportZoneMm = 1000.0,
            code = "ECP", fyMpa = 360.0, fcuMpa = 30.0
        )
        val line = curtailed.line(BeamSteelTakeoff.Marks.BOTTOM_CURTAILED)
            ?: error("the takeoff must price the curtailed bars as mark ${BeamSteelTakeoff.Marks.BOTTOM_CURTAILED}")
        assertEquals(3600.0, line.cutMm, 1e-9)
        assertEquals(3, line.count)
        val kept = curtailed.line(BeamSteelTakeoff.Marks.BOTTOM) ?: error("no mark 1 line")
        assertEquals("the bars that stay are the rest of the layer", 2, kept.count)
        val fullBottom = full.line(BeamSteelTakeoff.Marks.BOTTOM) ?: error("no mark 1 line on the uncut takeoff")
        assertEquals("no curtailment means every bar runs through", 5, fullBottom.count)
        assertTrue(
            "the curtailed bottom steel weighs less than five full-length bars",
            curtailed.kg(BeamSteelTakeoff.Marks.BOTTOM) + curtailed.kg(BeamSteelTakeoff.Marks.BOTTOM_CURTAILED) <
                full.kg(BeamSteelTakeoff.Marks.BOTTOM)
        )
        assertEquals(
            "the stirrup steel does not move",
            full.kg(BeamSteelTakeoff.Marks.STIRRUP), curtailed.kg(BeamSteelTakeoff.Marks.STIRRUP), 1e-9
        )
        assertEquals(
            "the top steel does not move",
            full.kg(BeamSteelTakeoff.Marks.TOP), curtailed.kg(BeamSteelTakeoff.Marks.TOP), 1e-9
        )
    }

    @Test fun theSheetSaysWhatItDoesNotDraw() {
        // Wrapped note lines are separate TEXT entities, so the sentences are read joined.
        val all = texts(sheet(true)).joinToString(" ")
        assertTrue(
            "the sheet must say the interior-support rule is not drawn: $all",
            all.contains("Interior-support curtailment at 0.15 L each side")
        )
        assertTrue(
            "and it must print the curtailment it did make: $all",
            all.contains("stop 1200 mm from each support axis")
        )
        assertTrue(
            "the termination note may not claim every bottom bar runs the full length: $all",
            all.contains("2 of the 5 bottom bars run the full length")
        )
        assertFalse(
            "and it may not say all five do: $all",
            all.contains("all 5 bottom bars run the full length")
        )
    }

    @Test fun aBeamWhoseBarsAllRunThroughPrintsNoCurtailedRow() {
        val rows = scheduleRows(sheet(false))
        assertTrue(
            "no curtailed row when the engine curtailed nothing: $rows",
            rows.none { it[0] == BeamSteelTakeoff.Marks.BOTTOM_CURTAILED }
        )
        val all = texts(sheet(false)).joinToString(" ")
        assertTrue(
            "the interior-support line is on every beam sheet: $all",
            all.contains("Interior-support curtailment at 0.15 L each side")
        )
    }
}
