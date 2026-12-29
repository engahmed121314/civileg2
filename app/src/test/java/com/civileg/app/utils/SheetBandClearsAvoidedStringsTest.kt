package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The band clears a dimension string that writeDimension moved off its own line.
 *
 * This is the other way a string leaves the drawing's nominal bottom. A vertical dimension whose span is shorter than
 * its own string cannot put that string inside the span: every drafting candidate lies in the string's own run, so the
 * queue takes the candidate below the span, `spanMin - 0.3t - textRun`, and the box ends up more than two text heights
 * under contentBottom - past the slack the band carries.
 *
 * Horizontal dimensions cannot produce this: every push in that path is upward (DxfExporter's boxOf builds
 * by0 = base + textOffset + push), so a horizontal string moves toward the drawing and never below it. Said here
 * because the opposite is the natural assumption.
 *
 * The case asserts the mechanism as well as the outcome. If the queue ever stops taking the below-span candidate, the
 * first assertion fails with the number rather than the case passing for a reason that is no longer true.
 */
class SheetBandClearsAvoidedStringsTest {

    private val widthMm = 6000.0
    private val heightMm = 4000.0
    private val textHeightMm = 250.0

    /**
     * A blocker over the span, then a vertical dimension too short to hold its own string inside it.
     *
     * The blocker sits at 6150, on the side the string goes to, and not at the dimension line's own x. A vertical
     * dimension's string is drawn on the side AWAY from the element it measures, and the element here is at
     * x + offset = 6360, so the string lands left of 6300: its box runs 6250 to 6300. A blocker at 6300 covers the
     * element side and never touches that box, so every candidate cleared and the queue kept the mid-span position -
     * which is why this case reported a bottom of -35.0 and measured nothing, exactly as its own failure message
     * suspected. At 6150 the blocker's box runs 6150 to 7235 and covers the string's 6250 to 6300, every in-span
     * candidate collides, and the queue takes the below-span candidate this case is about.
     */
    private fun draw(ex: DxfExporter) {
        ex.addText(6150.0, 0.0, "BLOCKER", textHeightMm)
        ex.addDimensionV(0.0, 50.0, 6300.0, "6000")
    }

    private fun render(): Pair<String, Int> {
        val dxf = DxfExporter().renderToString(
            DxfDrawable { ex ->
                draw(ex)
                ex.sheet("BAND", widthMm, heightMm, "line one", "line two", summaryLines = listOf("NOTE ONE"))
            }
        )
        val denominator = SheetFit.denominatorText().toIntOrNull()
        assertTrue("the sheet recorded no denominator: " + SheetFit.denominatorText(), denominator != null)
        return dxf to denominator!!
    }

    private fun notesTopY(dxf: String): Double {
        val lines = dxf.lines()
        var best = -Double.MAX_VALUE
        for (i in lines.indices) {
            if (lines[i].trim() != "1") continue
            val text = lines.getOrNull(i + 1)?.trim() ?: continue
            if (!text.startsWith("line ") && !text.startsWith("NOTE")) continue
            for (j in i - 1 downTo 0) {
                if (lines[j].trim() == "20") {
                    val y = lines.getOrNull(j + 1)?.trim()?.toDoubleOrNull() ?: break
                    if (y > best) best = y
                    break
                }
            }
        }
        assertTrue("no note line found in the emitted DXF", best > -Double.MAX_VALUE)
        return best
    }

    private fun lowestStringBottom(denominator: Int): Double {
        val probe = DxfExporter()
        draw(probe)
        val dims = probe.pendingDimensionExtent(SheetPaper.BODY_TEXT_MM * denominator)
        assertTrue("the queue reported no extent, so this case measured nothing", dims != null)
        return dims!![1]
    }

    @Test
    fun theQueueMovesTheStringBelowItsOwnSpan() {
        val (_, denominator) = render()
        val lowest = lowestStringBottom(denominator)
        // The span starts at y 0 and the string must be below it by more than one text height for the avoid path to be
        // the thing under test: a string inside its span would make the band assertion below pass for the wrong reason.
        assertTrue(
            String.format(
                Locale.US,
                "the lowest dimension string's bottom is at y %.1f, not below the span start by a text height " +
                    "(t = %.1f at 1:%d) - the avoid path did not fire and this case measured nothing",
                lowest, SheetPaper.BODY_TEXT_MM * denominator, denominator
            ),
            lowest <= -SheetPaper.BODY_TEXT_MM * denominator
        )
    }

    @Test
    fun theBandStartsBelowTheStringTheQueueMoved() {
        val (dxf, denominator) = render()
        val lowest = lowestStringBottom(denominator)
        val notesTop = notesTopY(dxf)
        assertTrue(
            String.format(
                Locale.US,
                "the notes band starts at y %.1f, above the moved dimension string's bottom at y %.1f " +
                    "(denominator 1:%d) - the band is not hanging from what the queue prints",
                notesTop, lowest, denominator
            ),
            notesTop <= lowest
        )
    }
}
