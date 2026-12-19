package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.drawing.DrawingLayer
import com.civileg.app.domain.drawing.DrawingScene
import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import com.civileg.app.domain.drawing.Rect2D
import com.civileg.app.domain.drawing.SheetComposer
import com.civileg.app.domain.drawing.SheetText
import kotlin.math.cos
import kotlin.math.sin

/**
 * Elevation of an inclined column on the A3 sheet, drawn at its real angle.
 *
 * The drawing is the member seen in its plane of lean: the vertical height h and the horizontal offset e are drawn
 * as they are, and the axis is the line between the two ends, so the angle on the sheet is the angle in the design.
 * The section side shown is the in-plane side t. Cross-sections are not drawn here: the elevation is one view of the
 * member, and the three section cuts stay with the column package builder.
 *
 * All sheet entities are in sheet millimetres at the chosen standard scale, English only (DR-0 R5).
 * Distances along the member (critical zones, ties) are measured ALONG THE AXIS, the same basis the design uses, and the
 * drawing says so. No lap splice is drawn: an inclined column carries full-length bars, which is the project's
 * requirement and not a clause. The note under the title names which term governed L0, so the number on the dimension
 * can be checked without reversing the arithmetic.
 */
/**
 * What the elevation needs, taken from the design the page already ran: the geometry along the member axis and the
 * detailing numbers. The view is drawn from those numbers and from no second engine, so the sheet cannot disagree with
 * the results card.
 */
data class InclinedColumnElevationInput(
    val widthMm: Double,
    val depthMm: Double,
    val coverMm: Double,
    /** Vertical height between the beam faces, m. */
    val heightM: Double,
    /** Horizontal offset of the top end from the bottom end, m. */
    val offsetM: Double,
    val thetaDeg: Double,
    /** +1 leaning with the horizontal direction, -1 against it. */
    val s: Double,
    val axisLengthMm: Double,
    /**
     * Not read by the elevation. The ends of the member ARE the faces ECP 6-8-1-3 (و) measures L0 from, so there is
     * nothing to inset, and the page has no field that could enter a depth. The two depths stay on the input contract
     * only so this row changes no caller; they go with the caller's arguments, in their own row.
     */
    val beamDepthBottomMm: Double,
    val beamDepthTopMm: Double,
    val barDiaMm: Double,
    /** One line naming the bars and ties as the design produced them; drawn when present. */
    val barsNote: String? = null,
    val detailing: InclinedColumnDetailing.Result? = null,
    val designAxialKn: Double = 0.0,
    val designMomentKnM: Double = 0.0,
    val shearDemandKn: Double = 0.0,
    /** The approved assumption block, one entry per line, drawn in its own words: wrapped to the sheet, never shortened. */
    val assumptionNotes: List<String> = emptyList()
)

object InclinedColumnElevation {

    private const val VIEW_TARGET_W = 150.0
    private const val VIEW_TARGET_H = 175.0
    private const val BASE_X = 55.0
    private const val BASE_Y = 55.0

    // The note column: where it starts, where the first line sits and how far apart the lines are.
    private const val NOTE_X_MM = 250.0
    private const val NOTE_TOP_Y_MM = 250.0
    private const val NOTE_STEP_MM = 6.0

    // The assumption block is set smaller and tighter than the notes above it: it is prose, not dimensions, and it has to
    // clear the title block, whose top edge is at MARGIN_MM + 45.
    private const val ASSUMPTION_TEXT_MM = 2.2
    private const val ASSUMPTION_STEP_MM = 4.8

    // The layer names the DXF layout lint reads (SHEET border, TITLE block, DIMENSIONS lines), so this sheet is
    // inside the lint rather than beside it. DrawingLayer.layerCode falls back to white for names it does not know.
    private val LAYER_SHEET = DrawingLayer("SHEET", 7, 0.50)
    private val LAYER_TITLE = DrawingLayer("TITLE", 7, 0.50)
    private val LAYER_DIMENSIONS = DrawingLayer("DIMENSIONS", 2, 0.18)

