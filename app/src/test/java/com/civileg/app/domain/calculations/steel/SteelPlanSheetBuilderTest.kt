package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.drawing.DrawingScene
import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import com.civileg.app.domain.drawing.Rect2D
import com.civileg.app.domain.drawing.SheetText
import com.civileg.core.engine.steel.building.AxisChain
import com.civileg.core.engine.steel.building.PlanDirection
import com.civileg.core.engine.steel.building.SteelBuildingModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pins the +0.00 sheet: that every position on it comes out of the model, that the five
 * things the grid cannot hold are drawn and dimensioned, that a member without a section is
 * left unlabelled rather than stood in for, and that the drawing follows the model when a
 * spacing changes.
 *
 * The plan content below is entered data standing in for the content of the reference sheet:
 * it exercises each of the five, and none of it is a design result.
 */
class SteelPlanSheetBuilderTest {

    private val model = SteelBuildingModel.referenceBuilding()

    private fun plan(): SteelFloorPlan = SteelFloorPlan(
        levelMm = 0.0,
        primaryBeamSections = buildMap {
            listOf("A", "B", "C", "D", "E", "F").forEach { put(it, "HEB 300") }
            listOf("1", "2", "3", "4", "5", "6").forEach { put(it, "IPE 400") }
        },
        secondaryLines = listOf(
            SecondaryBeamLine("S1", PlanDirection.LONG, "2", 2000.0, "B", "E", "IPE 300"),
            SecondaryBeamLine("S2", PlanDirection.SHORT, "C", 3000.0, "2", "5", "IPE 300")
        ),
        openings = listOf(
            PlanOpening(
                id = "O1", minXMm = 8000.0, minYMm = 8000.0, widthMm = 4000.0, depthMm = 3500.0,
                trims = listOf(
                    OpeningTrim(OpeningSide.SOUTH, "T1", "IPE 200"),
                    OpeningTrim(OpeningSide.NORTH, "T2", "IPE 200"),
                    OpeningTrim(OpeningSide.WEST, "T3", "IPE 200"),
                    OpeningTrim(OpeningSide.EAST, "T4", "IPE 200")
                )
            ),
            PlanOpening(
                id = "O2", minXMm = 21000.0, minYMm = 18000.0, widthMm = 2000.0, depthMm = 2000.0,
                trims = listOf(
                    OpeningTrim(OpeningSide.SOUTH, "T5", "IPE 200"),
                    OpeningTrim(OpeningSide.NORTH, "T6", "IPE 200"),
                    OpeningTrim(OpeningSide.WEST, "T7", "IPE 200"),
                    OpeningTrim(OpeningSide.EAST, "T8", "IPE 200")
                )
            )
        ),
        offGridMembers = listOf(OffGridMember("M1", 34500.0, 0.0, 34500.0, 30950.0, "HEB 200", "EDGE BEAM"))
    )

    private fun sheet(): SteelPlanSheet = SteelPlanSheetBuilder.build(model, plan())

    private fun DrawingScene.texts(): List<String> =
        primitives.filterIsInstance<Primitive.Text>().map { it.text }

    private fun DrawingScene.circlesOfRadius(r: Double) =
        primitives.filterIsInstance<Primitive.Circle>().filter { Math.abs(it.radius - r) < 1e-9 }

    private fun DrawingScene.lines(): List<Primitive.Line> = primitives.filterIsInstance<Primitive.Line>()

    // ------------------------------------------------------------------ the plan

    @Test
    fun `the sheet is A3 landscape and every primitive is on it`() {
        val s = sheet()
        assertEquals(420.0, s.scene.bounds.maxX, 1e-9)
        assertEquals(297.0, s.scene.bounds.maxY, 1e-9)
        s.scene.primitives.forEach { prim ->
            val points = when (prim) {
                is Primitive.Line -> listOf(prim.p1, prim.p2)
                is Primitive.Polyline -> prim.points
                is Primitive.Circle -> listOf(prim.center)
                is Primitive.Text -> listOf(prim.position)
                else -> emptyList()
            }
            points.forEach { pt ->
                assertTrue("a primitive sits at x=${pt.x} off the sheet", pt.x >= 0.0 && pt.x <= 420.0)
                assertTrue("a primitive sits at y=${pt.y} off the sheet", pt.y >= 0.0 && pt.y <= 297.0)
            }
        }
    }

