package com.civileg.app.utils

import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff

/**
 * ElementDxfDrawings — data-driven [DxfDrawable] factories for structural elements.
 *
 * ADR-004: DXF canonical line (DxfWriter AC1027). ADR-009: English ONLY in DXF exports.
 *
 * Every factory draws a schematic in millimetres with the origin at the element's
 * bottom-left corner and writes reinforcement onto the conventional layers
 * (REBAR / STIRRUPS / BEAMS / COLUMNS / SLABS / FOOTINGS / WALLS / TEXT).
 *
 * These factories make [ExportManager.exportReportAndDxf] real: pass the produced
 * [DxfDrawable] alongside the report inputs to emit PDF + DXF in one call.
 */
/**
 * Column data a footing sheet may draw (dowels, ties, height). Every field is entered by the user or taken from a column design;
 * a value of 0 means "not defined" and the sheet prints NOT DEFINED instead of drawing it. Nothing here has a default value
 * the drawing could take for a real one.
 */
data class ColumnStarterData(
    val barDiaMm: Double = 0.0,
    val barCount: Int = 0,
    val tieDiaMm: Double = 0.0,
    val tieSpacingMm: Double = 0.0,
    val columnHeightMm: Double = 0.0
) {
    val dowelsDefined: Boolean get() = barDiaMm > 0.0 && barCount >= 4
    val tiesDefined: Boolean get() = tieDiaMm > 0.0 && tieSpacingMm > 0.0
    val heightDefined: Boolean get() = columnHeightMm > 0.0
}

/** Which part of the beam sheet a screen view draws. ALL is the full export sheet and is the default for every export. */
enum class BeamSheetPart { ALL, ELEVATION, SECTION, REBAR }

/** The beam cross-section being drawn: A the single designed section, SUPPORT / MID the two stirrup zones of the same concrete section. */
enum class BeamSectionCut { A, SUPPORT, MID }

object ElementDxfDrawings {

    /** Which part of a wall or tank sheet the screen strip shows. ALL is the full sheet that the PDF and the DXF use. */
    enum class SheetView { ALL, SECTION, REINFORCEMENT, PRESSURE }

    // ───────────────────────────────────────────────────────────────────────────
    // CONCRETE ELEMENTS
    // ───────────────────────────────────────────────────────────────────────────

    /** Beam cross-section: outline, closed stirrup and longitudinal bars. */
    fun beamSection(
        title: String,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        stirrupDiaMm: Double,
        stirrupSpacingMm: Double
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(widthMm, depthMm)
        ex.rect(0.0, 0.0, widthMm, depthMm, "BEAMS")
        ex.stirrupRect(coverMm, coverMm, widthMm - 2 * coverMm, depthMm - 2 * coverMm)
        ex.perimeterPoints(coverMm, coverMm, widthMm - 2 * coverMm, depthMm - 2 * coverMm, mainBarCount)
            .forEach { (x, y) -> ex.rebar(x, y, mainBarDiaMm) }
        dimensionOutline(ex, widthMm, depthMm)
        ex.notes(
            title,
            widthMm,
            depthMm,
            "STIRRUPS Ø${fmt(stirrupDiaMm)} @ ${fmt(stirrupSpacingMm)} mm",
            "MAIN ${mainBarCount}Ø${fmt(mainBarDiaMm)}"
        )
    }

