package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/**
 * Review sheet for the soil-structure page: the footing in plan and in section, the groundwater line when a level was
 * entered, and the contact pressure diagram under the base drawn from the two pressures the statics returned.
 *
 * Everything drawn is a number the user entered or the engine returned. This page designs no reinforcement, so no bar
 * is drawn and the sheet says so; the column above the footing is drawn as a stub, because its height is not an input
 * here; and a groundwater level that was not entered draws no line and is named in the notes rather than defaulted to
 * a depth nobody gave.
 *
 * The sheet's furniture is the shared paper function's: this builder draws the detail and hands its notes over, and
 * DxfExporter.sheet fits the drawing to the paper, draws the border and the title block, prints the scale it chose and
 * flushes the dimension queue at that scale. Until this change the builder drew a frame of its own with a title and a
 * subtitle and no scale, which is a drawing floating in model space - nothing on it said what paper it was, and
 * tools/ci/check-sheet-paper.py could not measure it.
 *
 * English only in the DXF (ADR-009).
 */
object SoilStructureDxfDrawing {

    /** The column the page draws when it has no column input of its own, the same default the screen's drawing uses. */
    private const val DEFAULT_COLUMN_MM = 500.0

    /** Height of the drawn column stub above the footing, mm. The column's real height is not an input on this page. */
    private const val COLUMN_STUB_MM = 400.0

    /** The tallest the pressure diagram is drawn, mm, whatever the pressure is: the shape is the point, the numbers are labelled. */
    private const val PRESSURE_HEIGHT_MM = 300.0

    fun build(
        foundationLengthMm: Double,
        foundationWidthMm: Double,
        foundationThicknessMm: Double,
        embedmentDepthMm: Double,
        waterTableDepthM: Double?,
        result: SoilStructureInteraction.Result,
        /** Null means the page did not give one, and the drawing's own convention applies. */
        columnWidthMm: Double? = null,
        columnDepthMm: Double? = null
    ): DxfDrawable = DxfDrawable { ex ->
        draw(
            ex = ex,
            lengthMm = foundationLengthMm,
            widthMm = foundationWidthMm,
            thicknessMm = foundationThicknessMm,
            embedmentDepthMm = embedmentDepthMm,
            waterTableDepthM = waterTableDepthM,
            result = result,
            columnWidthMm = columnWidthMm ?: DEFAULT_COLUMN_MM,
            columnDepthMm = columnDepthMm ?: DEFAULT_COLUMN_MM
        )
    }

    private fun f0(v: Double) = "%.0f".format(v)
    private fun f1(v: Double) = "%.1f".format(v)

