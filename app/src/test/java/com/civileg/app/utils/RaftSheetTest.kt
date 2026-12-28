package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.domain.calculations.utils.RaftTakeoff
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RaftSheetTest {
    private val cols = listOf(
        Triple(1000.0, 1500.0, Pair(400.0, 400.0)),
        Triple(5000.0, 1500.0, Pair(400.0, 400.0))
    )

    /** X1 spans the whole 3000 mm width; Y1 and Y2 split the 6000 mm length. A 3000 mm band at 150 mm with 50 mm cover holds
     *  floor((3000 - 100) / 150) + 1 = 20 bars, not 3000 / 150 + 1 = 21: the bars sit between the covers, so the clear width
     *  is what the spacings divide. This fixture said 21 and drew one bar past the cover on every band. */
    private fun bands() = listOf(
        ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 20, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0)),
        ElementDxfDrawings.RaftBand("Y1", false, 0.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 20, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0)),
        ElementDxfDrawings.RaftBand("Y2", false, 3000.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 20, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0))
    )

    private fun sheet() = DxfExporter().renderToString(
        ElementDxfDrawings.raftSheet("RAFT", 6000.0, 3000.0, 600.0, 50.0, cols, bands(), listOf("note one"))
    )

    /** Every text the sheet carries, in the order it writes them: the group-1 value of each TEXT entity, joined by a
     *  space. notes() wraps a long line into several TEXT entities at spaces and never cuts one, so a sentence is whole
     *  in the sheet only once those entities are read back in the order the sheet wrote them. */
    private fun sheetText(dxf: String): String {
        val lines = dxf.lines()
        val out = StringBuilder()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i] == "1") out.append(lines[i + 1]).append(' ')
            i += 2
        }
        return out.toString()
    }

    @Test fun planCarriesColumnsSpacingCalloutsAndChainDimensions() {
        val d = sheet()
        assertTrue(d.contains("C1") && d.contains("C2"))
        // The office's bar-mark grammar: <T><dia>-<spacing>, T their letter for a deformed high-grade bar.
        assertTrue(d.contains("X1 BOTTOM T16-150"))
        assertTrue(d.contains("Y2 BOTTOM T16-150"))
        // Column position chains: x 0-1000-5000-6000, y 0-1500-3000.
        assertTrue(d.contains("1000") && d.contains("4000") && d.contains("1500"))
        assertTrue(d.contains("note one"))
    }

    /** The raft the sheet is drawn for, carried only as far as the cut of one bar: the stock length and the code lap rule. */
    private fun raftInput(stockMm: Double?) = RaftFoundationEngine.Input(
        raftWidthMm = 6000.0, raftLengthMm = 3000.0, thicknessMm = 600.0,
        columns = listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, coverMm = 50.0,
        esoilMpa = 5.0, stockLengthMm = stockMm
    )

    @Test fun aBarLongerThanTheStockIsDrawnAsItsPiecesWithTheSchedulesStockLine() {
        val input = raftInput(2000.0)
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet("RAFT", 6000.0, 3000.0, 600.0, 50.0, cols, bands(), listOf("note one"),
                cutOf = { len, dia -> RaftTakeoff.barCut(len, dia, input) })
        )
        // 5900 mm of T16 over a 2000 mm stock is 3 pieces with a lap at each of the 2 joints, cut 7893.7 = 5900 + 2 x 996.8.
        // The four numbers below are what RaftTakeoff.barCut returns for this raft, not hand arithmetic: the test pins them.
        val cut = RaftTakeoff.barCut(5900.0, 16.0, input)!!
        assertEquals(3, cut.pieces)
        assertEquals(listOf(2000.0, 4000.0), cut.jointsMm)
        assertEquals(996.8, cut.lapMm, 0.05)
        assertEquals(7893.7, cut.cutLengthMm, 0.05)
        // The drawing states the same cut the schedule prices, in the panel and in the note.
        assertTrue(d.contains("STOCK 2000 mm: 3 pieces each, 2 LAP x 996.8 mm, cut 7893.7 mm"))
        assertTrue(d.contains("LAP 996.8"))
        // The note reaches the sheet whole. notes() wraps a long line into two or three TEXT entities at spaces and
        // never cuts one, so the sentence is read back out of the entities in the order the sheet wrote them and joined:
        // a note that lost its middle, or one that stopped at the wrap, cannot pass this, and the check does not depend
        // on the sheet's wrap column, which moves with the plot scale.
        val note = "Bars longer than the stock are cut into 3 pieces of 2000 mm with 2 laps of 996.8 mm, " +
            "cut length 7893.7 mm including the laps; the joints are marked on the sections and the plan."
        val texts = sheetText(d)
        assertTrue("the note is on the sheet and reads: $texts", texts.contains(note))
        // The Y bands' 2900 mm bars fit the 2000 stock twice, so they carry one joint and a shorter cut.
        assertTrue(d.contains("STOCK 2000 mm: 2 pieces each, 1 LAP x 996.8 mm, cut 3896.8 mm"))
    }

    @Test fun everyBandIsGivenTheCountTheDesignPlacesAcrossIt() {
        // The sheet used to be handed barCount, which is the flexure row's bars per metre times the band width in metres:
        // a rate, not a count of the bars that fit between the covers. On this raft's X1 band that answers 9 where 27 fit,
        // and the sheet drew nine bars spread 287.5 mm apart on a band the design places at its own spacing.
        val input = raftInput(null)
        val res = RaftFoundationEngine.design(input)
        assertNull(res.stripRefusal)
        val bands = ElementDxfDrawings.raftBands(res.strips)
        assertEquals(res.strips.size, bands.size)
        res.strips.zip(bands).forEach { (s, b) ->
            // Derived here from the band, the cover and the design's own spacing, so the assertion states the rule rather
            // than reading the field it checks.
            val placed = kotlin.math.floor((s.bandWidthMm - 2 * res.coverMm) / s.bottom.spacing).toInt() + 1
            assertEquals("bottom mat of ${b.tag}", placed, b.bottom.count)
            assertEquals("the design's own field", s.bottomCount, b.bottom.count)
            assertEquals("top mat of ${b.tag}", s.topCount, b.top.count)
            assertEquals(s.bottom.spacing, b.bottom.spacingMm, 1e-9)
            assertEquals(s.bandWidthMm, b.widthMm, 1e-9)
        }
        // And the sheet renders from that mapping: the plan carries the band's own callout.
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet("RAFT", 6000.0, 3000.0, 600.0, 50.0, cols, bands, listOf("note one"))
        )
        assertTrue(d.contains("X1 BOTTOM T16-"))
    }

    @Test fun withoutACutNothingAboutTheStockIsDrawn() {
        // No cut passed (no stock length entered, or no lap rule for the code): the sheet is the one it was before the splice
        // work, and it must not print a stock line or a joint it cannot state.
        val d = sheet()
        assertTrue(!d.contains("STOCK"))
        assertTrue(!d.contains("LAP "))
    }

    @Test fun bothDirectionSectionsAndTheDetailingPanelAreDrawn() {
        val d = sheet()
        assertTrue(d.contains("SECTION X1 (ALONG X)"))
        assertTrue(d.contains("SECTION Y1 (ALONG Y)"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
        // Six marks: X1 bottom/top, Y1 bottom/top, Y2 bottom/top, scheduled cover to cover (5900 / 2900 cut lengths).
        assertTrue(d.contains("5900"))
        assertTrue(d.contains("2900"))
    }
}
