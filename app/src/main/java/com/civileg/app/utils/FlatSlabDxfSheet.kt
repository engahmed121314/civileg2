package com.civileg.app.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.utils.BbsEntry

/**
 * FlatSlabDxfSheet — the flat slab "typical designed panel" sheet as a [DxfDrawable].
 *
 * The page designs ONE panel by DDM (ECP 203-2025 6-2-5-5 / ACI 318-14 8.10 as printed in
 * SBC 304-CR-18), so the sheet draws that panel the way Egyptian offices draw flat-slab
 * panel details (strip boundaries per ECP Fig 6-7, the same definitions the engine designs by):
 *
 *  - Panel plan: outline, local axes through the column centre, strip boundaries both
 *    directions (engine widths), column in position per panelType, drop panel when the
 *    input dimensions one, bottom and top rebar callouts for X AND Y strips, and a
 *    schematic punching-stud ring built only from the machine-readable result fields.
 *  - Section A-A through the column strip (drop, column stub, top and bottom bars) and
 *    Section B-B through the middle strip.
 *  - Design notes: code, concrete, steel, cover, thickness, verdict, and the openings
 *    warning (the page has no opening input, so no opening is drawn).
 *
 * ADR-009: English only; every string here is ASCII apart from the bar diameter symbol,
 * which DxfExporter maps to the AutoCAD %%c code. Not drawn (not inputs, would be
 * invention): openings, absolute levels, multi-span grid geometry.
 */
object FlatSlabDxfSheet {

    private const val LAYER_SLAB = "SLABS"
    private const val LAYER_COL = "COLUMNS"
    private const val LAYER_DROP = "SLABS"
    private const val LAYER_STRIP = "STRIPS"
    private const val LAYER_BOT = "0_REBAR_BOTTOM"
    private const val LAYER_TOP = "0_REBAR_TOP"
    private const val LAYER_STUD = "STUDS"
    private const val LAYER_AXIS = "AXIS"
    private const val LAYER_TEXT = "TEXT"
    private const val LAYER_DIM = "DIMENSIONS"
    private const val LAYER_BBS = "0_BBS_TABLE"

    /** Vertical band the schedule may occupy on the sheet, in drawing units. */
    private const val BBS_BAND = 4200.0

    /**
     * Tallest the sheet frame may become, in drawing units. A sheet is one plotted page: the frame
     * grows downwards to hold the schedule, and past this height it no longer plots on one page at
     * the scale the notes are read at, so the schedule rows shrink inside the band instead of the
     * page growing. This is a limit of the sheet, not of any one test, and the band test asserts
     * against this constant rather than a number of its own.
     */
    internal const val MAX_FRAME_HEIGHT = 18000.0