    @Test
    fun `the plan is drawn at the largest standard scale that fits`() {
        assertEquals(200, sheet().scaleDenominator)
        assertTrue(sheet().scene.texts().contains("SCALE 1:200     UNITS: MILLIMETRES"))
    }

    @Test
    fun `every axis gets a bubble and the framing is drawn on each axis`() {
        val s = sheet()
        val bubbles = s.scene.circlesOfRadius(3.5)
        assertEquals(12, bubbles.size)
        listOf("A", "B", "C", "D", "E", "F", "1", "2", "3", "4", "5", "6").forEach { label ->
            assertTrue("axis $label has no bubble label", s.scene.texts().contains(label))
        }
        // One solid framing line per axis: 6 lettered plus 6 numbered.
        val solid = s.scene.lines().filter { it.layer.name == "0_OUTLINE" }
        assertTrue("the framing lines are missing", solid.size >= 12)
    }

    @Test
    fun `thirty-six column positions are marked`() {
        assertEquals(36, sheet().scene.circlesOfRadius(1.0).size)
    }

    @Test
    fun `the dimension chains print the entered spacings and the overall dimensions`() {
        val texts = sheet().scene.texts()
        assertEquals(6, texts.count { it == "6600" })
        assertEquals(3, texts.count { it == "6000" })
        assertEquals(1, texts.count { it == "6350" })
        assertEquals(1, texts.count { it == "33000" })
        assertEquals(1, texts.count { it == "30950" })
    }

    @Test
    fun `a secondary beam line is drawn inside its bay and dimensioned from the axis it starts on`() {
        val s = sheet()
        val texts = s.scene.texts()
        // S1 runs along X at 2000 mm from axis 2 (axis 2 is at 6600), so sheet y = 92 + 8600/200.
        val y1 = 92.0 + 8600.0 / 200.0
        assertTrue(
            "S1 is not drawn at its offset",
            s.scene.lines().any { it.layer.name == "0_OUTLINE" && Math.abs(it.p1.y - y1) < 1e-9 && Math.abs(it.p2.y - y1) < 1e-9 }
        )
        // S2 runs along Y at 3000 mm from axis C (axis C is at 13200), so sheet x = 38 + 16200/200.
        val x2 = 38.0 + 16200.0 / 200.0
        assertTrue(
            "S2 is not drawn at its offset",
            s.scene.lines().any { it.layer.name == "0_OUTLINE" && Math.abs(it.p1.x - x2) < 1e-9 && Math.abs(it.p2.x - x2) < 1e-9 }
        )
        assertTrue("the S1 offset is not dimensioned", texts.contains("2000"))
        assertTrue("the S2 offset is not dimensioned", texts.contains("3000"))
        assertEquals(2, texts.count { it == "IPE 300" })
    }

    @Test
    fun `an opening is drawn with its framing and its own dimensions`() {
        val s = sheet()
        val texts = s.scene.texts()
        assertTrue(texts.contains("O1  4000 x 3500"))
        assertTrue(texts.contains("O2  2000 x 2000"))
        // A mark is lettered inside an opening only where there is room to read it. O1 has the
        // room; O2 does not, so its trims are read from the opening legend instead of four marks
        // crowded into one square.
        listOf("T1", "T2", "T3", "T4").forEach { mark ->
            assertTrue("trim $mark is not marked on the sheet", texts.contains(mark))
        }
        val o2x1 = 38.0 + 21000.0 / 200.0
        val o2x2 = 38.0 + 23000.0 / 200.0
        val o2y1 = 92.0 + 18000.0 / 200.0
        val o2y2 = 92.0 + 20000.0 / 200.0
        s.scene.primitives.filterIsInstance<Primitive.Text>().forEach { text ->
            val inside = text.position.x > o2x1 && text.position.x < o2x2 && text.position.y > o2y1 && text.position.y < o2y2
            assertFalse("'${text.text}' is lettered inside the small opening O2", inside)
        }
        // Its own dimensions: the size, and the offset from the nearest axis in each direction.
        assertTrue(texts.contains("4000"))
        assertTrue(texts.contains("3500"))
        assertTrue("the opening is not dimensioned from the axis on its left", texts.contains("1400"))
        // The four edges of O1 are drawn as the opening itself.
        val x1 = 38.0 + 8000.0 / 200.0
        val x2 = 38.0 + 12000.0 / 200.0
        val y1 = 92.0 + 8000.0 / 200.0
        val y2 = 92.0 + 11500.0 / 200.0
        val openingRect = s.scene.primitives.filterIsInstance<Primitive.Polyline>().any { poly ->
            val xs = poly.points.map { it.x }
            val ys = poly.points.map { it.y }
            poly.isClosed && xs.size == 4 && ys.size == 4 &&
                Math.abs(xs.min() - x1) < 1e-9 && Math.abs(xs.max() - x2) < 1e-9 &&
                Math.abs(ys.min() - y1) < 1e-9 && Math.abs(ys.max() - y2) < 1e-9
        }
        assertTrue("the opening is not drawn at its entered rectangle", openingRect)
        // The legend names the framing section of each opening once, not once per trim.
        assertTrue(texts.contains("TRIM T1-T4 IPE 200"))
        assertTrue(texts.contains("TRIM T5-T8 IPE 200"))
    }

