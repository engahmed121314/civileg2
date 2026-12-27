// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.drawing.SheetPaper
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The bar schedule card on the wall sheet: one number per mark, its diameter, and what the bar is.
 *
 * Ahmed's screenshot (24 Dec) showed six marks with cut length and count only, mark 05 printing two numbers on top of
 * each other, mark 01 printing its hook leg as if it were the bar, and a heading running off the card. Each of those is
 * a defect in the card, not in the schedule: the rows are the generator's own and their numbers were right.
 *
 * The card is a DXF panel, so everything asserted here is read from the sheet the page previews - the same
 * buildDxfDrawing the PDF and the DXF export write.
 */
class RetainingWallScheduleCardTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val wallLengthM = 10.0

    private fun result() = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    private fun entries() = BbsGenerator.generateRetainingWallBbs("RW1", result(), wallLengthM)

    /**
     * The sheet, and the file it was read from. The DXF is written beside the test's other output so a CI run carries
     * the sheet itself: the render stops being something only a phone can produce, and the entity assertions above
     * stay the gate - a picture shows one cell, an assertion covers every pair.
     */
    private fun sheetDxf(): String {
        val r = result()
        val schedule = ElementDxfDrawings.scheduledBars(entries())
        val dxf = DxfExporter().renderToString(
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
        val out = java.io.File("build/reports/sheets/RetainingWallScheduleCard.dxf")
        out.parentFile?.mkdirs()
        out.writeText(dxf)
        return dxf
    }

    /** One TEXT entity of the sheet: what it says, where it starts, and the height it prints at. */
    private data class T(val text: String, val x: Double, val y: Double, val h: Double)

    /** The sheet's TEXT entities, in the order the exporter wrote them. The file writes %%c for a diameter sign. */
    private fun texts(dxf: String): List<T> {
        val lines = dxf.lines()
        val out = ArrayList<T>()
        var i = 0
        while (i < lines.size - 1) {
            if (lines[i].trim() == "0" && lines[i + 1].trim() == "TEXT") {
                var x = 0.0; var y = 0.0; var h = 0.0; var v = ""
                var j = i + 2
                while (j < lines.size - 1 && lines[j].trim() != "0") {
                    when (lines[j].trim()) {
                        "10" -> x = lines[j + 1].trim().toDoubleOrNull() ?: 0.0
                        "20" -> y = lines[j + 1].trim().toDoubleOrNull() ?: 0.0
                        "40" -> h = lines[j + 1].trim().toDoubleOrNull() ?: 0.0
                        "1" -> v = lines[j + 1].trim()
                    }
                    j += 2
                }
                out.add(T(v.replace("%%c", "\u00D8").replace("%%C", "\u00D8"), x, y, h))
                i = j
            } else i++
        }
        return out
    }

    /** The sheet's own number rule (ElementDxfDrawings.fmt): a whole number prints whole, anything else to one decimal. */
    private fun sheetFmt(v: Double) =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString()
        else String.format(Locale.US, "%.1f", v)

    /** Monospace text is drawn about 0.62 of its height per character, the ratio the panel's own wrapping uses. */
    private fun width(t: T) = t.text.length * t.h * 0.62

    @Test
    fun everyMarkStatesItsDiameterItsCutLengthAndItsCount() {
        val rows = entries()
        val all = texts(sheetDxf())
        assertEquals("the schedule must have the six marks of this wall", 6, rows.size)
        // The two lines of each row's caption, in the order the sheet prints them: the diameter and the two lengths
        // first, then the cut and the count.
        val firsts = rows.map { e ->
            "\u00D8${e.diameter}: " + if (e.lengthC > 0.0) "${sheetFmt(e.lengthA)} + ${sheetFmt(e.lengthC)}" else sheetFmt(e.lengthA)
        }
        val seconds = rows.map { e -> "= ${sheetFmt(e.totalLengthPerBar)} CUT, ${e.count} BARS" }
        // Pair within the row, not by string: two rows can carry the same line (01 and 06 both "Ø16: 3900 + 192"
        // when the inner mesh takes the same bar; 03 and 05 both "= 1900 CUT, 50 BARS" on the wall in Ahmed's
        // screenshot), and matching by text pairs one row's line with another row's.
        val firstTexts = all.filter { it.text in firsts.toSet() }
        val secondTexts = all.filter { it.text in seconds.toSet() }
        assertEquals("one first caption line per scheduled row: " + firstTexts.map { it.text }, rows.size, firstTexts.size)
        assertEquals("one second caption line per scheduled row: " + secondTexts.map { it.text }, rows.size, secondTexts.size)
        // The panel lays the two lines one basis step apart (labelH * 1.35, ElementDxfDrawings.kt:4355 and :4388).
        val basisStep = SheetPaper.BODY_TEXT_MM * 50.0 * 1.35
        firstTexts.forEach { f ->
            val below = secondTexts.filter { it.y < f.y }.maxByOrNull { it.y }
            assertTrue("no second caption line below '${f.text}' at y=${f.y}", below != null)
            assertEquals(
                "the second line must sit one basis step ($basisStep) below '${f.text}': " +
                    "got ${f.y - below!!.y} (${below.text} at y=${below.y})",
                basisStep, f.y - below.y, 1.0
            )
            assertTrue(
                "no other row's first line may sit between '${f.text}' and '${below.text}'",
                firstTexts.none { it.y < f.y && it.y > below.y }
            )
        }
    }

    /**
     * The table's MK column: one row per mark, each mark once.
     *
     * A mark legitimately appears three times on this sheet - beside its bar in the shape study, in its caption, and in
     * the MK column - so a count across the whole sheet is not a promise the sheet can keep. The table is: it is the
     * list a fabricator reads, and it holds one row per mark.
     */
    @Test
    fun theTableHasOneRowPerMark() {
        val rows = entries()
        val all = texts(sheetDxf())
        val header = all.firstOrNull { it.text == "MK" }
        assertTrue("the schedule table must carry its MK column: " + all.map { it.text }, header != null)
        // Everything printed below the header row belongs to the table.
        val table = all.filter { it.y < header!!.y }
        rows.forEach { e ->
            assertEquals(
                "mark ${e.barMark} must hold one row in the MK column: " + table.map { it.text },
                1, table.count { it.text == e.barMark }
            )
        }
    }

    @Test
    fun noTwoStringsInTheScheduleOverlap() {
        val r = result()
        // The panel sits to the right of the section, so anything drawn past the base width belongs to it.
        val panel = texts(sheetDxf()).filter { it.x >= r.baseWidth }
        assertTrue("the panel must print something", panel.size > 10)
        val hits = ArrayList<String>()
        for (i in panel.indices) for (j in i + 1 until panel.size) {
            val a = panel[i]; val b = panel[j]
            val sameLine = Math.abs(a.y - b.y) < maxOf(a.h, b.h) * 1.05
            val overlapsX = a.x < b.x + width(b) && b.x < a.x + width(a)
            if (sameLine && overlapsX) hits.add("'${a.text}' (${a.x.toInt()},${a.y.toInt()}) over '${b.text}' (${b.x.toInt()},${b.y.toInt()})")
        }
        assertEquals("strings printed on top of each other in the schedule: $hits", 0, hits.size)
    }

    @Test
    fun theHeadingStaysInsideTheCard() {
        val r = result()
        val panelW = maxOf(1800.0, r.baseWidth * 0.9)
        val heading = texts(sheetDxf()).filter { it.text.contains("BAR SCHEDULE") || it.text.contains("WALL 10000") }
        assertTrue("the card must carry its heading", heading.isNotEmpty())
        heading.forEach {
            assertTrue(
                "heading line '${it.text}' is ${width(it).toInt()} wide in a ${panelW.toInt()} panel",
                width(it) <= panelW * 0.98
            )
        }
    }

}
