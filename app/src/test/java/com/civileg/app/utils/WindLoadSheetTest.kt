package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The wind-load sheet, checked against the numbers it is drawn from.
 *
 * The expectations are hand figures from the fixture: the elevation at 15.0 x 20.0 m, five storeys 4 m apart, and
 * arrow lengths in the ratio of the net pressures the calculation reported. The code line and the two sentences that
 * say what the pressures are not are part of the sheet itself, so they are checked without the caller passing any note.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class WindLoadSheetTest {

    // The fixture: a 15.0 m wide, 20.0 m tall building in five storeys, V = 30.0 m/s, exposure C, Kzt = 1.000,
    // Kd = 0.850, G = 0.850, qh = 0.61 kPa, and the net storey pressures 0.44 to 0.52 kPa that the calculation gave.
    private val widthM = 15.0
    private val heightM = 20.0
    private val nets = listOf(0.44, 0.46, 0.48, 0.50, 0.52)

    private fun storeys() = nets.mapIndexed { i, net ->
        ElementDxfDrawings.WindStorey(
            level = i + 1,
            heightM = 4.0 * (i + 1),
            velocityMs = 30.0 + i,
            dynamicPressureKpa = 0.55 + 0.01 * i,
            externalPressureKpa = net + 0.13,
            netPressureKpa = net
        )
    }

    private fun sheet(
        partiallyEnclosed: Boolean = false,
        shapeLabel: String = "Rectangular",
        notes: List<String> = emptyList()
    ) =
        ElementDxfDrawings.windLoadSheet(
            title = "WIND LOAD (SBC 301)",
            codeLabel = "SBC 301-CR-2018",
            buildingWidthM = widthM, buildingHeightM = heightM,
            basicSpeedMs = 30.0, exposureLabel = "C",
            kzt = 1.0, kd = 0.85, gustFactor = 0.85, qhKpa = 0.61,
            extWindwardKpa = 0.65, extLeewardKpa = -0.32, extSideKpa = -0.45, extRoofKpa = -0.58,
            internalKpa = 0.11, netWindwardKpa = 0.54, netLeewardKpa = -0.21,
            baseShearKn = 123.4, overturningKnM = 1234.5,
            importanceEntered = 1.0, buildingShapeLabel = shapeLabel, partiallyEnclosed = partiallyEnclosed,
            storeys = storeys(), notes = notes
        )

    private fun render(): String = DxfExporter().renderToString(sheet())

    private fun texts(dxf: String): List<String> = DxfLayoutLint.parse(dxf).texts.map { it.text }

    private fun segs(dxf: String, key: String): List<DxfLayoutLint.Seg> =
        DxfLayoutLint.parse(dxf).lines.filter { it.layer == OfficeLayers.nameOf(key) }

    private fun near(a: Double, e: Double, tol: Double = 0.01) = assertTrue("expected $e, got $a", abs(a - e) <= tol)

    private fun horizontal(s: DxfLayoutLint.Seg) = abs(s.y1 - s.y2) < 1e-6

    // ── The elevation ────────────────────────────────────────────────────────

    @Test
    fun `the elevation is drawn at the entered width and height`() {
        val dxf = render()
        val building = segs(dxf, "BUILDING")
        assertTrue("a 15000 mm edge", building.filter { horizontal(it) }.any { abs(abs(it.x2 - it.x1) - widthM * 1000) < 0.01 })
        assertTrue(
            "a 20000 mm edge",
            building.any { abs(it.x1 - it.x2) < 1e-6 && abs(abs(it.y2 - it.y1) - heightM * 1000) < 0.01 }
        )
    }

    @Test
    fun `one level line is drawn at every storey height`() {
        val dxf = render()
        val lines = segs(dxf, "BUILDING").filter { horizontal(it) && abs(it.x1 - it.x2) > 0.0 }
        val levels = lines.map { it.y1 }.filter { it > 1.0 && it < heightM * 1000 - 1.0 }.sorted()
        // Five storeys 4 m apart: the interior levels are at 4, 8, 12 and 16 m.
        assertEquals("interior storey levels", 4, levels.size)
        listOf(4000.0, 8000.0, 12000.0, 16000.0).forEachIndexed { i, expected -> near(levels[i], expected) }
    }

    @Test
    fun `the windward arrows are in proportion to the net pressures`() {
        val dxf = render()
        // Windward arrows end on the wall face at x = 0; the leeward ones start from it.
        val windward = segs(dxf, "WIND")
            .filter { horizontal(it) && abs(maxOf(it.x1, it.x2)) < 1e-6 }
            .sortedBy { it.y1 }
        assertEquals("one arrow per storey", nets.size, windward.size)
        val lengths = windward.map { abs(it.x2 - it.x1) }
        val longest = lengths.max()
        nets.forEachIndexed { i, net ->
            // Length ratio equals the net pressure ratio: 0.44 / 0.52, 0.46 / 0.52, ...
            near(lengths[i] / longest, net / nets.max(), 1e-6)
        }
    }

    @Test
    fun `each arrow sits at the middle of its storey`() {
        val dxf = render()
        val windward = segs(dxf, "WIND")
            .filter { horizontal(it) && abs(maxOf(it.x1, it.x2)) < 1e-6 }
            .sortedBy { it.y1 }
        // Storeys of 4000 mm: the middles are 2000, 6000, 10000, 14000 and 18000 mm.
        windward.forEachIndexed { i, seg -> near(seg.y1, 4000.0 * i + 2000.0) }
    }

    @Test
    fun `the building size and the leeward pressure are printed on the elevation`() {
        val t = texts(render())
        assertTrue(t.contains("B = 15.0 m"))
        assertTrue(t.contains("H = 20.0 m"))
        assertTrue(t.contains("LEEWARD -0.32 kPa"))
    }

    // ── Whose numbers these are, and what they are not ───────────────────────

    @Test
    fun `the sheet names the code and edition it applies`() {
        val t = texts(render())
        assertTrue(t.contains("WIND LOAD PER SBC 301-CR-2018"))
        assertTrue(t.contains("MWFRS DIRECTIONAL PROCEDURE, ENCLOSED BUILDING"))
    }

    @Test
    fun `the sheet says the pressures are the code's coefficients on the entered speed, not a wind-tunnel result`() {
        // No note is passed in: these two sentences are the sheet's own, so a caller cannot drop them.
        val t = texts(render())
        assertTrue(t.contains("THE PRESSURES ARE THE CODE'S COEFFICIENTS APPLIED TO THE ENTERED"))
        assertTrue(t.contains("SPEED, NOT A WIND-TUNNEL OR CFD RESULT."))
        assertTrue(t.contains("NO DIMENSION ON THIS SHEET IS A CUTTING LENGTH."))
        assertTrue(t.contains("ARROWS ARE SCALED AGAINST THE LARGEST NET PRESSURE ON THE SHEET;"))
        assertTrue(t.contains("AN ARROW LENGTH IS A PRESSURE, NOT A FORCE."))
    }

    @Test
    fun `a shape the calculation does not read is named as not read`() {
        // The page offers Circular and L-Shaped, and calculate() reads neither: the coefficients are the rectangular
        // ones whatever is chosen. A rectangular entry gets no line, because the coefficients do belong to it.
        assertTrue(texts(render()).none { it.startsWith("THE PRESSURE COEFFICIENTS ARE THE CODE'S FOR A RECTANGULAR") })
        val t = texts(DxfExporter().renderToString(sheet(shapeLabel = "Circular")))
        assertTrue(t.contains("THE PRESSURE COEFFICIENTS ARE THE CODE'S FOR A RECTANGULAR BUILDING;"))
        assertTrue(t.contains("THE SHAPE ENTERED (CIRCULAR) DOES NOT CHANGE THEM."))
    }

    @Test
    fun `a partially enclosed building is named as one`() {
        val dxf = DxfExporter().renderToString(sheet(partiallyEnclosed = true))
        assertTrue(texts(dxf).contains("MWFRS DIRECTIONAL PROCEDURE, PARTIALLY ENCLOSED BUILDING"))
    }

    // ── The table and the coefficient block ──────────────────────────────────

    @Test
    fun `the storey table carries the calculation's own values`() {
        val t = texts(render())
        storeys().forEach { st ->
            assertTrue("level ${st.level}", t.contains("F${st.level}"))
            assertTrue("height of level ${st.level}", t.contains("%.1f".format(java.util.Locale.US, st.heightM)))
            assertTrue("velocity at level ${st.level}", t.contains("%.1f".format(java.util.Locale.US, st.velocityMs)))
            assertTrue("net pressure at level ${st.level}", t.contains("%.2f".format(java.util.Locale.US, st.netPressureKpa)))
        }
        assertTrue(t.contains("LEVEL"))
        assertTrue(t.contains("net (kPa)"))
    }

    @Test
    fun `the coefficients and the global results are printed`() {
        val t = texts(render())
        assertTrue(t.contains("Kzt = 1.000   Kd = 0.850   G = 0.850"))
        assertTrue(t.contains("qh = 0.61 kPa at H = 20.0 m"))
        assertTrue(t.contains("V = 30.0 m/s   EXPOSURE C (MAPPED FROM THE TERRAIN CATEGORY ENTERED)"))
        assertTrue(t.contains("BASE SHEAR 123.4 kN   OVERTURNING MOMENT 1234.5 kNm"))
        assertTrue(t.contains("EXTERNAL kPa: WINDWARD 0.65  LEEWARD -0.32  SIDE -0.45  ROOF -0.58"))
        assertTrue(t.contains("INTERNAL 0.11 kPa   NET: WINDWARD 0.54  LEEWARD -0.21 kPa"))
    }

    @Test
    fun `the importance factor is printed as entered and as not applied`() {
        val t = texts(render())
        assertTrue(t.contains("IMPORTANCE FACTOR 1.00 ENTERED, NOT APPLIED:"))
        assertTrue(t.contains("THIS CODE CARRIES THE RISK CATEGORY IN THE ULTIMATE WIND SPEED V."))
    }

    @Test
    fun `the notes the page passes are printed under the sheet`() {
        val dxf = DxfExporter().renderToString(sheet(notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")))
        assertTrue(texts(dxf).contains("REVIEW ONLY - NOT A FABRICATION DETAIL"))
    }
}
