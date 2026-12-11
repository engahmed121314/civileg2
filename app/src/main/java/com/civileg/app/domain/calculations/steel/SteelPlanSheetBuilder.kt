package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.drawing.DrawingLayer
import com.civileg.app.domain.drawing.DrawingScene
import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import com.civileg.app.domain.drawing.Rect2D
import com.civileg.app.domain.drawing.SheetComposer
import com.civileg.app.domain.drawing.SheetText
import com.civileg.app.utils.SteelTables
import com.civileg.core.engine.steel.building.PlanDirection
import com.civileg.core.engine.steel.building.SteelBuildingModel
import com.civileg.core.engine.steel.building.levelTag
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The +0.00 floor plan sheet: the plan, its members, its openings and its annotation, all
 * built from one [SteelBuildingModel] and one [SteelFloorPlan].
 *
 * Every number the sheet prints is either entered (an axis label, a spacing, a level, an
 * offset, an opening size, a section) or computed from those entries (an overall dimension,
 * an axis position, an offset to the nearest axis, the scale). Nothing on the sheet is a
 * placeholder: a member whose section slot is empty is drawn and left unlabelled, and the
 * sheet reports it in [SteelPlanSheet.membersWithoutSection] instead of printing a stand-in.
 *
 * The sheet is drawn in millimetres on an A3 landscape sheet, so every coordinate handed to
 * a primitive is a position on the sheet, not a position in the building.
 */
object SteelPlanSheetBuilder {

    // Sheet layout, mm on the A3 sheet.
    private const val SHEET_W = SheetComposer.SHEET_WIDTH_MM
    private const val SHEET_H = SheetComposer.SHEET_HEIGHT_MM
    private const val PLAN_ORIGIN_X = 38.0
    private const val PLAN_ORIGIN_Y = 92.0
    private const val PLAN_BOX_W = 235.0
    private const val PLAN_BOX_H = 190.0
    private const val BUBBLE_R = 3.5
    private const val CHAIN_NEAR = 6.0
    private const val CHAIN_FAR = 14.0
    private const val BUBBLE_GAP_TOP = 9.0
    private const val BUBBLE_GAP_LEFT = 22.0
    private const val RIGHT_COLUMN_X = 240.0
    private const val HEADER_Y = 272.0
    private val THUMB_BOX = Rect2D(RIGHT_COLUMN_X, 168.0, 352.0, 278.0)

    // Text heights, mm on the sheet.
    private const val T_DIM = 2.0
    private const val T_LABEL = 1.9
    private const val T_BUBBLE = 2.6
    private const val T_MARK = 1.8
    private const val T_NOTE = 2.0
    private const val T_TB = 2.6
    private const val T_HEAD = 5.0
    private const val T_SUB = 2.6

    // Drafting limits, mm on the sheet.
    /** An opening smaller than this on paper is named by a leader; its marks are read from the legend. */
    private const val MARK_BOX_MIN = 14.0
    /** How far a dimension line moves out when its text would land on text already on the sheet. */
    private const val DIM_STEP = 5.0
    private const val MAX_DIM_STEPS = 5
    /** The narrowest a trim band is drawn, so a trim reads as a member and not as the opening edge. */
    private const val TRIM_BAND_MIN = 0.6
    /** Text closer than this on the sheet counts as touching. */
    private const val TEXT_PAD = 0.25

    /**
     * Builds the +0.00 plan sheet. [projectTitle] is entered: it is the only line on the
     * title block the model does not carry.
     */
    fun build(
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        projectTitle: String = "STEEL BUILDING"
    ): SteelPlanSheet {
        plan.validate(model)

        val scale = SheetComposer.selectScale(model.overallLengthMm, model.overallWidthMm, PLAN_BOX_W, PLAN_BOX_H)
        val p = Projection(scale, PLAN_ORIGIN_X, PLAN_ORIGIN_Y)
        val right = p.x(model.overallLengthMm)
        val top = p.y(model.overallWidthMm)
        require(top + BUBBLE_GAP_TOP + BUBBLE_R < HEADER_Y - 8.0) {
            "The plan is ${model.overallWidthMm} mm across, which does not fit this sheet at 1:${scale.toInt()}"
        }
        require(right + BUBBLE_R + 6.0 < RIGHT_COLUMN_X) {
            "The plan is ${model.overallLengthMm} mm long, which does not fit this sheet at 1:${scale.toInt()}"
        }

        val out = mutableListOf<Primitive>()
        val level = plan.levelMm

        drawAxesAndBeams(p, model, plan, out)
        drawColumns(p, model, out)
        drawPrimaryBeamLabels(p, model, plan, out)
        drawSecondaryLines(p, model, plan, out)
        drawOpenings(p, model, plan, out)
        drawOffGridMembers(p, model, plan, out)
        drawChains(p, model, out)
        drawLevelTag(PLAN_ORIGIN_X + 5.0, PLAN_ORIGIN_Y + 4.0, level, out)
        drawHeader(level, scale, out)
        drawTitleBlock(projectTitle, level, scale, out)
        drawNotes(out)
        val legendEnd = drawOpeningLegend(plan, out)
        drawMemberLegend(model, plan, legendEnd - 3.0, out)
        drawThumbnail(model, plan, out)

        val membersWithoutSection = buildList {
            model.longAxes.forEach { axis ->
                if (plan.primaryBeamSections[axis.label] == null) add("beam on axis ${axis.label}")
            }
            model.shortAxes.forEach { axis ->
                if (plan.primaryBeamSections[axis.label] == null) add("beam on axis ${axis.label}")
            }
            plan.secondaryLines.filter { it.section == null }.forEach { add("secondary beam ${it.id}") }
            plan.openings.forEach { opening ->
                opening.trims.filter { it.section == null }.forEach { add("trim ${it.mark} of opening ${opening.id}") }
            }
            plan.offGridMembers.filter { it.section == null }.forEach { add("member ${it.mark}") }
        }

        val scene = DrawingScene(
            title = "FLOOR PLAN AT ${levelTag(level)}",
            bounds = Rect2D(0.0, 0.0, SHEET_W, SHEET_H),
            primitives = out
        )
        return SteelPlanSheet(
            scene = scene,
            levelTag = levelTag(level),
            scaleDenominator = scale.toInt(),
            membersWithoutSection = membersWithoutSection
        )
    }

