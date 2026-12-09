package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The soil-structure sheet, checked against the numbers it is drawn from.
 *
 * The rule this file holds: every number on the sheet is a number the page computed or the engineer entered, and the
 * geometry is proportional to those numbers rather than to a fixed picture. So the expectations are hand figures
 * worked out from the fixture (the ratio q_max/q_min a reader takes off the diagram, the distance from the ground line
 * to the water line), not values read back out of the sheet.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class SoilStructureSheetTest {

    // The fixture, used by every test unless it says otherwise: a 2.5 x 2.0 m footing, 600 mm thick, embedded 1.5 m,
    // a 400 x 600 mm column, the water table 2.0 m below ground, and 180 / 120 kPa contact pressures against 200 kPa
    // allowable. Every hand figure below is arithmetic on these.
    private val l = 2500.0
    private val b = 2000.0
    private val h = 600.0
    private val d = 1500.0
    private val colL = 400.0
    private val colB = 600.0
    private val gwt = 2.0
    private val qMax = 180.0
    private val qMin = 120.0
    private val qAllow = 200.0

    private fun sheet(
        lengthMm: Double = l,
        widthMm: Double = b,
        thicknessMm: Double = h,
        embedmentMm: Double = d,
        columnAlongLMm: Double = colL,
        columnAlongBMm: Double = colB,
        gwtDepthM: Double? = gwt,
        qMaxKpa: Double = qMax,
        qMinKpa: Double = qMin,
        qAllowKpa: Double = qAllow,
        notes: List<String> = emptyList()
    ) = ElementDxfDrawings.soilStructureSheet(
        title = "SOIL-STRUCTURE (ECP)",
        lengthMm = lengthMm, widthMm = widthMm, thicknessMm = thicknessMm, embedmentMm = embedmentMm,
        columnAlongLMm = columnAlongLMm, columnAlongBMm = columnAlongBMm,
        gwtDepthM = gwtDepthM, qMaxKpa = qMaxKpa, qMinKpa = qMinKpa, qAllowKpa = qAllowKpa,
        notes = notes
    )

    private fun render(): String = DxfExporter().renderToString(sheet())

    private fun texts(dxf: String): List<String> = DxfLayoutLint.parse(dxf).texts.map { it.text }

    /** Coordinates are written to 4 decimals, so a distance is compared to 0.01 mm and a ratio to 1e-6. */
    private fun near(a: Double, e: Double, tol: Double = 1e-6) = assertTrue("expected $e, got $a", abs(a - e) <= tol)

    // ── The pressure diagram ─────────────────────────────────────────────────

    /** The contact-pressure polygon: the sheet's only closed four-point polyline on the footing layer. */
    private fun pressurePoly(dxf: String): DxfLayoutLint.Poly =
        DxfLayoutLint.parse(dxf).polys.single {
            it.layer == OfficeLayers.nameOf("FOOTINGS") && it.closed && it.pts.size == 4
        }

    /**
     * The diagram's baseline: the lowest horizontal dimension line that spans the polygon. The q_allow reference line
     * is the other one, above it. Reading the baseline off the drawing rather than recomputing the layout keeps the
     * test on the sheet's own axes, so a negative q_min dipping below it is not mistaken for the baseline.
     */
    private fun baselineY(dxf: String, poly: DxfLayoutLint.Poly): Double =
        DxfLayoutLint.parse(dxf).lines.filter {
            it.layer == OfficeLayers.nameOf("DIMENSIONS") && abs(it.y1 - it.y2) < 1e-6 &&
                it.x1 <= poly.box.x0 + 1e-6 && it.x2 >= poly.box.x1 - 1e-6
        }.minOf { it.y1 }

    /** Height of the polygon above [baseY] at its right end (q_max) and its left end (q_min), mm. */
    private fun edges(dxf: String, poly: DxfLayoutLint.Poly): Pair<Double, Double> {
        val baseY = baselineY(dxf, poly)
        val rightX = poly.pts.maxOf { it.first }
        val leftX = poly.pts.minOf { it.first }
        // The edge height is the corner furthest from the baseline, not the highest one: a negative q_min puts its
        // corner below the baseline, and maxOf would then return the baseline point and read the dip as zero.
        val right = poly.pts.filter { abs(it.first - rightX) < 1e-6 }.maxBy { abs(it.second - baseY) }.second
        val left = poly.pts.filter { abs(it.first - leftX) < 1e-6 }.maxBy { abs(it.second - baseY) }.second
        return (right - baseY) to (left - baseY)
    }

    private fun allowLineY(dxf: String, poly: DxfLayoutLint.Poly): Double {
        val baseY = baselineY(dxf, poly)
        // The lowest line above the baseline: the reference line sits just over the q_max bar. maxOf here picked the
        // plan's L dimension at the top of the sheet, which spans the same x range.
        return DxfLayoutLint.parse(dxf).lines.filter {
            it.layer == OfficeLayers.nameOf("DIMENSIONS") && abs(it.y1 - it.y2) < 1e-6 && it.y1 > baseY + 1e-6 &&
                it.x1 <= poly.box.x0 + 1e-6 && it.x2 >= poly.box.x1 - 1e-6
        }.minOf { it.y1 }
    }

    @Test
    fun `the diagram heights are the engine pressures in proportion`() {
        val dxf = render()
        val poly = pressurePoly(dxf)
        val (rightH, leftH) = edges(dxf, poly)
        // q_max / q_min = 180 / 120 = 1.5 on the sheet, whatever the scale.
        near(rightH / leftH, 1.5)
    }

    @Test
    fun `the q_allow reference line stands at q_allow over q_max times the q_max bar`() {
        val dxf = render()
        val poly = pressurePoly(dxf)
        val (rightH, _) = edges(dxf, poly)
        val allowH = allowLineY(dxf, poly) - baselineY(dxf, poly)
        // q_allow / q_max = 200 / 180.
        near(allowH / rightH, 200.0 / 180.0)
    }

    @Test
    fun `a negative q_min is drawn below the baseline and not clamped`() {
        val dxf = DxfExporter().renderToString(sheet(qMinKpa = -60.0))
        val poly = pressurePoly(dxf)
        val (rightH, leftH) = edges(dxf, poly)
        assertTrue("q_min = -60 kPa must dip below the baseline, got $leftH", leftH < -1e-6)
        // q_min / q_max = -60 / 180.
        near(leftH / rightH, -1.0 / 3.0)
    }

    @Test
    fun `with no q_allow entered the diagram is scaled on q_max and the sheet says so`() {
        val noAllow = DxfExporter().renderToString(sheet(qAllowKpa = 0.0))
        assertTrue("the sheet must say the allowable pressure is missing", texts(noAllow).contains("q_allow not entered"))
        val withAllow = DxfExporter().renderToString(sheet(qAllowKpa = qMax))
        // With q_allow = q_max the reference line is exactly the q_max bar, so the same q_max must reach the same
        // height in both runs: the scale is the sheet's own, and it falls back to q_max when q_allow is missing.
        val a = pressurePoly(noAllow)
        val b = pressurePoly(withAllow)
        near(edges(noAllow, a).first, edges(withAllow, b).first, 0.01)
    }

    // ── The section and the water table ──────────────────────────────────────

    /** The ground line: the top edge of the soil boundary the section is hatched inside. */
    private fun groundY(dxf: String): Double =
        DxfLayoutLint.parse(dxf).polys.filter { it.layer == OfficeLayers.nameOf("SOIL") }.maxOf { it.box.y1 }

    private fun waterLines(dxf: String): List<DxfLayoutLint.Seg> =
        DxfLayoutLint.parse(dxf).lines.filter { it.layer == OfficeLayers.nameOf("WATER") }

    @Test
    fun `the water line sits the entered depth below the ground line`() {
        val dxf = render()
        val water = waterLines(dxf)
        assertEquals("one water line for an entered depth", 1, water.size)
        // gwt = 2.0 m below ground level.
        near(groundY(dxf) - water.single().y1, 2000.0, 0.01)
    }

    @Test
    fun `no water line is drawn when the depth was not entered`() {
        val dxf = DxfExporter().renderToString(sheet(gwtDepthM = null))
        assertTrue("no water line may be drawn without a depth", waterLines(dxf).isEmpty())
        assertFalse("no depth label either", texts(dxf).any { it.startsWith("GWT") })
    }

    @Test
    fun `the section shows the footing thickness and the embedment as dimensions`() {
        val t = texts(render())
        assertTrue("footing thickness", t.contains("h = 600"))
        assertTrue("embedment depth", t.contains("D = 1500"))
        // The header is wrapped to the notes column, so it is read as the column reads it: the lines in order.
        assertTrue(
            "the header line repeats the entered footing",
            t.joinToString(" ").contains("FOOTING 2500 x 2000 x 600 mm, EMBEDMENT 1500 mm")
        )
    }

    // ── The plan ─────────────────────────────────────────────────────────────

    @Test
    fun `the plan is drawn at the entered length and width`() {
        val dxf = render()
        val footing = DxfLayoutLint.parse(dxf).lines.filter { it.layer == OfficeLayers.nameOf("FOOTINGS") }
        val horizontal = footing.filter { abs(it.y1 - it.y2) < 1e-6 }.map { abs(it.x2 - it.x1) }
        val vertical = footing.filter { abs(it.x1 - it.x2) < 1e-6 }.map { abs(it.y2 - it.y1) }
        // L = 2500 along the horizontal, B = 2000 along the vertical, drawn at those sizes (the plan, the section
        // footing and the pressure polygon's base all carry L).
        assertTrue("a 2500 mm horizontal edge must exist", horizontal.any { abs(it - l) < 0.01 })
        assertTrue("a 2000 mm vertical edge must exist", vertical.any { abs(it - b) < 0.01 })
        assertTrue("L on the sheet", texts(dxf).contains("L = 2500"))
        assertTrue("B on the sheet", texts(dxf).contains("B = 2000"))
    }

    @Test
    fun `the column is drawn at its entered size, along the length and the width`() {
        val dxf = render()
        val column = DxfLayoutLint.parse(dxf).lines.filter { it.layer == OfficeLayers.nameOf("COLUMNS") }
        val horizontal = column.filter { abs(it.y1 - it.y2) < 1e-6 }.map { abs(it.x2 - it.x1) }
        val vertical = column.filter { abs(it.x1 - it.x2) < 1e-6 }.map { abs(it.y2 - it.y1) }
        // 400 mm along the footing length, 600 mm along its width, on the plan and on the section stub.
        assertTrue("a 400 mm column edge along L", horizontal.any { abs(it - colL) < 0.01 })
        assertTrue("a 600 mm column edge along B", vertical.any { abs(it - colB) < 0.01 })
    }

    @Test
    fun `the pressures are labelled with the values they were drawn from`() {
        val t = texts(render())
        assertTrue(t.contains("q_max = 180 kPa"))
        assertTrue(t.contains("q_min = 120 kPa"))
        assertTrue(t.contains("q_allow = 200 kPa"))
    }

    @Test
    fun `the notes the page passes are printed on the sheet`() {
        val dxf = DxfExporter().renderToString(sheet(notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")))
        assertTrue(texts(dxf).contains("REVIEW ONLY - NOT A FABRICATION DETAIL"))
    }
}
