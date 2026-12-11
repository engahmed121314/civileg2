package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign
import com.civileg.app.domain.drawing.DrawingScene
import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import com.civileg.app.domain.drawing.SheetText
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SteelAnchorBoltPlanSheetBuilderTest {

    private val designer = SteelBasePlateDesign()

    private fun input(n: Int? = 4) = SteelBasePlateDesign.ConcentricInput(
        Pu = 800.0, Mux = 20.0, Muy = 0.0, Vu = 50.0, bf = 200.0, dc = 250.0, Fy = 240.0, fpc = 25.0,
        boltDiameter = 20.0, holeDiameter = 22.0, numAnchorBolts = n
    )

    private val result = designer.designConcentricBasePlate(input(), DesignCode.ECP)
    // Entered positions: 60 mm in from each edge of the plate the engine returned.
    private val layout = run {
        val x = result.plateWidth / 2 - 60.0
        val y = result.plateLength / 2 - 60.0
        listOf(AnchorBoltPosition(-x, -y), AnchorBoltPosition(x, -y), AnchorBoltPosition(-x, y), AnchorBoltPosition(x, y))
    }

    private fun scene(r: SteelBasePlateDesign.BasePlateResult = result, l: List<AnchorBoltPosition> = layout): DrawingScene =
        SteelAnchorBoltPlanSheetBuilder.build(r.plateWidth, r.plateLength, r.plateThickness, 200.0, 250.0, r.anchorBolts, l)

    private fun DrawingScene.texts() = primitives.filterIsInstance<Primitive.Text>().map { it.text }

    private fun f2(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)

    @Test
    fun `the sheet prints the capacities and the verdict as the engine computed them`() {
        val t = scene().texts().joinToString(" | ")
        val b = result.anchorBolts
        assertTrue(t.contains(f2(b.tensionCapacity)))
        assertTrue(t.contains(f2(b.requiredTension)))
        assertTrue(t.contains(f2(b.shearCapacity)))
        assertTrue(t.contains(f2(b.requiredShear)))
        assertTrue(t.contains("ANCHOR BOLT CHECK: ${if (b.isSafe) "SAFE" else "NOT SAFE"}"))
        val unsafe = b.copy(isSafe = !b.isSafe)
        val flipped = SteelAnchorBoltPlanSheetBuilder.build(result.plateWidth, result.plateLength, result.plateThickness, 200.0, 250.0, unsafe, layout)
        assertTrue(flipped.texts().joinToString(" ").contains("ANCHOR BOLT CHECK: ${if (unsafe.isSafe) "SAFE" else "NOT SAFE"}"))
    }

    @Test
    fun `the bolt count is echoed as entered and never as a design`() {
        val t = scene().texts().joinToString(" | ")
        assertTrue(t.contains("ANCHOR BOLTS: 4 (AS ENTERED)"))
        assertFalse(t.contains("REQUIRED NUMBER"))
        assertFalse(t.contains("NUMBER OF BOLTS REQUIRED"))
    }

    @Test
    fun `the plate size is the computed one`() {
        val t = scene().texts()
        assertTrue(t.any { it.contains("${Math.round(result.plateWidth)} x ${Math.round(result.plateLength)}") })
    }

    @Test
    fun `a layout whose count differs from the entered count is refused`() {
        try { scene(l = layout.drop(1)); fail() } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("entered count")) }
    }

    @Test
    fun `a bolt closer to the edge than the check holds is refused`() {
        val near = layout.toMutableList().also { it[0] = AnchorBoltPosition(-result.plateWidth / 2 + 10.0, layout[0].yMm) }
        try { scene(l = near); fail() } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("plate edge")) }
    }

    @Test
    fun `bolts closer together than the check holds are refused`() {
        val close = layout.toMutableList().also { it[1] = AnchorBoltPosition(layout[0].xMm + 20.0, layout[0].yMm) }
        try { scene(l = close); fail() } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("spacing")) }
    }

    @Test
    fun `a refused result produces no sheet`() {
        val refused = designer.designConcentricBasePlate(input(null), DesignCode.ECP)
        assertTrue(refused.refused)
        try { scene(refused); fail() } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("no anchor bolt plan") || e.message!!.contains("no base plate")) }
    }

    @Test
    fun `the lever arm is disclosed as the engine's estimate`() {
        assertTrue(scene().texts().joinToString(" ").contains("THE ENGINE'S ESTIMATE"))
    }

    @Test
    fun `the sheet states the basis the capacities were printed on`() {
        val round = scene().texts().joinToString(" ").replace("\\s+".toRegex(), " ")
        assertTrue(round, round.contains("ROUND STEEL BAR (AS ENTERED), STRENGTH REDUCED 15 PER CENT, FACTOR 0.85"))
        assertTrue(round, round.contains(f2(result.anchorBolts.tensionCapacity)))

        // The other fabrication, designed through the engine: the row and the printed capacity move together.
        val other = designer.designConcentricBasePlate(
            input().copy(anchorFabrication = SteelBasePlateDesign.Companion.AnchorFabrication.NOT_ROUND_STEEL_BAR),
            DesignCode.ECP
        )
        val t = scene(other).texts().joinToString(" ").replace("\\s+".toRegex(), " ")
        assertTrue(t, t.contains("NOT ROUND STEEL BAR (AS ENTERED), NO 15 PER CENT REDUCTION, FACTOR 1.00"))
        assertFalse(t, t.contains("REDUCED 15 PER CENT"))
        assertTrue(t, t.contains(f2(other.anchorBolts.tensionCapacity)))
        assertFalse(t, t.contains(f2(result.anchorBolts.tensionCapacity)))
        assertEquals(0.85, result.anchorBolts.tensionCapacity / other.anchorBolts.tensionCapacity, 1e-9)
    }

    @Test
    fun `no placeholder, edition, page number or Arabic`() {
        val bad = Regex("\\b(ECP|ACI|SBC|AISC|BS|EN|ASTM|ISO)\\b|EDITION|-(19|20)\\d{2}\\b|\\bPAGE\\b|\\d+\\s+OF\\s+\\d+|[\\u0600-\\u06FF]")
        scene().texts().forEach { s ->
            assertTrue(s.isNotBlank())
            assertFalse("in: $s", bad.containsMatchIn(s.uppercase()))
            listOf("TBD", "N/A", "NOT ASSESSED", "??", "XXX").forEach { assertFalse(s.uppercase().contains(it)) }
        }
    }

    @Test
    fun `no two texts overlap`() {
        val texts = scene().primitives.filterIsInstance<Primitive.Text>()
        fun box(t: Primitive.Text): List<Double> {
            val w = SheetText.widthMm(t.text, t.heightMm)
            return if (t.rotationDeg == 0.0) listOf(t.position.x, t.position.y, t.position.x + w, t.position.y + t.heightMm)
            else listOf(t.position.x, t.position.y, t.position.x + t.heightMm, t.position.y + w)
        }
        val clashes = mutableListOf<String>()
        for (i in texts.indices) for (j in i + 1 until texts.size) {
            val a = box(texts[i]); val b = box(texts[j]); val pad = 0.25
            if (a[0] < b[2] - pad && b[0] < a[2] - pad && a[1] < b[3] - pad && b[1] < a[3] - pad)
                clashes.add("'${texts[i].text}' covers '${texts[j].text}'")
        }
        assertTrue(clashes.joinToString("; "), clashes.isEmpty())
    }

    @Test
    fun `dimension chains add up to the plate`() {
        val t = scene().texts()
        assertEquals(1, t.count { it == "${Math.round(result.plateWidth)}" })
        assertTrue(t.contains("${Math.round(result.plateLength)}"))
    }

    @Test
    fun `every primitive is one the renderers draw`() {
        scene().primitives.forEach {
            assertTrue(it is Primitive.Line || it is Primitive.Polyline || it is Primitive.Circle || it is Primitive.Text)
        }
    }

    @Test
    fun `the scale is the largest standard one at which the plate and its dimensions fit`() {
        val t = scene().texts().joinToString(" | ")
        // 350 x 400 in a 198 x 162 mm box needs 1:2.5 and cannot take 1:2.
        assertTrue(t.contains("SCALE: 1:2.5"))
        assertEquals(2.5, com.civileg.app.domain.drawing.SheetComposer.selectScaleFine(350.0, 400.0, 198.0, 162.0), 1e-9)
        assertEquals(1.0, com.civileg.app.domain.drawing.SheetComposer.selectScaleFine(100.0, 100.0, 200.0, 200.0), 1e-9)
        // The scales the other sheets pick from have not moved.
        assertEquals(10.0, com.civileg.app.domain.drawing.SheetComposer.selectScale(80.0, 80.0, 200.0, 200.0), 1e-9)
    }

    @Test
    fun `the scale is stated once`() {
        assertEquals(1, scene().texts().count { it.contains("SCALE") })
    }

    @Test
    fun `the plate fills the drawing area`() {
        val s = scene()
        val plate = s.primitives.filterIsInstance<Primitive.Polyline>().maxByOrNull { poly ->
            (poly.points.maxOf { it.x } - poly.points.minOf { it.x }) * (poly.points.maxOf { it.y } - poly.points.minOf { it.y })
        }!!
        val w = plate.points.maxOf { it.x } - plate.points.minOf { it.x }
        assertTrue("the plate is only $w mm wide on the sheet", w >= 120.0)
    }

    @Test
    fun `print the sheet primitives for rendering`() {
        fun pt(p: Point2D) = "[${p.x},${p.y}]"
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        val items = scene().primitives.map { p ->
            when (p) {
                is Primitive.Line -> "{\"t\":\"line\",\"l\":\"${p.layer.name}\",\"w\":${p.layer.lineweightMm},\"p\":[${pt(p.p1)},${pt(p.p2)}]}"
                is Primitive.Polyline -> "{\"t\":\"poly\",\"l\":\"${p.layer.name}\",\"w\":${p.layer.lineweightMm},\"p\":[${p.points.joinToString(",") { pt(it) }}]}"
                is Primitive.Circle -> "{\"t\":\"circle\",\"l\":\"${p.layer.name}\",\"w\":${p.layer.lineweightMm},\"c\":${pt(p.center)},\"r\":${p.radius}}"
                is Primitive.Text -> "{\"t\":\"text\",\"l\":\"${p.layer.name}\",\"h\":${p.heightMm},\"rot\":${p.rotationDeg},\"p\":${pt(p.position)},\"s\":\"${esc(p.text)}\"}"
                else -> "{\"t\":\"other\"}"
            }
        }
        println("PLAN_SCENE_JSON {\"w\":420.0,\"h\":297.0,\"items\":[${items.joinToString(",")}]}")
    }
}