    fun typicalPanelSheet(
        input: FlatSlabInput,
        res: FlatSlabResult,
        codeLabel: String,
        concreteLabel: String,
        bbsEntries: List<BbsEntry> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val lx = input.lx
        val ly = input.ly
        val t = input.slabThickness
        val cover = input.clearCover

        // ── Layout anchors (mm, all content in positive coordinates) ─────────
        val planX0 = 1200.0
        val planY0 = 3600.0
        val planTop = planY0 + ly
        val titleH = 300.0
        val viewH = 240.0
        val noteH = 170.0
        val callH = 170.0

        // Right-hand callout column. Every label takes the next slot on one ladder, 400 units apart, so
        // two callouts can never land on the same line however many strip rows the result carries: a
        // sheet whose labels overlap is unreadable, and the number of callouts changes with the design.
        val callX = planX0 + lx + 900.0
        val callSlots = ArrayDeque((0 until 14).map { planY0 + 100.0 + it * 400.0 })
        fun nextCallY(): Double = callSlots.removeFirst()

        // Column position per panel type (edge/corner: column centreline on the panel edge axis).
        val cx = when (input.panelType) {
            PanelType.INTERIOR -> planX0 + lx / 2.0
            PanelType.EDGE, PanelType.CORNER -> planX0
        }
        val cy = when (input.panelType) {
            PanelType.INTERIOR, PanelType.EDGE -> planY0 + ly / 2.0
            PanelType.CORNER -> planY0
        }

        // ── Sheet title ──────────────────────────────────────────────────────
        ex.addText(planX0, planTop + 1200.0, "FLAT SLAB - TYPICAL DESIGNED PANEL (${input.panelType.displayName.uppercase()})", titleH, LAYER_TEXT)

        // ── Panel outline ────────────────────────────────────────────────────
        ex.addPolyline(
            listOf(planX0 to planY0, planX0 + lx to planY0, planX0 + lx to planTop, planX0 to planTop),
            LAYER_SLAB, closed = true
        )

        // ── Local axes through the column centre, with edge distances ────────
        ex.addLine2D(cx, planY0 - 800.0 + 280.0, cx, planTop + 800.0, LAYER_AXIS)
        ex.addLine2D(planX0 - 800.0 + 280.0, cy, planX0 + lx + 800.0, cy, LAYER_AXIS)
        ex.addCircle(cx, planY0 - 800.0, 280.0, LAYER_AXIS)
        ex.addText(cx - 70.0, planY0 - 870.0, "1", 220.0, LAYER_AXIS)
        ex.addCircle(planX0 - 800.0, cy, 280.0, LAYER_AXIS)
        ex.addText(planX0 - 870.0, cy - 70.0, "A", 220.0, LAYER_AXIS)
        if (cx - planX0 > 1.0) ex.addDimensionH(planX0, cx, planY0 - 500.0, "%.0f".format(cx - planX0), LAYER_DIM, offset = 300.0)
        if (planX0 + lx - cx > 1.0) ex.addDimensionH(cx, planX0 + lx, planY0 - 500.0, "%.0f".format(planX0 + lx - cx), LAYER_DIM, offset = 300.0)
        if (cy - planY0 > 1.0) ex.addDimensionV(planY0, cy, planX0 - 500.0, "%.0f".format(cy - planY0), LAYER_DIM, offset = 300.0)
        if (planTop - cy > 1.0) ex.addDimensionV(cy, planTop, planX0 - 500.0, "%.0f".format(planTop - cy), LAYER_DIM, offset = 300.0)

        // Strip boundaries, ECP Fig 6-7 / ACI 8.4.1.5: Lmin/4 each side of the column axis, clipped to
        // the panel. CS-X bars run along X, so the CS-X band's width is measured along Y (and CS-Y along X).
        val cswX = res.columnStripWidthX.coerceIn(0.0, ly)
        val cswY = res.columnStripWidthY.coerceIn(0.0, lx)
        if (cswX > 0.0) {
            val y1 = (cy - cswX / 2.0).coerceAtLeast(planY0)
            val y2 = (cy + cswX / 2.0).coerceAtMost(planTop)
            ex.addLine2D(planX0, y1, planX0 + lx, y1, LAYER_STRIP)
            ex.addLine2D(planX0, y2, planX0 + lx, y2, LAYER_STRIP)
            ex.addLeaderCallout(planX0 + lx - 100.0, (y1 + y2) / 2.0, callX, nextCallY(),
                "COLUMN STRIP X = %.0f".format(cswX), LAYER_TEXT, callH)
        }
        if (cswY > 0.0) {
            val x1 = (cx - cswY / 2.0).coerceAtLeast(planX0)
            val x2 = (cx + cswY / 2.0).coerceAtMost(planX0 + lx)
            ex.addLine2D(x1, planY0, x1, planTop, LAYER_STRIP)
            ex.addLine2D(x2, planY0, x2, planTop, LAYER_STRIP)
            ex.addLeaderCallout((x1 + x2) / 2.0, planTop - 100.0, callX, nextCallY(),
                "COLUMN STRIP Y = %.0f".format(cswY), LAYER_TEXT, callH)
        }

        // ── Column in position, with its section dims ────────────────────────
        val cw = input.columnWidth
        val cd = input.columnDepth
        ex.addPolyline(
            listOf(
                (cx - cw / 2.0) to (cy - cd / 2.0), (cx + cw / 2.0) to (cy - cd / 2.0),
                (cx + cw / 2.0) to (cy + cd / 2.0), (cx - cw / 2.0) to (cy + cd / 2.0)
            ),
            LAYER_COL, closed = true
        )
        ex.addHatch("ANSI31", 40.0, listOf(
            (cx - cw / 2.0) to (cy - cd / 2.0), (cx + cw / 2.0) to (cy - cd / 2.0),
            (cx + cw / 2.0) to (cy + cd / 2.0), (cx - cw / 2.0) to (cy + cd / 2.0)
        ), LAYER_COL)
        ex.addLeaderCallout(cx + cw / 2.0, cy, planX0 + lx + 900.0, nextCallY(),
            "C1: %.0f x %.0f".format(cw, cd), LAYER_TEXT, callH)

        // ── Drop panel when the input dimensions one ─────────────────────────
        val hasDrop = input.dropThickness > 0.0 && input.dropSizeX > 0.0 && input.dropSizeY > 0.0
        if (hasDrop) {
            ex.addPolyline(
                listOf(
                    (cx - input.dropSizeX / 2.0) to (cy - input.dropSizeY / 2.0),
                    (cx + input.dropSizeX / 2.0) to (cy - input.dropSizeY / 2.0),
                    (cx + input.dropSizeX / 2.0) to (cy + input.dropSizeY / 2.0),
                    (cx - input.dropSizeX / 2.0) to (cy + input.dropSizeY / 2.0)
                ),
                LAYER_DROP, closed = true
            )
            ex.addLeaderCallout(cx + input.dropSizeX / 2.0, cy - input.dropSizeY / 2.0,
                planX0 + lx + 900.0, nextCallY(),
                "DROP %.0f x %.0f x %.0f".format(input.dropSizeX, input.dropSizeY, input.dropThickness), LAYER_TEXT, callH)
        }

        // ── Rebar on plan: representative bar lines + one callout per strip/direction/face ──
        fun barCallout(r: RebarResult?): String? =
            if (r == null || r.bars <= 0 || r.diameter <= 0) null else "${r.bars}φ${r.diameter}@${r.spacing}"

        fun bottomBarsX(r: RebarResult?, bandCentre: Double, bandHalf: Double, tag: String, callX: Double, callY: Double) {
            val label = barCallout(r) ?: return
            val n = 3
            for (i in 1..n) {
                val y = bandCentre - bandHalf + bandHalf * 2.0 * i / (n + 1.0)
                if (y >= planY0 + cover && y <= planTop - cover) ex.addLine2D(planX0 + cover, y, planX0 + lx - cover, y, LAYER_BOT)
            }
            ex.addLeaderCallout(planX0 + lx * 0.72, bandCentre, callX, callY, "$tag: $label", LAYER_TEXT, callH)
        }

        fun bottomBarsY(r: RebarResult?, bandCentre: Double, bandHalf: Double, tag: String, callX: Double, callY: Double) {
            val label = barCallout(r) ?: return
            val n = 3
            for (i in 1..n) {
                val x = bandCentre - bandHalf + bandHalf * 2.0 * i / (n + 1.0)
                if (x >= planX0 + cover && x <= planX0 + lx - cover) ex.addLine2D(x, planY0 + cover, x, planTop - cover, LAYER_BOT)
            }
            ex.addLeaderCallout(bandCentre, planY0 + ly * 0.28, callX, callY, "$tag: $label", LAYER_TEXT, callH)
        }

        fun topBarsX(r: RebarResult?, tag: String, callX: Double, callY: Double, extFactor: Double) {
            val label = barCallout(r) ?: return
            val ln = (lx - cw).coerceAtLeast(0.0) // clear span, engine formula (8.10.3.2.1 / ECP 6-2-5-5-a)
            val ext = extFactor * ln // standard arrangement: 0.30 Ln column strip, 0.22 Ln middle strip (as the on-screen sections)
            val n = 3
            val bandHalf = (cswX / 2.0).coerceAtMost(cd / 2.0 + 500.0)
            val xFrom = (cx - ext).coerceAtLeast(planX0 + cover)
            val xTo = (cx + ext).coerceAtMost(planX0 + lx - cover)
            for (i in 1..n) {
                val y = cy - bandHalf + bandHalf * 2.0 * i / (n + 1.0)
                if (y >= planY0 + cover && y <= planTop - cover) ex.addLine2D(xFrom, y, xTo, y, LAYER_TOP)
            }
            ex.addLeaderCallout(cx + ext, cy + bandHalf, callX, callY, "$tag: $label (${"%.2f".format(extFactor)} LN)", LAYER_TEXT, callH)
        }

        fun topBarsY(r: RebarResult?, tag: String, callX: Double, callY: Double, extFactor: Double) {
            val label = barCallout(r) ?: return
            val ln = (ly - cd).coerceAtLeast(0.0)
            val ext = extFactor * ln
            val n = 3
            val bandHalf = (cswY / 2.0).coerceAtMost(cw / 2.0 + 500.0)
            val yFrom = (cy - ext).coerceAtLeast(planY0 + cover)
            val yTo = (cy + ext).coerceAtMost(planTop - cover)
            for (i in 1..n) {
                val x = cx - bandHalf + bandHalf * 2.0 * i / (n + 1.0)
                if (x >= planX0 + cover && x <= planX0 + lx - cover) ex.addLine2D(x, yFrom, x, yTo, LAYER_TOP)
            }
            ex.addLeaderCallout(cx - bandHalf, cy + ext, callX, callY, "$tag: $label (${"%.2f".format(extFactor)} LN)", LAYER_TEXT, callH)
        }

        bottomBarsX(res.columnStripBotRebar, cy, (cswX / 2.0).coerceAtLeast(300.0), "CS-X BOT", callX, nextCallY())
        bottomBarsX(res.middleStripBotRebar, planY0 + ly * 0.12, 300.0, "MS-X BOT", callX, nextCallY())
        bottomBarsY(res.columnStripBotRebarY, cx, (cswY / 2.0).coerceAtLeast(300.0), "CS-Y BOT", callX, nextCallY())
        bottomBarsY(res.middleStripBotRebarY, planX0 + lx * 0.12, 300.0, "MS-Y BOT", callX, nextCallY())
        topBarsX(res.columnStripTopRebar, "CS-X TOP", callX, nextCallY(), 0.30)
        topBarsX(res.middleStripTopRebar, "MS-X TOP", callX, nextCallY(), 0.22)
        topBarsY(res.columnStripTopRebarY, "CS-Y TOP", callX, nextCallY(), 0.30)
        topBarsY(res.middleStripTopRebarY, "MS-Y TOP", callX, nextCallY(), 0.22)

        // ── Punching studs: schematic ring from machine-readable fields only ──
        val studs = res.punchingReinforcement
        if (studs != null && studs.bars > 0 && studs.diameter > 0 && studs.spacing > 0) {
            val off = ((res.punchingPerimeter - 2.0 * (cw + cd)) / 8.0).coerceAtLeast(150.0)
            val ch = off // 45-degree chamfer at the ring corners
            val ring = listOf(
                (cx - cw / 2.0 - off + ch) to (cy - cd / 2.0 - off),
                (cx + cw / 2.0 + off - ch) to (cy - cd / 2.0 - off),
                (cx + cw / 2.0 + off) to (cy - cd / 2.0 - off + ch),
                (cx + cw / 2.0 + off) to (cy + cd / 2.0 + off - ch),
                (cx + cw / 2.0 + off - ch) to (cy + cd / 2.0 + off),
                (cx - cw / 2.0 - off + ch) to (cy + cd / 2.0 + off),
                (cx - cw / 2.0 - off) to (cy + cd / 2.0 + off - ch),
                (cx - cw / 2.0 - off) to (cy - cd / 2.0 - off + ch)
            )
            ex.addPolyline(ring, LAYER_STUD, closed = true)
            // Walk the ring perimeter at the design spacing; never more dots than the bar count.
            var drawn = 0
            for (i in ring.indices) {
                val (x1, y1) = ring[i]
                val (x2, y2) = ring[(i + 1) % ring.size]
                val segLen = kotlin.math.hypot(x2 - x1, y2 - y1)
                var s = 0.0
                while (s <= segLen && drawn < studs.bars) {
                    ex.addRebarDot(x1 + (x2 - x1) * s / segLen, y1 + (y2 - y1) * s / segLen, studs.diameter.toDouble(), LAYER_STUD)
                    drawn++
                    s += studs.spacing.toDouble()
                }
            }
            ex.addLeaderCallout(cx + cw / 2.0 + off, cy, callX, nextCallY(),
                "PUNCHING STUDS: ${studs.bars}φ${studs.diameter}@${studs.spacing} (SCHEMATIC)", LAYER_TEXT, callH)
        } else if (!res.punchingShearOk) {
            // No studs and the check fails: the sheet must not claim concrete alone carries Vu.
            ex.addLeaderCallout(cx + cw / 2.0 + 200.0, cy, callX, nextCallY(),
                "PUNCHING SHEAR FAILS: Vu > Vc - SEE CALC", LAYER_TEXT, callH)
        } else {
            ex.addLeaderCallout(cx + cw / 2.0 + 200.0, cy, callX, nextCallY(),
                "PUNCHING: CONCRETE ALONE OK", LAYER_TEXT, callH)
        }

        // ── Sections A-A (column strip) and B-B (middle strip) ───────────────
        val secX0 = planX0 + lx + 5800.0
        val stubH = 800.0
        val lnX = (lx - cw).coerceAtLeast(0.0)

        fun section(baseY: Double, tag: String, bot: RebarResult?, top: RebarResult?, withDrop: Boolean, extFactor: Double) {
            val y0 = baseY + stubH // slab soffit
            ex.addText(secX0, y0 + t + 700.0, tag, viewH, LAYER_TEXT)
            ex.addPolyline(listOf(secX0 to y0, secX0 + lx to y0, secX0 + lx to y0 + t, secX0 to y0 + t), LAYER_SLAB, closed = true)
            val colX = secX0 + (cx - planX0)
            if (withDrop && hasDrop) {
                ex.addPolyline(
                    listOf(
                        (colX - input.dropSizeX / 2.0) to (y0 - input.dropThickness),
                        (colX + input.dropSizeX / 2.0) to (y0 - input.dropThickness),
                        (colX + input.dropSizeX / 2.0) to y0,
                        (colX - input.dropSizeX / 2.0) to y0
                    ),
                    LAYER_DROP, closed = true
                )
                if (input.dropThickness >= 150.0) {
                    ex.addDimensionV(y0 - input.dropThickness, y0, colX - input.dropSizeX / 2.0 - 250.0, "%.0f".format(input.dropThickness), LAYER_DIM, offset = 200.0)
                }
            }
            // Column stub below the slab (or drop).
            val stubTop = if (withDrop && hasDrop) y0 - input.dropThickness else y0
            ex.addPolyline(
                listOf((colX - cw / 2.0) to (stubTop - stubH), (colX + cw / 2.0) to (stubTop - stubH), (colX + cw / 2.0) to stubTop, (colX - cw / 2.0) to stubTop),
                LAYER_COL, closed = true
            )
            // Bottom bars across the span at true spacing (capped count for readability).
            val botLabel = barCallout(bot)
            if (botLabel != null && bot != null) {
                val step = bot.spacing.toDouble().coerceAtLeast(lx / 80.0)
                var x = secX0 + cover
                while (x <= secX0 + lx - cover) {
                    ex.addRebarDot(x, y0 + cover + bot.diameter / 2.0, bot.diameter.toDouble(), LAYER_BOT)
                    x += step
                }
                ex.addLeaderCallout(secX0 + lx * 0.7, y0 + cover, secX0 + lx * 0.7 + 300.0, y0 - 350.0, "BOT: $botLabel", LAYER_TEXT, callH)
            }
            // Top bars over the support zone, extent 0.3 ln as on the screen section.
            val topLabel = barCallout(top)
            if (topLabel != null && top != null) {
                val ext = extFactor * lnX
                val step = top.spacing.toDouble().coerceAtLeast(ext / 30.0)
                var x = (colX - ext).coerceAtLeast(secX0 + cover)
                val xEnd = (colX + ext).coerceAtMost(secX0 + lx - cover)
                while (x <= xEnd) {
                    ex.addRebarDot(x, y0 + t - cover - top.diameter / 2.0, top.diameter.toDouble(), LAYER_TOP)
                    x += step
                }
                ex.addLeaderCallout(colX + ext, y0 + t - cover, colX + ext + 300.0, y0 + t + 400.0, "TOP: $topLabel (${"%.2f".format(extFactor)} LN)", LAYER_TEXT, callH)
            }
            ex.addDimensionV(y0, y0 + t, secX0 + lx + 250.0, "%.0f".format(t), LAYER_DIM, offset = 200.0)
        }

        section(planY0 + ly - 1900.0, "SECTION A-A (COLUMN STRIP)", res.columnStripBotRebar, res.columnStripTopRebar, withDrop = true, extFactor = 0.30)
        section(planY0 + 900.0, "SECTION B-B (MIDDLE STRIP)", res.middleStripBotRebar, res.middleStripTopRebar, withDrop = false, extFactor = 0.22)

        // ── Design notes (bottom-left, all ASCII) ────────────────────────────
        val notes = mutableListOf<String>()
        notes.add("DESIGN NOTES:")
        notes.add("CODE: $codeLabel")
        notes.add("CONCRETE: $concreteLabel; STEEL: fy = %.0f MPa; COVER: %.0f mm".format(input.fy, cover))
        notes.add("SLAB: %.0f mm".format(t) + if (hasDrop) "; DROP PANEL: %.0f mm".format(input.dropThickness) else "")
        notes.add("METHOD: ${input.designMethod.displayName}; PANEL: ${input.panelType.displayName}; STRIP WIDTHS PER CALC")
        if (res.punchingReinforcement != null && res.punchingReinforcement.bars > 0) {
            notes.add("STUD RING SCHEMATIC - COUNT AND SPACING FROM THE PUNCHING CALC; LAYOUT PER DESIGNER")
        } else if (!res.punchingShearOk) {
            notes.add("PUNCHING: CONCRETE ALONE DOES NOT CARRY Vu - SHEAR REINFORCEMENT OR A THICKER SLAB IS REQUIRED; NONE DESIGNED ON THIS SHEET")
        } else {
            notes.add("PUNCHING: CONCRETE ALONE CARRIES Vu - NO SHEAR REINFORCEMENT REQUIRED")
        }
        // The verdict stands on its own. A drawing that sends the reader to another document is a dead
        // end on a phone, and a verdict the page did not make is worse than no verdict: when checks could
        // not run the sheet says which way the ones that did run came out, that the design is not
        // complete, and why, in the same words the page banner uses.
        val noteMaxChars = (((lx + 5800.0 + lx + 900.0) * 0.9) / (noteH * 0.72)).toInt().coerceAtLeast(30)
        val verdict = if (res.notAssessedReason != null) {
            val reason = asciiText(res.notAssessedReasonEn ?: res.notAssessedReason)
            "VERDICT: THE CHECKS THAT RAN PASSED; THIS DESIGN IS NOT COMPLETE" +
                if (reason.isEmpty()) "" else " - $reason"
        } else if (res.isSafe) {
            "VERDICT: SAFE"
        } else {
            "VERDICT: FAIL - A CHECKED LIMIT IS NOT MET"
        }
        wrapNote(verdict, noteMaxChars).forEach { notes.add(it) }
        if (res.dropRequired && !hasDrop) notes.add("CALC CALLS FOR A DROP PANEL - NOT DIMENSIONED IN THE INPUTS")
        notes.add("NO OPENINGS IN THIS DESIGN. OPENINGS NEAR COLUMNS REQUIRE A PUNCHING RECHECK.")
        notes.add("REBAR: 12 m STOCK; A BAR OVER 12 m IS SPLICED, LAP = 1.3 lb (ECP 203-2025 4-2-5-4-4-1). NO FIELD CRANKS IN A FLAT SLAB.")
        // Warnings are wrapped to the notes width, never cut. The schedule band moves down by the lines
        // they add, so the notes and the schedule cannot overlap.
        if (warnings.isNotEmpty()) {
            val maxChars = noteMaxChars
            notes.add("WARNINGS:")
            // A wrapped line hangs under the bullet text, so it reads as the tail of the warning above
            // and not as a new item at the left margin.
            val hang = "    "
            warnings.forEach { w ->
                var cur = "- "
                var started = false
                w.split(' ').forEach { word ->
                    if (started && cur.length + 1 + word.length > maxChars) { notes.add(cur); cur = hang + word }
                    else cur = if (cur.endsWith(" ")) cur + word else "$cur $word"
                    started = true
                }
                notes.add(cur)
            }
        }
        notes.forEachIndexed { i, line ->
            ex.addText(planX0, 2050.0 - i * 250.0, line, noteH, LAYER_TEXT)
        }

        // ── Bar bending schedule, on the sheet under the design notes ────────
        // DxfExporter's appendBbsTable writes at a fixed y below the drawing, which on a framed
        // sheet lands outside the border, and the PDF drawing bitmap is rendered from the drawing
        // without entries, so it carried no schedule at all. Drawing it here keeps the DXF file,
        // the PDF drawing page and the app's DXF view on one sheet.
        val bbsTop = minOf(-800.0, 2050.0 - (notes.size - 1) * 250.0 - 600.0)

        // ── Sheet frame over the full content ────────────────────────────────
        val contentW = secX0 + lx + 900.0
        val contentH = planTop + 1600.0
        // The schedule must sit inside the border, so grow the frame downwards when it is drawn.
        val pad = (maxOf(contentW, contentH) * 0.08).coerceIn(40.0, 260.0)
        val titleBlockH = (contentW * 0.55).coerceIn(150.0, 2100.0) * 0.28
        val frameBottomDefault = -pad - titleBlockH - 40.0
        // Frame height with no schedule, then the room the cap leaves for the schedule band.
        val frameNoSchedule = contentH + pad - frameBottomDefault
        val maxDrop = (MAX_FRAME_HEIGHT - frameNoSchedule).coerceAtLeast(0.0)
        // The schedule band is capped so a long schedule cannot grow the sheet without limit: rows and
        // their text shrink together instead of the frame running past the page.
        val bbsRowNominal = if (bbsEntries.isEmpty()) 300.0 else minOf(300.0, BBS_BAND / (2.0 + bbsEntries.size))
        val wantedDrop = if (bbsEntries.isEmpty()) 0.0 else
            maxOf(0.0, frameBottomDefault - (bbsTop - bbsRowNominal * (2 + bbsEntries.size) - 420.0 - 150.0))
        val extraBottom = minOf(wantedDrop, maxDrop)
        val bbsRowH = if (bbsEntries.isEmpty()) bbsRowNominal else {
            // The band ends 150 above the border, so the last row is inside the frame even when the
            // cap has taken the room the nominal row height wanted.
            val room = bbsTop - 420.0 - (frameBottomDefault - extraBottom + 150.0)
            minOf(bbsRowNominal, room / (2.0 + bbsEntries.size)).coerceAtLeast(60.0)
        }
        if (bbsEntries.isNotEmpty()) drawBbsSchedule(ex, bbsEntries, planX0, bbsTop, bbsRowH)
        ex.addSheetFrame(
            contentW, contentH, "FLAT SLAB PANEL", "$codeLabel - ${input.panelType.displayName}",
            extraBottom = extraBottom
        )
    }