    private fun draw(
        ex: DxfExporter,
        lengthMm: Double,
        widthMm: Double,
        thicknessMm: Double,
        embedmentDepthMm: Double,
        waterTableDepthM: Double?,
        result: SoilStructureInteraction.Result,
        columnWidthMm: Double,
        columnDepthMm: Double
    ) {
        val l = lengthMm.coerceAtLeast(1.0)
        val w = widthMm.coerceAtLeast(1.0)
        val t = thicknessMm.coerceAtLeast(1.0)

        // ── Elevation, drawn first at the foot of the sheet, ground line at yGround ──
        val ySoffit = PRESSURE_HEIGHT_MM + 600.0
        val yGround = ySoffit + t
        val stubTop = yGround + COLUMN_STUB_MM

        // The footing in section.
        ex.addLine2D(0.0, yGround, l, yGround, "STRUCTURE")
        ex.addLine2D(l, yGround, l, ySoffit, "STRUCTURE")
        ex.addLine2D(l, ySoffit, 0.0, ySoffit, "STRUCTURE")
        ex.addLine2D(0.0, ySoffit, 0.0, yGround, "STRUCTURE")

        // The column above the footing, as the stub it is.
        val cw = columnWidthMm.coerceAtLeast(1.0)
        val colX1 = l / 2.0 - cw / 2.0
        val colX2 = l / 2.0 + cw / 2.0
        ex.addLine2D(colX1, yGround, colX1, stubTop, "STRUCTURE")
        ex.addLine2D(colX1, stubTop, colX2, stubTop, "STRUCTURE")
        ex.addLine2D(colX2, stubTop, colX2, yGround, "STRUCTURE")
        ex.addText(colX1, stubTop + 80.0, "COLUMN (stub, not a height)", 90.0, "TEXT")

        // The ground line either side of the footing, with soil ticks below it.
        ex.addLine2D(-0.25 * l, yGround, 0.0, yGround, "GROUND")
        ex.addLine2D(l, yGround, 1.25 * l, yGround, "GROUND")
        val ticks = 12
        for (i in 0..ticks) {
            val x = -0.25 * l + (1.5 * l) * i / ticks
            val insideFooting = x > 0.0 && x < l
            if (insideFooting) continue
            ex.addLine2D(x, yGround, x - 60.0, yGround - 90.0, "GROUND")
        }
        // Soil below the soffit, the same ticks, so the footing reads as buried rather than sitting on a line.
        for (i in 0..ticks) {
            val x = 0.0 + l * i / ticks
            ex.addLine2D(x, ySoffit, x - 60.0, ySoffit - 90.0, "GROUND")
        }

        // The ground's own body, down to the deeper of the embedment and the water table. The section claims an
        // embedment and drew no ground for it - only the ticks above and a dimension - so a water table below the base
        // was drawn under the whole section with nothing around it, and the paper fit then shrank the drawing to make
        // room for a line in paper. The ground is drawn to the depth the drawing already refers to, so the level the
        // page was given lands inside ground at every depth it accepts. No strata, no layer, no number that was not
        // entered: the ground the ticks mark, given a body.
        val waterDepthMm = if (waterTableDepthM != null && waterTableDepthM > 0.0) waterTableDepthM * 1000.0 else 0.0
        val yGroundBottom = yGround - maxOf(embedmentDepthMm, waterDepthMm)
        if (yGroundBottom < yGround) {
            ex.addLine2D(-0.25 * l, yGround, -0.25 * l, yGroundBottom, "GROUND")
            ex.addLine2D(1.25 * l, yGround, 1.25 * l, yGroundBottom, "GROUND")
            ex.addLine2D(-0.25 * l, yGroundBottom, 1.25 * l, yGroundBottom, "GROUND")
        }

        // Groundwater, only when a level was entered: the depth is measured from the ground line.
        if (waterTableDepthM != null && waterTableDepthM > 0.0) {
            val yGwt = yGround - waterTableDepthM * 1000.0
            // The water table is drawn across the footing it acts on, not past both of its edges: the line used to run
            // a quarter of the length beyond each end, which on the sheet reads as groundwater under ground the drawing
            // says nothing about. Its level is unchanged; only its span is the footing's own.
            ex.addLine2D(0.0, yGwt, l, yGwt, "WATER")
            ex.addText(0.0, yGwt + 60.0, "GWT ${"%.2f".format(waterTableDepthM)} m below ground", 90.0, "TEXT")
        }

        // Contact pressure under the base: q_max at the left edge, q_min at the right, the shape the statics give.
        val qMax = result.bearing.maxPressureKpa
        val qMin = result.bearing.minPressureKpa
        val qAvg = result.bearing.averagePressureKpa
        val top = qMax.coerceAtLeast(qMin).coerceAtLeast(1e-9)
        val hMax = PRESSURE_HEIGHT_MM * (qMax / top).coerceIn(0.0, 1.0)
        val hMin = PRESSURE_HEIGHT_MM * (qMin / top).coerceIn(0.0, 1.0)
        val yBase = ySoffit - 200.0
        val pTop = yBase
        val pLeft = yBase - hMax
        val pRight = yBase - hMin
        ex.addLine2D(0.0, pTop, l, pTop, "PRESSURE")
        ex.addLine2D(0.0, pTop, 0.0, pLeft, "PRESSURE")
        ex.addLine2D(0.0, pLeft, l, pRight, "PRESSURE")
        ex.addLine2D(l, pRight, l, pTop, "PRESSURE")
        val hAvg = PRESSURE_HEIGHT_MM * (qAvg / top).coerceIn(0.0, 1.0)
        ex.addLine2D(0.0, yBase - hAvg, l, yBase - hAvg, "PRESSURE")
        ex.addText(0.0, pLeft - 90.0, "q_max ${f1(qMax)} kPa", 90.0, "TEXT")
        ex.addText(l - 900.0, pRight - 90.0, "q_min ${f1(qMin)} kPa", 90.0, "TEXT")
        ex.addText(l / 2.0 - 350.0, yBase - hAvg + 40.0, "q_avg ${f1(qAvg)} kPa", 90.0, "TEXT")

        // The dimensions the section is read from.
        ex.addDimensionH(0.0, l, yGround, "L = ${f0(l)}", offset = 220.0)
        ex.addDimensionV(ySoffit, yGround, l, "t = ${f0(t)}", offset = 220.0)
        ex.addDimensionV(yGround, yGround - embedmentDepthMm, -0.0, "embedment = ${f0(embedmentDepthMm)}", offset = -260.0)
        ex.addViewTitle(0.0, stubTop + 320.0, "SECTION", 130.0)

        // ── Plan, above the section ──
        val yPlan0 = stubTop + 900.0
        val yPlan1 = yPlan0 + w
        ex.addLine2D(0.0, yPlan0, l, yPlan0, "STRUCTURE")
        ex.addLine2D(l, yPlan0, l, yPlan1, "STRUCTURE")
        ex.addLine2D(l, yPlan1, 0.0, yPlan1, "STRUCTURE")
        ex.addLine2D(0.0, yPlan1, 0.0, yPlan0, "STRUCTURE")
        val cd = columnDepthMm.coerceAtLeast(1.0)
        val cx1 = l / 2.0 - cw / 2.0
        val cx2 = l / 2.0 + cw / 2.0
        val cy1 = yPlan0 + w / 2.0 - cd / 2.0
        val cy2 = yPlan0 + w / 2.0 + cd / 2.0
        ex.addLine2D(cx1, cy1, cx2, cy1, "STRUCTURE")
        ex.addLine2D(cx2, cy1, cx2, cy2, "STRUCTURE")
        ex.addLine2D(cx2, cy2, cx1, cy2, "STRUCTURE")
        ex.addLine2D(cx1, cy2, cx1, cy1, "STRUCTURE")
        ex.addText(cx1, cy2 + 80.0, "COLUMN ${f0(cw)} x ${f0(cd)}", 90.0, "TEXT")
        ex.addDimensionH(0.0, l, yPlan0, "L = ${f0(l)}", offset = -220.0)
        ex.addDimensionV(yPlan0, yPlan1, 0.0, "W = ${f0(w)}", offset = -260.0)
        ex.addViewTitle(0.0, yPlan1 + 260.0, "PLAN", 130.0)

        // ── Results block, to the right of both views ──
        val rx = l + 700.0
        var ry = yPlan1
        ex.addViewTitle(rx, ry, "RESULTS", 130.0)
        ry -= 260.0
        for (line in listOf(
            "q_max      ${f1(qMax)} kPa",
            "q_min      ${f1(qMin)} kPa",
            "q_avg      ${f1(qAvg)} kPa",
            "q_allow    ${f1(result.bearing.allowablePressureKpa)} kPa",
            "settlement  not computed",
            "FS overturning ${fs(result.stability.factorOfSafetyOverturning)}",
            "FS sliding     ${fs(result.stability.factorOfSafetySliding)}",
            "FS bearing     ${fs(result.stability.factorOfSafetyBearing)}"
        )) {
            ex.addText(rx, ry, line, 100.0, "TEXT")
            ry -= 160.0
        }
        ry -= 80.0
        // The English verdict: this sheet is English throughout, and it used to print the engine's Arabic sentence
        // under an English "STATUS:" label. Blank means the engine has no English form, and the sheet says so rather
        // than falling back to the Arabic one.
        val verdict = result.verdictEn.ifBlank { "no verdict returned" }
        ex.addText(rx, ry, "STATUS: $verdict", 110.0, "TEXT")

        // ── Notes: every row this sheet does not hold says so in words ──
        val notes = mutableListOf(
            // The verdict is not repeated here. It is printed once, above, as the last row of the results block - the
            // block a reader looks at for the answer - and this list used to open with the same sentence, so the sheet
            // carried "STATUS: ..." twice.
            "REVIEW SHEET, NOT FOR CONSTRUCTION. This page designs no reinforcement: no bar is drawn, scheduled or priced on this sheet.",
            "No cover is drawn: this page has no cover input, and a cover line would be a number nobody entered.",
            "No settlement figure is printed: this page has no soil modulus input and no printed settlement formula behind it, so the row says not computed rather than carrying a zero or a number nobody computed.",
            "The column above the footing is drawn as a ${f0(COLUMN_STUB_MM)} mm stub at the page's ${f0(cw)} x ${f0(cd)} mm default; this page has no column size input, so its real size is not claimed here.",
            "The pressure diagram is drawn with q_max at the left edge and q_min at the right. The statics return the two values, not which edge each belongs to, so the sheet does not state the side.",
            if (waterTableDepthM == null || waterTableDepthM <= 0.0)
                "No groundwater level was entered, so no water table is drawn."
            else
                "Groundwater at ${"%.2f".format(waterTableDepthM)} m below the ground line.",
            "Dimensions in mm. The plan and the section share the horizontal scale; the pressure diagram's height is scaled to its own maximum, so it is a shape, not a length.",
            "Code notes: the page applies statics against the entered allowable pressure; the selected design code is not applied to the bearing check."
        )
        notes += result.warnings.map { "Warning: $it" }

        // The paper, the border, the title block, the printed scale and the notes band are the shared function's. It
        // fits the drawing to the paper and flushes the dimension queue at the scale it chose, so the dimension strings
        // print at the sheet's own text height rather than at one this builder guessed.
        ex.sheet(
            title = "SOIL-STRUCTURE INTERACTION",
            widthMm = l + 700.0 + 2600.0,
            heightMm = yPlan1 + 400.0,
            line1 = "PLAN AND SECTION, CONTACT PRESSURE",
            line2 = "q_max ${f1(qMax)} / q_min ${f1(qMin)} kPa against ${f1(result.bearing.allowablePressureKpa)} kPa allowable",
            summaryLines = notes,
            // The drawing is the point of the sheet: the band may take a third of the paper, and what does not fit is
            // named in one line rather than cut mid-sentence.
            bandShareOfPaper = 0.35,
            overflowLine = { n ->
                "$n more " + (if (n == 1) "note is" else "notes are") +
                    " printed in the design report; this drawing does not restate them."
            }
        )
    }

    private fun fs(v: Double): String = if (v.isInfinite() || v > 1e6) "-" else "%.2f".format(v)
}
