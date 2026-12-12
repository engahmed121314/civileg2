package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.domain.calculations.utils.RaftTakeoff
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.BarMarkGrammar
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The raft page's drawing, asserted the way the fifth condition of done means it: the sheet the page builds is read
 * back and checked against the numbers the page's own calculation produced, not against a copy of them.
 *
 * The chain is the page's: [RaftFoundationViewModel.calculate] runs the engine, and
 * [RaftFoundationViewModel.buildDxfDrawing] is the exact function the page's DXF button calls. Everything below is
 * compared with that same [RaftFoundationEngine.Result] - the band tags, the bar counts, the diameters, the spacings -
 * and with [RaftTakeoff], the schedule the page's own BOQ and bar-schedule tables read.
 *
 * Not a screenshot, and not "a DXF file exists": every assertion here fails on a sheet with no bars on it, which is why
 * each one is preceded by a guard that the calc produced bars to look for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RaftPageSheetTest {

    /** 6000 x 3000 x 600 raft, two columns, ECP, cover 50, fcu 25, fy 360, 12 m stock so nothing is spliced. */
    private val input = RaftFoundationEngine.Input(
        6000.0, 3000.0, 600.0,
        listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        150.0, 25.0, 360.0, DesignCode.ECP, 50.0,
        esoilMpa = 5.0,
        stockLengthMm = 12000.0
    )

    /** Every text value the drawing writes, in sheet order: group code 1 carries a TEXT/MTEXT/ATTRIB body. */
    private fun texts(dxf: String): List<String> {
        val lines = dxf.lines()
        val out = ArrayList<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "1") out += lines[i + 1].trim()
            i += 2
        }
        return out
    }

    @Test
    fun theSheetCarriesEveryBandTheCalcProducedAndTheQuantitiesTheSchedulePrices() {
        val vm = RaftFoundationViewModel()
        vm.calculate(input)
        val res = vm.result.value
        assertNotNull("the page produced no result to draw", res)
        val result = res!!
        // The guard first: an empty strip list would let every assertion below pass on a blank sheet.
        assertTrue("the calc produced no strips, so this test would prove nothing", result.strips.isNotEmpty())

        val drawing = vm.buildDxfDrawing()
        assertNotNull("the page built no drawing", drawing)
        val sheet = texts(DxfExporter().renderToString(drawing!!))
        assertTrue("the drawing carries no text at all", sheet.isNotEmpty())

        // 1. The member: the sheet states the raft's own outline dimensions.
        assertTrue(
            "the sheet does not carry the raft's size 6000 x 3000 x 600 mm",
            sheet.any { it == "6000 x 3000 x 600 mm" }
        )

        // 2. Bar marks: one bottom callout per band, spelled with the office's own grammar and carrying the bar count,
        //    diameter and spacing the engine produced for that band.
        val bands = result.strips.filter { RaftFoundationEngine.barCount(it.bottom, it.bandWidthMm) > 0 }
        assertTrue("no band carries a bottom bar count, so no callout can be asserted", bands.isNotEmpty())
        val callouts = sheet.filter { it.contains("BOTTOM") }
        for (s in bands) {
            val tag = (if (s.axis == RaftFoundationEngine.Axis.X) "X" else "Y") + s.index
            val grammar = BarMarkGrammar.format(
                null, BarMarkGrammar.HIGH_YIELD, s.bottom.barDiameter.toInt(), null, s.bottom.spacing.toInt().toString()
            )
            val expected = "$tag BOTTOM $grammar"
            assertTrue(
                "the sheet does not carry band $tag's bar mark: '$expected' (the sheet's callouts: " +
                    callouts.joinToString(" | ") + ")",
                sheet.any { it == expected }
            )
        }

        // 3. Quantities: the detailing table prices exactly the rows the takeoff prices, one row per mark, and carries
        //    each row's piece count and cut length.
        val rows = RaftTakeoff.bbs(input, result)
        assertTrue("the takeoff priced no bars, so the table could be empty and this would pass", rows.isNotEmpty())
        assertEquals(
            "the detailing table does not have one row per scheduled bar mark",
            rows.size, sheet.count { it.startsWith("Ø") }
        )
        for (r in rows) {
            assertTrue(
                "the table does not carry mark ${r.barMark}'s piece count ${r.count}",
                sheet.contains(r.count.toString())
            )
            val cut = Math.round(r.lengthA).toString()
            assertTrue("the table does not carry mark ${r.barMark}'s cut length $cut", sheet.contains(cut))
        }
    }
}
