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

    /**
     * Clearance between a label's end and a line it must not touch, in mm.
     *
     * It is the sheet's own callout shoulder (300) less a little, and it is stated here rather than fitted to a panel:
     * the label it holds clear of a climb is right-aligned to end this far short of the climber's x.
     */
    private const val CALLOUT_CLEARANCE = 200.0

    /** How far apart two callouts in the plan's column sit, in multiples of the callout text height. */
    private const val CALL_STEP_HEIGHTS = 1.30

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
     * Which end of its span a run of bars is set out from.
     *
     * A section row is symmetric about its own centre, so the two outer bands are set out from their own outer face -
     * that is what keeps the cover at both ends of the section - and the column strip is centred on the column. The
     * difference between what the bands leave and what the strip fills is the two gaps at the strip boundaries, and
     * setting the row out this way makes those two gaps equal instead of dumping one band's leftover at the face.
     */
    private enum class BarRunAnchor { START, END, CENTRE }

    fun typicalPanelSheet(
        input: FlatSlabInput,
        res: FlatSlabResult,
        codeLabel: String,
        concreteLabel: String,
        bbsEntries: List<BbsEntry> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). */
        warnings: List<String> = emptyList(),
        /**
         * The analysis named on the sheet. The caller resolves it per code: ECP 203 has no "Direct Design
         * Method", so its engine passes the empirical analysis' own name. Defaults to the enum name, which is
         * what the ACI and SBC sheets have always printed.
         */
        methodLabel: String = input.designMethod.displayName
    ): DxfDrawable = DxfDrawable { ex ->
        val lx = input.lx
        val ly = input.ly
        val t = input.slabThickness
        val cover = input.clearCover

        // ── Layout anchors (mm, all content in positive coordinates) ─────────
        val planX0 = 1200.0
        val planY0 = 3600.0
        val planTop = planY0 + ly
        // The scale this sheet prints at, and every text height set in paper millimetres at it. The heights used to be
        // model constants - 300, 240, 170 - which the shared fit then divided by the denominator it chose: on a page it
        // took to 1:260 the notes printed at 0.65 mm, a fifth of the 2.5 mm the sheet promises. A sheet's text is a
        // size on the paper, not a fraction of the drawing; the drawing's own offsets stay in model millimetres and the
        // fit scales them, which is what a scale is for. See PaperSheet.
        val sheetScale = PaperSheet.scaleFor(
            planX0 + lx + 5800.0 + maxOf(lx, ly) + 900.0,
            planTop + 1600.0
        )
        val titleH = PaperSheet.at(3.0, sheetScale)
        val viewH = PaperSheet.at(2.4, sheetScale)
        val noteH = PaperSheet.at(2.5, sheetScale)
        val callH = PaperSheet.at(2.5, sheetScale)
        // The schedule's row height was a constant tied to those heights - a 300 row whose cell text is 130/300 of it -
        // so a sheet could print text at one size and space it at another. It is expressed against the paper text now.
        // The notes' pitch was tied the same way; the paper spaces the notes it draws itself at 1.45 of the text height,
        // 0.05 mm a line tighter than the 1.47 this sheet used.
        val bbsRowPaper = PaperSheet.at(2.2, sheetScale) * (300.0 / 130.0)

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
        ex.addViewTitle(planX0, planTop + 1200.0, "FLAT SLAB - TYPICAL DESIGNED PANEL (${input.panelType.displayName.uppercase()})", titleH, LAYER_TEXT)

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

        // ── The callout column at the right of the plan ──────────────────────
        // Every label at this x goes through one rule: ordered by the height of the point its leader starts from, and
        // stepped by a multiple of the note text height - never by a millimetre count. A fixed step fits the panel it
        // was measured on and collides on the next: the bottom stack was anchored to the bottom of the plan and the
        // top stack to the top, so on a 4.5 m panel the two met 100 mm apart under 170 mm text. The first attempt at
        // this fixed the bar labels only and moved the collisions onto their neighbours at the same x - the two strip
        // callouts and the column label - which is why the rule is per x and not per group. The column is held inside
        // the plan height so it cannot run into the section views above it; when the labels do not fit there, the
        // sheet prints the step it used rather than tightening itself silently.
        val callX = planX0 + lx + 900.0
        val calloutSlots = mutableListOf<Pair<Double, (Double) -> Unit>>()
        fun calloutAt(anchorY: Double, draw: (Double) -> Unit) { calloutSlots.add(anchorY to draw) }
        val calloutNotes = mutableListOf<String>()

        // Strip boundaries, ECP Fig 6-7 / ACI 8.4.1.5: Lmin/4 each side of the column axis, clipped to
        // the panel. CS-X bars run along X, so the CS-X band's width is measured along Y (and CS-Y along X).
        val cswX = res.columnStripWidthX.coerceIn(0.0, ly)
        val cswY = res.columnStripWidthY.coerceIn(0.0, lx)
        if (cswX > 0.0) {
            val y1 = (cy - cswX / 2.0).coerceAtLeast(planY0)
            val y2 = (cy + cswX / 2.0).coerceAtMost(planTop)
            ex.addLine2D(planX0, y1, planX0 + lx, y1, LAYER_STRIP)
            ex.addLine2D(planX0, y2, planX0 + lx, y2, LAYER_STRIP)
            calloutAt((y1 + y2) / 2.0) { y ->
                ex.addLeaderCallout(planX0 + lx - 100.0, (y1 + y2) / 2.0, callX, y,
                    "COLUMN STRIP X = %.0f".format(cswX), LAYER_TEXT, callH)
            }
        }
        if (cswY > 0.0) {
            val x1 = (cx - cswY / 2.0).coerceAtLeast(planX0)
            val x2 = (cx + cswY / 2.0).coerceAtMost(planX0 + lx)
            ex.addLine2D(x1, planY0, x1, planTop, LAYER_STRIP)
            ex.addLine2D(x2, planY0, x2, planTop, LAYER_STRIP)
            calloutAt(planTop - 100.0) { y ->
                ex.addLeaderCallout((x1 + x2) / 2.0, planTop - 100.0, callX, y,
                    "COLUMN STRIP Y = %.0f".format(cswY), LAYER_TEXT, callH)
            }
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
        calloutAt(cy - 1.0) { y ->
            ex.addLeaderCallout(cx + cw / 2.0, cy, callX, y, "C1: %.0f x %.0f".format(cw, cd), LAYER_TEXT, callH)
        }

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
                planX0 + lx + 900.0, planY0 + 3900.0,
                "DROP %.0f x %.0f x %.0f".format(input.dropSizeX, input.dropSizeY, input.dropThickness), LAYER_TEXT, callH)
        }

        // ── Rebar on plan: representative bar lines + one callout per strip/direction/face ──
        // The office's bar-mark grammar: <count> <T><dia>-<spacing>, T being their letter for a deformed bar.
        fun barCallout(r: RebarResult?): String? =
            if (r == null || r.bars <= 0 || r.diameter <= 0) null
            else BarMarkGrammar.format(r.bars, BarMarkGrammar.HIGH_YIELD, r.diameter, null, r.spacing.toString())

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

        if (barCallout(res.columnStripBotRebar) != null)
            calloutAt(cy) { y -> bottomBarsX(res.columnStripBotRebar, cy, (cswX / 2.0).coerceAtLeast(300.0), "CS-X BOT", callX, y) }
        if (barCallout(res.middleStripBotRebar) != null)
            calloutAt(planY0 + ly * 0.12) { y -> bottomBarsX(res.middleStripBotRebar, planY0 + ly * 0.12, 300.0, "MS-X BOT", callX, y) }
        if (barCallout(res.columnStripBotRebarY) != null)
            calloutAt(cy + 1.0) { y -> bottomBarsY(res.columnStripBotRebarY, cx, (cswY / 2.0).coerceAtLeast(300.0), "CS-Y BOT", callX, y) }
        if (barCallout(res.middleStripBotRebarY) != null)
            calloutAt(planY0 + ly * 0.28) { y -> bottomBarsY(res.middleStripBotRebarY, planX0 + lx * 0.12, 300.0, "MS-Y BOT", callX, y) }
        if (barCallout(res.columnStripTopRebar) != null)
            calloutAt(cy + 2.0) { y -> topBarsX(res.columnStripTopRebar, "CS-X TOP", callX, y, 0.30) }
        if (barCallout(res.middleStripTopRebar) != null)
            calloutAt(planTop - 1.0) { y -> topBarsX(res.middleStripTopRebar, "MS-X TOP", callX, y, 0.22) }
        if (barCallout(res.columnStripTopRebarY) != null)
            calloutAt(cy + 3.0) { y -> topBarsY(res.columnStripTopRebarY, "CS-Y TOP", callX, y, 0.30) }
        if (barCallout(res.middleStripTopRebarY) != null)
            calloutAt(planTop - 2.0) { y -> topBarsY(res.middleStripTopRebarY, "MS-Y TOP", callX, y, 0.22) }
        // The punching line is one callout in the same column: the ring schematic when studs are designed, and the
        // verdict on concrete alone when they are not. One of the two always prints, so the column always has it.
        val punchingCallout = com.civileg.app.domain.calculations.utils.FlatSlabStuds.callout(res)
            ?: if (!res.punchingShearOk) "PUNCHING SHEAR FAILS: Vu > Vc - SEE CALC" else "PUNCHING: CONCRETE ALONE OK"
        calloutAt(cy + 4.0) { y -> ex.addLeaderCallout(cx + cw / 2.0 + 200.0, cy, callX, y, punchingCallout, LAYER_TEXT, callH) }

        run {
            val midY = planY0 + ly / 2.0
            val ruleStep = callH * CALL_STEP_HEIGHTS
            val needed = (calloutSlots.size - 1) * ruleStep
            val step = if (needed <= ly) ruleStep else (ly / (calloutSlots.size - 1.0)).coerceAtLeast(callH)
            if (needed > ly) {
                calloutNotes.add(
                    "CALLOUT COLUMN: %d LABELS AT %.2f x TEXT HEIGHT NEED %.0f mm OF PLAN HEIGHT, THE PANEL GIVES %.0f mm - DRAWN AT THE TIGHTER STEP"
                        .format(calloutSlots.size, CALL_STEP_HEIGHTS, needed, ly)
                )
            }
            calloutSlots.sortedBy { it.first }.forEachIndexed { i, (_, draw) ->
                draw(midY + ((calloutSlots.size - 1) / 2.0 - i) * step)
            }
        }

        // ── Punching studs: schematic ring from machine-readable fields only ──
        val studs = res.punchingReinforcement
        // One wording for the ring: the same helper the report row and the schedule note read.
        val studLine = com.civileg.app.domain.calculations.utils.FlatSlabStuds.callout(res)
        if (studs != null && studLine != null) {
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
            // The label for this ring is one entry in the callout column above, so its leader lands with the rest.
        }

        // ── Sections: one cut in each direction ──────────────────────────────
        // A section along X cuts the bars that run along Y, so it shows the Y set across the Y strips; a section along Y
        // shows the X set across the X strips. Two cuts along the same axis would show the same steel - the strips run
        // the full length of the panel, so every X cut crosses the same bands - which is why the pair is one cut each way.
        // And the count printed beside a layer is the number of bars drawn for it: the dots are the count.
        // The sections sit far enough right that the plan's callout column cannot reach them. The column's labels start
        // at callX = planX0 + lx + 900 and run right at this sheet's text height; the sections' labels are placed to the
        // LEFT of their own elbows, so their left edge is fixed by the section's bar run. At the 250 mm text the sheet
        // sets now, the longest column label - "COLUMN STRIP X = 2250", 21 characters, 3,255 mm - reached 695 mm into
        // the section's TOP label on the 4.5 x 4.5 panel, and the bar callout under it reached 120 mm into the BOT one:
        // two overlaps the lint found and the diff could not show. The gap is what buys that room. 5800 left 2,560 mm
        // between the two origins, which is sixteen characters at this height; 6800 leaves 3,560. A narrower panel moves
        // the section's elbow left with its bar run and takes room back, so this is the number to raise if a smaller
        // panel is ever added to the lint's samples.
        val secX0 = planX0 + lx + 6800.0
        val stubH = 800.0

        /**
         * Dots at exactly [spacingMm], as many of [bars] as fit between [from] and [to]; returns how many were drawn.
         *
         * The spacing is never compressed to make a count fit. Squeezing the pitch to fit an extent is what drew fourteen
         * bars at 11.9 mm centres under a callout that printed 105 mm on this section's first artifact run: the count was
         * right, the drawing was impossible, and nothing on the sheet said so. A count that does not fit its extent is a
         * fault in the extent, and it surfaces here as a smaller returned number for the label to state.
         *
         * Where the run sits inside that extent is [anchor], and it is not a cosmetic choice. Setting every run out
         * from the left edge of its band put the whole leftover at the far end: the section read 25 mm of cover at one
         * face and 110 at the other, and the strip boundary fell exactly one printed pitch from the last strip bar, so
         * thirty bars in the column strip read as thirty-one. The row has to be symmetric, and it has to keep the
         * cover at both faces, which is what [BarRunAnchor.START] on the left band and [BarRunAnchor.END] on the right
         * band give, with the strip centred between them.
         */
        fun rebarDots(from: Double, to: Double, bars: Int, spacingMm: Double, y: Double, dia: Int, layer: String,
                      anchor: BarRunAnchor = BarRunAnchor.START): Int {
            if (bars <= 0 || dia <= 0 || to <= from || spacingMm <= 0.0) return 0
            val fits = ((to - from) / spacingMm).toInt() + 1
            val n = minOf(bars, fits)
            val run = (n - 1) * spacingMm
            val start = when (anchor) {
                BarRunAnchor.START -> from
                BarRunAnchor.END -> to - run
                BarRunAnchor.CENTRE -> (from + to) / 2.0 - run / 2.0
            }
            for (i in 0 until n) ex.addRebarDot(start + i * spacingMm, y, dia.toDouble(), layer)
            return n
        }

        /** Says so in the label when a band could not hold all of a strip's bars at the printed pitch. */
        fun drawnOf(n: Int, of: Int): String = if (n >= of) "" else " ($n OF $of FIT)"

        /**
         * One strip's count split over the bands it occupies.
         *
         * The engine designs a middle strip as one width spanning both sides of the column strip (ECPFlatSlab.kt:263,
         * midStripWidth = lx - columnStripWidth), so its count is the two bands together. The share each band carries is
         * what gets drawn, and the label states both shares so a reader can add them back to the design's number. No
         * per-band design count is invented: the engine does not make one.
         */
        fun shareOf(bars: Int, widths: List<Double>): List<Int> {
            val total = widths.sum()
            if (bars <= 0 || total <= 0.0) return widths.map { 0 }
            val out = widths.map { (bars * it / total).toInt() }.toMutableList()
            var rest = bars - out.sum()
            val order = widths.indices.sortedByDescending { widths[it] }
            var k = 0
            while (rest > 0 && order.isNotEmpty()) { out[order[k % order.size]] += 1; rest--; k++ }
            return out
        }

        fun section(
            baseY: Double,
            tag: String,
            alongY: Boolean,
            colBot: RebarResult?, midBot: RebarResult?,
            colTop: RebarResult?, midTop: RebarResult?,
            colStripWidth: Double,
            withDrop: Boolean,
            extFactor: Double,
            /** Heights the caller fixes when the section's callouts share the gap with the section below. */
            midBotY: Double? = null,
            topColY: Double? = null,
            topMidY: Double? = null,
            /**
             * The x the bottom column-strip label must end before, or null when nothing climbs past it.
             *
             * The section below reaches its own labels through the gap between the two sections, and that climb is
             * what crossed this label. The limit is the climber's own x, computed by the caller from the same
             * expression the lower section draws its leader from - the constraint is passed in, never a coordinate
             * fitted to one panel.
             */
            botLabelRightLimitMm: Double? = null
        ) {
            val spanMm = if (alongY) ly else lx
            val colCentre = (if (alongY) cy - planY0 else cx - planX0).coerceIn(0.0, spanMm)
            val lnSpan = (spanMm - (if (alongY) cd else cw)).coerceAtLeast(0.0)
            // The engine designs the middle strip as one width spanning both sides of the column strip (ECPFlatSlab.kt:263),
            // so that is the width the count belongs to; the two bands below carry shares of it.
            val midStripWidthMm = (spanMm - colStripWidth).coerceAtLeast(0.0)
            val y0 = baseY + stubH // slab soffit
            ex.addViewTitle(secX0, y0 + t + 700.0, tag, viewH, LAYER_TEXT)
            ex.addPolyline(listOf(secX0 to y0, secX0 + spanMm to y0, secX0 + spanMm to y0 + t, secX0 to y0 + t), LAYER_SLAB, closed = true)
            val colX = secX0 + colCentre
            // The drop and the column are rectangles, so each cut sees its own width: the X cut sees the Y dimensions.
            val dropW = if (alongY) input.dropSizeY else input.dropSizeX
            val stubW = if (alongY) cd else cw
            if (withDrop && hasDrop) {
                ex.addPolyline(
                    listOf(
                        (colX - dropW / 2.0) to (y0 - input.dropThickness),
                        (colX + dropW / 2.0) to (y0 - input.dropThickness),
                        (colX + dropW / 2.0) to y0,
                        (colX - dropW / 2.0) to y0
                    ),
                    LAYER_DROP, closed = true
                )
                if (input.dropThickness >= 150.0) {
                    ex.addDimensionV(y0 - input.dropThickness, y0, colX - dropW / 2.0 - 250.0, "%.0f".format(input.dropThickness), LAYER_DIM, offset = 200.0)
                }
            }
            // Column stub below the slab (or drop).
            val stubTop = if (withDrop && hasDrop) y0 - input.dropThickness else y0
            ex.addPolyline(
                listOf((colX - stubW / 2.0) to (stubTop - stubH), (colX + stubW / 2.0) to (stubTop - stubH), (colX + stubW / 2.0) to stubTop, (colX - stubW / 2.0) to stubTop),
                LAYER_COL, closed = true
            )
            // The bands this cut crosses: the column strip centred on the column, and the two middle strips either side.
            val colFrom = secX0 + (colCentre - colStripWidth / 2.0).coerceAtLeast(0.0)
            val colTo = secX0 + (colCentre + colStripWidth / 2.0).coerceAtMost(spanMm)
            val leftFrom = secX0 + cover
            val leftTo = (colFrom - cover).coerceAtLeast(leftFrom)
            val rightFrom = (colTo + cover).coerceAtMost(secX0 + spanMm - cover)
            val rightTo = secX0 + spanMm - cover
            val bandWidths = listOf((leftTo - leftFrom).coerceAtLeast(0.0), (rightTo - rightFrom).coerceAtLeast(0.0))

            // Bottom bars: the column strip over its own band, the middle strip over the two bands with its count split.
            // The column strip's note is 3.7 m wide and it is set out from the strip's centre, so its tail reaches the
            // far face of the strip. At 350 below the soffit that tail crossed the bar line drawn at the far face and
            // the exported sheet carried the note over drawn steel; measured on the sheet, 1050 clears that line.
            if (colBot != null && colBot.bars > 0 && colBot.diameter > 0) {
                val drawn = rebarDots(colFrom + cover, colTo - cover, colBot.bars, colBot.spacing.toDouble(),
                    y0 + cover + colBot.diameter / 2.0, colBot.diameter, LAYER_BOT, BarRunAnchor.CENTRE)
                val label = barCallout(colBot)
                val botText = if (label != null) "BOT: $label (COLUMN STRIP ${"%.0f".format(colStripWidth)}${drawnOf(drawn, colBot.bars)})" else null
                if (botText != null) {
                    if (botLabelRightLimitMm == null) {
                        ex.addLeaderCallout((colFrom + colTo) / 2.0, y0 + cover, (colFrom + colTo) / 2.0 + 300.0, y0 - 1050.0,
                            botText, LAYER_TEXT, callH)
                    } else {
                        // Right-aligned to end a clearance short of the climb, so the label sits left of it instead of
                        // under it. If that would put its left end outside the section, the label does not fit the gap:
                        // the sheet says so rather than nudging it into the callout column.
                        val width = botText.length * 0.62 * callH
                        val right = botLabelRightLimitMm - CALLOUT_CLEARANCE
                        val left = right - width
                        if (left < secX0 + cover) {
                            calloutNotes.add(
                                "SECTION CALLOUTS: the column-strip bottom label is %.0f mm wide and the clear run before the climb is %.0f mm, so its left end runs past the section edge"
                                    .format(width, right - (secX0 + cover))
                            )
                        }
                        ex.addLeaderCallout((colFrom + colTo) / 2.0, y0 + cover, right, y0 - 1050.0, botText, LAYER_TEXT, callH,
                            textToLeftOfElbow = true)
                    }
                }
            }
            if (midBot != null && midBot.bars > 0 && midBot.diameter > 0) {
                val shares = shareOf(midBot.bars, bandWidths)
                val yb = y0 + cover + midBot.diameter / 2.0
                val l = rebarDots(leftFrom, leftTo, shares[0], midBot.spacing.toDouble(), yb, midBot.diameter, LAYER_BOT,
                    BarRunAnchor.START)
                val r = rebarDots(rightFrom, rightTo, shares[1], midBot.spacing.toDouble(), yb, midBot.diameter, LAYER_BOT,
                    BarRunAnchor.END)
                val label = barCallout(midBot)
                if (label != null) ex.addLeaderCallout(rightTo - 200.0, y0 + cover, rightTo + 300.0, midBotY ?: (y0 - 700.0),
                    "BOT: $label (MIDDLE STRIP ${"%.0f".format(midStripWidthMm)} BOTH BANDS, $l + $r${drawnOf(l + r, midBot.bars)})",
                    LAYER_TEXT, callH)
            }

            // Top bars: over the support zone only, each strip over its own bands, same rule for the count.
            val ext = extFactor * lnSpan
            val zoneFrom = (colX - ext).coerceAtLeast(secX0 + cover)
            val zoneTo = (colX + ext).coerceAtMost(secX0 + spanMm - cover)
            val yTop = y0 + t - cover
            if (colTop != null && colTop.bars > 0 && colTop.diameter > 0) {
                val drawn = rebarDots(maxOf(colFrom + cover, zoneFrom), minOf(colTo - cover, zoneTo), colTop.bars, colTop.spacing.toDouble(),
                    yTop - colTop.diameter / 2.0, colTop.diameter, LAYER_TOP, BarRunAnchor.CENTRE)
                val label = barCallout(colTop)
                // This label is right-aligned to the LEFT of its elbow. To the right it is 3900 mm wide and the
                // middle-strip TOP leader has to climb through that same span to reach its own label above it, which
                // put a leader through this label's text in both sections. On the left the climb clears it.
                if (label != null) ex.addLeaderCallout(colX + ext, yTop, colX + ext + 300.0, topColY ?: (y0 + t + 400.0),
                    "TOP: $label (COLUMN STRIP ${"%.0f".format(colStripWidth)}${drawnOf(drawn, colTop.bars)})", LAYER_TEXT, callH,
                    textToLeftOfElbow = true)
            }
            if (midTop != null && midTop.bars > 0 && midTop.diameter > 0) {
                // The middle strip's top bars sit in the middle strip's own bands, not in what is left of the support
                // zone: the zone is the span extent, the strip is 1500 a side. Handing them the zone's remainder drew
                // fourteen bars into 180 mm at 11.9 mm centres under a callout that printed 105.
                val shares = shareOf(midTop.bars, bandWidths)
                val yt = yTop - midTop.diameter / 2.0
                val l = rebarDots(leftFrom, leftTo, shares[0], midTop.spacing.toDouble(), yt, midTop.diameter, LAYER_TOP,
                    BarRunAnchor.START)
                val r = rebarDots(rightFrom, rightTo, shares[1], midTop.spacing.toDouble(), yt, midTop.diameter, LAYER_TOP,
                    BarRunAnchor.END)
                val label = barCallout(midTop)
                if (label != null) ex.addLeaderCallout(rightTo - 200.0, yTop, rightTo + 300.0, topMidY ?: (y0 + t + 900.0),
                    "TOP: $label (MIDDLE STRIP ${"%.0f".format(midStripWidthMm)} BOTH BANDS, $l + $r${drawnOf(l + r, midTop.bars)})", LAYER_TEXT, callH)
            }
            ex.addDimensionV(y0, y0 + t, secX0 + spanMm + 250.0, "%.0f".format(t), LAYER_DIM, offset = 200.0)
        }

        // A-A cuts along X: its dots are the Y-direction bars, and the bands it crosses are the Y strips, whose width
        // along X is columnStripWidthY (the plan's CS-Y band, FlatSlabDxfSheet.kt:118-124) - not the CS-X band the plan
        // measures along Y. B-B is the same cut the other way, showing the X set across the X strips.
        // The sections sit one above the other, and their callouts reach into the gap between them: A's bottom
        // callouts hang below A and B's top callouts rise above B. On a short panel the two met 150 mm apart under
        // 170 mm text. The pair is held one step apart by lifting A's bottom callout, which only shortens its leader;
        // the gap between the sections holds it, and if it ever did not the sheet would print the line below rather
        // than tighten itself silently.
        // The four labels that share the gap belong to the row they came from: A-A's two bottom labels hang below
        // A-A and B-B's two top labels rise above B-B, each within one step of its own row, so a count can be tied to
        // the row it counts. What gives on a short panel is the step between the two labels of a pair, never which row
        // a label belongs to: stacking all four from A's soffit down put B-B's top labels 4.3 m above B-B on the 7.5 m
        // panel, nearer A-A than the row they count. If even one text height does not fit in the gap, the sheet prints
        // the line rather than tightening itself silently.
        val secStep = callH * CALL_STEP_HEIGHTS
        val gapBetweenSections = (planY0 + ly - 1900.0) - (planY0 + 900.0 + t)
        val secGapStep = minOf(secStep, (gapBetweenSections - 750.0) / 2.0).coerceAtLeast(callH)
        if (750.0 + 2.0 * secGapStep > gapBetweenSections) {
            calloutNotes.add(
                "SECTION CALLOUTS: the four labels between the sections need %.0f mm and the panel leaves %.0f mm, so they are drawn closer together than their own step"
                    .format(750.0 + 2.0 * secStep, gapBetweenSections)
            )
        }
        section(planY0 + ly - 1900.0, "SECTION A-A (Y-DIRECTION BARS)", false,
            res.columnStripBotRebarY, res.middleStripBotRebarY, res.columnStripTopRebarY, res.middleStripTopRebarY,
            colStripWidth = cswY, withDrop = true, extFactor = 0.30,
            midBotY = (planY0 + ly - 1900.0 + stubH) - 350.0 - secGapStep,
            // The climb that reaches past this section's bottom labels comes out of the section below it: B-B's
            // middle-strip TOP leader starts at its own rightTo - 200, so that is the x this label must end before.
            // Passed in as a constraint; the label's own position is not a constant.
            botLabelRightLimitMm = secX0 + ly - cover - 200.0)
        section(planY0 + 900.0, "SECTION B-B (X-DIRECTION BARS)", true,
            res.columnStripBotRebar, res.middleStripBotRebar, res.columnStripTopRebar, res.middleStripTopRebar,
            colStripWidth = cswX, withDrop = true, extFactor = 0.30,
            topMidY = (planY0 + 900.0 + stubH) + t + 400.0 + secGapStep)

        // ── Design notes, handed to the shared paper ─────────────────────────
        // The notes used to be wrapped and stacked here, in model millimetres, inside a frame this sheet drew for
        // itself: a hand wrap at 0.72 of the note height beside a wrap rule of 0.62, a line pitch of 1.47, and an
        // extraBottom that grew the frame downwards until the schedule fitted inside it. The paper does all of that
        // now - it wraps at its own text height, hangs the band under the drawing, draws the border and the title
        // block, and names what does not fit in one line pointing at the report instead of cutting a sentence. The
        // notes are handed over as one string per note, so each is wrapped once, by the one rule every sheet note
        // block uses, at the width the paper has for it.
        val notes = mutableListOf<String>()
        notes.addAll(calloutNotes)
        notes.add("DESIGN NOTES:")
        notes.add("CODE: $codeLabel")
        notes.add(com.civileg.app.domain.entities.StepsBasisNotice.sheetLine(codeLabel))
        notes.add("CONCRETE: $concreteLabel; STEEL: fy = %.0f MPa; COVER: %.0f mm".format(input.fy, cover))
        notes.add("SLAB: %.0f mm".format(t) + if (hasDrop) "; DROP PANEL: %.0f mm".format(input.dropThickness) else "")
        notes.add("METHOD: $methodLabel; PANEL: ${input.panelType.displayName}; STRIP WIDTHS PER CALC")
        // The scope of the method, one string: the paper wraps it with the rest of the notes. The sheet is an export
        // and carries no Arabic, so it prints the English half of the one constant; the report prints the build's
        // language.
        notes.add(com.civileg.app.domain.calculations.FlatSlabMethodScope.EN)
        // ECP 203 6-2-5-5 item هـ: the moment the column at each support takes out of the column-strip negative
        // moment. Two lines, not one: the figures, then the qualification that they are totals, so the number never
        // travels without it. Absent on a code that forms no column moment.
        com.civileg.app.domain.calculations.utils.FlatSlabColumnMoments.sheetLines(res)?.forEach { notes.add(it) }
        if (res.punchingReinforcement != null && res.punchingReinforcement.bars > 0) {
            notes.add("STUD RING SCHEMATIC - COUNT AND SPACING FROM THE PUNCHING CALC; LAYOUT PER DESIGNER")
            // The schedule on this sheet carries the stud row, so the sheet carries the length it was built on and
            // what that length leaves out - the same note the report prints under its schedule.
            com.civileg.app.domain.calculations.utils.FlatSlabStuds
                .noteEn(res, input.slabThickness, input.clearCover)?.let { note -> notes.add(note) }
        } else if (!res.punchingShearOk) {
            notes.add("PUNCHING: CONCRETE ALONE DOES NOT CARRY Vu - SHEAR REINFORCEMENT OR A THICKER SLAB IS REQUIRED; NONE DESIGNED ON THIS SHEET")
        } else {
            notes.add("PUNCHING: CONCRETE ALONE CARRIES Vu - NO SHEAR REINFORCEMENT REQUIRED")
        }
        if (res.notAssessedReason != null) {
            // A check that did not run is stated in the clause's own words, never as a label: the reader has to learn
            // what is missing and where it is written. The verdict word is never left standing alone.
            val reason = res.notAssessedReason
            notes.add("VERDICT: NOT CALCULATED - " + if (reason.all { it.code < 128 }) reason else "SEE PDF REPORT")
        } else {
            notes.add(if (res.isSafe) "VERDICT: SAFE" else "VERDICT: FAIL - SEE PDF REPORT")
        }
        if (res.dropRequired && !hasDrop) notes.add("CALC CALLS FOR A DROP PANEL - NOT DIMENSIONED IN THE INPUTS")
        notes.add("NO OPENINGS IN THIS DESIGN. OPENINGS NEAR COLUMNS REQUIRE A PUNCHING RECHECK.")
        notes.add("REBAR: 12 m STOCK; A BAR OVER 12 m IS SPLICED, LAP = 1.3 lb (ECP 203 4-2-5-4-1). NO FIELD CRANKS IN A FLAT SLAB.")
        // Warnings go over the same way, one string each with its bullet: the wrap rule hangs a bulleted line's
        // continuation under the bullet text, so a continuation reads as the tail of the warning above and not as a new
        // item at the left margin. Nothing is cut.
        if (warnings.isNotEmpty()) {
            notes.add("WARNINGS:")
            warnings.forEach { w -> notes.add("- $w") }
        }

        // ── Bar bending schedule, on the sheet under the design notes ────────
        // DxfExporter's appendBbsTable writes at a fixed y below the drawing, which on a framed
        // sheet lands outside the border, and the PDF drawing bitmap is rendered from the drawing
        // without entries, so it carried no schedule at all. Drawing it here keeps the DXF file,
        // the PDF drawing page and the app's DXF view on one sheet.
        // The schedule follows the drawing. It used to sit at a fixed -800 mm, a floor that existed to clear the notes
        // drawn above it in the model; the notes are in the paper's band now, and the floor left 4,800 mm of blank
        // sheet between the lowest ink and the banner - 48 mm of paper at 1:100, which is the whole of what pushed the
        // fit off the rung this sheet sizes its text at. Nothing else in the file referenced that floor: it arrived
        // with the merge that first drew the schedule here, and the notes' own 2050 mm baseline was its only reason.
        //
        // The lowest ink is the plan's axis circle - planY0 less 800 less its 280 radius, 2,520 mm - not the lowest
        // callout: B-B's bottom labels sit at 4,000 mm, a metre and a half higher, and anchoring to them would put the
        // banner across the axis marker. The gap is ten paper millimetres below that ink at the scale this sheet prints
        // at, so it is a paper measurement and holds whatever the callout text height turns out to be.
        val lowestInk = planY0 - 800.0 - 280.0
        val bbsTop = lowestInk - 10.0 * sheetScale
        // The schedule band is capped so a long schedule cannot grow the sheet without limit:
        // rows and their text shrink together instead of the frame running off the page.
        val bbsRowH =
            if (bbsEntries.isEmpty()) bbsRowPaper else minOf(bbsRowPaper, BBS_BAND / (2.0 + bbsEntries.size))
        if (bbsEntries.isNotEmpty()) drawBbsSchedule(ex, bbsEntries, planX0, bbsTop, bbsRowH)

        // ── The paper ────────────────────────────────────────────────────────
        // The frame is the paper's, not one this sheet asserts. addSheetFrame framed CONTENT: it padded it by up to 260
        // model mm a side and hung the title block below the content's bottom edge, so the border was the drawing's size
        // plus a margin and the sheet had no fixed page. ex.sheet draws the paper, fits the drawing, the notes band and
        // the title block to it, prints the scale it chose, and returns that denominator.
        //
        // The extent it is given is the drawing's own: both sections, A-A cutting lx and B-B the ly one, so the wider of
        // the two decides, and the schedule below them is measured from what was emitted rather than declared.
        val contentW = secX0 + maxOf(lx, ly) + 900.0
        val contentH = planTop + 1600.0
        // The sheet states one annotation height, noteH, and until now the dimensions were the only strings on it left
        // at the exporter's unset default: flushDimensionText was never called on this path, so every dimension came out
        // at the style's scale 1 - 2.5 model mm, about 0.05 mm on paper at this sheet's own size - while the notes and
        // the callouts beside them are drawn at noteH. Passing the height here picks the dimension style from it, so the
        // strings print at the size the rest of the sheet is read at.
        ex.flushDimensionText(noteH)
        ex.sheet(
            title = "FLAT SLAB PANEL",
            widthMm = contentW,
            heightMm = contentH,
            line1 = "$codeLabel - ${input.panelType.displayName}",
            line2 = "",
            summaryLines = notes,
            bandShareOfPaper = 0.45
        )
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