    /**
     * ASCII rendering of engine text. The sheet is English only (ADR-009) and DXF text is not a
     * bidirectional layout, so the symbols the engine uses are spelled out and anything ASCII cannot
     * carry is dropped. Nothing here replaces the text with a reference to another document: a reason
     * that cannot be printed is still a reason the reader has to be given, and dropping it would hide
     * the one thing the line exists to say.
     */
    private fun asciiText(s: String): String = s
        .replace("≥", ">=").replace("≤", "<=")
        .replace("×", "x").replace("φ", "phi").replace("γ", "gamma")
        .replace("³", "^3").replace("²", "^2").replace("°", "deg")
        .replace("–", "-").replace("—", "-")
        .filter { it.code < 128 }
        .replace(Regex("\\s+"), " ")
        .trim()

    /**
     * Splits one note into lines no wider than [maxChars]. A continuation line is indented so it reads
     * as the tail of the note above it, and no line is ever cut: the note list grows downwards and the
     * frame follows it.
     */
    private fun wrapNote(text: String, maxChars: Int): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        text.split(' ').forEach { word ->
            when {
                cur.isEmpty() -> cur = word
                cur.length + 1 + word.length > maxChars -> { out.add(cur); cur = "    $word" }
                else -> cur = "$cur $word"
            }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    /**
     * Bar bending schedule table, same columns and row order as [DxfExporter]'s appended block,
     * drawn at a position on the sheet instead of below it. Rows come from BbsGenerator.
     */
    private fun drawBbsSchedule(
        ex: DxfExporter,
        entries: List<BbsEntry>,
        x0: Double,
        top: Double,
        rowH: Double
    ) {
        val bannerText = rowH * (210.0 / 300.0)
        val headerText = rowH * (140.0 / 300.0)
        val cellText = rowH * (130.0 / 300.0)
        val colWidths = doubleArrayOf(1200.0, 900.0, 900.0, 900.0, 800.0, 1600.0, 1400.0)
        val totalW = colWidths.sum()
        val headers = listOf("Member", "Bar Mark", "Dia (mm)", "Shape", "Qty", "Length/bar (mm)", "Total (kg)")
        val tableBottom = top - rowH * (2 + entries.size)

        // Banner
        ex.addPolyline(
            listOf(x0 to top, x0 + totalW to top, x0 + totalW to top - rowH, x0 to top - rowH),
            LAYER_BBS, closed = true
        )
        ex.addText(x0 + 60.0, top - rowH + rowH * 0.15, "BAR BENDING SCHEDULE (BBS)", bannerText, LAYER_BBS)

        // Column headers
        var cx = x0
        headers.forEachIndexed { i, h ->
            ex.addText(cx + 30.0, top - 2 * rowH + rowH * 0.20, h, headerText, LAYER_BBS)
            cx += colWidths[i]
        }

        // Rows
        entries.forEachIndexed { r, entry ->
            val rowBottom = top - rowH * (3 + r)
            val cells = listOf(
                entry.memberMark,
                entry.barMark,
                "${entry.diameter}",
                "Code ${entry.shapeCode}",
                "${entry.count}",
                String.format(java.util.Locale.US, "%.0f", entry.totalLengthPerBar),
                String.format(java.util.Locale.US, "%.2f", entry.totalWeightKg)
            )
            var cellX = x0
            cells.forEachIndexed { i, cell ->
                ex.addText(cellX + 30.0, rowBottom + rowH * 0.20, cell, cellText, LAYER_BBS)
                cellX += colWidths[i]
            }
            ex.addLine2D(x0, rowBottom, x0 + totalW, rowBottom, LAYER_BBS)
        }

        // Outer border and column dividers
        ex.addPolyline(
            listOf(x0 to top, x0 + totalW to top, x0 + totalW to tableBottom, x0 to tableBottom),
            LAYER_BBS, closed = true
        )
        var divX = x0
        for (w in colWidths) {
            divX += w
            ex.addLine2D(divX, top - rowH, divX, tableBottom, LAYER_BBS)
        }
        ex.addLine2D(x0, top - rowH, x0 + totalW, top - rowH, LAYER_BBS)
        ex.addLine2D(x0, top - 2 * rowH, x0 + totalW, top - 2 * rowH, LAYER_BBS)

        // Summary
        val totalWeight = entries.sumOf { it.totalWeightKg }
        ex.addText(
            x0 + 60.0, tableBottom - 260.0,
            "TOTAL STEEL WEIGHT = " + String.format(java.util.Locale.US, "%.2f", totalWeight) + " kg",
            rowH * (180.0 / 300.0), LAYER_BBS
        )
    }
}
