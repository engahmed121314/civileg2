package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign
import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign.AnchorBoltResult
import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign.Companion.AnchorFabrication
import com.civileg.app.domain.drawing.DrawingLayer
import com.civileg.app.domain.drawing.DrawingScene
import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import com.civileg.app.domain.drawing.Rect2D
import com.civileg.app.domain.drawing.SheetComposer
import com.civileg.app.domain.drawing.SheetText
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/** One anchor bolt as the engineer placed it: mm from the plate centre, x across B and y along L. */
data class AnchorBoltPosition(val xMm: Double, val yMm: Double)

/**
 * The anchor bolt plan sheet: the base plate, the column on it and the bolts, with the
 * plate size and the bolt check verdict exactly as the engine computed them.
 *
 * The engine does not design the bolt count or the bolt layout. The count is entered and
 * the sheet echoes it as entered, labelled so; the positions are entered and are drawn
 * where they were put. A layout whose count differs from the entered count, a bolt that
 * does not fit on the plate, or a bolt closer to an edge or to another bolt than the engine's
 * own minimums is refused, so the sheet cannot show a layout the check did not describe.
 * A refused result has no plate and no verdict, so it produces no sheet at all.
 */
object SteelAnchorBoltPlanSheetBuilder {

    private const val SHEET_W = SheetComposer.SHEET_WIDTH_MM
    private const val SHEET_H = SheetComposer.SHEET_HEIGHT_MM
    // The drawing area, mm on the sheet: left of the schedule, below the heading, above the margin.
    private const val AREA_MIN_X = 14.0
    private const val AREA_MAX_X = 250.0
    private const val AREA_MIN_Y = 60.0
    private const val AREA_MAX_Y = 258.0
    // Room the dimensions take outside the plate outline.
    private const val ROOM_LEFT = 22.0
    private const val ROOM_RIGHT = 16.0
    private const val ROOM_BOTTOM = 22.0
    private const val ROOM_TOP = 14.0
    private const val TABLE_X = 262.0
    private const val T_HEAD = 5.0
    private const val T_SUB = 2.6
    private const val T_ROW = 2.4
    private const val T_DIM = 2.0
    private const val T_NOTE = 2.0
    private const val T_VERDICT = 3.4

