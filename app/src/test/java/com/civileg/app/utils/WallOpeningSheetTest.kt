package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The wall-opening sheet, checked against the numbers it is drawn from.
 *
 * The expectations are hand figures worked out from the fixture: where the opening sits inside the wall, the height of
 * the lintel bar line above the opening head, how many stirrups the calculated spacing puts in the lintel, and the
 * sizes of the section. Nothing here is read back out of the sheet to compare against itself.
 *
 * COMPILED-NEVER-RUN: the file has run on CI (run 48334471227, 4352 tests, one failure - the wrapped no-lintel note
 * below, asserting the whole sentence as one text entity). This revision of that one test has not been executed
 * anywhere: its expectation is read off the sheet's own wrap arithmetic and the drawing code, not off a run.
 */
class WallOpeningSheetTest {

    // The fixture: a 5.0 x 3.0 m wall 250 mm thick, a 1000 x 2000 mm opening 800 mm above the base and centred
    // (2000 mm from the left end), cover 25 mm, a 200 mm lintel with 3T12 bottom bars, T8 two-leg stirrups at 150 mm,
    // and T8 @ 200 mm mesh each face both ways. f'cu 25 MPa, fy 360 MPa.
    private val length = 5000.0
    private val height = 3000.0
    private val thickness = 250.0
    private val openW = 1000.0
    private val openH = 2000.0
    private val fromBase = 800.0
    private val offset = 2000.0
    private val cover = 25.0
    private val lintelDepth = 200.0
    private val barCount = 3
    private val barDia = 12.0
    private val stirrupDia = 8.0
    private val stirrupSpacing = 150.0

    private fun sheet(
        lintelDepthMm: Double = lintelDepth,
        lintelBarCount: Int = barCount,
        openingOffsetLeftMm: Double = offset,
        warnings: List<String> = emptyList(),
        notes: List<String> = emptyList()
    ) = ElementDxfDrawings.wallOpeningSheet(
        title = "WALL OPENING (ECP)",
        codeLabel = "ECP 203-2025",
        wallLengthMm = length, wallHeightMm = height, wallThicknessMm = thickness,
        openingWidthMm = openW, openingHeightMm = openH, openingFromBaseMm = fromBase,
        openingOffsetLeftMm = openingOffsetLeftMm, coverMm = cover,
        lintelDepthMm = lintelDepthMm,
        lintelBarCount = lintelBarCount, lintelBarDiaMm = if (lintelBarCount > 0) barDia else 0.0,
        stirrupDiaMm = stirrupDia, stirrupLegs = 2, stirrupSpacingMm = stirrupSpacing,
        verticalMeshDiaMm = 8.0, verticalMeshSpacingMm = 200.0,
        horizontalMeshDiaMm = 8.0, horizontalMeshSpacingMm = 200.0,
        spanToDepth = 10.0,
        fcuMpa = 25.0, fyMpa = 360.0, fcLabel = "f'cu",
        verticalRowEn = "walls not exceeding 100 mm thick",
        notes = notes, warnings = warnings
    )

    private fun render(): String = DxfExporter().renderToString(sheet())

    private fun texts(dxf: String): List<String> = DxfLayoutLint.parse(dxf).texts.map { it.text }

    private fun segs(dxf: String, key: String): List<DxfLayoutLint.Seg> =
        DxfLayoutLint.parse(dxf).lines.filter { it.layer == OfficeLayers.nameOf(key) }

    private fun near(a: Double, e: Double, tol: Double = 0.01) = assertTrue("expected $e, got $a", abs(a - e) <= tol)

    private fun horizontal(s: DxfLayoutLint.Seg) = abs(s.y1 - s.y2) < 1e-6
    private fun vertical(s: DxfLayoutLint.Seg) = abs(s.x1 - s.x2) < 1e-6

    // ── The elevation ────────────────────────────────────────────────────────