    // ---------------------------------------------------------------- the plan itself

    private fun drawAxesAndBeams(p: Projection, model: SteelBuildingModel, plan: SteelFloorPlan, out: MutableList<Primitive>) {
        val left = p.x(0.0)
        val right = p.x(model.overallLengthMm)
        val bottom = p.y(0.0)
        val top = p.y(model.overallWidthMm)
        // A beam stops at an opening: the hole takes the beam out of that stretch of the line.
        model.longAxes.forEach { axis ->
            val x = p.x(axis.positionMm)
            out.add(Primitive.Line(Point2D(x, bottom - 5.0), Point2D(x, top + BUBBLE_GAP_TOP - BUBBLE_R), DrawingLayer.CENTERLINE))
            val holes = plan.openings
                .filter { axis.positionMm > it.minXMm && axis.positionMm < it.maxXMm }
                .map { it.minYMm to it.maxYMm }
            segments(0.0, model.overallWidthMm, holes).forEach { (a, b) ->
                out.add(Primitive.Line(Point2D(x, p.y(a)), Point2D(x, p.y(b)), DrawingLayer.OUTLINE))
            }
        }
        model.shortAxes.forEach { axis ->
            val y = p.y(axis.positionMm)
            out.add(Primitive.Line(Point2D(left - BUBBLE_GAP_LEFT + BUBBLE_R, y), Point2D(right + 5.0, y), DrawingLayer.CENTERLINE))
            val holes = plan.openings
                .filter { axis.positionMm > it.minYMm && axis.positionMm < it.maxYMm }
                .map { it.minXMm to it.maxXMm }
            segments(0.0, model.overallLengthMm, holes).forEach { (a, b) ->
                out.add(Primitive.Line(Point2D(p.x(a), y), Point2D(p.x(b), y), DrawingLayer.OUTLINE))
            }
        }
        model.longAxes.forEach { axis ->
            bubble(p.x(axis.positionMm), top + BUBBLE_GAP_TOP, axis.label, out)
        }
        model.shortAxes.forEach { axis ->
            bubble(left - BUBBLE_GAP_LEFT, p.y(axis.positionMm), axis.label, out)
        }
    }

    private fun drawColumns(p: Projection, model: SteelBuildingModel, out: MutableList<Primitive>) {
        model.columnLines.forEach { column ->
            out.add(Primitive.Circle(Point2D(p.x(column.xMm), p.y(column.yMm)), 1.0, DrawingLayer.OUTLINE))
        }
    }

    /**
     * The section of the beam on each axis, printed along the line in the bay between the
     * second and third axes so the labels of the two directions cannot meet.
     */
    private fun drawPrimaryBeamLabels(
        p: Projection,
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        out: MutableList<Primitive>
    ) {
        // A label is put in a bay the line runs through that holds no opening, so a beam label
        // never lands on an opening's own dimensions. The bay nearest the middle is preferred.
        model.shortAxes.forEach { axis ->
            val section = plan.primaryBeamSections[axis.label] ?: return@forEach
            val labelX = p.x(labelBayCentre(model.longDirection.axes.map { it.positionMm }, plan, axis.positionMm, true))
            txtCentered(out, section, labelX, p.y(axis.positionMm) + 1.4, T_LABEL)
        }
        model.longAxes.forEach { axis ->
            val section = plan.primaryBeamSections[axis.label] ?: return@forEach
            val labelY = p.y(labelBayCentre(model.shortDirection.axes.map { it.positionMm }, plan, axis.positionMm, false))
            txtCentered(out, section, p.x(axis.positionMm) - 1.4, labelY, T_LABEL, rot = 90.0)
        }
    }

