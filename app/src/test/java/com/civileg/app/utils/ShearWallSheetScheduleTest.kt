package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall's exported sheet carries a bar schedule, and its numbers are the drawing's own.
 *
 * Before this, the sheet had no schedule at all: tools/guards/dxf_bar_schedule.py read the exported DXF, found no
 * MK/DIA/CUT/SPC/NO/KG header, and answered "NOTHING CHECKED - 1 DXF files, none carrying a bar schedule" (exit 2),
 * which is a run that checked nothing and not a pass. The page-artifact gate reads that exit code, so the wall's page
 * could not be complete while its drawing had no schedule to check.
 *
 * The fixture is the page-artifact case's own wall (SPECIAL, 3000 long, 3.0 m storeys, five of them, 200 thick, cover
 * 25, vertical 12 @ 200, horizontal 10 @ 200), so the sheet measured here is the sheet that run exports.
 */
class ShearWallSheetScheduleTest {

    private fun render(heightMm: Double = 15000.0, tieSpacingMm: Double = 0.0, tieDiaMm: Double = 0.0): String =
        DxfExporter().renderToString(
        ElementDxfDrawings.wallElevation(
            title = "SHEAR WALL SPECIAL",
            widthMm = 3000.0, heightMm = heightMm, coverMm = 25.0,
            verticalBarDiaMm = 12.0, verticalSpacingMm = 200.0,
            horizontalBarDiaMm = 10.0, horizontalSpacingMm = 200.0,
            tieSpacingMm = tieSpacingMm, tieDiaMm = tieDiaMm, thicknessMm = 200.0,
            summaryLines = listOf("STATUS: PASS")
        )
    )

    /** Every string the sheet draws as a text entity, in the order the file writes them. */
    private fun texts(dxf: String): List<String> {
        val out = ArrayList<String>()
        val lines = dxf.lines()
        for (i in 0 until lines.size - 1) {
            if (lines[i].trim() == "1") out.add(lines[i + 1].trim())
        }
        return out
    }

    /** True when [sub] appears in [all] as consecutive entries: how a schedule row reads, whatever else the cell holds. */
    private fun containsRun(all: List<String>, sub: List<String>): Boolean =
        (0..(all.size - sub.size)).any { i -> all.subList(i, i + sub.size) == sub }

    @Test
    fun the_sheet_carries_a_bar_schedule_with_one_row_per_drawn_run() {
        val drawn = texts(render())
        val head = drawn.indexOf("MK")
        assertTrue("the sheet prints no bar schedule: no MK header among its texts", head >= 0)
        assertEquals(listOf("MK", "DIA", "CUT", "SPC", "NO", "KG"), drawn.subList(head, head + 6))
        // The two runs the elevation draws, in mark order, with the counts SheetBarCallout.runCount returns for the
        // runs the same loop places: 3000 less two covers at 200 is 15 vertical bars, 15000 less two covers at 200 is
        // 75 horizontal ones. The cut is cover to cover, which is the length the elevation draws. The diameter prints
        // in the DXF's own encoding of the diameter sign (%%c).
        assertTrue(
            "mark 1 is not scheduled with the run the elevation draws: " + drawn.subList(head, minOf(drawn.size, head + 20)),
            containsRun(drawn, listOf("%%c12", "14950", "200", "15"))
        )
        assertTrue(
            "mark 2 is not scheduled with the run the elevation draws",
            containsRun(drawn, listOf("%%c10", "2950", "200", "75"))
        )
        assertTrue("the schedule prints no TOTAL row", drawn.contains("TOTAL (PRELIMINARY)"))
    }

    @Test
    fun a_shorter_wall_schedules_the_count_the_shorter_run_holds() {
        // One storey: the vertical run is unchanged (the width sets it) and the horizontal run is a fifth of the bars.
        // A schedule that printed the same count at both heights would be a table of constants.
        val drawn = texts(render(heightMm = 3000.0))
        assertTrue(drawn.contains("MK"))
        assertTrue(containsRun(drawn, listOf("%%c12", "2950", "200", "15")))
        assertTrue(containsRun(drawn, listOf("%%c10", "2950", "200", "15")))
    }

    /**
     * The tie the elevation draws is in the schedule, counted the way the drawing places it.
     *
     * A bar drawn on the sheet and absent from its schedule is the one thing a reader checks the drawing against. The
     * elevation draws the ties over the end zone (0.3 H) from the first pitch above the cover, so on a 15000 mm wall
     * that is 175, 325 ... 4475 mm - 29 lines - and the schedule carries the same 29. The cut is the drawn line,
     * cover to cover, which the basis line says in as many words.
     */
    @Test
    fun the_tie_the_elevation_draws_is_in_the_schedule() {
        val drawn = texts(render(tieSpacingMm = 150.0, tieDiaMm = 10.0))
        assertTrue(drawn.contains("MK"))
        assertTrue(
            "the tie the elevation draws is not scheduled",
            containsRun(drawn, listOf("%%c10", "2950", "150", "29"))
        )
        // And it is labelled on the drawing, not only in the table: the mark's own number is drawn on the elevation.
        assertTrue("mark 3 is in the table and nowhere on the elevation", drawn.count { it == "3" } >= 1)
    }

    /** A result that states a tie pitch and no diameter schedules no tie rather than pricing a bar nobody sized. */
    @Test
    fun a_tie_pitch_with_no_diameter_leaves_the_row_out() {
        val drawn = texts(render(tieSpacingMm = 150.0, tieDiaMm = 0.0))
        assertTrue(drawn.contains("MK"))
        assertFalse(containsRun(drawn, listOf("150", "29")))
    }
}