    @Test
    fun `the wall is drawn at the entered length and height`() {
        val dxf = render()
        val wall = segs(dxf, "WALLS")
        assertTrue("a 5000 mm wall edge", wall.filter { horizontal(it) }.any { abs(abs(it.x2 - it.x1) - length) < 0.01 })
        assertTrue("a 3000 mm wall edge", wall.filter { vertical(it) }.any { abs(abs(it.y2 - it.y1) - height) < 0.01 })
    }

    @Test
    fun `the opening is drawn where the calculation put it, at its entered size`() {
        val dxf = render()
        // The WALLS layer carries the elevation and the lintel section under it. The elevation is the part drawn at
        // y >= 0 - the sheet puts the wall's base on the baseline - so the section's panel is not the wall's bottom.
        val wall = segs(dxf, "WALLS").filter { it.y1 >= -1e-6 && it.y2 >= -1e-6 }
        val wallLeft = wall.minOf { minOf(it.x1, it.x2) }
        val wallBottom = wall.minOf { minOf(it.y1, it.y2) }
        val opening = segs(dxf, "OPENINGS")
        assertEquals("the opening is four edges", 4, opening.size)
        val oLeft = opening.minOf { minOf(it.x1, it.x2) }
        val oBottom = opening.minOf { minOf(it.y1, it.y2) }
        // 2000 mm from the left end, 800 mm above the base, 1000 x 2000 mm.
        near(oLeft - wallLeft, offset)
        near(oBottom - wallBottom, fromBase)
        near(opening.maxOf { maxOf(it.x1, it.x2) } - oLeft, openW)
        near(opening.maxOf { maxOf(it.y1, it.y2) } - oBottom, openH)
    }

    @Test
    fun `the lintel bars sit above the opening head by the cover, the stirrup and half a bar`() {
        val dxf = render()
        val bars = segs(dxf, "REBAR").filter { horizontal(it) }
        assertEquals("one bottom-bar line over the opening", 1, bars.size)
        // head 800 + 2000 = 2800, + 25 cover + 8 stirrup + 12/2 = 2839.
        near(bars.single().y1, 2839.0)
        near(abs(bars.single().x2 - bars.single().x1), openW)
    }

    @Test
    fun `the stirrups are spaced at the calculated spacing across the opening`() {
        val dxf = render()
        // The lintel stirrups are the vertical lines above the wall's base line; the section's cover outline below it
        // is on the same layer and is not one of them.
        val ticks = segs(dxf, "STIRRUPS").filter { vertical(it) && minOf(it.y1, it.y2) > 0.0 }
        // From 2000 + 25 to 3000 - 25 at 150 mm: 2025, 2175, 2325, 2475, 2625, 2775, 2925 -> 7 stirrups.
        assertEquals("stirrups across the opening at the calculated spacing", 7, ticks.size)
        ticks.forEach { near(it.y1, fromBase + openH + cover); near(it.y2, height - cover) }
        val xs = ticks.map { it.x1 }.sorted()
        for (i in 1 until xs.size) near(xs[i] - xs[i - 1], stirrupSpacing)
    }

    @Test
    fun `the elevation carries the entered sizes as dimensions`() {
        val t = texts(render())
        assertTrue(t.contains("L = 5000"))
        assertTrue(t.contains("H = 3000"))
        assertTrue("opening offset from the left end", t.contains("2000"))
        assertTrue("opening above the base", t.contains("800"))
        assertTrue("opening size inside the void", t.contains("1000 x 2000"))
    }

    // ── The lintel section ───────────────────────────────────────────────────

    @Test
    fun `the section is drawn at the wall thickness and the calculated lintel depth`() {
        val dxf = render()
        val wall = segs(dxf, "WALLS")
        // The section is the only wall shape below the elevation: 250 wide, 200 tall.
        val below = wall.filter { maxOf(it.y1, it.y2) < 0.0 }
        assertTrue("a 250 mm edge in the section", below.filter { horizontal(it) }.any { abs(abs(it.x2 - it.x1) - thickness) < 0.01 })
        assertTrue("a 200 mm edge in the section", below.filter { vertical(it) }.any { abs(abs(it.y2 - it.y1) - lintelDepth) < 0.01 })
        val t = texts(dxf)
        assertTrue(t.contains("b = 250"))
        assertTrue(t.contains("h = 200"))
    }