    private fun drawSecondaryLines(
        p: Projection,
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        out: MutableList<Primitive>
    ) {
        plan.secondaryLines.forEach { line ->
            val axisChain = if (line.runsAlong == PlanDirection.LONG) model.shortDirection else model.longDirection
            val spanChain = if (line.runsAlong == PlanDirection.LONG) model.longDirection else model.shortDirection
            val from = axisChain.axis(line.measuredFromAxis).positionMm + line.offsetMm
            val spanA = spanChain.axis(line.spanFromAxis).positionMm
            val spanB = spanChain.axis(line.spanToAxis).positionMm
            if (line.runsAlong == PlanDirection.LONG) {
                val y = p.y(from)
                out.add(Primitive.Line(Point2D(p.x(spanA), y), Point2D(p.x(spanB), y), DrawingLayer.OUTLINE))
                line.section?.let {
                    txtCentered(out, it, p.x((spanA + spanB) / 2.0), y + 1.4, T_LABEL)
                }
                dimV(out, p, axisChain.axis(line.measuredFromAxis).positionMm, from, p.x(spanA) + 5.0, p.x(spanA))
            } else {
                val x = p.x(from)
                out.add(Primitive.Line(Point2D(x, p.y(spanA)), Point2D(x, p.y(spanB)), DrawingLayer.OUTLINE))
                line.section?.let {
                    txtCentered(out, it, x - 1.4, p.y((spanA + spanB) / 2.0), T_LABEL, rot = 90.0)
                }
                dimH(out, p, axisChain.axis(line.measuredFromAxis).positionMm, from, p.y(spanA) + 5.0, p.y(spanA))
            }
        }
    }

    private fun drawOpenings(
        p: Projection,
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        out: MutableList<Primitive>
    ) {
        val axisXs = model.longAxes.map { it.positionMm }
        val axisYs = model.shortAxes.map { it.positionMm }
        plan.openings.forEach { opening ->
            val x1 = p.x(opening.minXMm)
            val x2 = p.x(opening.maxXMm)
            val y1 = p.y(opening.minYMm)
            val y2 = p.y(opening.maxYMm)
            out.add(
                Primitive.Polyline(
                    points = listOf(Point2D(x1, y1), Point2D(x2, y1), Point2D(x2, y2), Point2D(x1, y2)),
                    isClosed = true,
                    layer = DrawingLayer.OUTLINE
                )
            )
            opening.trims.forEach { trim ->
                // The framing is drawn at the depth the section table holds for it, so an
                // opening shows its own trim members and not only their marks.
                val band = trim.section
                    ?.let { SteelTables.getSectionByName(it)?.depth }
                    ?.div(p.scale)
                    ?.let { maxOf(it, TRIM_BAND_MIN) }
                    ?: TRIM_BAND_MIN
                when (trim.side) {
                    OpeningSide.SOUTH ->
                        out.add(Primitive.Line(Point2D(x1, y1 - band), Point2D(x2, y1 - band), DrawingLayer.OUTLINE))
                    OpeningSide.NORTH ->
                        out.add(Primitive.Line(Point2D(x1, y2 + band), Point2D(x2, y2 + band), DrawingLayer.OUTLINE))
                    OpeningSide.WEST ->
                        out.add(Primitive.Line(Point2D(x1 - band, y1), Point2D(x1 - band, y2), DrawingLayer.OUTLINE))
                    OpeningSide.EAST ->
                        out.add(Primitive.Line(Point2D(x2 + band, y1), Point2D(x2 + band, y2), DrawingLayer.OUTLINE))
                }
            }
            val label = "${opening.id}  ${mm(opening.widthMm)} x ${mm(opening.depthMm)}"
            val roomForMarks = minOf(x2 - x1, y2 - y1) >= MARK_BOX_MIN
            if (roomForMarks) {
                // A mark is lettered inside the opening only where there is room to read it.
                // Below that the opening is named by a leader and its trims are read from the
                // opening legend, instead of four marks crowded into one square.
                opening.trims.forEach { trim ->
                    val (tx, ty) = when (trim.side) {
                        OpeningSide.SOUTH -> Pair((x1 + x2) / 2.0, y1 + 1.6)
                        OpeningSide.NORTH -> Pair((x1 + x2) / 2.0, y2 - 1.6)
                        OpeningSide.WEST -> Pair(x1 + 1.6, (y1 + y2) / 2.0)
                        OpeningSide.EAST -> Pair(x2 - 1.6, (y1 + y2) / 2.0)
                    }
                    txtCentered(
                        out,
                        trim.mark,
                        tx,
                        ty,
                        T_MARK,
                        rot = if (trim.side == OpeningSide.WEST || trim.side == OpeningSide.EAST) 90.0 else 0.0
                    )
                }
                if (x2 - x1 > SheetText.widthMm(label, T_MARK) + 4.0) {
                    txtCentered(out, label, (x1 + x2) / 2.0, (y1 + y2) / 2.0, T_MARK)
                } else {
                    callout(out, x2, y2, label)
                }
            } else {
                callout(out, x2, y2, label)
            }
            dimH(out, p, opening.minXMm, opening.maxXMm, y2 + 3.2, y2)
            dimV(out, p, opening.minYMm, opening.maxYMm, x2 + 3.2, x2)
            val nearestLeft = axisXs.filter { it <= opening.minXMm }.maxOrNull()
            if (nearestLeft != null && opening.minXMm - nearestLeft > 1.0) {
                dimH(out, p, nearestLeft, opening.minXMm, y1 - 3.2, y1)
            }
            val nearestBelow = axisYs.filter { it <= opening.minYMm }.maxOrNull()
            if (nearestBelow != null && opening.minYMm - nearestBelow > 1.0) {
                dimV(out, p, nearestBelow, opening.minYMm, x1 - 3.2, x1)
            }
        }
    }

