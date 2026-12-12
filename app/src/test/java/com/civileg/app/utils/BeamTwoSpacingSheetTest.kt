package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two-spacing elevation: the stirrups the drawing draws must be the stirrups the schedule prices.
 *
 * Every sheet anyone has looked at so far has one spacing on it, because the artifact case's zone is zero. This is the
 * case the zone commit exists for: span 5000, 250 x 600, zone 1250, 100 mm over each end zone and 200 mm over the
 * middle, which the takeoff counts as 2 x ceil(1250/100) + ceil(2500/200) = 39.
 *
 * The elevation does not use that formula. It starts the first stirrup at x = cover and steps to span - cover, taking
 * 100 mm while x is inside a zone and 200 mm otherwise. Those are two different arithmetics over the same beam, and
 * this test asserts the one thing that must hold whatever either of them says: the number of stirrup lines drawn
 * equals the count the schedule prices. If it fails, the sheet draws a number of stirrups it does not price, or prices
 * a number it does not draw, and the sheet contradicts itself - which is a finding, not a test to re-pin.
 */
class BeamTwoSpacingSheetTest {

    private val cover = BeamSteelTakeoff.SHEET_COVER_MM
    private val span = 5000.0
    private val depth = 600.0
    private val zone = 1250.0
    private val sSup = 100.0
    private val sMid = 200.0

    private fun sheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.beamSheet(
            title = "BEAM HINGED HINGED",
            widthMm = 250.0, depthMm = depth, spanMm = span, coverMm = cover,
            bottomDiaMm = 16.0, bottomCount = 5,
            topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0,
            supportSpacingMm = sSup, midSpacingMm = sMid, supportZoneMm = zone,
            fyMpa = 360.0, fcuMpa = 30.0,
            part = BeamSheetPart.ELEVATION, stirrupLegs = 2, code = "ECP"
        )
    )

    /** The stirrup lines of the elevation: vertical, from elevY + cover to elevY + depth - cover, elevY = 1250 here. */
    private fun drawnStirrups(dxf: String): Int {
        val lines = dxf.lines().map { it.trim() }
        var i = 0
        var n = 0
        while (i + 1 < lines.size) {
            if (lines[i] == "0" && lines[i + 1] == "LINE") {
                var x1 = Double.NaN
                var y1 = Double.NaN
                var x2 = Double.NaN
                var y2 = Double.NaN
                var j = i + 2
                while (j + 1 < lines.size && lines[j] != "0") {
                    when (lines[j]) {
                        "10" -> x1 = lines[j + 1].toDouble()
                        "20" -> y1 = lines[j + 1].toDouble()
                        "11" -> x2 = lines[j + 1].toDouble()
                        "21" -> y2 = lines[j + 1].toDouble()
                    }
                    j += 2
                }
                if (x1 == x2 && y1 == 1250.0 + cover && y2 == 1250.0 + depth - cover) n++
                i = j
            } else {
                i += 2
            }
        }
        return n
    }

    private fun texts(dxf: String): List<String> {
        val lines = dxf.lines().map { it.trim() }
        val out = ArrayList<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i] == "0" && lines[i + 1] == "TEXT") {
                var j = i + 2
                var text: String? = null
                while (j + 1 < lines.size && lines[j] != "0") {
                    if (lines[j] == "1") text = lines[j + 1]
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

    private fun priced(): Int = BeamSteelTakeoff.of(
        spanMm = span, widthMm = 250.0, depthMm = depth, coverMm = cover,
        bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        supportSpacingMm = sSup, midSpacingMm = sMid, supportZoneMm = zone
    ).line("3")!!.count

    @Test
    fun theTwoSpacingsAreBothOnTheSheet() {
        val t = texts(sheet())
        assertTrue("the support spacing must be labelled on the elevation: $t", t.any { it == "@ 100" })
        assertTrue("the middle spacing must be labelled on the elevation: $t", t.any { it == "@ 200" })
    }

    @Test
    fun theStirrupsDrawnAreTheStirrupsPriced() {
        val drawn = drawnStirrups(sheet())
        val pricedCount = priced()
        assertEquals(
            "the elevation draws $drawn stirrup lines and the schedule prices $pricedCount on the same sheet",
            pricedCount, drawn
        )
    }
}