    @Test
    fun `a member outside the grid is drawn between its explicit nodes and dimensioned from the axis`() {
        val s = sheet()
        val texts = s.scene.texts()
        assertTrue(texts.contains("M1  HEB 200"))
        assertTrue("the member does not say what it is", texts.contains("EDGE BEAM"))
        assertTrue("the member is not placed in the schedule", texts.contains("AT 1500 FROM AXIS F"))
        val x = 38.0 + 34500.0 / 200.0
        assertTrue(
            "M1 is not drawn at its nodes",
            s.scene.lines().any { Math.abs(it.p1.x - x) < 1e-9 && Math.abs(it.p2.x - x) < 1e-9 }
        )
        assertTrue("M1 is not dimensioned from axis F", texts.contains("1500"))
        // Its two nodes are marked.
        assertEquals(2, s.scene.circlesOfRadius(0.9).size)
    }

    @Test
    fun `a beam is drawn only where it exists, so it stops at an opening`() {
        val s = sheet()
        val axisFourY = 92.0 + 18600.0 / 200.0
        val holeStart = 38.0 + 21000.0 / 200.0
        val holeEnd = 38.0 + 23000.0 / 200.0
        val crossing = s.scene.lines().filter { line ->
            line.layer.name == "0_OUTLINE" &&
                Math.abs(line.p1.y - axisFourY) < 1e-9 && Math.abs(line.p2.y - axisFourY) < 1e-9 &&
                minOf(line.p1.x, line.p2.x) < holeStart && maxOf(line.p1.x, line.p2.x) > holeEnd
        }
        assertTrue("the beam on axis 4 is drawn straight through the opening O2", crossing.isEmpty())
        // It is still drawn on both sides of the hole.
        val bothSides = s.scene.lines().filter { line ->
            line.layer.name == "0_OUTLINE" &&
                Math.abs(line.p1.y - axisFourY) < 1e-9 && Math.abs(line.p2.y - axisFourY) < 1e-9
        }
        assertEquals(2, bothSides.size)
    }

    @Test
    fun `a beam label is placed on a stretch of its line that no opening covers`() {
        val s = sheet()
        val openingRects = s.scene.primitives.filterIsInstance<Primitive.Polyline>()
            .filter { it.isClosed && it.points.size == 4 }
            .map { poly ->
                Rect2D(
                    poly.points.minOf { it.x }, poly.points.minOf { it.y },
                    poly.points.maxOf { it.x }, poly.points.maxOf { it.y }
                )
            }
        s.scene.primitives.filterIsInstance<Primitive.Text>()
            .filter { it.text == "IPE 400" || it.text == "HEB 300" }
            .forEach { label ->
                openingRects.forEach { rect ->
                    val inside = label.position.x > rect.minX && label.position.x < rect.maxX &&
                        label.position.y > rect.minY && label.position.y < rect.maxY
                    assertFalse("the beam label '${label.text}' sits inside an opening at ${label.position}", inside)
                }
            }
        // One member outside the grid is dimensioned once, not once per node.
        assertEquals(1, s.scene.texts().count { it == "1500" })
    }

    @Test
    fun `each member prints the section in its slot`() {
        val texts = sheet().scene.texts()
        assertEquals(6, texts.count { it == "HEB 300" })
        assertEquals(6, texts.count { it == "IPE 400" })
    }