    /** The same primitive on another layer, so the shared title-block composer can feed the lint's TITLE layer. */
    private fun relayer(p: Primitive, layer: DrawingLayer): Primitive = when (p) {
        is Primitive.Line -> p.copy(layer = layer)
        is Primitive.Polyline -> p.copy(layer = layer)
        is Primitive.Circle -> p.copy(layer = layer)
        is Primitive.Arc -> p.copy(layer = layer)
        is Primitive.Text -> p.copy(layer = layer)
        is Primitive.Dimension -> p.copy(layer = layer)
        is Primitive.RebarDot -> p.copy(layer = layer)
        is Primitive.Leader -> p.copy(layer = layer)
    }

    /**
     * Tie stations measured along the axis from the BOTTOM BEAM FACE, mm: the first tie at s0/2 from the face,
     * s0 apart inside the critical zones, the wider spacing between them, and s0 again in the top zone.
     */
    fun tieStations(clearMm: Double, l0: Double, s0: Double, firstTie: Double, sElsewhere: Double): List<Double> {
        if (clearMm <= 0.0 || s0 <= 0.0 || sElsewhere <= 0.0) return emptyList()
        val out = mutableListOf<Double>()
        var c = firstTie
        var guard = 0
        while (c <= l0 + 1e-9 && guard++ < 5000) { out.add(c); c += s0 }
        guard = 0
        while (c <= clearMm - l0 + 1e-9 && guard++ < 5000) { out.add(c); c += sElsewhere }
        guard = 0
        while (c <= clearMm + 1e-9 && guard++ < 5000) { out.add(c); c += s0 }
        return out
    }

