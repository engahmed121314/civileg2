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

        // Groundwater, only when a level was entered: the depth is measured from the ground line.
        if (waterTableDepthM != null && waterTableDepthM > 0.0) {
            val yGwt = yGround - waterTableDepthM * 1000.0
            ex.addLine2D(-0.25 * l, yGwt, 1.25 * l, yGwt, "WATER")
            // Clear of its own line, not on it: at +60 the label's descenders sat in the water line and the glyphs read
            // as struck through, which on a sheet reads as withdrawn. Raising it by its own height costs one number and
            // adds no entity; breaking the line behind it would put two segments on the sheet where there was one.
            ex.addText(-0.25 * l, yGwt + 170.0, "GWT ${"%.2f".format(waterTableDepthM)} m below ground", 90.0, "TEXT")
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
            // The report's own label, and in the pressure rows rather than the safety-factor rows: this number is
            // q_allow / q_max, a ratio of allowable to applied pressure, and printed as "FS bearing" at the foot of a
            // run of real factors of safety it reads as a third safety factor that happens to be low - a reader would
            // think the footing marginal when the check it passed is pMax <= qAllow.
            "q_allow / q_max ${fs(result.stability.factorOfSafetyBearing)}",
            "settlement ${f1(result.settlement.totalSettlementMm)} mm",
            "FS overturning ${fs(result.stability.factorOfSafetyOverturning)}",
            "FS sliding     ${fs(result.stability.factorOfSafetySliding)}"
        )) {
            ex.addText(rx, ry, line, 100.0, "TEXT")
            ry -= 160.0
        }
        ry -= 80.0
        val verdict = result.verdict.ifBlank { "no verdict returned" }
        ex.addText(rx, ry, "STATUS: $verdict", 110.0, "TEXT")

        // ── Notes: every row this sheet does not hold says so in words ──
        val notes = mutableListOf(
            "REVIEW SHEET, NOT FOR CONSTRUCTION. This page designs no reinforcement: no bar is drawn, scheduled or priced on this sheet.",
            "No cover is drawn: this page has no cover input, and a cover line would be a number nobody entered.",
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

        ex.flushDimensionText(130.0 * 0.85)
        val textHeight = 100.0
        // 0.72, not SheetText.ADVANCE_PER_HEIGHT's 0.62: that constant decides how many characters fit on a wrapped
        // line in the model and nothing draws with it. The sheet paints at height * TEXT_SCALE in a monospace face,
        // which advances 0.72 of the height - SheetTextRecorder's own docstring states it - so a line wrapped to 0.62
        // is about a sixth too long and runs off the paper. Measured on this sheet: four notes crossed the border at
        // 0.62 and none do at 0.72, with the notes set at the same size and the sheet grown to hold them.
        val maxChars = (((l + 700.0 + 2600.0) * 0.95) / (textHeight * 0.7 * SHEET_ADVANCE_PER_HEIGHT)).toInt().coerceAtLeast(40)
        val wrapped = notes.flatMap { wrap(it, maxChars) }
        val extra = wrapped.size * textHeight * 1.3 + textHeight * 2.0
        ex.addSheetFrame(
            contentWidth = l + 700.0 + 2600.0,
            contentHeight = yPlan1 + 400.0,
            title = "SOIL-STRUCTURE INTERACTION",
            subtitle = "PLAN AND SECTION, CONTACT PRESSURE",
            extraBottom = extra
        )
        var ny = -textHeight * 2.0
        for (line in wrapped) {
            ex.addText(0.0, ny, line, textHeight * 0.7, "TEXT")
            ny -= textHeight * 1.3
        }
    }

    /** The advance the sheet's paint uses per character, as a fraction of the text height: 1.2 * 0.6 = 0.72. */
    private const val SHEET_ADVANCE_PER_HEIGHT = 0.72

    private fun fs(v: Double): String = if (v.isInfinite() || v > 1e6) "-" else "%.2f".format(v)

    private fun wrap(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val out = mutableListOf<String>()
        var cur = ""
        for (word in text.split(' ')) {
            if (cur.isNotEmpty() && cur.length + 1 + word.length > maxChars) {
                out.add(cur)
                cur = word
            } else {
                cur = if (cur.isEmpty()) word else "$cur $word"
            }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }
}