    @Test
    fun `a member with an empty slot is drawn unlabelled and reported, never stood in for`() {
        val s = SteelPlanSheetBuilder.build(model, plan().copy(primaryBeamSections = emptyMap()))
        assertFalse(s.scene.texts().contains("HEB 300"))
        assertFalse(s.scene.texts().contains("IPE 400"))
        assertEquals(12, s.membersWithoutSection.size)
        // The framing is still drawn: an empty slot hides a label, not a member.
        assertTrue(s.scene.lines().count { it.layer.name == "0_OUTLINE" } >= 12)
    }

    @Test
    fun `the level tag, the header and the title block carry the level and the scale`() {
        val s = sheet()
        assertEquals("+0.00", s.levelTag)
        assertTrue(s.scene.texts().contains("FLOOR PLAN AT +0.00"))
        assertTrue(s.scene.texts().contains("SHEET: FLOOR PLAN AT +0.00"))
        assertTrue(s.scene.texts().contains("+0.00"))
        assertTrue(s.scene.texts().contains("PROJECT: STEEL BUILDING"))
    }

    @Test
    fun `the 3D thumbnail draws the building from the same model`() {
        val s = sheet()
        assertTrue(s.scene.texts().contains("3D VIEW"))
        val inside = s.scene.lines().filter { it.p1.x in 240.0..352.0 && it.p1.y in 168.0..278.0 }
        assertTrue("the thumbnail is empty", inside.size >= 48)
    }

    // ------------------------------------------------------------------ the drawing follows the model

    @Test
    fun `changing a spacing in the model moves the drawing with it`() {
        val wider = model.copy(
            shortDirection = AxisChain(
                labels = listOf("1", "2", "3", "4", "5", "6"),
                spacingsMm = listOf(6600.0, 6000.0, 6000.0, 6000.0, 7000.0)
            )
        )
        val s = SteelPlanSheetBuilder.build(wider, plan())
        val texts = s.scene.texts()
        assertTrue("the new bay is not dimensioned", texts.contains("7000"))
        assertTrue("the overall width did not follow the model", texts.contains("31600"))
        assertFalse("the old overall width is still printed", texts.contains("30950"))
        // Axis 6 and the column line on it moved with the model: 38 + 33000/200, 92 + 31600/200.
        assertTrue(
            "the column on axis 6 did not move",
            s.scene.circlesOfRadius(1.0).any { Math.abs(it.center.x - 203.0) < 1e-9 && Math.abs(it.center.y - 250.0) < 1e-9 }
        )
    }

    // ------------------------------------------------------------------ what the sheet refuses

    @Test
    fun `a secondary line outside its bay is refused`() {
        refusedSecondary(plan().secondaryLines.first().copy(offsetMm = 0.0))
        refusedSecondary(plan().secondaryLines.first().copy(offsetMm = 6600.0))
        refusedSecondary(plan().secondaryLines.first().copy(offsetMm = 9000.0))
    }

    @Test
    fun `a secondary line measured from an axis of the wrong chain is refused`() {
        refusedSecondary(plan().secondaryLines.first().copy(measuredFromAxis = "B"))
        refusedSecondary(plan().secondaryLines.first().copy(spanToAxis = "9"))
    }

    @Test
    fun `a section the table does not hold is refused`() {
        expectRefusal("IPE 999") {
            SteelPlanSheetBuilder.build(model, plan().copy(primaryBeamSections = mapOf("A" to "IPE 999")))
        }
        expectRefusal("IPE 999") {
            SteelPlanSheetBuilder.build(model, plan().copy(offGridMembers = listOf(OffGridMember("M2", 34000.0, 0.0, 34000.0, 5000.0, "IPE 999", "EDGE BEAM"))))
        }
    }

    @Test
    fun `an opening that swallows a column is refused`() {
        val overColumn = PlanOpening(
            id = "O3", minXMm = 12000.0, minYMm = 5000.0, widthMm = 2000.0, depthMm = 2000.0,
            trims = listOf(
                OpeningTrim(OpeningSide.SOUTH, "T9"), OpeningTrim(OpeningSide.NORTH, "T10"),
                OpeningTrim(OpeningSide.WEST, "T11"), OpeningTrim(OpeningSide.EAST, "T12")
            )
        )
        expectRefusal("column line") {
            SteelPlanSheetBuilder.build(model, plan().copy(openings = listOf(overColumn)))
        }
    }

