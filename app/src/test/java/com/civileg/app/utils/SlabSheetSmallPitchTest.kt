package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A slab designed at a 40 mm pitch must be drawn, counted and labelled at 40 mm.
 *
 * `slabSheet` used to floor the pitch to 50 mm, so a design that adopted 40 printed 50 in the callout and spaced the
 * bars at 50 - a wrong number on a sheet a checker signs, and fewer bars drawn than the design places. The floor is
 * gone; this holds it gone, on both the printed text and the ink.
 *
 * The plan is 1200 mm square on purpose: the sheet draws at most 60 bars in a direction, and a larger plan would be
 * capped at 60 whatever the pitch, which would hide the difference this test is about.
 */
class SlabSheetSmallPitchTest {

    private val lx = 1200.0
    private val ly = 1200.0
    private val cover = 20.0
    private val pitch = 40.0

    private fun sheet() = ElementDxfDrawings.slabSheet(
        "SLAB S1", lx, ly, 150.0, cover, 10.0, pitch, 10.0, pitch,
        fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.ECP
    )

    private fun parsed() = DxfLayoutLint.parse(DxfExporter().renderToString(sheet()))

    @Test
    fun theCalloutPrintsTheDesignsPitchAndNotFifty() {
        val texts = parsed().texts.map { it.text }
        assertTrue("no callout carries the design's pitch: $texts", texts.any { it.contains("@ 40 mm") })
        assertTrue("a callout still carries a floored 50 mm pitch: $texts", texts.none { it.contains("@ 50 mm") })
    }

    @Test
    fun thePlanDrawsTheBarsTheFortyMillimetrePitchGives() {
        // The plan spreads its bars evenly between the covers, so the count is the pitch's signature: at 40 mm a
        // 1200 mm run holds floor((1200 - 2 x 20)/40) + 1 = 30 bars, at a floored 50 mm only 24.
        val expected = kotlin.math.floor((ly - 2.0 * cover) / pitch).toInt() + 1
        val drawn = parsed().lines
            .filter { it.layer.equals("0_REBAR_BOTTOM", true) }
            .filter { kotlin.math.abs(it.y1 - it.y2) < 1e-6 && kotlin.math.abs(it.x2 - it.x1) > lx / 2.0 }
            .map { Math.round(it.y1 * 1000.0) / 1000.0 }
            .distinct()
        assertEquals("the plan drew ${drawn.size} main bars at a $pitch mm pitch, and the pitch gives $expected", expected, drawn.size)
    }
}