    @Test
    fun `the section shows the calculated bars as circles at their diameter`() {
        val dxf = render()
        val circles = DxfLayoutLint.parse(dxf).circles.filter { it.layer == OfficeLayers.nameOf("REBAR") }
        assertEquals("one circle per calculated bar", barCount, circles.size)
        circles.forEach { near(it.r, barDia / 2.0) }
    }

    @Test
    fun `a code that produced no lintel section says so instead of drawing an empty one`() {
        val dxf = DxfExporter().renderToString(sheet(lintelDepthMm = 0.0, lintelBarCount = 0))
        val t = texts(dxf)
        // The note is wrapped into the column the section would have filled, so it is read the way the column reads
        // it: from its first line on, in order, until the sentence is complete. Asking for the whole sentence as one
        // text entity asserts the wrap width, which is a layout choice, and not the words the sheet says.
        val sentence = "NO LINTEL SECTION FROM THIS CALCULATION"
        val start = t.indexOfFirst { it.startsWith("NO LINTEL") }
        assertTrue("the sheet says the calculation produced no lintel section", start >= 0)
        val said = StringBuilder()
        var i = start
        while (i < t.size && !said.contains(sentence)) {
            if (said.isNotEmpty()) said.append(' ')
            said.append(t[i])
            i++
        }
        assertTrue("the note reads as one sentence across its wrapped lines, got \"$said\"", said.contains(sentence))
        // The other half of the name: nothing is drawn where the section would be - no wall shape below the baseline
        // the elevation sits on, no section dimensions, no bars.
        val below = segs(dxf, "WALLS").filter { maxOf(it.y1, it.y2) < 0.0 }
        assertTrue("no wall geometry below the baseline", below.isEmpty())
        assertFalse("no section thickness dimension", t.any { it.startsWith("b = ") })
        assertFalse("no section depth dimension", t.any { it.startsWith("h = ") })
        assertTrue("no bars without a lintel", DxfLayoutLint.parse(dxf).circles.isEmpty())
    }

    // ── The schedule and the notes ───────────────────────────────────────────

    @Test
    fun `the schedule carries every item the calculation selected`() {
        val t = texts(render())
        assertTrue(t.contains("L1  LINTEL BOTTOM  3T12"))
        assertTrue(t.contains("S1  LINTEL STIRRUPS  T8 x 2 LEGS @ 150"))
        assertTrue(t.contains("W1  WALL VERTICAL EACH FACE  T8 @ 200 (walls not exceeding 100 mm thick)"))
        assertTrue(t.contains("W2  WALL HORIZONTAL EACH FACE  T8 @ 200"))
        assertTrue(t.contains("f'cu = 25 MPa, fy = 360 MPa"))
        assertTrue(t.contains("CLEAR COVER = 25 mm"))
        assertTrue(t.contains("Le/d = 10.00"))
    }

    @Test
    fun `the sheet never offers a cutting length`() {
        val note = "Bars are drawn straight across the opening and both meshes are scheduled only: anchorage, laps and bends are not in the calculation, so no length on this sheet is a cutting length."
        val dxf = DxfExporter().renderToString(sheet(notes = listOf(note)))
        assertTrue(texts(dxf).any { it.startsWith("Bars are drawn straight across the opening") })
        assertFalse("no cut-length schedule", texts(dxf).any { it.startsWith("CUT LENGTH") })
    }

    @Test
    fun `the warnings the page passes reach the sheet`() {
        val dxf = DxfExporter().renderToString(sheet(warnings = listOf("The load above the opening is a factored line load the engineer entered.")))
        val t = texts(dxf)
        assertTrue(t.contains("WARNINGS:"))
        assertTrue(t.any { it.startsWith("- The load above the opening") })
    }
}