    @Test
    fun `an opening outside the plan or on top of another is refused`() {
        expectRefusal("across a plan") {
            SteelPlanSheetBuilder.build(model, plan().copy(openings = listOf(plan().openings.first().copy(minXMm = 32000.0))))
        }
        expectRefusal("overlap") {
            SteelPlanSheetBuilder.build(model, plan().copy(openings = listOf(plan().openings[0], plan().openings[1].copy(minXMm = 9000.0, minYMm = 9000.0))))
        }
    }

    @Test
    fun `an opening without four distinct trims is refused`() {
        try {
            PlanOpening(
                id = "O4", minXMm = 0.0, minYMm = 0.0, widthMm = 1000.0, depthMm = 1000.0,
                trims = listOf(OpeningTrim(OpeningSide.SOUTH, "T1"), OpeningTrim(OpeningSide.NORTH, "T2"), OpeningTrim(OpeningSide.WEST, "T3"))
            )
            fail("expected the opening to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("one trim member per side"))
        }
    }

    @Test
    fun `a level that is not in the model is refused`() {
        expectRefusal("not one of the model's levels") {
            SteelPlanSheetBuilder.build(model, plan().copy(levelMm = 5000.0))
        }
    }

    @Test
    fun `a plan naming an axis the model does not hold is refused`() {
        expectRefusal("does not hold") {
            SteelPlanSheetBuilder.build(model, plan().copy(primaryBeamSections = mapOf("G" to "IPE 300")))
        }
    }

    @Test
    fun `an off-grid member with both ends on one node is refused`() {
        try {
            OffGridMember("M2", 34000.0, 0.0, 34000.0, 0.0, "IPE 300", "EDGE BEAM")
            fail("expected the member to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("same node"))
        }
    }

    @Test
    fun `an off-grid member with no description is refused`() {
        try {
            OffGridMember("M2", 34000.0, 0.0, 34000.0, 5000.0, "IPE 300", "  ")
            fail("expected the member to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("description"))
        }
    }

    // ------------------------------------------------------------------ a sheet a reader can add up

    @Test
    fun `the dimension chain adds up to the overall the sheet prints`() {
        val s = sheet()
        val texts = s.scene.texts()
        val short = model.shortDirection
        assertEquals(listOf(6600.0, 6000.0, 6000.0, 6000.0, 6350.0), short.spacingsMm)
        assertEquals(30950.0, short.overallMm, 1e-9)
        assertEquals("the entered bays do not add up to the overall", short.spacingsMm.sum(), short.overallMm, 1e-9)
        // Every bay is printed as many times as the chain holds it, and the overall is printed, so
        // a reader who adds the chain lands on the overall and not on a third number.
        short.spacingsMm.groupingBy { it }.eachCount().forEach { (spacing, count) ->
            val printed = texts.count { it == mmText(spacing) }
            assertTrue("the bay $spacing is printed $printed time(s), not $count", printed >= count)
        }
        assertTrue("the overall is not printed", texts.contains("30950"))
        assertTrue("the long direction overall is not printed", texts.contains("33000"))
    }

    @Test
    fun `no two texts on the sheet overlap`() {
        val texts = sheet().scene.primitives.filterIsInstance<Primitive.Text>()
        fun box(t: Primitive.Text): List<Double> {
            val w = SheetText.widthMm(t.text, t.heightMm)
            return if (t.rotationDeg == 0.0) {
                listOf(t.position.x, t.position.y, t.position.x + w, t.position.y + t.heightMm)
            } else {
                listOf(t.position.x, t.position.y, t.position.x + t.heightMm, t.position.y + w)
            }
        }
        val boxes = texts.map { it to box(it) }
        val clashes = mutableListOf<String>()
        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val (ti, a) = boxes[i]
                val (tj, b) = boxes[j]
                val pad = 0.25
                if (a[0] < b[2] - pad && b[0] < a[2] - pad && a[1] < b[3] - pad && b[1] < a[3] - pad) {
                    clashes.add("'${ti.text}' at (${ti.position.x}, ${ti.position.y}) covers '${tj.text}'")
                }
            }
        }
        assertTrue("text is lettered over other text: ${clashes.joinToString("; ")}", clashes.isEmpty())
    }

    @Test
    fun `the notes do not deny the spacings the sheet prints`() {
        val all = sheet().scene.texts().joinToString(" ")
        assertFalse("a note says the spacings are not on the sheet", all.contains("NOT REPEATED"))
        assertTrue("the openings are not explained", all.contains("DIMENSIONED TO THE NEAREST AXIS"))
    }

    // ------------------------------------------------------------------ what the sheet may not print

    @Test
    fun `nothing on the sheet is a placeholder, an edition year or a page number`() {
        val texts = sheet().scene.texts()
        assertTrue("the sheet is empty", texts.size > 70)
        val editionShape = Regex("\\b(ECP|ACI|SBC|AISC|BS|EN|ASTM|ISO)\\b|\\bEDITION\\b|-(19|20)\\d{2}\\b")
        val pagePattern = Regex("\\b\\d+\\s+OF\\s+\\d+\\b")
        texts.forEach { text ->
            assertTrue("blank text on the sheet", text.isNotBlank())
            listOf("TBD", "N/A", "NOT ASSESSED", "UNVERIFIED", "??", "XXX").forEach { stand ->
                assertFalse("the sheet carries the stand-in '$stand' in: $text", text.uppercase().contains(stand))
            }
            // A year-shaped dimension is a dimension; a code name, the word EDITION or a
            // dash-year is an edition, and no sheet may carry one.
            assertFalse("the sheet carries an edition in: $text", editionShape.containsMatchIn(text.uppercase()))
            assertFalse("the sheet carries a page number in: $text", pagePattern.containsMatchIn(text))
            assertFalse("the sheet carries a page reference in: $text", text.uppercase().contains("PAGE"))
        }
    }

    @Test
    fun `the exported sheet is English only`() {
        val arabic = Regex("[\\u0600-\\u06FF]")
        sheet().scene.texts().forEach { text ->
            assertFalse("Arabic text on an exported sheet: $text", arabic.containsMatchIn(text))
        }
    }

    @Test
    fun `every primitive is one the renderers handle`() {
        sheet().scene.primitives.forEach { prim ->
            assertTrue(
                "the sheet uses ${prim::class.simpleName}, which no renderer draws",
                prim is Primitive.Line || prim is Primitive.Polyline || prim is Primitive.Circle || prim is Primitive.Text
            )
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun mmText(value: Double): String {
        val rounded = Math.round(value).toDouble()
        return if (Math.abs(value - rounded) < 1e-6) rounded.toLong().toString() else value.toString()
    }

    private fun refusedSecondary(line: SecondaryBeamLine) {
        expectRefusal("Secondary beam") {
            SteelPlanSheetBuilder.build(model, plan().copy(secondaryLines = listOf(line)))
        }
    }

    private fun expectRefusal(fragment: String, block: () -> Unit) {
        try {
            block()
            fail("expected the sheet to be refused with a message containing '$fragment'")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
            assertTrue("refusal said '${expected.message}'", expected.message!!.contains(fragment))
        }
    }

    /**
     * Prints the built sheet as JSON so the drawing can be rendered and looked at outside the
     * app. This is how the sheet is inspected while there is no screen for it yet.
     */
    @Test
    fun `print the sheet primitives for rendering`() {
        println(sceneJson(sheet().scene))
    }

    private fun sceneJson(scene: DrawingScene): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        fun pt(p: Point2D) = "[${p.x},${p.y}]"
        val items = scene.primitives.map { prim ->
            when (prim) {
                is Primitive.Line ->
                    "{\"t\":\"line\",\"l\":\"${prim.layer.name}\",\"w\":${prim.layer.lineweightMm},\"p\":[${pt(prim.p1)},${pt(prim.p2)}]}"
                is Primitive.Polyline ->
                    "{\"t\":\"poly\",\"l\":\"${prim.layer.name}\",\"w\":${prim.layer.lineweightMm},\"p\":[${prim.points.joinToString(",") { pt(it) }}]}"
                is Primitive.Circle ->
                    "{\"t\":\"circle\",\"l\":\"${prim.layer.name}\",\"w\":${prim.layer.lineweightMm},\"c\":${pt(prim.center)},\"r\":${prim.radius}}"
                is Primitive.Text ->
                    "{\"t\":\"text\",\"l\":\"${prim.layer.name}\",\"h\":${prim.heightMm},\"rot\":${prim.rotationDeg},\"p\":${pt(prim.position)},\"s\":\"${esc(prim.text)}\"}"
                else -> "{\"t\":\"other\"}"
            }
        }
        return "PLAN_SCENE_JSON {\"w\":${scene.bounds.maxX},\"h\":${scene.bounds.maxY},\"items\":[${items.joinToString(",")}]}"
    }
}