    fun build(
        plateWidthMm: Double,
        plateLengthMm: Double,
        plateThicknessMm: Double,
        columnFlangeWidthMm: Double,
        columnDepthMm: Double,
        bolts: AnchorBoltResult,
        layout: List<AnchorBoltPosition>,
        projectTitle: String = "STEEL BUILDING"
    ): DrawingScene {
        require(plateWidthMm > 0.0 && plateLengthMm > 0.0 && plateThicknessMm > 0.0) {
            "The result carries no base plate: the check was refused, so there is no anchor bolt plan"
        }
        require(bolts.numberOfBolts > 0) {
            "The anchor bolt count was not entered, so there is no anchor bolt plan"
        }
        require(layout.size == bolts.numberOfBolts) {
            "The layout holds ${layout.size} bolts but the entered count is ${bolts.numberOfBolts}"
        }
        require(columnFlangeWidthMm > 0.0 && columnDepthMm > 0.0 &&
            columnFlangeWidthMm < plateWidthMm && columnDepthMm < plateLengthMm) {
            "The column does not stand inside the plate"
        }
        val halfB = plateWidthMm / 2.0
        val halfL = plateLengthMm / 2.0
        layout.forEachIndexed { i, b ->
            require(halfB - abs(b.xMm) >= bolts.edgeDistance && halfL - abs(b.yMm) >= bolts.edgeDistance) {
                "Bolt ${i + 1} is closer to the plate edge than the ${fmt(bolts.edgeDistance)} mm the check holds"
            }
        }
        for (i in layout.indices) for (j in i + 1 until layout.size) {
            require(hypot(layout[i].xMm - layout[j].xMm, layout[i].yMm - layout[j].yMm) >= bolts.boltSpacing) {
                "Bolts ${i + 1} and ${j + 1} are closer than the ${fmt(bolts.boltSpacing)} mm spacing the check holds"
            }
        }

        // The largest standard scale at which the plate and its dimensions fill the drawing area,
        // and the plate is placed in the middle of what is left, not where the origin falls.
        val boxW = AREA_MAX_X - AREA_MIN_X - ROOM_LEFT - ROOM_RIGHT
        val boxH = AREA_MAX_Y - AREA_MIN_Y - ROOM_BOTTOM - ROOM_TOP
        val scale = SheetComposer.selectScaleFine(plateWidthMm, plateLengthMm, boxW, boxH)
        val PLAN_CX = AREA_MIN_X + ROOM_LEFT + boxW / 2.0
        val PLAN_CY = AREA_MIN_Y + ROOM_BOTTOM + boxH / 2.0
        fun x(mm: Double) = PLAN_CX + mm / scale
        fun y(mm: Double) = PLAN_CY + mm / scale
        val out = mutableListOf<Primitive>()
        fun line(a: Point2D, b: Point2D, l: DrawingLayer) = out.add(Primitive.Line(a, b, l))
        fun rect(x1: Double, y1: Double, x2: Double, y2: Double, l: DrawingLayer) = out.add(
            Primitive.Polyline(listOf(Point2D(x1, y1), Point2D(x2, y1), Point2D(x2, y2), Point2D(x1, y2)), true, l)
        )
        fun txt(s: String, px: Double, py: Double, h: Double, rot: Double = 0.0, l: DrawingLayer = DrawingLayer.TEXT) =
            out.add(Primitive.Text(s, Point2D(px, py), h, l, rotationDeg = rot))
        fun txtC(s: String, cx: Double, cy: Double, h: Double, rot: Double = 0.0, l: DrawingLayer = DrawingLayer.DIMENSION) {
            val w = SheetText.widthMm(s, h)
            if (rot == 0.0) txt(s, cx - w / 2.0, cy - h / 2.0, h, 0.0, l) else txt(s, cx - h / 2.0, cy - w / 2.0, h, rot, l)
        }
        fun tick(px: Double, py: Double) = line(Point2D(px - 0.8, py - 0.8), Point2D(px + 0.8, py + 0.8), DrawingLayer.DIMENSION)
        fun dimH(x1: Double, x2: Double, at: Double, from: Double, label: String) {
            line(Point2D(x1, from), Point2D(x1, at + 1.0), DrawingLayer.DIMENSION)
            line(Point2D(x2, from), Point2D(x2, at + 1.0), DrawingLayer.DIMENSION)
            line(Point2D(x1, at), Point2D(x2, at), DrawingLayer.DIMENSION)
            tick(x1, at); tick(x2, at)
            txtC(label, (x1 + x2) / 2.0, at + 1.9, T_DIM)
        }
        fun dimV(y1: Double, y2: Double, at: Double, from: Double, label: String) {
            line(Point2D(from, y1), Point2D(at - 1.0, y1), DrawingLayer.DIMENSION)
            line(Point2D(from, y2), Point2D(at - 1.0, y2), DrawingLayer.DIMENSION)
            line(Point2D(at, y1), Point2D(at, y2), DrawingLayer.DIMENSION)
            tick(at, y1); tick(at, y2)
            txtC(label, at - 1.9, (y1 + y2) / 2.0, T_DIM, rot = 90.0)
        }

        // The plate, the column on it, and the centre lines.
        rect(x(-halfB), y(-halfL), x(halfB), y(halfL), DrawingLayer.OUTLINE)
        rect(x(-columnFlangeWidthMm / 2), y(-columnDepthMm / 2), x(columnFlangeWidthMm / 2), y(columnDepthMm / 2), DrawingLayer.OUTLINE)
        line(Point2D(x(-halfB) - 6.0, PLAN_CY), Point2D(x(halfB) + 6.0, PLAN_CY), DrawingLayer.CENTERLINE)
        line(Point2D(PLAN_CX, y(-halfL) - 6.0), Point2D(PLAN_CX, y(halfL) + 6.0), DrawingLayer.CENTERLINE)
        // Each bolt as its hole and its own diameter, both entered.
        layout.forEach { b ->
            out.add(Primitive.Circle(Point2D(x(b.xMm), y(b.yMm)), bolts.holeDiameter / 2.0 / scale, DrawingLayer.OUTLINE))
            out.add(Primitive.Circle(Point2D(x(b.xMm), y(b.yMm)), bolts.boltDiameter / 2.0 / scale, DrawingLayer.OUTLINE))
        }

        // Dimensions: the plate, the column, and every bolt from the plate edge. All computed from entries.
        val left = x(-halfB)
        val right = x(halfB)
        val bottom = y(-halfL)
        val top = y(halfL)
        dimH(left, right, bottom - 16.0, bottom, fmt(plateWidthMm))
        dimV(bottom, top, left - 16.0, left, fmt(plateLengthMm))
        val xs = (layout.map { it.xMm }.distinct().sorted())
        val ys = (layout.map { it.yMm }.distinct().sorted())
        val xStations = listOf(-halfB) + xs + listOf(halfB)
        val yStations = listOf(-halfL) + ys + listOf(halfL)
        xStations.zipWithNext().forEach { (a, b) -> dimH(x(a), x(b), top + 7.0, top, fmt(b - a)) }
        yStations.zipWithNext().forEach { (a, b) -> dimV(y(a), y(b), right + 9.0, right, fmt(b - a)) }
        txtC("COLUMN ${fmt(columnFlangeWidthMm)} x ${fmt(columnDepthMm)}", PLAN_CX, y(-columnDepthMm / 2) - 4.0, T_DIM, l = DrawingLayer.TEXT)

        // Header and title block.
        txt("ANCHOR BOLT PLAN", 14.0, 272.0, T_HEAD)
        val tbMinX = SHEET_W - 140.0
        val tbMinY = SheetComposer.MARGIN_MM
        val tbMaxX = SHEET_W - SheetComposer.MARGIN_MM
        val tbMaxY = tbMinY + 36.0
        rect(tbMinX, tbMinY, tbMaxX, tbMaxY, DrawingLayer.TITLE_BLOCK)
        listOf(
            "PROJECT: ${projectTitle.uppercase(Locale.ROOT)}",
            "SHEET: ANCHOR BOLT PLAN",
            "SCALE: ${scaleText(scale)}     UNITS: MILLIMETRES"
        ).forEachIndexed { i, row ->
            val ry = tbMaxY - 8.0 - i * 9.0
            line(Point2D(tbMinX + 2.0, ry - 3.2), Point2D(tbMaxX - 2.0, ry - 3.2), DrawingLayer.TITLE_BLOCK)
            txt(row, tbMinX + 4.0, ry, 2.6, 0.0, DrawingLayer.TITLE_BLOCK)
        }

        // The table: what was entered, what was computed, and the verdict.
        var ty = minOf(262.0, top + 10.0)
        fun row(label: String, value: String) {
            SheetText.wrapNote("$label $value", SheetText.charsFor(SHEET_W - 12.0 - TABLE_X, T_ROW)).forEach {
                txt(it, TABLE_X, ty, T_ROW); ty -= 4.8
            }
            ty -= 1.2
        }
        txt("BASE PLATE AND ANCHOR BOLTS", TABLE_X, ty, T_SUB); ty -= 8.0
        row("PLATE", "${fmt(plateWidthMm)} x ${fmt(plateLengthMm)} x ${fmt(plateThicknessMm)} (COMPUTED)")
        row("ANCHOR BOLTS:", "${bolts.numberOfBolts} (AS ENTERED)")
        row("BOLT DIAMETER:", "${fmt(bolts.boltDiameter)} (AS ENTERED)")
        row("HOLE DIAMETER:", "${fmt(bolts.holeDiameter)} (AS ENTERED)")
        row("BOLT GRADE:", "${bolts.boltGrade} (AS ENTERED)")
        row("EMBEDMENT LENGTH:", "${fmt(bolts.embedmentLength)} (COMPUTED)")
        row("TENSION PER BOLT: REQUIRED", "${f2(bolts.requiredTension)} kN, CAPACITY ${f2(bolts.tensionCapacity)} kN (COMPUTED)")
        row("SHEAR PER BOLT: REQUIRED", "${f2(bolts.requiredShear)} kN, CAPACITY ${f2(bolts.shearCapacity)} kN (COMPUTED)")
        row("CAPACITY BASIS:", capacityBasis(bolts.strengthFactor, bolts.fabrication))
        row("LEVER ARM USED IN THE CHECK:", "${fmt(bolts.leverArm)} mm (THE ENGINE'S ESTIMATE, NOT TAKEN FROM THE LAYOUT DRAWN)")
        ty -= 2.0
        txt("ANCHOR BOLT CHECK: ${if (bolts.isSafe) "SAFE" else "NOT SAFE"}", TABLE_X, ty, T_VERDICT)
        ty -= 9.0
        SheetText.wrapNote("- THE BOLT COUNT AND THE BOLT POSITIONS ARE ENTERED BY THE ENGINEER. THE CHECK DOES NOT DESIGN THEM.",
            SheetText.charsFor(SHEET_W - 12.0 - TABLE_X, T_NOTE)).forEach { txt(it, TABLE_X, ty, T_NOTE); ty -= 4.2 }

        return DrawingScene("ANCHOR BOLT PLAN", Rect2D(0.0, 0.0, SHEET_W, SHEET_H), out)
    }