    /** A short leader from an opening's corner to its name, so a small opening still says which it is. */
    private fun callout(out: MutableList<Primitive>, fromX: Double, fromY: Double, text: String) {
        val width = SheetText.widthMm(text, T_MARK)
        // Up and to the right first, then the other corners: a name is never lettered over the
        // beam labels that sit on the lines around it.
        val candidates = listOf(
            4.0 to 7.0, 4.0 to -7.0, -4.0 to 7.0, -4.0 to -7.0,
            4.0 to 12.0, 4.0 to -12.0, 11.0 to 7.0, 11.0 to -7.0, 4.0 to 18.0, 4.0 to -18.0
        )
        fun place(dx: Double, dy: Double): Pair<Point2D, TextRect> {
            val elbow = Point2D(fromX + dx, fromY + dy)
            val end = Point2D(elbow.x + if (dx > 0) 3.0 else -3.0, elbow.y)
            val textX = if (dx > 0) end.x + 0.8 else end.x - 0.8 - width
            return Pair(elbow, TextRect(textX, end.y - T_MARK / 2.0, textX + width, end.y + T_MARK / 2.0))
        }
        val chosen = candidates.firstOrNull { (dx, dy) -> !clashes(out, place(dx, dy).second) } ?: candidates.first()
        val (elbow, box) = place(chosen.first, chosen.second)
        val end = Point2D(if (chosen.first > 0) elbow.x + 3.0 else elbow.x - 3.0, elbow.y)
        out.add(Primitive.Line(Point2D(fromX, fromY), elbow, DrawingLayer.DIMENSION))
        out.add(Primitive.Line(elbow, end, DrawingLayer.DIMENSION))
        txt(out, text, box.minX, box.minY, T_MARK)
    }