    /**
     * Beam sheet driven by the calc result: elevation with bottom bars (mark 1), top bars (mark 2) and stirrups (mark 3)
     * in the support and mid-span zones, section A-A with the bars placed in layers and the closed stirrup, mark callouts,
     * bar shapes panel and schedule (the design reference beam detailing, same method as the stair sheet).
     * Support zone length L/4 and the stirrup tail 10 dia are DERIVED (code page pending); bars are drawn straight, hooks and laps not issued.
     */
    fun beamSheet(
        title: String,
        widthMm: Double,
        depthMm: Double,
        spanMm: Double,
        coverMm: Double,
        bottomDiaMm: Double,
        bottomCount: Int,
        topDiaMm: Double,
        topCount: Int,
        stirrupDiaMm: Double,
        supportSpacingMm: Double,
        midSpacingMm: Double,
        reviewNotes: List<String> = emptyList(),
        supportZoneMm: Double = 0.0,
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        part: BeamSheetPart = BeamSheetPart.ALL,
        sectionCut: BeamSectionCut = BeamSectionCut.A,
        /** The selected support case: draws the support symbols under the elevation (the on-screen Compose drawing shows the same set). */
        supportType: com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType = com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType.HINGED_HINGED,
        /** Stirrup legs from the design (2 = one closed stirrup; more adds straight internal legs in the section). */
        stirrupLegs: Int = 2,
        /**
         * The code this member was designed under, from the design record ("ECP", "SBC" or "ACI"), never inferred from a
         * strength input and never defaulted: a caller that has no code passes "" and the sheet says so. Only ECP
         * engages the cube-fcu lap path here; anything else keeps the unchanged no-lap output.
         */
        code: String,
        /** Bent-up bars placed by code rules (mark 5); null or a non-designed result draws none. */
        bentUp: com.civileg.app.domain.calculations.beam.BeamBentUpBars.Result? = null
    ): DxfDrawable = DxfDrawable { ex ->
        require(widthMm > 0 && depthMm > 0 && spanMm > 0 && bottomCount > 0 && bottomDiaMm > 0)
        val bent = bentUp?.takeIf { it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED && it.bentBars.isNotEmpty() }
        val bentN = bent?.bentBars?.size ?: 0
        val showElev = part == BeamSheetPart.ALL || part == BeamSheetPart.ELEVATION
        val showSec = part == BeamSheetPart.ALL || part == BeamSheetPart.SECTION
        val r = (depthMm / 9.0).coerceIn(50.0, 110.0)
        val sSup = supportSpacingMm.coerceAtLeast(50.0)
        val sMid = (if (midSpacingMm > 0.0) midSpacingMm else supportSpacingMm).coerceAtLeast(50.0)
        val zone = if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0
        val f = 3.0 // section drawn at 3:1 so the bars are readable next to the full-span elevation; labels keep true mm
        val secBottom = 800.0
        val allElevY = secBottom + depthMm * f + 1100.0
        val elevY = if (part == BeamSheetPart.ELEVATION) 1250.0 else allElevY
        ex.sheetFrame(spanMm, elevY + depthMm + 300.0)
        // Elevation
        if (showElev) {
        ex.addText(0.0, elevY + depthMm + 150.0, "ELEVATION", r * 0.9, "TEXT")
        ex.rect(0.0, elevY, spanMm, depthMm, "BEAMS")
        val inset = coverMm + stirrupDiaMm
        val yb = elevY + inset + bottomDiaMm / 2.0
        ex.addLine2D(coverMm, yb, spanMm - coverMm, yb, "0_REBAR_BOTTOM")
        if (topCount > 0 && topDiaMm > 0.0) {
            val yt = elevY + depthMm - inset - topDiaMm / 2.0
            ex.addLine2D(coverMm, yt, spanMm - coverMm, yt, "0_REBAR_TOP")
        }
        if (bent != null && bent.ends != com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE) {
            // Mark 4: each bent bar leaves the bottom layer, rises at the code angle to the top bar level and runs on over
            // the support. Which ends carry it is the result's: both ends, or the fixed end alone, which the support
            // symbols below draw at the left. Distances are from the support axis (code rules, not a fabrication cut
            // length: no hook or bend allowance).
            val ytBent = elevY + depthMm - inset - (if (topCount > 0 && topDiaMm > 0.0) topDiaMm else bent.barDiaMm) / 2.0
            for (bb in bent.bentBars) {
                val pts = if (bent.ends == com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH)
                    listOf(coverMm to ytBent, bb.endMm to ytBent, bb.startMm to yb, (spanMm - bb.startMm) to yb, (spanMm - bb.endMm) to ytBent, (spanMm - coverMm) to ytBent)
                else
                    listOf(coverMm to ytBent, bb.endMm to ytBent, bb.startMm to yb, (spanMm - coverMm) to yb)
                ex.addPolyline(pts, "0_REBAR_BOTTOM", closed = false)
            }
        }
        var x = coverMm
        var nSt = 0
        while (x <= spanMm - coverMm) {
            ex.addLine2D(x, elevY + coverMm, x, elevY + depthMm - coverMm, "0_REBAR_STIRRUP")
            nSt++
            x += if (x < zone || x > spanMm - zone) sSup else sMid
        }
        ex.addLine2D(zone, elevY - 120.0, zone, elevY - 40.0, "TEXT")
        ex.addLine2D(spanMm - zone, elevY - 120.0, spanMm - zone, elevY - 40.0, "TEXT")
        ex.addText(zone * 0.25, elevY - 200.0, "@ ${fmt(sSup)}", maxOf(r * 0.7, spanMm / 110.0), "TEXT")
        ex.addText(spanMm * 0.45, elevY - 200.0, "@ ${fmt(sMid)}", maxOf(r * 0.7, spanMm / 110.0), "TEXT")
        ex.addDimensionH(0.0, spanMm, elevY - 420.0, fmt(spanMm), offset = 100.0)
        // Supports of the selected case, under the elevation ends (the Compose drawing on the page draws
        // the same set): pin + roller for the hinged cases, a fixed wall at each fixed end, the wall on
        // the left end only for a cantilever (the rule the old DXF exporter followed, 6bdfdcc8).
        val sup = maxOf(r, spanMm / 60.0)
        when (supportType) {
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType.CANTILEVER ->
                beamFixedWall(ex, 0.0, elevY, depthMm, sup, left = true)
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType.FIXED_FIXED -> {
                beamFixedWall(ex, 0.0, elevY, depthMm, sup, left = true)
                beamFixedWall(ex, spanMm, elevY, depthMm, sup, left = false)
            }
            com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType.FIXED_HINGED -> {
                beamFixedWall(ex, 0.0, elevY, depthMm, sup, left = true)
                beamRollerSupport(ex, spanMm, elevY, sup)
            }
            else -> { // HINGED_HINGED, ROLLER_HINGED
                beamPinSupport(ex, 0.0, elevY, sup)
                beamRollerSupport(ex, spanMm, elevY, sup)
            }
        }
        callout(ex, "1", spanMm * 0.30, yb - r * 2.6 + 0.0, spanMm * 0.30, yb, r)
        if (topCount > 0 && topDiaMm > 0.0) {
            val yt = elevY + depthMm - inset - topDiaMm / 2.0
            callout(ex, "2", spanMm * 0.60, elevY + depthMm + r * 2.2, spanMm * 0.60, yt, r)
        }
        val sx = if (spanMm * 0.45 < zone) zone + sMid else spanMm * 0.5
        callout(ex, "3", sx + r * 1.5, elevY + depthMm + r * 2.2, sx, elevY + depthMm - coverMm - 10.0, r)
        if (bent != null) {
            val b1 = bent.bentBars.first()
            callout(ex, "4", b1.midDepthMm + r * 1.5, elevY + depthMm + r * 2.2, b1.midDepthMm, elevY + depthMm / 2.0, r)
            if (part != BeamSheetPart.ELEVATION) {
                ex.addText(0.0, elevY - 480.0, "MARK 5 - BENT-UP ${bentN}\u00D8${fmt(bent.barDiaMm)} AT ${fmt(bent.angleDeg)} DEG, MID-DEPTH CROSSING ${bent.bentBars.joinToString(", ") { fmt(it.midDepthMm) }} mm FROM THE SUPPORT AXIS (CODE RULES)", r * 0.6, "TEXT")
            }
        }
        if (part == BeamSheetPart.ELEVATION) {
            // Marks 1 to 3 need their meaning on the sheet when the schedule panel is not part of this view.
            val lh = r * 0.7
            var ly = elevY - 700.0
            ex.addText(0.0, ly, "1 BOTTOM ${(bottomCount - bentN).coerceAtLeast(0)}\u00D8${fmt(bottomDiaMm)} FULL LENGTH" + (if (bentN > 0) " (+${bentN} BENT UP, MARK 5)" else ""), lh, "TEXT"); ly -= lh * 1.8
            if (topCount > 0 && topDiaMm > 0.0) { ex.addText(0.0, ly, "2 TOP ${topCount}\u00D8${fmt(topDiaMm)} FULL LENGTH", lh, "TEXT"); ly -= lh * 1.8 }
            val stirTxt = if (kotlin.math.abs(sSup - sMid) < 1e-6) "@ ${fmt(sMid)}" else "@ ${fmt(sSup)} SUPPORT ZONE, @ ${fmt(sMid)} MID-SPAN"
            ex.addText(0.0, ly, "3 STIRRUP \u00D8${fmt(stirrupDiaMm)} $stirTxt" + (if (stirrupLegs > 2) " ($stirrupLegs LEGS)" else ""), lh, "TEXT")
            if (bent != null) { ly -= lh * 1.8; ex.addText(0.0, ly, "MARK 5 - BENT-UP ${bentN}\u00D8${fmt(bent.barDiaMm)} AT ${fmt(bent.angleDeg)} DEG, MID-DEPTH CROSSING ${bent.bentBars.joinToString(", ") { fmt(it.midDepthMm) }} mm FROM THE SUPPORT AXIS (CODE RULES, STIRRUPS NOT REDUCED)", lh, "TEXT") }
            if (stirrupLegs > 2) { ly -= lh * 1.8; ex.addText(0.0, ly, "5 INTERNAL LEGS \u00D8${fmt(stirrupDiaMm)} (${stirrupLegs - 2} PER STIRRUP, SAME SPACING)", lh, "TEXT") }
        }
        }
        // Section A-A (3:1): layers for bars that do not fit one row
        val sxL = 300.0
        val sw = widthMm * f
        val sd = depthMm * f
        val sc = coverMm * f
        val sdia = stirrupDiaMm * f
        if (showSec) {
        val secTitle = if (part == BeamSheetPart.ALL) "SECTION A-A (3:1)" else when (sectionCut) {
            BeamSectionCut.A -> "SECTION A-A (3:1)"
            BeamSectionCut.SUPPORT -> "SECTION 1-1 SUPPORT ZONE (3:1)"
            BeamSectionCut.MID -> "SECTION 2-2 MID-SPAN (3:1)"
        }
        ex.addText(sxL, secBottom + sd + 150.0, secTitle, r * 0.9, "TEXT")
        ex.rect(sxL, secBottom, sw, sd, "BEAMS")
        val cw = sw - 2.0 * sc
        val ch = sd - 2.0 * sc
        val tail = Detailing.stirrupExt(stirrupDiaMm) * f
        val st = closedStirrupPath(cw, ch, tail).map { (px, py) -> px + sxL + sc to py + secBottom + sc }
        ex.addPolyline(st, "0_REBAR_STIRRUP", closed = false)
        // Multi-leg stirrup (ECP b >= 400 mm): (legs - 2) straight internal legs, equally spaced between the outer legs, full clear height.
        for (k in 1..(stirrupLegs - 2).coerceAtLeast(0)) {
            val lx = sxL + sc + cw * k / (stirrupLegs - 1)
            ex.addLine2D(lx, secBottom + sc, lx, secBottom + sc + ch, "0_REBAR_STIRRUP")
        }
        val sIns = sc + sdia
        fun layers(count: Int, diaT: Double, fromBottom: Boolean) {
            val dia = diaT * f
            val innerL = sxL + sIns + dia / 2.0
            val innerR = sxL + sw - sIns - dia / 2.0
            // Rows by width (the design reference and): n = (b - 25)/(dia + 25) bars fit in a row,
            // the bottom row is filled first, upper bars sit above lower bars, at most 3 rows.
            val lay = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, widthMm, diaT.toInt(), count, coverMm, stirrupDiaMm)
            val rows = if (lay.rows.isEmpty()) listOf(count) else lay.rows
            val rowStep = (diaT + com.civileg.app.domain.calculations.beam.BeamBarLayout.rowGap(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP)) * f
            // Each row is spread evenly between the stirrup legs (clear spacing is at least the code minimum because n bars fit).
            rows.forEachIndexed { row, n ->
                val yy = if (fromBottom) secBottom + sIns + dia / 2.0 + row * rowStep
                         else secBottom + sd - sIns - dia / 2.0 - row * rowStep
                for (k in 0 until n) {
                    val xx = if (n == 1) (innerL + innerR) / 2.0 else innerL + k * (innerR - innerL) / (n - 1)
                    ex.rebar(xx, yy, dia)
                }
            }
        }
        // Support-zone cut with bent bars: they have left the bottom layer and sit with the top bars.
        val atSupportBent = bent != null && sectionCut == BeamSectionCut.SUPPORT
        val shownBottom = if (atSupportBent) bottomCount - bentN else bottomCount
        if (shownBottom > 0) layers(shownBottom, bottomDiaMm, true)
        if (atSupportBent) {
            val topShown = (if (topCount > 0 && topDiaMm > 0.0) topCount else 0) + bentN
            layers(topShown, if (topCount > 0 && topDiaMm > 0.0) topDiaMm else bent!!.barDiaMm, false)
        } else if (topCount > 0 && topDiaMm > 0.0) layers(topCount, topDiaMm, false)
        ex.addDimensionH(sxL, sxL + sw, secBottom - 320.0, fmt(widthMm), offset = 100.0)
        ex.addDimensionV(secBottom, secBottom + sd, sxL + sw + 150.0, fmt(depthMm), offset = 100.0)
        val rc = r * 0.8
        callout(ex, "1", sxL - rc * 3.0, secBottom + sIns, sxL + sIns + bottomDiaMm * f / 2.0, secBottom + sIns + bottomDiaMm * f / 2.0, rc)
        if (topCount > 0 && topDiaMm > 0.0) callout(ex, "2", sxL - rc * 3.0, secBottom + sd - sIns, sxL + sIns + topDiaMm * f / 2.0, secBottom + sd - sIns - topDiaMm * f / 2.0, rc)
        callout(ex, "3", sxL - rc * 3.0, secBottom + sd * 0.5, sxL + sc, secBottom + sd * 0.5, rc)
        if (part == BeamSheetPart.SECTION) {
            val lh = r * 0.6
            val lx = sxL + sw + 450.0
            var ly = secBottom + sd - lh
            fun leg(t: String) { ex.addText(lx, ly, t, lh, "TEXT"); ly -= lh * 1.9 }
            val shownSpacing = if (sectionCut == BeamSectionCut.SUPPORT) sSup else sMid
            leg("1 BOTTOM ${shownBottom}\u00D8${fmt(bottomDiaMm)}")
            if (atSupportBent) leg("MARK 5 - BENT-UP ${bentN}\u00D8${fmt(bent!!.barDiaMm)} ON TOP HERE")
            if (topCount > 0 && topDiaMm > 0.0) leg("2 TOP ${topCount}\u00D8${fmt(topDiaMm)}")
            leg("3 STIRRUP \u00D8${fmt(stirrupDiaMm)} @ ${fmt(shownSpacing)}" + (if (stirrupLegs > 2) " ($stirrupLegs LEGS)" else ""))
            when (sectionCut) {
                BeamSectionCut.SUPPORT -> leg("ZONE: 0 TO ${fmt(zone)} AND ${fmt(spanMm - zone)} TO ${fmt(spanMm)} mm")
                BeamSectionCut.MID -> leg("ZONE: ${fmt(zone)} TO ${fmt(spanMm - zone)} mm")
                BeamSectionCut.A -> leg("ZONE: WHOLE SPAN, ONE STIRRUP SPACING")
            }
            if (sectionCut != BeamSectionCut.A) {
                if (bent != null) {
                    leg("MARK 5 BENT BARS LEAVE THE BOTTOM")
                    leg("ONLY BETWEEN THE SUPPORT AND MID-SPAN")
                } else {
                    leg("BARS 1 AND 2 ARE THE SAME AT BOTH")
                    leg("SECTIONS: ONE BAR SET, NO CURTAILMENT")
                }
            }
        }
        }
        // Shapes panel and schedule
        val barLen = spanMm - 2.0 * coverMm
        val shapes = ArrayList<BarShape>()
        // Cut lengths are the drawn bar length: no lap splice is added. This sheet does not know the design code and fcu is a cube strength,
        // so no development or lap length is computed here (see the termination notes).
        val ecpLaps = code == "ECP" && fyMpa > 0.0 && fcuMpa > 0.0
        // ECP only: bars longer than the 12 m stock are split with 1.3 x lb laps (ECP 203-2025 4-2-5-4-1). Top bars take eta = 1.3 when the beam is deeper than 300 mm.
        val topBarsEta = depthMm > 300.0
        val split1 = if (ecpLaps) Detailing.stockSplit(barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false) else null
        val split2 = if (ecpLaps && topCount > 0 && topDiaMm > 0.0) Detailing.stockSplit(barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topBarsEta) else null
        // One takeoff for the beam: the rows below, the schedule total, the results card and the BOQ all read
        // these lines, so a weight can no longer be computed one way here and another way in the BOQ.
        val takeoff = BeamSteelTakeoff.of(
            spanMm = spanMm, widthMm = widthMm, depthMm = depthMm, coverMm = coverMm,
            bottomDiaMm = bottomDiaMm, bottomCount = bottomCount,
            topDiaMm = topDiaMm, topCount = topCount,
            stirrupDiaMm = stirrupDiaMm, stirrupLegs = stirrupLegs,
            supportSpacingMm = supportSpacingMm, midSpacingMm = midSpacingMm, supportZoneMm = supportZoneMm,
            code = code, fyMpa = fyMpa, fcuMpa = fcuMpa
        )
        // The stirrup count is the takeoff's, not a second copy of the rule (BeamSteelTakeoff owns it).
        val stirrupSets = takeoff.line("3")?.count ?: 0
        // The bent-up bars leave the bottom layer, so mark 1 schedules only the bars that stay there and mark 5
        // carries the ones that left. Both rows are weighed from the takeoff's own kg, so the schedule total is
        // the sum of the rows and the bars are neither counted twice nor lost.
        val bottomLine = takeoff.line("1")
        val bentKg = if (bentN > 0 && bent != null && bottomLine != null && bottomLine.count > 0)
            bottomLine.kg * bentN / bottomLine.count else 0.0
        bottomLine?.let { l ->
            shapes += BarShape("1", listOf(0.0 to 0.0, barLen to 0.0), bottomDiaMm, 0.0, (l.count - bentN).coerceAtLeast(0),
                cutMm = l.cutMm, stock = l.stock, weightKg = l.kg - bentKg,
                basis = if (bentN > 0) listOf("$bentN OF THESE BARS LEFT THE BOTTOM LAYER: SCHEDULED AS MARK 5") else emptyList())
        }
        // Mark 4: the bent-up bars, drawn as the side profile the elevation draws and measured along it.
        // The number under the row is the drawn developed length from the support axis geometry, not a
        // fabrication cut length: no bend allowance and no hook extension is added, so the bar to be cut is
        // longer. App value, no code length.
        if (bentN > 0 && bent != null) {
            val bentTopDia = if (topCount > 0 && topDiaMm > 0.0) topDiaMm else bent.barDiaMm
            val bentInset = coverMm + stirrupDiaMm
            val dyBent = (bentInset + bottomDiaMm / 2.0) - (depthMm - bentInset - bentTopDia / 2.0)
            val bb = bent.bentBars.first()
            val rawPath = if (bent.ends == com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH)
                listOf(coverMm to 0.0, bb.endMm to 0.0, bb.startMm to dyBent, (spanMm - bb.startMm) to dyBent, (spanMm - bb.endMm) to 0.0, (spanMm - coverMm) to 0.0)
            else
                listOf(coverMm to 0.0, bb.endMm to 0.0, bb.startMm to dyBent, (spanMm - coverMm) to dyBent)
            val x0 = rawPath.first().first
            val y0 = rawPath.first().second
            val pathBent = rawPath.map { (it.first - x0) to (it.second - y0) }
            val developedMm = pathBent.zipWithNext { p1, p2 -> kotlin.math.hypot(p2.first - p1.first, p2.second - p1.second) }.sum()
            val kgPerMmBent = if (bottomLine != null && bottomLine.count > 0 && bottomLine.cutMm > 0)
                bottomLine.kg / (bottomLine.cutMm * bottomLine.count) else 0.0
            shapes += BarShape("4", pathBent, bent.barDiaMm, 0.0, bentN, cutMm = developedMm,
                weightKg = kgPerMmBent * developedMm * bentN,
                basis = listOf("DRAWN DEVELOPED LENGTH ${fmt(developedMm)} mm: NO BEND ALLOWANCE AND NO HOOK EXTENSION, SO THE CUT BAR IS LONGER (APP VALUE, NOT A CODE LENGTH)"))
        }
        takeoff.line("2")?.let { l ->
            shapes += BarShape("2", listOf(0.0 to 0.0, barLen to 0.0), topDiaMm, 0.0, l.count, cutMm = l.cutMm, stock = l.stock, weightKg = l.kg)
        }
        takeoff.line("3")?.let { l ->
            shapes += BarShape("3", closedStirrupPath(widthMm - 2.0 * coverMm, depthMm - 2.0 * coverMm, Detailing.stirrupExt(stirrupDiaMm)), stirrupDiaMm, l.spacingMm, l.count, closedStirrupNoLabel, l.cutMm,
                weightKg = l.kg)
        }
        // Internal legs of a multi-leg stirrup are their own mark 4: (legs - 2) straight legs of clear height h - 2 cover per stirrup,
        // the same length rule as the takeoff and CalculateElementBoq.calculateStirrupsWeight. No hook or bend is added.
        val internalLegCount = ((stirrupLegs - 2).coerceAtLeast(0)) * stirrupSets
        takeoff.line("4")?.let { l ->
            shapes += BarShape("5", listOf(0.0 to 0.0, l.cutMm to 0.0), stirrupDiaMm, l.spacingMm, l.count, cutMm = l.cutMm, weightKg = l.kg,
                basis = listOf("INTERNAL LEGS OF THE MULTI-LEG STIRRUP"))
        }
        val panelW = maxOf(1800.0, spanMm * 0.3)
        val panelLeft = if (part == BeamSheetPart.REBAR) 0.0 else spanMm + 500.0
        val sheetH = allElevY + depthMm + 300.0
        if (part == BeamSheetPart.ALL || part == BeamSheetPart.REBAR) barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes, "BAR SHAPES")
        val termNotes = ArrayList<String>()
        if (stirrupLegs > 4) termNotes += "Stirrups: four branches where the web width is 400 mm or more, or where the width exceeds the depth, with the spacing between branches not more than 250 mm (ECP 203 4-2-2-1-6(b)). $stirrupLegs branches here: the extra branches are the app holding the 250 mm bound, not a number the clause prints. Where the overall depth is not supplied, the width-against-depth trigger is evaluated on the effective depth, which is smaller, so it can ask for four branches where the clause would not; the result card says which depth was used. Where hoops are not required, stirrups with seismic hooks at both ends are spaced at not more than d/2 throughout the beam (SBC 304 18.6.4.6)."
        termNotes += "Bar termination: all ${bottomCount} bottom bars run the full length into the supports, more than the one third (simple support) or one fourth (other support) of the positive bars that must enter the support at least 150 mm, SBC 304-CR-2018 9.7.3.8.1-2: OK"
        termNotes += "Anchorage at the support face: required development length NOT COMPUTED on this sheet (the design code is not known here and the concrete input is cube strength fcu" + (if (fcuMpa > 0.0) " = ${fmt(fcuMpa)} MPa" else "") + "); the support must provide the code development length"
        if (ecpLaps) {
            val lap1 = Detailing.lapEcp(bottomDiaMm, fyMpa, fcuMpa, false)
            termNotes += "Bar schedule (ECP 203-2025 4-2-5-4-1): lap = 1.3 x lb, bottom dia ${fmt(bottomDiaMm)} = ${fmt(lap1)} mm" +
                (if (topCount > 0 && topDiaMm > 0.0) ", top dia ${fmt(topDiaMm)} = ${fmt(Detailing.lapEcp(topDiaMm, fyMpa, fcuMpa, topBarsEta))} mm" else "") +
                (if (split1 == null && split2 == null) "; every bar fits the ${fmt(Detailing.STOCK_MM)} mm stock length, no splice added" else "; bars over ${fmt(Detailing.STOCK_MM)} mm are split with this lap and the cut length includes it")
            if (bottomDiaMm > 32.0 || (topCount > 0 && topDiaMm > 32.0)) termNotes += "ECP: bars over 32 mm may not be lap spliced; use couplers or welding (not drawn)"
        } else {
            termNotes += "Bar schedule: lap length not included, cut lengths are the drawn bar length (lap splices NOT COMPUTED)"
        }
        if (topCount > 0) termNotes += "Top bars are drawn full length with no cut-off, so the extension past the cut-off of the greater of d and 12 db (9.7.3.3) does not arise; curtailment over the supports is not drawn, the calc gives one top area (conservative)"
        if (stirrupLegs > 2) termNotes += "Mark 3 is the outer closed stirrup of a $stirrupLegs-leg stirrup. Mark 4 is the ${stirrupLegs - 2} internal leg(s) of each stirrup, scheduled as straight bars of clear height h - 2 x cover, $internalLegCount in total (${stirrupLegs - 2} x $stirrupSets stirrups); no hooks or bends are included in mark 4, the detailer adds them"
        val frameW = when (part) {
            BeamSheetPart.ALL -> panelLeft + panelW
            BeamSheetPart.ELEVATION -> spanMm
            BeamSheetPart.SECTION -> 300.0 + widthMm * f + 450.0 + 1500.0
            BeamSheetPart.REBAR -> panelW
        }
        val frameH = when (part) {
            BeamSheetPart.ALL, BeamSheetPart.REBAR -> sheetH
            BeamSheetPart.ELEVATION -> elevY + depthMm + 300.0
            BeamSheetPart.SECTION -> secBottom + depthMm * f + 300.0
        }
        val partNotes = if (part == BeamSheetPart.ALL || part == BeamSheetPart.REBAR) reviewNotes + termNotes else reviewNotes
        ex.notes(title, frameW, frameH, "SPAN ${fmt(spanMm)} mm  b x h = ${fmt(widthMm)} x ${fmt(depthMm)}", "", partNotes)
    }

    /**
     * Rectangular column sheet driven by the calc result: elevation with the starter hook into the footing, the lap zone and ties
     * at the calc spacing, section with the bars at the corners and along the faces (never a loose bar off the faces) and a closed tie
     * with 135 degree hooks, mark callouts (1 longitudinal, 2 tie), bar shapes panel and schedule.
     * Values: SBC 304-CR-2018 Table 25.3.1 (90 degree hook, 12 db extension), Table 25.3.2 (tie hook), 25.5.5.1(a) (compression lap).
     * Tie zones, crossties and tie spacing limits are NOT drawn or assessed (no confirmed code page).
     */
    fun columnSheet(
        title: String,
        widthMm: Double,
        depthMm: Double,
        heightMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        fyMpa: Double,
        reviewNotes: List<String> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList(),
        /** 0 = the full sheet (export, PDF, All view). 1 = elevation only, 2 = cross-section only, 3 = bar shapes and schedule only: same drawing code, so every part equals the full sheet. Parts have no frame or title block. */
        part: Int = 0
    ): DxfDrawable = DxfDrawable { ex ->
        val drawElev = part == 0 || part == 1
        val drawSec = part == 0 || part == 2
        require(widthMm > 0 && depthMm > 0 && heightMm > 0 && barCount >= 4 && barDiaMm > 0 && tieDiaMm > 0)
        val r = (widthMm / 5.0).coerceIn(60.0, 120.0)
        val sT = tieSpacingMm.coerceAtLeast(50.0)
        val f = 3.0
        val lap = if (fyMpa > 0.0) maxOf(if (fyMpa <= 420.0) 0.071 * fyMpa * barDiaMm else (0.13 * fyMpa - 24.0) * barDiaMm, 300.0) else 0.0
        val hook = 12.0 * barDiaMm
        val elevX = 1400.0
        val secX = elevX + widthMm + 1800.0
        val sw = depthMm * f
        val secH = widthMm * f
        // Section: width = depth direction shown horizontally
        val H = heightMm + 900.0
        if (part == 0) ex.sheetFrame(secX + sw + 3000.0, H)
        // Tie count is needed by the schedule whichever part is drawn
        var nTies = 0
        run { var yy = coverMm; while (yy <= heightMm - coverMm) { nTies++; yy += sT } }
        if (drawElev) {
        // Elevation
        ex.addText(elevX, heightMm + 250.0, "ELEVATION", r * 0.9, "TEXT")
        ex.rect(elevX, 0.0, widthMm, heightMm, "COLUMNS")
        val ins = coverMm + tieDiaMm + barDiaMm / 2.0
        ex.addLine2D(elevX + ins, 0.0, elevX + ins, heightMm, "0_REBAR_BOTTOM")
        ex.addLine2D(elevX + widthMm - ins, 0.0, elevX + widthMm - ins, heightMm, "0_REBAR_BOTTOM")
        // starter hooks turned outward at the foot
        ex.addLine2D(elevX + ins, 0.0, elevX + ins - minOf(hook, 600.0), 0.0, "0_REBAR_BOTTOM")
        ex.addLine2D(elevX + widthMm - ins, 0.0, elevX + widthMm - ins + minOf(hook, 600.0), 0.0, "0_REBAR_BOTTOM")
        var y = coverMm
        while (y <= heightMm - coverMm) {
            ex.addLine2D(elevX + coverMm, y, elevX + widthMm - coverMm, y, "0_REBAR_STIRRUP")
            y += sT
        }
        if (lap > 0.0) {
            val lx = elevX - 180.0
            val ly = heightMm - lap / 2.0
            ex.addLine2D(lx, heightMm, lx, heightMm - lap, "TEXT")
            ex.addLine2D(lx, heightMm, lx + 60.0, heightMm, "TEXT")                 // bracket ends
            ex.addLine2D(lx, heightMm - lap, lx + 60.0, heightMm - lap, "TEXT")
            // Leader from the bracket middle to the lapped bar (left bar line at elevX + ins), dot on the bar.
            ex.addLine2D(lx, ly, elevX + ins, ly, "TEXT")
            ex.addCircle(elevX + ins, ly, 10.0, "TEXT")
            // Text ends just left of the bracket. Width estimate matches the sheet view's text measure (0.72 x height per character).
            val lapTxt = "LAP ${fmt(lap)}"
            val lapH = maxOf(r * 0.6, heightMm / 60.0)
            ex.addText(lx - 50.0 - lapTxt.length * lapH * 0.72, ly - lapH / 2.0, lapTxt, lapH, "TEXT")
        }
        ex.addDimensionV(0.0, heightMm, elevX + widthMm + 250.0, fmt(heightMm), offset = 100.0)
        ex.addText(elevX + widthMm + 500.0, heightMm * 0.5, "TIES @ ${fmt(sT)}", maxOf(r * 0.7, heightMm / 60.0), "TEXT", 90.0)
        callout(ex, "1", elevX - r * 2.5, heightMm * 0.35, elevX + ins, heightMm * 0.35, r)
        callout(ex, "2", elevX + widthMm + r * 2.2, heightMm * 0.78, elevX + widthMm - coverMm, run { var yy = coverMm; while (yy + sT <= heightMm * 0.78) yy += sT; yy }, r)
        }
        // Section (width b horizontal = depthMm side, h vertical = widthMm side)
        // Bar positions come from the shared layout rule (ColumnBarPlacement), the same one the column moment capacity is
        // computed from, so the section drawn and the capacity computed cannot disagree.
        // The section shows the depth across (x) and the width up (y), so the rule's width is depthMm and its depth is widthMm.
        val placement = ColumnBarPlacement.rectangular(
            widthMm = depthMm, depthMm = widthMm, coverMm = coverMm,
            tieDiaMm = tieDiaMm, barDiaMm = barDiaMm, count = barCount
        )
        if (drawSec) ex.addText(secX, secH + 250.0,
            "SECTION (3:1)" + if (placement.placed) "" else " - BARS NOT PLACED: ${placement.reason}", r * 0.9, "TEXT")
        if (drawSec) ex.rect(secX, 0.0, sw, secH, "COLUMNS")
        val sc = coverMm * f
        val sdia = tieDiaMm * f
        val tailT = Detailing.stirrupExt(tieDiaMm) * f
        val tie = closedStirrupPath(sw - 2.0 * sc, secH - 2.0 * sc, tailT).map { (px, py) -> px + secX + sc to py + sc }
        if (drawSec) ex.addPolyline(tie, "0_REBAR_STIRRUP", closed = false)
        val bd = barDiaMm * f
        val x0 = secX + sc + sdia + bd / 2.0
        val x1 = secX + sw - sc - sdia - bd / 2.0
        val y0 = sc + sdia + bd / 2.0
        val y1 = secH - sc - sdia - bd / 2.0
        val a = placement.perHorizontalFace
        val b = placement.perVerticalFace
        val pts = placement.points?.map { (px, py) -> secX + px * f to py * f } ?: emptyList()
        if (drawSec) pts.forEach { (px, py) -> ex.rebar(px, py, bd) }
        val gapAcross = ((x1 - x0) / f) / (a + 1) - barDiaMm
        val gapDown = ((y1 - y0) / f) / (b + 1) - barDiaMm
        val crossAcross = gapAcross > 150.0 && a > 0
        val crossDown = gapDown > 150.0 && b > 0
        var nCrossSets = 0
        val useDiamond = (crossAcross || crossDown) && a > 0 && b > 0
        if (useDiamond) {
            // the design reference printed: intermediate ties are extra closed stirrups overlapped with the outer one.
            // Here a closed diamond stirrup through the four mid-face bars, so every bar is held by a tie corner.
            val mx = (x0 + x1) / 2.0; val my = (y0 + y1) / 2.0
            if (drawSec) ex.addPolyline(listOf(x0 to my, mx to y1, x1 to my, mx to y0), "0_REBAR_STIRRUP", closed = true)
            nCrossSets = 1
            if (drawSec) callout(ex, "3", secX + sw * 0.28, secH + r * 2.4, (x0 + mx) / 2.0, (my + y1) / 2.0, r * 0.8)
        } else {
            val crossAcrossL = crossAcross
            if (crossAcrossL) { for (k in 1..a) { val xx = x0 + k * (x1 - x0) / (a + 1); if (drawSec) ex.addLine2D(xx, y0, xx, y1, "0_REBAR_STIRRUP") }; nCrossSets += a }
            if (crossDown) { for (k in 1..b) { val yy = y0 + k * (y1 - y0) / (b + 1); if (drawSec) ex.addLine2D(x0, yy, x1, yy, "0_REBAR_STIRRUP") }; nCrossSets += b }
            if (nCrossSets > 0) {
                if (drawSec) { if (crossAcross) callout(ex, "3", secX + sw * 0.5, secH + r * 2.4, x0 + (x1 - x0) / (a + 1), y1, r * 0.8)
                else callout(ex, "3", secX - r * 2.5, secH * 0.62, x0, y0 + (y1 - y0) / (b + 1), r * 0.8) }
            }
        }
        if (drawSec) callout(ex, "1", secX - r * 2.5, y0 + 150.0, x0, y0, r * 0.8)
        if (drawSec) callout(ex, "2", secX + sw + r * 2.2, secH * 0.5, secX + sw - sc, secH * 0.5, r * 0.8)
        if (drawSec) ex.addDimensionH(secX, secX + sw, -320.0, fmt(depthMm), offset = 100.0)
        if (drawSec) ex.addDimensionV(0.0, secH, secX + sw + 450.0, fmt(widthMm), offset = 100.0)
        if (part == 2) {
            // Mark legend for the callouts (marks as in the schedule).
            val lt = r * 0.8
            var ly = -760.0
            ex.addText(secX, ly, "MARKS", lt, "TEXT"); ly -= lt * 1.8
            ex.addText(secX, ly, "1  MAIN BARS ${barCount}\u00D8${fmt(barDiaMm)}", lt, "TEXT"); ly -= lt * 1.8
            ex.addText(secX, ly, "2  TIE \u00D8${fmt(tieDiaMm)} @ ${fmt(sT)} mm, 135 deg hooks", lt, "TEXT"); ly -= lt * 1.8
            if (nCrossSets > 0) ex.addText(secX, ly, if (useDiamond) "3  INNER CLOSED STIRRUP \u00D8${fmt(tieDiaMm)}" else "3  CROSSTIE \u00D8${fmt(tieDiaMm)}", lt, "TEXT")
        }
        // Shapes and schedule
        val barLen = heightMm - coverMm
        val shapePath = listOf(-hook to 0.0, 0.0 to 0.0, 0.0 to barLen, 0.0 to barLen + lap)
        // Bar: 90 degree hook at the foot, clear height, compression lap at the head.
        val cutL = Detailing.cutLength(listOf(hook to 0.0, 0.0 to 0.0, 0.0 to barLen + lap), barDiaMm)
        val shapes = ArrayList<BarShape>()
        shapes += BarShape("1", shapePath, barDiaMm, 0.0, barCount, cutMm = cutL, labels = mapOf(0 to fmt(hook), 2 to "${fmt(lap)} lap"),
            drawPath = listOf(-900.0 to 0.0, 0.0 to 0.0, 0.0 to 1700.0, 0.0 to 2100.0),
            basis = listOf("${fmt(hook)} (90deg hook) + ${fmt(barLen)} + ${fmt(lap)} lap = ${fmt(hook + barLen + lap)}", "less 90deg bend ${fmt(hook + barLen + lap - cutL)} = ${fmt(cutL)}"))
        run {
            val p2 = closedStirrupPath(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, Detailing.stirrupExt(tieDiaMm))
            val hookIdx = (0 until p2.size - 1).filter { k -> kotlin.math.abs(kotlin.math.hypot(p2[k + 1].first - p2[k].first, p2[k + 1].second - p2[k].second) - Detailing.stirrupExt(tieDiaMm)) < 1.0 }
            val c2 = Detailing.stirrupCut(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, tieDiaMm)
            shapes += BarShape("2", p2, tieDiaMm, sT, nTies, closedStirrupNoLabel, c2,
                labels = hookIdx.associateWith { fmt(Detailing.stirrupExt(tieDiaMm)) },
                basis = listOf("two 135deg hooks, ext ${fmt(Detailing.stirrupExt(tieDiaMm))}; 2x(${fmt(depthMm - 2.0 * coverMm)}+${fmt(widthMm - 2.0 * coverMm)}) centreline, 4 corners", "cut ${fmt(c2)}, $nTies ties = 3000 / ${fmt(sT)}"))
        }
        if (nCrossSets > 0 && useDiamond) {
            val ext = Detailing.stirrupExt(tieDiaMm)
            val rc = Detailing.stirrupBendDia(tieDiaMm) / 2.0 + tieDiaMm / 2.0
            val dx = (x1 - x0) / f; val dy = (y1 - y0) / f
            val side = Math.hypot(dx / 2.0, dy / 2.0)
            val per = 4.0 * side
            val cutD = Math.ceil((per + 2.0 * ((135.0 / 180.0) * Math.PI * rc + ext)) / 10.0) * 10.0
            // Diamond through the four mid-face bars (bar axes) with the 75 mm tail of the 135 deg hook.
            val ax = 0.0; val ay = dy / 2.0
            val ux = dx / 2.0 / side; val uy = -dy / 2.0 / side // direction D->A reversed: A->D
            val ang = Math.toRadians(135.0)
            val tx = ux * Math.cos(ang) - uy * Math.sin(ang); val ty = ux * Math.sin(ang) + uy * Math.cos(ang)
            val pD = listOf(ax to ay, (dx / 2.0) to dy, dx to ay, (dx / 2.0) to 0.0, ax to ay, (ax + ext * tx) to (ay + ext * ty))
            shapes += BarShape("3", pD, tieDiaMm, sT, nTies, setOf(1, 2, 3, 4), cutD, labels = mapOf(0 to "${fmt(side)} x4", 5 to fmt(ext)),
                basis = listOf("closed stirrup through the 4 mid-face bars: 4 x ${fmt(side)} = ${fmt(per)} (bar axes)", "+ two 135deg hooks 2 x (47.1 + ${fmt(ext)}) = ${fmt(cutD)}; PRELIMINARY"))
        } else if (nCrossSets > 0) {
            val spanOut = (if (crossAcross) widthMm else depthMm) - 2.0 * coverMm
            val rc = Detailing.stirrupBendDia(tieDiaMm) / 2.0 + tieDiaMm / 2.0
            val ext = Detailing.stirrupExt(tieDiaMm)
            val cutX = Math.ceil(((spanOut - tieDiaMm) + (135.0 / 180.0) * Math.PI * rc + ext + 0.5 * Math.PI * rc + ext) / 10.0) * 10.0
            val a135 = Math.toRadians(135.0)
            val pX = listOf(0.0 to ext, 0.0 to 0.0, spanOut to 0.0, (spanOut + ext * Math.cos(a135)) to ext * Math.sin(a135))
            shapes += BarShape("3", pX, tieDiaMm, sT, nTies * nCrossSets, cutMm = cutX, labels = mapOf(0 to "${fmt(ext)} 90deg", 2 to "${fmt(ext)} 135deg"),
                basis = listOf("${fmt(spanOut - tieDiaMm)} centreline + 135deg arc + ${fmt(ext)} + 90deg arc + ${fmt(ext)}", "= ${String.format(java.util.Locale.US, "%.1f", (spanOut - tieDiaMm) + (135.0 / 180.0) * Math.PI * rc + ext + 0.5 * Math.PI * rc + ext)} up to ${fmt(cutX)}, one per tie level"))
        }
        val panelLeft = secX + sw + 1800.0
        val panelW = 2600.0
        if (part == 0 || part == 3) barShapesPanel(ex, panelLeft, H - 100.0, panelW, H - 100.0, shapes, "BAR SHAPES")
        val tieNotes = ArrayList<String>()
        val maxTie = minOf(16.0 * barDiaMm, 48.0 * tieDiaMm, minOf(widthMm, depthMm))
        val elMax = minOf(200.0, 15.0 * barDiaMm)
        val minDia = maxOf(8.0, 0.25 * barDiaMm)
        tieNotes += "Tie spacing ${fmt(sT)} mm: limit ${fmt(maxTie)} mm (SBC 304-CR-2018 25.7.2.1(b)) " + (if (sT <= maxTie) "OK" else "NOT SATISFIED") + "; limit ${fmt(elMax)} mm (the design reference, ECP 203-2025 6-4-7 g) " + if (sT <= elMax) "OK" else "NOT SATISFIED"
        tieNotes += "Tie dia Ø${fmt(tieDiaMm)}: SBC 25.7.2.2(a) min Ø10 up to Ø32 bars " + (if (tieDiaMm >= 10.0 || barDiaMm > 32.0) "OK" else "BELOW") + "; min ${fmt(minDia)} mm (the design reference, ECP 6-4-7 g) " + if (tieDiaMm >= minDia) "OK" else "BELOW"
        tieNotes += "Lateral support of bars (25.7.2.3(b): no bar more than 150 mm clear from a supported bar): clear gaps ${fmt(gapAcross)} mm (along ${fmt(depthMm)} face) and ${fmt(gapDown)} mm (along ${fmt(widthMm)} face): " + if (crossAcross || crossDown) if (useDiamond) "bars more than 150 mm apart must be tied (the design reference): mark 3, an inner closed stirrup with 135 deg hooks through the mid-face bars, drawn at every tie level" else "CROSSTIES REQUIRED: mark 3 drawn at every tie level, one 135 deg and one 90 deg hook (25.7.2.3.1, Tables 25.3.1-2)" else "OK with the perimeter tie"
        tieNotes += "Cut length basis (outside dimensions as drawn): mark 1 = ${fmt(hook)} hook + ${fmt(barLen + lap)} (${fmt(barLen)} height less cover + ${fmt(lap)} lap) = ${fmt(hook + barLen + lap)} less 90 deg bend deduction = ${fmt(cutL)}; marks 2 and 3 = centreline length plus hook arcs and straight extensions"
        run {
            // ECP 203-2025 printed clause 6-4-7 item (h): tie volume at least 0.25% of the concrete volume.
            val perM = 1000.0 / sT
            var lenSum = Detailing.stirrupCut(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, tieDiaMm)
            if (nCrossSets > 0) lenSum += shapes.last().cutMm
            val tieVol = perM * lenSum * Math.PI * tieDiaMm * tieDiaMm / 4.0
            val pct = tieVol / (widthMm * depthMm * 1000.0) * 100.0
            tieNotes += "ECP 203-2025 (6-4-7 h): tie volume per metre ${String.format(java.util.Locale.US, "%.2f", pct)}% of the concrete volume, at least 0.25%: " + if (pct >= 0.25) "OK" else "NOT SATISFIED"
        }
        if (part == 0) ex.notes(title, panelLeft + panelW, H, "b x h = ${fmt(widthMm)} x ${fmt(depthMm)}  H = ${fmt(heightMm)} mm", "", reviewNotes.filterNot { it.startsWith("Ties drawn at one spacing") } + "Ties drawn at one spacing along the height." + tieNotes + warningLines(warnings))
    }

    /** Beam elevation: span outline with top/bottom bars and stirrup ticks. */
    fun beamElevation(
        title: String,
        spanMm: Double,
        depthMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        stirrupDiaMm: Double,
        stirrupSpacingMm: Double
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(spanMm, depthMm)
        ex.rect(0.0, 0.0, spanMm, depthMm, "BEAMS")
        val ins = coverMm + stirrupDiaMm
        ex.hLine(ins, depthMm - ins, spanMm - ins, "REBAR")
        ex.hLine(ins, ins, spanMm - ins, "REBAR")
        var s = coverMm
        while (s <= spanMm - coverMm) {
            ex.vLine(s, coverMm, depthMm - coverMm, "STIRRUPS")
            s += stirrupSpacingMm.coerceAtLeast(50.0)
        }
        ex.notes(title, spanMm, depthMm, "SPAN ${fmt(spanMm)} mm", "MAIN Ø${fmt(mainBarDiaMm)}")
    }

    /**
     * Circular column cross-section: outline circle (diameter D), closed tie ring at the cover, and the longitudinal bars equally spaced on a circle.
     * Bar centre radius = D/2 - cover - tie dia - bar dia/2 (same edge distance the bar-fit check uses). Count, diameters, tie dia and spacing come from the result.
     */
    fun columnSectionCircular(
        title: String,
        diameterMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val rr = diameterMm / 2.0
        val ox = sectionLeftBand(diameterMm, diameterMm)
        ex.addCircle(ox + rr, rr, rr, "COLUMNS")
        ex.addCircle(ox + rr, rr, (rr - coverMm).coerceAtLeast(1.0), "STIRRUPS")
        val rb = (rr - coverMm - tieDiaMm - mainBarDiaMm / 2.0).coerceAtLeast(1.0)
        for (i in 0 until mainBarCount) {
            val ang = Math.PI / 2.0 + 2.0 * Math.PI * i / mainBarCount
            ex.rebar(ox + rr + rb * Math.cos(ang), rr + rb * Math.sin(ang), mainBarDiaMm)
        }
        dimensionOutline(ex, diameterMm, diameterMm, ox)
        ex.notes(
            title,
            diameterMm + ox,
            diameterMm,
            "TIES Ø${fmt(tieDiaMm)} @ ${fmt(tieSpacingMm)} mm",
            "MAIN ${mainBarCount}Ø${fmt(mainBarDiaMm)}",
            summaryLines = warningLines(warnings),
            topGap = sectionDimBand(diameterMm, diameterMm),
            titleBelowNotes = true
        )
    }

    /** Column cross-section: outline, tie and longitudinal bars. */
    fun columnSection(
        title: String,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val ox = sectionLeftBand(widthMm, depthMm)
        ex.rect(ox, 0.0, widthMm, depthMm, "COLUMNS")
        ex.stirrupRect(ox + coverMm, coverMm, widthMm - 2 * coverMm, depthMm - 2 * coverMm)
        ex.perimeterPoints(ox + coverMm, coverMm, widthMm - 2 * coverMm, depthMm - 2 * coverMm, mainBarCount)
            .forEach { (x, y) -> ex.rebar(x, y, mainBarDiaMm) }
        dimensionOutline(ex, widthMm, depthMm, ox)
        ex.notes(
            title,
            widthMm + ox,
            depthMm,
            "TIES Ø${fmt(tieDiaMm)} @ ${fmt(tieSpacingMm)} mm",
            "MAIN ${mainBarCount}Ø${fmt(mainBarDiaMm)}",
            summaryLines = warningLines(warnings),
            topGap = sectionDimBand(widthMm, depthMm),
            titleBelowNotes = true
        )
    }

    /**
     * Clear band under a section for its horizontal dimension (line at y = -dim, text above it) so the notes and the title block start below the dimension,
     * not on it. Same [dim] as dimensionOutline.
     */
    private fun sectionDimBand(widthMm: Double, heightMm: Double): Double {
        val dim = (minOf(widthMm, heightMm) * 0.22).coerceIn(30.0, 180.0)
        val th = (maxOf(widthMm, heightMm * 1.2) / 95.0).coerceIn(15.0, 150.0)
        return dim + th * 1.5
    }

    /** Left shift of a section so its vertical dimension line and rotated text sit inside the sheet frame (the frame starts at -pad). */
    private fun sectionLeftBand(widthMm: Double, heightMm: Double): Double {
        val dim = (minOf(widthMm, heightMm) * 0.22).coerceIn(30.0, 180.0)
        val th = (maxOf(widthMm, heightMm * 1.2) / 95.0).coerceIn(15.0, 150.0)
        return dim + th * 2.5
    }

    /** Slab section: thickness outline with top and bottom reinforcement. */
    fun slabSection(
        title: String,
        spanMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainSpacingMm: Double,
        /** Top bar diameter, drawn only when the calc gives one (0 = no top bars drawn; none are assumed). */
        temperatureBarDiaMm: Double = 0.0,
        summaryLines: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(spanMm, thicknessMm)
        ex.rect(0.0, 0.0, spanMm, thicknessMm, "SLABS")
        val botY = coverMm + mainBarDiaMm / 2.0
        val topY = thicknessMm - coverMm - temperatureBarDiaMm / 2.0
        var x = coverMm
        while (x <= spanMm - coverMm) {
            ex.rebar(x, botY, mainBarDiaMm)
            if (temperatureBarDiaMm > 0.0) ex.rebar(x, topY, temperatureBarDiaMm)
            x += mainSpacingMm.coerceAtLeast(50.0)
        }
        dimensionOutline(ex, spanMm, thicknessMm)
        ex.notes(
            title,
            spanMm,
            thicknessMm,
            "MAIN Ø${fmt(mainBarDiaMm)} @ ${fmt(mainSpacingMm)} mm",
            "T=${fmt(thicknessMm)} mm",
            summaryLines
        )
    }

    /**
     * Solid slab sheet driven by the calc result: lxMm is the SHORT span and lyMm the long span (the caller orders them). Plan with the bottom mesh (mark 1 along the short span, mark 2 along the long span), top mesh marks 3 and 4 when the calc requires one, section through the short span,
     * mark callouts, shapes panel and schedule with cut lengths and kg. Bars are straight with the clear length less cover;
     * support top steel, curtailment and bent-up bars are not in the calc result and are not drawn.
     */
    fun slabSheet(
        title: String,
        lxMm: Double,
        lyMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        mainDiaMm: Double,
        mainSpacingMm: Double,
        secDiaMm: Double,
        secSpacingMm: Double,
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        /** Cylinder strength f'c entered on SBC/ACI, used for lap lengths. 0.0 (ECP) = no lap lengths computed: no cube-to-cylinder factor is applied. */
        fcCylMpa: Double = 0.0,
        /**
         * The code this slab was designed under, from the design record ("ECP", "SBC" or "ACI"); required, and not
         * inferred from [fcCylMpa], which is a strength input and not a code. "" = the record carries no code, and the
         * sheet then applies no code's lap or stock-split rule and says so.
         */
        code: String,
        topDiaMm: Double = 0.0,
        topSpacingMm: Double = 0.0,
        sbcMinSteelNote: Boolean = true,
        reviewNotes: List<String> = emptyList(),
        /** Shared slab detailing groups with their code context. When both are set the panel renders the
         * shared helper's scheduled lists (stock splits, laps, cranks); null/null keeps the geometric schedule. */
        slabGroups: List<com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Group>? = null,
        slabCtx: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.CodeContext? = null
    ): DxfDrawable = DxfDrawable { ex ->
        require(lxMm > 0 && lyMm > 0 && thicknessMm > 0 && mainDiaMm > 0 && mainSpacingMm > 0)
        val sec = if (secDiaMm > 0.0 && secSpacingMm > 0.0) secDiaMm else mainDiaMm
        val secSp = if (secDiaMm > 0.0 && secSpacingMm > 0.0) secSpacingMm else mainSpacingMm
        val r = (minOf(lxMm, lyMm) / 16.0).coerceIn(50.0, 110.0)
        val spM = mainSpacingMm.coerceAtLeast(50.0)
        val spS = secSp.coerceAtLeast(50.0)
        val nMain = kotlin.math.floor((lyMm - 2.0 * coverMm) / spM).toInt() + 1 // bars along lx, spread across ly
        val nSec = kotlin.math.floor((lxMm - 2.0 * coverMm) / spS).toInt() + 1  // bars along ly, spread across lx
        val secY = 2900.0
        val planY = secY + maxOf(thicknessMm, 150.0) + 1500.0
        val H = planY + lyMm + 500.0
        val panelLeft = lxMm + 1600.0
        val panelW = maxOf(2400.0, lxMm * 0.5)
        ex.sheetFrame(panelLeft + panelW, H)
        ex.addText(0.0, planY + lyMm + 150.0, "PLAN", r * 0.9, "TEXT")
        ex.rect(0.0, planY, lxMm, lyMm, "SLABS")
        val shownMain = minOf(nMain, 60)
        for (i in 0 until shownMain) {
            val yy = planY + coverMm + i * (lyMm - 2.0 * coverMm) / maxOf(shownMain - 1, 1)
            ex.addLine2D(coverMm, yy, lxMm - coverMm, yy, "0_REBAR_BOTTOM")
        }
        val shownSec = minOf(nSec, 60)
        for (i in 0 until shownSec) {
            val xx = coverMm + i * (lxMm - 2.0 * coverMm) / maxOf(shownSec - 1, 1)
            ex.addLine2D(xx, planY + coverMm, xx, planY + lyMm - coverMm, "0_REBAR_DISTRIBUTION")
        }
        ex.addDimensionH(0.0, lxMm, planY - 250.0, fmt(lxMm), offset = 100.0)
        ex.addDimensionV(planY, planY + lyMm, lxMm + 250.0, fmt(lyMm), offset = 100.0)
        val yMark1 = planY + coverMm + (lyMm - 2.0 * coverMm) * (shownMain / 3) / maxOf(shownMain - 1, 1)
        val xMark2 = coverMm + (lxMm - 2.0 * coverMm) * (shownSec / 2) / maxOf(shownSec - 1, 1)
        callout(ex, "1", -r * 2.6, yMark1, coverMm + 5.0, yMark1, r)
        callout(ex, "2", xMark2, planY + lyMm + r * 2.2, xMark2, planY + lyMm - coverMm - 5.0, r)
        // Section through lx
        ex.addText(0.0, secY + thicknessMm + 250.0, "SECTION (through short span)", r * 0.9, "TEXT")
        ex.rect(0.0, secY, lxMm, thicknessMm, "SLABS")
        // Layering matches the calc: mark 1 (short span) is the bottom layer, d = t - cover - db/2; mark 2 sits on it, d lower by one db.
        val yMain = secY + coverMm + mainDiaMm / 2.0
        val ySec = secY + coverMm + mainDiaMm + sec / 2.0
        val hasTop = topDiaMm > 0.0 && topSpacingMm > 0.0
        val yTop3 = secY + thicknessMm - coverMm - topDiaMm / 2.0
        val yTop4 = secY + thicknessMm - coverMm - topDiaMm - topDiaMm / 2.0
        ex.addLine2D(coverMm, yMain, lxMm - coverMm, yMain, "0_REBAR_BOTTOM")
        var xx = coverMm + spS / 2.0
        var n = 0
        while (xx < lxMm - coverMm && n < 90) { ex.rebar(xx, ySec, sec); xx += spS; n++ }
        if (hasTop) {
            ex.addLine2D(coverMm, yTop3, lxMm - coverMm, yTop3, "0_REBAR_TOP")
            var tx = coverMm + topSpacingMm / 2.0
            var tn = 0
            while (tx < lxMm - coverMm && tn < 90) { ex.rebar(tx, yTop4, topDiaMm); tx += topSpacingMm; tn++ }
            callout(ex, "3", lxMm + r * 2.6, secY + thicknessMm + r, lxMm - coverMm, yTop3, r)
            callout(ex, "4", lxMm + r * 2.6, secY - r * 1.5, lxMm - coverMm - topSpacingMm / 2.0, yTop4, r)
        }
        ex.addDimensionV(secY, secY + thicknessMm, lxMm + 250.0, fmt(thicknessMm), offset = 100.0)
        callout(ex, "1", -r * 2.6, secY + thicknessMm + r, coverMm, yMain, r)
        callout(ex, "2", -r * 2.6, secY - r * 1.5, coverMm + spS / 2.0, ySec, r)
        // Enlarged detail (6:1) of the left 600 mm of the section so bar positions and cover read clearly.
        run {
            val fz = 6.0
            val dw = 600.0 * fz
            val dh = thicknessMm * fz
            val dy = 1200.0 - dh / 2.0
            ex.addText(0.0, dy + dh + 200.0, "DETAIL (6:1, left end)", r * 0.8, "TEXT")
            ex.rect(0.0, dy, dw, dh, "SLABS")
            val ym = dy + (coverMm + mainDiaMm / 2.0) * fz
            val ys = dy + (coverMm + mainDiaMm + sec / 2.0) * fz
            ex.addLine2D(coverMm * fz, ym, dw, ym, "0_REBAR_BOTTOM")
            var dxx = (coverMm + spS / 2.0) * fz
            while (dxx < dw) { ex.rebar(dxx, ys, sec * fz); dxx += spS * fz }
            ex.addDimensionV(dy, dy + dh, dw + 250.0, fmt(thicknessMm), offset = 100.0)
            callout(ex, "1", dw * 0.45, dy + dh + r * 2.2 + 300.0, dw * 0.45, ym, r)
            callout(ex, "2", dw * 0.2, dy - r * 2.2, (coverMm + spS / 2.0) * fz + spS * fz, ys, r)
        }
        val lenMain = lxMm - 2.0 * coverMm
        val lenSec = lyMm - 2.0 * coverMm
        // Scheduled path (slabGroups + slabCtx set): the shared slab-detailing helper's lists drive the
        // panel - stock splits, laps and cranks are the helper's numbers, never recomputed here, and the
        // marks are the caller's (1/2 bottom, 3/4 top, 5 additional top), matching the plan and section
        // callouts. Null/null, missing grades or invalid groups keep the geometric schedule byte-identical.
        val slabPlan = if (slabGroups != null && slabCtx != null)
            runCatching { com.civileg.app.domain.calculations.detailing.SlabBarDetailing.plan(slabGroups, slabCtx) }.getOrNull()
        else null
        val shapes = ArrayList<BarShape>()
        if (slabPlan != null && slabGroups != null && slabCtx != null) {
            shapes += scheduledShapes(slabPlan, slabGroups, slabCtx, mapOf("1" to spM, "2" to spS, "3" to topSpacingMm, "4" to topSpacingMm))
        } else {
            // The code is the one the design record carries. It used to be read off fcCylMpa - 0 meant ECP and any
            // strength meant SBC - which put an SBC rule on an ECP member whenever a caller passed a strength, and put
            // ECP lap splices on an SBC member whenever a record carried no cylinder strength.
            val slabCode = code
            val wire1 = Detailing.ecpStockWire(slabCode, "1", lenMain, mainDiaMm, fyMpa, fcuMpa, false)
            val wire2 = Detailing.ecpStockWire(slabCode, "2", lenSec, sec, fyMpa, fcuMpa, false)
            shapes += BarShape("1", listOf(0.0 to 0.0, lenMain to 0.0), mainDiaMm, spM, nMain, cutMm = wire1.first?.totalCutMm ?: Detailing.withLaps(lenMain, mainDiaMm, fyMpa, fcCylMpa, false).first, stock = wire1.first, basis = listOfNotNull(wire1.second))
            shapes += BarShape("2", listOf(0.0 to 0.0, lenSec to 0.0), sec, spS, nSec, cutMm = wire2.first?.totalCutMm ?: Detailing.withLaps(lenSec, sec, fyMpa, fcCylMpa, false).first, stock = wire2.first, basis = listOfNotNull(wire2.second))
            if (hasTop) {
                val nTop3 = kotlin.math.floor((lyMm - 2.0 * coverMm) / topSpacingMm).toInt() + 1
                val nTop4 = kotlin.math.floor((lxMm - 2.0 * coverMm) / topSpacingMm).toInt() + 1
                val wire3 = Detailing.ecpStockWire(slabCode, "3", lenMain, topDiaMm, fyMpa, fcuMpa, false)
                val wire4 = Detailing.ecpStockWire(slabCode, "4", lenSec, topDiaMm, fyMpa, fcuMpa, false)
                shapes += BarShape("3", listOf(0.0 to 0.0, lenMain to 0.0), topDiaMm, topSpacingMm, nTop3, cutMm = wire3.first?.totalCutMm ?: Detailing.withLaps(lenMain, topDiaMm, fyMpa, fcCylMpa, false).first, stock = wire3.first, basis = listOfNotNull(wire3.second))
                shapes += BarShape("4", listOf(0.0 to 0.0, lenSec to 0.0), topDiaMm, topSpacingMm, nTop4, cutMm = wire4.first?.totalCutMm ?: Detailing.withLaps(lenSec, topDiaMm, fyMpa, fcCylMpa, false).first, stock = wire4.first, basis = listOfNotNull(wire4.second))
            }
        }
        barShapesPanel(ex, panelLeft, H - 100.0, panelW, H - 100.0, shapes, "BAR SHAPES")
        val slabNotes = ArrayList<String>()
        if (code.isBlank()) {
            slabNotes += "DESIGN CODE NOT RECORDED: this drawing carries no code, so it applies no code's lap or " +
                "stock-split rule and cites none. The design's code was not carried into this sheet."
        }
        // The helper's schedule notes (citation, stock, splices, cranks) go on the sheet with the schedule.
        if (slabPlan != null) slabNotes += slabPlan.notes
        // The SBC ratio is not the ECP ratio; for ECP the minimum is checked by the calc (ECP 203-2025 6-2-1-2-3), not restated here.
        // The minimum-steel note cites SBC tables, so it prints only on an SBC record. ACI gets the rule in words with
        // no clause number and no borrowed SBC ratio (we hold no ACI print); a record with no code gets no code's rule.
        if (sbcMinSteelNote && fyMpa > 0.0 && code == "ACI") {
            slabNotes += "Minimum steel: ACI 318 requires a minimum area of flexural reinforcement; the ratio is not printed here because we hold no ACI text to verify a value. No clause cited."
        }
        if (sbcMinSteelNote && fyMpa > 0.0 && code == "SBC") {
            val reqM = Detailing.minRatio(fyMpa) * 1000.0 * thicknessMm
            val provMain = Math.PI * mainDiaMm * mainDiaMm / 4.0 * 1000.0 / mainSpacingMm
            val provSec = Math.PI * secDiaMm * secDiaMm / 4.0 * 1000.0 / secSpacingMm
            slabNotes += "Minimum steel (SBC 304-CR-2018 Table 7.6.1.1 for one-way, Table 8.6.1.1 for two-way, same ratios): required ${fmt(reqM)} mm2/m; main provided ${fmt(provMain)}: " + (if (provMain >= reqM) "OK" else "BELOW MINIMUM") + "; secondary provided ${fmt(provSec)}: " + if (provSec >= reqM) "OK" else "BELOW MINIMUM"
        }
        if (hasTop) slabNotes += "Top mesh marks 3 and 4 (${fmt(topDiaMm)} mm at ${fmt(topSpacingMm)} mm each way, slab thicker than 160 mm, ECP 203-2025 6-2-1-2-3 item 9) are shown in the section and the schedule, not in the plan"
        slabNotes += "Bar termination: all bars run full length to the supports, which exceeds the one third / one fourth of the positive bars that must enter the support (7.7.3.8.1-2); no cut-offs are drawn, so the extension rule of 7.7.3.3 (greater of d and 12 db) does not arise"
        ex.notes(title, panelLeft + panelW, H, "${fmt(lxMm)} x ${fmt(lyMm)} x ${fmt(thicknessMm)}", "", reviewNotes + slabNotes)
    }

    /** Isolated footing section with column stub and bottom reinforcement. */
    fun footingSection(
        title: String,
        widthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        columnWidthMm: Double = 0.0,
        columnStubHeightMm: Double = thicknessMm,
        /** Uniform soil pressure (kPa) under the section, as on screen for a raft; 0 = not drawn. */
        soilPressureKpa: Double = 0.0
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(widthMm, thicknessMm + columnStubHeightMm)
        ex.rect(0.0, 0.0, widthMm, thicknessMm, "FOOTINGS")
        // Soil under the section, hatched as on screen. Depth stays clear of the outline dimension line.
        val rSoil = (minOf(widthMm, thicknessMm) / 6.0).coerceIn(50.0, 140.0)
        val dimOffS = (minOf(widthMm, thicknessMm + columnStubHeightMm) * 0.22).coerceIn(30.0, 180.0)
        val bandD = minOf(0.5 * rSoil, 0.55 * dimOffS)
        hatchBand(ex, -0.25 * rSoil, -bandD, widthMm + 0.5 * rSoil, bandD, 0.4 * bandD, "FOOTINGS")
        var pressBottom = 0.0
        if (soilPressureKpa > 0.0) {
            // Under the outline dimension line and its text; notes() gets a topGap that drops the
            // notes and the frame below the diagram.
            val py0 = -(dimOffS + 0.25 * rSoil)
            val pd = 0.5 * rSoil
            ex.rect(0.0, py0 - pd, widthMm, pd, "TEXT")
            for (i in 1..8) {
                val ax = i * widthMm / 8.0
                ex.addPolyline(listOf(ax to py0, ax to py0 - pd, (ax - 0.1 * rSoil) to (py0 - pd + 0.15 * rSoil)), "TEXT", closed = false)
                ex.addPolyline(listOf(ax to py0 - pd, (ax + 0.1 * rSoil) to (py0 - pd + 0.15 * rSoil)), "TEXT", closed = false)
            }
            val qth = (0.35 * rSoil).coerceIn(30.0, 90.0).coerceAtMost(0.4 * pd)
            ex.addText(0.1 * rSoil, py0 - pd / 2.0 - qth / 3.0, "q = ${fmt(soilPressureKpa)} kPa UNIFORM", qth, "TEXT")
            pressBottom = py0 - pd
        }
        if (columnWidthMm > 0.0) {
            val cx = (widthMm - columnWidthMm) / 2.0
            ex.rect(cx, thicknessMm, columnWidthMm, columnStubHeightMm, "COLUMNS")
        }
        val barY = coverMm + barDiaMm / 2.0
        var x = coverMm
        while (x <= widthMm - coverMm) {
            ex.rebar(x, barY, barDiaMm)
            x += barSpacingMm.coerceAtLeast(50.0)
        }
        dimensionOutline(ex, widthMm, thicknessMm + columnStubHeightMm)
        // When the pressure diagram is drawn, reserve the room it takes so the notes and the
        // sheet frame start below it (block height as in addSheetFrame).
        val pressGap = if (pressBottom < 0.0) {
            val bw = (widthMm * 0.55).coerceIn(150.0, 2100.0)
            -pressBottom + 1.6 * bw * 0.28 + rSoil
        } else 0.0
        ex.notes(
            title,
            widthMm,
            thicknessMm + columnStubHeightMm,
            "BOTTOM Ø${fmt(barDiaMm)} @ ${fmt(barSpacingMm)} mm",
            "T=${fmt(thicknessMm)} mm"
        )
    }

    /**
     * Isolated footing sheet driven by the calc result: plan with the bottom mesh (mark 1 running
     * across the width, mark 2 running across the length, both at the calc bar size and spacing),
     * section A-A with the column stub and the bars turned up at both ends (90 degree hook,
     * SBC 304-CR-2018 Table 25.3.1), bar shapes panel and schedule with cut lengths, kg and TOTAL.
     * The calc result carries only the bottom mesh of a footing in bearing, so no top steel or column
     * dowels are drawn.
     * Notes follow the design code: ECP cites ECP 203-2025 (min steel Eq 4-9, anchorage
     * Table 4-9); SBC cites SBC 304-CR-2018 (Table 8.6.1.1.1, Table 25.4.2.2).
     */
    fun footingSheet(
        title: String,
        widthMm: Double,
        lengthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        columnWidthMm: Double,
        columnDepthMm: Double,
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        /** The code this footing was designed under, from the design record; required, never inferred, "" = not recorded. */
        code: String,
        reviewNotes: List<String> = emptyList(),
        column: ColumnStarterData? = null,
        /** Uniform soil pressure from the calc, kPa; > 0 draws the pressure diagram under the section. 0 = not drawn. */
        soilPressureKpa: Double = 0.0,
        /** Selected design code as the user sees it (ECP, ACI, SBC); printed on the sheet. Blank = no line. */
        codeLabel: String = ""
    ): DxfDrawable = DxfDrawable { ex ->
        require(widthMm > 0 && lengthMm > 0 && thicknessMm > 0 && barDiaMm > 0 && barSpacingMm > 0)
        val r = (minOf(widthMm, lengthMm) / 14.0).coerceIn(50.0, 110.0)
        val sp = barSpacingMm  // exactly the calc spacing; the fit note below flags a spacing that violates 25.2.1
        val hookLeg = (thicknessMm - 2.0 * coverMm).coerceAtLeast(0.0)
        // Mark 1 bars run along the width and are spaced across the length; mark 2 along the length, spaced across the width.
        val nW = kotlin.math.floor((lengthMm - 2.0 * coverMm) / sp).toInt() + 1
        val nL = kotlin.math.floor((widthMm - 2.0 * coverMm) / sp).toInt() + 1
        val colW = columnWidthMm.coerceAtLeast(0.0)
        val colD = columnDepthMm.coerceAtLeast(0.0)
        val abar = Math.PI * barDiaMm * barDiaMm / 4.0
        val haveMat = fyMpa > 0.0 && fcuMpa > 0.0
        // Column starter data (dowels, ties, height). Drawn only when defined; otherwise NOT DEFINED is printed.
        val cdat = column ?: ColumnStarterData()
        val dowelsOk = cdat.dowelsDefined && colW > 0.0 && colD > 0.0
        val tiesOk = cdat.tiesDefined && colW > 0.0 && colD > 0.0
        // Compression lap, SBC 304-CR-2018 25.5.5.1(a), valid for fy up to 420 MPa only; no lap value is invented otherwise.
        // The compression lap is an SBC value from SBC text, so it is computed only for an SBC record. An ACI record
        // gets the rule in words with no clause number and no borrowed figure (we hold no ACI print); ECP and a record
        // with no code get no lap.
        val lapMm: Double? = if (dowelsOk && code == "SBC" && fyMpa > 0.0 && fyMpa <= 420.0) Detailing.lsc(cdat.barDiaMm, fyMpa) else null
        val stub = if (lapMm != null) maxOf(600.0, lapMm + 300.0) else 600.0
        val planY = thicknessMm + stub + 1900.0
        // Enlarged starter detail (same numbers, drawn at kd times the section scale) sits in a band above the plan.
        val detailOn = colW > 0.0 && (dowelsOk || tiesOk)
        val kd = 2.5
        val detBase = planY + lengthMm + 700.0
        val H = planY + lengthMm + 500.0 + (if (detailOn) (thicknessMm + stub) * kd + 900.0 else 0.0)
        val panelLeft = widthMm + 1600.0
        val panelW = maxOf(2400.0, widthMm * 1.1)
        ex.sheetFrame(panelLeft + panelW, H)
        // Plan of the bottom mat
        ex.addText(0.0, planY + lengthMm + 150.0, "PLAN - BOTTOM MAT", r * 0.9, "TEXT")
        ex.rect(0.0, planY, widthMm, lengthMm, "FOOTINGS")
        if (colW > 0.0 && colD > 0.0) ex.rect((widthMm - colW) / 2.0, planY + (lengthMm - colD) / 2.0, colW, colD, "COLUMNS")
        val planBars = minOf(nW, 60)
        for (i in 0 until planBars) {
            val yy = planY + coverMm + i * (lengthMm - 2.0 * coverMm) / maxOf(planBars - 1, 1)
            ex.addLine2D(coverMm, yy, widthMm - coverMm, yy, "0_REBAR_BOTTOM")
        }
        val planBarsL = minOf(nL, 60)
        for (i in 0 until planBarsL) {
            val xx = coverMm + i * (widthMm - 2.0 * coverMm) / maxOf(planBarsL - 1, 1)
            ex.addLine2D(xx, planY + coverMm, xx, planY + lengthMm - coverMm, "0_REBAR_BOTTOM")
        }
        if (colW > 0.0 && colD > 0.0) {
            val pcx0 = (widthMm - colW) / 2.0
            val pcy0 = planY + (lengthMm - colD) / 2.0
            if (tiesOk) ex.rect(pcx0 + coverMm, pcy0 + coverMm, colW - 2.0 * coverMm, colD - 2.0 * coverMm, "STIRRUPS")
            if (dowelsOk) {
                val inset = coverMm + (if (tiesOk) cdat.tieDiaMm else 0.0) + cdat.barDiaMm / 2.0
                val pos = columnBarPositions(cdat.barCount, pcx0 + inset, pcy0 + inset, pcx0 + colW - inset, pcy0 + colD - inset)
                if (pos != null && colW - 2.0 * inset > 0.0 && colD - 2.0 * inset > 0.0) {
                    for ((bx, by) in pos) ex.rebar(bx, by, cdat.barDiaMm, "0_DOWEL")
                } else {
                    ex.addText(0.0, planY - 520.0, "COLUMN BAR ARRANGEMENT: NOT DEFINED", r * 0.7, "TEXT")
                }
            } else {
                ex.addText(0.0, planY - 520.0, "COLUMN BARS IN PLAN: NOT DEFINED", r * 0.7, "TEXT")
            }
        }
        ex.addDimensionH(0.0, widthMm, planY - 250.0, fmt(widthMm), offset = 100.0)
        ex.addDimensionV(planY, planY + lengthMm, widthMm + 250.0, fmt(lengthMm), offset = 100.0)
        val yMark1 = planY + coverMm + (lengthMm - 2.0 * coverMm) * (planBars / 3) / maxOf(planBars - 1, 1)
        val xMark2 = coverMm + (widthMm - 2.0 * coverMm) * (planBarsL * 3 / 4) / maxOf(planBarsL - 1, 1)
        callout(ex, "1", -r * 2.6, yMark1, coverMm + 5.0, yMark1, r)
        callout(ex, "2", xMark2, planY + lengthMm + r * 2.2, xMark2, planY + lengthMm - coverMm - 5.0, r)
        // Section A-A (through the width)
        ex.addText(0.0, thicknessMm + stub + 150.0, "SECTION A-A", r * 0.9, "TEXT")
        ex.rect(0.0, 0.0, widthMm, thicknessMm, "FOOTINGS")
        if (colW > 0.0) ex.rect((widthMm - colW) / 2.0, thicknessMm, colW, stub, "COLUMNS")
        run {
            // Blinding (PC) under the footing, soil hatch below it, then the pressure diagram from the calc (uniform).
            val pcT = 100.0
            val soilD = 600.0
            val ext = 200.0
            ex.rect(-ext, -pcT, widthMm + 2.0 * ext, pcT, "PC")
            ex.addText(widthMm + ext + 50.0, -pcT, "PC ${fmt(pcT)} mm", r * 0.6, "TEXT")
            ex.addHatch("EARTH", 40.0, listOf(Pair(-ext, -pcT - soilD), Pair(widthMm + ext, -pcT - soilD), Pair(widthMm + ext, -pcT), Pair(-ext, -pcT)), "SOIL")
            if (soilPressureKpa > 0.0) {
                val top = -pcT - soilD
                val h = 450.0
                ex.addPolyline(listOf(Pair(0.0, top), Pair(widthMm, top), Pair(widthMm, top - h), Pair(0.0, top - h)), "PRESSURE", true)
                val n = 6
                for (k in 0..n) {
                    val x = widthMm * k / n
                    ex.addLine2D(x, top - h, x, top, "PRESSURE")
                    ex.addLine2D(x - 40.0, top - 90.0, x, top, "PRESSURE")
                    ex.addLine2D(x + 40.0, top - 90.0, x, top, "PRESSURE")
                }
                ex.addText(0.0, top - h - r * 1.6, "SOIL PRESSURE q = ${fmt(soilPressureKpa)} kPa (UNIFORM, FROM THE CALC)", r * 0.7, "TEXT")
            }
        }
        val yb = coverMm + barDiaMm / 2.0
        ex.addLine2D(coverMm, yb, widthMm - coverMm, yb, "0_REBAR_BOTTOM")
        ex.addLine2D(coverMm, yb, coverMm, coverMm + hookLeg, "0_REBAR_BOTTOM")
        ex.addLine2D(widthMm - coverMm, yb, widthMm - coverMm, coverMm + hookLeg, "0_REBAR_BOTTOM")
        val yb2 = coverMm + barDiaMm * 1.5
        var xx = coverMm + sp
        var n2 = 0
        while (xx < widthMm - coverMm - sp * 0.5 && n2 < 80) { ex.rebar(xx, yb2, barDiaMm); xx += sp; n2++ }
        ex.addDimensionV(0.0, thicknessMm, widthMm + 250.0, fmt(thicknessMm), offset = 100.0)
        // Column dowels and ties in section (only what the column data supports).
        var embedMm = 0.0
        var hookLegMm = 0.0
        var hookFits = true
        if (colW > 0.0) {
            val cx0s = (widthMm - colW) / 2.0
            val tieD = if (tiesOk) cdat.tieDiaMm else 0.0
            val footY = coverMm + 2.0 * barDiaMm + cdat.barDiaMm / 2.0  // dowel foot rests on the top layer of the mesh
            val topY = thicknessMm + (lapMm ?: stub)
            if (tiesOk) {
                var ty = footY
                var nT = 0
                while (ty <= thicknessMm + stub - 50.0 && nT < 80) {
                    ex.addLine2D(cx0s + coverMm, ty, cx0s + colW - coverMm, ty, "STIRRUPS")
                    ty += cdat.tieSpacingMm
                    nT++
                }
            }
            if (dowelsOk) {
                val inset = coverMm + tieD + cdat.barDiaMm / 2.0
                val xL = cx0s + inset
                val xR = cx0s + colW - inset
                if (xR > xL) {
                    val legWant = 12.0 * cdat.barDiaMm  // 90 deg hook extension 12 db, SBC 304-CR-2018 Table 25.3.1
                    val legAvail = xL - coverMm
                    hookLegMm = minOf(legWant, legAvail)
                    hookFits = legAvail >= legWant
                    ex.addPolyline(listOf(xL to topY, xL to footY, (xL - hookLegMm) to footY), "0_DOWEL")
                    ex.addPolyline(listOf(xR to topY, xR to footY, (xR + hookLegMm) to footY), "0_DOWEL")
                    embedMm = thicknessMm - footY
                    // lines only: the helper rotates its text onto the dowel. Values are written unrotated to the right.
                    if (lapMm != null) {
                        ex.addDimensionV(thicknessMm, topY, cx0s + colW, "", offset = 120.0)
                        ex.addText(cx0s + colW + 190.0, (thicknessMm + topY) / 2.0 - r * 0.25, "ls=" + fmt(lapMm), r * 0.6, "TEXT")
                    }
                    ex.addDimensionV(footY, thicknessMm, cx0s + colW, "", offset = 120.0)
                    ex.addText(cx0s + colW + 190.0, (footY + thicknessMm) / 2.0 - r * 0.25, "e=" + fmt(embedMm), r * 0.6, "TEXT")
                }
            }
            val ly = thicknessMm + stub + 1100.0
            ex.addText(0.0, ly, if (dowelsOk) "DOWELS: ${cdat.barCount} Ø${fmt(cdat.barDiaMm)} (FROM COLUMN DATA)" else "DOWELS: NOT DEFINED (NO COLUMN BAR DATA)", r * 0.7, "TEXT")
            ex.addText(0.0, ly - 100.0, if (tiesOk) "TIES: Ø${fmt(cdat.tieDiaMm)} @ ${fmt(cdat.tieSpacingMm)} THROUGH THE FOOTING DEPTH" else "TIES: NOT DEFINED (NO COLUMN TIE DATA)", r * 0.7, "TEXT")
            ex.addText(0.0, ly - 200.0, if (cdat.heightDefined) "COLUMN HEIGHT Hc = ${fmt(cdat.columnHeightMm)} (STUB SHOWN BROKEN)" else "COLUMN HEIGHT: NOT DEFINED", r * 0.7, "TEXT")
            if (dowelsOk && lapMm == null) ex.addText(0.0, ly - 300.0, "DOWEL LAP: NOT DEFINED (" + (if (code.isBlank()) "NO DESIGN CODE ON THE RECORD" else if (code == "ECP") "NO ECP LAP VALUE CITED" else if (code == "SBC") "SBC 25.5.5.1(a) COVERS fy <= 420 MPa" else "A COMPRESSION LAP APPLIES; LENGTH NOT PRINTED (NO $code TEXT HELD)") + ")", r * 0.7, "TEXT")
            if (cdat.heightDefined) {
                // break marks across the stub top
                val by0 = thicknessMm + stub
                ex.addLine2D(cx0s - 40.0, by0 - 30.0, cx0s + colW + 40.0, by0 + 30.0, "COLUMNS")
                ex.addLine2D(cx0s - 40.0, by0 - 90.0, cx0s + colW + 40.0, by0 - 30.0, "COLUMNS")
            }
        }
        // Section dimensions as in a detail sheet: projection, column width, projection (all from the calc inputs).
        if (colW > 0.0) {
            val cx0 = (widthMm - colW) / 2.0
            val dy = thicknessMm + stub + 350.0
            ex.addDimensionH(0.0, cx0, dy, fmt(cx0), offset = 100.0)
            ex.addDimensionH(cx0, cx0 + colW, dy, fmt(colW), offset = 100.0)
            ex.addDimensionH(cx0 + colW, widthMm, dy, fmt(cx0), offset = 100.0)
        }
        if (detailOn) {
            // ENLARGED COLUMN STARTER DETAIL. Same data as section A-A, scaled by kd. Footing shown partial (break lines).
            val cx0d = (widthMm - colW) / 2.0
            val lw = minOf(cx0d, 450.0)
            val x0 = cx0d - lw
            val oy = detBase + 350.0
            fun X(x: Double) = (x - x0) * kd
            fun Y(y: Double) = oy + y * kd
            val tx = r * 1.3
            ex.addText(0.0, detBase + 100.0, "DETAIL: COLUMN STARTERS (SCALE x${fmt(kd)} OF SECTION A-A)", tx * 0.75, "TEXT")
            val fw = (colW + 2.0 * lw) * kd
            ex.rect(0.0, Y(0.0), fw, thicknessMm * kd, "FOOTINGS")
            ex.rect(X(cx0d), Y(thicknessMm), colW * kd, stub * kd, "COLUMNS")
            // footing break lines at both cut edges
            for (bx in listOf(0.0, fw)) {
                ex.addLine2D(bx - 40.0, Y(thicknessMm * 0.35), bx + 40.0, Y(thicknessMm * 0.45), "FOOTINGS")
                ex.addLine2D(bx - 40.0, Y(thicknessMm * 0.55), bx + 40.0, Y(thicknessMm * 0.65), "FOOTINGS")
            }
            // mesh: long bar at the bottom (cut length shown to the break), cross layer as circles
            val ybD = coverMm + barDiaMm / 2.0
            ex.addLine2D(X(x0 + 5.0), Y(ybD), X(x0 + colW + 2.0 * lw - 5.0), Y(ybD), "0_REBAR_BOTTOM")
            var mx = coverMm + sp
            while (mx < x0 + colW + 2.0 * lw && mx < widthMm) { if (mx > x0) ex.rebar(X(mx), Y(yb2), barDiaMm * kd); mx += sp }
            if (tiesOk) {
                var ty = coverMm + 2.0 * barDiaMm + cdat.barDiaMm / 2.0
                var nT = 0
                while (ty <= thicknessMm + stub - 50.0 && nT < 80) {
                    ex.addLine2D(X(cx0d + coverMm), Y(ty), X(cx0d + colW - coverMm), Y(ty), "STIRRUPS")
                    ty += cdat.tieSpacingMm
                    nT++
                }
            }
            if (dowelsOk) {
                val insetD = coverMm + (if (tiesOk) cdat.tieDiaMm else 0.0) + cdat.barDiaMm / 2.0
                val xLd = cx0d + insetD
                val xRd = cx0d + colW - insetD
                val footYd = coverMm + 2.0 * barDiaMm + cdat.barDiaMm / 2.0
                val topYd = thicknessMm + (lapMm ?: stub)
                if (xRd > xLd) {
                    val leg = minOf(12.0 * cdat.barDiaMm, xLd - coverMm)
                    ex.addPolyline(listOf(X(xLd) to Y(topYd), X(xLd) to Y(footYd), X(xLd - leg) to Y(footYd)), "0_DOWEL")
                    ex.addPolyline(listOf(X(xRd) to Y(topYd), X(xRd) to Y(footYd), X(xRd + leg) to Y(footYd)), "0_DOWEL")
                    // hook leg dimension above the hook, left of the column, in the footing
                    ex.addDimensionH(X(xLd - leg), X(xLd), Y(footYd) + 120.0, "", offset = 60.0)
                    ex.addText(X(xLd - leg), Y(footYd) + 120.0 + 150.0, (if (hookFits) "12db=" else "LEG=") + fmt(leg), tx * 0.85, "TEXT")
                    val xd = X(cx0d + colW)
                    if (lapMm != null) {
                        ex.addDimensionV(Y(thicknessMm), Y(topYd), xd, "", offset = 120.0)
                        ex.addText(xd + 230.0, (Y(thicknessMm) + Y(topYd)) / 2.0 - tx * 0.35, "ls=" + fmt(lapMm), tx, "TEXT")
                    }
                    ex.addDimensionV(Y(footYd), Y(thicknessMm), xd, "", offset = 120.0)
                    ex.addText(xd + 230.0, (Y(footYd) + Y(thicknessMm)) / 2.0 - tx * 0.35, "e=" + fmt(thicknessMm - footYd), tx, "TEXT")
                }
            }
            if (cdat.heightDefined) {
                val byd = Y(thicknessMm + stub)
                ex.addLine2D(X(cx0d) - 40.0, byd - 30.0, X(cx0d + colW) + 40.0, byd + 30.0, "COLUMNS")
                ex.addLine2D(X(cx0d) - 40.0, byd - 90.0, X(cx0d + colW) + 40.0, byd - 30.0, "COLUMNS")
                ex.addText(X(cx0d + colW) + 120.0, byd + 60.0, "Hc=" + fmt(cdat.columnHeightMm), tx, "TEXT")
            }
        }
        // Bar count and spacing per mark beside the plan, taken from the same values that cut the bars.
        ex.addText(widthMm + 550.0, planY + lengthMm * 0.5, "1: $nW Ø${fmt(barDiaMm)}@${fmt(sp)}", r * 0.7, "TEXT")
        ex.addText(widthMm + 550.0, planY + lengthMm * 0.5 - r * 1.2, "2: $nL Ø${fmt(barDiaMm)}@${fmt(sp)}", r * 0.7, "TEXT")
        callout(ex, "1", -r * 2.6, yb + r * 0.5, coverMm, yb, r)
        // The mark 2 balloon sits at 4.6r, not 2.6r: at 2.6r it landed on the section thickness dimension text
        // (a "500" under a "2" balloon on a 2000 mm footing), which reads as a dimension. 4.6r clears the
        // dimension text box with room to spare and stays well inside the sheet frame.
        callout(ex, "2", widthMm + r * 4.6, yb2 + r * 0.5, widthMm - coverMm - sp, yb2, r)
        // Shapes and schedule. Bars are bent up at both ends with the full available leg.
        val barLenW = widthMm - 2.0 * coverMm
        val barLenL = lengthMm - 2.0 * coverMm
        val pathW = listOf(0.0 to hookLeg, 0.0 to 0.0, barLenW to 0.0, barLenW to hookLeg)
        val pathL = listOf(0.0 to hookLeg, 0.0 to 0.0, barLenL to 0.0, barLenL to hookLeg)
        val cutW = Detailing.cutLength(pathW, barDiaMm)
        val cutL = Detailing.cutLength(pathL, barDiaMm)
        // ECP: a bar longer than the 12 m stock splits with ECP lap splices (segment line printed in the panel); other codes unchanged.
        val wire1 = Detailing.ecpStockWire(code, "1", cutW, barDiaMm, fyMpa, fcuMpa, false)
        val wire2 = Detailing.ecpStockWire(code, "2", cutL, barDiaMm, fyMpa, fcuMpa, false)
        val shapes = ArrayList<BarShape>()
        shapes += BarShape("1", pathW, barDiaMm, sp, nW, cutMm = wire1.first?.totalCutMm ?: cutW, stock = wire1.first, basis = listOfNotNull(wire1.second))
        shapes += BarShape("2", pathL, barDiaMm, sp, nL, cutMm = wire2.first?.totalCutMm ?: cutL, stock = wire2.first, basis = listOfNotNull(wire2.second))
        barShapesPanel(ex, panelLeft, H - 100.0, panelW, H - 100.0, shapes, "BAR SHAPES")
        val anchorNotes = ArrayList<String>()
        val perM = abar * 1000.0 / sp
        val clear = sp - barDiaMm
        val avail1 = (widthMm - colW) / 2.0 - coverMm
        val avail2 = (lengthMm - colD) / 2.0 - coverMm
        if (code.isBlank()) {
            anchorNotes += "DESIGN CODE NOT RECORDED: this drawing carries no code, so it applies no code's lap rule and cites none. The design's code was not carried into this sheet."
        }
        if (code == "ECP") {
            // ECP 203-2025 Eq 4-9: mu_min = 0.225*sqrt(fcu)/fy, >= 1.1/fy, >= 0.15% (fcu <= 30).
            val muMin = maxOf(0.225 * kotlin.math.sqrt(fcuMpa) / fyMpa, 1.1 / fyMpa, 0.0015)
            val dEst = thicknessMm - coverMm - barDiaMm / 2.0
            val reqM = muMin * 1000.0 * dEst
            anchorNotes += "Bottom mesh minimum steel (ECP 203-2025 Eq 4-9): provided ${fmt(perM)} mm2/m against ${fmt(reqM)} mm2/m: " + if (perM >= reqM) "OK" else "BELOW MINIMUM"
            anchorNotes += "Mesh bar fit in one layer: clear spacing ${fmt(clear)} mm against the minimum 25 mm (ECP practice, the design reference): " + if (clear >= 25.0) "OK" else "DOES NOT FIT"
            if (haveMat && colW > 0.0) {
                // ECP 203-2025 Table 4-9: development length in bar diameters, tension.
                // Next lower fcu row is used for intermediate fcu (conservative); the 0.75 hook credit of
                // the table footnote is not taken.
                val ldFactor = when {
                    fyMpa <= 280.0 -> if (fcuMpa <= 20.0) 38.0 else if (fcuMpa <= 25.0) 36.0 else 35.0
                    fyMpa >= 500.0 -> if (fcuMpa <= 25.0) 67.0 else if (fcuMpa <= 30.0) 65.0 else if (fcuMpa <= 35.0) 57.0 else if (fcuMpa <= 40.0) 53.0 else 50.0
                    else -> if (fcuMpa <= 20.0) 60.0 else if (fcuMpa <= 25.0) 55.0 else if (fcuMpa <= 30.0) 50.0 else if (fcuMpa <= 35.0) 45.0 else if (fcuMpa <= 40.0) 42.0 else 40.0
                }
                val ldv = ldFactor * barDiaMm
                anchorNotes += "Anchorage of mark 1 from the column face: required ld ${fmt(ldv)} mm = ${ldFactor.toInt()} db (ECP 203-2025 Table 4-9, deformed bars, no hook credit), available ${fmt(avail1)} mm: " + if (avail1 >= ldv) "OK" else "NOT SATISFIED"
                anchorNotes += "Anchorage of mark 2 from the column face: required ld ${fmt(ldv)} mm = ${ldFactor.toInt()} db (ECP 203-2025 Table 4-9, deformed bars, no hook credit), available ${fmt(avail2)} mm: " + if (avail2 >= ldv) "OK" else "NOT SATISFIED"
            }
        } else if (code == "SBC") {
            val reqM = Detailing.minRatio(if (fyMpa > 0.0) fyMpa else 420.0) * 1000.0 * thicknessMm
            anchorNotes += "Bottom mesh minimum steel (SBC 304-CR-2018 Table 8.6.1.1, applied to two-way isolated footings by 13.3.3.1): provided ${fmt(perM)} mm2/m against ${fmt(reqM)} mm2/m: " + if (perM >= reqM) "OK" else "BELOW MINIMUM"
            val minClear = com.civileg.app.domain.calculations.beam.BeamBarLayout.clearSpacing(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, barDiaMm.toInt())
            anchorNotes += "Mesh bar fit in one layer: clear spacing ${fmt(clear)} mm against the minimum max(25, db, 4/3 agg) = ${fmt(minClear)} mm (SBC 304-CR-2018 25.2.1 mm aggregate assumed): " + if (clear >= minClear) "OK" else "DOES NOT FIT"
            if (haveMat && colW > 0.0) {
                // The strength input is cube strength fcu and no fcu-to-f'c conversion is cited, so ld is not computed and no OK / NOT SATISFIED is printed.
                anchorNotes += "Anchorage of marks 1 and 2 from the column face: required ld NOT COMPUTED (concrete input is cube strength fcu = ${fmt(fcuMpa)} MPa, SBC Table 25.4.2.2 needs f'c); available ${fmt(avail1)} mm and ${fmt(avail2)} mm"
            }
        } else if (code == "ACI") {
            // We hold no ACI print, so nothing here carries a clause number or a figure we cannot verify: the rules are
            // stated in words, the checks are left unassessed, and no SBC table is borrowed to fill the gap.
            anchorNotes += "Bottom mesh minimum steel: ACI 318 requires a minimum area of flexural reinforcement; the ratio is not printed here because we hold no ACI text to verify a value. Provided ${fmt(perM)} mm2/m. No clause cited."
            anchorNotes += "Mesh bar fit in one layer: clear spacing ${fmt(clear)} mm. The minimum clear spacing is not printed here because we hold no ACI text to verify a value, so this is not assessed against a limit. No clause cited."
            if (haveMat && colW > 0.0) {
                anchorNotes += "Anchorage of marks 1 and 2 from the column face: required ld not computed, because we hold no ACI text to verify a value; available ${fmt(avail1)} mm and ${fmt(avail2)} mm. No clause cited."
            }
        }
        if (dowelsOk) {
            val dbC = cdat.barDiaMm
            // No sentence about what we hold or do not hold: on an ECP record that claim would be false, since the ECP
            // print of record is on the shelf. A code we do not cite gets a plain blank.
            val hookCite = if (code == "SBC") "SBC 304-CR-2018 Table 25.3.1" else "clause not cited"
            anchorNotes += "Column dowels ${cdat.barCount} Ø${fmt(dbC)} from the column data, run down to the top of the mesh with a 90 deg hook at the foot, leg " + fmt(hookLegMm) + " mm (12 db, $hookCite)" + (if (hookFits) "" else ": 12 db = ${fmt(12.0 * dbC)} mm does not fit between the dowel and the footing edge, leg drawn shortened") + ". Bend radius not drawn; PRELIMINARY"
            if (lapMm != null) anchorNotes += "Dowel lap above the footing: ls = ${fmt(lapMm)} mm (SBC 304-CR-2018 25.5.5.1(a), compression lap, fy up to 420 MPa)"
            if (code == "ACI") anchorNotes += "Dowel lap above the footing: ACI 318 requires a compression lap; the length is not printed here because we hold no ACI text to verify a value. No clause cited."
            if (haveMat) {
                if (code == "ECP") {
                    val f = when {
                        fyMpa <= 280.0 -> if (fcuMpa <= 20.0) 38.0 else if (fcuMpa <= 25.0) 36.0 else 35.0
                        fyMpa >= 500.0 -> if (fcuMpa <= 25.0) 67.0 else if (fcuMpa <= 30.0) 65.0 else if (fcuMpa <= 35.0) 57.0 else if (fcuMpa <= 40.0) 53.0 else 50.0
                        else -> if (fcuMpa <= 20.0) 60.0 else if (fcuMpa <= 25.0) 55.0 else if (fcuMpa <= 30.0) 50.0 else if (fcuMpa <= 35.0) 45.0 else if (fcuMpa <= 40.0) 42.0 else 40.0
                    }
                    val reqEmb = f * dbC
                    val src = "${f.toInt()} db (ECP 203-2025 Table 4-9, tension value used, conservative for a compression dowel)"
                    anchorNotes += "Dowel embedment in the footing e = ${fmt(embedMm)} mm against required ${fmt(reqEmb)} mm = $src: " + if (embedMm >= reqEmb) "OK" else "NOT SATISFIED"
                } else if (code == "SBC") {
                    // SBC ldc needs f'c; the input is cube strength fcu and no conversion is cited, so it is not computed.
                    anchorNotes += "Dowel embedment in the footing e = ${fmt(embedMm)} mm: required ldc NOT COMPUTED (concrete input is cube strength fcu = ${fmt(fcuMpa)} MPa, SBC 25.4.9.1-2 needs f'c)"
                } else {
                    // No held text for this code: the rule in words, no clause number, no borrowed figure.
                    anchorNotes += "Dowel embedment in the footing e = ${fmt(embedMm)} mm: the code requires a development length for the dowel; it is not printed here because we hold no $code text to verify a value. No clause cited."
                }
            }
        } else {
            anchorNotes += "Column dowels: NOT DEFINED (no column bar data entered). Not drawn."
        }
        anchorNotes += if (tiesOk) "Column ties Ø${fmt(cdat.tieDiaMm)} @ ${fmt(cdat.tieSpacingMm)} mm continue through the footing depth down to the dowel foot (spacing from the column data)" else "Column ties in the footing: NOT DEFINED (no tie data entered). Not drawn."
        anchorNotes += if (cdat.heightDefined) "Column height Hc = ${fmt(cdat.columnHeightMm)} mm (stub on the sheet is drawn broken, not to scale)" else "Column height: NOT DEFINED"
        ex.notes(title, panelLeft + panelW, H, "${fmt(widthMm)} x ${fmt(lengthMm)} x ${fmt(thicknessMm)}", "", (if (codeLabel.isNotBlank()) listOf("DESIGN CODE: $codeLabel (clause numbers on this sheet are those cited in each note)") else emptyList()) + reviewNotes + anchorNotes)
    }

    /**
     * Column bar positions in plan for a rectangle of bar centres (x1,y1)-(x2,y2): 4 corner bars, plus an equal number per face
     * when (count - 4) divides by 4. Any other count has no arrangement defined, so null (nothing is guessed).
     */
    fun columnBarPositions(count: Int, x1: Double, y1: Double, x2: Double, y2: Double): List<Pair<Double, Double>>? {
        if (count < 4 || (count - 4) % 4 != 0) return null
        val k = (count - 4) / 4
        val pts = ArrayList<Pair<Double, Double>>()
        pts += x1 to y1; pts += x2 to y1; pts += x1 to y2; pts += x2 to y2
        for (i in 1..k) {
            val fx = x1 + (x2 - x1) * i / (k + 1)
            val fy = y1 + (y2 - y1) * i / (k + 1)
            pts += fx to y1; pts += fx to y2; pts += x1 to fy; pts += x2 to fy
        }
        return pts
    }


    /** Shear wall elevation: outline with vertical and horizontal reinforcement grid. */
    fun wallElevation(
        title: String,
        widthMm: Double,
        heightMm: Double,
        coverMm: Double,
        verticalBarDiaMm: Double,
        verticalSpacingMm: Double,
        horizontalBarDiaMm: Double,
        horizontalSpacingMm: Double,
        thicknessMm: Double = 0.0,
        summaryLines: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(widthMm, heightMm)
        ex.rect(0.0, 0.0, widthMm, heightMm, "WALLS")
        var x = coverMm
        while (x <= widthMm - coverMm) {
            ex.vLine(x, coverMm, heightMm - coverMm, "REBAR")
            x += verticalSpacingMm.coerceAtLeast(50.0)
        }
        var y = coverMm
        while (y <= heightMm - coverMm) {
            ex.hLine(coverMm, y, widthMm - coverMm, "STIRRUPS")
            y += horizontalSpacingMm.coerceAtLeast(50.0)
        }
        dimensionOutline(ex, widthMm, heightMm)
        ex.notes(
            title,
            widthMm,
            heightMm,
            "VERT Ø${fmt(verticalBarDiaMm)} @ ${fmt(verticalSpacingMm)}",
            "HORZ Ø${fmt(horizontalBarDiaMm)} @ ${fmt(horizontalSpacingMm)}",
            (if (thicknessMm > 0.0) listOf("WALL THICKNESS ${fmt(thicknessMm)} mm") else emptyList()) + summaryLines
        )
    }

    /**
     * Combined footing: longitudinal elevation with two column stubs, and the cross-section to its right.
     * Every bar is the calc's own selection: [longBottomCount] x [barDiaMm] across the width (bottom mat, mark 1), [transCount] x [transDiaMm] along the length
     * (mark 2) and, when the calc found hogging between the columns, [topCount] x [topDiaMm] across the width (top mat, mark 3). The calc gives no cut-off or
     * development length for the top bars, so they are cover to cover with one hook, as CombinedTopBar states, and the sheet gives that length and its source.
     * The old version drew bottom, top and mid mats of one invented diameter and spacing.
     */
    fun combinedFootingSection(
        title: String,
        lengthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        columnWidthMm: Double,
        columnPositionsMm: List<Double>,
        columnStubHeightMm: Double = thicknessMm,
        widthMm: Double = 0.0,
        longBottomCount: Int = 0,
        transCount: Int = 0,
        transDiaMm: Double = barDiaMm,
        topCount: Int = 0,
        topDiaMm: Double = 0.0,
        /** Column size across the footing width; > 0 (with widthMm and the counts) adds the plan view above the elevation. */
        columnDepthMm: Double = 0.0,
        /** Uniform soil pressure (kPa) under the elevation, as on screen; 0 = not drawn. */
        soilPressureKpa: Double = 0.0
    ): DxfDrawable = DxfDrawable { ex ->
        // Top bars: cover to cover + one 90 deg hook (CombinedTopBar: the design reference, ECP 203-2025 Table 4-7).
        val topStraight = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lengthMm, coverMm)
        val topHook = com.civileg.app.domain.calculations.utils.CombinedTopBar.hookMm(topDiaMm, thicknessMm, coverMm)
        val topLenText = fmt(topStraight) + (if (topHook > 0.0) " + " + fmt(topHook) + " HOOK" else ", HOOK NOT INCLUDED")
        val hasPlan = widthMm > 0.0 && longBottomCount > 0 && columnDepthMm > 0.0
        val planY0 = thicknessMm + columnStubHeightMm + maxOf(lengthMm * 0.12, 600.0)
        val sheetH = if (hasPlan) planY0 + widthMm else thicknessMm + columnStubHeightMm
        ex.sheetFrame(lengthMm, sheetH)
        ex.rect(0.0, 0.0, lengthMm, thicknessMm, "FOOTINGS")
        columnPositionsMm.forEach { c ->
            ex.rect(c - columnWidthMm / 2.0, thicknessMm, columnWidthMm, columnStubHeightMm, "COLUMNS")
        }
        // Soil under the elevation, hatched as on screen. The pressure diagram sits under the soil.
        val rSoil = (minOf(lengthMm, thicknessMm) / 6.0).coerceIn(50.0, 140.0)
        hatchBand(ex, -0.25 * rSoil, -0.5 * rSoil, lengthMm + 0.5 * rSoil, 0.5 * rSoil, 0.2 * rSoil, "FOOTINGS")
        if (soilPressureKpa > 0.0) {
            // Sits under the outline dimension line and its text, above the notes block that notes() lays out.
            val dimOff = (minOf(lengthMm, thicknessMm + columnStubHeightMm) * 0.22).coerceIn(30.0, 180.0)
            val py0 = -(dimOff + 0.25 * rSoil)
            val pd = 0.5 * rSoil
            ex.rect(0.0, py0 - pd, lengthMm, pd, "TEXT")
            for (i in 0..8) {
                val ax = i * lengthMm / 8.0
                ex.addPolyline(listOf(ax to py0, ax to py0 - pd, (ax - 0.1 * rSoil) to (py0 - pd + 0.15 * rSoil)), "TEXT", closed = false)
                ex.addPolyline(listOf(ax to py0 - pd, (ax + 0.1 * rSoil) to (py0 - pd + 0.15 * rSoil)), "TEXT", closed = false)
            }
            // Label right of the diagram, clear of the arrows; the cross-section starts at sectionX.
            val qth = (0.35 * rSoil).coerceIn(30.0, 90.0).coerceAtMost(0.4 * pd)
            ex.addText(lengthMm + 0.15 * rSoil, py0 - pd / 2.0 - qth / 3.0, "q = ${fmt(soilPressureKpa)} kPa UNIFORM", qth, "TEXT")
        }
        val barY = coverMm + barDiaMm / 2.0
        val hasCounts = widthMm > 0.0 && longBottomCount > 0
        val sectionX = if (hasCounts) lengthMm + maxOf(lengthMm * 0.15, 600.0) else 0.0
        // Elevation: mark 1 shows as one bottom line over the length (its count is across the width, see the cross-section), mark 2 as the engine's count along the length.
        ex.hLine(coverMm, barY, lengthMm - coverMm, "REBAR")
        if (hasCounts && transCount > 0) {
            val y = coverMm + barDiaMm + transDiaMm / 2.0
            val step = if (transCount > 1) (lengthMm - 2 * coverMm) / (transCount - 1) else 0.0
            for (i in 0 until transCount) ex.rebar(if (transCount > 1) coverMm + i * step else lengthMm / 2.0, y, transDiaMm)
        } else if (!hasCounts) {
            var x = coverMm
            while (x <= lengthMm - coverMm) { ex.rebar(x, barY, barDiaMm); x += barSpacingMm.coerceAtLeast(50.0) }
        }
        val th = (maxOf(lengthMm, thicknessMm * 1.2) / 95.0).coerceIn(15.0, 150.0)
        if (hasCounts) {
            // Cross-section A-A at the right: width x thickness with the engine's bottom and top mats.
            ex.rect(sectionX, 0.0, widthMm, thicknessMm, "FOOTINGS")
            val span = widthMm - 2 * coverMm
            for (i in 0 until longBottomCount) {
                val x = if (longBottomCount > 1) sectionX + coverMm + i * span / (longBottomCount - 1) else sectionX + widthMm / 2.0
                ex.rebar(x, barY, barDiaMm)
            }
            if (topCount > 0 && topDiaMm > 0.0) {
                for (i in 0 until topCount) {
                    val x = if (topCount > 1) sectionX + coverMm + i * span / (topCount - 1) else sectionX + widthMm / 2.0
                    ex.rebar(x, thicknessMm - coverMm - topDiaMm / 2.0, topDiaMm, "REBAR")
                }
            }
            ex.addText(sectionX, thicknessMm + th * 1.5, "SECTION A-A", th * 1.1, "TEXT")
        }
        if (hasPlan) {
            // Plan: footing outline, both columns, bottom mat longitudinal bars (mark 1), transverse bars (mark 2) and the top mat (mark 3, dashed by label).
            ex.rect(0.0, planY0, lengthMm, widthMm, "FOOTINGS")
            columnPositionsMm.forEach { c ->
                ex.rect(c - columnWidthMm / 2.0, planY0 + (widthMm - columnDepthMm) / 2.0, columnWidthMm, columnDepthMm, "COLUMNS")
            }
            val spanY = widthMm - 2 * coverMm
            for (i in 0 until longBottomCount) {
                val y = if (longBottomCount > 1) planY0 + coverMm + i * spanY / (longBottomCount - 1) else planY0 + widthMm / 2.0
                ex.hLine(coverMm, y, lengthMm - coverMm, "REBAR")
            }
            if (transCount > 0) {
                val step = if (transCount > 1) (lengthMm - 2 * coverMm) / (transCount - 1) else 0.0
                for (i in 0 until transCount) {
                    val x = if (transCount > 1) coverMm + i * step else lengthMm / 2.0
                    ex.vLine(x, planY0 + coverMm, planY0 + widthMm - coverMm, "REBAR")
                }
            }
            if (topCount > 0 && topDiaMm > 0.0) {
                for (i in 0 until topCount) {
                    val y = if (topCount > 1) planY0 + coverMm + i * spanY / (topCount - 1) else planY0 + widthMm / 2.0
                    ex.hLine(coverMm, y, lengthMm - coverMm, "STIRRUPS")
                }
                ex.addText(0.0, planY0 - th * 2.0, "TOP MAT (MARK 3): $topCount x D${fmt(topDiaMm)}, SHOWN ON LAYER STIRRUPS", th, "TEXT")
            }
            ex.addText(0.0, planY0 + widthMm + th * 1.5, "PLAN", th * 1.1, "TEXT")
        }
        dimensionOutline(ex, lengthMm, sheetH)
        // Mark notes go through notes() so they wrap to the sheet and the border drops clear of them;
        // drawn loose at the section they ran into the title block.
        val markNotes = ArrayList<String>(5)
        if (hasCounts) {
            markNotes += "1 BOTTOM LONG. $longBottomCount x D${fmt(barDiaMm)}"
            if (transCount > 0) markNotes += "2 TRANS. BOTTOM $transCount x D${fmt(transDiaMm)}"
            if (topCount > 0) {
                markNotes += "3 TOP LONG. $topCount x D${fmt(topDiaMm)}, L = $topLenText MM"
                markNotes += "(COVER TO COVER, ONE HOOK: DESIGN REFERENCE, ECP 203-2025 T4-7)"
                markNotes += "CUT LENGTH EXCLUDES THE BEND ARC: NOT A FABRICATION LENGTH"
            }
        }
        ex.notes(
            title,
            if (hasCounts) sectionX + widthMm else lengthMm,
            sheetH,
            // Kept short on purpose: the cut-length tail lives in the notes block, and a long
            // subtitle can reach the DATE cell of the title block.
            if (hasCounts) "BOTTOM $longBottomCount x D${fmt(barDiaMm)}" + (if (topCount > 0) ", TOP $topCount x D${fmt(topDiaMm)}" else "") else "MAIN D${fmt(barDiaMm)} @ ${fmt(barSpacingMm)} mm",
            "L=${fmt(lengthMm)} mm",
            markNotes
        )
    }

    /** One strip band of a raft: tag, position across the raft, width, and the calc's bars of the bottom and top mats. */
    data class RaftBand(val tag: String, val alongX: Boolean, val startMm: Double, val widthMm: Double, val bottom: SheetBar, val top: SheetBar)

    /**
     * Raft detailing sheet: plan with every band's bottom bars at their true spacing, circled bar marks tied to the schedule,
     * dimensioned column positions in both directions, a section along the first X band and one along the first Y band, and a
     * REINFORCEMENT DETAILING panel (shapes, cut lengths, schedule). Every number comes from the calc result.
     */
    fun raftSheet(
        title: String,
        widthMm: Double,
        lengthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        columns: List<Triple<Double, Double, Pair<Double, Double>>>, // x, y, (width along x, depth along y)
        bands: List<RaftBand>,
        notes: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        require(widthMm > 0 && lengthMm > 0 && thicknessMm > 0)
        val th = (maxOf(widthMm, lengthMm) / 95.0).coerceIn(30.0, 150.0)
        val stub = 600.0
        val xBands = bands.filter { it.alongX }
        val yBands = bands.filter { !it.alongX }
        // Mark numbers: X bands first (bottom, top), then Y bands (bottom, top); the schedule uses the same numbers.
        val markOf = HashMap<String, Int>()
        var nextMark = 1
        (xBands + yBands).forEach { b -> markOf[b.tag + "B"] = nextMark++; markOf[b.tag + "T"] = nextMark++ }
        val secXY = lengthMm + th * 8.0
        val secYY = secXY + thicknessMm + stub + th * 6.0
        val panelLeft = widthMm + th * 4.0
        val panelW = (maxOf(widthMm, lengthMm) * 0.35).coerceIn(1800.0, 4200.0)
        val sheetH = secYY + thicknessMm + stub + th * 5.0
        val sheetW = panelLeft + panelW
        ex.sheetFrame(sheetW, sheetH)

        // SECTION along the first X band: its bars run with the section; the Y bands' bottom bars cross it as dots (inner layer).
        xBands.firstOrNull()?.let { xb ->
            ex.addText(0.0, secXY + thicknessMm + stub + th * 1.5, "SECTION ${xb.tag} (ALONG X)", th * 1.1, "TEXT")
            ex.rect(0.0, secXY, widthMm, thicknessMm, "FOOTINGS")
            columns.filter { it.second >= xb.startMm && it.second <= xb.startMm + xb.widthMm }.forEach { c ->
                ex.rect(c.first - c.third.first / 2.0, secXY + thicknessMm, c.third.first, stub, "COLUMNS")
            }
            val yb = secXY + coverMm
            val yt = secXY + thicknessMm - coverMm
            ex.hLine(coverMm, yb, widthMm - coverMm, "REBAR")
            ex.hLine(coverMm, yt, widthMm - coverMm, "REBAR")
            barMark(ex, coverMm + th * 1.2, yb + th * 1.1, markOf[xb.tag + "B"].toString(), th)
            barMark(ex, coverMm + th * 1.2, yt - th * 0.2, markOf[xb.tag + "T"].toString(), th)
            yBands.forEach { cb ->
                val gap = if (cb.bottom.count > 1) (cb.widthMm - 2 * coverMm) / (cb.bottom.count - 1) else 0.0
                var i = 0
                while (i < cb.bottom.count) {
                    ex.rebar(cb.startMm + coverMm + i * gap, yb + (xb.bottom.diaMm + cb.bottom.diaMm) / 2.0, cb.bottom.diaMm)
                    i += thinStep(cb.bottom.count)
                }
            }
            ex.addDimensionV(secXY, secXY + thicknessMm, widthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0)
        }

        // SECTION along the first Y band, mirrored.
        yBands.firstOrNull()?.let { yb ->
            ex.addText(0.0, secYY + thicknessMm + stub + th * 1.5, "SECTION ${yb.tag} (ALONG Y)", th * 1.1, "TEXT")
            ex.rect(0.0, secYY, lengthMm, thicknessMm, "FOOTINGS")
            columns.filter { it.first >= yb.startMm && it.first <= yb.startMm + yb.widthMm }.forEach { c ->
                ex.rect(c.second - c.third.second / 2.0, secYY + thicknessMm, c.third.second, stub, "COLUMNS")
            }
            val bb = secYY + coverMm
            val tt = secYY + thicknessMm - coverMm
            ex.hLine(coverMm, bb, lengthMm - coverMm, "REBAR")
            ex.hLine(coverMm, tt, lengthMm - coverMm, "REBAR")
            barMark(ex, coverMm + th * 1.2, bb + th * 1.1, markOf[yb.tag + "B"].toString(), th)
            barMark(ex, coverMm + th * 1.2, tt - th * 0.2, markOf[yb.tag + "T"].toString(), th)
            xBands.forEach { cb ->
                val gap = if (cb.bottom.count > 1) (cb.widthMm - 2 * coverMm) / (cb.bottom.count - 1) else 0.0
                var i = 0
                while (i < cb.bottom.count) {
                    ex.rebar(cb.startMm + coverMm + i * gap, bb + (yb.bottom.diaMm + cb.bottom.diaMm) / 2.0, cb.bottom.diaMm)
                    i += thinStep(cb.bottom.count)
                }
            }
            ex.addDimensionV(secYY, secYY + thicknessMm, lengthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0)
        }

        // PLAN: outline, cover, band delimiter lines, numbered columns, bottom bars at true spacing with marks and callouts.
        ex.rect(0.0, 0.0, widthMm, lengthMm, "FOOTINGS")
        ex.rect(coverMm, coverMm, widthMm - 2 * coverMm, lengthMm - 2 * coverMm, "REBAR")
        xBands.forEach { b -> if (b.startMm > 0.0) ex.hLine(0.0, b.startMm, widthMm, "AXES") }
        yBands.forEach { b -> if (b.startMm > 0.0) ex.vLine(b.startMm, 0.0, lengthMm, "AXES") }
        columns.forEachIndexed { i, c ->
            ex.rect(c.first - c.third.first / 2.0, c.second - c.third.second / 2.0, c.third.first, c.third.second, "COLUMNS")
            ex.addText(c.first + c.third.first / 2.0 + th * 0.3, c.second - th * 0.4, "C${i + 1}", th * 0.9, "TEXT")
        }
        xBands.forEach { b ->
            val gap = if (b.bottom.count > 1) (b.widthMm - 2 * coverMm) / (b.bottom.count - 1) else 0.0
            var i = 0
            while (i < b.bottom.count) {
                ex.hLine(coverMm, b.startMm + coverMm + i * gap, widthMm - coverMm, "REBAR")
                i += thinStep(b.bottom.count)
            }
            barMark(ex, coverMm + th * 1.2, b.startMm + coverMm + th * 1.1, markOf[b.tag + "B"].toString(), th)
            ex.addText(coverMm + th * 2.8, b.startMm + coverMm + th * 0.3, "${b.tag} BOTTOM ${barCallout(b.bottom)}", th * 0.8, "TEXT")
        }
        yBands.forEach { b ->
            val gap = if (b.bottom.count > 1) (b.widthMm - 2 * coverMm) / (b.bottom.count - 1) else 0.0
            var i = 0
            while (i < b.bottom.count) {
                ex.vLine(b.startMm + coverMm + i * gap, coverMm, lengthMm - coverMm, "REBAR")
                i += thinStep(b.bottom.count)
            }
            barMark(ex, b.startMm + b.widthMm - coverMm - th * 1.2, lengthMm - coverMm - th * 0.4, markOf[b.tag + "B"].toString(), th)
            ex.addText(b.startMm + coverMm + th * 0.3, lengthMm - coverMm - th * 1.6, "${b.tag} BOTTOM ${barCallout(b.bottom)}", th * 0.8, "TEXT")
        }
        // Column position chain dimensions in both directions.
        if (columns.isNotEmpty()) {
            val xs = (listOf(0.0) + columns.map { it.first }.sorted().distinct() + listOf(widthMm)).distinct()
            for (i in 0 until xs.size - 1)
                ex.addDimensionH(xs[i], xs[i + 1], lengthMm + th * 3.0, fmt(xs[i + 1] - xs[i]), offset = th * 2.0)
            val ys = (listOf(0.0) + columns.map { it.second }.sorted().distinct() + listOf(lengthMm)).distinct()
            val dim = (minOf(widthMm, lengthMm) * 0.22).coerceIn(30.0, 180.0)
            for (i in 0 until ys.size - 1)
                ex.addDimensionV(ys[i], ys[i + 1], -dim - th * 4.0, fmt(ys[i + 1] - ys[i]), offset = th * 2.0)
        }
        dimensionOutline(ex, widthMm, lengthMm)

        // REINFORCEMENT DETAILING: straight bars cover to cover, cut lengths as scheduled.
        val xLen = widthMm - 2 * coverMm
        val yLen = lengthMm - 2 * coverMm
        val shapes = ArrayList<BarShape>()
        xBands.forEach { b ->
            shapes += BarShape(mark = markOf[b.tag + "B"].toString(), path = listOf(0.0 to 0.0, xLen to 0.0), diameterMm = b.bottom.diaMm, spacingMm = b.bottom.spacingMm, count = b.bottom.count)
            shapes += BarShape(mark = markOf[b.tag + "T"].toString(), path = listOf(0.0 to 0.0, xLen to 0.0), diameterMm = b.top.diaMm, spacingMm = b.top.spacingMm, count = b.top.count)
        }
        yBands.forEach { b ->
            shapes += BarShape(mark = markOf[b.tag + "B"].toString(), path = listOf(0.0 to 0.0, yLen to 0.0), diameterMm = b.bottom.diaMm, spacingMm = b.bottom.spacingMm, count = b.bottom.count)
            shapes += BarShape(mark = markOf[b.tag + "T"].toString(), path = listOf(0.0 to 0.0, yLen to 0.0), diameterMm = b.top.diaMm, spacingMm = b.top.spacingMm, count = b.top.count)
        }
        barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes.filter { it.count > 0 && it.diameterMm > 0.0 }, "REINFORCEMENT DETAILING")
        // The plan outline dimension hangs below y = 0 with its arrow ticks; the notes start below that band.
        ex.notes(title, widthMm, sheetH, "${fmt(widthMm)} x ${fmt(lengthMm)} x ${fmt(thicknessMm)} mm", "COVER ${fmt(coverMm)} mm", notes, topGap = (minOf(widthMm, lengthMm) * 0.22).coerceIn(30.0, 180.0))
    }

    /**
     * Strip footing: plan (length along x, width along y) with the columns and the wall line, and a section along the strip above it with
     * the calc's longitudinal bars. Transverse bars are printed as text. Every number comes from the calc result.
     */
    /** One bar layer of a strip sheet: the calc's own selection. [spacingMm] 0 = bars spread evenly across the band. */
    data class SheetBar(val diaMm: Double, val count: Int, val spacingMm: Double)

    /**
     * Strip footing sheet: plan with the bottom and transverse bars at their true spacing with callouts and numbered
     * marks, dimensioned column positions, a longitudinal section, a transverse SECTION A-A, and a REINFORCEMENT
     * DETAILING block (straight bars, cover to cover). Every diameter, count, spacing and cut length is the calc result.
     */
    fun stripSheet(
        title: String,
        lengthMm: Double,
        widthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        columns: List<Triple<Double, Double, Double>>, // x centre, width along strip, depth across strip
        wallThicknessMm: Double?,
        bottomBar: SheetBar,
        topBar: SheetBar,
        transverseBar: SheetBar,
        notes: List<String>,
        /** Steel yield in MPa; with [fcuMpa] and code = "ECP" the schedule splits bars over the 12 m stock with ECP lap splices. */
        fyMpa: Double = 0.0,
        /** Cube strength fcu in MPa (ECP pages). */
        fcuMpa: Double = 0.0,
        /** The code this element was designed under, from the design record; required, never inferred, "" = not recorded. "ECP" + [fyMpa] > 0 + [fcuMpa] > 0 engages the ECP stock-split laps. */
        code: String
    ): DxfDrawable = DxfDrawable { ex ->
        require(lengthMm > 0 && widthMm > 0 && thicknessMm > 0)
        // An ECP sheet without the real fy/fcu would silently skip the stock-split laps: refuse, never draw it quietly.
        require(code != "ECP" || (fyMpa > 0.0 && fcuMpa > 0.0)) {
            "fyMpa/fcuMpa: an ECP strip sheet needs the design yield and cube strength (got fy ${fyMpa.toInt()} MPa, fcu ${fcuMpa.toInt()} MPa); the ECP stock-split laps cannot be drawn without them"
        }
        val th = (lengthMm / 95.0).coerceIn(30.0, 150.0)
        val stub = 600.0
        val secY = widthMm + th * 8.0
        val transY = secY + thicknessMm + stub + th * 6.0
        val panelLeft = lengthMm + th * 4.0
        val panelW = (lengthMm * 0.35).coerceIn(1800.0, 4200.0)
        val sheetH = transY + thicknessMm + stub + th * 5.0
        val sheetW = panelLeft + panelW
        val yb = secY + coverMm
        val yt = secY + thicknessMm - coverMm

        // SECTION ALONG THE STRIP: longitudinal bars run with the section (marks 1 bottom, 2 top), transverse bars show as dots (mark 3).
        ex.addText(0.0, secY + thicknessMm + stub + th * 1.5, "SECTION ALONG THE STRIP", th * 1.1, "TEXT")
        ex.rect(0.0, secY, lengthMm, thicknessMm, "FOOTINGS")
        columns.forEach { (cx, cw, _) -> ex.rect(cx - cw / 2.0, secY + thicknessMm, cw, stub, "COLUMNS") }
        if (wallThicknessMm != null) ex.addText(th, secY + thicknessMm + th * 0.4, "WALL ${fmt(wallThicknessMm)} MM ALONG THE WHOLE LENGTH", th * 0.8, "TEXT")
        ex.hLine(coverMm, yb, lengthMm - coverMm, "REBAR")
        ex.hLine(coverMm, yt, lengthMm - coverMm, "REBAR")
        barMark(ex, coverMm + th * 1.2, yb + th * 1.1, "1", th)
        barMark(ex, coverMm + th * 1.2, yt - th * 0.2, "2", th)
        run {
            val gap = if (transverseBar.count > 1) (lengthMm - 2 * coverMm) / (transverseBar.count - 1) else 0.0
            var i = 0
            while (i < transverseBar.count) {
                ex.rebar(coverMm + i * gap, yb + transverseBar.diaMm, transverseBar.diaMm)
                i += thinStep(transverseBar.count)
            }
        }
        barMark(ex, lengthMm - coverMm - th * 1.2, yb + th * 1.1, "3", th)
        ex.addDimensionV(secY, secY + thicknessMm, lengthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0)

        // SECTION A-A (transverse): transverse bars run with the section (mark 3), longitudinal bars show as dots (marks 1, 2).
        ex.addText(0.0, transY + thicknessMm + stub + th * 1.5, "SECTION A-A", th * 1.1, "TEXT")
        ex.rect(0.0, transY, widthMm, thicknessMm, "FOOTINGS")
        if (wallThicknessMm != null) ex.rect(widthMm / 2.0 - wallThicknessMm / 2.0, transY + thicknessMm, wallThicknessMm, stub, "WALLS")
        else columns.minByOrNull { it.first }?.let { (_, _, cd) -> ex.rect(widthMm / 2.0 - cd / 2.0, transY + thicknessMm, cd, stub, "COLUMNS") }
        val ayb = transY + coverMm
        val ayt = transY + thicknessMm - coverMm
        ex.hLine(coverMm, ayb, widthMm - coverMm, "REBAR")
        barMark(ex, widthMm - coverMm - th * 1.2, ayb + th * 1.1, "3", th)
        listOf(bottomBar to ayb, topBar to ayt).forEachIndexed { layer, (bar, y) ->
            val gap = if (bar.count > 1) (widthMm - 2 * coverMm) / (bar.count - 1) else 0.0
            var i = 0
            while (i < bar.count) {
                ex.rebar(coverMm + i * gap, y, bar.diaMm)
                i += thinStep(bar.count)
            }
            barMark(ex, coverMm + th * 1.2, y + th * 0.9, if (layer == 0) "1" else "2", th)
        }
        ex.addDimensionH(0.0, widthMm, transY - th * 3.0, fmt(widthMm), offset = th * 2.0)
        ex.addDimensionV(transY, transY + thicknessMm, widthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0)

        // PLAN: bottom longitudinal bars and transverse bars at their true spacing, column chain dims above.
        ex.rect(0.0, 0.0, lengthMm, widthMm, "FOOTINGS")
        if (wallThicknessMm != null) ex.rect(0.0, widthMm / 2.0 - wallThicknessMm / 2.0, lengthMm, wallThicknessMm, "WALLS")
        columns.forEachIndexed { i, c ->
            val (cx, cw, cd) = c
            ex.rect(cx - cw / 2.0, widthMm / 2.0 - cd / 2.0, cw, cd, "COLUMNS")
            ex.addText(cx - th * 0.6, widthMm / 2.0 + cd / 2.0 + th * 0.4, "C${i + 1}", th * 0.9, "TEXT")
        }
        run {
            val gap = if (bottomBar.count > 1) (widthMm - 2 * coverMm) / (bottomBar.count - 1) else 0.0
            var i = 0
            while (i < bottomBar.count) {
                ex.hLine(coverMm, coverMm + i * gap, lengthMm - coverMm, "REBAR")
                i += thinStep(bottomBar.count)
            }
            val tGap = if (transverseBar.count > 1) (lengthMm - 2 * coverMm) / (transverseBar.count - 1) else 0.0
            var j = 0
            while (j < transverseBar.count) {
                ex.vLine(coverMm + j * tGap, coverMm, widthMm - coverMm, "REBAR")
                j += thinStep(transverseBar.count)
            }
        }
        barMark(ex, coverMm + th * 1.2, coverMm + th * 1.1, "1", th)
        ex.addText(coverMm + th * 2.8, coverMm + th * 0.3, "BOTTOM BARS ${barCallout(bottomBar)}", th * 0.8, "TEXT")
        barMark(ex, lengthMm - coverMm - th * 1.2, widthMm - coverMm - th * 0.4, "3", th)
        ex.addText(coverMm + th * 2.8, widthMm - coverMm - th * 1.2, "TRANSVERSE BARS ${barCallout(transverseBar)}", th * 0.8, "TEXT")
        if (columns.isNotEmpty()) {
            val pts = listOf(0.0) + columns.sortedBy { it.first }.map { it.first } + listOf(lengthMm)
            for (i in 0 until pts.size - 1)
                ex.addDimensionH(pts[i], pts[i + 1], widthMm + th * 3.0, fmt(pts[i + 1] - pts[i]), offset = th * 2.0)
        }
        dimensionOutline(ex, lengthMm, widthMm)

        // REINFORCEMENT DETAILING: straight bars cover to cover, cut lengths as scheduled.
        val longLen = lengthMm - 2 * coverMm
        val transLen = widthMm - 2 * coverMm
        // ECP: a bar longer than the 12 m stock splits with ECP lap splices (segment line printed in the panel); other codes unchanged.
        val wire1 = Detailing.ecpStockWire(code, "1", longLen, bottomBar.diaMm, fyMpa, fcuMpa, false)
        val wire2 = Detailing.ecpStockWire(code, "2", longLen, topBar.diaMm, fyMpa, fcuMpa, false)
        val wire3 = Detailing.ecpStockWire(code, "3", transLen, transverseBar.diaMm, fyMpa, fcuMpa, false)
        val shapes = listOf(
            BarShape(mark = "1", path = listOf(0.0 to 0.0, longLen to 0.0), diameterMm = bottomBar.diaMm, spacingMm = bottomBar.spacingMm, count = bottomBar.count, cutMm = wire1.first?.totalCutMm ?: 0.0, stock = wire1.first, basis = listOfNotNull(wire1.second)),
            BarShape(mark = "2", path = listOf(0.0 to 0.0, longLen to 0.0), diameterMm = topBar.diaMm, spacingMm = topBar.spacingMm, count = topBar.count, cutMm = wire2.first?.totalCutMm ?: 0.0, stock = wire2.first, basis = listOfNotNull(wire2.second)),
            BarShape(mark = "3", path = listOf(0.0 to 0.0, transLen to 0.0), diameterMm = transverseBar.diaMm, spacingMm = transverseBar.spacingMm, count = transverseBar.count, cutMm = wire3.first?.totalCutMm ?: 0.0, stock = wire3.first, basis = listOfNotNull(wire3.second))
        ).filter { it.count > 0 && it.diameterMm > 0.0 }
        barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes, "REINFORCEMENT DETAILING")
        // The office letter T names the bar type, not its strength, so the yield the design used is printed here.
        val gradeNotes = if (fyMpa > 0.0) notes + "STEEL fy = ${fmt(fyMpa)} MPa. THE BAR MARK LETTER T IS THE OFFICE'S LETTER FOR A DEFORMED HIGH-GRADE BAR, NOT ITS YIELD." else notes
        ex.notes(title, sheetW, sheetH, "${fmt(lengthMm)} x ${fmt(widthMm)} x ${fmt(thicknessMm)} mm", "COVER ${fmt(coverMm)} mm", gradeNotes)
    }

    /** Greedy word wrap to [maxChars] per line (a word is never split). */
    private fun wrapToWidth(line: String, maxChars: Int): List<String> {
        val out = ArrayList<String>()
        var cur = ""
        line.split(' ').forEach { w ->
            if (cur.isNotEmpty() && cur.length + 1 + w.length > maxChars) { out.add(cur); cur = w }
            else cur = if (cur.isEmpty()) w else "$cur $w"
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    /** Circled bar mark tying a drawn bar to the detailing schedule. */
    private fun barMark(ex: DxfExporter, x: Double, y: Double, mark: String, th: Double) {
        ex.addCircle(x, y, th * 0.9, "TEXT")
        ex.addText(x - th * 0.32 * mark.length, y - th * 0.32, mark, th * 0.65, "TEXT")
    }

    /** Draw at most about 80 bars: dense layers are thinned evenly across the same extent. */
    private fun thinStep(count: Int): Int = if (count <= 80) 1 else (count + 79) / 80

    /**
     * Bar callout in the office's bar-mark grammar ([BarMarkGrammar]): `<count> <T><dia>-<spacing>`.
     *
     * The letter is the office's T for a deformed high-grade bar ([BarMarkGrammar.HIGH_YIELD]); the design yield is
     * printed in the sheet's notes, not carried by this letter. These callouts sit beside a circled mark number and
     * carry no mark of their own, so the mark slot is left out rather than filled with a number this sheet does not
     * own.
     */
    private fun barCallout(b: SheetBar): String {
        val dia = Math.round(b.diaMm).toInt()
        return if (b.spacingMm > 0.0) BarMarkGrammar.format(null, BarMarkGrammar.HIGH_YIELD, dia, null, fmt(b.spacingMm))
        else BarMarkGrammar.format(b.count, BarMarkGrammar.HIGH_YIELD, dia, null, null)
    }

    /** Pile elevation: shaft outline, vertical bars and ties. */
    fun pileElevation(
        title: String,
        lengthMm: Double,
        diameterMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val topY = drawPileElevationBody(ex, lengthMm, diameterMm, coverMm, mainBarDiaMm, mainBarCount, tieDiaMm, tieSpacingMm)
        ex.sheetFrame(lengthMm, diameterMm)
        val th = (lengthMm / 95.0).coerceIn(20.0, 150.0)
        ex.notes(title, lengthMm, topY + th * 3.0, "Ø${fmt(diameterMm)} x ${fmt(lengthMm)} mm", "", notes)
    }

    /** Pile elevation (lying down) with the x4 cross-section above it. Returns the top y of the section circle. */
    private fun drawPileElevationBody(
        ex: DxfExporter,
        lengthMm: Double,
        diameterMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double
    ): Double {
        // Elevation is drawn lying down (length along x) so the sheet is wide and the text stays readable; the x4 section sits above it.
        val L = lengthMm
        val D = diameterMm
        ex.rect(0.0, 0.0, L, D, "FOOTINGS")
        val r = D / 2.0 - coverMm - tieDiaMm - mainBarDiaMm / 2.0
        val cy = D / 2.0
        // Bars sit on a circle, so in elevation they project at cy + r cos(theta), not on a square.
        val angles = (0 until mainBarCount.coerceAtLeast(0)).map { 2.0 * Math.PI * it / mainBarCount }
        angles.forEach { a -> ex.hLine(coverMm, cy + r * Math.cos(a), L - coverMm, "REBAR") }
        var x = coverMm
        while (x <= L - coverMm) {
            ex.vLine(x, coverMm, D - coverMm, "STIRRUPS")
            x += tieSpacingMm.coerceAtLeast(50.0)
        }
        val th = (L / 95.0).coerceIn(20.0, 150.0)
        val k = 4.0
        val sd = D * k
        val sx = sd / 2.0 + th * 2.0
        val sy = D + th * 8.0 + sd / 2.0
        ex.addText(sx - sd / 2.0, sy + sd / 2.0 + th * 1.5, "SECTION A-A (SCALE x4 OF THE ELEVATION)", th * 1.1, "TEXT")
        ex.addCircle(sx, sy, sd / 2.0, "FOOTINGS")
        ex.addCircle(sx, sy, (D / 2.0 - coverMm - tieDiaMm / 2.0) * k, "STIRRUPS")
        angles.forEach { a -> ex.rebar(sx + r * k * Math.sin(a), sy + r * k * Math.cos(a), mainBarDiaMm * k) }
        ex.addDimensionH(sx - sd / 2.0, sx + sd / 2.0, sy - sd / 2.0 - th * 2.5, fmt(D), offset = th * 2.0)
        val tx = sx + sd / 2.0 + th * 4.0
        ex.addText(tx, sy + th * 2.0, "$mainBarCount Ø${fmt(mainBarDiaMm)} MAIN BARS", th * 1.1, "TEXT")
        ex.addText(tx, sy, "TIES Ø${fmt(tieDiaMm)} @ ${fmt(tieSpacingMm)}", th * 1.1, "TEXT")
        ex.addText(tx, sy - th * 2.0, "COVER ${fmt(coverMm)} mm TO TIES", th * 1.1, "TEXT")
        dimensionOutline(ex, L, D)
        return sy + sd / 2.0
    }

    /**
     * Pile cap sheet: the cap plan the on-screen drawing shows (cap outline, the pile grid at the
     * calc pattern, column outline, cap dimensions and pile spacing) over the pile elevation.
     * Cap reinforcement summary is the calc's own flexural reinforcement.
     */
    fun pileCapSheet(
        title: String,
        capWidthMm: Double,
        capLengthMm: Double,
        capThicknessMm: Double,
        pileDiameterMm: Double,
        pattern: String,
        numberOfPiles: Int,
        pileSpacingMm: Double,
        columnWidthMm: Double,
        columnLengthMm: Double,
        capBars: Int,
        capBarDiaMm: Double,
        capBarSpacingMm: Double,
        pileLengthMm: Double,
        coverMm: Double,
        mainBarDiaMm: Double,
        mainBarCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        // Same pattern parse as the on-screen drawing.
        val parts = pattern.lowercase().split("x")
        val (nCols, nRows) = try {
            if (parts.size == 2) Pair(parts[0].trim().toInt().coerceAtLeast(1), parts[1].trim().toInt().coerceAtLeast(1))
            else when {
                numberOfPiles <= 1 -> Pair(1, 1)
                numberOfPiles <= 4 -> Pair(2, 2)
                numberOfPiles <= 6 -> Pair(3, 2)
                numberOfPiles <= 9 -> Pair(3, 3)
                else -> Pair(4, 4)
            }
        } catch (_: Exception) { Pair(2, 2) }
        val th = (pileLengthMm / 95.0).coerceIn(20.0, 150.0)
        val elevTop = drawPileElevationBody(ex, pileLengthMm, pileDiameterMm, coverMm, mainBarDiaMm, mainBarCount, tieDiaMm, tieSpacingMm)
        val planY = elevTop + th * 8.0
        // Cap plan: outline, pile circles with cross marks on the grid, column outline, dimensions.
        ex.addText(0.0, planY + capWidthMm + th * 6.5, "CAP PLAN", th * 1.1, "TEXT")
        ex.rect(0.0, planY, capLengthMm, capWidthMm, "FOOTINGS")
        for (r in 0 until nRows) {
            for (c in 0 until nCols) {
                val px = if (nCols > 1) capLengthMm * (c + 0.5) / nCols else capLengthMm / 2.0
                val py = planY + (if (nRows > 1) capWidthMm * (r + 0.5) / nRows else capWidthMm / 2.0)
                ex.addCircle(px, py, pileDiameterMm / 2.0, "FOOTINGS")
                val cd = pileDiameterMm * 0.3
                ex.addLine2D(px - cd, py - cd, px + cd, py + cd, "FOOTINGS")
                ex.addLine2D(px - cd, py + cd, px + cd, py - cd, "FOOTINGS")
            }
        }
        ex.rect((capLengthMm - columnLengthMm) / 2.0, planY + (capWidthMm - columnWidthMm) / 2.0, columnLengthMm, columnWidthMm, "COLUMNS")
        ex.addDimensionH(0.0, capLengthMm, planY + capWidthMm + th * 2.0, fmt(capLengthMm), offset = th * 2.0)
        ex.addDimensionV(planY, planY + capWidthMm, -th * 1.5, fmt(capWidthMm), offset = th * 2.0)
        if (nCols > 1 && pileSpacingMm > 0.0) {
            val p1 = capLengthMm * 0.5 / nCols
            val p2 = capLengthMm * 1.5 / nCols
            ex.addDimensionH(p1, p2, planY - th * 3.0, fmt(pileSpacingMm), offset = th * 2.0)
        }
        val sheetW = maxOf(pileLengthMm, capLengthMm)
        ex.notes(
            title,
            sheetW,
            planY + capWidthMm + th * 9.0,
            "CAP ${fmt(capLengthMm)} x ${fmt(capWidthMm)} x ${fmt(capThicknessMm)} mm, $pattern",
            if (capBars > 0 && capBarDiaMm > 0.0) "CAP BOTTOM $capBars x Ø${fmt(capBarDiaMm)}" + (if (capBarSpacingMm > 0.0) " @ ${fmt(capBarSpacingMm)} mm" else "") else "CAP REINFORCEMENT: NOT DEFINED",
            notes + warningLines(warnings)
        )
    }

    /**
     * Soil-structure sheet: foundation plan, section through the soil with the water table when one was entered,
     * and the contact-pressure diagram. One drawing for the screen, the PDF and the DXF file.
     *
     * Every number is the calculation's or the engineer's own: the plan and section are drawn at the entered
     * footing, column and embedment sizes, and the pressure diagram at the engine's q_max and q_min against the
     * entered q_allow. The diagram is scaled so q_allow is a fixed height, so a pressure above the q_allow line reads as
     * over the allowable pressure; q_min below the baseline is uplift and is drawn as computed.
     * [gwtDepthM] null means it was not entered: no water line is drawn and the sheet says so instead of inventing a depth.
     */
    fun soilStructureSheet(
        title: String,
        lengthMm: Double,
        widthMm: Double,
        thicknessMm: Double,
        embedmentMm: Double,
        columnAlongLMm: Double,
        columnAlongBMm: Double,
        gwtDepthM: Double?,
        qMaxKpa: Double,
        qMinKpa: Double,
        qAllowKpa: Double,
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val bigL = lengthMm.coerceAtLeast(1.0)
        val bigB = widthMm.coerceAtLeast(1.0)
        val h = thicknessMm.coerceAtLeast(1.0)
        val d = embedmentMm.coerceAtLeast(0.0)
        // Soil margin each side of the footing, and the sheet width that holds it, so every view sits at x >= 0.
        val m = maxOf(bigL * 0.35, 700.0)
        val sheetW = bigL + 2.0 * m
        val th = (sheetW / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ox = m

        // View 3, at the bottom: contact pressure. q_allow is a fixed height; q_max and q_min scale against it.
        val hasAllow = qAllowKpa.isFinite() && qAllowKpa > 0.0
        val ref = if (hasAllow) qAllowKpa else maxOf(qMaxKpa, 1.0)
        val kPerKpa = (bigL * 0.30) / ref
        val yMaxPx = qMaxKpa * kPerKpa
        val yMinPx = qMinKpa * kPerKpa
        val baseY = th * 6.0 + maxOf(0.0, -yMinPx)
        val labelX = ox + bigL + th * 3.0
        ex.addLine2D(ox - th * 2.0, baseY, ox + bigL + th * 2.0, baseY, "DIMENSIONS")
        if (hasAllow) {
            // The reference line and its label sit above the line, the bar's own label above the bar, so the two never
            // share a row; when the bar top lands within a label of the reference line the two labels stack instead.
            val allowY = baseY + bigL * 0.30
            ex.addLine2D(ox - th * 2.0, allowY, ox + bigL + th * 2.0, allowY, "DIMENSIONS")
            ex.addText(labelX, allowY + tx * 0.4, "q_allow = ${fmt(qAllowKpa)} kPa", tx, "TEXT")
        } else {
            ex.addText(labelX, baseY + bigL * 0.30 - tx * 1.4, "q_allow not entered", tx, "TEXT")
        }
        ex.addPolyline(
            listOf(ox to baseY, (ox + bigL) to baseY, (ox + bigL) to (baseY + yMaxPx), ox to (baseY + yMinPx)),
            "FOOTINGS", closed = true
        )
        val qMaxLabelY = if (hasAllow && kotlin.math.abs(yMaxPx - bigL * 0.30) < tx * 2.5) baseY + bigL * 0.30 + tx * 2.4
                         else baseY + yMaxPx + tx * 0.4
        ex.addText(labelX, qMaxLabelY, "q_max = ${fmt(qMaxKpa)} kPa", tx, "TEXT")
        val qMinLabel = "q_min = ${fmt(qMinKpa)} kPa"
        ex.addText(ox - th * 3.0 - qMinLabel.length * tx * 0.62, baseY + yMinPx - tx * 0.4, qMinLabel, tx, "TEXT")
        val pressTop = baseY + maxOf(yMaxPx, bigL * 0.30, 0.0)
        ex.addText(ox, pressTop + th * 2.5, "CONTACT PRESSURE", th * 1.1, "TEXT")

        // View 2, middle: section through the soil. Ground at g, footing base D below it, a footing thickness of soil under it.
        val secBottom = pressTop + th * 8.0
        val baseF = secBottom + h
        val topF = baseF + h
        val g = baseF + d
        val colTop = maxOf(topF, g) + th * 4.0
        ex.addPolyline(listOf((ox - m) to secBottom, (ox + bigL + m) to secBottom, (ox + bigL + m) to g, (ox - m) to g), "SOIL", closed = true)
        ex.addHatch("EARTH", 40.0, listOf((ox - m) to secBottom, ox to secBottom, ox to g, (ox - m) to g), "SOIL")
        ex.addHatch("EARTH", 40.0, listOf((ox + bigL) to secBottom, (ox + bigL + m) to secBottom, (ox + bigL + m) to g, (ox + bigL) to g), "SOIL")
        ex.addHatch("EARTH", 40.0, listOf(ox to secBottom, (ox + bigL) to secBottom, (ox + bigL) to baseF, ox to baseF), "SOIL")
        if (g > topF + 1.0) ex.addHatch("EARTH", 40.0, listOf(ox to topF, (ox + bigL) to topF, (ox + bigL) to g, ox to g), "SOIL")
        ex.rect(ox, baseF, bigL, h, "FOOTINGS")
        val colL = columnAlongLMm.coerceIn(0.0, bigL)
        if (colL > 0.0) ex.rect(ox + (bigL - colL) / 2.0, topF, colL, colTop - topF, "COLUMNS")
        ex.addDimensionV(baseF, g, ox - th * 3.0, "D = ${fmt(d)}", offset = th * 2.0)
        ex.addDimensionV(baseF, topF, ox + bigL + th * 3.0, "h = ${fmt(h)}", offset = th * 2.0)
        ex.addText(ox, colTop + th * 1.2, "SECTION", th * 1.1, "TEXT")
        if (gwtDepthM != null && gwtDepthM.isFinite() && gwtDepthM > 0.0) {
            val wy = g - gwtDepthM * 1000.0
            if (wy > secBottom) {
                ex.addLine2D(ox - m, wy, ox + bigL + m, wy, "WATER")
                ex.addText(ox - m + th, wy + th * 0.4, "GWT ${fmt(gwtDepthM)} m", tx, "TEXT")
            } else {
                ex.addText(ox - m + th, secBottom + th * 0.6, "GWT ${fmt(gwtDepthM)} m (OFF SECTION)", tx, "TEXT")
            }
        }

        // View 1, on top: plan, L horizontal and B vertical, the column at its entered size, centred.
        val planY = colTop + th * 9.0
        ex.addText(ox, planY + bigB + th * 2.5, "PLAN", th * 1.1, "TEXT")
        ex.rect(ox, planY, bigL, bigB, "FOOTINGS")
        val colB = columnAlongBMm.coerceIn(0.0, bigB)
        if (colL > 0.0 && colB > 0.0) ex.rect(ox + (bigL - colL) / 2.0, planY + (bigB - colB) / 2.0, colL, colB, "COLUMNS")
        ex.addDimensionH(ox, ox + bigL, planY - th * 2.5, "L = ${fmt(bigL)}", offset = th * 2.0)
        ex.addDimensionV(planY, planY + bigB, ox - th * 3.0, "B = ${fmt(bigB)}", offset = th * 2.0)

        ex.notes(
            title,
            sheetW,
            planY + bigB + th * 5.0,
            "FOOTING ${fmt(bigL)} x ${fmt(bigB)} x ${fmt(h)} mm, EMBEDMENT ${fmt(d)} mm",
            "",
            notes
        )
    }

    /**
     * Wall-opening sheet: the wall elevation at the entered sizes with the opening where the calculation placed it,
     * the lintel section with the bars and stirrups the calculation selected, and the reinforcement schedule.
     *
     * Every size is entered or calculated: the wall, the opening and the cover come from the page, the opening offset
     * and the lintel depth from the result, and the bars, stirrups and both meshes from the bar selection. Bars are
     * drawn straight across the opening and the mesh is shown only in the schedule: anchorage, laps and bends are not
     * in the calculation, so nothing here may be read as a cutting length. A code that produced no lintel section
     * prints that on the sheet rather than an empty section.
     */
    fun wallOpeningSheet(
        title: String,
        /** The design code as the page names it, printed on the sheet so a clause or table reference has an owner. */
        codeLabel: String,
        wallLengthMm: Double,
        wallHeightMm: Double,
        wallThicknessMm: Double,
        openingWidthMm: Double,
        openingHeightMm: Double,
        openingFromBaseMm: Double,
        /** Where the calculation put the opening, measured from the left end of the wall. */
        openingOffsetLeftMm: Double,
        coverMm: Double,
        /** The lintel depth from the result, or 0 when the code produced no lintel section. */
        lintelDepthMm: Double,
        lintelBarCount: Int,
        lintelBarDiaMm: Double,
        stirrupDiaMm: Double,
        stirrupLegs: Int,
        stirrupSpacingMm: Double,
        verticalMeshDiaMm: Double,
        verticalMeshSpacingMm: Double,
        horizontalMeshDiaMm: Double,
        horizontalMeshSpacingMm: Double,
        /** Le/d from the result, 0 when it produced none. */
        spanToDepth: Double,
        fcuMpa: Double,
        fyMpa: Double,
        /** "f'cu" on ECP, "f'c" on ACI and SBC: what the entered strength number is. */
        fcLabel: String,
        /** The code's own name for the vertical-mesh row the calculation used; blank when the engine named none. */
        verticalRowEn: String = "",
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val bigL = wallLengthMm.coerceAtLeast(1.0)
        val bigH = wallHeightMm.coerceAtLeast(1.0)
        val b = wallThicknessMm.coerceAtLeast(1.0)
        val ow = openingWidthMm.coerceIn(1.0, bigL)
        val oh = openingHeightMm.coerceIn(1.0, bigH)
        val base = openingFromBaseMm.coerceIn(0.0, (bigH - oh).coerceAtLeast(0.0))
        val offset = openingOffsetLeftMm.coerceIn(0.0, (bigL - ow).coerceAtLeast(0.0))
        val cover = coverMm.coerceAtLeast(0.0)
        val hSec = lintelDepthMm.coerceAtLeast(0.0)
        val m = maxOf(bigL * 0.14, 600.0)
        val sheetW = bigL + 2.0 * m
        val th = (sheetW / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ox = m

        // View 1, at the top: the wall elevation, drawn at the entered sizes with y = 0 at the wall's base.
        val headY = base + oh
        ex.rect(ox, 0.0, bigL, bigH, "WALLS")
        ex.rect(ox + offset, base, ow, oh, "OPENINGS")
        // The lintel's bottom bars and stirrups, in the strip between the opening head and the wall top.
        val barY = headY + cover + stirrupDiaMm + lintelBarDiaMm / 2.0
        if (lintelBarCount > 0 && lintelBarDiaMm > 0.0) ex.addLine2D(ox + offset, barY, ox + offset + ow, barY, "REBAR")
        if (stirrupDiaMm > 0.0 && stirrupSpacingMm > 0.0) {
            val sx0 = ox + offset + cover
            val sx1 = ox + offset + ow - cover
            val sy0 = headY + cover
            val sy1 = bigH - cover
            var sx = sx0
            var ticks = 0
            while (sx <= sx1 + 0.001 && ticks < 400) {
                ex.addLine2D(sx, sy0, sx, sy1, "STIRRUPS")
                sx += stirrupSpacingMm
                ticks++
            }
        }
        val openLabel = "${fmt(ow)} x ${fmt(oh)}"
        ex.addText(ox + offset + ow / 2.0 - openLabel.length * tx * 0.31, base + oh / 2.0 - tx * 0.5, openLabel, tx, "TEXT")
        ex.addText(ox, bigH + th * 8.2, "WALL ELEVATION", th * 1.1, "TEXT")
        if (offset > 0.5) ex.addDimensionH(ox, ox + offset, bigH + th * 3.0, fmt(offset), offset = th * 2.0)
        ex.addDimensionH(ox, ox + bigL, bigH + th * 5.6, "L = ${fmt(bigL)}", offset = th * 2.0)
        ex.addDimensionV(0.0, bigH, ox + bigL + th * 3.0, "H = ${fmt(bigH)}", offset = th * 2.0)
        if (base > 0.5) ex.addDimensionV(0.0, base, ox - th * 3.0, fmt(base), offset = th * 2.0)

        // View 2, below the elevation: the lintel section at the entered thickness and the result's depth.
        val secTop = -th * 4.0
        val secBot = secTop - hSec
        ex.addText(ox, secTop + th * 1.4, "LINTEL SECTION", th * 1.1, "TEXT")
        if (hSec > 0.0) {
            ex.rect(ox, secBot, b, hSec, "WALLS")
            if (stirrupDiaMm > 0.0 && hSec > 2.0 * cover + 2.0 * stirrupDiaMm) {
                ex.rect(ox + cover, secBot + cover, b - 2.0 * cover, hSec - 2.0 * cover, "STIRRUPS")
            }
            if (lintelBarCount > 0 && lintelBarDiaMm > 0.0) {
                val r = lintelBarDiaMm / 2.0
                val inset = cover + stirrupDiaMm + r
                val by = secBot + cover + stirrupDiaMm + r
                val x0 = ox + inset
                val x1 = ox + b - inset
                for (i in 0 until lintelBarCount) {
                    val px = if (lintelBarCount == 1) (x0 + x1) / 2.0 else x0 + (x1 - x0) * i / (lintelBarCount - 1)
                    ex.addCircle(px, by, r, "REBAR")
                }
            }
            ex.addDimensionH(ox, ox + b, secBot - th * 2.2, "b = ${fmt(b)}", offset = th * 2.0)
            ex.addDimensionV(secBot, secTop, ox + b + th * 3.0, "h = ${fmt(hSec)}", offset = th * 2.0)
        } else {
            // No lintel section to draw: say so, wrapped into the column the section would have filled. As one line the
            // sentence runs under the schedule beside it, and the layout lint reports the collision.
            val schX0 = ox + b + th * 7.0
            val room = (schX0 - ox - th * 1.5).coerceAtLeast(th * 6.0)
            com.civileg.app.domain.drawing.SheetText
                .wrapNote("NO LINTEL SECTION FROM THIS CALCULATION", com.civileg.app.domain.drawing.SheetText.charsFor(room, tx))
                .forEachIndexed { i, lineText ->
                    ex.addText(ox, secTop - th * 1.4 - i * tx * 1.7, lineText, tx, "TEXT")
                }
        }

        // View 3, beside the section: the schedule. One line per item the calculation selected, nothing invented.
        val schX = ox + b + th * 7.0
        var ly = secTop + th * 0.2
        fun line(text: String, h: Double = tx) { ex.addText(schX, ly, text, h, "TEXT"); ly -= h * 1.9 }
        line("REINFORCEMENT SCHEDULE", th * 1.1)
        if (lintelBarCount > 0 && lintelBarDiaMm > 0.0) line("L1  LINTEL BOTTOM  ${lintelBarCount}T${fmt(lintelBarDiaMm)}")
        if (stirrupDiaMm > 0.0 && stirrupSpacingMm > 0.0) line("S1  LINTEL STIRRUPS  T${fmt(stirrupDiaMm)} x $stirrupLegs LEGS @ ${fmt(stirrupSpacingMm)}")
        if (verticalMeshDiaMm > 0.0 && verticalMeshSpacingMm > 0.0) {
            line("W1  WALL VERTICAL EACH FACE  T${fmt(verticalMeshDiaMm)} @ ${fmt(verticalMeshSpacingMm)}" +
                (if (verticalRowEn.isNotBlank()) " ($verticalRowEn)" else ""))
        }
        if (horizontalMeshDiaMm > 0.0 && horizontalMeshSpacingMm > 0.0) {
            line("W2  WALL HORIZONTAL EACH FACE  T${fmt(horizontalMeshDiaMm)} @ ${fmt(horizontalMeshSpacingMm)}")
        }
        line("$fcLabel = ${fmt(fcuMpa)} MPa, fy = ${fmt(fyMpa)} MPa")
        if (cover > 0.0) line("CLEAR COVER = ${fmt(cover)} mm")
        if (spanToDepth > 0.0) line("Le/d = ${"%.2f".format(java.util.Locale.US, spanToDepth)}")
        line(codeLabel, th * 0.8)

        ex.notes(
            title,
            sheetW,
            bigH + th * 10.0,
            "WALL ${fmt(bigL)} x ${fmt(bigH)} x ${fmt(b)} mm, OPENING ${fmt(ow)} x ${fmt(oh)} mm AT ${fmt(offset)} FROM THE LEFT END, ${fmt(base)} ABOVE THE BASE",
            "",
            notes + warningLines(warnings)
        )
    }

    /** One storey of the wind sheet: the level, its height, and the pressures the calculation produced there. */
    data class WindStorey(
        val level: Int,
        val heightM: Double,
        val velocityMs: Double,
        val dynamicPressureKpa: Double,
        val externalPressureKpa: Double,
        val netPressureKpa: Double
    )

    /**
     * Wind-load sheet: the elevation the page draws with the windward and leeward pressures on it, the storey table,
     * and the block that says which code's coefficients were applied and what they were.
     *
     * Every number is the calculation's: the storey pressures and velocities are its own profile, the global pressures
     * and the base shear and overturning moment are its result rows, and the coefficients printed are the ones the
     * engine used. The arrows are scaled against the largest net pressure on the sheet, so their relative lengths are
     * the relative pressures; the sheet says so, because an arrow length is not a force.
     */
    fun windLoadSheet(
        title: String,
        /** The code and edition whose coefficients the engine applied, e.g. "SBC 301-CR-2018". */
        codeLabel: String,
        buildingWidthM: Double,
        buildingHeightM: Double,
        basicSpeedMs: Double,
        /** The exposure the engine applied (B, C or D), which this app maps from the terrain category the page takes. */
        exposureLabel: String,
        kzt: Double,
        kd: Double,
        gustFactor: Double,
        qhKpa: Double,
        extWindwardKpa: Double,
        extLeewardKpa: Double,
        extSideKpa: Double,
        extRoofKpa: Double,
        internalKpa: Double,
        netWindwardKpa: Double,
        netLeewardKpa: Double,
        baseShearKn: Double,
        overturningKnM: Double,
        /** The importance factor the page had entered. The calculation does not apply it; the sheet says so. */
        importanceEntered: Double,
        partiallyEnclosed: Boolean,
        /** One row per storey, lowest first. */
        storeys: List<WindStorey>,
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

        val bigW = (buildingWidthM * 1000.0).coerceAtLeast(1000.0)
        val bigH = (buildingHeightM * 1000.0).coerceAtLeast(1000.0)
        val th = (maxOf(bigW, bigH) / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ttx = th * 0.8
        val n = storeys.size
        val storeyH = if (n > 0) bigH / n else bigH
        val maxNet = storeys.maxOfOrNull { kotlin.math.abs(it.netPressureKpa) }?.coerceAtLeast(1e-9) ?: 1e-9
        val arrowMax = bigW * 0.10

        // The elevation: the face the wind hits, at the entered width and height, one line per storey.
        ex.rect(0.0, 0.0, bigW, bigH, "BUILDING")
        for (i in 1 until n) ex.addLine2D(0.0, i * storeyH, bigW, i * storeyH, "BUILDING")
        ex.addLine2D(-bigW * 0.02, 0.0, bigW * 1.02, 0.0, "BUILDING")

        // Windward arrows at the middle of each storey, length in proportion to that storey's net pressure.
        storeys.forEachIndexed { i, st ->
            val y = (i + 0.5) * storeyH
            val len = (arrowMax * kotlin.math.abs(st.netPressureKpa) / maxNet).coerceAtLeast(arrowMax * 0.12)
            ex.addLine2D(-len, y, 0.0, y, "WIND")
            ex.addLine2D(0.0, y, -th * 0.7, y + th * 0.35, "WIND")
            ex.addLine2D(0.0, y, -th * 0.7, y - th * 0.35, "WIND")
            val label = f2(st.netPressureKpa)
            ex.addText(-len - th * 0.5 - label.length * tx * 0.62, y - tx * 0.5, label, tx, "TEXT")
        }
        // Leeward suction on the right face: the same pressure at every storey, so one label serves them all.
        val leeLen = (arrowMax * 0.7 * kotlin.math.abs(extLeewardKpa) / maxNet).coerceAtLeast(arrowMax * 0.10)
        for (i in 0 until n) {
            val y = (i + 0.5) * storeyH
            ex.addLine2D(bigW, y, bigW + leeLen, y, "WIND")
            ex.addLine2D(bigW + leeLen, y, bigW + leeLen - th * 0.7, y + th * 0.35, "WIND")
            ex.addLine2D(bigW + leeLen, y, bigW + leeLen - th * 0.7, y - th * 0.35, "WIND")
        }
        // Clear of the storey-table title, which starts at bigH + 2.0 th to the right of the face.
        ex.addText(bigW + th * 0.3, bigH + th * 4.0, "LEEWARD ${f2(extLeewardKpa)} kPa", tx, "TEXT")
        ex.addText(0.0, bigH + th * 5.0, "ELEVATION (WIND ON THE FACE SHOWN)", th * 1.1, "TEXT")
        ex.addDimensionH(0.0, bigW, bigH + th * 2.6, "B = ${f1(buildingWidthM)} m", offset = th * 2.0)
        ex.addText(bigW * 0.5 - 3.0 * tx * 0.62, bigH + th * 6.6, "H = ${f1(buildingHeightM)} m", tx, "TEXT")

        // Storey table to the right of the elevation, top-aligned with the roof.
        val tableX = bigW + leeLen + th * 4.0
        val c1 = tableX + th * 3.4
        val c2 = tableX + th * 8.0
        val c3 = tableX + th * 12.6
        val c4 = tableX + th * 17.2
        val rowPitch = ttx * 1.9
        ex.addText(tableX, bigH + th * 2.0, "STOREY PRESSURES", th * 1.1, "TEXT")
        var y = bigH + th * 0.2
        ex.addText(tableX, y, "LEVEL", ttx, "TEXT")
        ex.addText(c1, y, "z (m)", ttx, "TEXT")
        ex.addText(c2, y, "Vz (m/s)", ttx, "TEXT")
        ex.addText(c3, y, "qz (kPa)", ttx, "TEXT")
        ex.addText(c4, y, "net (kPa)", ttx, "TEXT")
        y -= rowPitch * 1.4
        for (st in storeys) {
            ex.addText(tableX, y, "F${st.level}", ttx, "TEXT")
            ex.addText(c1, y, f1(st.heightM), ttx, "TEXT")
            ex.addText(c2, y, f1(st.velocityMs), ttx, "TEXT")
            ex.addText(c3, y, f2(st.dynamicPressureKpa), ttx, "TEXT")
            ex.addText(c4, y, f2(st.netPressureKpa), ttx, "TEXT")
            y -= rowPitch
        }

        // The block that says whose numbers these are, and what they are not.
        val block = listOf(
            "WIND LOAD PER $codeLabel" to th * 1.0,
            "MWFRS DIRECTIONAL PROCEDURE, ${if (partiallyEnclosed) "PARTIALLY ENCLOSED" else "ENCLOSED"} BUILDING" to ttx,
            "PLAN SHAPE IS NOT A PRESSURE COEFFICIENT IN $codeLabel; AN UNUSUAL PLAN" to ttx,
            "NEEDS THE WIND TUNNEL PROCEDURE OR DOCUMENTED LITERATURE." to ttx,
            "THE PRESSURES ARE THE CODE'S COEFFICIENTS APPLIED TO THE ENTERED" to ttx,
            "SPEED, NOT A WIND-TUNNEL OR CFD RESULT." to ttx,
            "NO DIMENSION ON THIS SHEET IS A CUTTING LENGTH." to ttx,
            "ARROWS ARE SCALED AGAINST THE LARGEST NET PRESSURE ON THE SHEET;" to ttx,
            "AN ARROW LENGTH IS A PRESSURE, NOT A FORCE." to ttx,
            "V = ${f1(basicSpeedMs)} m/s   EXPOSURE $exposureLabel (MAPPED FROM THE TERRAIN CATEGORY ENTERED)" to ttx,
            "Kzt = ${f3(kzt)}   Kd = ${f3(kd)}   G = ${f3(gustFactor)}" to ttx,
            "qh = ${f2(qhKpa)} kPa at H = ${f1(buildingHeightM)} m" to ttx,
            "EXTERNAL kPa: WINDWARD ${f2(extWindwardKpa)}  LEEWARD ${f2(extLeewardKpa)}  SIDE ${f2(extSideKpa)}  ROOF ${f2(extRoofKpa)}" to ttx,
            "INTERNAL ${f2(internalKpa)} kPa   NET: WINDWARD ${f2(netWindwardKpa)}  LEEWARD ${f2(netLeewardKpa)} kPa" to ttx,
            "BASE SHEAR ${f1(baseShearKn)} kN   OVERTURNING MOMENT ${f1(overturningKnM)} kNm" to ttx,
            "IMPORTANCE FACTOR ${f2(importanceEntered)} ENTERED, NOT APPLIED:" to ttx,
            "THIS CODE CARRIES THE RISK CATEGORY IN THE ULTIMATE WIND SPEED V." to ttx
        )
        val blockW = block.maxOf { it.first.length * it.second * 0.62 }
        var by = y - th * 2.0
        for ((text, h) in block) {
            ex.addText(tableX, by, text, h, "TEXT")
            by -= h * 1.9
        }

        val sheetW = maxOf(tableX + blockW + th * 2.0, bigW * 1.1 + th * 4.0)
        ex.notes(
            title,
            sheetW,
            bigH + th * 8.0,
            "BUILDING ${f1(buildingWidthM)} x ${f1(buildingHeightM)} m, $n STOREY(S), V = ${f1(basicSpeedMs)} m/s, $codeLabel",
            "",
            notes
        )
    }

    /** One trial batch of a concrete mix: the quantities the calculation's batch carries, in kg for the batch size shown. */
    data class ConcreteMixBatch(
        val batchSizeM3: Double,
        val cement: Double,
        val water: Double,
        val fineAgg: Double,
        val coarseAgg: Double,
        val admixture: Double,
        val waterCorrection: Double
    )

    /**
     * Concrete mix design sheet: the proportions the calculation produced as a bar chart and a batch table, the
     * strength and exposure facts the mix was built to, and the block that names the code whose tables were applied.
     *
     * Every number is the calculation's: the four masses are its own cement, water, fine and coarse contents, the bar
     * heights are those masses against the largest of them, the batch column is its trial batch, and the strengths,
     * the w/c, the air content and the unit weight are its result rows. The sheet says what the numbers are not: the
     * strengths are the code's table entries for the w/c chosen, not a test result, and the batch quantities are for
     * the batch size shown, not an order quantity and not a yield allowance.
     */
    /** The two code-table rows a mix value was interpolated between, so the sheet can name them. */
    data class MixTableBracket(
        val lowerStrengthMpa: Double,
        val lowerValue: Double,
        val upperStrengthMpa: Double,
        val upperValue: Double
    )

    fun concreteMixSheet(
        title: String,
        /** The code whose tables the engine applied, e.g. "ACI 211.1". */
        codeLabel: String,
        targetStrengthMpa: Double,
        requiredStrengthMpa: Double,
        waterCementRatio: Double,
        /** The w/c after the admixture's water reduction; printed only when it differs from the entered one. */
        effectiveWcRatio: Double,
        /** The table rows the w/c was interpolated between, or null when f'cr is a tabulated row. */
        wcBracket: MixTableBracket?,
        /** The exposure maximum when it, not the table, set the w/c; null when the table's row was used as it stands. */
        wcLimitedByExposureTo: Double?,
        /** The exposure minimum when it, not water/w/c, set the cement content; null when the quotient was used. */
        cementRaisedToExposureMinimum: Double?,
        /** The water content before the calculation's own 130..230 kg/m3 range; null when the range did not bind. */
        waterContentBeforeLimit: Double?,
        /** True when the aggregate size is a row of the coarse aggregate table rather than between two rows. */
        coarseSizeTabulated: Boolean,
        cementContent: Double,
        waterContent: Double,
        fineAggContent: Double,
        coarseAggContent: Double,
        airContentPct: Double,
        admixtureContent: Double,
        unitWeight: Double,
        mixRatio: String,
        cementTypeLabel: String,
        exposureLabel: String,
        /** The slump the result was built with, and whether the page entered it or the calculation set it. */
        slumpMm: Double,
        slumpEntered: Boolean,
        batch: ConcreteMixBatch?,
        /** Explanation lines printed in the sheet's notes block; the block grows to hold every one, none is cut. */
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

        val th = 80.0
        val tx = th * 0.9
        val ttx = th * 0.8
        val barW = 700.0
        val barPitch = 1200.0
        val barMax = 2400.0

        val masses = listOf(
            "CEMENT" to cementContent,
            "WATER" to waterContent,
            "FINE AGG" to fineAggContent,
            "COARSE AGG" to coarseAggContent
        )
        val totalMass = cementContent + waterContent + fineAggContent + coarseAggContent
        val maxMass = masses.maxOfOrNull { it.second }?.coerceAtLeast(1e-9) ?: 1e-9

        // Four bars, one per constituent, heights in proportion to the masses. A bar height is a mass against the
        // largest of them: not a volume, not a delivered quantity.
        ex.addLine2D(-th * 0.5, 0.0, masses.size * barPitch - (barPitch - barW) + th * 0.5, 0.0, "BUILDING")
        masses.forEachIndexed { i, (label, mass) ->
            val x = i * barPitch
            val h = barMax * mass / maxMass
            ex.addPolyline(listOf(x to 0.0, x + barW to 0.0, x + barW to h, x to h), "BUILDING", closed = true)
            ex.addText(x, h + th * 0.4, f1(mass), tx, "TEXT")
            ex.addText(x, -th * 1.5, label, tx, "TEXT")
            val pct = if (totalMass > 0) mass / totalMass * 100.0 else 0.0
            ex.addText(x, -th * 2.5, "${f1(pct)} %", tx, "TEXT")
        }
        ex.addText(0.0, barMax + th * 2.2, "PROPORTIONS BY MASS, kg per m3 OF CONCRETE", th * 1.1, "TEXT")

        // Batch table to the right: the calculation's own trial batch, row for row.
        val tableX = masses.size * barPitch - (barPitch - barW) + th * 5.0
        val cMass = tableX + th * 13.0
        val cBatch = tableX + th * 23.0
        val rowPitch = ttx * 1.9
        var ty = barMax
        ex.addText(tableX, ty, "CONSTITUENT", ttx, "TEXT")
        ex.addText(cMass, ty, "kg/m3", ttx, "TEXT")
        ex.addText(cBatch, ty, "kg PER ${f2(batch?.batchSizeM3 ?: 0.0)} m3", ttx, "TEXT")
        ty -= rowPitch
        val rows = listOf(
            Triple("CEMENT", cementContent, batch?.cement),
            Triple("WATER", waterContent, batch?.water),
            Triple("FINE AGG", fineAggContent, batch?.fineAgg),
            Triple("COARSE AGG", coarseAggContent, batch?.coarseAgg)
        ) + if (admixtureContent > 0.0) listOf(Triple("ADMIXTURE", admixtureContent, batch?.admixture)) else emptyList()
        for ((label, perM3, perBatch) in rows) {
            ex.addText(tableX, ty, label, ttx, "TEXT")
            ex.addText(cMass, ty, f1(perM3), ttx, "TEXT")
            ex.addText(cBatch, ty, if (perBatch != null) f1(perBatch) else "NOT GIVEN", ttx, "TEXT")
            ty -= rowPitch
        }
        ex.addText(tableX, ty, "TOTAL", ttx, "TEXT")
        ex.addText(cMass, ty, f1(totalMass), ttx, "TEXT")
        ex.addText(
            cBatch, ty,
            if (batch != null) f1(batch.cement + batch.water + batch.fineAgg + batch.coarseAgg + batch.admixture) else "NOT GIVEN",
            ttx, "TEXT"
        )
        if (batch != null && batch.waterCorrection != 0.0) {
            ty -= rowPitch
            ex.addText(tableX, ty, "WATER CORRECTION", ttx, "TEXT")
            ex.addText(cBatch, ty, f1(batch.waterCorrection), ttx, "TEXT")
        }

        // The block that says whose numbers these are, which were entered and which the calculation chose, and what
        // they are not. A number the app chose never reads as a number the user chose.
        val block = mutableListOf<Pair<String, Double>>()
        block += "MIX DESIGN PER $codeLabel" to th * 1.0
        block += "f'c TARGET ${f1(targetStrengthMpa)} MPa ENTERED   f'cr REQUIRED ${f1(requiredStrengthMpa)} MPa COMPUTED" to ttx
        block += if (wcBracket != null) {
            "W/C ${f3(waterCementRatio)} INTERPOLATED BETWEEN ${f2(wcBracket.lowerValue)} AT ${f1(wcBracket.lowerStrengthMpa)} MPa AND ${f2(wcBracket.upperValue)} AT ${f1(wcBracket.upperStrengthMpa)} MPa" to ttx
        } else {
            "W/C ${f3(waterCementRatio)} FROM THE TABLE ROW FOR f'cr = ${f1(requiredStrengthMpa)} MPa" to ttx
        }
        if (wcBracket != null) {
            block += "THE TABLE STATES NO W/C FOR f'cr = ${f1(requiredStrengthMpa)} MPa: THIS IS THE APP'S INTERPOLATION" to ttx
        }
        if (wcLimitedByExposureTo != null) {
            block += "THE EXPOSURE LIMITED THE W/C TO ${f3(wcLimitedByExposureTo)}" to ttx
        }
        if (kotlin.math.abs(effectiveWcRatio - waterCementRatio) > 1e-9) {
            block += "EFFECTIVE W/C WITH THE ADMIXTURE ${f3(effectiveWcRatio)}" to ttx
        }
        block += if (cementRaisedToExposureMinimum != null) {
            "CEMENT ${f1(cementContent)} kg/m3 RAISED BY THE EXPOSURE TO ITS MINIMUM ${f1(cementRaisedToExposureMinimum)} kg/m3" to ttx
        } else {
            "CEMENT ${f1(cementContent)} kg/m3 FROM THE WATER CONTENT AND THE W/C" to ttx
        }
        block += if (waterContentBeforeLimit != null) {
            "WATER ${f1(waterContent)} kg/m3 LIMITED FROM ${f1(waterContentBeforeLimit)} kg/m3 BY THE APP'S ${f1(ConcreteMixDesigner.MIN_WATER_CONTENT)}..${f1(ConcreteMixDesigner.MAX_WATER_CONTENT)} RANGE" to ttx
        } else {
            "WATER ${f1(waterContent)} kg/m3 FROM THE ENTERED SLUMP AND AGGREGATE SIZE" to ttx
        }
        block += if (slumpEntered) {
            "SLUMP ${f1(slumpMm)} mm ENTERED" to ttx
        } else {
            "SLUMP ${f1(slumpMm)} mm SET BY THE CALCULATION, NOT ENTERED" to ttx
        }
        block += "EXPOSURE $exposureLabel ENTERED   CEMENT TYPE $cementTypeLabel ENTERED" to ttx
        block += "AIR ${f1(airContentPct)} % FROM THE CODE'S TABLE FOR THE AGGREGATE SIZE, NOT ENTERED OR MEASURED" to ttx
        block += (if (coarseSizeTabulated) {
            "COARSE AGGREGATE VOLUME FRACTION FROM THE TABLE ROW FOR THE AGGREGATE SIZE"
        } else {
            "COARSE AGGREGATE VOLUME FRACTION INTERPOLATED BETWEEN TWO TABULATED SIZES"
        }) to ttx
        block += "UNIT WEIGHT ${f1(unitWeight)} kg/m3 IS THE SUM OF THE FOUR MASSES" to ttx
        block += "MIX RATIO (CEMENT : FINE : COARSE) $mixRatio" to ttx
        if (admixtureContent > 0.0) {
            block += "ADMIXTURE ${f1(admixtureContent)} kg/m3 OR L/m3: THE CALCULATION DOES NOT STATE WHICH" to ttx
        }
        block += "THE PROPORTIONS ARE THE CODE'S TABLE ENTRIES APPLIED TO THE ENTERED" to ttx
        block += "MATERIALS BY THE ABSOLUTE VOLUME METHOD, NOT A TRIAL-MIX RESULT." to ttx
        block += "THE BATCH QUANTITIES ARE FOR THE BATCH SIZE SHOWN, NOT AN ORDER" to ttx
        block += "QUANTITY AND NOT A YIELD ALLOWANCE." to ttx

        var by = -th * 4.5
        for ((text, h) in block) {
            ex.addText(0.0, by, text, h, "TEXT")
            by -= h * 1.9
        }

        val blockW = block.maxOf { it.first.length * it.second * 0.62 }
        val sheetW = maxOf(tableX + th * 31.0, blockW + th * 2.0)
        ex.notes(
            title,
            sheetW,
            barMax + th * 4.0,
            "CONCRETE MIX, $cementTypeLabel, $exposureLabel, f'c ${f1(targetStrengthMpa)} MPa, $codeLabel",
            "",
            notes
        )
    }

    // ══════════════════════════════════════════════════════════════════════════════════════════════
    //  Rebar tool sheets: one per tab, each the drawing of that tab's own calculation and nothing else
    // ══════════════════════════════════════════════════════════════════════════════════════════════

    /** One row of the bar bending schedule as the calculation produced it. */
    data class RebarScheduleRow(
        val mark: String,
        val diameterMm: Int,
        val numberOfBars: Int,
        val barLengthM: Double,
        val totalLengthM: Double,
        val weightPerMeter: Double,
        val totalWeight: Double,
        val shape: String,
        val description: String
    )

    /** Draws a block of lines from [topY] downwards and returns the y after the last line. */
    private fun DxfExporter.sheetLines(x: Double, topY: Double, lines: List<Pair<String, Double>>): Double {
        var y = topY
        for ((text, h) in lines) {
            addText(x, y, text, h, "TEXT")
            y -= h * 1.9
        }
        return y
    }

    /**
     * Rebar weight sheet: the bar at its entered length with the length dimensioned, and the mass the calculation
     * reports for the quantity entered.
     *
     * The mass is the nominal d^2/162.2 per metre the calculation uses, not a weighed mass, and the sheet says so;
     * the bar is drawn at its entered length and nothing on the sheet is a cutting length.
     */
    fun rebarWeightSheet(
        title: String,
        codeLabel: String,
        diameterMm: Double,
        lengthM: Double,
        quantity: Int,
        weightPerMeter: Double,
        totalLengthM: Double,
        totalWeightKg: Double,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

        val barLen = (lengthM * 1000.0).coerceAtLeast(1000.0)
        val th = (barLen / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ttx = th * 0.8
        val barY = th * 4.0

        // The bar at its entered length, with its length dimensioned under it.
        ex.addLine2D(0.0, barY, barLen, barY, "0_REBAR_BOTTOM")
        ex.addLine2D(0.0, barY, -th * 1.2, barY + th * 1.2, "0_REBAR_BOTTOM")
        ex.addLine2D(barLen, barY, barLen + th * 1.2, barY + th * 1.2, "0_REBAR_BOTTOM")
        ex.addText(0.0, barY + th * 1.8, "DIA ${f0(diameterMm)} mm BAR, ${f2(lengthM)} m", tx, "TEXT")
        ex.addDimensionH(0.0, barLen, barY - th * 3.0, "L = ${f2(lengthM)} m", offset = th * 1.6)

        val tableX = barLen + th * 6.0
        var ty = barY + th * 6.0
        ty = ex.sheetLines(tableX, ty, listOf(
            "WEIGHT TAKE-OFF PER $codeLabel" to th,
            "DIAMETER ${f0(diameterMm)} mm" to ttx,
            "MASS PER METRE ${f3(weightPerMeter)} kg/m, FROM d2/162.2" to ttx,
            "LENGTH EACH ${f2(lengthM)} m   QUANTITY $quantity" to ttx,
            "TOTAL LENGTH ${f2(totalLengthM)} m   TOTAL MASS ${f2(totalWeightKg)} kg" to ttx,
            "THE MASS IS THE NOMINAL MASS PER METRE TIMES THE LENGTH," to ttx,
            "NOT A WEIGHED MASS AND NOT A DELIVERY QUANTITY." to ttx
        ))
        val blockW = 58 * ttx * 0.62
        ex.notes(
            title,
            maxOf(tableX + blockW + th * 2.0, barLen + th * 4.0),
            barY + th * 8.0,
            "REBAR WEIGHT, DIA ${f0(diameterMm)} mm, $quantity x ${f2(lengthM)} m, $codeLabel",
            "",
            notes
        )
    }

    /**
     * Development length sheet: the bar embedded in its block from the critical section to its end, L_d dimensioned
     * on the drawing, and the modifiers the calculation applied written as a ladder from basic to modified.
     */
    fun rebarDevLengthSheet(
        title: String,
        codeLabel: String,
        diameterMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        isTopBar: Boolean,
        excessRatio: Double,
        basicLdMm: Double,
        modifiedLdMm: Double,
        topBarModifier: Double,
        confinementModifier: Double,
        excessModifier: Double,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

        val cover = 40.0
        val blockW = modifiedLdMm + cover * 3.0
        val blockH = maxOf(400.0, diameterMm * 8.0)
        val th = (blockW / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ttx = th * 0.8

        // The block and the bar in it. The critical section is the left face; L_d runs from there to the bar end.
        ex.addPolyline(
            listOf(0.0 to 0.0, blockW to 0.0, blockW to blockH, 0.0 to blockH),
            "BUILDING", closed = true
        )
        val barY = cover + diameterMm / 2.0
        ex.addLine2D(0.0, barY, modifiedLdMm, barY, "0_REBAR_BOTTOM")
        ex.addText(0.0, blockH + th * 1.4, "BAR DIA ${f0(diameterMm)} mm IN ITS BLOCK", tx, "TEXT")
        ex.addDimensionH(0.0, modifiedLdMm, -th * 2.0, "L_d = ${f0(modifiedLdMm)} mm", offset = th * 1.6)
        ex.addDimensionH(0.0, blockW, -th * 6.0, "BLOCK ${f0(blockW)} mm SHOWN, NOT A MEMBER SIZE", offset = th * 1.6)

        val tableX = blockW + th * 6.0
        ex.sheetLines(tableX, blockH + th * 1.4, listOf(
            "DEVELOPMENT LENGTH PER $codeLabel" to th,
            "f_y ${f0(fyMpa)} MPa   f_cu ${f0(fcuMpa)} MPa   BAR DIA ${f0(diameterMm)} mm" to ttx,
            (if (isTopBar) "TOP BAR: CONCRETE CAST BELOW THE BAR, eta = ${f2(topBarModifier)}"
            else "BOTTOM BAR: NO CONCRETE CAST BELOW THE BAR, eta = ${f2(topBarModifier)}") to ttx,
            "BASIC L_d ${f0(basicLdMm)} mm   x CONFINEMENT ${f2(confinementModifier)}   x EXCESS ${f2(excessModifier)}" to ttx,
            "MODIFIED L_d ${f0(modifiedLdMm)} mm, THE LONGER OF THE MODIFIED LENGTH AND THE MINIMUM" to ttx,
            "EXCESS REINFORCEMENT RATIO ${f2(excessRatio)} ENTERED" to ttx,
            "L_d IS THE CODE'S DEVELOPMENT LENGTH FOR THIS BAR AND THESE MATERIALS;" to ttx,
            "IT IS NOT A CUTTING LENGTH AND IT CARRIES NO HOOK OR LAP ALLOWANCE." to ttx
        ))
        ex.notes(
            title,
            maxOf(tableX + 70 * ttx * 0.62 + th * 2.0, blockW + th * 4.0),
            blockH + th * 6.0,
            "DEVELOPMENT LENGTH, DIA ${f0(diameterMm)} mm, $codeLabel",
            "",
            notes
        )
    }

    /**
     * Lap splice sheet: two bars lapped over the splice length, the overlap dimensioned on the drawing, and the
     * basic length and modifier the calculation used written beside it.
     */
    fun rebarLapSheet(
        title: String,
        codeLabel: String,
        diameterMm: Double,
        lapTypeLabel: String,
        basicLdMm: Double,
        modifier: Double,
        lapLengthMm: Double,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

        val th = (lapLengthMm / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ttx = th * 0.8
        val tail = lapLengthMm * 0.45
        val gap = maxOf(120.0, diameterMm * 4.0)

        // Two bars side by side, overlapping over the splice length.
        val y1 = 0.0
        val y2 = gap
        ex.addLine2D(0.0, y1, lapLengthMm + tail, y1, "0_REBAR_BOTTOM")
        ex.addLine2D(lapLengthMm - tail, y2, lapLengthMm * 2.0 - tail, y2, "0_REBAR_BOTTOM")
        ex.addText(0.0, y1 - th * 2.2, "BAR 1", tx, "TEXT")
        ex.addText(lapLengthMm * 2.0 - tail - th * 4.0, y2 + th * 0.8, "BAR 2", tx, "TEXT")
        ex.addDimensionH(0.0, lapLengthMm, y1 - th * 4.6, "L_s = ${f0(lapLengthMm)} mm", offset = th * 1.6)
        ex.addText(0.0, y2 + th * 3.0, "LAP SPLICE, $lapTypeLabel", tx, "TEXT")

        val tableX = lapLengthMm * 2.0 + th * 6.0
        ex.sheetLines(tableX, y2 + th * 3.0, listOf(
            "LAP SPLICE PER $codeLabel" to th,
            "BAR DIA ${f0(diameterMm)} mm   SPLICE TYPE $lapTypeLabel" to ttx,
            "BASIC L_d ${f0(basicLdMm)} mm   MODIFIER ${f2(modifier)}" to ttx,
            "LAP LENGTH ${f0(lapLengthMm)} mm = BASIC L_d x MODIFIER" to ttx,
            "THE LAP IS THE CODE'S SPLICE LENGTH FOR THIS BAR AND TYPE;" to ttx,
            "IT IS NOT A CUTTING LENGTH AND IT CARRIES NO BEND ALLOWANCE." to ttx
        ))
        ex.notes(
            title,
            maxOf(tableX + 70 * ttx * 0.62 + th * 2.0, lapLengthMm * 2.0 + th * 4.0),
            y2 + th * 6.0,
            "LAP SPLICE, DIA ${f0(diameterMm)} mm, $lapTypeLabel, $codeLabel",
            "",
            notes
        )
    }

    /**
     * Bar bending schedule sheet: the schedule as the calculation produced it, row for row, and the sentence that
     * says what a schedule is not - bars are scheduled, not cut.
     */
    fun rebarScheduleSheet(
        title: String,
        codeLabel: String,
        elementLabel: String,
        rows: List<RebarScheduleRow>,
        totalBars: Int,
        totalWeightKg: Double,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

        val th = 80.0
        val ttx = th * 0.8
        val rowPitch = ttx * 1.9
        val cols = listOf(0.0, th * 6.0, th * 11.0, th * 16.0, th * 24.0, th * 33.0, th * 41.0, th * 50.0)
        val header = listOf("MARK", "DIA", "No.", "LENGTH m", "TOTAL m", "kg/m", "TOTAL kg", "SHAPE")
        var y = 0.0
        ex.addText(0.0, y + th * 2.4, "BAR BENDING SCHEDULE PER $codeLabel", th, "TEXT")
        ex.addText(0.0, y + th * 0.8, "ELEMENT $elementLabel   $totalBars BARS   TOTAL ${f2(totalWeightKg)} kg", ttx, "TEXT")
        y -= rowPitch
        header.forEachIndexed { i, h -> ex.addText(cols[i], y, h, ttx, "TEXT") }
        y -= rowPitch
        for (r in rows) {
            ex.addText(cols[0], y, r.mark, ttx, "TEXT")
            ex.addText(cols[1], y, "${r.diameterMm}", ttx, "TEXT")
            ex.addText(cols[2], y, "${r.numberOfBars}", ttx, "TEXT")
            ex.addText(cols[3], y, f2(r.barLengthM), ttx, "TEXT")
            ex.addText(cols[4], y, f2(r.totalLengthM), ttx, "TEXT")
            ex.addText(cols[5], y, f2(r.weightPerMeter), ttx, "TEXT")
            ex.addText(cols[6], y, f2(r.totalWeight), ttx, "TEXT")
            ex.addText(cols[7], y, r.shape, ttx, "TEXT")
            y -= rowPitch
        }
        y = ex.sheetLines(0.0, y - th * 0.5, listOf(
            "TOTAL BARS $totalBars   TOTAL MASS ${f2(totalWeightKg)} kg" to ttx,
            "BARS ARE SCHEDULED, NOT CUT: NO CUTTING LENGTH, NO BEND DEDUCTION" to ttx,
            "AND NO LAP ALLOWANCE IS INCLUDED IN ANY LENGTH ON THIS SHEET." to ttx
        ))
        val sheetW = maxOf(cols[7] + th * 10.0, 74 * ttx * 0.62 + th * 2.0)
        ex.notes(title, sheetW, th * 4.0, "BAR BENDING SCHEDULE, $elementLabel, $codeLabel", "", notes)
    }

    /**
     * Crack width sheet: the section with the bars at their spacing and the crack at one bar, the widths dimensioned,
     * and the calculated width printed beside the limit the calculation compared it with.
     */
    fun rebarCrackSheet(
        title: String,
        codeLabel: String,
        diameterMm: Double,
        crackWidthMm: Double,
        limitingWidthMm: Double,
        acceptable: Boolean,
        steelStressMpa: Double,
        barSpacingMm: Double,
        coverToCentreMm: Double,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
        fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

        val width = maxOf(barSpacingMm * 4.0, 800.0)
        val height = maxOf(coverToCentreMm * 3.0, 400.0)
        val th = (width / 75.0).coerceIn(15.0, 150.0)
        val tx = th * 0.9
        val ttx = th * 0.8

        // The section: concrete outline, bars at the entered spacing, and a crack at the first bar.
        ex.addPolyline(listOf(0.0 to 0.0, width to 0.0, width to height, 0.0 to height), "BUILDING", closed = true)
        val barY = height - coverToCentreMm
        var bx = barSpacingMm / 2.0
        while (bx < width) {
            ex.addCircle(bx, barY, diameterMm / 2.0, "0_REBAR_BOTTOM")
            bx += barSpacingMm
        }
        val crackX = barSpacingMm / 2.0
        ex.addLine2D(crackX, height, crackX, barY + diameterMm / 2.0, "0_ANNOTATIONS")
        ex.addDimensionH(barSpacingMm / 2.0, barSpacingMm * 1.5, -th * 2.0, "SPACING ${f0(barSpacingMm)} mm", offset = th * 1.6)
        ex.addDimensionV(height, barY, width + th * 1.6, "COVER TO CENTRE ${f0(coverToCentreMm)} mm", offset = th * 1.6)
        ex.addText(0.0, height + th * 1.4, "SECTION WITH THE CRACK AT THE FIRST BAR", tx, "TEXT")

        val tableX = width + th * 12.0
        ex.sheetLines(tableX, height + th * 1.4, listOf(
            "CRACK WIDTH PER $codeLabel" to th,
            "BAR DIA ${f0(diameterMm)} mm   STEEL STRESS ${f0(steelStressMpa)} MPa" to ttx,
            "w_k ${f2(crackWidthMm)} mm   LIMIT ${f2(limitingWidthMm)} mm" to ttx,
            (if (acceptable) "THE CALCULATION FINDS w_k WITHIN THE LIMIT IT APPLIED."
            else "THE CALCULATION FINDS w_k ABOVE THE LIMIT IT APPLIED.") to ttx,
            "THE CRACK IS DRAWN AT ITS POSITION, NOT AT ITS WIDTH: A WIDTH" to ttx,
            "OF TENTHS OF A MILLIMETRE CANNOT BE DRAWN TO SCALE ON THIS SHEET." to ttx
        ))
        ex.notes(
            title,
            maxOf(tableX + 74 * ttx * 0.62 + th * 2.0, width + th * 6.0),
            height + th * 6.0,
            "CRACK WIDTH, DIA ${f0(diameterMm)} mm, $codeLabel",
            "",
            notes
        )
    }

    /** Bars of one retaining wall / tank element per metre run: diameter in mm and number of bars per metre (the calc's own bar selection). */
    data class BarsPerM(val diaMm: Double, val countPerM: Int)

    /**
     * Retaining wall section: base slab, tapered stem, and every bar the calc selected, with a bar schedule.
     * All sizes are the calc result: [toeLengthMm] and [baseThicknessMm] are the engine's design geometry, the heel is the width left
     * after toe and stem base. Bars are counted per 1 m run of wall (the engine designs a 1 m strip). Anchorage, laps and bends are
     * not in the calc, so the bars are drawn straight and the schedule is PRELIMINARY.
     * Defaults keep the older call shape: stem at the right edge, constant stem thickness, only the main stem bars.
     */
    fun retainingWallSection(
        title: String,
        baseWidthMm: Double,
        baseThicknessMm: Double,
        stemHeightMm: Double,
        stemThicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        stemTopThicknessMm: Double = stemThicknessMm,
        toeLengthMm: Double = baseWidthMm - stemThicknessMm,
        toeBars: BarsPerM? = null,
        heelBars: BarsPerM? = null,
        distBars: BarsPerM? = null,
        view: SheetView = SheetView.ALL,
        /** Engine earth-pressure values (0 = not recorded, not drawn): Rankine Ka, active thrust Pa and surcharge thrust Ps in kN per m run. */
        ka: Double = 0.0,
        paKnPerM: Double = 0.0,
        psKnPerM: Double = 0.0,
        soilDensityKnM3: Double = 0.0,
        frictionAngleDeg: Double = 0.0,
        maxBearingKpa: Double = 0.0,
        minBearingKpa: Double = 0.0,
        /** Code lines for the notes block (clause or table the value comes from). */
        codeRefs: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val showBars = view == SheetView.ALL || view == SheetView.REINFORCEMENT
        val showDims = view == SheetView.ALL || view == SheetView.SECTION
        val showPressure = view != SheetView.REINFORCEMENT
        val bw = baseWidthMm
        val tb = baseThicknessMm
        val h = stemHeightMm
        val c = coverMm
        val totalH = tb + h
        val xb = toeLengthMm + stemThicknessMm          // back (soil) face of the stem
        val xf = xb - stemTopThicknessMm                // front face at the stem top
        val heelMm = (bw - xb).coerceAtLeast(0.0)
        val big = maxOf(bw, totalH)
        val r = (big * 0.018).coerceIn(25.0, 90.0)
        val dim = (bw * 0.08).coerceIn(60.0, 200.0)

        ex.addPolyline(listOf(0.0 to 0.0, bw to 0.0, bw to tb, 0.0 to tb), "FOOTINGS", closed = true)
        ex.addPolyline(listOf(toeLengthMm to tb, xb to tb, xb to totalH, xf to totalH), "WALLS", closed = true)

        val shapes = mutableListOf<BarShape>()
        // 1: stem main bars at the soil face, run down into the base.
        val xm = xb - c - barDiaMm / 2.0
        val lenM = totalH - 2.0 * c
        if (showBars) ex.addLine2D(xm, c, xm, totalH - c, "REBAR")
        val nMain = if (barSpacingMm > 0.0) Math.round(1000.0 / barSpacingMm).toInt() else 0
        shapes += BarShape("1", listOf(0.0 to 0.0, 0.0 to lenM), barDiaMm, barSpacingMm, nMain, cutMm = lenM, basis = listOf("per 1 m run of wall"))
        if (showBars) callout(ex, "1", xb + r * 2.5, totalH * 0.62, xm, totalH * 0.62, r)
        // 2: bottom base bars (toe design bars).
        if (toeBars != null && toeBars.countPerM > 0) {
            val y = c + toeBars.diaMm / 2.0
            if (showBars) ex.addLine2D(c, y, bw - c, y, "REBAR")
            shapes += BarShape("2", listOf(0.0 to 0.0, (bw - 2.0 * c) to 0.0), toeBars.diaMm, 1000.0 / toeBars.countPerM, toeBars.countPerM, cutMm = bw - 2.0 * c, basis = listOf("per 1 m run of wall"))
            if (showBars) callout(ex, "2", bw * 0.5, -dim * 4.4, bw * 0.5, y, r)
        }
        // 3: top heel bars.
        if (heelBars != null && heelBars.countPerM > 0) {
            val y = tb - c - heelBars.diaMm / 2.0
            if (showBars) ex.addLine2D(c, y, bw - c, y, "REBAR_TOP")
            shapes += BarShape("3", listOf(0.0 to 0.0, (bw - 2.0 * c) to 0.0), heelBars.diaMm, 1000.0 / heelBars.countPerM, heelBars.countPerM, cutMm = bw - 2.0 * c, basis = listOf("per 1 m run of wall"))
            if (showBars) callout(ex, "3", bw + r * 2.5, tb + r * 3.0, bw - c * 2.0, y, r)
        }
        // 4: horizontal distribution bars on the front face (cut across, shown as dots).
        if (distBars != null && distBars.countPerM > 0) {
            val sp = 1000.0 / distBars.countPerM
            var y = tb + c
            var lastY = y
            while (y <= totalH - c) {
                val xFront = toeLengthMm + (xf - toeLengthMm) * (y - tb) / h
                if (showBars) ex.rebar(xFront + c + distBars.diaMm / 2.0, y, distBars.diaMm)
                lastY = y
                y += sp
            }
            val xFront = toeLengthMm + (xf - toeLengthMm) * (lastY - tb) / h
            if (showBars) callout(ex, "4", xf - r * 3.5, lastY, xFront + c + distBars.diaMm / 2.0, lastY, r)
            shapes += BarShape("4", listOf(0.0 to 0.0, 1000.0 to 0.0), distBars.diaMm, sp, Math.ceil(distBars.countPerM * h / 1000.0).toInt(), cutMm = 1000.0, basis = listOf("per 1 m run of wall"))
        }

        // Dimensions: row A next to the section, row B outside it.
        if (showDims) {
            ex.addDimensionH(0.0, toeLengthMm, -dim, fmt(toeLengthMm), offset = dim)
            ex.addDimensionH(toeLengthMm, xb, -dim, fmt(stemThicknessMm), offset = dim)
            if (heelMm > 0.0) ex.addDimensionH(xb, bw, -dim, fmt(heelMm), offset = dim)
            ex.addDimensionH(0.0, bw, -dim * 2.4, fmt(bw), offset = dim * 2.4)
            ex.addDimensionV(0.0, tb, -dim, fmt(tb), offset = dim)
            ex.addDimensionV(tb, totalH, -dim, fmt(h), offset = dim)
            ex.addDimensionV(0.0, totalH, -dim * 2.4, fmt(totalH), offset = dim * 2.4)
            ex.addText(xf - r * 2.0, totalH + r * 1.2, "TOP t=${fmt(stemTopThicknessMm)}", r * 0.9, "TEXT")
            // Element names and the soil side.
            ex.addText(toeLengthMm * 0.15, tb + r * 1.2, "TOE", r * 0.9, "TEXT")
            if (heelMm > 0.0) ex.addText(xb + heelMm * 0.35, tb + r * 1.2, "HEEL", r * 0.9, "TEXT")
            ex.addText(xb + r * 1.5, totalH + r * 1.2, "BACKFILL SIDE", r * 0.9, "TEXT")
        }
        if (showPressure) {
            // Backfill surface and the engine's active earth pressure on the back face (Rankine, level backfill as designed).
            if (heelMm > 0.0) ex.addLine2D(xb, totalH, bw, totalH, "DIMENSIONS")
            if (ka > 0.0 && paKnPerM > 0.0) {
                val pw = (bw * 0.22).coerceAtLeast(r * 4.0)
                ex.addPolyline(listOf(xb to totalH, xb to tb, xb + pw to tb), "DIMENSIONS", closed = true)
                val soilTxt = if (soilDensityKnM3 > 0.0 && frictionAngleDeg > 0.0) "  GAMMA=${fmt(soilDensityKnM3)} kN/m3 PHI=${fmt(frictionAngleDeg)} DEG" else ""
                ex.addText(xb + r * 1.5, totalH * 0.5 + r * 2.4, "KA=${"%.3f".format(ka)}$soilTxt", r * 0.8, "TEXT")
                ex.addText(xb + r * 1.5, totalH * 0.5 + r * 1.2, "PA=${"%.1f".format(paKnPerM)} kN/m (ACTIVE THRUST, RANKINE)", r * 0.8, "TEXT")
                if (psKnPerM > 0.0) ex.addText(xb + r * 1.5, totalH * 0.5, "PS=${"%.1f".format(psKnPerM)} kN/m (SURCHARGE)", r * 0.8, "TEXT")
            }
        }

        val panelW = maxOf(1800.0, bw * 0.9)
        val panelLeft = bw + r * 14.0
        if (showBars) barShapesPanel(ex, panelLeft, totalH, panelW, totalH, shapes, "BAR SHAPES (PER 1 m RUN OF WALL)")
        val sheetW = if (showBars) panelLeft + panelW else bw + dim * 8.0
        ex.notes(
            title, sheetW, totalH,
            "STEM H=${fmt(h)} mm",
            "",
            listOf(
                "STEM MAIN Ø${fmt(barDiaMm)} @ ${fmt(barSpacingMm)}, COVER ${fmt(c)} mm (EARTH FACE).",
                "BARS ARE DRAWN STRAIGHT. ANCHORAGE, LAPS AND BENDS BY THE DETAILER. PRELIMINARY."
            ) + (if (maxBearingKpa > 0.0) listOf("BEARING UNDER BASE (ENGINE): QMAX=${"%.0f".format(maxBearingKpa)} kPa" + (if (minBearingKpa != 0.0) ", QMIN=${"%.0f".format(minBearingKpa)} kPa." else ".")) else emptyList()) + codeRefs,
            topGap = dim * 5.0
        )
    }

    /** Mark callout: numbered circle at (cx, cy) with a leader line to the bar at (tx, ty). Same numbers as the bar shapes panel and schedule. */
    private fun callout(ex: DxfExporter, mark: String, cx: Double, cy: Double, tx: Double, ty: Double, r: Double) {
        val d = kotlin.math.hypot(tx - cx, ty - cy).coerceAtLeast(1e-6)
        ex.addLine2D(cx + (tx - cx) / d * r, cy + (ty - cy) / d * r, tx, ty, "TEXT")
        ex.addCircle(cx, cy, r, "TEXT")
        ex.addCircle(tx, ty, r * 0.12, "TEXT")
        ex.addText(cx - r * 0.3 * mark.length, cy - r * 0.35, mark, r * 0.9, "TEXT")
    }

    /** Stair flight section: waist slab, steps and main reinforcement. */
    fun stairSection(
        title: String,
        runMm: Double,
        riseMm: Double,
        steps: Int,
        waistThicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        treadCount: Int = steps,
        reviewNotes: List<String> = emptyList(),
        distBarDiaMm: Double = 0.0,
        distBarSpacingMm: Double = 0.0,
        landingLengthMm: Double = 0.0,
        landingThicknessMm: Double = 0.0,
        topBarDiaMm: Double = 0.0,
        topBarSpacingMm: Double = 0.0,
        landingBarDiaMm: Double = 0.0,
        landingBarSpacingMm: Double = 0.0,
        stairWidthMm: Double = 0.0,
        beam: StairBeam? = null,
        stepCage: Boolean = true,
        stepCageHeightMm: Double = 0.0,
        stepCageLengthMm: Double = 0.0,
        /** 0 = blank input: the label leaves spacing out. Height and length of 0 = derived from the stair design. */
        stepCageSpacingMm: Double = 0.0,
        /** Step bar and cage bar diameters and the step bar spacing across the width: user inputs; 0 = blank, so no row and no size label. */
        stepBarDiaMm: Double = 0.0,
        stepBarSpacingMm: Double = 0.0,
        stepCageDiaMm: Double = 0.0,
        /** Top-bar extension from the support; 0 = use L/4 of the flight length. */
        topExtensionMm: Double = 0.0
    ): DxfDrawable = DxfDrawable { ex ->
        require(steps > 0 && treadCount > 0 && (steps == treadCount || steps == treadCount + 1))
        // Stirrup cage per step, sized from the stair design: height = waist thickness less cover top and bottom (perpendicular to the slope),
        // length = one step along the slope less cover at both ends, so the cages sit side by side. A user input overrides either value.
        val cageDerivedH = stepCageHeightMm <= 0.0
        val cageDerivedL = stepCageLengthMm <= 0.0
        val cageH = if (cageDerivedH) (waistThicknessMm - 2.0 * coverMm).coerceAtLeast(100.0) else stepCageHeightMm
        val cageL = if (cageDerivedL) (kotlin.math.hypot(runMm / treadCount, riseMm) - 2.0 * coverMm).coerceAtLeast(100.0) else stepCageLengthMm
        val totalRise = riseMm * steps
        val landLen = landingLengthMm.coerceAtLeast(0.0)
        ex.sheetFrame(runMm + landLen, totalRise + waistThicknessMm)
        val stepRun = runMm / treadCount
        val profile = ArrayList<Pair<Double, Double>>(steps * 2 + 2)
        profile += 0.0 to waistThicknessMm
        for (i in 0 until steps) {
            val x0 = i * stepRun
            profile += x0 to (waistThicknessMm + i * riseMm)
            profile += x0 to (waistThicknessMm + (i + 1) * riseMm)
        }
        profile += runMm to (waistThicknessMm + totalRise)
        ex.addPolyline(profile, "SLABS", closed = false)
        // Soffit of the flight and the landing (the design reference: section with main bars at the soffit, hooked at the supports).
        ex.addPolyline(listOf(0.0 to 0.0, runMm to totalRise), "SLABS", closed = false)
        ex.addPolyline(listOf(0.0 to 0.0, 0.0 to waistThicknessMm), "SLABS", closed = false)
        if (landLen > 0.0 && landingThicknessMm > 0.0) {
            val top = totalRise + waistThicknessMm
            ex.addPolyline(
                listOf(runMm to top, runMm + landLen to top, runMm + landLen to top - landingThicknessMm, runMm to top - landingThicknessMm),
                "SLABS", closed = false
            )
        }
        // Main bar: one polyline along the soffit at cover, with a vertical hook at each end.
        val barLen = kotlin.math.hypot(runMm, totalRise)
        val ux = runMm / barLen
        val uy = totalRise / barLen
        val nx = -uy
        val ny = ux
        val off = coverMm + barDiaMm / 2.0
        val hook = (waistThicknessMm - 2.0 * coverMm).coerceAtLeast(0.0)
        val x0 = off * nx
        val y0 = off * ny
        val x1 = runMm + off * nx
        val y1 = totalRise + off * ny
        ex.addPolyline(listOf(x0 to (y0 + hook), x0 to y0, x1 to y1, x1 to (y1 + hook)), "0_REBAR_BOTTOM", closed = false)
        // Top bars at both supports (the design reference Sec 1-1: hooked top bar at the support and into the landing).
        // Size from the calc (ECP 203-2025 Eq. 6-2); extension = max(L/4 of the flight length, development length per ECP 4-2-5-1).
        if (topBarDiaMm > 0.0) {
            val ot = waistThicknessMm * ux - off
            val ext = if (topExtensionMm > 0.0) topExtensionMm.coerceAtMost(barLen / 2.0) else (barLen / 4.0).coerceAtMost(barLen / 2.0)
            val tx0 = ot * nx
            val ty0 = ot * ny
            ex.addPolyline(listOf(tx0 to (ty0 - hook), tx0 to ty0, ext * ux + tx0 to ext * uy + ty0), "0_REBAR_TOP", closed = false)
            val sx = (barLen - ext) * ux + tx0
            val sy = (barLen - ext) * uy + ty0
            ex.addPolyline(listOf(sx to sy, runMm + tx0 to totalRise + ty0, runMm + tx0 to (totalRise + ty0 - hook)), "0_REBAR_TOP", closed = false)
        }
        // Step bar at every step: up the riser and along the tread nose (the design reference: one bar per step with links).
        if (stepBarDiaMm > 0.0) {
            for (i in 0 until steps) {
                val xs = i * stepRun + coverMm
                val yTop = waistThicknessMm + (i + 1) * riseMm - coverMm
                val yBase = waistThicknessMm + i * riseMm - coverMm
                ex.addPolyline(listOf(xs to (yBase.coerceAtLeast(0.0)), xs to yTop, (i + 1) * stepRun - coverMm to yTop), "0_REBAR_DISTRIBUTION", closed = false)
            }
        }
        // Landing bottom bar (preliminary design) with hooks.
        if (landLen > 0.0 && landingThicknessMm > 0.0 && landingBarDiaMm > 0.0) {
            val top = totalRise + waistThicknessMm
            val yl = top - landingThicknessMm + coverMm + landingBarDiaMm / 2.0
            ex.addPolyline(
                listOf(runMm to (yl + hook.coerceAtMost(landingThicknessMm - 2 * coverMm)), runMm to yl, runMm + landLen - coverMm to yl, runMm + landLen - coverMm to (yl + hook.coerceAtMost(landingThicknessMm - 2 * coverMm))),
                "0_REBAR_BOTTOM", closed = false
            )
        }
        // Distribution bars: sections (dots) just above the main bar, at the adopted spacing.
        if (distBarDiaMm > 0.0 && distBarSpacingMm > 0.0) {
            var d = coverMm
            val step = distBarSpacingMm.coerceAtLeast(50.0)
            val o2 = off + barDiaMm / 2.0 + distBarDiaMm / 2.0
            while (d <= barLen - coverMm) {
                ex.rebar(d * ux + o2 * nx, d * uy + o2 * ny, distBarDiaMm)
                d += step
            }
        }
        // Stirrup cage at every step, drawn on the slope: closed stirrup with hooks, sized from the stair design.
        // No diameter, spacing or count is defined unless the user enters them.
        if (stepCage) {
            val stepLen = kotlin.math.hypot(stepRun, riseMm)
            for (i in 0 until treadCount) {
                val a0 = i * stepLen
                if (a0 + cageL > barLen) break
                val ox = a0 * ux + coverMm * nx
                val oy = a0 * uy + coverMm * ny
                val pts = closedStirrupPath(cageL, cageH, STAIR_CAGE_HOOK_MM).map { (px, py) -> ox + px * ux + py * nx to oy + px * uy + py * ny }
                ex.addPolyline(pts, "0_STAIR_CAGE", closed = false)
            }
        }
        dimensionOutline(ex, runMm + landLen, totalRise + waistThicknessMm)
        // Mark callouts on the elevation (same numbers as the bar shapes panel).
        run {
            val r = (totalRise / 22.0).coerceIn(60.0, 140.0)
            val showShapes = distBarDiaMm > 0.0 && stairWidthMm > 0.0
            // 1 main bar: callout below the soffit at 40% of the flight.
            val t1 = barLen * 0.4
            callout(ex, "1", t1 * ux + off * nx + nx * (-r * 3.0), t1 * uy + off * ny + ny * (-r * 3.0), t1 * ux + off * nx, t1 * uy + off * ny, r)
            if (topBarDiaMm > 0.0) {
                val ot = waistThicknessMm * ux - off
                val ext = if (topExtensionMm > 0.0) topExtensionMm.coerceAtMost(barLen / 2.0) else (barLen / 4.0).coerceAtMost(barLen / 2.0)
                val t2 = ext * 0.5
                val px = t2 * ux + ot * nx
                val py = t2 * uy + ot * ny
                callout(ex, "2", px + nx * r * 3.0, py + ny * r * 3.0, px, py, r)
            }
            if (landLen > 0.0 && landingThicknessMm > 0.0 && landingBarDiaMm > 0.0) {
                val ly = totalRise + waistThicknessMm - landingThicknessMm + coverMm + landingBarDiaMm / 2.0
                callout(ex, "5", runMm + landLen * 0.5, ly - r * 3.0, runMm + landLen * 0.5, ly, r)
            }
            if (stepCage && treadCount > 6) {
                val sl = kotlin.math.hypot(stepRun, riseMm)
                val c7 = sl * 5.5 + cageL / 2.0
                val qx7 = c7 * ux + (coverMm + cageH) * nx
                val qy7 = c7 * uy + (coverMm + cageH) * ny
                callout(ex, "7", qx7 + nx * r * 3.6, qy7 + ny * r * 3.6, qx7, qy7, r * 1.4)
            }
            if (showShapes) {
                val d3 = barLen * 0.65
                val o2 = off + barDiaMm / 2.0 + distBarDiaMm / 2.0
                val qx = d3 * ux + o2 * nx
                val qy = d3 * uy + o2 * ny
                callout(ex, "3", qx + nx * (-r * 5.0), qy + ny * (-r * 5.0), qx, qy, r)
                val i4 = steps / 2
                val sx4 = i4 * stepRun + coverMm
                val sy4 = waistThicknessMm + (i4 + 1) * riseMm - coverMm
                callout(ex, "4", sx4 + stepRun * 0.5, sy4 + r * 3.0, sx4 + stepRun * 0.5, sy4, r)
            }
        }
        // Plan view above the section (the design reference: plan with main bars, secondary bars, top bars and the step lines).
        // Bar positions come from the calc spacing; lengths are plan dimensions, not cutting lengths.
        var sheetH = totalRise + waistThicknessMm
        if (stairWidthMm > 0.0) {
            val py0 = sheetH + 400.0
            val w = stairWidthMm
            val th = (minOf(runMm, w) / 14.0).coerceIn(25.0, 70.0)
            ex.addText(0.0, py0 + w + th * 1.5, "PLAN VIEW", th, "TEXT")
            ex.addPolyline(listOf(0.0 to py0, runMm to py0, runMm to py0 + w, 0.0 to py0 + w), "SLABS", closed = true)
            for (i in 1 until treadCount) {
                val x = i * stepRun
                ex.addLine2D(x, py0, x, py0 + w, "SLABS")
            }
            // Cage across the step width at every step (axis across the width).
            if (stepCage) {
                for (i in 0 until treadCount) {
                    val cx0 = i * stepRun + coverMm
                    val cx1 = (cx0 + cageL).coerceAtMost(runMm - coverMm)
                    ex.addPolyline(listOf(cx0 to py0 + coverMm, cx1 to py0 + coverMm, cx1 to py0 + w - coverMm, cx0 to py0 + w - coverMm), "0_STAIR_CAGE", closed = true)
                }
                ex.addText(0.0, py0 + w + th * 3.2, "7 = STIRRUP CAGE PER STEP, ${fmt(cageH)} x ${fmt(cageL)} MM" + (if (stepCageDiaMm > 0.0) " | Ø${fmt(stepCageDiaMm)}" else "") + (if (stepCageSpacingMm > 0.0) " | SPACING ${fmt(stepCageSpacingMm)} MM" else ""), th * 0.8, "TEXT")
            }
            // Main bars: along the flight, at the calc spacing, across the width.
            if (barSpacingMm > 0.0) {
                val sp = barSpacingMm.coerceAtLeast(w / 40.0)
                var y = coverMm + sp / 2.0
                while (y <= w - coverMm) {
                    ex.addLine2D(coverMm, py0 + y, runMm - coverMm, py0 + y, "0_REBAR_BOTTOM")
                    y += sp
                }
            }
            // Secondary (distribution) bars: across the width, at the calc spacing along the flight.
            if (distBarDiaMm > 0.0 && distBarSpacingMm > 0.0) {
                val sp = distBarSpacingMm.coerceAtLeast(runMm / 60.0)
                var x = coverMm + sp / 2.0
                while (x <= runMm - coverMm) {
                    ex.addLine2D(x, py0 + coverMm, x, py0 + w - coverMm, "0_REBAR_DISTRIBUTION")
                    x += sp
                }
            }
            // Top bars at both supports, extension L/4 (derived, code page pending).
            if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0) {
                val ext = runMm / 4.0
                val sp = topBarSpacingMm.coerceAtLeast(w / 40.0)
                var y = coverMm + sp / 2.0
                while (y <= w - coverMm) {
                    ex.addLine2D(coverMm, py0 + y, ext, py0 + y, "0_REBAR_TOP")
                    ex.addLine2D(runMm - ext, py0 + y, runMm - coverMm, py0 + y, "0_REBAR_TOP")
                    y += sp
                }
            }
            ex.addText(runMm * 0.30, py0 + w + th * 1.5, "MAIN Ø${fmt(barDiaMm)} @ ${fmt(barSpacingMm)} | SECONDARY Ø${fmt(distBarDiaMm)} @ ${fmt(distBarSpacingMm)}" + (if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0) " | TOP Ø${fmt(topBarDiaMm)} @ ${fmt(topBarSpacingMm)}" else ""), th * 0.8, "TEXT")
            ex.addDimensionV(py0, py0 + w, runMm + 150.0, fmt(w), offset = 100.0)
            // Mark callouts on the plan (below the plan, leaders up to the bars).
            run {
                val r = (w / 14.0).coerceIn(40.0, 90.0)
                val cy = py0 - r * 2.2
                val ySec = py0 + coverMm + (barSpacingMm.coerceAtLeast(w / 40.0)) / 2.0
                callout(ex, "1", runMm * 0.45, cy, runMm * 0.45, ySec, r)
                if (stepCage && treadCount > 6) callout(ex, "7", runMm * 0.82, cy, runMm * 0.82, py0 + coverMm, r * 1.4)
                if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0) {
                    callout(ex, "2", runMm * 0.10, cy, runMm * 0.10, py0 + coverMm + topBarSpacingMm.coerceAtLeast(w / 40.0) / 2.0, r)
                }
                if (distBarDiaMm > 0.0) {
                    val sp = distBarSpacingMm.coerceAtLeast(runMm / 60.0)
                    val xs = coverMm + sp / 2.0 + sp * kotlin.math.floor(runMm * 0.65 / sp)
                    callout(ex, "3", xs, cy, xs, py0 + w * 0.5, r)
                    callout(ex, "4", stepRun * 3.0, cy, stepRun * 3.0, py0 + w * 0.8, r)
                }
            }
            sheetH = py0 + w + th * 3.0
        }
        // Bar shapes panel beside the drawing (the design reference: shapes with hooks and bends). Dimensions come from the calc and inputs.
        var sheetW = runMm + landLen
        if (barDiaMm > 0.0) {
            val hk = (waistThicknessMm - 2.0 * coverMm).coerceAtLeast(0.0)
            val shapes = ArrayList<BarShape>()
            val wStair = stairWidthMm
            fun nAcross(sp: Double): Int = if (sp > 0.0 && wStair > 0.0) kotlin.math.floor((wStair - 2.0 * coverMm) / sp).toInt() + 1 else 0
            val p1 = listOf(0.0 to hk, 0.0 to 0.0, barLen to 0.0, barLen to hk)
            shapes += BarShape("1", p1, barDiaMm, barSpacingMm, nAcross(barSpacingMm), cutMm = Detailing.cutLength(p1, barDiaMm))
            if (topBarDiaMm > 0.0) {
                val ext = if (topExtensionMm > 0.0) topExtensionMm.coerceAtMost(barLen / 2.0) else (barLen / 4.0).coerceAtMost(barLen / 2.0)
                val p2 = listOf(0.0 to -hk, 0.0 to 0.0, ext to 0.0)
                shapes += BarShape("2", p2, topBarDiaMm, topBarSpacingMm, 2 * nAcross(topBarSpacingMm), cutMm = Detailing.cutLength(p2, topBarDiaMm))
            }
            if (distBarDiaMm > 0.0 && stairWidthMm > 0.0) {
                val nd = if (distBarSpacingMm > 0.0) kotlin.math.floor((barLen - 2.0 * coverMm) / distBarSpacingMm).toInt() + 1 else 0
                shapes += BarShape("3", listOf(0.0 to 0.0, stairWidthMm - 2.0 * coverMm to 0.0), distBarDiaMm, distBarSpacingMm, nd, cutMm = stairWidthMm - 2.0 * coverMm)
            }
            if (stepBarDiaMm > 0.0) {
                val p4 = listOf(0.0 to 0.0, 0.0 to riseMm - coverMm, stepRun - 2.0 * coverMm to riseMm - coverMm)
                shapes += BarShape("4", p4, stepBarDiaMm, stepBarSpacingMm, if (stepBarSpacingMm > 0.0) steps * nAcross(stepBarSpacingMm) else 0, cutMm = Detailing.cutLength(p4, stepBarDiaMm))
            }
            if (landLen > 0.0 && landingThicknessMm > 0.0 && landingBarDiaMm > 0.0) {
                val lh = hk.coerceAtMost(landingThicknessMm - 2.0 * coverMm)
                val p5 = listOf(0.0 to lh, 0.0 to 0.0, landLen - coverMm to 0.0, landLen - coverMm to lh)
                shapes += BarShape("5", p5, landingBarDiaMm, landingBarSpacingMm, nAcross(landingBarSpacingMm), cutMm = Detailing.cutLength(p5, landingBarDiaMm))
            }
            // Cross-section 1-1 across the flight width (the design reference): main bars at the soffit, top bars, secondary bars across.
            var secRight = runMm + landLen + 500.0
            if (wStair > 0.0) {
                val sx0 = runMm + landLen + 600.0
                val sy0 = 700.0
                val th = 60.0
                val r = 55.0
                ex.addText(sx0, sy0 + waistThicknessMm + 420.0, "SECTION 1-1", th, "TEXT")
                ex.addPolyline(listOf(sx0 to sy0, sx0 + wStair to sy0, sx0 + wStair to sy0 + waistThicknessMm, sx0 to sy0 + waistThicknessMm), "SLABS", closed = true)
                ex.addDimensionH(sx0, sx0 + wStair, sy0 - 250.0, fmt(wStair), offset = 100.0)
                ex.addDimensionV(sy0, sy0 + waistThicknessMm, sx0 + wStair + 120.0, fmt(waistThicknessMm), offset = 100.0)
                val yb = sy0 + coverMm + barDiaMm / 2.0
                val spB = barSpacingMm.coerceAtLeast(wStair / 40.0)
                var xb = sx0 + coverMm + barDiaMm / 2.0
                var firstX = xb
                while (xb <= sx0 + wStair - coverMm) { ex.rebar(xb, yb, barDiaMm); xb += spB }
                if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0) {
                    val yt = sy0 + waistThicknessMm - coverMm - topBarDiaMm / 2.0
                    val spT = topBarSpacingMm.coerceAtLeast(wStair / 40.0)
                    var xt = sx0 + coverMm + topBarDiaMm / 2.0
                    while (xt <= sx0 + wStair - coverMm) { ex.rebar(xt, yt, topBarDiaMm); xt += spT }
                    callout(ex, "2", sx0 + wStair * 0.75, sy0 + waistThicknessMm + 260.0, sx0 + wStair * 0.75 - 40.0, yt, r)
                }
                if (distBarDiaMm > 0.0) {
                    val yd = yb + barDiaMm / 2.0 + distBarDiaMm / 2.0
                    ex.addLine2D(sx0 + coverMm, yd, sx0 + wStair - coverMm, yd, "0_REBAR_DISTRIBUTION")
                    callout(ex, "3", sx0 + wStair * 0.25, sy0 + waistThicknessMm + 260.0, sx0 + wStair * 0.25, yd, r)
                }
                callout(ex, "1", sx0 + wStair * 0.5, sy0 - 520.0, firstX + spB * kotlin.math.floor(wStair * 0.5 / spB), yb, r)
                secRight = sx0 + wStair + 700.0
            }
            if (stepCage) {
                val cageCount = if (stepCageDiaMm > 0.0 && stepCageSpacingMm > 0.0) treadCount * nAcross(stepCageSpacingMm) else 0
                val cageCut = if (stepCageDiaMm > 0.0) Detailing.stirrupCut(cageL, cageH, stepCageDiaMm) else 0.0
                shapes += BarShape("7", closedStirrupPath(cageL, cageH, STAIR_CAGE_HOOK_MM), stepCageDiaMm, stepCageSpacingMm, cageCount, setOf(3, 4, 5), cageCut, mapOf(0 to "hook"),
                    listOf(if (cageDerivedH && cageDerivedL) "size from waist, cover and step" else "size: user input"))
            }
            // Supporting beam section with closed stirrup (the design reference Sec 3-3 Sec 1-1). Stirrup dia and spacing are user inputs.
            if (beam != null && beam.stirrupDiaMm > 0.0 && beam.stirrupSpacingMm > 0.0) {
                val bx0 = secRight + 100.0
                val by0 = 700.0
                val th = 60.0
                val cw = beam.widthMm - 2.0 * beam.coverMm
                val ch = beam.depthMm - 2.0 * beam.coverMm
                val hookLen = Detailing.stirrupExt(beam.stirrupDiaMm)
                ex.addText(bx0, by0 + beam.depthMm + 420.0, "BEAM SECTION", th, "TEXT")
                ex.addPolyline(listOf(bx0 to by0, bx0 + beam.widthMm to by0, bx0 + beam.widthMm to by0 + beam.depthMm, bx0 to by0 + beam.depthMm), "SLABS", closed = true)
                ex.addDimensionH(bx0, bx0 + beam.widthMm, by0 - 250.0, fmt(beam.widthMm), offset = 100.0)
                ex.addDimensionV(by0, by0 + beam.depthMm, bx0 + beam.widthMm + 120.0, fmt(beam.depthMm), offset = 100.0)
                val st = closedStirrupPath(cw, ch, hookLen).map { (x, y) -> x + bx0 + beam.coverMm to y + by0 + beam.coverMm }
                ex.addPolyline(st, "0_REBAR_TOP", closed = false)
                callout(ex, "6", bx0 + beam.widthMm * 0.5, by0 + beam.depthMm + 300.0, bx0 + beam.coverMm, by0 + beam.depthMm * 0.5, 55.0)
                val nSt = if (beam.spanMm > 0.0) kotlin.math.floor(beam.spanMm / beam.stirrupSpacingMm).toInt() + 1 else 0
                shapes += BarShape("6", closedStirrupPath(cw, ch, hookLen), beam.stirrupDiaMm, beam.stirrupSpacingMm, nSt, closedStirrupNoLabel, Detailing.stirrupCut(cw, ch, beam.stirrupDiaMm))
                secRight = bx0 + beam.widthMm + 700.0
            }
            val panelW = maxOf(1800.0, (runMm + landLen) * 0.45)
            val panelLeft = secRight
            barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes, "BAR SHAPES")
            sheetW = panelLeft + panelW
        }
        ex.notes(title, sheetW, sheetH, "$steps risers / $treadCount treads", "", reviewNotes, topGap = 350.0)
    }

    /**
     * Tank section through the plan width: base slab, both walls (set on the wall centrelines 0 and [widthMm], as the engine measures
     * the span) and the bars the calc selected, with a bar schedule per 1 m run. Wall main bars sit on the water (inner) face and
     * run down into the base; base bars lie along the bottom. Bars are drawn straight: anchorage, laps and bends are not in the calc,
     * so the schedule is PRELIMINARY. Defaults keep the older call shape (base as thick as the wall, wall bars only).
     */
    fun tankSection(
        title: String,
        widthMm: Double,
        heightMm: Double,
        wallThicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        baseThicknessMm: Double = wallThicknessMm,
        baseBars: BarsPerM? = null,
        /** Horizontal wall bars, each face (cut across by the section, drawn as dots). Null = not drawn, not listed. */
        wallHDiaMm: Double? = null,
        wallHSpacingMm: Double? = null,
        view: SheetView = SheetView.ALL,
        /** Design water depth above the base top (mm); 0 = not recorded, water level not drawn. */
        waterDepthMm: Double = 0.0,
        /** Hydrostatic pressure at the base from the engine (kN/m2); 0 = not drawn. */
        basePressureKpa: Double = 0.0,
        /** Code lines for the notes block (clause or table the value comes from). */
        codeRefs: List<String> = emptyList(),
        /** English warnings that change how the sheet is read (caller passes exportWarnings). */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val showBars = view == SheetView.ALL || view == SheetView.REINFORCEMENT
        val showDims = view == SheetView.ALL || view == SheetView.SECTION || view == SheetView.PRESSURE
        val t = wallThicknessMm
        val tb = baseThicknessMm
        val c = coverMm
        val x0 = -t / 2.0
        val x1 = widthMm + t / 2.0
        val totalH = tb + heightMm
        val big = maxOf(x1 - x0, totalH)
        val r = (big * 0.018).coerceIn(25.0, 90.0)
        val dim = ((x1 - x0) * 0.08).coerceIn(60.0, 200.0)

        ex.addPolyline(listOf(x0 to 0.0, x1 to 0.0, x1 to tb, x0 to tb), "FOOTINGS", closed = true)
        ex.addPolyline(listOf(x0 to tb, x0 + t to tb, x0 + t to totalH, x0 to totalH), "WALLS", closed = true)
        ex.addPolyline(listOf(x1 - t to tb, x1 to tb, x1 to totalH, x1 - t to totalH), "WALLS", closed = true)

        val shapes = mutableListOf<BarShape>()
        // 1: wall main bars on the inner (water) face, down into the base.
        val xl = x0 + t - c - barDiaMm / 2.0
        val xr = x1 - t + c + barDiaMm / 2.0
        val lenW = totalH - 2.0 * c
        if (showBars) {
            ex.addLine2D(xl, c, xl, totalH - c, "REBAR")
            ex.addLine2D(xr, c, xr, totalH - c, "REBAR")
        }
        val nWall = if (barSpacingMm > 0.0) Math.round(1000.0 / barSpacingMm).toInt() else 0
        shapes += BarShape("1", listOf(0.0 to 0.0, 0.0 to lenW), barDiaMm, barSpacingMm, nWall, cutMm = lenW, basis = listOf("per 1 m run of wall, each wall"))
        if (showBars) callout(ex, "1", xl + (xr - xl) * 0.5, totalH * 0.6, xl, totalH * 0.6, r)
        // Horizontal wall bars (run along the wall, so the section cuts them): dots on both faces, wall bottom to top between covers.
        val hDraw = wallHDiaMm != null && wallHSpacingMm != null && wallHDiaMm > 0.0 && wallHSpacingMm > 0.0
        if (hDraw && showBars) {
            val hd = wallHDiaMm!!
            val hs = wallHSpacingMm!!
            val xs = listOf(
                xl - barDiaMm / 2.0 - hd / 2.0, x0 + c + hd / 2.0,
                xr + barDiaMm / 2.0 + hd / 2.0, x1 - c - hd / 2.0
            )
            var y = tb + c + hd / 2.0
            while (y <= totalH - c - hd / 2.0 + 1e-6) {
                for (x in xs) ex.addCircle(x, y, hd / 2.0, "REBAR")
                y += hs
            }
        }
        // 2: base bars along the bottom.
        if (baseBars != null && baseBars.countPerM > 0) {
            val y = c + baseBars.diaMm / 2.0
            if (showBars) ex.addLine2D(x0 + c, y, x1 - c, y, "REBAR")
            val len = x1 - x0 - 2.0 * c
            shapes += BarShape("2", listOf(0.0 to 0.0, len to 0.0), baseBars.diaMm, 1000.0 / baseBars.countPerM, baseBars.countPerM, cutMm = len, basis = listOf("per 1 m run of wall"))
            if (showBars) callout(ex, "2", (x0 + x1) / 2.0, -dim * 4.4, (x0 + x1) / 2.0, y, r)
        }

        if (showDims) {
            ex.addDimensionH(x0, x0 + t, -dim, fmt(t), offset = dim)
            ex.addDimensionH(x0 + t, x1 - t, -dim, fmt(widthMm - t), offset = dim)
            ex.addDimensionH(x1 - t, x1, -dim, fmt(t), offset = dim)
            ex.addDimensionH(x0, x1, -dim * 2.4, fmt(x1 - x0), offset = dim * 2.4)
            ex.addDimensionV(0.0, tb, x0 - dim, fmt(tb), offset = dim)
            ex.addDimensionV(tb, totalH, x0 - dim, fmt(heightMm), offset = dim)
            ex.addDimensionV(0.0, totalH, x0 - dim * 2.4, fmt(totalH), offset = dim * 2.4)
            // Water level, freeboard and the hydrostatic pressure diagram on the inner face of the left wall.
            val xi0 = x0 + t
            val xi1 = x1 - t
            if (waterDepthMm > 0.0 && waterDepthMm < heightMm) {
                val yW = tb + waterDepthMm
                ex.addLine2D(xi0, yW, xi1, yW, "DIMENSIONS")
                ex.addLine2D(xi0 + (xi1 - xi0) * 0.45, yW, xi0 + (xi1 - xi0) * 0.55, yW, "DIMENSIONS")
                ex.addText(xi0 + r * 1.5, yW + r * 0.5, "WATER LEVEL h=${fmt(waterDepthMm)} mm", r * 0.9, "TEXT")
                ex.addText(xi0 + r * 1.5, yW + r * 0.5 + r * 1.4, "FREEBOARD ${fmt(heightMm - waterDepthMm)} mm", r * 0.9, "TEXT")
                val pw = ((xi1 - xi0) * 0.2).coerceAtLeast(r * 4.0)
                ex.addPolyline(listOf(xi0 to yW, xi0 to tb, xi0 + pw to tb), "DIMENSIONS", closed = true)
                if (basePressureKpa > 0.0) ex.addText(xi0 + r * 1.5, tb + r * 1.2, "P AT BASE = ${"%.1f".format(basePressureKpa)} kN/m2", r * 0.9, "TEXT")
            }
            // Wall-base construction joint: the water-stop position is marked at the joint level on both walls.
            ex.addLine2D(x0 - r * 0.8, tb, x0 + t + r * 0.8, tb, "DIMENSIONS")
            ex.addLine2D(x1 - t - r * 0.8, tb, x1 + r * 0.8, tb, "DIMENSIONS")
            ex.addText(x0 + t + r * 1.5, tb - r * 1.6, "WATER-STOP AT WALL-BASE JOINT", r * 0.8, "TEXT")
        }

        val panelW = maxOf(1800.0, (x1 - x0) * 0.6)
        val panelLeft = x1 + r * 8.0
        if (showBars) barShapesPanel(ex, panelLeft, totalH, panelW, totalH, shapes, "BAR SHAPES (PER 1 m RUN OF WALL)")
        val sheetW = if (showBars) panelLeft + panelW - x0 else (x1 - x0) + dim * 8.0
        ex.notes(
            title, sheetW, totalH,
            "WALL ${fmt(t)} BASE ${fmt(tb)} mm",
            "",
            listOf(
                "WALL MAIN Ø${fmt(barDiaMm)} @ ${fmt(barSpacingMm)}, COVER ${fmt(c)} mm.",
            ) + (if (hDraw) listOf("WALL HORIZONTAL Ø${fmt(wallHDiaMm!!)} @ ${fmt(wallHSpacingMm!!)} EACH FACE (SHOWN AS DOTS).") else emptyList()) + listOf(
                "BARS ARE DRAWN STRAIGHT. ANCHORAGE, LAPS AND BENDS BY THE DETAILER. PRELIMINARY."
            ) + codeRefs + warningLines(warnings),
            topGap = dim * 5.0
        )
    }

    /** One pad of a strap footing: plan size, thickness and the bars the calc selected (same count each way). */
    data class StrapPad(val lengthMm: Double, val widthMm: Double, val thicknessMm: Double, val bars: Int, val diaMm: Double, val spacingMm: Double)

    /**
     * Strap footing sheet from the calc: plan (pad 1 flush with the property line, pad 2 centred on column 2, strap between, as
     * StrapFootingDesignEngine lays them out), strap longitudinal section, strap cross-section (x3) and a bar schedule.
     * Strap bars are drawn over the column spacing without anchorage and pad bars straight between covers: the calc has no
     * anchorage or bend data, so the schedule is PRELIMINARY.
     */
    fun strapFootingSheet(
        title: String,
        distanceMm: Double,
        col1WidthMm: Double, col1DepthMm: Double,
        col2WidthMm: Double, col2DepthMm: Double,
        pad1: StrapPad, pad2: StrapPad,
        strapWidthMm: Double, strapDepthMm: Double,
        coverMm: Double,
        topBars: Int, topDiaMm: Double,
        bottomBars: Int, bottomDiaMm: Double,
        stirrupDiaMm: Double, stirrupSpacingMm: Double,
        /** Steel yield in MPa; with [fcuMpa] and code = "ECP" the schedule splits bars over the 12 m stock with ECP lap splices. */
        fyMpa: Double = 0.0,
        /** Cube strength fcu in MPa (ECP pages). */
        fcuMpa: Double = 0.0,
        /** The code this element was designed under, from the design record; required, never inferred, "" = not recorded. "ECP" + [fyMpa] > 0 + [fcuMpa] > 0 engages the ECP stock-split laps. */
        code: String
    ): DxfDrawable = DxfDrawable { ex ->
        val c = coverMm
        val x1 = col1DepthMm / 2.0
        val x2 = x1 + distanceMm
        val planRight = x2 + pad2.lengthMm / 2.0
        val th = (planRight / 70.0).coerceIn(25.0, 150.0)
        val k = 3.0
        val dBeam = strapDepthMm
        val maxW = maxOf(pad1.widthMm, pad2.widthMm)
        val planCy = dBeam + th * 20.0 + maxW / 2.0

        // PLAN
        ex.addText(0.0, planCy + maxW / 2.0 + th * 2.5, "PLAN", th * 1.2, "TEXT")
        ex.addLine2D(0.0, planCy - maxW / 2.0 - th * 2.0, 0.0, planCy + maxW / 2.0 + th * 2.0, "TEXT")
        ex.addText(th * 0.5, planCy + maxW / 2.0 + th * 1.0, "PROPERTY LINE", th * 0.8, "TEXT")
        ex.rect(0.0, planCy - pad1.widthMm / 2.0, pad1.lengthMm, pad1.widthMm, "FOOTINGS")
        ex.rect(x2 - pad2.lengthMm / 2.0, planCy - pad2.widthMm / 2.0, pad2.lengthMm, pad2.widthMm, "FOOTINGS")
        ex.rect(x1 - col1DepthMm / 2.0, planCy - col1WidthMm / 2.0, col1DepthMm, col1WidthMm, "COLUMNS")
        ex.rect(x2 - col2DepthMm / 2.0, planCy - col2WidthMm / 2.0, col2DepthMm, col2WidthMm, "COLUMNS")
        val strapX0 = pad1.lengthMm
        val strapX1 = x2 - pad2.lengthMm / 2.0
        if (strapX1 > strapX0) ex.rect(strapX0, planCy - strapWidthMm / 2.0, strapX1 - strapX0, strapWidthMm, "BEAMS")
        fun padMesh(px: Double, pw: Double, pl: Double, pwid: Double, n: Int) {
            if (n < 1) return
            val y0 = planCy - pwid / 2.0
            for (i in 0 until n) {
                val f = if (n == 1) 0.5 else i.toDouble() / (n - 1)
                ex.hLine(px + c, y0 + c + f * (pwid - 2 * c), px + pl - c, "REBAR")
                ex.vLine(px + c + f * (pl - 2 * c), y0 + c, y0 + pwid - c, "REBAR")
            }
        }
        padMesh(0.0, 0.0, pad1.lengthMm, pad1.widthMm, pad1.bars)
        padMesh(x2 - pad2.lengthMm / 2.0, 0.0, pad2.lengthMm, pad2.widthMm, pad2.bars)
        ex.addDimensionH(0.0, pad1.lengthMm, planCy - maxW / 2.0 - th * 3.0, fmt(pad1.lengthMm), offset = th * 2.0)
        // The column-centre dimension sits below the pad-length dimensions, and its extension lines stop one
        // dimension text height short of them: at offset th * 5.5 they ran through the pad-2 length text.
        ex.addDimensionH(x1, x2, planCy - maxW / 2.0 - th * 6.5, fmt(distanceMm), offset = th * 2.8)
        ex.addDimensionH(x2 - pad2.lengthMm / 2.0, planRight, planCy - maxW / 2.0 - th * 3.0, fmt(pad2.lengthMm), offset = th * 2.0)
        ex.addText(0.0, planCy - maxW / 2.0 - th * 9.0, "PAD 1 ${fmt(pad1.lengthMm)} x ${fmt(pad1.widthMm)} x ${fmt(pad1.thicknessMm)}   PAD 2 ${fmt(pad2.lengthMm)} x ${fmt(pad2.widthMm)} x ${fmt(pad2.thicknessMm)} mm", th * 0.9, "TEXT")

        // STRAP LONGITUDINAL SECTION (x from column 1 to column 2 centres, under the plan)
        ex.addText(x1, dBeam + th * 2.0, "STRAP LONGITUDINAL SECTION", th * 1.1, "TEXT")
        ex.rect(x1, 0.0, distanceMm, dBeam, "BEAMS")
        val yTop = dBeam - c - topDiaMm / 2.0
        val yBot = c + bottomDiaMm / 2.0
        ex.addLine2D(x1 + c, yTop, x2 - c, yTop, "REBAR_TOP")
        ex.addLine2D(x1 + c, yBot, x2 - c, yBot, "REBAR")
        if (stirrupSpacingMm > 0.0) {
            var sx = x1 + c
            while (sx <= x2 - c) { ex.vLine(sx, c, dBeam - c, "STIRRUPS"); sx += stirrupSpacingMm.coerceAtLeast(50.0) }
        }
        ex.addDimensionV(0.0, dBeam, x1 - th * 3.0, fmt(dBeam), offset = th * 3.0)

        // STRAP CROSS-SECTION x3
        val csx = planRight + th * 10.0
        ex.addText(csx, dBeam * k + th * 2.0, "STRAP SECTION (x3)", th * 1.1, "TEXT")
        ex.rect(csx, 0.0, strapWidthMm * k, dBeam * k, "BEAMS")
        val st = c + stirrupDiaMm / 2.0
        ex.rect(csx + st * k, st * k, (strapWidthMm - 2 * st) * k, (dBeam - 2 * st) * k, "STIRRUPS")
        fun barsRow(n: Int, dia: Double, yMm: Double) {
            if (n < 1) return
            val xa = c + stirrupDiaMm + dia / 2.0
            val xb = strapWidthMm - xa
            for (i in 0 until n) {
                val f = if (n == 1) 0.5 else i.toDouble() / (n - 1)
                ex.rebar(csx + (xa + f * (xb - xa)) * k, yMm * k, dia * k)
            }
        }
        barsRow(topBars, topDiaMm, dBeam - c - stirrupDiaMm - topDiaMm / 2.0)
        barsRow(bottomBars, bottomDiaMm, c + stirrupDiaMm + bottomDiaMm / 2.0)
        ex.addDimensionH(csx, csx + strapWidthMm * k, -th * 3.0, fmt(strapWidthMm), offset = th * 2.0)

        // SCHEDULE
        val shapes = mutableListOf<BarShape>()
        // ECP: a bar longer than the 12 m stock splits with ECP lap splices (segment line printed in the panel); other codes unchanged.
        fun pad(markX: String, markY: String, p: StrapPad) {
            if (p.bars < 1) return
            val lx = p.lengthMm - 2 * c
            val ly = p.widthMm - 2 * c
            val wx = Detailing.ecpStockWire(code, markX, lx, p.diaMm, fyMpa, fcuMpa, false)
            val wy = Detailing.ecpStockWire(code, markY, ly, p.diaMm, fyMpa, fcuMpa, false)
            shapes += BarShape(markX, listOf(0.0 to 0.0, lx to 0.0), p.diaMm, p.spacingMm, p.bars, cutMm = wx.first?.totalCutMm ?: lx, stock = wx.first, basis = listOfNotNull(wx.second))
            shapes += BarShape(markY, listOf(0.0 to 0.0, ly to 0.0), p.diaMm, p.spacingMm, p.bars, cutMm = wy.first?.totalCutMm ?: ly, stock = wy.first, basis = listOfNotNull(wy.second))
        }
        pad("1", "2", pad1)
        pad("3", "4", pad2)
        val lb = distanceMm - 2 * c
        val wire5 = Detailing.ecpStockWire(code, "5", lb, topDiaMm, fyMpa, fcuMpa, false)
        val wire6 = Detailing.ecpStockWire(code, "6", lb, bottomDiaMm, fyMpa, fcuMpa, false)
        if (topBars > 0) shapes += BarShape("5", listOf(0.0 to 0.0, lb to 0.0), topDiaMm, 0.0, topBars, cutMm = wire5.first?.totalCutMm ?: lb, stock = wire5.first, basis = listOfNotNull(wire5.second))
        if (bottomBars > 0) shapes += BarShape("6", listOf(0.0 to 0.0, lb to 0.0), bottomDiaMm, 0.0, bottomBars, cutMm = wire6.first?.totalCutMm ?: lb, stock = wire6.first, basis = listOfNotNull(wire6.second))
        if (stirrupDiaMm > 0.0 && stirrupSpacingMm > 0.0) {
            val cw = strapWidthMm - 2 * c
            val ch = dBeam - 2 * c
            val n = Math.floor(distanceMm / stirrupSpacingMm).toInt() + 1
            shapes += BarShape("7", closedStirrupPath(cw, ch, Detailing.stirrupExt(stirrupDiaMm)), stirrupDiaMm, stirrupSpacingMm, n, closedStirrupNoLabel, Detailing.stirrupCut(cw, ch, stirrupDiaMm))
        }
        // Mark callouts on the plan and on the strap section.
        val r = th * 1.1
        if (pad1.bars > 0) {
            callout(ex, "1", pad1.lengthMm * 0.5, planCy + maxW / 2.0 + th * 5.0, pad1.lengthMm * 0.5, planCy - pad1.widthMm / 2.0 + c, r)
            callout(ex, "2", pad1.lengthMm - c, planCy + maxW / 2.0 + th * 5.0 + 0.0, pad1.lengthMm - c, planCy + pad1.widthMm / 2.0 - c * 2.0, r)
        }
        if (pad2.bars > 0) {
            callout(ex, "3", x2 - pad2.lengthMm * 0.25, planCy + maxW / 2.0 + th * 5.0, x2 - pad2.lengthMm * 0.25, planCy - pad2.widthMm / 2.0 + c, r)
            callout(ex, "4", x2 + pad2.lengthMm * 0.25, planCy + maxW / 2.0 + th * 5.0, x2 + pad2.lengthMm * 0.25, planCy + pad2.widthMm / 2.0 - c, r)
        }
        if (topBars > 0) callout(ex, "5", x1 + distanceMm * 0.5, dBeam + th * 7.0, x1 + distanceMm * 0.5, yTop, r)
        if (bottomBars > 0) callout(ex, "6", x1 + distanceMm * 0.3, -th * 4.0, x1 + distanceMm * 0.3, yBot, r)
        if (stirrupSpacingMm > 0.0) callout(ex, "7", x1 + distanceMm * 0.7, -th * 4.0, x1 + distanceMm * 0.7 + 0.0, c + 0.0, r)

        val panelW = maxOf(2400.0, planRight * 0.3)
        val panelLeft = csx + strapWidthMm * k + th * 8.0
        val sheetH = planCy + maxW / 2.0 + th * 8.0
        barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes, "BAR SHAPES")
        ex.notes(
            title, panelLeft + panelW, sheetH,
            "STRAP FOOTING",
            "",
            listOf(
                "COVER ${fmt(c)} mm AS USED IN THE CALC (CODE COVER NOT VERIFIED).",
                "PAD BARS: ${pad1.bars} EACH WAY IN PAD 1, ${pad2.bars} EACH WAY IN PAD 2, STRAIGHT BETWEEN COVERS.",
                "STRAP BARS RUN THE COLUMN SPACING, NO ANCHORAGE DRAWN: DETAILER. PRELIMINARY."
            ),
            topGap = th * 4.0
        )
    }

    // ───────────────────────────────────────────────────────────────────────────
    // STEEL ELEMENTS
    // ───────────────────────────────────────────────────────────────────────────

    /** Steel I-section outline (flanges + web), drawn on a canvas wide enough that the notes and title block clear the section. */
    fun steelISection(
        title: String,
        heightMm: Double,
        widthMm: Double,
        webThicknessMm: Double,
        flangeThicknessMm: Double,
        summaryLines: List<String> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val canvasW = maxOf(widthMm, heightMm * 2.6)
        ex.sheetFrame(canvasW, heightMm)
        val fw = (widthMm - webThicknessMm) / 2.0
        // bottom flange
        ex.rect(0.0, 0.0, widthMm, flangeThicknessMm, "COLUMNS")
        // top flange
        ex.rect(0.0, heightMm - flangeThicknessMm, widthMm, flangeThicknessMm, "COLUMNS")
        // web
        ex.rect(fw, flangeThicknessMm, webThicknessMm, heightMm - 2 * flangeThicknessMm, "COLUMNS")
        dimensionOutline(ex, widthMm, heightMm)
        ex.notes(
            title, canvasW, heightMm,
            "h=${fmt(heightMm)} b=${fmt(widthMm)} mm", "tw=${fmt(webThicknessMm)} tf=${fmt(flangeThicknessMm)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Steel base plate: plate, anchor bolts and column footprint. */
    fun basePlate(
        title: String,
        plateWidthMm: Double,
        plateLengthMm: Double,
        plateThicknessMm: Double,
        boltDiaMm: Double,
        boltCount: Int,
        columnWidthMm: Double,
        columnDepthMm: Double,
        edgeDistanceMm: Double = 50.0
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(plateWidthMm, plateLengthMm)
        ex.rect(0.0, 0.0, plateWidthMm, plateLengthMm, "FOOTINGS")
        val cx = (plateWidthMm - columnWidthMm) / 2.0
        val cy = (plateLengthMm - columnDepthMm) / 2.0
        ex.rect(cx, cy, columnWidthMm, columnDepthMm, "COLUMNS")
        ex.perimeterPoints(
            edgeDistanceMm,
            edgeDistanceMm,
            plateWidthMm - 2 * edgeDistanceMm,
            plateLengthMm - 2 * edgeDistanceMm,
            boltCount
        ).forEach { (x, y) -> ex.rebar(x, y, boltDiaMm, "REBAR") }
        dimensionOutline(ex, plateWidthMm, plateLengthMm)
        ex.notes(title, plateWidthMm, plateLengthMm, "PLATE t=${fmt(plateThicknessMm)} mm", "$boltCount x Ø${fmt(boltDiaMm)}")
    }

    // ───────────────────────────────────────────────────────────────────────────
    // GENERIC FALLBACK
    // ───────────────────────────────────────────────────────────────────────────

    /** Generic rectangular element outline with a title. */
    fun generic(
        title: String,
        widthMm: Double,
        heightMm: Double,
        summaryLines: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        ex.sheetFrame(widthMm, heightMm)
        ex.rect(0.0, 0.0, widthMm, heightMm, "0")
        dimensionOutline(ex, widthMm, heightMm)
        ex.notes(
            title, widthMm, heightMm,
            "W=${fmt(widthMm)} mm", "H=${fmt(heightMm)} mm",
            summaryLines
        )
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PRIVATE DRAWING HELPERS
    // ───────────────────────────────────────────────────────────────────────────

    /** Overall width/height dimensions placed below and to the left of the element. */
    /** Diagonal hatch (top-left to bottom-right) clipped to a rectangle, for the soil band under a footing section. */
    private fun hatchBand(ex: DxfExporter, x: Double, y: Double, w: Double, h: Double, spacing: Double, layer: String) {
        ex.rect(x, y, w, h, layer)
        val sp = spacing.coerceAtLeast(1.0)
        var c = x + y
        val cMax = x + w + y + h
        while (c <= cMax) {
            // Line x + yy = c clipped to the rect: collect the edge intersections that fall inside.
            val pts = ArrayList<Pair<Double, Double>>(4)
            val yAtLeft = c - x
            if (yAtLeft in y..(y + h)) pts += x to yAtLeft
            val yAtRight = c - (x + w)
            if (yAtRight in y..(y + h)) pts += (x + w) to yAtRight
            val xAtBottom = c - y
            if (xAtBottom in x..(x + w)) pts += xAtBottom to y
            val xAtTop = c - (y + h)
            if (xAtTop in x..(x + w)) pts += xAtTop to (y + h)
            if (pts.size >= 2) ex.addLine2D(pts[0].first, pts[0].second, pts[1].first, pts[1].second, layer)
            c += sp
        }
    }

    private fun dimensionOutline(ex: DxfExporter, widthMm: Double, heightMm: Double, x0: Double = 0.0) {
        val dim = (minOf(widthMm, heightMm) * 0.22).coerceIn(30.0, 180.0)
        ex.addDimensionH(x0, x0 + widthMm, -dim, fmt(widthMm), offset = dim)
        ex.addDimensionV(0.0, heightMm, x0 - dim, fmt(heightMm), offset = dim)
    }

    private fun fmt(v: Double): String =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString() else String.format(java.util.Locale.US, "%.1f", v)

    private fun DxfExporter.rect(x: Double, y: Double, w: Double, h: Double, layer: String) {
        addLine2D(x, y, x + w, y, layer)
        addLine2D(x + w, y, x + w, y + h, layer)
        addLine2D(x + w, y + h, x, y + h, layer)
        addLine2D(x, y + h, x, y, layer)
    }

    // Beam support symbols on the BEAMS layer; s is the symbol unit (scaled with the sheet).

    /** Ground line with tick hatching under a beam support. */
    private fun beamGroundLine(ex: DxfExporter, x: Double, y: Double, s: Double) {
        ex.addLine2D(x - 1.6 * s, y, x + 1.6 * s, y, "BEAMS")
        for (i in 0..4) {
            val hx = x - 1.6 * s + i * (3.2 * s / 4.0)
            ex.addLine2D(hx, y, hx - 0.25 * s, y - 0.2 * s, "BEAMS")
        }
    }

    /** Pin support under the beam end at (x, beamBottomY): triangle, one circle, ground line. */
    private fun beamPinSupport(ex: DxfExporter, x: Double, beamBottomY: Double, s: Double) {
        ex.addPolyline(listOf(x to beamBottomY, x - 0.7 * s to beamBottomY - s, x + 0.7 * s to beamBottomY - s), "BEAMS", closed = true)
        ex.addCircle(x, beamBottomY - 1.28 * s, 0.2 * s, "BEAMS")
        beamGroundLine(ex, x, beamBottomY - 1.75 * s, s)
    }

    /** Roller support under the beam end at (x, beamBottomY): triangle, two circles, ground line. */
    private fun beamRollerSupport(ex: DxfExporter, x: Double, beamBottomY: Double, s: Double) {
        ex.addPolyline(listOf(x to beamBottomY, x - 0.7 * s to beamBottomY - s, x + 0.7 * s to beamBottomY - s), "BEAMS", closed = true)
        ex.addCircle(x - 0.35 * s, beamBottomY - 1.2 * s, 0.2 * s, "BEAMS")
        ex.addCircle(x + 0.35 * s, beamBottomY - 1.2 * s, 0.2 * s, "BEAMS")
        beamGroundLine(ex, x, beamBottomY - 1.75 * s, s)
    }

    /** Fixed (wall) support at a beam end: a wall strip outside the end face with hatch on its outer side. */
    private fun beamFixedWall(ex: DxfExporter, x: Double, beamBottomY: Double, depthMm: Double, s: Double, left: Boolean) {
        val wt = 0.32 * s
        val yBot = beamBottomY - 0.15 * depthMm
        val h = depthMm * 1.3
        val wx = if (left) x - wt else x
        ex.rect(wx, yBot, wt, h, "BEAMS")
        ex.addLine2D(x, yBot, x, yBot + h, "BEAMS")
        val steps = 7
        for (i in 0..steps) {
            val hy = yBot + i * h / steps
            if (left) ex.addLine2D(wx - 0.5 * s, hy + 0.18 * s, wx, hy, "BEAMS")
            else ex.addLine2D(wx + wt, hy, wx + wt + 0.5 * s, hy + 0.18 * s, "BEAMS")
        }
    }

    private fun DxfExporter.stirrupRect(x: Double, y: Double, w: Double, h: Double) {
        rect(x, y, w, h, "STIRRUPS")
    }

    private fun DxfExporter.rebar(x: Double, y: Double, dia: Double, layer: String = "REBAR") {
        addCircle(x, y, (dia / 2.0).coerceAtLeast(1.0), layer)
    }

    private fun DxfExporter.hLine(x1: Double, y: Double, x2: Double, layer: String) {
        addLine2D(x1, y, x2, y, layer)
    }

    private fun DxfExporter.vLine(x: Double, y1: Double, y2: Double, layer: String) {
        addLine2D(x, y1, x, y2, layer)
    }

    /** Kept for call-site compatibility: the full sheet is drawn by [notes]. */
    private fun DxfExporter.sheetFrame(contentWidth: Double, contentHeight: Double) {
        // Intentionally empty — [notes] draws the sheet border and title block once
        // the element dimensions are known, avoiding a duplicated outline.
    }

    /**
     * Stirrup and bracket shapes drawn in the design reference (stairs book) and.
     * Dimensions are the clear stirrup size (section size minus 2 x cover) and the hook tail length given by the caller.
     */
    /** Closed rectangular stirrup, both tails turned into the core (135 degree hook), as in Sec 3-3 / Sec 1-1 beam stirrup. */
    fun closedStirrupPath(w: Double, h: Double, hook: Double): List<Pair<Double, Double>> {
        val t = hook * 0.7071
        val e = hook * 0.35
        return listOf(t to h - t, 0.0 to h, 0.0 to 0.0, w to 0.0, w to h, e to h, e + t to h - t)
    }

    /** Segment indexes to leave unlabelled for [closedStirrupPath] (right side, top edge, second tail repeat the labelled ones). */
    val closedStirrupNoLabel: Set<Int> = setOf(3, 4, 5)

    /** Stair step stirrup cage hook tail; the size is derived from the stair design (waist, cover, step), the user may override it. Hook tail is drawn for shape only. */
    const val STAIR_CAGE_H_MM = 250.0
    const val STAIR_CAGE_LEN_MM = 400.0
    const val STAIR_CAGE_HOOK_MM = 80.0

    /** U stirrup with horizontal hooks turned outward at the top, for the web of a T beam under a slab. */
    fun uStirrupPath(w: Double, h: Double, hook: Double): List<Pair<Double, Double>> =
        listOf(-hook to h, 0.0 to h, 0.0 to 0.0, w to 0.0, w to h, w + hook to h)

    /** U bracket bar (horizontal steel at the flight sides wide-column brackets). */
    fun bracketPath(w: Double, leg: Double, hook: Double = 0.0): List<Pair<Double, Double>> =
        if (hook > 0.0) listOf(hook to leg, 0.0 to leg, 0.0 to 0.0, w to 0.0, w to leg, w - hook to leg)
        else listOf(0.0 to leg, 0.0 to 0.0, w to 0.0, w to leg)

    /** Supporting beam of a beam-supported stair (user inputs). Stirrup size and spacing are user inputs, not designed. */
    data class StairBeam(
        val widthMm: Double, val depthMm: Double, val coverMm: Double,
        val stirrupDiaMm: Double, val stirrupSpacingMm: Double, val spanMm: Double
    )

    /** One bar mark for the bar shapes panel: a path in real millimetres (bend points in order) plus its schedule data. */
    data class BarShape(
        val mark: String,
        val path: List<Pair<Double, Double>>,
        val diameterMm: Double,
        val spacingMm: Double = 0.0,
        val count: Int = 0,
        /** Segment indexes whose length label is left out (repeated or tiny segments). */
        val noLabel: Set<Int> = emptySet(),
        /** Cutting length in mm (hooks, bends and laps included) when the caller computed it; otherwise the drawn path length. */
        val cutMm: Double = 0.0,
        /** Replacement length labels by segment index (for example "75 135deg" on a hook leg). */
        val labels: Map<Int, String> = emptyMap(),
        /** Cut-length basis printed under the shape, one short line each. */
        val basis: List<String> = emptyList(),
        /** Same points as path but spaced for readability (not to scale); labels still use the real path lengths. */
        val drawPath: List<Pair<Double, Double>>? = null,
        /** Stock-length split with lap splices when the bar is longer than the stock (see [Detailing.stockSplit]). */
        val stock: Detailing.StockSplit? = null,
        /** Row weight from the caller's own arithmetic (the shared slab helper's d^2/162); 0 = the panel computes kg per metre. */
        val weightKg: Double = 0.0
    )

    /**
     * Bar detailing values and cutting lengths. Bend and hook constants are SBC 304-CR-2018 (Chapter 25).
     * Lap splices: SBC path needs cylinder f'c; the ECP path works from cube fcu directly. ECP 203-2025:
     * development length lb per clause 4-2-5-4-1 (Eq. 4-66/4-67 with Tables 4-7, 4-8 and 4-9), delegated to
     * RcDevelopmentLength.ecpTension, the single ECP implementation; lap = 1.3 x lb per clause 4-2-5-4-1
     * (verified on the code scan, printed eq. 4-57/4-58).
     * PRELIMINARY: the fabricator confirms bend allowances.
     */
    object Detailing {
        const val STOCK_MM = 12000.0 // 12 m commercial stock bar length, the project owner's rule (Dec 3); not a code value
        /** Minimum inside bend diameter for main bars, Table 25.3.1. */
        fun mainBendDia(db: Double) = db * (if (db <= 25.0) 6.0 else if (db <= 36.0) 8.0 else 10.0)
        /** Stirrup/tie 135 degree hook: inside bend diameter 4 db (dia 10-16) or 6 db (dia 18-25), Table 25.3.2. */
        fun stirrupBendDia(db: Double) = db * (if (db <= 16.0) 4.0 else 6.0)
        /** Stirrup/tie 135 degree hook straight extension: greater of 6 db and 75 mm, Table 25.3.2. */
        fun stirrupExt(db: Double) = maxOf(6.0 * db, 75.0)
        /** Length lost at one 90 degree bend when bar legs are measured to the outside corner. */
        fun bendDeduction90(db: Double, bendDia: Double): Double {
            val ri = bendDia / 2.0
            return 2.0 * (ri + db) - (Math.PI / 2.0) * (ri + db / 2.0)
        }
        /** Cutting length of a bar bent at right angles (path legs measured out to out). */
        fun cutLength(path: List<Pair<Double, Double>>, db: Double, bendDia: Double = mainBendDia(db)): Double {
            var total = 0.0
            var bends = 0
            for (k in 0 until path.size - 1) total += kotlin.math.hypot(path[k + 1].first - path[k].first, path[k + 1].second - path[k].second)
            for (k in 1 until path.size - 1) {
                val ax = path[k].first - path[k - 1].first; val ay = path[k].second - path[k - 1].second
                val bx = path[k + 1].first - path[k].first; val by = path[k + 1].second - path[k].second
                val cos = (ax * bx + ay * by) / (kotlin.math.hypot(ax, ay) * kotlin.math.hypot(bx, by))
                if (kotlin.math.abs(cos) < 0.2) bends++
            }
            return total - bends * bendDeduction90(db, bendDia)
        }
        /**
         * Closed stirrup, outside dimensions w x h, two 135 degree hooks: centreline perimeter, less the four 90 degree bends,
         * plus two (135 degree arc + extension). Rounded up to 10 mm.
         */
        fun stirrupCut(w: Double, h: Double, db: Double): Double {
            val bd = stirrupBendDia(db)
            val rc = bd / 2.0 + db / 2.0
            val per = 2.0 * (w - db) + 2.0 * (h - db)
            val corners = 4.0 * (2.0 * rc - (Math.PI / 2.0) * rc)
            val hook = 2.0 * ((135.0 / 180.0) * Math.PI * rc + stirrupExt(db))
            return kotlin.math.ceil((per - corners + hook) / 10.0) * 10.0
        }
        /** Tension development length, SBC 304-CR-2018 Table 25.4.2.2 (good-spacing row), psi_e = 1, lambda = 1. */
        fun ld(db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Double {
            val k = if (db <= 20.0) 2.1 else 1.7
            val psiT = if (top) 1.3 else 1.0
            val psiS = if (db <= 20.0) 0.8 else 1.0
            val base = fyMpa * psiT * 1.0 * psiS / (k * kotlin.math.sqrt(fcPrimeMpa)) * db
            return maxOf(base, 300.0)
        }
        /**
         * Tension development length from cube strength, ECP 203-2025 clause 4-2-5-4-1 (Eq. 4-66/4-67 with
         * Tables 4-7, 4-8 and 4-9; minimum the greater of 40 db and 300 mm). One-line delegate to
         * [com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension], the canonical ECP
         * implementation - no second copy of the formula here.
         */
        fun ldEcp(db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Double =
            com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, db, top).length

        /** Largest bar diameter that may be lap spliced, ECP 203-2025 4-2-5-4-1; larger bars take welded or mechanical splices. */
        const val MAX_LAP_DIA_MM = 32.0

        /**
         * ECP lap splice length = 1.3 x lb, ECP 203-2025 4-2-5-4-1 (verified on the code scan, printed
         * eq. 4-57/4-58): every cut lands all splices of the bar at the same section, the case that takes
         * the 1.3 multiplier. Bars over [MAX_LAP_DIA_MM] may not be lap spliced at all (coupler or weld) -
         * [ecpStockWire] turns that case into a printed warning instead of a lapped schedule.
         */
        fun lapEcp(db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Double = 1.3 * ldEcp(db, fyMpa, fcuMpa, top)

        /**
         * ECP production wiring of one bar to the 12 m stock: the split to schedule, or the warning the sheet
         * prints instead. A null pair for any other code, missing strengths, or a bar that fits the stock, so
         * non-ECP sheets stay byte-identical. A bar over [MAX_LAP_DIA_MM] longer than the stock may not be lap
         * spliced (ECP 203-2025 4-2-5-4-1): no split is computed and the warning sends the fabricator to
         * welded or mechanical splices.
         */
        fun ecpStockWire(code: String, mark: String, requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Pair<StockSplit?, String?> {
            if (code != "ECP" || fyMpa <= 0.0 || fcuMpa <= 0.0 || requiredMm <= STOCK_MM) return null to null
            if (db > MAX_LAP_DIA_MM) {
                return null to ("MARK " + mark + " Ø" + Math.round(db) + ": BAR " + Math.round(requiredMm) + " mm LONGER THAN THE 12 m STOCK; LAP SPLICES NOT PERMITTED OVER Ø" + Math.round(MAX_LAP_DIA_MM) + " (ECP 203-2025 4-2-5-4-1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
            }
            return stockSplit(requiredMm, db, fyMpa, fcuMpa, 0.0, top) to null
        }

        /** Real cut of one bar that must cover [requiredMm]: segments of at most [STOCK_MM] joined by lap splices. */
        data class StockSplit(
            val lapMm: Double,
            val laps: Int,
            /** Segment lengths in mm, each at most STOCK_MM, summing to requiredMm + laps x lapMm. */
            val segments: List<Double>,
            /** Splice centre positions in mm from the bar start. */
            val spliceCentres: List<Double>
        ) {
            val totalCutMm: Double get() = segments.sum()
        }

        /**
         * Splits a bar of required length [requiredMm] into stock segments with laps. ECP (fcuMpa > 0) uses
         * [lapEcp]; SBC/ACI (fcPrimeMpa > 0) uses Class B = 1.3 ld (Table 25.5.2.1, at least 300 mm).
         * Null when no strength is known or the bar fits the stock: nothing is invented then.
         */
        fun stockSplit(requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, fcPrimeMpa: Double, top: Boolean): StockSplit? {
            if (requiredMm <= STOCK_MM || fyMpa <= 0.0 || (fcuMpa <= 0.0 && fcPrimeMpa <= 0.0)) return null
            val lap = if (fcuMpa > 0.0) lapEcp(db, fyMpa, fcuMpa, top) else maxOf(1.3 * ld(db, fyMpa, fcPrimeMpa, top), 300.0)
            if (lap >= STOCK_MM) return null
            val laps = kotlin.math.ceil((requiredMm - STOCK_MM) / (STOCK_MM - lap)).toInt()
            val segs = ArrayList<Double>()
            var remaining = requiredMm + laps * lap
            while (remaining > STOCK_MM) { segs += STOCK_MM; remaining -= STOCK_MM }
            segs += remaining
            val centres = (1..laps).map { it * STOCK_MM - lap / 2.0 }
            return StockSplit(lap, laps, segs, centres)
        }

        /** Cutting length with lap splices when the bar exceeds the stock length (see [stockSplit]). */
        fun withLaps(cut: Double, db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Pair<Double, Int> {
            val sp = stockSplit(cut, db, fyMpa, 0.0, fcPrimeMpa, top) ?: return cut to 0
            return sp.totalCutMm to sp.laps
        }
        fun kgPerM(db: Double) = db * db * 0.006165
        /** Compression development length ldc, SBC 304-CR-2018 25.4.9.1 and 25.4.9.2 (psi_r = 1.0 as 25.4.9.3 permits, lambda = 1.0), printed pp.203-204 and 214; sqrt(f'c) not above 8.3 MPa (25.4.1.4). */
        fun ldc(db: Double, fyMpa: Double, fcPrimeMpa: Double): Double =
            maxOf(0.24 * fyMpa * db / minOf(kotlin.math.sqrt(fcPrimeMpa), 8.3), 0.043 * fyMpa * db, 200.0)
        /** Compression lap splice ls, SBC 304-CR-2018 25.5.5.1(a), fy up to 420 MPa. */
        fun lsc(db: Double, fyMpa: Double): Double = maxOf(0.071 * fyMpa * db, 300.0)
        /** Minimum flexural steel ratio, SBC 304-CR-2018 Table 8.6.1.1 (deformed bars). */
        fun minRatio(fyMpa: Double): Double = if (fyMpa < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fyMpa, 0.0014)
    }

    /**
     * Bar shapes from the shared slab-detailing plan: one row per scheduled piece, the mark repeated exactly
     * as the screen schedule repeats it. Cranked pieces get the 45 degree side profile whose crank points are
     * SlabBarDetailing.crankPointFromFaceMm from each support face; stock-split pieces print the segment
     * line. An ECP bar over [Detailing.MAX_LAP_DIA_MM] may not be lap spliced (ECP 203-2025 4-2-5-4-1): it
     * keeps its geometric cut and prints the welded/mechanical warning instead of the helper's lapped pieces.
     * Row weights are the helper's (d^2/162), so the sheet equals the screen schedule.
     */
    private fun scheduledShapes(
        plan: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Plan,
        groups: List<com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Group>,
        ctx: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.CodeContext,
        spacingByMark: Map<String, Double>
    ): List<BarShape> {
        val det = com.civileg.app.domain.calculations.detailing.SlabBarDetailing
        val byMark = groups.associateBy { it.mark }
        val out = ArrayList<BarShape>()
        for (s in plan.scheduled) {
            val g = byMark[s.mark] ?: continue
            val spacing = spacingByMark[s.mark] ?: g.barSpacingMm
            val oversizedEcp = ctx.code == com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Code.ECP && g.diameterMm.toDouble() > Detailing.MAX_LAP_DIA_MM && g.straightLengthMm > Detailing.STOCK_MM
            if (oversizedEcp) {
                val warning = Detailing.ecpStockWire("ECP", g.mark, g.straightLengthMm, g.diameterMm.toDouble(), ctx.fyMpa, ctx.fcuMpa, g.role == com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Role.TOP).second
                out += BarShape(g.mark, listOf(0.0 to 0.0, g.straightLengthMm to 0.0), g.diameterMm.toDouble(), spacing, g.count, cutMm = g.straightLengthMm, basis = listOfNotNull(warning), weightKg = det.weightKg(g.diameterMm, g.straightLengthMm * g.count))
                continue
            }
            s.pieces.forEachIndexed { pi, p ->
                val cranked = p.kind == com.civileg.app.domain.calculations.detailing.SlabBarDetailing.PieceKind.CRANKED && g.crankRiseMm > 0.0 && g.clearSpanMm > 0.0
                val path = if (cranked) crankProfile(g) else listOf(0.0 to 0.0, g.straightLengthMm to 0.0)
                // The drawn crank legs are spread wider than 45 degrees so the leg and segment labels stay
                // apart at the panel's scale; the labels still carry the real path lengths (drawPath idiom).
                val drawPath = if (cranked) crankDrawPath(g) else null
                val noLabel = path.zipWithNext().mapIndexedNotNull { i, ab ->
                    if (kotlin.math.hypot(ab.second.first - ab.first.first, ab.second.second - ab.first.second) < 1.0) i else null
                }.toSet()
                // The stock line lists the pieces of one bar of this kind (a straight bar's split is not a
                // cranked bar's split); it prints on the first piece of each kind, the helper's notes on the first.
                val stockLine = if (s.lapCount > 0)
                    "STOCK 12 m: " + s.pieces.filter { it.kind == p.kind }.joinToString(" + ") { fmt(it.cutLengthMm) } + " mm, " + s.lapCount + " LAP x " + fmt(s.lapLengthMm) + " mm"
                else null
                val firstOfKind = pi == s.pieces.indexOfFirst { it.kind == p.kind }
                val basis = (if (firstOfKind) listOfNotNull(stockLine) else emptyList()) + (if (pi == 0) s.notes else emptyList())
                out += BarShape(s.mark, path, s.diameterMm.toDouble(), spacing, p.count, cutMm = p.cutLengthMm, noLabel = noLabel, basis = basis, drawPath = drawPath, weightKg = det.weightKg(s.diameterMm, p.cutLengthMm * p.count))
            }
        }
        return out
    }

    /**
     * Side profile of a cranked bottom bar: top level over each support (the up-leg is the top steel over
     * the support), bottom level across the span; the crank point is SlabBarDetailing.crankPointFromFaceMm
     * from each support face and the legs run at SlabBarDetailing.FIELD_CRANK_ANGLE_DEG degrees. The caller
     * declares the rise, the clear span and the panel ends; only the helper's function places the points.
     */
    private fun crankProfile(g: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Group): List<Pair<Double, Double>> {
        val det = com.civileg.app.domain.calculations.detailing.SlabBarDetailing
        val len = g.straightLengthMm
        val rise = g.crankRiseMm
        val n1 = det.crankPointFromFaceMm(g.clearSpanMm, g.end1)
        val n2 = det.crankPointFromFaceMm(g.clearSpanMm, g.end2)
        return listOf(
            0.0 to rise,
            (n1 - rise).coerceAtLeast(0.0) to rise,
            n1 to 0.0,
            (len - n2).coerceAtLeast(n1) to 0.0,
            (len - n2 + rise).coerceAtMost(len) to rise,
            len to rise
        )
    }

    /** crankProfile with the legs spread (not to scale) so their labels never sit on the segment labels. */
    private fun crankDrawPath(g: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Group): List<Pair<Double, Double>> {
        val det = com.civileg.app.domain.calculations.detailing.SlabBarDetailing
        val len = g.straightLengthMm
        val rise = g.crankRiseMm
        val pitch = maxOf(rise, 0.06 * len)
        val n1 = det.crankPointFromFaceMm(g.clearSpanMm, g.end1)
        val n2 = det.crankPointFromFaceMm(g.clearSpanMm, g.end2)
        return listOf(
            0.0 to rise,
            (n1 - rise).coerceAtLeast(0.0) to rise,
            (n1 - rise + pitch) to 0.0,
            (len - n2).coerceAtLeast(n1 - rise + pitch) to 0.0,
            (len - n2 + pitch).coerceAtMost(len + pitch - rise) to rise,
            (len + pitch - rise) to rise
        )
    }

    /**
     * Generic bar shapes panel (shared by every element page). Each cell shows only the bar drawn to scale with the
     * length of each straight segment and its mark number. Under the cells a bar schedule table gives mark, diameter,
     * developed length, spacing and count. Explanatory notes belong in the drawing's review notes, not in the panel.
     */
    fun barShapesPanel(ex: DxfExporter, left: Double, top: Double, width: Double, height: Double, shapes: List<BarShape>, heading: String) {
        if (shapes.isEmpty()) return
        // A schedule is read by mark, so the rows print in mark order whatever order the take-off produced them in.
        val rows = shapes.sortedWith(compareBy<BarShape> { it.mark.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.mark })
        val th = (width / 28.0).coerceIn(22.0, 150.0)
        ex.addText(left, top - th * 1.2, heading, th, "TEXT")
        ex.addPolyline(listOf(left to top, left + width to top, left + width to top - height, left to top - height), "DIMENSIONS", closed = true)
        val rowH = th * 1.7
        val tableH = rowH * (rows.size + 2) + th
        val bodyTop = top - th * 2.0
        val cellsH = (height - th * 2.0 - tableH).coerceAtLeast(rows.size * th * 4.0)
        val cellH = cellsH / rows.size
        rows.forEachIndexed { i, sh ->
            val cTop = bodyTop - i * cellH
            if (i > 0) ex.addLine2D(left, cTop, left + width, cTop, "DIMENSIONS")
            val dp = sh.drawPath ?: sh.path
            val xs = dp.map { it.first }
            val ys = dp.map { it.second }
            val bw = (xs.max() - xs.min()).coerceAtLeast(1.0)
            val bh = (ys.max() - ys.min()).coerceAtLeast(1.0)
            val areaW = width * 0.74
            val basisRaw = sh.basis + listOfNotNull(sh.stock?.takeIf { it.laps > 0 }?.let { sp ->
                "STOCK 12 m: " + sp.segments.joinToString(" + ") { fmt(it) } + " mm, " + sp.laps + " LAP x " + fmt(sp.lapMm) + " mm"
            })
            // Basis lines wrap to the panel width: a long note (for example the no-lap warning) never crosses the panel frame.
            val basisMaxChars = ((width * 0.92) / (th * 0.55 * 0.62)).toInt().coerceAtLeast(24)
            val basisLines = basisRaw.flatMap { wrapToWidth(it, basisMaxChars) }
            val areaH = (cellH - th * 3.2 - basisLines.size * th * 0.9).coerceAtLeast(th)
            val sc = minOf(areaW / bw, areaH / bh)
            val ox = left + width * 0.13 - xs.min() * sc
            val oy = cTop - th * 1.4 - areaH + (areaH - bh * sc) / 2.0 - ys.min() * sc
            val pts = dp.map { (ox + it.first * sc) to (oy + it.second * sc) }
            ex.addPolyline(pts, "0_REBAR_BOTTOM", closed = false)
            for (k in 0 until sh.path.size - 1) {
                val (x1, y1) = sh.path[k]
                val (x2, y2) = sh.path[k + 1]
                val len = kotlin.math.hypot(x2 - x1, y2 - y1)
                val mx = (pts[k].first + pts[k + 1].first) / 2.0
                val my = (pts[k].second + pts[k + 1].second) / 2.0
                val horizontal = kotlin.math.abs(pts[k + 1].first - pts[k].first) >= kotlin.math.abs(pts[k + 1].second - pts[k].second)
                if (k in sh.noLabel) continue
                val lab = sh.labels[k] ?: fmt(len)
                if (horizontal) ex.addText(mx - th * 1.2, my + th * 0.6, lab, th * 0.7, "DIMENSIONS")
                else ex.addText(mx + th * 0.6, my, lab, th * 0.7, "DIMENSIONS", 90.0)
            }
            basisLines.forEachIndexed { bi, line ->
                ex.addText(left + width * 0.04, cTop - cellH + th * 0.5 + (basisLines.size - 1 - bi) * th * 0.85, line, th * 0.55, "TEXT")
            }
            // Mark number only, in a circle at the cell's left.
            ex.addCircle(left + th * 1.6, cTop - th * 1.6, th * 1.0, "TEXT")
            ex.addText(left + th * 1.6 - th * 0.35 * sh.mark.length, cTop - th * 1.6 - th * 0.35, sh.mark, th * 0.7, "TEXT")
        }
        // Bar schedule table under the shapes.
        val tTop = top - th * 2.0 - cellsH - th * 0.5
        val heads = listOf("MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG")
        // Cell texts first, so the column widths follow the longest text in each column (no letters over the next column).
        var totalKg = 0.0
        val rowsText = rows.map { sh ->
            var total = 0.0
            for (k in 0 until sh.path.size - 1) total += kotlin.math.hypot(sh.path[k + 1].first - sh.path[k].first, sh.path[k + 1].second - sh.path[k].second)
            val cutShown = if (sh.cutMm > 0.0) sh.cutMm else total
            val kg = if (sh.weightKg > 0.0) sh.weightKg else if (sh.diameterMm > 0.0 && sh.count > 0) Detailing.kgPerM(sh.diameterMm) * cutShown / 1000.0 * sh.count else 0.0
            totalKg += kg
            listOf(sh.mark, if (sh.diameterMm > 0.0) "Ø${fmt(sh.diameterMm)}" else "-", if (sh.diameterMm > 0.0) fmt(cutShown) else "-", if (sh.spacingMm > 0.0) fmt(sh.spacingMm) else "-", if (sh.count > 0) sh.count.toString() else "-", if (kg > 0.0) String.format(java.util.Locale.US, "%.1f", kg) else "-")
        }
        val totalText = String.format(java.util.Locale.US, "%.1f", totalKg)
        val chars = DoubleArray(6) { c -> (rowsText.map { it[c].length } + heads[c].length + (if (c == 5) totalText.length else 0)).max() + 1.6 }
        // The TOTAL label runs across the first five columns, so they must be at least as wide as it.
        val firstFive = chars.take(5).sum()
        val labelChars = "TOTAL (PRELIMINARY)".length + 2.0
        if (firstFive < labelChars) for (c in 0 until 5) chars[c] *= labelChars / firstFive
        val sumChars = chars.sum()
        // Monospace text is drawn about 0.72 of its height per character; shrink the text if the table is narrower than that.
        val tsz = minOf(th * 0.7, width * 0.97 / (sumChars * 0.75))
        val colX = DoubleArray(6).also { var acc = 0.0; for (c in 0 until 6) { it[c] = left + width * acc / sumChars; acc += chars[c] } }.toList()
        ex.addLine2D(left, tTop, left + width, tTop, "DIMENSIONS")
        heads.forEachIndexed { c, h -> ex.addText(colX[c] + tsz * 0.4, tTop - rowH * 0.7, h, tsz, "TEXT") }
        ex.addLine2D(left, tTop - rowH, left + width, tTop - rowH, "DIMENSIONS")
        rowsText.forEachIndexed { i, vals ->
            val y = tTop - rowH * (i + 1)
            vals.forEachIndexed { c, v -> ex.addText(colX[c] + tsz * 0.4, y - rowH * 0.7, v, tsz, "TEXT") }
            ex.addLine2D(left, y - rowH, left + width, y - rowH, "DIMENSIONS")
        }
        val yTot = tTop - rowH * (rows.size + 1)
        ex.addText(colX[0] + tsz * 0.4, yTot - rowH * 0.7, "TOTAL (PRELIMINARY)", tsz, "TEXT")
        ex.addText(colX[5] + tsz * 0.4, yTot - rowH * 0.7, totalText, tsz, "TEXT")
        ex.addLine2D(left, yTot - rowH, left + width, yTot - rowH, "DIMENSIONS")
        for (c in 1 until colX.size) ex.addLine2D(colX[c], tTop, colX[c], tTop - rowH * (rows.size + 1), "DIMENSIONS")
    }

    /** The WARNINGS block of a sheet's notes: one entry per warning; notes() wraps long lines, never cuts them. */
    private fun warningLines(warnings: List<String>): List<String> =
        if (warnings.isEmpty()) emptyList() else listOf("WARNINGS:") + warnings.map { "- $it" }

    private fun DxfExporter.notes(
        title: String,
        widthMm: Double,
        heightMm: Double,
        line1: String,
        line2: String,
        summaryLines: List<String> = emptyList(),
        topGap: Double = 0.0,
        titleBelowNotes: Boolean = false
    ) {
        // Text base: the sheet width, not the element height. A tall detail (a footing with its starter detail is
        // 8 m high) used to inflate every label to 120 mm, which grew the notes block to metres of sheet and
        // shrank the whole drawing on a phone page.
        val th = (widthMm / 75.0).coerceIn(15.0, 150.0)
        flushDimensionText(th * 0.85)
        // Three regions, one sheet: the drawing (everything already drawn), the notes band under it, and the
        // title block at the bottom. Each owns its own space, so nothing is laid over anything else.
        //
        // Notes column: it ends at the title block's real left edge (addSheetFrame puts the block at
        // widthMm + pad - blockWidth) and wraps at a glyph factor 10% wider than the 0.62 the rest of the sheet
        // assumes, so a note carrying an ECP or ACI clause number cannot print into the block or past the border.
        val pad = (maxOf(widthMm, heightMm) * 0.08).coerceIn(40.0, 260.0)
        val blockWidth = (widthMm * 0.55).coerceIn(150.0, 2100.0)
        val blockH = blockWidth * 0.28
        val blockLeft = widthMm + pad - blockWidth
        // The notes sit in their own band above the title block, so they may use the full sheet width; only the
        // block at the bottom limits them. Wrapping them into the 45% column beside the block is what made the
        // footing sheet metres tall and its text unreadable on a phone page.
        val noteTextH = th * 0.78
        val notePitch = th * 1.45
        val notesWidth = (widthMm + pad * 0.55).coerceAtLeast(widthMm * 0.5)
        val maxChars = (notesWidth / (noteTextH * 0.68)).toInt().coerceAtLeast(24)
        val wrapped = summaryLines.flatMap { wrapNoteLine(it, maxChars) }
        // Notes band: it starts under the lowest line already drawn, not under y = 0, because the soil hatch,
        // the pressure diagram and its label run below the element.
        val contentBottom = minOf(0.0, contentMinY())
        val notesTop = contentBottom - th * 2.0 - topGap
        val notesHeight = (if (line2.isNotBlank()) th * 1.8 else 0.0) + wrapped.size * notePitch + th * 0.5
        val notesBottom = notesTop - notesHeight
        // Title block: its own two captions sit up to 1.25 block heights above it, so the block's top edge has to
        // clear the last note line by one text line. addSheetFrame puts that top edge at -(pad + 40) - extraBottom,
        // so the frame grows by exactly what the block would otherwise take from the notes.
        val blockTopLimit = notesBottom - th - blockH * 0.25
        val extra = maxOf(0.0, -(pad + 40.0) - blockTopLimit) + (if (titleBelowNotes) blockH * 0.35 else 0.0)
        addSheetFrame(
            contentWidth = widthMm,
            contentHeight = heightMm,
            title = title,
            subtitle = line1,
            scaleText = "AS SHOWN",
            extraBottom = extra
        )
        var y = notesTop
        if (line2.isNotBlank()) addText(widthMm * 0.55, y, line2, th * 0.8, "TEXT")
        y -= th * 1.8
        wrapped.forEach { line ->
            addText(0.0, y, line, noteTextH, "TEXT")
            y -= notePitch
        }
    }

    /**
     * Wrap one note line to [maxChars], by the one wrap rule every sheet note block uses (SheetText.wrapNote): a bulleted
     * line ("- ") hangs its continuation lines under the bullet text, so a continuation reads as the tail of the warning
     * above and not as a new note. Kept as a name here because the sheet notes and SheetNotesWrapTest call it.
     */
    internal fun wrapNoteLine(line: String, maxChars: Int): List<String> =
        com.civileg.app.domain.drawing.SheetText.wrapNote(line, maxChars)

    /**
     * [count] points spread at equal arc-length intervals around the perimeter of the
     * rectangle, starting at the bottom-left corner. Used to lay out longitudinal bars.
     */
    private fun DxfExporter.perimeterPoints(
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        count: Int
    ): List<Pair<Double, Double>> {
        if (count <= 0 || w <= 0.0 || h <= 0.0) return emptyList()
        val perim = 2.0 * (w + h)
        return (0 until count).map { i -> edgePoint(x, y, w, h, perim * i / count) }
    }

    private fun edgePoint(x: Double, y: Double, w: Double, h: Double, sIn: Double): Pair<Double, Double> {
        var s = sIn
        if (s <= w) return (x + s) to y
        s -= w
        if (s <= h) return (x + w) to (y + s)
        s -= h
        if (s <= w) return (x + w - s) to (y + h)
        s -= w
        return x to (y + h - s)
    }

    /**
     * Waffle / hordi rib sheet driven by the calc: plan of one panel (ribs both ways, quarter solid heads at the four corner columns),
     * rib elevation, T-section at 3:1 with the bars laid out by [com.civileg.app.domain.calculations.beam.BeamBarLayout]
     * (same rows and bar count as the calc), mark callouts, bar shapes panel and schedule.
     * Only the ribs spanning [lxMm] are designed by the calc, so only their bars are drawn and scheduled; the ribs spanning [lyMm]
     * are drawn as concrete only and noted "not designed". Solid head steel, topping mesh and deflection are not computed and not drawn.
     * [stirrupSpacingMm] <= 0 means the calc did not design stirrups: none are drawn.
     * Bar bending and laps: [Detailing] (SBC 304-CR-2018 chapter 25 values, PRELIMINARY).
     */
    fun ribSheet(
        title: String,
        lxMm: Double,
        lyMm: Double,
        ribSpacingMm: Double,
        ribWidthMm: Double,
        ribHeightMm: Double,
        toppingMm: Double,
        solidHeadMm: Double,
        columnMm: Double,
        coverMm: Double,
        bottomDiaMm: Double,
        bottomCount: Int,
        stirrupDiaMm: Double,
        stirrupSpacingMm: Double,
        code: com.civileg.app.domain.calculations.beam.BeamBarLayout.Code,
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        reviewNotes: List<String> = emptyList(),
        /** Bars of the ribs spanning [lyMm]; 0 means not computed (concrete outline only). */
        bottomDiaYMm: Double = 0.0,
        bottomCountY: Int = 0,
        /** One-way ribs (hordi): strip plan along the span, no solid heads, no ribs the other way. */
        oneWay: Boolean = false,
        /** Number of ribs of the panel when known (0 = floor of width / spacing). */
        ribCount: Int = 0,
        /** Multiplies the label, callout and panel text so it reads at A3 print on a large plan. */
        textScale: Double = 1.6,
        /** English warnings that change how the sheet is read (caller passes exportWarnings). */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        require(lxMm > 0 && lyMm > 0 && ribSpacingMm > ribWidthMm && ribWidthMm > 0 && ribHeightMm > 0 && bottomCount > 0 && bottomDiaMm > 0)
        val r = maxOf((ribHeightMm / 3.0).coerceIn(50.0, 110.0), lxMm / 50.0) * textScale.coerceIn(0.5, 3.0)
        val f = 3.0
        val hTot = ribHeightMm + toppingMm
        val withStir = stirrupSpacingMm > 0.0 && stirrupDiaMm > 0.0
        val stirDia = stirrupDiaMm.coerceAtLeast(0.0)
        // Sections (bottom of sheet): one per designed direction, drawn by the same code
        val secY = 800.0 + 2.0 * r
        val flangeW = ribSpacingMm * f
        val ribW = ribWidthMm * f
        val sc = coverMm * f
        val dia = bottomDiaMm * f
        val sdia = stirDia * f
        val sIns = sc + sdia
        val hasY = bottomCountY > 0 && bottomDiaYMm > 0.0
        val rowsX = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(code, ribWidthMm, bottomDiaMm.toInt(), bottomCount, coverMm, stirDia).rows.ifEmpty { listOf(bottomCount) }
        val rowsY = if (hasY) com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(code, ribWidthMm, bottomDiaYMm.toInt(), bottomCountY, coverMm, stirDia).rows.ifEmpty { listOf(bottomCountY) } else emptyList()
        fun drawSection(sxL: Double, heading: String, mark: String, d0: Double, rows: List<Int>) {
            val ribX = sxL + (flangeW - ribW) / 2.0
            val dd = d0 * f
            ex.addText(sxL, secY + hTot * f + 150.0, heading, r * 0.9, "TEXT")
            val yFl = secY + ribHeightMm * f
            ex.addLine2D(ribX, secY, ribX + ribW, secY, "SLABS")
            ex.addLine2D(ribX + ribW, secY, ribX + ribW, yFl, "SLABS")
            ex.addLine2D(ribX + ribW, yFl, sxL + flangeW, yFl, "SLABS")
            ex.addLine2D(sxL + flangeW, yFl, sxL + flangeW, secY + hTot * f, "SLABS")
            ex.addLine2D(sxL + flangeW, secY + hTot * f, sxL, secY + hTot * f, "SLABS")
            ex.addLine2D(sxL, secY + hTot * f, sxL, yFl, "SLABS")
            ex.addLine2D(sxL, yFl, ribX, yFl, "SLABS")
            ex.addLine2D(ribX, yFl, ribX, secY, "SLABS")
            if (withStir) {
                val cw = ribW - 2.0 * sc
                val ch = (hTot * f) - 2.0 * sc
                val tail = Detailing.stirrupExt(stirrupDiaMm) * f
                ex.addPolyline(closedStirrupPath(cw, ch, tail).map { (px, py) -> px + ribX + sc to py + secY + sc }, "0_REBAR_STIRRUP", closed = false)
            }
            val rowStep = (d0 + com.civileg.app.domain.calculations.beam.BeamBarLayout.rowGap(code)) * f
            val innerL = ribX + sIns + dd / 2.0
            val innerR = ribX + ribW - sIns - dd / 2.0
            rows.forEachIndexed { row, n ->
                val yy = secY + sIns + dd / 2.0 + row * rowStep
                for (k in 0 until n) {
                    val xx = if (n == 1) (innerL + innerR) / 2.0 else innerL + k * (innerR - innerL) / (n - 1)
                    ex.rebar(xx, yy, dd)
                }
            }
            ex.addDimensionH(ribX, ribX + ribW, secY - 320.0, fmt(ribWidthMm), offset = 100.0)
            ex.addDimensionH(sxL, sxL + flangeW, secY - 620.0, fmt(ribSpacingMm), offset = 100.0)
            val rc = r * 0.8
            callout(ex, mark, sxL - rc * 3.0, secY + sIns, innerL, secY + sIns + dd / 2.0, rc)
            if (withStir) callout(ex, "S", sxL - rc * 3.0, secY + ribHeightMm * f * 0.6, ribX + sc, secY + ribHeightMm * f * 0.6, rc)
        }
        drawSection(300.0, "SECTION A-A (3:1)", "1", bottomDiaMm, rowsX)
        ex.addDimensionV(secY, secY + hTot * f, 300.0 + flangeW + 150.0, fmt(hTot), offset = 100.0)
        if (hasY) drawSection(300.0 + maxOf(flangeW + 900.0, 17.0 * 0.8 * r + 300.0), "SECTION B-B (3:1)", "3", bottomDiaYMm, rowsY)
        val rows = rowsX
        // Elevation of one rib spanning lx
        val elevY = secY + hTot * f + 1100.0 + 5.0 * r
        ex.addText(0.0, elevY + hTot + 150.0, "RIB ELEVATION (ALONG X, SPAN ${fmt(lxMm)} mm)", r * 0.9, "TEXT")
        ex.rect(0.0, elevY, lxMm, ribHeightMm, "SLABS")
        ex.rect(0.0, elevY + ribHeightMm, lxMm, toppingMm, "SLABS")
        val yb = elevY + coverMm + stirDia + bottomDiaMm / 2.0
        ex.addLine2D(coverMm, yb, lxMm - coverMm, yb, "0_REBAR_BOTTOM")
        if (withStir) {
            var x = coverMm
            while (x <= lxMm - coverMm) { ex.addLine2D(x, elevY + coverMm, x, elevY + hTot - coverMm, "0_REBAR_STIRRUP"); x += stirrupSpacingMm }
        }
        callout(ex, "1", lxMm * 0.30, yb - r * 2.6, lxMm * 0.30, yb, r)
        if (withStir) callout(ex, "S", lxMm * 0.60, elevY + hTot + r * 2.2, lxMm * 0.60, elevY + hTot - coverMm - 10.0, r)
        // The span dimension sits one text height clear of the mark-1 callout that hangs under the bottom bar:
        // at elevY - 420 the line ran through the callout text (rib sheet, lint LINE_CROSSES_TEXT).
        ex.addDimensionH(0.0, lxMm, elevY - 700.0, fmt(lxMm), offset = 100.0)
        // Plan of one panel, true scale: ribs both ways, quarter heads and columns at the corners
        val planY = elevY + hTot + 900.0 + 2.0 * r
        ex.addText(0.0, planY + lyMm + 150.0, if (oneWay) "PLAN (${ribCount} RIBS ALONG THE SPAN)" else "PLAN (ONE PANEL, RIB LAYOUT SCHEMATIC)", r * 0.9, "TEXT")
        ex.rect(0.0, planY, lxMm, lyMm, "SLABS")
        val nRibsX = if (ribCount > 0) ribCount else kotlin.math.floor(lyMm / ribSpacingMm).toInt().coerceAtLeast(1)
        val nRibsY = kotlin.math.floor(lxMm / ribSpacingMm).toInt().coerceAtLeast(1)
        for (i in 0 until nRibsX) {
            val yc = planY + (lyMm - (nRibsX - 1) * ribSpacingMm) / 2.0 + i * ribSpacingMm
            ex.addLine2D(0.0, yc - ribWidthMm / 2.0, lxMm, yc - ribWidthMm / 2.0, "SLABS")
            ex.addLine2D(0.0, yc + ribWidthMm / 2.0, lxMm, yc + ribWidthMm / 2.0, "SLABS")
            ex.addLine2D(coverMm, yc, lxMm - coverMm, yc, "0_REBAR_BOTTOM")
        }
        for (i in 0 until (if (oneWay) 0 else nRibsY)) {
            val xc = (lxMm - (nRibsY - 1) * ribSpacingMm) / 2.0 + i * ribSpacingMm
            ex.addLine2D(xc - ribWidthMm / 2.0, planY, xc - ribWidthMm / 2.0, planY + lyMm, "SLABS")
            ex.addLine2D(xc + ribWidthMm / 2.0, planY, xc + ribWidthMm / 2.0, planY + lyMm, "SLABS")
        }
        val hq = solidHeadMm / 2.0
        val cq = columnMm / 2.0
        (if (oneWay) emptyList() else listOf(0.0 to 0.0, lxMm to 0.0, 0.0 to lyMm, lxMm to lyMm)).forEach { (cx, cy) ->
            val sx = if (cx == 0.0) 0.0 else lxMm - hq
            val sy = if (cy == 0.0) planY else planY + lyMm - hq
            ex.rect(sx, sy, hq, hq, "COLUMNS")
            val kx = if (cx == 0.0) 0.0 else lxMm - cq
            val ky = if (cy == 0.0) planY else planY + lyMm - cq
            ex.rect(kx, ky, cq, cq, "COLUMNS")
        }
        // Plan labels sit above the plan outline and its heading, never over rib lines or dimensions
        val labY = planY + lyMm + 150.0 + r * 1.9
        ex.addText(0.0, labY, if (oneWay) "RIBS SPAN ${fmt(lxMm)}: ${nRibsX} RIBS, BARS BY CASE INPUT" else "RIBS ALONG X (SPAN ${fmt(lxMm)}): BARS BY CALC, ${nRibsX} RIBS", r * 0.7, "TEXT")
        var labLines = 1
        if (!oneWay) {
            ex.addText(0.0, labY + r * 1.1, if (hasY) "RIBS ALONG Y (SPAN ${fmt(lyMm)}): BARS BY CALC, ${nRibsY} RIBS" else "RIBS ALONG Y (SPAN ${fmt(lyMm)}): NOT COMPUTED", r * 0.7, "TEXT")
            ex.addText(0.0, labY + r * 2.2, "SOLID HEAD ${fmt(solidHeadMm)} AT EACH COLUMN (COLUMN ${fmt(columnMm)})", r * 0.7, "TEXT")
            labLines = 3
        }
        val labTop = labY + r * 1.1 * labLines
        ex.addDimensionH(0.0, lxMm, planY - 300.0, fmt(lxMm), offset = 100.0)
        if (!oneWay) ex.addDimensionV(planY, planY + lyMm, -300.0, fmt(lyMm), offset = 100.0)
        // Shapes panel and schedule
        val barLen = lxMm - 2.0 * coverMm
        val shapes = ArrayList<BarShape>()
        // ECP works from cube fcu directly, so a bar longer than the 12 m stock splits with ECP lap splices
        // (segment line printed in the panel). SBC/ACI keep the plain cut: no f'c is entered on this page.
        val ribCode = if (code == com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP) "ECP" else "SBC"
        val wire1 = Detailing.ecpStockWire(ribCode, "1", barLen, bottomDiaMm, fyMpa, fcuMpa, false)
        shapes += BarShape("1", listOf(0.0 to 0.0, barLen to 0.0), bottomDiaMm, 0.0, bottomCount * nRibsX, cutMm = wire1.first?.totalCutMm ?: barLen, stock = wire1.first, basis = listOfNotNull(wire1.second))
        if (hasY) {
            val barLenY = lyMm - 2.0 * coverMm
            val wire3 = Detailing.ecpStockWire(ribCode, "3", barLenY, bottomDiaYMm, fyMpa, fcuMpa, false)
            shapes += BarShape("3", listOf(0.0 to 0.0, barLenY to 0.0), bottomDiaYMm, 0.0, bottomCountY * nRibsY, cutMm = wire3.first?.totalCutMm ?: barLenY, stock = wire3.first, basis = listOfNotNull(wire3.second))
        }
        if (withStir) {
            val cw = ribWidthMm - 2.0 * coverMm
            val ch = hTot - 2.0 * coverMm
            shapes += BarShape("S", closedStirrupPath(cw, ch, Detailing.stirrupExt(stirrupDiaMm)), stirrupDiaMm, stirrupSpacingMm,
                nRibsX * (kotlin.math.ceil(lxMm / stirrupSpacingMm).toInt()), closedStirrupNoLabel, Detailing.stirrupCut(cw, ch, stirrupDiaMm))
        }
        val panelW = maxOf(3000.0, lxMm * 0.5) * textScale.coerceIn(1.0, 3.0).let { 1.0 + (it - 1.0) * 0.8 }
        val panelLeft = lxMm + 500.0
        val sheetH = labTop + 300.0
        barShapesPanel(ex, panelLeft, sheetH, panelW, minOf(sheetH, (shapes.size * 1800.0 + 2600.0) * textScale.coerceIn(1.0, 3.0)), shapes, "BAR SHAPES")
        val n = ArrayList<String>()
        n += "Mark 1: ${bottomCount} bars per rib in ${rows.size} row(s) ${rows.joinToString("+")}, laid out by BeamBarLayout (same bar count as the calc); marks scheduled for the ${nRibsX} ribs spanning ${fmt(lxMm)} mm only"
        if (!withStir) n += "Stirrups: not computed for this code, none drawn or scheduled"
        n += if (oneWay) "Topping mesh, support steel and deflection: not computed, not drawn" else "Solid head steel, topping mesh and deflection: not computed, not drawn"
        if (hasY) n += "Mark 3: ${bottomCountY}Ø${fmt(bottomDiaYMm)} per rib in ${rowsY.size} row(s) ${rowsY.joinToString("+")} for the ${nRibsY} ribs spanning ${fmt(lyMm)} mm. Each direction is a simply supported rib carrying the full factored load (no two-way load sharing, conservative); the books' two-way method is not applied"
        else if (!oneWay) n += "Ribs spanning ${fmt(lyMm)} mm: not computed, concrete outline only"
        n += "Bar schedule: lap length not included, cut lengths are the drawn bar length (lap splices NOT COMPUTED: concrete input is cube strength fcu, no ECP or f'c lap clause is implemented)"
        n += "Section 3:1, plan at true scale, rib positions are a schematic (centred in the panel); cover ${fmt(coverMm)} mm"
        ex.notes(title, panelLeft + panelW, sheetH, "RIB ${fmt(ribWidthMm)} x ${fmt(hTot)} @ ${fmt(ribSpacingMm)} c/c", "", reviewNotes + n +
            (if (warnings.isEmpty()) emptyList() else listOf("WARNINGS:") + warnings.map { "- $it" }))
    }
}