    private fun fmt(v: Double): String {
        val r = Math.round(v).toDouble()
        return if (abs(v - r) < 1e-6) r.toLong().toString() else String.format(Locale.ROOT, "%.1f", v)
    }

    private fun scaleText(s: Double): String =
        "1:" + (if (s == Math.floor(s)) s.toInt().toString() else s.toString())

    private fun f2(v: Double): String = String.format(Locale.ROOT, "%.2f", v)

    /**
     * Which basis produced the two capacities above, taken from the factor the engine actually applied to
     * them and from the fabrication that entered the design, so the sentence cannot drift away from the
     * number it describes.
     */
    private fun capacityBasis(strengthFactor: Double, fabrication: AnchorFabrication): String = when {
        strengthFactor < 1.0 ->
            "ROUND STEEL BAR (AS ENTERED), STRENGTH REDUCED 15 PER CENT, FACTOR ${f2(strengthFactor)}"
        fabrication == AnchorFabrication.NOT_ROUND_STEEL_BAR ->
            "NOT ROUND STEEL BAR (AS ENTERED), NO 15 PER CENT REDUCTION, FACTOR ${f2(strengthFactor)}"
        else ->
            "NO ROUND-STEEL-BAR REDUCTION ON THIS BASIS, FACTOR ${f2(strengthFactor)}"
    }
}