    /**
     * @param withFrame true for the composed sheet (border and title block), false for a part view, which is the same
     *   elevation without them: the screen shows one view at a time and a part carries no frame.
     */
    fun buildScene(
        r: InclinedColumnElevationInput,
        memberMark: String = "C1",
        withFrame: Boolean = true
    ): DrawingScene {
        val det = r.detailing
        val t = r.depthMm
        val b = r.widthMm
        val cover = r.coverMm
        val db = r.barDiaMm
        val heightMm = r.heightM * 1000.0
        val offsetMm = r.offsetM * 1000.0
        val axisMm = r.axisLengthMm
        val rad = Math.toRadians(r.thetaDeg)
        val sinT = sin(rad)
        val cosT = cos(rad)
        val s = r.s

        val scale = SheetComposer.selectScale(offsetMm + t + 120.0, heightMm + 120.0, VIEW_TARGET_W, VIEW_TARGET_H)
        val ux = s * sinT                  // axis unit vector, unchanged by the scale
        val uy = cosT
        val nx = cosT                      // section normal in the plane of lean
        val ny = -s * sinT

        val p0 = Point2D(BASE_X, BASE_Y)   // base section centroid
        fun along(mm: Double): Point2D = Point2D(p0.x + ux * mm / scale, p0.y + uy * mm / scale)
        fun at(mm: Double, offSheet: Double): Point2D =
            Point2D(p0.x + ux * mm / scale + nx * offSheet, p0.y + uy * mm / scale + ny * offSheet)

        val halfT = (t / 2.0) / scale
        val halfClear = (t / 2.0 - cover) / scale
        val barOffset = (t / 2.0 - cover - db / 2.0) / scale

        val primitives = mutableListOf<Primitive>()

        // ── sheet border, so the lint can prove nothing leaves the sheet ──
        if (withFrame) primitives.add(Primitive.Polyline(
            listOf(
                Point2D(SheetComposer.MARGIN_MM, SheetComposer.MARGIN_MM),
                Point2D(SheetComposer.SHEET_WIDTH_MM - SheetComposer.MARGIN_MM, SheetComposer.MARGIN_MM),
                Point2D(SheetComposer.SHEET_WIDTH_MM - SheetComposer.MARGIN_MM, SheetComposer.SHEET_HEIGHT_MM - SheetComposer.MARGIN_MM),
                Point2D(SheetComposer.MARGIN_MM, SheetComposer.SHEET_HEIGHT_MM - SheetComposer.MARGIN_MM)
            ),
            isClosed = true, layer = LAYER_SHEET
        ))

        // ── member outline: the two faces of the section, drawn at the real angle ──
        val baseNear = at(0.0, -halfT)
        val baseFar = at(0.0, halfT)
        val topNear = at(axisMm, -halfT)
        val topFar = at(axisMm, halfT)
        primitives.add(Primitive.Polyline(listOf(baseNear, topNear, topFar, baseFar), isClosed = true, layer = DrawingLayer.OUTLINE))

        // ── axis centre line ──
        primitives.add(Primitive.Line(p0, along(axisMm), DrawingLayer.CENTERLINE))

        // ── beam faces: the clear length is measured between them, along the axis ──
        // The two ends of the member are those faces. ECP 6-8-1-3 (و) measures L0 from the face of the column's
        // connection with the beam, and the vertical clear height the page enters (CalculatorEngine, heightM) is already
        // the height between those faces, so an inset taken from a beam depth would subtract the same depth twice and
        // pull L0 inside a face that is already the face. Nothing is entered to inset by: the faces are the ends.
        val zBottom = 0.0
        val zTop = axisMm
        for (z in listOf(zBottom, zTop)) {
            primitives.add(Primitive.Line(at(z, -halfT - 4.0), at(z, halfT + 4.0), DrawingLayer.HATCH))
        }
        primitives.add(Primitive.Text("BEAM FACE", at(zTop, halfT + 6.0), 2.2, DrawingLayer.TEXT))

        // ── longitudinal bars ──
        primitives.add(Primitive.Line(at(0.0, -barOffset), at(axisMm, -barOffset), DrawingLayer.REBAR_BOTTOM))
        primitives.add(Primitive.Line(at(0.0, barOffset), at(axisMm, barOffset), DrawingLayer.REBAR_TOP))

        // ── ties ──
        if (det != null) {
            val stations = tieStations(
                clearMm = zTop - zBottom,
                l0 = det.criticalLengthMm,
                s0 = det.tieSpacingCriticalMm,
                firstTie = det.firstTieFromFaceMm,
                sElsewhere = det.tieSpacingElsewhereMm
            )
            for (c in stations) {
                val z = zBottom + c
                if (z > axisMm) continue
                primitives.add(Primitive.Line(at(z, -halfClear), at(z, halfClear), DrawingLayer.REBAR_STIRRUP))
            }

            // Critical zone: the mark is drawn perpendicular to the axis, and the length is dimensioned PARALLEL to
            // the axis, so the direction of the dimension and the number it carries are the same direction.
            for (c in listOf(det.criticalLengthMm, (zTop - zBottom) - det.criticalLengthMm)) {
                val z = zBottom + c
                primitives.add(Primitive.Line(at(z, -halfT - 2.0), at(z, -halfT - 14.0), LAYER_DIMENSIONS))
                primitives.add(Primitive.Line(at(z, -halfT - 2.0), at(z, halfT + 2.0), LAYER_DIMENSIONS))
            }
            val l0DimOff = -halfT - 12.0
            primitives.add(Primitive.Dimension(
                at(zBottom, l0DimOff), at(zBottom + det.criticalLengthMm, l0DimOff),
                at(zBottom + det.criticalLengthMm / 2.0, l0DimOff - 7.0),
                "L0 = ${det.criticalLengthMm.toInt()}", LAYER_DIMENSIONS
            ))
            primitives.add(Primitive.Dimension(
                at(zTop - det.criticalLengthMm, l0DimOff), at(zTop, l0DimOff),
                at(zTop - det.criticalLengthMm / 2.0, l0DimOff - 7.0),
                "L0 = ${det.criticalLengthMm.toInt()}", LAYER_DIMENSIONS
            ))

            // No lap splice: the project's requirement for an inclined column, so the view says that instead of
            // drawing a zone the design does not have.
            primitives.add(Primitive.Leader(
                listOf(at((zBottom + zTop) / 2.0, halfT + 2.0), at((zBottom + zTop) / 2.0, halfT + 12.0)),
                "NO LAP SPLICE IN AN INCLINED COLUMN: FULL-LENGTH BARS (PROJECT REQUIREMENT)",
                DrawingLayer.TEXT
            ))
        }

        // ── dimensions: h vertical, e horizontal, L along the axis ──
        val dimLeftX = p0.x - halfT - 22.0
        primitives.add(Primitive.Dimension(
            Point2D(dimLeftX, p0.y), Point2D(dimLeftX, p0.y + heightMm / scale),
            Point2D(dimLeftX - 3.0, p0.y + heightMm / (2.0 * scale)), "h = ${heightMm.toInt()}"
        ))
        primitives.add(Primitive.Line(Point2D(dimLeftX - 2.0, p0.y), Point2D(dimLeftX + 2.0, p0.y), LAYER_DIMENSIONS))
        primitives.add(Primitive.Line(Point2D(dimLeftX - 2.0, p0.y + heightMm / scale), Point2D(dimLeftX + 2.0, p0.y + heightMm / scale), LAYER_DIMENSIONS))

        val topY = p0.y + heightMm / scale
        primitives.add(Primitive.Dimension(
            Point2D(p0.x, topY + 8.0), Point2D(p0.x + offsetMm / scale, topY + 8.0),
            Point2D(p0.x + offsetMm / (2.0 * scale), topY + 11.0), "e = ${offsetMm.toInt()}"
        ))
        primitives.add(Primitive.Line(Point2D(p0.x, topY), Point2D(p0.x, topY + 8.0), LAYER_DIMENSIONS))
        primitives.add(Primitive.Line(Point2D(p0.x + offsetMm / scale, topY), Point2D(p0.x + offsetMm / scale, topY + 8.0), LAYER_DIMENSIONS))

        // Axis length dimension, offset to the side of the member.
        val dimOff = halfT + 5.0
        primitives.add(Primitive.Dimension(
            at(0.0, dimOff), at(axisMm, dimOff),
            at(axisMm / 4.0, dimOff + 8.0), "L = ${axisMm.toInt()} mm", LAYER_DIMENSIONS
        ))

        // Angle from the vertical, at the base.
        primitives.add(Primitive.Text(
            "THETA = ${String.format(java.util.Locale.ROOT, "%.2f", r.thetaDeg)} deg FROM VERTICAL, LEANING ${if (s > 0) "WITH" else "AGAINST"} H",
            Point2D(p0.x - 46.0, p0.y - 6.0), 2.4, DrawingLayer.TEXT
        ))

        // ── notes: what the drawing is measured on, and the numbers that drive the bars ──
        val noteX = NOTE_X_MM
        var noteY = NOTE_TOP_Y_MM
        val noteRoomMm = SheetComposer.SHEET_WIDTH_MM - SheetComposer.MARGIN_MM - 2.0 - noteX
        // Every note is wrapped to the room left of the frame, so none runs past the sheet edge. [wrap] is false only for
        // the assumption lines, which are wrapped by the caller so the numbering and its hanging indent survive.
        fun note(text: String, hMm: Double = 2.6, stepMm: Double = NOTE_STEP_MM, wrap: Boolean = true) {
            val lines = if (wrap) SheetText.wrapNote(text, SheetText.charsFor(noteRoomMm, hMm)) else listOf(text)
            lines.forEach { line ->
                primitives.add(Primitive.Text(line, Point2D(noteX, noteY), hMm, DrawingLayer.TEXT))
                noteY -= stepMm
            }
        }
        note("INCLINED COLUMN $memberMark", 3.5)
        note("SECTION ${b.toInt()} x ${t.toInt()} mm, COVER ${cover.toInt()} mm", 2.6)
        note("h = ${heightMm.toInt()} mm, e = ${offsetMm.toInt()} mm, L = ${axisMm.toInt()} mm", 2.6)
        note("THETA = ${String.format(java.util.Locale.ROOT, "%.2f", r.thetaDeg)} deg FROM VERTICAL", 2.6)
        note("Ho AND ALL ZONES MEASURED ALONG THE AXIS (ASSUMPTION, ECP 6-4-5 IS WRITTEN FOR A VERTICAL COLUMN)", 2.2)
        note("N = ${r.designAxialKn.toInt()} kN, M = ${r.designMomentKnM.toInt()} kN.m, V = ${r.shearDemandKn.toInt()} kN", 2.6)
        r.barsNote?.let { note(it, 2.6) }
        det?.let {
            val basis = when (it.criticalBasis) {
                InclinedColumnDetailing.CriticalBasis.HO_OVER_SIX -> "Ho/6"
                InclinedColumnDetailing.CriticalBasis.SECTION_SIDE -> "THE LARGER SECTION SIDE"
                InclinedColumnDetailing.CriticalBasis.FIVE_HUNDRED_MM -> "THE 500 mm FLOOR"
            }
            note("CRITICAL ZONE L0 = ${it.criticalLengthMm.toInt()} mm, GOVERNED BY $basis", 2.4)
            note("TIES: ${it.tieSpacingCriticalMm.toInt()} mm IN THE CRITICAL ZONES, ${it.tieSpacingElsewhereMm.toInt()} mm BETWEEN, FIRST AT ${it.firstTieFromFaceMm.toInt()} mm", 2.4)
            note("L0 = MAX(Ho/6, LARGER SECTION SIDE, 500), ECP 6-8-1-3 (W); SO = MIN(8 db OR 6 db, 24 dt, HALF THE SMALLER SIDE, 150), ECP 6-8-2-2-6 (A)", 2.2)
            note("NO LAP SPLICES: FULL-LENGTH BARS (PROJECT REQUIREMENT, NO CLAUSE NUMBER)", 2.2)
        }
        // The approved assumption block, in its own words and in full. Each line is wrapped by the one wrap rule the sheet
        // notes use, to the room between the note column and the frame, so a long line is continued instead of running off
        // the sheet and no word is dropped to make it fit.
        if (r.assumptionNotes.isNotEmpty()) {
            val maxChars = SheetText.charsFor(noteRoomMm, ASSUMPTION_TEXT_MM)
            r.assumptionNotes.forEachIndexed { index, raw ->
                SheetText.wrapNote(raw, maxChars - 3).forEachIndexed { j, line ->
                    note((if (j == 0) "${index + 1}. " else "   ") + line, ASSUMPTION_TEXT_MM, ASSUMPTION_STEP_MM, wrap = false)
                }
            }
        }
        note("THIS VIEW SHOWS THE PLANE OF LEAN ONLY. SECTIONS 1-1, 2-2, 3-3 ARE ON THE COLUMN SHEET.", 2.2)

        if (withFrame) primitives.addAll(SheetComposer.buildTitleBlock(
            projectTitle = "CIVIL ENGINEER PRO",
            elementTitle = "INCLINED COLUMN ELEVATION",
            memberMark = memberMark,
            codeVersion = "ECP 203",
            scaleText = "1:${scale.toInt()}"
        ).map { relayer(it, LAYER_TITLE) })

        return DrawingScene(
            title = "Inclined column $memberMark",
            bounds = Rect2D(0.0, 0.0, SheetComposer.SHEET_WIDTH_MM, SheetComposer.SHEET_HEIGHT_MM),
            layers = listOf(
                DrawingLayer.OUTLINE, DrawingLayer.REBAR_BOTTOM, DrawingLayer.REBAR_TOP,
                DrawingLayer.REBAR_STIRRUP, DrawingLayer.TEXT, DrawingLayer.HATCH,
                DrawingLayer.CENTERLINE, LAYER_SHEET, LAYER_TITLE, LAYER_DIMENSIONS
            ),
            primitives = primitives
        )
    }
}