    private fun drawOffGridMembers(
        p: Projection,
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        out: MutableList<Primitive>
    ) {
        plan.offGridMembers.forEach { member ->
            val a = Point2D(p.x(member.startXMm), p.y(member.startYMm))
            val b = Point2D(p.x(member.endXMm), p.y(member.endYMm))
            out.add(Primitive.Line(a, b, DrawingLayer.OUTLINE))
            out.add(Primitive.Circle(a, 0.9, DrawingLayer.OUTLINE))
            out.add(Primitive.Circle(b, 0.9, DrawingLayer.OUTLINE))
            val angle = Math.toDegrees(atan2(b.y - a.y, b.x - a.x))
            val mid = Point2D((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)
            val normal = Point2D(-(b.y - a.y) / hypot(b.x - a.x, b.y - a.y), (b.x - a.x) / hypot(b.x - a.x, b.y - a.y))
            val label = member.section?.let { "${member.mark}  $it" } ?: member.mark
            val labelRot = if (angle > 90.0 || angle < -90.0) angle + 180.0 else angle
            txtCentered(out, label, mid.x + normal.x * 2.2, mid.y + normal.y * 2.2, T_LABEL, rot = labelRot)
            // What the member is, in the engineer's words, so the sheet says it and not only the model.
            txtCentered(out, member.description, mid.x + normal.x * 5.4, mid.y + normal.y * 5.4, T_MARK, rot = labelRot)
            // The node that leaves the grid is dimensioned from the nearest axis, so the
            // sheet says where the member is instead of leaving it to be measured.
            val axisXs = model.longAxes.map { it.positionMm }
            val axisYs = model.shortAxes.map { it.positionMm }
            val nodes = listOf(member.startXMm to member.startYMm, member.endXMm to member.endYMm)
            val outsideX = nodes.firstOrNull { it.first > model.overallLengthMm }
            val outsideY = nodes.firstOrNull { it.second > model.overallWidthMm }
            if (outsideX != null) {
                val nearest = axisXs.filter { it <= outsideX.first }.maxOrNull()
                if (nearest != null) {
                    // Beside the member at its own height, not stranded in the corner of the sheet.
                    val dimY = (p.y(member.startYMm) + p.y(member.endYMm)) / 2.0
                    dimH(out, p, nearest, outsideX.first, dimY + 3.0, dimY)
                }
            }
            if (outsideY != null) {
                val nearest = axisYs.filter { it <= outsideY.second }.maxOrNull()
                if (nearest != null) {
                    val atX = (p.x(outsideY.first) + 4.0).coerceIn(p.x(0.0) + 4.0, p.x(model.overallLengthMm) - 6.0)
                    dimV(out, p, nearest, outsideY.second, atX, p.x(outsideY.first))
                }
            }
        }
    }

    /** The stretches of [from]..[to] that [holes] leave, so a beam is drawn only where it exists. */
    private fun segments(from: Double, to: Double, holes: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        var pieces = listOf(from to to)
        holes.sortedBy { it.first }.forEach { (holeStart, holeEnd) ->
            pieces = pieces.flatMap { (start, end) ->
                when {
                    holeEnd <= start || holeStart >= end -> listOf(start to end)
                    holeStart <= start && holeEnd >= end -> emptyList()
                    holeStart <= start -> listOf(holeEnd to end)
                    holeEnd >= end -> listOf(start to holeStart)
                    else -> listOf(start to holeStart, holeEnd to end)
                }
            }
        }
        return pieces.filter { it.second - it.first > 1e-6 }
    }

    /**
     * The middle of a bay on [stations] that the line at [fixedMm] runs through and that no
     * opening covers, so a beam label is put where the line is clear.
     */
    private fun labelBayCentre(stations: List<Double>, plan: SteelFloorPlan, fixedMm: Double, alongX: Boolean): Double {
        val bays = stations.zipWithNext()
        val free = bays.filter { (a, b) ->
            plan.openings.none { opening ->
                val lineCrosses = if (alongX) {
                    fixedMm > opening.minYMm && fixedMm < opening.maxYMm
                } else {
                    fixedMm > opening.minXMm && fixedMm < opening.maxXMm
                }
                val bayOverlaps = if (alongX) {
                    a < opening.maxXMm && b > opening.minXMm
                } else {
                    a < opening.maxYMm && b > opening.minYMm
                }
                lineCrosses && bayOverlaps
            }
        }
        val chosen = when {
            free.isEmpty() -> bays[bays.size / 2]
            else -> free[free.size / 2]
        }
        return (chosen.first + chosen.second) / 2.0
    }

    private fun drawChains(p: Projection, model: SteelBuildingModel, out: MutableList<Primitive>) {
        val bottom = p.y(0.0)
        val left = p.x(0.0)
        val lengthStations = listOf(0.0) + model.longAxes.drop(1).map { it.positionMm }
        val widthStations = listOf(0.0) + model.shortAxes.drop(1).map { it.positionMm }
        lengthStations.zipWithNext { a, b -> dimH(out, p, a, b, bottom - CHAIN_NEAR, bottom) }
        dimH(out, p, 0.0, model.overallLengthMm, bottom - CHAIN_FAR, bottom)
        widthStations.zipWithNext { a, b -> dimV(out, p, a, b, left - CHAIN_NEAR, left) }
        dimV(out, p, 0.0, model.overallWidthMm, left - CHAIN_FAR, left)
    }

    private fun drawLevelTag(x: Double, y: Double, levelMm: Double, out: MutableList<Primitive>) {
        out.add(
            Primitive.Polyline(
                points = listOf(Point2D(x - 1.4, y + 2.6), Point2D(x + 1.4, y + 2.6), Point2D(x, y)),
                isClosed = true,
                layer = DrawingLayer.TEXT
            )
        )
        out.add(Primitive.Line(Point2D(x - 3.4, y + 2.6), Point2D(x + 14.0, y + 2.6), DrawingLayer.TEXT))
        txt(out, levelTag(levelMm), x + 1.2, y + 3.4, T_BUBBLE)
    }

    // ---------------------------------------------------------------- the annotation layer

    private fun drawHeader(levelMm: Double, scale: Double, out: MutableList<Primitive>) {
        txt(out, "FLOOR PLAN AT ${levelTag(levelMm)}", 14.0, HEADER_Y, T_HEAD)
        txt(out, "SCALE 1:${scale.toInt()}     UNITS: MILLIMETRES", 14.0, HEADER_Y - 6.0, T_SUB)
    }

    private fun drawTitleBlock(projectTitle: String, levelMm: Double, scale: Double, out: MutableList<Primitive>) {
        val minX = SHEET_W - 140.0
        val minY = SheetComposer.MARGIN_MM
        val maxX = SHEET_W - SheetComposer.MARGIN_MM
        val maxY = minY + 45.0
        out.add(
            Primitive.Polyline(
                points = listOf(Point2D(minX, minY), Point2D(maxX, minY), Point2D(maxX, maxY), Point2D(minX, maxY)),
                isClosed = true,
                layer = DrawingLayer.TITLE_BLOCK
            )
        )
        val rows = listOf(
            "PROJECT: ${projectTitle.uppercase(Locale.ROOT)}",
            "SHEET: FLOOR PLAN AT ${levelTag(levelMm)}",
            "SCALE: 1:${scale.toInt()}     UNITS: MILLIMETRES",
            "STEEL FRAME: PLAN OF THE FRAMING AT THIS LEVEL"
        )
        rows.forEachIndexed { index, row ->
            val y = maxY - 8.0 - index * 9.0
            out.add(Primitive.Line(Point2D(minX + 2.0, y - 3.2), Point2D(maxX - 2.0, y - 3.2), DrawingLayer.TITLE_BLOCK))
            txt(out, row, minX + 4.0, y, T_TB, DrawingLayer.TITLE_BLOCK)
        }
    }

    private fun drawNotes(out: MutableList<Primitive>) {
        val x = 14.0
        var y = 62.0
        txt(out, "NOTES", x, y, T_NOTE)
        y -= 6.0
        listOf(
            "ALL DIMENSIONS IN MILLIMETRES.",
            "OPENINGS ARE DIMENSIONED TO THE NEAREST AXIS.",
            "MEMBERS OUTSIDE THE GRID ARE DIMENSIONED FROM THE NEAREST AXIS AND NAMED IN THE SCHEDULE.",
            "COLUMN POSITIONS ARE THE GRID INTERSECTIONS."
        ).forEach { note ->
            val lines = SheetText.wrapNote("- $note", SheetText.charsFor(185.0, T_NOTE))
            lines.forEach { line ->
                txt(out, line, x, y, T_NOTE)
                y -= 4.2
            }
        }
    }

    private fun drawOpeningLegend(plan: SteelFloorPlan, out: MutableList<Primitive>): Double {
        val x = RIGHT_COLUMN_X
        var y = 150.0
        if (plan.openings.isEmpty()) return y
        txt(out, "OPENINGS", x, y, T_NOTE)
        y -= 6.0
        plan.openings.forEach { opening ->
            val size = "${opening.id}   ${mm(opening.widthMm)} x ${mm(opening.depthMm)}"
            txt(out, size, x, y, T_LABEL)
            val sections = opening.trims.map { it.section }
            val trimText = when {
                sections.all { it == null } -> ""
                sections.all { it != null && it == sections.first() } ->
                    "TRIM ${opening.trims.first().mark}-${opening.trims.last().mark} ${sections.first()}"
                else -> opening.trims.joinToString(" ") { trim ->
                    trim.section?.let { "${trim.mark} $it" } ?: trim.mark
                }
            }
            if (trimText.isNotEmpty()) txt(out, trimText, x + 42.0, y, T_LABEL)
            y -= 5.0
        }
        return y
    }

    /**
     * The members that are not on an axis, each with its section, what it is and where it stands
     * measured from the nearest axis the model holds. Everything printed here is entered or
     * computed; nothing is named on the sheet by a stand-in.
     */
    private fun drawMemberLegend(
        model: SteelBuildingModel,
        plan: SteelFloorPlan,
        startY: Double,
        out: MutableList<Primitive>
    ): Double {
        if (plan.offGridMembers.isEmpty()) return startY
        val x = RIGHT_COLUMN_X
        var y = startY
        txt(out, "MEMBERS OUTSIDE THE GRID", x, y, T_NOTE)
        y -= 6.0
        plan.offGridMembers.forEach { member ->
            val section = member.section?.let { "   $it" } ?: ""
            txt(out, "${member.mark}$section", x, y, T_LABEL)
            y -= 4.6
            val nearestX = model.longAxes.filter { it.positionMm <= member.startXMm }.maxByOrNull { it.positionMm }
            if (nearestX != null && member.startXMm - nearestX.positionMm > 1.0) {
                txt(out, "AT ${mm(member.startXMm - nearestX.positionMm)} FROM AXIS ${nearestX.label}", x + 4.0, y, T_MARK)
                y -= 4.6
            }
            val nearestY = model.shortAxes.filter { it.positionMm <= member.startYMm }.maxByOrNull { it.positionMm }
            if (nearestY != null && member.startYMm - nearestY.positionMm > 1.0) {
                txt(out, "AT ${mm(member.startYMm - nearestY.positionMm)} FROM AXIS ${nearestY.label}", x + 4.0, y, T_MARK)
                y -= 4.6
            }
            txt(out, member.description, x + 4.0, y, T_MARK)
            y -= 6.0
        }
        return y
    }

    /**
     * A small axonometric of the model: the columns of the whole building and the framing at
     * this level. It carries no numbers; it is there so the plan is read against the shape it
     * belongs to.
     */
    private fun drawThumbnail(model: SteelBuildingModel, plan: SteelFloorPlan, out: MutableList<Primitive>) {
        val cos30 = 0.8660254
        fun project(x: Double, y: Double, z: Double) = Point2D((x - y) * cos30, (x + y) * 0.5 + z)
        val baseZ = model.foundationBaseMm
        val topZ = model.topLevelMm
        val corners = mutableListOf<Point2D>()
        model.columnLines.forEach { column ->
            corners.add(project(column.xMm, column.yMm, baseZ))
            corners.add(project(column.xMm, column.yMm, topZ))
        }
        val minU = corners.minOf { it.x }
        val maxU = corners.maxOf { it.x }
        val minV = corners.minOf { it.y }
        val maxV = corners.maxOf { it.y }
        val room = 6.0
        val s = minOf(
            (THUMB_BOX.width - 2 * room) / (maxU - minU),
            (THUMB_BOX.height - 2 * room) / (maxV - minV)
        )
        fun place(pt: Point2D) = Point2D(
            THUMB_BOX.minX + room + (pt.x - minU) * s + (THUMB_BOX.width - 2 * room - (maxU - minU) * s) / 2.0,
            THUMB_BOX.minY + room + (pt.y - minV) * s + (THUMB_BOX.height - 2 * room - (maxV - minV) * s) / 2.0
        )
        model.columnLines.forEach { column ->
            out.add(
                Primitive.Line(
                    place(project(column.xMm, column.yMm, baseZ)),
                    place(project(column.xMm, column.yMm, topZ)),
                    DrawingLayer.CENTERLINE
                )
            )
        }
        model.shortAxes.forEach { axis ->
            out.add(
                Primitive.Line(
                    place(project(0.0, axis.positionMm, plan.levelMm)),
                    place(project(model.overallLengthMm, axis.positionMm, plan.levelMm)),
                    DrawingLayer.OUTLINE
                )
            )
        }
        model.longAxes.forEach { axis ->
            out.add(
                Primitive.Line(
                    place(project(axis.positionMm, 0.0, plan.levelMm)),
                    place(project(axis.positionMm, model.overallWidthMm, plan.levelMm)),
                    DrawingLayer.OUTLINE
                )
            )
        }
        // The base and the top of the frame, so the thumbnail reads as a volume and not a plane.
        listOf(baseZ, topZ).forEach { z ->
            out.add(
                Primitive.Polyline(
                    points = listOf(
                        place(project(0.0, 0.0, z)), place(project(model.overallLengthMm, 0.0, z)),
                        place(project(model.overallLengthMm, model.overallWidthMm, z)),
                        place(project(0.0, model.overallWidthMm, z))
                    ),
                    isClosed = true,
                    layer = DrawingLayer.HATCH
                )
            )
        }
        out.add(
            Primitive.Polyline(
                points = listOf(
                    Point2D(THUMB_BOX.minX, THUMB_BOX.minY), Point2D(THUMB_BOX.maxX, THUMB_BOX.minY),
                    Point2D(THUMB_BOX.maxX, THUMB_BOX.maxY), Point2D(THUMB_BOX.minX, THUMB_BOX.maxY)
                ),
                isClosed = true,
                layer = DrawingLayer.TEXT
            )
        )
        txt(out, "3D VIEW", THUMB_BOX.minX, THUMB_BOX.minY - 5.0, T_NOTE)
    }

    // ---------------------------------------------------------------- primitives helpers

    private class Projection(val scale: Double, val originX: Double, val originY: Double) {
        fun x(modelX: Double): Double = originX + modelX / scale
        fun y(modelY: Double): Double = originY + modelY / scale
    }

    private fun bubble(cx: Double, cy: Double, label: String, out: MutableList<Primitive>) {
        out.add(Primitive.Circle(Point2D(cx, cy), BUBBLE_R, DrawingLayer.TEXT))
        txtCentered(out, label, cx, cy, T_BUBBLE)
    }

    private fun txt(
        out: MutableList<Primitive>,
        text: String,
        x: Double,
        y: Double,
        heightMm: Double,
        layer: DrawingLayer = DrawingLayer.TEXT,
        rot: Double = 0.0
    ) {
        out.add(Primitive.Text(text, Point2D(x, y), heightMm, layer, rotationDeg = rot))
    }

    private fun txtCentered(
        out: MutableList<Primitive>,
        text: String,
        cx: Double,
        cy: Double,
        heightMm: Double,
        rot: Double = 0.0,
        layer: DrawingLayer = DrawingLayer.TEXT
    ) {
        val width = SheetText.widthMm(text, heightMm)
        if (rot == 0.0) {
            txt(out, text, cx - width / 2.0, cy - heightMm / 2.0, heightMm, layer)
        } else {
            txt(out, text, cx - heightMm / 2.0, cy - width / 2.0, heightMm, layer, rot)
        }
    }

    /** A horizontal dimension between two plan positions, with its extension lines and ticks. */
    private fun dimH(out: MutableList<Primitive>, p: Projection, x1Mm: Double, x2Mm: Double, atY: Double, fromY: Double) {
        val a = p.x(x1Mm)
        val b = p.x(x2Mm)
        val extDir = if (atY < fromY) -1.0 else 1.0
        val label = mm(x2Mm - x1Mm)
        var y = atY
        var steps = 0
        // A dimension line whose text would land on text already on the sheet steps out until
        // the text is clear, so no figure on the sheet is covered by another.
        while (steps < MAX_DIM_STEPS && clashes(out, textBox(label, (a + b) / 2.0, y + 1.9, T_DIM))) {
            y += extDir * DIM_STEP
            steps++
        }
        out.add(Primitive.Line(Point2D(a, fromY), Point2D(a, y + extDir * 1.0), DrawingLayer.DIMENSION))
        out.add(Primitive.Line(Point2D(b, fromY), Point2D(b, y + extDir * 1.0), DrawingLayer.DIMENSION))
        out.add(Primitive.Line(Point2D(a, y), Point2D(b, y), DrawingLayer.DIMENSION))
        tick(out, a, y)
        tick(out, b, y)
        txtCentered(out, label, (a + b) / 2.0, y + 1.9, T_DIM, layer = DrawingLayer.DIMENSION)
    }

    /** A vertical dimension between two plan positions, with its extension lines and ticks. */
    private fun dimV(out: MutableList<Primitive>, p: Projection, y1Mm: Double, y2Mm: Double, atX: Double, fromX: Double) {
        val a = p.y(y1Mm)
        val b = p.y(y2Mm)
        val extDir = if (atX < fromX) -1.0 else 1.0
        val label = mm(y2Mm - y1Mm)
        // The figure sits on the [fromX] side, so the text goes on the other side of the line.
        fun textX(at: Double) = if (extDir > 0) at + 1.9 else at - 1.9
        var x = atX
        var steps = 0
        while (steps < MAX_DIM_STEPS && clashes(out, textBox(label, textX(x), (a + b) / 2.0, T_DIM, rot = 90.0))) {
            x += extDir * DIM_STEP
            steps++
        }
        out.add(Primitive.Line(Point2D(fromX, a), Point2D(x + extDir * 1.0, a), DrawingLayer.DIMENSION))
        out.add(Primitive.Line(Point2D(fromX, b), Point2D(x + extDir * 1.0, b), DrawingLayer.DIMENSION))
        out.add(Primitive.Line(Point2D(x, a), Point2D(x, b), DrawingLayer.DIMENSION))
        tick(out, x, a)
        tick(out, x, b)
        txtCentered(out, label, textX(x), (a + b) / 2.0, T_DIM, rot = 90.0, layer = DrawingLayer.DIMENSION)
    }

    /** True when [box] would land on text already on the sheet. */
    private fun clashes(out: List<Primitive>, box: TextRect): Boolean =
        out.filterIsInstance<Primitive.Text>().any { overlaps(box, boxOf(it)) }

    private fun boxOf(text: Primitive.Text): TextRect {
        val w = SheetText.widthMm(text.text, text.heightMm)
        return if (text.rotationDeg == 0.0) {
            TextRect(text.position.x, text.position.y, text.position.x + w, text.position.y + text.heightMm)
        } else {
            TextRect(text.position.x, text.position.y, text.position.x + text.heightMm, text.position.y + w)
        }
    }

    private fun textBox(text: String, cx: Double, cy: Double, h: Double, rot: Double = 0.0): TextRect {
        val w = SheetText.widthMm(text, h)
        return if (rot == 0.0) {
            TextRect(cx - w / 2.0, cy - h / 2.0, cx + w / 2.0, cy + h / 2.0)
        } else {
            TextRect(cx - h / 2.0, cy - w / 2.0, cx + h / 2.0, cy + w / 2.0)
        }
    }

    private fun overlaps(a: TextRect, b: TextRect): Boolean =
        a.minX < b.maxX - TEXT_PAD && b.minX < a.maxX - TEXT_PAD &&
            a.minY < b.maxY - TEXT_PAD && b.minY < a.maxY - TEXT_PAD

    private data class TextRect(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double)

    private fun tick(out: MutableList<Primitive>, x: Double, y: Double) {
        out.add(Primitive.Line(Point2D(x - 0.8, y - 0.8), Point2D(x + 0.8, y + 0.8), DrawingLayer.DIMENSION))
    }

    /** A distance as the sheet prints it: whole millimetres, and a decimal only if it needs one. */
    private fun mm(value: Double): String {
        val rounded = Math.round(value).toDouble()
        return if (Math.abs(value - rounded) < 1e-6) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", value)
        }
    }
}

/** One built +0.00 sheet: the scene every renderer reads, plus what the sheet could not print. */
data class SteelPlanSheet(
    val scene: DrawingScene,
    val levelTag: String,
    val scaleDenominator: Int,
    /**
     * Members whose section slot is empty. They are drawn without a section because there is
     * no section to print; the sheet never stands in for a missing value.
     */
    val membersWithoutSection: List<String>
)
