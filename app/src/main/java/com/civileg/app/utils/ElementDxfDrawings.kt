package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.TankSheetBarCount
import com.civileg.app.domain.calculations.base.TankSheetBarNotes
import com.civileg.app.domain.calculations.base.TankBondLengths
import com.civileg.app.domain.calculations.base.TankJointDetail
import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.domain.entities.StepsBasisNotice
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.RaftTakeoff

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
            "STIRRUPS " + SheetBarCallout.spacingText(0, stirrupDiaMm, stirrupSpacingMm),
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
        /** The design code the page selected ("ECP", "SBC" or "ACI"). Only ECP engages the cube-fcu lap path here; anything else keeps the unchanged no-lap output. */
        code: String = "SBC",
        /** Bent-up bars placed by code rules (mark 4); null or a non-designed result draws none. */
        bentUp: com.civileg.app.domain.calculations.beam.BeamBentUpBars.Result? = null,
        /**
         * True when the shear design did not set the stirrup spacing (the demand did not reach the concrete capacity),
         * so the spacing on this sheet is the code maximum or the minimum-detailing spacing. The number is unchanged;
         * the sheet says which of the two it is instead of printing it as a designed spacing.
         */
        stirrupSpacingNominal: Boolean = false
    ): DxfDrawable = DxfDrawable { ex ->
        // The sheet's text belongs to the paper here too. Sized off the beam - depth / 9, clamped to 50..110 model mm -
        // its labels printed at 1.00 to 2.20 mm on paper depending only on how deep the beam was, and the fit chose the
        // denominator from a drawing whose text was never part of the paper. The fit belongs to notes(), and it depends
        // on the text height, so it is solved by iteration the way the column's is: a measuring pass at the height a
        // candidate scale prints, ask notes() what scale that sheet fitted at, repeat until the answer stops moving.
        // The measuring passes go into scratch exporters that are thrown away.
        var denominator = SheetPaper.STANDARD_SCALES.first()
        var settled: Int? = null
        var tried = 0
        while (tried < SheetPaper.STANDARD_SCALES.size + 2) {
            val scratch = DxfExporter()
            val fitted = beamSheetInto(scratch, title, widthMm, depthMm, spanMm, coverMm, bottomDiaMm, bottomCount, topDiaMm, topCount, stirrupDiaMm, supportSpacingMm, midSpacingMm, reviewNotes, supportZoneMm, fyMpa, fcuMpa, part, sectionCut, supportType, stirrupLegs, code, bentUp, stirrupSpacingNominal, SheetPaper.BODY_TEXT_MM * denominator)
            if (fitted == null) {
                val next = SheetPaper.STANDARD_SCALES.firstOrNull { it > denominator } ?: break
                denominator = next
            } else if (fitted == denominator) {
                settled = fitted
                break
            } else {
                denominator = fitted
            }
            tried++
        }
        // No throw: a sheet path that throws produces nothing to measure. When the iteration cannot settle, the sheet
        // is drawn at the smallest standard scale and states it, so the artifact can measure what it got.
        val scale = settled ?: SheetPaper.STANDARD_SCALES.last()
        beamSheetInto(ex, title, widthMm, depthMm, spanMm, coverMm, bottomDiaMm, bottomCount, topDiaMm, topCount, stirrupDiaMm, supportSpacingMm, midSpacingMm, reviewNotes, supportZoneMm, fyMpa, fcuMpa, part, sectionCut, supportType, stirrupLegs, code, bentUp, stirrupSpacingNominal, SheetPaper.BODY_TEXT_MM * scale)
    }

    /** One pass of [beamSheet] at [textHeightMm] model millimetres per line. Returns the scale notes() fitted it at. */
    private fun beamSheetInto(
        ex: DxfExporter,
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
        reviewNotes: List<String>,
        supportZoneMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        part: BeamSheetPart,
        sectionCut: BeamSectionCut,
        supportType: com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType,
        stirrupLegs: Int,
        code: String,
        bentUp: com.civileg.app.domain.calculations.beam.BeamBentUpBars.Result?,
        stirrupSpacingNominal: Boolean,
        textHeightMm: Double
    ): Int? {
        require(widthMm > 0 && depthMm > 0 && spanMm > 0 && bottomCount > 0 && bottomDiaMm > 0)
        val bent = bentUp?.takeIf { it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED && it.bentBars.isNotEmpty() }
        val bentN = bent?.bentBars?.size ?: 0
        val showElev = part == BeamSheetPart.ALL || part == BeamSheetPart.ELEVATION
        val showSec = part == BeamSheetPart.ALL || part == BeamSheetPart.SECTION
        // The body's text height is the paper's, passed in by the fit above, not a ninth of the beam's depth.
        val r = textHeightMm
        // The design's own pitch, drawn as designed. A floor here used to raise a 40 mm design to 50 mm on the sheet:
        // fewer bars drawn than the design places, in the unsafe direction, and nothing on the drawing said the number
        // had moved. A non-positive spacing means there is no stirrup to draw, and the loops below skip rather than
        // inventing one.
        val sSup = supportSpacingMm
        val sMid = if (midSpacingMm > 0.0) midSpacingMm else supportSpacingMm
        val zone = if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0
        val f = 3.0 // section drawn at 3:1 so the bars are readable next to the full-span elevation; labels keep true mm
        val secBottom = 800.0
        // The vertical gap between the sections and the elevation is what lets the sheet fill its paper: the frame is
        // fitted to the content, and a content that is much wider than it is tall is plotted small with an empty band
        // under it (Ahmed: "المقاس صغير جدا"). The gap grows with the sheet so the content's aspect follows the paper.
        val allElevY = secBottom + depthMm * f + maxOf(1300.0, spanMm * 0.22)
        val elevY = if (part == BeamSheetPart.ELEVATION) 1250.0 else allElevY
        ex.sheetFrame(spanMm, elevY + depthMm + 300.0)
        // The one take-off for this beam, read before the drawing: the elevation writes each bar's cut length at the
        // bar and the schedule writes the same number, so both read this object and neither recomputes it.
        val barLen = spanMm - 2.0 * coverMm
        // The cranked bars the elevation draws are in this take-off, or the sheet schedules a bar it does not weigh and
        // weighs it as a straight full-length bar: mark 1 keeps the bars that stay in the bottom layer, mark 5 carries
        // the ones that leave it, and the inclines are counted once per end the drawing cranks. The same three inputs,
        // from the same result, that BbsGenerator.beamTakeoff passes for the BBS.
        val bentInclines = when (bent?.ends) {
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH -> 2
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY -> 1
            else -> 0
        }
        val bentExtraMm = if (bent != null && bentN > 0 && bentInclines > 0) {
            val bentAngleRad = Math.toRadians(bent.angleDeg)
            bentInclines * bent.riseMm * (1.0 / kotlin.math.sin(bentAngleRad) - 1.0 / kotlin.math.tan(bentAngleRad))
        } else 0.0
        val takeoff = BeamSteelTakeoff.of(
            spanMm = spanMm, widthMm = widthMm, depthMm = depthMm, coverMm = coverMm,
            bottomDiaMm = bottomDiaMm, bottomCount = (bottomCount - bentN).coerceAtLeast(0),
            topDiaMm = topDiaMm, topCount = topCount,
            stirrupDiaMm = stirrupDiaMm, stirrupLegs = stirrupLegs,
            supportSpacingMm = supportSpacingMm, midSpacingMm = midSpacingMm, supportZoneMm = supportZoneMm,
            code = code, fyMpa = fyMpa, fcuMpa = fcuMpa,
            bentUpCount = bentN, bentUpDiaMm = bent?.barDiaMm ?: 0.0, bentUpExtraMm = bentExtraMm
        )
        val bottomLine = takeoff.line("1")
        val topLine = takeoff.line("2")
        // Elevation
        if (showElev) {
        ex.addViewTitle(0.0, elevY + depthMm + 150.0, "ELEVATION", r * 0.9, "TEXT")
        ex.rect(0.0, elevY, spanMm, depthMm, "BEAMS")
        val inset = coverMm + stirrupDiaMm
        val yb = elevY + inset + bottomDiaMm / 2.0
        ex.addLine2D(coverMm, yb, spanMm - coverMm, yb, "0_REBAR_BOTTOM")
        if (topCount > 0 && topDiaMm > 0.0) {
            val yt = elevY + depthMm - inset - topDiaMm / 2.0
            ex.addLine2D(coverMm, yt, spanMm - coverMm, yt, "0_REBAR_TOP")
        }
        if (bent != null && bent.ends != com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE) {
            // Mark 5: each bent bar leaves the bottom layer, rises at the code angle to the top bar level and runs on over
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
        // One walk, shared with the takeoff (BeamStirrupStations): the elevation draws the stations the schedule
        // counts, so the sheet and the BBS cannot disagree about how many stirrups a beam has.
        val stirrupStations = com.civileg.app.domain.calculations.utils.BeamStirrupStations.stations(
            spanMm, coverMm, zone, sSup, sMid
        )
        var nSt = 0
        for (x in stirrupStations) {
            ex.addLine2D(x, elevY + coverMm, x, elevY + depthMm - coverMm, "0_REBAR_STIRRUP")
            nSt++
        }
        // The cut markers: A-A at the left support, B-B at mid-span, C-C at the right support, marked on the
        // elevation and repeated underneath in the same order, each with its own section drawn below (reference).
        val cutStations = listOf(
            "A-A" to (zone * 0.35).coerceAtLeast(coverMm),
            "B-B" to spanMm * 0.5,
            "C-C" to spanMm - (zone * 0.35).coerceAtLeast(coverMm)
        )
        for ((cutName, cutX) in cutStations) {
            ex.addLine2D(cutX, elevY - 15.0, cutX, elevY + depthMm + 40.0, "AXES")
            ex.addText(cutX - r * 0.6, elevY + depthMm + 55.0, cutName, r * 0.85, "TEXT")
            ex.addText(cutX - r * 0.6, elevY - r * 1.15, cutName, r * 0.85, "TEXT")
        }
        ex.addLine2D(zone, elevY - 120.0, zone, elevY - 40.0, "TEXT")
        ex.addLine2D(spanMm - zone, elevY - 120.0, spanMm - zone, elevY - 40.0, "TEXT")
        if (sSup > 0.0 && sMid > 0.0) {
            ex.addText(zone * 0.25, elevY - 200.0, "${fmt(sSup)} mm C/C", maxOf(r * 0.7, spanMm / 110.0), "TEXT")
            ex.addText(spanMm * 0.45, elevY - 200.0, "${fmt(sMid)} mm C/C", maxOf(r * 0.7, spanMm / 110.0), "TEXT")
        } else {
            // No stirrups in the design: the sheet says so where the spacing would have been printed, rather than
            // leaving a blank a reader would take for an omission.
            ex.addText(zone * 0.25, elevY - 200.0, "no stirrups in this design", maxOf(r * 0.7, spanMm / 110.0), "TEXT")
        }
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
        // Every bar carries its number ON the bar where it runs, in the colour of its own steel type, and the bar's
        // size and cut length are written beside it, so the drawing is read without the schedule (reference sheet).
        markOffLine(ex, "1", spanMm * 0.30, yb - r * 1.9, spanMm * 0.30, yb, r, "0_REBAR_BOTTOM")
        ex.addText(spanMm * 0.62, elevY - r * 1.5, "1 ${(bottomCount - bentN).coerceAtLeast(0)}T${fmt(bottomDiaMm)}  L=${fmt(bottomLine?.cutMm ?: barLen)}", r * 0.85, "0_REBAR_BOTTOM")
        if (topCount > 0 && topDiaMm > 0.0) {
            val yt = elevY + depthMm - inset - topDiaMm / 2.0
            markOffLine(ex, "2", spanMm * 0.62, yt + r * 1.9, spanMm * 0.62, yt, r, "0_REBAR_TOP")
            ex.addText(spanMm * 0.30, yt + r * 0.4, "2 ${topCount}T${fmt(topDiaMm)}  L=${fmt(topLine?.cutMm ?: barLen)}", r * 0.85, "0_REBAR_TOP")
        }
        val sx = if (spanMm * 0.45 < zone) zone + sMid else spanMm * 0.5
        markOffLine(ex, "3", sx + r * 2.2, elevY + depthMm * 0.5, sx, elevY + depthMm * 0.5, r, "0_REBAR_STIRRUP")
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
            val stirTxt = (if (kotlin.math.abs(sSup - sMid) < 1e-6) "${fmt(sMid)} mm C/C" else "${fmt(sSup)} SUPPORT ZONE, ${fmt(sMid)} MID-SPAN C/C") +
                (if (stirrupSpacingNominal) " (NOMINAL MINIMUM DETAILING, NOT A DESIGNED SPACING)" else "")
            ex.addText(0.0, ly, "3 STIRRUP \u00D8${fmt(stirrupDiaMm)} $stirTxt" + (if (stirrupLegs > 2) " ($stirrupLegs LEGS)" else ""), lh, "TEXT")
            // The stirrup count, split the way the takeoff splits it: a label for each zone and a bare callout under
            // it. The two counts are the takeoff's own terms, so the sheet and the schedule cannot disagree; the
            // stations drawn on the elevation are a symbol of the pitch, not a second count, and the note below says
            // so rather than leaving a reader to count them.
            // Counted from the stations this view just drew, not from a takeoff object and not from a second
            // expression: the list above is the one count the schedule also reads. The two ends are counted
            // together because the walk lands on the right zone wherever the midspan spacing puts it, so the ends
            // can differ by one and "each end" would print a number the drawing does not have.
            if (stirrupStations.isNotEmpty()) {
                val zoneSets = com.civileg.app.domain.calculations.utils.BeamStirrupStations
                    .inSupportZone(stirrupStations, spanMm, zone)
                val midSets = stirrupStations.size - zoneSets
                ly -= lh * 1.8
                ex.addText(0.0, ly, "STIRRUP SETS - SUPPORT ZONES, BOTH ENDS", lh, "TEXT")
                ly -= lh * 1.8
                ex.addText(0.0, ly, SheetBarCallout.of(zoneSets, stirrupDiaMm, sSup), lh, "TEXT")
                ly -= lh * 1.8
                ex.addText(0.0, ly, "STIRRUP SETS - MIDSPAN", lh, "TEXT")
                ly -= lh * 1.8
                ex.addText(0.0, ly, SheetBarCallout.of(midSets, stirrupDiaMm, sMid), lh, "TEXT")
            }
            if (bent != null) { ly -= lh * 1.8; ex.addText(0.0, ly, "MARK 5 - BENT-UP ${bentN}\u00D8${fmt(bent.barDiaMm)} AT ${fmt(bent.angleDeg)} DEG, MID-DEPTH CROSSING ${bent.bentBars.joinToString(", ") { fmt(it.midDepthMm) }} mm FROM THE SUPPORT AXIS (CODE RULES, STIRRUPS NOT REDUCED)", lh, "TEXT") }
            if (stirrupLegs > 2) { ly -= lh * 1.8; ex.addText(0.0, ly, "5 INTERNAL LEGS \u00D8${fmt(stirrupDiaMm)} (${stirrupLegs - 2} PER STIRRUP, SAME SPACING)", lh, "TEXT") }
        }
        }
        // Three sections, left to right in the order the cut markers are read on the elevation: A-A at the left
        // support, B-B at mid-span, C-C at the right support. Each is drawn at 3:1 so the bars read next to the
        // full-span elevation; labels keep true mm. Every bar is drawn on the layer of its own steel type, so the
        // bottom bars, the top bars and the stirrups are three colours here as they are on the elevation.
        val sxL = 300.0
        val sw = widthMm * f
        val sd = depthMm * f
        val sc = coverMm * f
        val sdia = stirrupDiaMm * f
        if (showSec) {
            val cutsToDraw: List<Pair<String, BeamSectionCut>> = if (part == BeamSheetPart.SECTION) {
                listOf(
                    when (sectionCut) {
                        BeamSectionCut.A -> "A-A" to BeamSectionCut.A
                        BeamSectionCut.SUPPORT -> "1-1" to BeamSectionCut.SUPPORT
                        BeamSectionCut.MID -> "2-2" to BeamSectionCut.MID
                    }
                )
            } else {
                listOf("A-A" to BeamSectionCut.SUPPORT, "B-B" to BeamSectionCut.MID, "C-C" to BeamSectionCut.SUPPORT)
            }
            val secPitch = sw + 500.0
            cutsToDraw.forEachIndexed { ci, cutSpec ->
                val cutName = cutSpec.first
                val cut = cutSpec.second
                val x0 = sxL + ci * secPitch
                ex.addText(x0, secBottom + sd + 150.0, "SECTION $cutName (3:1)", r * 0.9, "TEXT")
                ex.rect(x0, secBottom, sw, sd, "BEAMS")
                val cw = sw - 2.0 * sc
                val ch = sd - 2.0 * sc
                val tail = Detailing.stirrupExt(stirrupDiaMm) * f
                val st = closedStirrupPath(cw, ch, tail).map { (px, py) -> px + x0 + sc to py + secBottom + sc }
                ex.addPolyline(st, "0_REBAR_STIRRUP", closed = false)
                // Multi-leg stirrup (ECP b >= 400 mm): (legs - 2) straight internal legs, equally spaced between the outer legs, full clear height.
                for (k in 1..(stirrupLegs - 2).coerceAtLeast(0)) {
                    val lx = x0 + sc + cw * k / (stirrupLegs - 1)
                    ex.addLine2D(lx, secBottom + sc, lx, secBottom + sc + ch, "0_REBAR_STIRRUP")
                }
                val sIns = sc + sdia
                fun layers(count: Int, diaT: Double, fromBottom: Boolean, layer: String) {
                    val dia = diaT * f
                    val innerL = x0 + sIns + dia / 2.0
                    val innerR = x0 + sw - sIns - dia / 2.0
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
                            ex.rebar(xx, yy, dia, layer)
                        }
                    }
                }
                // Support-zone cut with bent bars: they have left the bottom layer and sit with the top bars.
                val atSupportBent = bent != null && cut == BeamSectionCut.SUPPORT
                val shownBottom = if (atSupportBent) bottomCount - bentN else bottomCount
                if (shownBottom > 0) layers(shownBottom, bottomDiaMm, true, "0_REBAR_BOTTOM")
                if (atSupportBent) {
                    val topShown = (if (topCount > 0 && topDiaMm > 0.0) topCount else 0) + bentN
                    layers(topShown, if (topCount > 0 && topDiaMm > 0.0) topDiaMm else bent!!.barDiaMm, false, "0_REBAR_TOP")
                } else if (topCount > 0 && topDiaMm > 0.0) layers(topCount, topDiaMm, false, "0_REBAR_TOP")
                // Dimensions outside the section, on their own line with the ticks at each end: the vertical one sits
                // clear of the outline, which the old 150 mm offset crossed.
                ex.addDimensionH(x0, x0 + sw, secBottom - 320.0, fmt(widthMm), offset = 100.0)
                ex.addDimensionV(secBottom, secBottom + sd, x0 + sw + 420.0, fmt(depthMm), offset = 100.0, elementXmm = x0 + sw)
                // The bar numbers sit beside their bars, on the bar's own colour, not on the section's corners.
                val rc = r * 0.8
                // Each mark sits against its own bar group, inside the outline: on the first bottom bar, on the first
                // top bar, and on the stirrup leg. Outside the section they read as floating beside the concrete.
                val markInsetX = x0 + sIns + bottomDiaMm * f * 1.15
                markOnBar(ex, "1", markInsetX, secBottom + sIns + bottomDiaMm * f / 2.0, rc, "0_REBAR_BOTTOM")
                if (topCount > 0 && topDiaMm > 0.0) {
                    markOnBar(ex, "2", x0 + sIns + topDiaMm * f * 1.15, secBottom + sd - sIns - topDiaMm * f / 2.0, rc, "0_REBAR_TOP")
                }
                markOffLine(ex, "3", x0 + sc + rc * 2.6, secBottom + sd * 0.5, x0 + sc, secBottom + sd * 0.5, rc, "0_REBAR_STIRRUP")
                if (part == BeamSheetPart.SECTION) {
                    val lh = r * 0.6
                    val lx = x0 + sw + 900.0
                    var ly = secBottom + sd - lh
                    fun leg(t: String) { ex.addText(lx, ly, t, lh, "TEXT"); ly -= lh * 1.9 }
                    val shownSpacing = if (cut == BeamSectionCut.SUPPORT) sSup else sMid
                    leg("1 BOTTOM ${shownBottom}\u00D8${fmt(bottomDiaMm)}")
                    if (atSupportBent) leg("MARK 5 - BENT-UP ${bentN}\u00D8${fmt(bent!!.barDiaMm)} ON TOP HERE")
                    if (topCount > 0 && topDiaMm > 0.0) leg("2 TOP ${topCount}\u00D8${fmt(topDiaMm)}")
                    leg("3 STIRRUP " + SheetBarCallout.spacingText(0, stirrupDiaMm, shownSpacing) + (if (stirrupLegs > 2) " ($stirrupLegs LEGS)" else ""))
                    when (cut) {
                        BeamSectionCut.SUPPORT -> leg("ZONE: 0 TO ${fmt(zone)} AND ${fmt(spanMm - zone)} TO ${fmt(spanMm)} mm")
                        BeamSectionCut.MID -> leg("ZONE: ${fmt(zone)} TO ${fmt(spanMm - zone)} mm")
                        BeamSectionCut.A -> leg("ZONE: WHOLE SPAN, ONE STIRRUP SPACING")
                    }
                }
            }
        }
        // Shapes panel and schedule
        val shapes = ArrayList<BarShape>()
        // Every code goes through the same entry: ECP and SBC split to the 12 m stock with their own lap rules and
        // their own bar-size limits, ACI states the bar instead of inventing a splice. Top bars take eta = 1.3 when
        // the beam is deeper than 300 mm (SBC 304-CR-2018 25.4.2.4 top-bar factor).
        // The ECP note below still reads the same flag it always did; it is now only a note flag, the split itself
        // comes from stockWire.
        // The lap and stock basis these four used to feed is report text now (beamSheetReportNotes), not sheet text.
        // The rows below, the schedule total, the results card and the BOQ all read the take-off taken at the top of
        // this sheet, so a weight cannot be computed one way here and another way in the BOQ.
        // The stirrup count is the takeoff's, not a second copy of the rule (BeamSteelTakeoff owns it).
        val stirrupSets = takeoff.line("3")?.count ?: 0
        // The zone callouts print the takeoff's own two terms, never a ceil() run again in the drawing: 2 x one
        // zone plus the midspan is the count above by construction, and a second copy of the rule would agree
        // today and drift tomorrow. Null means the line was not split into zones, and then no zone callout prints.
        val stirrupZoneCount = takeoff.line("3")?.supportZoneCount
        val stirrupMidCount = takeoff.line("3")?.midspanCount
        // The bent-up bars leave the bottom layer, so mark 1 schedules only the bars that stay there and mark 4
        // carries the ones that left. Both rows are weighed from the takeoff's own kg, so the schedule total is
        // the sum of the rows and the bars are neither counted twice nor lost.
        val bentKg = if (bentN > 0 && bent != null && bottomLine != null && bottomLine.count > 0)
            bottomLine.kg * bentN / bottomLine.count else 0.0
        bottomLine?.let { l ->
            shapes += BarShape("1", listOf(0.0 to 0.0, barLen to 0.0), bottomDiaMm, 0.0, (l.count - bentN).coerceAtLeast(0),
                cutMm = l.cutMm, stock = l.stock, weightKg = l.kg - bentKg,
                basis = if (bentN > 0) listOf("$bentN OF THESE BARS LEFT THE BOTTOM LAYER: SCHEDULED AS MARK 5") else emptyList())
        }
        // Mark 5: the bent-up bars, drawn as the side profile the elevation draws and measured along it.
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
            shapes += BarShape("5", pathBent, bent.barDiaMm, 0.0, bentN, cutMm = developedMm,
                weightKg = kgPerMmBent * developedMm * bentN,
                basis = listOf("DRAWN DEVELOPED LENGTH ${fmt(developedMm)} mm: NO BEND ALLOWANCE AND NO HOOK EXTENSION, SO THE CUT BAR IS LONGER (APP VALUE, NOT A CODE LENGTH)"))
        }
        takeoff.line("2")?.let { l ->
            shapes += BarShape("2", listOf(0.0 to 0.0, barLen to 0.0), topDiaMm, 0.0, l.count, cutMm = l.cutMm, stock = l.stock, weightKg = l.kg)
        }
        takeoff.line("3")?.let { l ->
            shapes += BarShape("3", closedStirrupPath(widthMm - 2.0 * coverMm, depthMm - 2.0 * coverMm, Detailing.stirrupExt(stirrupDiaMm)), stirrupDiaMm, l.spacingMm, l.count, closedStirrupNoLabel, l.cutMm,
                weightKg = l.kg,
                // The schedule row prints the same number the elevation does, so it carries the same qualification.
                basis = if (stirrupSpacingNominal) listOf("SPACING IS NOMINAL MINIMUM DETAILING, NOT A DESIGNED SPACING") else emptyList())
        }
        // Internal legs of a multi-leg stirrup are their own mark 4, the number the take-off gives them: (legs - 2) straight
        // legs of clear height h - 2 cover per stirrup, the same length rule as the takeoff and
        // CalculateElementBoq.calculateStirrupsWeight. No hook or bend is added.
        takeoff.line("4")?.let { l ->
            shapes += BarShape("4", listOf(0.0 to 0.0, l.cutMm to 0.0), stirrupDiaMm, l.spacingMm, l.count, cutMm = l.cutMm, weightKg = l.kg,
                basis = listOf("INTERNAL LEGS OF THE MULTI-LEG STIRRUP"))
        }
        val panelW = maxOf(1800.0, spanMm * 0.3)
        // The bar shapes panel sits to the right of the sections, not to the right of the whole elevation: the frame is
        // fitted to the content, so a panel parked beyond the elevation widened the sheet and the plotter answered with
        // a smaller scale and an empty band under the drawing (Ahmed: "المقاس صغير جدا").
        val panelLeft = if (part == BeamSheetPart.REBAR) 0.0 else maxOf(spanMm + 300.0, sxL + 3.0 * (sw + 500.0) + 500.0)
        val sheetH = allElevY + depthMm + 300.0
        if (part == BeamSheetPart.ALL || part == BeamSheetPart.REBAR) barShapesPanel(
            ex, panelLeft, sheetH, panelW, sheetH, shapes, "BAR SHAPES",
            // Each shape is drawn in its bar's own colour, so a shape and the bar it belongs to are one colour.
            shapeLayer = { sh ->
                when (sh.mark) {
                    "1" -> "0_REBAR_BOTTOM"
                    "2" -> "0_REBAR_TOP"
                    "3" -> "0_REBAR_STIRRUP"
                    "5" -> "0_REBAR_BOTTOM"
                    else -> "REBAR"
                }
            },
            shapeInset = 0.22,
            // What each shape is: its own count, diameter and cut, written beside its mark circle.
            shapeLabel = { sh -> "${sh.count}\u00D8${fmt(sh.diameterMm)}  L=${fmt(sh.cutMm)}" }
        )
        val frameW = when (part) {
            BeamSheetPart.ALL -> maxOf(panelLeft + panelW, spanMm)
            BeamSheetPart.ELEVATION -> spanMm
            BeamSheetPart.SECTION -> 300.0 + widthMm * f + 450.0 + 1500.0
            BeamSheetPart.REBAR -> panelW
        }
        val frameH = when (part) {
            BeamSheetPart.ALL, BeamSheetPart.REBAR -> sheetH
            BeamSheetPart.ELEVATION -> elevY + depthMm + 300.0
            BeamSheetPart.SECTION -> secBottom + depthMm * f + 300.0
        }
        // The drawing carries at most four short lines (Ahmed's rule, 21 Dec): the steel set as marks, the stirrup
        // callout, the cover, and one status line. Everything the old block printed here - the lap and cut-length
        // basis, the termination and anchorage notes, the top-bar cut-off, the bent-bar and multi-leg notes, the
        // code-acceptance and unresolved lines - is report text in the beam report's own section (BeamSheetReportText),
        // not a monospace dump under the drawing. A sentence the report already carries is dropped there, not repeated.
        val statusLine = reviewNotes.firstOrNull {
            it.contains("NOT A FABRICATION DETAIL") || it.contains("NOT FOR CONSTRUCTION") || it.contains("PRELIMINARY")
        } ?: "REVIEW ONLY - NOT A FABRICATION DETAIL"
        val steelLine = buildString {
            append("TOP ")
            append(if (topCount > 0 && topDiaMm > 0.0) "${topCount}T${fmt(topDiaMm)}" else "NONE")
            append("   BOTTOM ${(bottomCount - bentN).coerceAtLeast(0)}T${fmt(bottomDiaMm)}")
            if (bentN > 0 && bent != null) append("   BENT ${bentN}T${fmt(bent.barDiaMm)} (MARK 5)")
        }
        // The two spacings are written on the elevation, at the stirrups they belong to. This line states the bar and
        // the count and does not repeat them: one number, one voice (reference sheet).
        val stirrupLine = "3 STIRRUPS T${fmt(stirrupDiaMm)}" +
            (if (stirrupLegs > 2) ", $stirrupLegs LEGS" else "") + (if (stirrupSpacingNominal) " (NOMINAL SPACING)" else "")
        val coverLine = "COVER ${fmt(coverMm)} mm"
        val partNotes = if (part == BeamSheetPart.ALL || part == BeamSheetPart.REBAR) {
            listOf(steelLine, stirrupLine, coverLine, statusLine)
        } else emptyList()
        return ex.notes(title, frameW, frameH, "", "", partNotes)
    }

    /**
     * The beam sheet's report text: every note the drawing used to print under itself and no longer does.
     *
     * Ahmed's rule (21 Dec): the drawing carries at most four short lines; everything else is report prose in the
     * beam report's own section. The sentences are the ones the sheet printed before, unchanged, so nothing the
     * engineer could read on the sheet is lost - it moved. A sentence the report already carries is dropped where
     * the report is assembled, not repeated here.
     */
    fun beamSheetReportNotes(
        spanMm: Double, widthMm: Double, depthMm: Double, coverMm: Double,
        bottomDiaMm: Double, bottomCount: Int, topDiaMm: Double, topCount: Int,
        stirrupDiaMm: Double, stirrupLegs: Int, supportSpacingMm: Double, midSpacingMm: Double,
        supportZoneMm: Double, code: String, fyMpa: Double, fcuMpa: Double, stirrupSpacingNominal: Boolean
    ): List<String> {
        val sMid = if (midSpacingMm > 0.0) midSpacingMm else supportSpacingMm
        val topBarsEta = depthMm > 300.0
        val ecpLaps = code == "ECP" && fyMpa > 0.0 && fcuMpa > 0.0
        val takeoff = BeamSteelTakeoff.of(
            spanMm = spanMm, widthMm = widthMm, depthMm = depthMm, coverMm = coverMm,
            bottomDiaMm = bottomDiaMm, bottomCount = bottomCount,
            topDiaMm = topDiaMm, topCount = topCount,
            stirrupDiaMm = stirrupDiaMm, stirrupLegs = stirrupLegs,
            supportSpacingMm = supportSpacingMm, midSpacingMm = midSpacingMm, supportZoneMm = supportZoneMm,
            code = code, fyMpa = fyMpa, fcuMpa = fcuMpa
        )
        val stirrupSets = takeoff.line("3")?.count ?: 0
        val internalLegCount = ((stirrupLegs - 2).coerceAtLeast(0)) * stirrupSets
        val barLen = spanMm - 2.0 * coverMm
        val wireBottom = Detailing.stockWire(code, "1", barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false)
        val wireTop = if (topCount > 0 && topDiaMm > 0.0) Detailing.stockWire(code, "2", barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topBarsEta) else (null to null)
        val split1 = wireBottom.first
        val split2 = wireTop.first
        val termNotes = ArrayList<String>()
        if (stirrupSpacingNominal) termNotes += "Stirrup spacing \u00D8${fmt(stirrupDiaMm)} at ${fmt(sMid)} mm centres is nominal minimum detailing: the shear demand does not exceed the concrete capacity the code allows without stirrups, so no stirrup was sized for shear and the spacing printed is the code maximum for the minimum detailing, not a spacing the design governed."
        if (stirrupLegs > 4) termNotes += "Stirrups: four branches where the web width is 400 mm or more, or where the width exceeds the depth, with the spacing between branches not more than 250 mm (ECP 203 4-2-2-1-6(b)). $stirrupLegs branches here: the extra branches are the app holding the 250 mm bound, not a number the clause prints. Where the overall depth is not supplied, the width-against-depth trigger is evaluated on the effective depth, which is smaller, so it can ask for four branches where the clause would not; the result card says which depth was used. Where hoops are not required, stirrups with seismic hooks at both ends are spaced at not more than d/2 throughout the beam (SBC 304 18.6.4.6)."
        termNotes += "Bar termination: all ${bottomCount} bottom bars run the full length into the supports, more than the one third (simple support) or one fourth (other support) of the positive bars that must enter the support at least 150 mm, SBC 304 9.7.3.8.1-2: OK"
        // The design code is known here - this function takes it and the caller passes it - so the anchorage line prints
        // the code's own development length, from the same engine call the design pages make, with the clause it came
        // from. Only a call the engine cannot answer keeps a refusal, and then the refusal states why.
        val anchorage = if (fyMpa > 0.0 && fcuMpa > 0.0 && bottomDiaMm > 0.0) {
            runCatching {
                com.civileg.app.domain.calculations.CalculationFactory
                    .getBeamDesign(com.civileg.app.domain.entities.DesignCode.valueOf(code))
                    .calculateDevelopmentLength(
                        bottomDiaMm, fyMpa, fcuMpa,
                        com.civileg.app.domain.entities.BarLocation.BOTTOM,
                        com.civileg.app.domain.entities.CoatingType.UNCOATED
                    )
            }.getOrNull()
        } else null
        termNotes += if (anchorage != null && anchorage > 0.0) {
            BeamAnchorageNote.sentence(code = code, ldMm = anchorage, dbMm = bottomDiaMm, fcuMpa = fcuMpa, topBar = false)
        } else {
            "Anchorage at the support face: the development length is not computed on this sheet because the bar diameter, the steel strength and the concrete strength are not all supplied (fcu" +
                (if (fcuMpa > 0.0) " = ${fmt(fcuMpa)} MPa" else " not entered") + "); the support must provide the code development length"
        }
        if (ecpLaps) {
            val lap1 = Detailing.lapEcp(bottomDiaMm, fyMpa, fcuMpa, false)
            termNotes += "Bar schedule (ECP 203 4-2-5-4-1): lap = 1.3 x lb, bottom dia ${fmt(bottomDiaMm)} = ${fmt(lap1)} mm" +
                (if (topCount > 0 && topDiaMm > 0.0) ", top dia ${fmt(topDiaMm)} = ${fmt(Detailing.lapEcp(topDiaMm, fyMpa, fcuMpa, topBarsEta))} mm" else "") +
                (if (split1 == null && split2 == null) "; every bar fits the ${fmt(Detailing.STOCK_MM)} mm stock length, no splice added" else "; bars over ${fmt(Detailing.STOCK_MM)} mm are split with this lap and the cut length includes it")
            if (bottomDiaMm > 32.0 || (topCount > 0 && topDiaMm > 32.0)) termNotes += "ECP: bars over 32 mm may not be lap spliced; use couplers or welding (not drawn)"
        } else if (code == "SBC" && fyMpa > 0.0 && fcuMpa > 0.0) {
            termNotes += "Bar schedule: a bar longer than the 12 m stock is split with a Class B tension lap (SBC 304 25.5.2.1, Table 25.5.2.1); its row gives the lap, the segments and the strength the lap was computed from"
        } else {
            termNotes += "Bar schedule: a bar longer than the 12 m stock is stated on its row; no splice length is computed on this sheet, and the detailer provides the splice"
        }
        if (topCount > 0) termNotes += "Top bars are drawn full length with no cut-off, so the extension past the cut-off of the greater of d and 12 db (9.7.3.3) does not arise; curtailment over the supports is not drawn, the calc gives one top area (conservative)"
        if (stirrupLegs > 2) termNotes += "Mark 3 is the outer closed stirrup of a $stirrupLegs-leg stirrup. Mark 5 is the ${stirrupLegs - 2} internal leg(s) of each stirrup, scheduled as straight bars of clear height h - 2 x cover, $internalLegCount in total (${stirrupLegs - 2} x $stirrupSets stirrups); no hooks or bends are included in mark 5, the detailer adds them"
        return termNotes
    }

    /**
     * Rectangular column sheet driven by the calc result: elevation with the starter hook into the footing, the lap zone and ties
     * at the calc spacing, section with the bars at the corners and along the faces (never a loose bar off the faces) and a closed tie
     * with 135 degree hooks, mark callouts (1 longitudinal, 2 tie), bar shapes panel and schedule.
     * Values: the hook bend and leg come from HookGeometry (bend ECP 203-2025 Table 4-7, leg the app's own convention),
     * the tie hook from SBC 304-CR-2018 Table 25.3.2, 25.5.5.1(a) (compression lap).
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
        /**
         * The lap splice of the longitudinal bar, mm, as the design formed it - `ColumnResult.columnLap`. Required, and
         * deliberately not derived here: this sheet used to call `Detailing.lsc(barDiaMm, fyMpa)`, which is the right
         * clause for an ordinary column and blind to the tension branch 18.7.4.3 requires of a special moment frame, so
         * a third owner of one number is what made the sheet and the schedule disagree. 0 draws no lap, which is what a
         * result with no splice gets.
         */
        lapMm: Double,
        reviewNotes: List<String> = emptyList(),
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList(),
        /** 0 = the full sheet (export, PDF, All view). 1 = elevation only, 2 = cross-section only, 3 = bar shapes and schedule only: same drawing code, so every part equals the full sheet. Parts have no frame or title block. */
        part: Int = 0,
        /**
         * TRUE for a circular column: the tie is a closed ring, not a rectangle. The elevation is the same drawing either
         * way - in elevation the member is its silhouette - but the tie's shape and its cut length are not: a ring is
         * pi (D - 2c - db) around the centreline plus the two 135 degree hooks, where the rectangular stirrup is
         * 2(b + h) less cover with a corner correction. The section part of this sheet is never drawn for a circle (that
         * is columnSectionCircular), so this switches the bar-shapes panel and the tie's basis line and nothing else.
         */
        circularTie: Boolean = false
    ): DxfDrawable = DxfDrawable { ex ->
        val drawElev = part == 0 || part == 1
        val drawSec = part == 0 || part == 2
        // The tie spacing is required, not floored. A column's ties are mandatory detailing, so a result that carries no
        // tie spacing is not a design this sheet can draw: the floor that used to stand here printed "17Ø10 @ 50" in the
        // callout and put a 50 mm pitch in the schedule, a spacing nothing designed. Removing it alone would be worse -
        // the tie walk below steps by sT, so a zero spacing hangs it, and the per-metre line divides by sT - so the
        // input is refused here instead, beside the tie diameter that is refused for the same reason.
        require(
            widthMm > 0 && depthMm > 0 && heightMm > 0 && barCount >= 4 && barDiaMm > 0 && tieDiaMm > 0 &&
                tieSpacingMm > 0
        ) { "the column sheet needs a tie spacing: a result with none has no ties to draw or schedule" }
        val r = (widthMm / 5.0).coerceIn(60.0, 120.0)
        val sT = tieSpacingMm
        val f = 3.0
        val lap = lapMm
        val hook = com.civileg.app.domain.calculations.detailing.HookGeometry.legMm(barDiaMm)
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
        ex.addViewTitle(elevX, heightMm + 250.0, "ELEVATION", r * 0.9, "TEXT")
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
            // The lap label is body text: it prints at the sheet's text height, not at 0.6 of it. It sat at
            // maxOf(75, 50) = 75 model mm = 1.50 mm on paper at 1:50 while every other label on the elevation
            // printed at 2.50. The heightMm / 60 floor underneath is kept for a column so short that the sheet's
            // own height is the smaller number.
            val lapH = maxOf(r, heightMm / 60.0)
            ex.addText(lx - 50.0 - lapTxt.length * lapH * 0.72, ly - lapH / 2.0, lapTxt, lapH, "TEXT")
        }
        ex.addDimensionV(0.0, heightMm, elevX + widthMm + 250.0, fmt(heightMm), offset = 100.0)
        ex.addText(elevX + widthMm + 500.0, heightMm * 0.5, "${nTies}Ø${fmt(tieDiaMm)} @ ${fmt(sT)}", maxOf(r, heightMm / 60.0), "TEXT", 90.0)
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
        // ACI 318M-14 25.7.2.3(b): no unsupported bar farther than 150 mm clear along the tie from a laterally
        // supported one. The rule is ColumnTieLayout's, the same one the Compose section reads, so the sheet and the
        // screen cannot ask for an inner tie on different designs. It used to be a bare 150 mm gap test here and a bar
        // count above 8 on the screen.
        val tieRule = com.civileg.app.domain.calculations.column.ColumnTieLayout.of(
            placement.points.orEmpty(), barDiaMm
        )
        val crossAcross = tieRule.needsInnerTie && a > 0 && tieRule.unsupported.any { it.face == "top" || it.face == "bottom" }
        val crossDown = tieRule.needsInnerTie && b > 0 && tieRule.unsupported.any { it.face == "left" || it.face == "right" }
        var nCrossSets = 0
        val useDiamond = tieRule.needsInnerTie && a > 0 && b > 0
        if (useDiamond) {
            // the design reference printed: intermediate ties are extra closed stirrups overlapped with the outer one.
            // Here a closed diamond stirrup through the four mid-face bars, so every bar is held by a tie corner.
            val mx = (x0 + x1) / 2.0; val my = (y0 + y1) / 2.0
            if (drawSec) ex.addPolyline(listOf(x0 to my, mx to y1, x1 to my, mx to y0), "0_REBAR_STIRRUP", closed = true)
            nCrossSets = 1
            if (drawSec) callout(ex, "3", secX + sw * 0.28, secH + r * 2.4, (x0 + mx) / 2.0, (my + y1) / 2.0, r)
        } else {
            val crossAcrossL = crossAcross
            if (crossAcrossL) { for (k in 1..a) { val xx = x0 + k * (x1 - x0) / (a + 1); if (drawSec) ex.addLine2D(xx, y0, xx, y1, "0_REBAR_STIRRUP") }; nCrossSets += a }
            if (crossDown) { for (k in 1..b) { val yy = y0 + k * (y1 - y0) / (b + 1); if (drawSec) ex.addLine2D(x0, yy, x1, yy, "0_REBAR_STIRRUP") }; nCrossSets += b }
            if (nCrossSets > 0) {
                if (drawSec) { if (crossAcross) callout(ex, "3", secX + sw * 0.5, secH + r * 2.4, x0 + (x1 - x0) / (a + 1), y1, r)
                else callout(ex, "3", secX - r * 2.5, secH * 0.62, x0, y0 + (y1 - y0) / (b + 1), r) }
            }
        }
        if (drawSec) callout(ex, "1", secX - r * 2.5, y0 + 150.0, x0, y0, r)
        if (drawSec) callout(ex, "2", secX + sw + r * 2.2, secH * 0.5, secX + sw - sc, secH * 0.5, r)
        if (drawSec) ex.addDimensionH(secX, secX + sw, -320.0, fmt(depthMm), offset = 100.0)
        if (drawSec) ex.addDimensionV(0.0, secH, secX + sw + 450.0, fmt(widthMm), offset = 100.0)
        if (part == 2) {
            // Mark legend for the callouts (marks as in the schedule).
            val lt = r * 0.8
            var ly = -760.0
            ex.addText(secX, ly, "MARKS", lt, "TEXT"); ly -= lt * 1.8
            ex.addText(secX, ly, "1  MAIN BARS ${barCount}\u00D8${fmt(barDiaMm)}", lt, "TEXT"); ly -= lt * 1.8
            ex.addText(secX, ly, "2  TIE " + SheetBarCallout.spacingText(0, tieDiaMm, sT) + ", 135 deg hooks", lt, "TEXT"); ly -= lt * 1.8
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
            if (circularTie) {
                // The ring: one continuous bend around the bar centreline, two 135 degree hooks, no corners to correct.
                val ringInner = widthMm - 2.0 * coverMm
                val p2 = closedRingPath(ringInner, Detailing.stirrupExt(tieDiaMm))
                val c2 = Detailing.stirrupCutCircular(ringInner, tieDiaMm)
                shapes += BarShape("2", p2, tieDiaMm, sT, nTies, emptySet(), c2,
                    labels = mapOf(0 to fmt(Detailing.stirrupExt(tieDiaMm))),
                    basis = listOf(
                        "closed ring, no corners: pi x (${fmt(ringInner)} - ${fmt(tieDiaMm)}) centreline = ${fmt(Math.PI * (ringInner - tieDiaMm))}",
                        "plus two 135deg hooks ext ${fmt(Detailing.stirrupExt(tieDiaMm))} and their arcs; cut ${fmt(c2)}, $nTies ties = 3000 / ${fmt(sT)}"
                    ))
            } else {
                val p2 = closedStirrupPath(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, Detailing.stirrupExt(tieDiaMm))
                val hookIdx = (0 until p2.size - 1).filter { k -> kotlin.math.abs(kotlin.math.hypot(p2[k + 1].first - p2[k].first, p2[k + 1].second - p2[k].second) - Detailing.stirrupExt(tieDiaMm)) < 1.0 }
                val c2 = Detailing.stirrupCut(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, tieDiaMm)
                shapes += BarShape("2", p2, tieDiaMm, sT, nTies, closedStirrupNoLabel, c2,
                    labels = hookIdx.associateWith { fmt(Detailing.stirrupExt(tieDiaMm)) },
                    basis = listOf("two 135deg hooks, ext ${fmt(Detailing.stirrupExt(tieDiaMm))}; 2x(${fmt(depthMm - 2.0 * coverMm)}+${fmt(widthMm - 2.0 * coverMm)}) centreline, 4 corners", "cut ${fmt(c2)}, $nTies ties = 3000 / ${fmt(sT)}"))
            }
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
        tieNotes += "Tie spacing ${fmt(sT)} mm: limit ${fmt(maxTie)} mm (SBC 304 25.7.2.1(b)) " + (if (sT <= maxTie) "OK" else "NOT SATISFIED") + "; limit ${fmt(elMax)} mm (the design reference, ECP 203 6-4-7 g) " + if (sT <= elMax) "OK" else "NOT SATISFIED"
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
            tieNotes += "ECP 203 (6-4-7 h): tie volume per metre ${String.format(java.util.Locale.US, "%.2f", pct)}% of the concrete volume, at least 0.25%: " + if (pct >= 0.25) "OK" else "NOT SATISFIED"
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
        // No floor: a result that holds no stirrups carries a spacing of 0.0, and a 50 mm pitch here would be a
        // layout nothing designed. The elevation draws its outline and leaves the stirrups out.
        if (stirrupSpacingMm > 0.0) {
            var s = coverMm
            while (s <= spanMm - coverMm) {
                ex.vLine(s, coverMm, depthMm - coverMm, "STIRRUPS")
                s += stirrupSpacingMm
            }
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
        /**
         * What the section is made of and how it stands, so the sheet a reader takes away can be checked: the clear cover,
         * the strengths the design was formed at, and the verdict. Null prints no line - a sheet must not invent any of
         * the three. The circular sheet had none of them, and it is the sheet the page actually shows.
         */
        fcuMpa: Double? = null,
        fyMpa: Double? = null,
        statusWord: String? = null,
        /** English warnings that change how the sheet is read; the caller passes exportWarnings(...). Empty prints no block. */
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val rr = diameterMm / 2.0
        val ox = sectionLeftBand(diameterMm, diameterMm)
        ex.addCircle(ox + rr, rr, rr, "COLUMNS")
        ex.addCircle(ox + rr, rr, (rr - coverMm).coerceAtLeast(1.0), "STIRRUPS")
        // The bar ring comes from the shared placement rule (ColumnBarPlacement.circular), the same one the screen's
        // section drawing reads. This loop used to own the radius and the start angle, which is how the screen came to
        // draw the same column on a wider ring: D/2 - cover here, D/2 - cover - tie - db/2 there.
        val ring = ColumnBarPlacement.circular(diameterMm, coverMm, tieDiaMm, mainBarDiaMm, mainBarCount)
        ring.points.orEmpty().forEach { (px, py) -> ex.rebar(ox + px, py, mainBarDiaMm) }
        dimensionOutline(ex, diameterMm, diameterMm, ox)
        ex.notes(
            title,
            diameterMm + ox,
            diameterMm,
            "TIES Ø${fmt(tieDiaMm)} AT ${fmt(tieSpacingMm)} mm",
            "MAIN ${mainBarCount}Ø${fmt(mainBarDiaMm)}",
            summaryLines = sectionFactLines(coverMm, fcuMpa, fyMpa, statusWord) + warningLines(warnings),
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
        /**
         * What the section is made of and how it stands, so the sheet a reader takes away can be checked: the clear cover,
         * the strengths the design was formed at, and the verdict. Null prints no line - a sheet must not invent any of
         * the three. The circular sheet had none of them, and it is the sheet the page actually shows.
         */
        fcuMpa: Double? = null,
        fyMpa: Double? = null,
        statusWord: String? = null,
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
            "TIES Ø${fmt(tieDiaMm)} AT ${fmt(tieSpacingMm)} mm",
            "MAIN ${mainBarCount}Ø${fmt(mainBarDiaMm)}",
            summaryLines = sectionFactLines(coverMm, fcuMpa, fyMpa, statusWord) + warningLines(warnings),
            topGap = sectionDimBand(widthMm, depthMm),
            titleBelowNotes = true
        )
    }

    /**
     * One dimension line on a polygon section, in the section's own axes before the sheet's offset is applied.
     *
     * A T has four numbers and an L has three, and a section sheet that prints two of them is a sheet a reader cannot
     * check the member against. [atMm] is the line's position: the y of a horizontal dimension, the x of a vertical one.
     */
    data class PolygonSectionDimension(
        val horizontal: Boolean,
        val fromMm: Double,
        val toMm: Double,
        val atMm: Double,
        val text: String
    )

    /**
     * The cross-section of a column whose boundary is a polygon - a T or an L - drawn from the section the design was
     * formed on, not from a rectangle that would picture a member nobody designed.
     *
     * The boundary is [outlineMm] (the section's own vertices, counter-clockwise, x from the left fibre and y from the
     * bottom one), the tie is [tieOutlineMm] (that boundary offset inward by the edge distance the bars were placed at),
     * and the bars are [barPointsMm] - the positions the design actually used. Every one of the three comes from the
     * geometry and the placement, so the sheet cannot draw a section the engine did not form.
     */
    fun columnSectionPolygon(
        title: String,
        outlineMm: List<Pair<Double, Double>>,
        tieOutlineMm: List<Pair<Double, Double>>?,
        barPointsMm: List<Pair<Double, Double>>,
        mainBarDiaMm: Double,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        /** One entry per number the page entered, so every one of them is dimensioned on the sheet. */
        dimensions: List<PolygonSectionDimension>,
        /**
         * The tie's cutting length, mm, from [Detailing.tieCutPolygon] on the same centreline this draws the tie along.
         * Null prints no line: a sheet does not invent a length it was not given.
         */
        tieCutMm: Double? = null,
        fcuMpa: Double? = null,
        fyMpa: Double? = null,
        statusWord: String? = null,
        warnings: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        if (outlineMm.size < 3) return@DxfDrawable
        val minX = outlineMm.minOf { it.first }
        val minY = outlineMm.minOf { it.second }
        val widthMm = outlineMm.maxOf { it.first } - minX
        val heightMm = outlineMm.maxOf { it.second } - minY
        val ox = sectionLeftBand(widthMm, heightMm)
        fun place(p: Pair<Double, Double>) = (p.first - minX + ox) to (p.second - minY)
        ex.addPolyline(outlineMm.map(::place), "COLUMNS", closed = true)
        tieOutlineMm?.takeIf { it.size >= 3 }?.let { ex.addPolyline(it.map(::place), "COLUMNS", closed = true) }
        barPointsMm.forEach { p ->
            val q = place(p)
            ex.rebar(q.first, q.second, mainBarDiaMm)
        }
        // The dimension band is taken from the section's smaller side, the same rule dimensionOutline uses, so a T and
        // an L are dimensioned at the scale a rectangle is.
        val dim = (minOf(widthMm, heightMm) * 0.22).coerceIn(30.0, 180.0)
        for (d in dimensions) {
            if (d.horizontal) {
                ex.addDimensionH(d.fromMm - minX + ox, d.toMm - minX + ox, d.atMm - minY, d.text, offset = dim)
            } else {
                ex.addDimensionV(d.fromMm - minY, d.toMm - minY, d.atMm - minX + ox, d.text, offset = dim)
            }
        }
        ex.notes(
            title,
            widthMm + ox,
            heightMm,
            "TIES \u00d8${fmt(tieDiaMm)} AT ${fmt(tieSpacingMm)} mm",
            "MAIN ${barPointsMm.size}\u00d8${fmt(mainBarDiaMm)}",
            summaryLines = sectionFactLines(null, fcuMpa, fyMpa, statusWord) +
                listOfNotNull(tieCutMm?.let { "TIE CUT ${fmt(it)} mm, closed tie with 2 x 135 hooks" }) +
                warningLines(warnings),
            topGap = sectionDimBand(widthMm, heightMm),
            titleBelowNotes = true
        )
    }

    /**
     * Clear band under a section for its horizontal dimension (line at y = -dim, text above it) so the notes and the title block start below the dimension,
     * not on it. Same [dim] as dimensionOutline.
     */
    /**
     * The three facts a reader needs on a section sheet, in the order he checks them: the cover the bars were placed at,
     * the strengths the design was formed at, and the verdict. A null prints nothing, so a result that carries none of
     * them prints no line rather than a plausible default.
     */
    internal fun sectionFactLines(coverMm: Double?, fcuMpa: Double?, fyMpa: Double?, status: String?): List<String> =
        listOfNotNull(
            coverMm?.let { "COVER ${fmt(it)} mm" },
            if (fcuMpa != null || fyMpa != null)
                "MATERIALS " + listOfNotNull(
                    fcuMpa?.let { "fcu ${fmt(it)} MPa" },
                    fyMpa?.let { "fy ${fmt(it)} MPa" }
                ).joinToString(", ")
            else null,
            status?.let { "STATUS $it" }
        )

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
        // No floor: a spacing of 0.0 means the result holds no main bars, and a 50 mm pitch would be a layout nobody
        // designed. The note below states the same absence.
        if (mainSpacingMm > 0.0) {
            var x = coverMm
            while (x <= spanMm - coverMm) {
                ex.rebar(x, botY, mainBarDiaMm)
                if (temperatureBarDiaMm > 0.0) ex.rebar(x, topY, temperatureBarDiaMm)
                x += mainSpacingMm
            }
        }
        dimensionOutline(ex, spanMm, thicknessMm)
        ex.notes(
            title,
            spanMm,
            thicknessMm,
            "MAIN " + SheetBarCallout.spacingText(SheetBarCallout.runCount(spanMm, coverMm, mainSpacingMm), mainBarDiaMm, mainSpacingMm),
            "T=${fmt(thicknessMm)} mm",
            summaryLines
        )
    }

    /**
     * Solid slab sheet driven by the calc result: lxMm is the SHORT span and lyMm the long span (the caller orders them). Plan with the bottom mesh (mark 1 along the short span, mark 2 along the long span), top mesh marks 3 and 4 when the calc requires one, section through the short span,
     * mark callouts, shapes panel and schedule with cut lengths and kg. Bars are straight with the clear length less cover;
     * support top steel, curtailment and bent-up bars are not in the calc result and are not drawn.
     */
    /**
     * The longest single token the slab's bar panel must print on one line, in characters.
     *
     * A token cannot wrap, so the panel's column has to hold it: `REINFORCEMENT` in a caption, `PRELIMINARY` in the
     * schedule total. The caption floor in [SheetColumns] is wider than this today, which is why the column comes out at
     * the floor rather than here - but a caption that grows past the floor moves this number with it.
     */
    private const val PANEL_LONGEST_TOKEN_CHARS = 13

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
        topDiaMm: Double = 0.0,
        topSpacingMm: Double = 0.0,
        /** The code that designed this slab. The note block prints only the citations that code owns. */
        code: com.civileg.app.domain.entities.DesignCode,
        reviewNotes: List<String> = emptyList(),
        /** Shared slab detailing groups with their code context. When both are set the panel renders the
         * shared helper's scheduled lists (stock splits, laps, cranks); null/null keeps the geometric schedule. */
        slabGroups: List<com.civileg.app.domain.calculations.detailing.SlabBarDetailing.Group>? = null,
        slabCtx: com.civileg.app.domain.calculations.detailing.SlabBarDetailing.CodeContext? = null,
        /** The design code the page designed with, "ECP", "ACI" or "SBC". Blank keeps the old strength-field guess for callers that pass nothing. */
        designCode: String = "",
        /** The bar count the design's own schedule states for mark 1. 0 = not supplied: the sheet prints no callout
         *  rather than one it worked out from the spacing, because a count this drawing derived is a second answer to
         *  a question the schedule already answered. */
        mainBarCount: Int = 0,
        /** The same, for mark 2. */
        secBarCount: Int = 0
    ): DxfDrawable = DxfDrawable { ex ->
        require(lxMm > 0 && lyMm > 0 && thicknessMm > 0 && mainDiaMm > 0 && mainSpacingMm > 0)
        val sec = if (secDiaMm > 0.0 && secSpacingMm > 0.0) secDiaMm else mainDiaMm
        val secSp = if (secDiaMm > 0.0 && secSpacingMm > 0.0) secSpacingMm else mainSpacingMm
        val r = (minOf(lxMm, lyMm) / 16.0).coerceIn(50.0, 110.0)
        // The design's own pitches. The two loops below count bars from these, so a floor here changed how many bars
        // the plan drew and printed a spacing the design had not chosen; neither loop steps by the spacing, so the
        // values cannot hang, and the require above already refuses a non-positive main spacing.
        val spM = mainSpacingMm
        val spS = secSp
        // Counts and the length they close, one fact: bars across a covered length run between centre lines, so
        // the clear length is the cover-to-cover length less one bar diameter and the count is ceil(clear /
        // pitch) + 1 - the arithmetic the slab schedule and the take-off use, so the plan, the callout and the
        // bar-shapes rows print one number. The ink spreads over that same clear length, which keeps the drawn
        // pitch at or below the design pitch.
        fun across(clearMm: Double, pitch: Double): Int =
            if (clearMm > 0.0 && pitch > 0.0) {
                com.civileg.app.domain.calculations.utils.StairQuantityReviewer.barsAcross(clearMm, pitch)
            } else 0
        val nMain = across(lyMm - 2.0 * coverMm - mainDiaMm, spM) // bars along lx, spread across ly
        val nSec = across(lxMm - 2.0 * coverMm - sec, spS)        // bars along ly, spread across lx
        val secY = 2900.0
        val planY = secY + maxOf(thicknessMm, 150.0) + 1500.0
        val H = planY + lyMm + 500.0
        val panelLeft = lxMm + 1600.0
        val panelW = maxOf(2400.0, lxMm * 0.5)
        ex.sheetFrame(panelLeft + panelW, H)
        ex.addViewTitle(0.0, planY + lyMm + 150.0, "PLAN", r * 0.9, "TEXT")
        ex.rect(0.0, planY, lxMm, lyMm, "SLABS")
        val shownMain = minOf(nMain, 60)
        for (i in 0 until shownMain) {
            val yy = planY + coverMm + mainDiaMm / 2.0 + i * (lyMm - 2.0 * coverMm - mainDiaMm) / maxOf(shownMain - 1, 1)
            ex.addLine2D(coverMm, yy, lxMm - coverMm, yy, "0_REBAR_BOTTOM")
        }
        val shownSec = minOf(nSec, 60)
        for (i in 0 until shownSec) {
            val xx = coverMm + sec / 2.0 + i * (lxMm - 2.0 * coverMm - sec) / maxOf(shownSec - 1, 1)
            ex.addLine2D(xx, planY + coverMm, xx, planY + lyMm - coverMm, "0_REBAR_DISTRIBUTION")
        }
        ex.addDimensionH(0.0, lxMm, planY - 250.0, fmt(lxMm), offset = 100.0)
        ex.addDimensionV(planY, planY + lyMm, lxMm + 250.0, fmt(lyMm), offset = 100.0)
        val yMark1 = planY + coverMm + (lyMm - 2.0 * coverMm) * (shownMain / 3) / maxOf(shownMain - 1, 1)
        val xMark2 = coverMm + (lxMm - 2.0 * coverMm) * (shownSec / 2) / maxOf(shownSec - 1, 1)
        callout(ex, "1", -r * 2.6, yMark1, coverMm + 5.0, yMark1, r)
        callout(ex, "2", xMark2, planY + lyMm + r * 2.2, xMark2, planY + lyMm - coverMm - 5.0, r)
        // The arrangement as its own text beside the mark: count, diameter and spacing, and nothing else in the
        // string, because the page gate reads every text that carries an "@" as a callout and requires exactly that
        // shape. The count is the schedule's, so the mark carries one number here and in the report.
        //
        // Queued, not written: these are numbers a reader measures, and a height taken from the element (r * 0.8, where
        // r is a fraction of the short span) prints at whatever the span happens to make it - 88 mm on a 1:50 sheet,
        // 1.76 mm on paper, under the 2.0 mm floor the paper check asserts. The queue resolves the height after the fit,
        // at the dimension style's own size, which is the paper height by construction at any denominator.
        if (mainBarCount > 0) {
            ex.addShapeLabel(-r * 1.7, yMark1 - r * 1.9, "${mainBarCount}Ø${fmt(mainDiaMm)} @ ${fmt(spM)} mm", where = "the slab plan")
        }
        if (secBarCount > 0) {
            ex.addShapeLabel(xMark2 + r * 0.9, planY + lyMm + r * 3.4, "${secBarCount}Ø${fmt(sec)} @ ${fmt(spS)} mm", where = "the slab plan")
        }
        // Section through lx
        ex.addViewTitle(0.0, secY + thicknessMm + 250.0, "SECTION (through short span)", r * 0.9, "TEXT")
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
            ex.addViewTitle(0.0, dy + dh + 200.0, "DETAIL (6:1, left end)", r * 0.8, "TEXT")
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
            // ECP pages pass cube fcu with fcCylMpa = 0 (see the fcCylMpa doc). Every code now goes through the one
            // wiring entry: ECP splits with its 1.3 lb lap, SBC with its Class B lap and its own bar-size limit, and
            // ACI states the bar instead of inventing a splice. The sheet's own design code decides the rule; deriving
            // it from the strength fields labelled an ACI slab SBC, which is why it is read from the parameter.
            val slabCode = code.name
            // fcPrimeMpa is left 0 so the SBC lap is computed from 0.8 fcu with the conversion printed on the row:
            // this page carries fcu, and fcCylMpa is documented as a cylinder strength but is filled with fcu by the
            // caller. Treating a cube strength as f'c would shorten the lap, which is the unconservative direction.
            val wire1 = Detailing.stockWire(slabCode, "1", lenMain, mainDiaMm, fyMpa, fcuMpa, 0.0, false)
            val wire2 = Detailing.stockWire(slabCode, "2", lenSec, sec, fyMpa, fcuMpa, 0.0, false)
            shapes += BarShape("1", listOf(0.0 to 0.0, lenMain to 0.0), mainDiaMm, spM, nMain, cutMm = wire1.first?.totalCutMm ?: lenMain, stock = wire1.first, basis = listOfNotNull(wire1.second))
            shapes += BarShape("2", listOf(0.0 to 0.0, lenSec to 0.0), sec, spS, nSec, cutMm = wire2.first?.totalCutMm ?: lenSec, stock = wire2.first, basis = listOfNotNull(wire2.second))
            if (hasTop) {
                val nTop3 = across(lyMm - 2.0 * coverMm - topDiaMm, topSpacingMm)
                val nTop4 = across(lxMm - 2.0 * coverMm - topDiaMm, topSpacingMm)
                val wire3 = Detailing.stockWire(slabCode, "3", lenMain, topDiaMm, fyMpa, fcuMpa, 0.0, false)
                val wire4 = Detailing.stockWire(slabCode, "4", lenSec, topDiaMm, fyMpa, fcuMpa, 0.0, false)
                shapes += BarShape("3", listOf(0.0 to 0.0, lenMain to 0.0), topDiaMm, topSpacingMm, nTop3, cutMm = wire3.first?.totalCutMm ?: lenMain, stock = wire3.first, basis = listOfNotNull(wire3.second))
                shapes += BarShape("4", listOf(0.0 to 0.0, lenSec to 0.0), topDiaMm, topSpacingMm, nTop4, cutMm = wire4.first?.totalCutMm ?: lenSec, stock = wire4.first, basis = listOfNotNull(wire4.second))
            }
        }
        // The panel's captions and mark numbers are set in the paper's body size, not at the panel's own th * 0.55, which
        // printed them at 60 mm and 85.5 mm on this sheet - 1.20 mm and 1.71 mm on paper at 1:50, under the 2.0 mm floor.
        // The height they need is the paper's, and the paper size is known only once the sheet is fitted, so the panel
        // keeps a column of the paper and is drawn by notes(...) after the fit has chosen the scale. It is therefore
        // never part of the extent that fit measures: the drawing chooses the scale, the panel follows it, and there is
        // no feedback left to converge on. The column is measured from the widest line the panel must print
        // (SheetColumns), so the characters a caption holds do not change with the scale.
        val panelColumnMm = SheetColumns.panelColumnMm(PANEL_LONGEST_TOKEN_CHARS)
        val slabNotes = ArrayList<String>()
        // The helper's schedule notes (citation, stock, splices, cranks) go on the sheet with the schedule.
        if (slabPlan != null) slabNotes += slabPlan.notes
        // The SBC ratio is not the ECP ratio; for ECP the minimum is checked by the calc (ECP 203-2025 6-2-1-2-3), not restated here.
        if (code != com.civileg.app.domain.entities.DesignCode.ECP && fyMpa > 0.0) {
            val reqM = Detailing.minRatio(fyMpa) * 1000.0 * thicknessMm
            val provMain = Math.PI * mainDiaMm * mainDiaMm / 4.0 * 1000.0 / mainSpacingMm
            val provSec = Math.PI * secDiaMm * secDiaMm / 4.0 * 1000.0 / secSpacingMm
            val tableBasis = if (code == com.civileg.app.domain.entities.DesignCode.ACI) ", the tables this ACI result is evaluated from" else ""
            slabNotes += "Minimum steel (SBC 304 Table 7.6.1.1 for one-way, Table 8.6.1.1 for two-way$tableBasis): required ${fmt(reqM)} mm2/m; main provided ${fmt(provMain)}: " + (if (provMain >= reqM) "OK" else "BELOW MINIMUM") + "; secondary provided ${fmt(provSec)}: " + if (provSec >= reqM) "OK" else "BELOW MINIMUM"
        }
        if (hasTop) slabNotes += "Top mesh marks 3 and 4 (${fmt(topDiaMm)} mm at ${fmt(topSpacingMm)} mm each way, slab thicker than 160 mm, ECP 203 6-2-1-2-3 item 9) are shown in the section and the schedule, not in the plan"
        // A bare clause number names no code, so a reader cannot check it and cannot even question it. Each code
        // prints its own numbering; a code with no such rule prints nothing rather than another code's clause.
        val termination = when (code) {
            com.civileg.app.domain.entities.DesignCode.SBC ->
                "(SBC 304 7.7.3.8.1-2); no cut-offs are drawn, so the extension rule of SBC 304 7.7.3.3 (greater of d and 12 db) does not arise"
            com.civileg.app.domain.entities.DesignCode.ACI ->
                "(SBC 304 7.7.3.8.1-2, the clause this ACI result is evaluated from); no cut-offs are drawn, so the extension rule of SBC 304 7.7.3.3 (greater of d and 12 db) does not arise"
            else -> null
        }
        if (termination != null) slabNotes += "Bar termination: all bars run full length to the supports, which exceeds the one third / one fourth of the positive bars that must enter the support $termination"
        ex.notes(
            title, panelLeft, H, "${fmt(lxMm)} x ${fmt(lyMm)} x ${fmt(thicknessMm)}", "", reviewNotes + slabNotes,
            panelColumnMm = panelColumnMm,
            drawPanel = { panelEx, denominator, columnLeft, columnTop ->
                // The fifth argument is the frame's HEIGHT, and it used to receive columnTop - the absolute y that
                // is already the argument beside it. The panel's frame was therefore the whole column from the paper
                // top down to the drawing's origin, and cellsH was columnTop / rows, so the rows sat metres apart and
                // their basis lines were placed from a divider spacing that had nothing to do with what they draw.
                // On the slab sheet at 1:100 that is the crossing DxfLayoutLintTest reports: a DIMENSIONS rule at
                // y 12804.6 through "17 of 34 bars cranked, rise 98.0 mm, extra 81.2" at y 12767.1, h 250.
                // 0.0 asks the panel for its own height, which is the height its rows need (see frameH in
                // barShapesPanel); the retaining wall's call passes a real height the same way.
                barShapesPanel(
                    panelEx, columnLeft, columnTop,
                    SheetColumns.columnModelMm(panelColumnMm, denominator), 0.0,
                    shapes, "BAR SHAPES",
                    labelHeightMm = SheetPaper.BODY_TEXT_MM * denominator
                )
            }
        )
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
        // A result that holds no bottom bars arrives with a spacing of 0.0, and the old line floored it at 50 mm and
        // drew a layout nobody designed. Zero bars is a design state the sheet states; it is not a spacing to invent.
        val hasBottomBars = barDiaMm > 0.0 && barSpacingMm > 0.0
        if (hasBottomBars) {
            val barY = coverMm + barDiaMm / 2.0
            var x = coverMm
            while (x <= widthMm - coverMm) {
                ex.rebar(x, barY, barDiaMm)
                x += barSpacingMm
            }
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
            if (hasBottomBars) "BOTTOM " + SheetBarCallout.spacingText(SheetBarCallout.runCount(widthMm, coverMm, barSpacingMm), barDiaMm, barSpacingMm)
            else "BOTTOM: NOT DESIGNED (NO BOTTOM BARS IN THE RESULT)",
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
        /**
         * The transverse row's own diameter and spacing, mm, when the design states one. 0 = it states none, and mark 2
         * then carries the main row - which is what a caller that states a single mesh means by passing one pair.
         *
         * A two-way pad's two directions carry their own moment, so they carry their own bars: the sheet drew mark 2
         * from the main pair for as long as the result held one row, which drew one mesh twice.
         */
        transverseBarDiaMm: Double = 0.0,
        transverseBarSpacingMm: Double = 0.0,
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        code: String = "SBC",
        reviewNotes: List<String> = emptyList(),
        column: ColumnStarterData? = null,
        /** Uniform soil pressure from the calc, kPa; > 0 draws the pressure diagram under the section. 0 = not drawn. */
        soilPressureKpa: Double = 0.0,
        /** Selected design code as the user sees it (ECP, ACI, SBC); printed on the sheet. Blank = no line. */
        codeLabel: String = "",
        /** Compression bond length of the dowels, mm, with the clause that governs it. Null = none formed, and the
         *  dowel panel prints NOT COMPUTED rather than borrowing another equation's number. */
        dowelLdMm: Double? = null,
        dowelLdClause: String? = null,
        /** The form's excavation depth, working space and blinding, metres. 0 = not entered, printed NOT DEFINED. */
        excavationDepthM: Double = 0.0,
        workingSpaceM: Double = 0.0,
        blindingThicknessM: Double = 0.0
    ): DxfDrawable = DxfDrawable { ex ->
        require(widthMm > 0 && lengthMm > 0 && thicknessMm > 0 && barDiaMm > 0 && barSpacingMm > 0)
        val r = (minOf(widthMm, lengthMm) / 14.0).coerceIn(50.0, 110.0)
        val sp = barSpacingMm  // exactly the calc spacing; the fit note below flags a spacing that violates 25.2.1
        // Mark 2's own row: the design states it for a two-way pad, and a caller that states one mesh states it for both.
        val dia2 = if (transverseBarDiaMm > 0.0) transverseBarDiaMm else barDiaMm
        val sp2 = if (transverseBarSpacingMm > 0.0) transverseBarSpacingMm else barSpacingMm
        val hookLeg = (thicknessMm - 2.0 * coverMm).coerceAtLeast(0.0)
        // Mark 1 bars run along the width and are spaced across the length; mark 2 along the length, spaced across the width.
        val nW = kotlin.math.floor((lengthMm - 2.0 * coverMm) / sp).toInt() + 1
        val nL = kotlin.math.floor((widthMm - 2.0 * coverMm) / sp2).toInt() + 1
        val colW = columnWidthMm.coerceAtLeast(0.0)
        val colD = columnDepthMm.coerceAtLeast(0.0)
        val abar = Math.PI * barDiaMm * barDiaMm / 4.0
        val haveMat = fyMpa > 0.0 && fcuMpa > 0.0
        // Column starter data (dowels, ties, height). Drawn only when defined; otherwise NOT DEFINED is printed.
        val cdat = column ?: ColumnStarterData()
        val dowelsOk = cdat.dowelsDefined && colW > 0.0 && colD > 0.0
        val tiesOk = cdat.tiesDefined && colW > 0.0 && colD > 0.0
        // Compression lap, SBC 304-CR-2018 25.5.5.1(a). The clause covers every grade: the low expression up to
        // 420 MPa and the (0.13 fy - 24) db row above it, so no grade is left without a lap value.
        val lapMm: Double? = if (dowelsOk && code != "ECP" && fyMpa > 0.0) Detailing.lsc(cdat.barDiaMm, fyMpa) else null
        val stub = if (lapMm != null) maxOf(600.0, lapMm + 300.0) else 600.0
        val planY = thicknessMm + stub + 1900.0
        // Enlarged starter detail (same numbers, drawn at kd times the section scale) sits in a band above the plan.
        val detailOn = colW > 0.0 && (dowelsOk || tiesOk)
        val kd = 2.5
        val detBase = planY + lengthMm + 700.0
        val H0 = planY + lengthMm + 500.0 + (if (detailOn) (thicknessMm + stub) * kd + 900.0 else 0.0)
        // The three detail panels take a band across the top of the sheet. Everything below keeps its own
        // coordinates, so nothing already on the sheet moves: the band is added above, and the notes block stays
        // anchored where it was, below the band.
        val bandH = 2600.0
        val H = H0 + bandH
        val panelLeft = widthMm + 1600.0
        val panelW = maxOf(2400.0, widthMm * 1.1)
        ex.sheetFrame(panelLeft + panelW, H)
        // Plan of the bottom mat
        ex.addViewTitle(0.0, planY + lengthMm + 150.0, "PLAN - BOTTOM MAT", r * 0.9, "TEXT")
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
        ex.addViewTitle(0.0, thicknessMm + stub + 150.0, "SECTION A-A", r * 0.9, "TEXT")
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
        // The cross layer is mark 2, so it takes mark 2's own diameter and pitch, not the main row's.
        val yb2 = coverMm + barDiaMm * 1.5
        var xx = coverMm + sp2
        var n2 = 0
        while (xx < widthMm - coverMm - sp2 * 0.5 && n2 < 80) { ex.rebar(xx, yb2, dia2); xx += sp2; n2++ }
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
                    // The leg is the app's detailing convention (HookGeometry.LEG_NOTE), not a clause: ECP 203-2025 gives none.
                    val legWant = com.civileg.app.domain.calculations.detailing.HookGeometry.legMm(cdat.barDiaMm)
                    val legAvail = xL - coverMm
                    hookLegMm = minOf(legWant, legAvail)
                    hookFits = legAvail >= legWant
                    // The dowel diameter is the column's own bar diameter, read here where it is in scope.
                    ex.barWithBends(listOf(xL to topY, xL to footY, (xL - hookLegMm) to footY), cdat.barDiaMm, 1.0, "0_DOWEL")
                    ex.barWithBends(listOf(xR to topY, xR to footY, (xR + hookLegMm) to footY), cdat.barDiaMm, 1.0, "0_DOWEL")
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
            ex.addText(0.0, ly - 100.0, if (tiesOk) "TIES: " + SheetBarCallout.spacingText(0, cdat.tieDiaMm, cdat.tieSpacingMm) + " THROUGH THE FOOTING DEPTH" else "TIES: NOT DEFINED (NO COLUMN TIE DATA)", r * 0.7, "TEXT")
            ex.addText(0.0, ly - 200.0, if (cdat.heightDefined) "COLUMN HEIGHT Hc = ${fmt(cdat.columnHeightMm)} (STUB SHOWN BROKEN)" else "COLUMN HEIGHT: NOT DEFINED", r * 0.7, "TEXT")
            if (dowelsOk && lapMm == null) ex.addText(0.0, ly - 300.0, "DOWEL LAP: NOT DEFINED (" + (if (code == "ECP") "NO ECP LAP VALUE CITED" else "SBC 25.5.5.1(a) COVERS fy <= 420 MPa") + ")", r * 0.7, "TEXT")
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
            ex.addViewTitle(0.0, detBase + 100.0, "DETAIL: COLUMN STARTERS (SCALE x${fmt(kd)} OF SECTION A-A)", tx * 0.75, "TEXT")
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
            var mx = coverMm + sp2
            while (mx < x0 + colW + 2.0 * lw && mx < widthMm) { if (mx > x0) ex.rebar(X(mx), Y(yb2), dia2 * kd); mx += sp2 }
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
                    val leg = minOf(com.civileg.app.domain.calculations.detailing.HookGeometry.legMm(cdat.barDiaMm), xLd - coverMm)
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
        ex.addText(widthMm + 550.0, planY + lengthMm * 0.5, "1:", r * 0.7, "TEXT")
            ex.addText(widthMm + 550.0 + r * 1.4, planY + lengthMm * 0.5, SheetBarCallout.of(nW, barDiaMm, sp), r * 0.7, "TEXT")
        ex.addText(widthMm + 550.0, planY + lengthMm * 0.5 - r * 1.2, "2:", r * 0.7, "TEXT")
            ex.addText(widthMm + 550.0 + r * 1.4, planY + lengthMm * 0.5 - r * 1.2, SheetBarCallout.of(nL, dia2, sp2), r * 0.7, "TEXT")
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
        val cutL = Detailing.cutLength(pathL, dia2)
        // Every code goes through the same entry: ECP and SBC split to the 12 m stock with their own lap rules and
        // their own bar-size limits, ACI states the bar instead of inventing a splice.
        val wire1 = Detailing.stockWire(code, "1", cutW, barDiaMm, fyMpa, fcuMpa, 0.0, false)
        val wire2 = Detailing.stockWire(code, "2", cutL, dia2, fyMpa, fcuMpa, 0.0, false)
        val shapes = ArrayList<BarShape>()
        shapes += BarShape("1", pathW, barDiaMm, sp, nW, cutMm = wire1.first?.totalCutMm ?: cutW, stock = wire1.first, basis = listOfNotNull(wire1.second))
        shapes += BarShape("2", pathL, dia2, sp2, nL, cutMm = wire2.first?.totalCutMm ?: cutL, stock = wire2.first, basis = listOfNotNull(wire2.second))
        barShapesPanel(ex, panelLeft, H0 - 100.0, panelW, H0 - 100.0, shapes, "BAR SHAPES")
        val anchorNotes = ArrayList<String>()
        val perM = abar * 1000.0 / sp
        val clear = sp - barDiaMm
        if (dia2 != barDiaMm || sp2 != sp) {
            // Two meshes on one sheet: the second row's own area is stated, so the main row's figure is never read as
            // both directions' steel.
            anchorNotes += "Mark 2 (transverse) carries ${fmt(dia2)} mm at ${fmt(sp2)} mm: ${fmt(Math.PI * dia2 * dia2 / 4.0 * 1000.0 / sp2)} mm2/m, its own row from the design"
        }
        val avail1 = (widthMm - colW) / 2.0 - coverMm
        val avail2 = (lengthMm - colD) / 2.0 - coverMm
        if (code == "ECP") {
            // ECP 203-2025 Eq 4-9: mu_min = 0.225*sqrt(fcu)/fy, >= 1.1/fy, >= 0.15% (fcu <= 30). The strengths are the
            // design's own: with none on the sheet the check does not run, because a required area computed on a
            // strength nobody entered is a number the reader cannot tell from a designed one.
            when (val minSteel = com.civileg.app.domain.calculations.base.FootingMeshMinSteel.ecp(
                fcuMpa = fcuMpa, fyMpa = fyMpa, effectiveDepthMm = thicknessMm - coverMm - barDiaMm / 2.0
            )) {
                is com.civileg.app.domain.calculations.base.FootingMeshMinSteel.Result.Evaluated ->
                    anchorNotes += "Bottom mesh minimum steel (ECP Eq 4-9): provided ${fmt(perM)} mm2/m against ${fmt(minSteel.requiredMm2PerM)} mm2/m: " + if (perM >= minSteel.requiredMm2PerM) "OK" else "BELOW MINIMUM"
                is com.civileg.app.domain.calculations.base.FootingMeshMinSteel.Result.NotEvaluated ->
                    anchorNotes += "Bottom mesh minimum steel (ECP Eq 4-9): NOT EVALUATED - this sheet has no ${minSteel.missing}, so no required area is printed"
            }
            anchorNotes += "Mesh bar fit in one layer: clear spacing ${fmt(clear)} mm against the minimum 25 mm (ECP practice, the design reference): " + if (clear >= 25.0) "OK" else "DOES NOT FIT"
            if (haveMat && colW > 0.0) {
                anchorNotes += FootingDevelopmentNote.notes(
                    code, fyMpa, fcuMpa,
                    listOf(
                        FootingDevelopmentNote.Bar("1", barDiaMm, avail1),
                        FootingDevelopmentNote.Bar("2", barDiaMm, avail2)
                    )
                )
            }
        } else {
            when (val minSteel = com.civileg.app.domain.calculations.base.FootingMeshMinSteel.sbc(
                fyMpa = fyMpa, thicknessMm = thicknessMm
            )) {
                is com.civileg.app.domain.calculations.base.FootingMeshMinSteel.Result.Evaluated ->
                    anchorNotes += "Bottom mesh minimum steel (SBC Table 8.6.1.1, applied to two-way isolated footings by 13.3.3.1): provided ${fmt(perM)} mm2/m against ${fmt(minSteel.requiredMm2PerM)} mm2/m: " + if (perM >= minSteel.requiredMm2PerM) "OK" else "BELOW MINIMUM"
                is com.civileg.app.domain.calculations.base.FootingMeshMinSteel.Result.NotEvaluated ->
                    anchorNotes += "Bottom mesh minimum steel (SBC Table 8.6.1.1, applied to two-way isolated footings by 13.3.3.1): NOT EVALUATED - this sheet has no ${minSteel.missing}, so no required area is printed"
            }
            val minClear = com.civileg.app.domain.calculations.beam.BeamBarLayout.clearSpacing(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, barDiaMm.toInt())
            anchorNotes += "Mesh bar fit in one layer: clear spacing ${fmt(clear)} mm against the minimum max(25, db, 4/3 agg) = ${fmt(minClear)} mm (SBC 304 25.2.1 mm aggregate assumed): " + if (clear >= minClear) "OK" else "DOES NOT FIT"
            if (haveMat && colW > 0.0) {
                anchorNotes += FootingDevelopmentNote.notes(
                    code, fyMpa, fcuMpa,
                    listOf(
                        FootingDevelopmentNote.Bar("1", barDiaMm, avail1),
                        FootingDevelopmentNote.Bar("2", barDiaMm, avail2)
                    )
                )
            }
        }
        if (dowelsOk) {
            val dbC = cdat.barDiaMm
            anchorNotes += "Column dowels ${cdat.barCount} Ø${fmt(dbC)} from the column data, run down to the top of the mesh with a 90 deg hook at the foot, leg " + fmt(hookLegMm) + " mm (12 db, standard hook extension)" + (if (hookFits) "" else ": 12 db = ${fmt(12.0 * dbC)} mm does not fit between the dowel and the footing edge, leg drawn shortened") + ". PRELIMINARY"
            if (lapMm != null) anchorNotes += "Dowel lap above the footing: ls = ${fmt(lapMm)} mm (SBC 304 25.5.5.1(a), compression lap, fy up to 420 MPa)"
            if (haveMat) {
                if (code == "ECP") {
                    val reqEmb = com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                        .ecpTension(fcuMpa, fyMpa, dbC).length
                    val src = "ECP Eq. 4-66, tension value used, conservative for a compression dowel"
                    anchorNotes += "Dowel embedment in the footing e = ${fmt(embedMm)} mm against required ${fmt(reqEmb)} mm = $src: " + if (embedMm >= reqEmb) "OK" else "NOT SATISFIED"
                } else {
                    // SBC ldc needs f'c; the input is cube strength fcu and no conversion is cited, so it is not computed.
                    anchorNotes += "Dowel embedment in the footing e = ${fmt(embedMm)} mm: required ldc NOT COMPUTED (concrete input is cube strength fcu = ${fmt(fcuMpa)} MPa, SBC 25.4.9.1-2 needs f'c)"
                }
            }
        } else {
            anchorNotes += "Column dowels: NOT DEFINED (no column bar data entered). Not drawn."
        }
        anchorNotes += if (tiesOk) "Column ties Ø${fmt(cdat.tieDiaMm)} at ${fmt(cdat.tieSpacingMm)} mm centres continue through the footing depth down to the dowel foot (spacing from the column data)" else "Column ties in the footing: NOT DEFINED (no tie data entered). Not drawn."
        anchorNotes += if (cdat.heightDefined) "Column height Hc = ${fmt(cdat.columnHeightMm)} mm (stub on the sheet is drawn broken, not to scale)" else "Column height: NOT DEFINED"
        // ══════════════════════════════════════════════════════════
        //  DETAIL BAND: COLUMN SECTION, DOWEL, EXCAVATION
        //  Three panels across the top of the sheet, each with its own bounded text column: a line too long
        //  wraps inside its panel instead of running into the neighbour, and the band takes the extra height
        //  rather than crowding the type. Every number is the calc's or a value typed on the form; anything the
        //  app does not have prints NOT DEFINED with its reason.
        // ══════════════════════════════════════════════════════════
        run {
            val sheetW = panelLeft + panelW
            val gap = 420.0
            val boxW = (sheetW - 4.0 * gap) / 3.0
            val pad = 150.0
            val colW = boxW - 2.0 * pad
            val y0 = H0 + 320.0
            val yTop = H - 260.0
            val ts = r * 0.62

            // A panel's text column: nothing may cross colW, so a long line wraps here rather than reaching
            // the next panel. wrapToWidth is the same wrapper the notes block uses.
            fun wrapFor(text: String, size: Double): List<String> {
                val maxChars = ((colW - 60.0) / (size * 0.58)).toInt().coerceAtLeast(10)
                return wrapToWidth(text, maxChars)
            }

            // Draws one wrapped block inside a panel's column and returns the y the next block starts at.
            fun block(x: Double, yFrom: Double, text: String, size: Double = ts): Double {
                var y = yFrom
                for (line in wrapFor(text, size)) {
                    ex.addText(x, y, line, size, "TEXT")
                    y -= size * 2.0
                }
                return y
            }

            // Panel edges: a column line each, so three panels read as three columns and not as one run of text.
            for (i in 1..2) {
                val sx = gap + i * (boxW + gap) - gap / 2.0
                ex.addLine2D(sx, y0, sx, yTop, "SHEET")
            }

            // ── 1. Column section: the cage as entered, cover stated as not defined ──
            run {
                val bx = gap + pad
                ex.addViewTitle(gap, yTop - 60.0, "COLUMN SECTION (TYP.)", r * 0.8, "TEXT")
                val side = minOf(colW * 0.38, (yTop - y0) * 0.24)
                val cx = bx + (colW - side) / 2.0
                val cy = yTop - 260.0 - side
                if (colW > 0.0 && colD > 0.0) {
                    ex.rect(cx, cy, side, side, "COLUMNS")
                    val tieIn = side * 0.10
                    if (tiesOk) ex.rect(cx + tieIn, cy + tieIn, side - 2.0 * tieIn, side - 2.0 * tieIn, "STIRRUPS")
                    if (dowelsOk) {
                        val insetS = tieIn + (if (tiesOk) cdat.tieDiaMm else 0.0) + cdat.barDiaMm / 2.0
                        val posS = columnBarPositions(cdat.barCount, cx + insetS, cy + insetS, cx + side - insetS, cy + side - insetS)
                        if (posS != null && side - 2.0 * insetS > 0.0) {
                            for ((px2, py2) in posS) ex.rebar(px2, py2, cdat.barDiaMm, "0_DOWEL")
                        } else {
                            ex.addText(bx, cy - 160.0, "COLUMN BAR ARRANGEMENT: NOT DEFINED", ts * 0.9, "TEXT")
                        }
                    }
                }
                var ty = cy - 300.0
                ty = block(bx, ty, if (dowelsOk) "MAIN BARS: ${cdat.barCount} Ø${fmt(cdat.barDiaMm)}" else "MAIN BARS: NOT DEFINED (NO COLUMN BAR DATA)")
                ty = block(bx, ty - 80.0, if (tiesOk) "TIES: " + SheetBarCallout.spacingText(0, cdat.tieDiaMm, cdat.tieSpacingMm) else "TIES: NOT DEFINED (NO COLUMN TIE DATA)")
                block(bx, ty - 80.0, "CLEAR COVER: NOT DEFINED (THE FOOTING CALC DOES NOT DESIGN THE COLUMN)")
            }

            // ── 2. Dowel: the bar and its compression bond length, or why there is none ──
            run {
                val bx = gap * 2.0 + boxW + pad
                ex.addViewTitle(gap * 2.0 + boxW, yTop - 60.0, "STARTER BAR (DOWEL) DETAIL", r * 0.8, "TEXT")
                val xBar = bx + colW * 0.22
                val yFoot = yTop - 260.0 - (yTop - y0) * 0.26
                val yUp = yTop - 260.0
                ex.addLine2D(bx, yFoot, bx + colW * 0.55, yFoot, "FOOTINGS")
                ex.addText(bx, yFoot - 170.0, "FOOTING TOP", ts * 0.9, "TEXT")
                if (dowelsOk) ex.addLine2D(xBar, yFoot, xBar, yUp, "0_DOWEL")
                var ty = yFoot - 330.0
                if (dowelLdMm != null && dowelsOk) {
                    ex.addDimensionV(yFoot, yUp, xBar - 170.0, "", offset = 90.0)
                    ty = block(bx, ty, "Ld = ${fmt(dowelLdMm)} mm")
                    block(bx, ty - 60.0, dowelLdClause ?: "")
                } else {
                    ty = block(bx, ty, "Ld = NOT COMPUTED")
                    block(bx, ty - 60.0, if (!dowelsOk) "NO DOWEL ENTERED, SO NO BOND LENGTH IS FORMED"
                        else "NO COMPRESSION BOND EQUATION FOR THIS CODE IN THE CALC")
                }
                // At the foot of the column: the wrapped fallback above it can run to two lines, and at 620 the
                // second line landed on this one (04-overlaps.txt, the pair the checker listed as "other").
                block(bx, y0 + 160.0, if (dowelsOk) "DOWEL: ${cdat.barCount} Ø${fmt(cdat.barDiaMm)}, SAME SIZE AS THE COLUMN BARS" else "DOWEL: NOT DEFINED")
            }

            // ── 3. Excavation, formwork and blinding: the form's own three values ──
            run {
                val bx = gap * 3.0 + 2.0 * boxW + pad
                ex.addViewTitle(gap * 3.0 + 2.0 * boxW, yTop - 60.0, "EXCAVATION, FORMWORK AND BLINDING", r * 0.8, "TEXT")
                val wsMm = workingSpaceM * 1000.0
                val exMm = excavationDepthM * 1000.0
                val blMm = blindingThicknessM * 1000.0
                val drawn = wsMm > 0.0 || exMm > 0.0 || blMm > 0.0
                var pitBottomY = yTop - 320.0
                if (drawn) {
                    val pitW = widthMm + 2.0 * wsMm
                    val pitH = exMm + blMm + thicknessMm
                    // The pit takes the panel's full column width across the top, and the three values sit as a
                    // short list under it: squeezed into half the column it read as a sketch with labels loose
                    // around it, which is the panel the owner called the weak one.
                    val kx = (colW - 260.0) / pitW.coerceAtLeast(1.0)
                    val ky = ((yTop - y0) * 0.26) / pitH.coerceAtLeast(1.0)
                    val k = minOf(kx, ky)
                    val px = bx + (colW - pitW * k) / 2.0
                    val groundY = yTop - 320.0
                    val bottomY = groundY - pitH * k
                    pitBottomY = bottomY
                    val fw = widthMm * k
                    val fx = px + wsMm * k
                    ex.addLine2D(px - 200.0, groundY, px, groundY, "SOIL")
                    ex.addLine2D(px + pitW * k, groundY, px + pitW * k + 200.0, groundY, "SOIL")
                    if (blMm > 0.0) ex.rect(fx, bottomY, fw, blMm * k, "PC")
                    ex.rect(fx, bottomY + blMm * k, fw, thicknessMm * k, "FOOTINGS")
                    ex.addLine2D(fx, groundY, fx, bottomY + blMm * k + thicknessMm * k, "COLUMNS")
                    ex.addLine2D(fx + fw, groundY, fx + fw, bottomY + blMm * k + thicknessMm * k, "COLUMNS")
                    // Below the pit, not above the ground line: above it the dimension's number landed on the
                    // panel title (04-overlaps.txt, 59 percent).
                    if (wsMm > 0.0) ex.addDimensionH(px, fx, bottomY - 220.0, fmt(wsMm), offset = 80.0)
                    if (exMm > 0.0) ex.addDimensionV(groundY, bottomY + blMm * k + thicknessMm * k, fx + fw + 150.0, fmt(exMm), offset = 80.0)
                    if (blMm > 0.0) ex.addText(fx + fw + 120.0, bottomY + blMm * k * 0.5, "PC ${fmt(blMm)}", ts * 0.85, "TEXT")
                }
                // The list starts under the pit, so a taller drawing pushes it down instead of growing into it.
                var ty = pitBottomY - 300.0
                ty = block(bx, ty, if (exMm > 0.0) "EXCAVATION DEPTH: ${fmt(exMm)} mm" else "EXCAVATION DEPTH: NOT DEFINED")
                ty = block(bx, ty - 80.0, if (wsMm > 0.0) "WORKING SPACE: ${fmt(wsMm)} mm EACH SIDE" else "WORKING SPACE: NOT DEFINED")
                ty = block(bx, ty - 80.0, if (blMm > 0.0) "BLINDING: ${fmt(blMm)} mm" else "BLINDING: NOT DEFINED")
                block(bx, ty - 80.0, "AS TYPED ON THE FORM; THE SHEET DOES NOT DERIVE ONE FROM ANOTHER", ts * 0.9)
            }
        }

        ex.notes(title, panelLeft + panelW, H0, "${fmt(widthMm)} x ${fmt(lengthMm)} x ${fmt(thicknessMm)}", "", (if (codeLabel.isNotBlank()) listOf("DESIGN CODE: $codeLabel (clause numbers on this sheet are those cited in each note)", StepsBasisNotice.sheetLine(codeLabel)) else emptyList()) + reviewNotes + anchorNotes)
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
        /** s0 of the boundary-element ties; 0 or negative draws none, which is what a refused s0 means. */
        tieSpacingMm: Double = 0.0,
        /**
         * The tie bar's diameter, mm; 0 = the result holds none, and then no tie is scheduled.
         *
         * A tie the elevation draws and the schedule omits is the one thing a reader checks the drawing against, so the
         * row exists whenever the pitch and the diameter are both stated. The tie is drawn as a line across the wall at
         * its pitch, so its cut is that drawn length, cover to cover, and the basis line says no hook or lap the design
         * did not state has been added.
         */
        tieDiaMm: Double = 0.0,
        thicknessMm: Double = 0.0,
        summaryLines: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        // The sheet carries the bar schedule beside the elevation, the way every other member's sheet does. Before this
        // the wall's drawing had no schedule at all: tools/guards/dxf_bar_schedule.py read the exported file, found no
        // MK/DIA/CUT/NO/KG header, and answered "nothing checked" (exit 2), which is a run that checked nothing and
        // not a pass. The panel is measured from the rows, so the wall's own bars decide its width.
        val th = (widthMm / 28.0).coerceIn(22.0, 150.0)
        val panelW = maxOf(1800.0, widthMm * 0.55)
        val panelLeft = widthMm + th * 4.0
        val sheetW = panelLeft + panelW
        ex.sheetFrame(sheetW, heightMm)
        ex.rect(0.0, 0.0, widthMm, heightMm, "WALLS")
        // No floors: a run whose spacing is 0.0 holds no bars, and a 50 mm pitch would be a layout nothing designed.
        if (verticalSpacingMm > 0.0) {
            var x = coverMm
            while (x <= widthMm - coverMm) {
                ex.vLine(x, coverMm, heightMm - coverMm, "REBAR")
                x += verticalSpacingMm
            }
        }
        if (horizontalSpacingMm > 0.0) {
            var y = coverMm
            while (y <= heightMm - coverMm) {
                ex.hLine(coverMm, y, widthMm - coverMm, "STIRRUPS")
                y += horizontalSpacingMm
            }
        }
        // The two runs the elevation draws, scheduled by the count the sheet's own callouts print: SheetBarCallout
        // .runCount is the loop above read back, so the schedule and the drawing cannot state different numbers. The
        // cut lengths are the drawn lengths - a straight bar from cover to cover - and the basis line says so, because
        // a hook or a lap the design did not state is not one this sheet may add.
        // The ties the loop below draws, counted by stepping the same way it does: one at every pitch from the first
        // one above the cover, while it is inside the end zone (0.3 H, the extent the screen draws them over).
        var tieCount = 0
        if (tieSpacingMm > 0.0) {
            val zoneMm = 0.3 * heightMm
            var ty = coverMm + tieSpacingMm
            while (ty <= zoneMm) {
                tieCount++
                ty += tieSpacingMm
            }
        }
        val vertCount = SheetBarCallout.runCount(widthMm, coverMm, verticalSpacingMm)
        val horzCount = SheetBarCallout.runCount(heightMm, coverMm, horizontalSpacingMm)
        val vertCut = heightMm - 2.0 * coverMm
        val horzCut = widthMm - 2.0 * coverMm
        val shapes = mutableListOf<BarShape>()
        if (verticalBarDiaMm > 0.0 && vertCount > 0 && vertCut > 0.0) shapes += BarShape(
            "1", listOf(0.0 to 0.0, 0.0 to vertCut), verticalBarDiaMm, verticalSpacingMm, vertCount, cutMm = vertCut,
            basis = listOf("cover to cover, no hook or lap stated by the design")
        )
        if (horizontalBarDiaMm > 0.0 && horzCount > 0 && horzCut > 0.0) shapes += BarShape(
            "2", listOf(0.0 to 0.0, horzCut to 0.0), horizontalBarDiaMm, horizontalSpacingMm, horzCount, cutMm = horzCut,
            basis = listOf("cover to cover, no hook or lap stated by the design")
        )
        if (tieDiaMm > 0.0 && tieCount > 0 && horzCut > 0.0) shapes += BarShape(
            "3", listOf(0.0 to 0.0, horzCut to 0.0), tieDiaMm, tieSpacingMm, tieCount, cutMm = horzCut,
            basis = listOf(
                "boundary-element tie, drawn as a line across the wall at its pitch",
                "cut is the drawn length; no hook or lap the design did not state is added"
            )
        )
        // Boundary-element ties at the s0 the design reported, over the same zone the screen draws them: the end zone
        // runs min(story*1.5, H*0.3) from the base, and this sheet is one storey, so it is 0.3 H. Nothing is drawn when
        // no spacing was computed - a refused s0 is not a pitch, and a sheet that filled it with one would invent the
        // extent the page refused to state.
        if (tieSpacingMm > 0.0) {
            val zoneMm = 0.3 * heightMm
            var ty = coverMm + tieSpacingMm
            while (ty <= zoneMm) {
                ex.hLine(coverMm, ty, widthMm - coverMm, "STIRRUPS")
                ty += tieSpacingMm
            }
        }
        dimensionOutline(ex, widthMm, heightMm)
        // Each scheduled mark is labelled on the drawing, not only in the table: the mark's circle sits in the wall
        // beside the bar it names, with a short leader to it. A mark in a schedule that appears nowhere on the sheet
        // is a row a reader cannot place.
        val markR = th * 0.9
        if (shapes.any { it.mark == "1" }) {
            val bx = coverMm + verticalSpacingMm * 3.0
            callout(ex, "1", bx - markR * 2.2, heightMm * 0.62, bx, heightMm * 0.62, markR)
        }
        if (shapes.any { it.mark == "2" }) {
            val by = coverMm + horizontalSpacingMm * 3.0
            callout(ex, "2", widthMm * 0.30, by + markR * 2.2, widthMm * 0.30, by, markR)
        }
        if (shapes.any { it.mark == "3" }) {
            val tieY = coverMm + tieSpacingMm * 2.0
            callout(ex, "3", widthMm * 0.70, tieY + markR * 2.2, widthMm * 0.70, tieY, markR)
        }
        if (shapes.isNotEmpty()) barShapesPanel(ex, panelLeft, heightMm, panelW, heightMm, shapes, "BAR SCHEDULE")
        ex.notes(
            title,
            sheetW,
            heightMm,
            "VERT " + SheetBarCallout.spacingText(SheetBarCallout.runCount(widthMm, coverMm, verticalSpacingMm), verticalBarDiaMm, verticalSpacingMm),
            "HORZ " + SheetBarCallout.spacingText(SheetBarCallout.runCount(heightMm, coverMm, horizontalSpacingMm), horizontalBarDiaMm, horizontalSpacingMm),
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
        /**
         * The second column's size, mm, as the design states it. 0 = the record holds none, and the sheet draws no second
         * column and says so in its notes: it used to draw column 1 a second time, which is a dimension nobody designed.
         */
        col2WidthMm: Double = 0.0,
        col2DepthMm: Double = 0.0,
        /** Uniform soil pressure (kPa) under the elevation, as on screen; 0 = not drawn. */
        soilPressureKpa: Double = 0.0,
        /**
         * The sentence for each bar row the design does not hold, printed in the sheet's notes block.
         *
         * A sheet that prints marks 1 and 2 and no mark 3 reads as an omission, not as a design that carries no hogging
         * steel. The strap footing's sheet already carries its top-row refusal this way (StrapFootingViewModel.kt:136-137).
         */
        refusalNotes: List<String> = emptyList(),
        /** Steel yield the design was run at, MPa; with [fcuMpa] the sheet states the anchorage. 0 = not recorded: no note. */
        fyMpa: Double,
        /** Cube strength the design was run at, MPa. */
        fcuMpa: Double,
        /** The design code as the sheet names it: "ECP", "SBC" or "ACI". */
        code: String,
    ): DxfDrawable = DxfDrawable { ex ->
        // Top bars: cover to cover + one 90 deg hook (CombinedTopBar: the design reference, ECP 203-2025 Table 4-7).
        val topStraight = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lengthMm, coverMm)
        val topHook = com.civileg.app.domain.calculations.utils.CombinedTopBar.hookMm(topDiaMm, thicknessMm, coverMm)
        val topLenText = fmt(topStraight) + (if (topHook > 0.0) " + " + fmt(topHook) + " HOOK" else ", HOOK NOT INCLUDED")
        val hasPlan = widthMm > 0.0 && longBottomCount > 0 && columnDepthMm > 0.0
        val col2Recorded = col2WidthMm > 0.0 && col2DepthMm > 0.0
        // The size of the column at each position, by index: position 0 is column 1, position 1 is column 2. A second
        // column the record does not state gets no outline at all, so nothing on the sheet borrows the first one's size.
        fun columnSizeAt(index: Int): Pair<Double, Double>? =
            if (index == 0) columnWidthMm to columnDepthMm
            else if (col2Recorded) col2WidthMm to col2DepthMm else null
        val planY0 = thicknessMm + columnStubHeightMm + maxOf(lengthMm * 0.12, 600.0)
        val sheetH = if (hasPlan) planY0 + widthMm else thicknessMm + columnStubHeightMm
        ex.sheetFrame(lengthMm, sheetH)
        ex.rect(0.0, 0.0, lengthMm, thicknessMm, "FOOTINGS")
        columnPositionsMm.forEachIndexed { i, c ->
            val size = columnSizeAt(i) ?: return@forEachIndexed
            ex.rect(c - size.first / 2.0, thicknessMm, size.first, columnStubHeightMm, "COLUMNS")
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
        } else if (!hasCounts && barSpacingMm > 0.0) {
            // The floor is gone: with no count and a spacing of 0.0 there is no run to draw, and a 50 mm pitch would
            // be a layout nothing designed.
            var x = coverMm
            while (x <= lengthMm - coverMm) { ex.rebar(x, barY, barDiaMm); x += barSpacingMm }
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
            ex.addViewTitle(sectionX, thicknessMm + th * 1.5, "SECTION A-A", th * 1.1, "TEXT")
        }
        if (hasPlan) {
            // Plan: footing outline, both columns, bottom mat longitudinal bars (mark 1), transverse bars (mark 2) and the top mat (mark 3, dashed by label).
            ex.rect(0.0, planY0, lengthMm, widthMm, "FOOTINGS")
            columnPositionsMm.forEachIndexed { i, c ->
                val size = columnSizeAt(i) ?: return@forEachIndexed
                ex.rect(c - size.first / 2.0, planY0 + (widthMm - size.second) / 2.0, size.first, size.second, "COLUMNS")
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
                ex.addText(0.0, planY0 - th * 2.0, "TOP MAT (MARK 3): $topCount x ${fmt(topDiaMm)} mm, SHOWN ON LAYER STIRRUPS", th, "TEXT")
            }
            ex.addViewTitle(0.0, planY0 + widthMm + th * 1.5, "PLAN", th * 1.1, "TEXT")
        }
        dimensionOutline(ex, lengthMm, sheetH)
        // Mark notes go through notes() so they wrap to the sheet and the border drops clear of them;
        // drawn loose at the section they ran into the title block.
        val markNotes = ArrayList<String>(5)
        if (hasCounts) {
            markNotes += "1 BOTTOM LONG. $longBottomCount x ${fmt(barDiaMm)} mm"
            if (transCount > 0) markNotes += "2 TRANS. BOTTOM $transCount x ${fmt(transDiaMm)} mm"
            if (topCount > 0) {
                markNotes += "3 TOP LONG. $topCount x ${fmt(topDiaMm)} mm, L = $topLenText MM"
                markNotes += "(COVER TO COVER, ONE HOOK: DESIGN REFERENCE, ECP 203 T4-7)"
                markNotes += "CUT LENGTH INCLUDES THE BEND DEDUCTION; THE BEND ARC IS DRAWN AT THE BEND DIAMETER"
            }
        }
        // A row the design does not hold is stated in the notes, beside the marks the sheet does print.
        markNotes += refusalNotes
        if (!col2Recorded) {
            markNotes += "COLUMN 2: SIZE NOT RECORDED IN THIS DESIGN - NO SECOND COLUMN IS DRAWN. THE FOOTING WAS DESIGNED ON ONE COLUMN'S DIMENSIONS; REDESIGN AND RE-EXPORT."
        }
        // Anchorage: the length each mat has from a column face to the bar end. Mark 1 runs across the width, so its length
        // is the overhang past the column in that direction; mark 2 runs along the length, so the nearer of the two ends
        // governs and the note names the nearer end rather than pretending one end speaks for both.
        val anchorageBars = ArrayList<FootingDevelopmentNote.Bar>()
        if (widthMm > 0.0 && columnDepthMm > 0.0) {
            // Mark 1 runs across the width, so the deeper column is the one it has least room past: the larger of the two
            // column depths governs, and with no second column stated the first one is all the sheet knows.
            val deeperColumnMm = maxOf(columnDepthMm, col2DepthMm)
            anchorageBars += FootingDevelopmentNote.Bar("1", barDiaMm, (widthMm - deeperColumnMm) / 2.0 - coverMm)
        }
        if (columnPositionsMm.isNotEmpty()) {
            val leftEnd = columnPositionsMm.min() - columnWidthMm / 2.0
            val rightHalfWidth = if (col2Recorded) col2WidthMm / 2.0 else columnWidthMm / 2.0
            val rightEnd = lengthMm - columnPositionsMm.max() - rightHalfWidth
            anchorageBars += FootingDevelopmentNote.Bar("2 (nearer end)", transDiaMm, minOf(leftEnd, rightEnd) - coverMm)
        }
        markNotes += FootingDevelopmentNote.notes(code, fyMpa, fcuMpa, anchorageBars)
        ex.notes(
            title,
            if (hasCounts) sectionX + widthMm else lengthMm,
            sheetH,
            // Kept short on purpose: the cut-length tail lives in the notes block, and a long
            // subtitle can reach the DATE cell of the title block.
            if (hasCounts) "BOTTOM $longBottomCount x ${fmt(barDiaMm)} mm" + (if (topCount > 0) ", TOP $topCount x ${fmt(topDiaMm)} mm" else "") else "MAIN " + SheetBarCallout.spacingText(SheetBarCallout.runCount(lengthMm, coverMm, barSpacingMm), barDiaMm, barSpacingMm),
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
        notes: List<String>,
        /** The cut of one straight bar of a band, from the same RaftTakeoff call the bar schedule prices: the sheet draws the
         *  joint marks and prints the STOCK line from it, so the drawing cannot show a splice count the schedule does not
         *  price. Null = no stock length, or no lap rule for the selected code: no joint is drawn and no stock line printed,
         *  because there is no cut to state. */
        cutOf: ((requiredMm: Double, diaMm: Double) -> RaftTakeoff.Cut?)? = null
    ): DxfDrawable = DxfDrawable { ex ->
        // One fit, not two. notes() is the function that fits this sheet to its paper, and it already chooses the
        // denominator from the drawing as it stands at the text height that denominator prints - so the drawing has
        // to be laid out at that height, and the height depends on the denominator. It is solved by iteration
        // instead of guessed: draw a measuring pass, ask notes() what scale that sheet fitted at, and repeat until
        // the answer stops moving. Then draw the sheet that ships, once, at the height it settled on.
        //
        // The measuring passes go into scratch exporters that are thrown away, so nothing they register reaches the
        // sheet - no deferred frame, no placed-text box, no queued dimension.
        var denominator = SheetPaper.STANDARD_SCALES.first()
        var settled: Int? = null
        var tried = 0
        while (tried < SheetPaper.STANDARD_SCALES.size + 2) {
            val scratch = DxfExporter()
            val fitted = raftSheetInto(scratch, title, widthMm, lengthMm, thicknessMm, coverMm, columns, bands, notes,
                cutOf, textHeightMm = SheetPaper.BODY_TEXT_MM * denominator)
            if (fitted == null) {
                // notes() found no standard scale for this sheet. Try the next larger denominator: the text gets
                // smaller with it, so the sheet it has to hold shrinks. There is no second fit and no silent NTS.
                val next = SheetPaper.STANDARD_SCALES.firstOrNull { it > denominator } ?: break
                denominator = next
            } else if (fitted == denominator) {
                settled = fitted
                break
            } else {
                denominator = fitted
            }
            tried++
        }
        val scale = requireNotNull(settled) {
            "the raft sheet does not fit A3 at any standard scale: the drawing needs more paper than the largest " +
                "scale prints, so the sheet is refused rather than printed without a scale"
        }
        raftSheetInto(ex, title, widthMm, lengthMm, thicknessMm, coverMm, columns, bands, notes, cutOf,
            textHeightMm = SheetPaper.BODY_TEXT_MM * scale)
    }

    /**
     * One pass of [raftSheet] at [textHeightMm] model millimetres per line.
     *
     */
    private fun raftSheetInto(
        ex: DxfExporter,
        title: String,
        widthMm: Double,
        lengthMm: Double,
        thicknessMm: Double,
        coverMm: Double,
        columns: List<Triple<Double, Double, Pair<Double, Double>>>,
        bands: List<RaftBand>,
        notes: List<String>,
        cutOf: ((requiredMm: Double, diaMm: Double) -> RaftTakeoff.Cut?)?,
        textHeightMm: Double
    ): Int? {
        require(widthMm > 0 && lengthMm > 0 && thicknessMm > 0)
        val th = textHeightMm
        val stub = 600.0
        val xBands = bands.filter { it.alongX }
        val yBands = bands.filter { !it.alongX }
        // Mark numbers: X bands first (bottom, top), then Y bands (bottom, top); the schedule uses the same numbers.
        val markOf = HashMap<String, Int>()
        var nextMark = 1
        (xBands + yBands).forEach { b -> markOf[b.tag + "B"] = nextMark++; markOf[b.tag + "T"] = nextMark++ }
        // The cut of one bar of a band: the band's bars run across the raft, so the required length is the raft dimension in
        // their direction less the cover at both ends. Every joint the sheet marks and every STOCK line it prints comes from it.
        fun cutOfBand(b: RaftBand, diaMm: Double): RaftTakeoff.Cut? =
            cutOf?.invoke((if (b.alongX) widthMm else lengthMm) - 2.0 * coverMm, diaMm)
        // "pieces each", because the panel's COUNT column is the number of bars of the mark, which is what the KG column prices;
        // the take-off's own row counts the pieces. Both read this one line for the split, so neither states a second split.
        fun stockLine(c: RaftTakeoff.Cut?): List<String> = if (c == null || c.pieces < 2) emptyList() else listOf(
            "STOCK " + fmt(c.segmentMm) + " mm: " + c.pieces + " pieces each, " + (c.pieces - 1) + " LAP x " + fmt(c.lapMm) +
                " mm, cut " + fmt(c.cutLengthMm) + " mm"
        )
        val secXY = lengthMm + th * 8.0
        val secYY = secXY + thicknessMm + stub + th * 6.0
        val panelLeft = widthMm + th * 4.0
        val panelW = (maxOf(widthMm, lengthMm) * 0.35).coerceIn(1800.0, 4200.0)
        val sheetH = secYY + thicknessMm + stub + th * 5.0
        // No frame is drawn here: notes() draws the paper and the title block on it, and it fits before it draws them.
        // A border drawn at this point sits in the bounds the fit reads, which put the block in the measured extent and
        // held the sheet at 1:100 with the drawing in a corner of the paper.

        // SECTION along the first X band: its bars run with the section; the Y bands' bottom bars cross it as dots (inner layer).
        xBands.firstOrNull()?.let { xb ->
            ex.addViewTitle(0.0, secXY + thicknessMm + stub + th * 1.5, "SECTION ${xb.tag} (ALONG X)", th * 1.1, "TEXT")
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
            // Stock joints: a tick across each layer's bar where one stock piece ends, at the positions the schedule cut to.
            listOf(xb.bottom.diaMm to yb, xb.top.diaMm to yt).forEach { (dia, y) ->
                cutOfBand(xb, dia)?.jointsMm?.forEach { j -> ex.vLine(coverMm + j, y - th * 0.5, y + th * 0.5, "REBAR") }
            }
            cutOfBand(xb, xb.bottom.diaMm)?.let { c ->
                if (c.jointsMm.isNotEmpty()) ex.addText(coverMm + c.jointsMm.first() + th * 0.6, yb + th * 1.3, "LAP " + fmt(c.lapMm), th * 0.7, "TEXT")
            }
            yBands.forEach { cb ->
                val gap = if (cb.bottom.count > 1) (cb.widthMm - 2 * coverMm) / (cb.bottom.count - 1) else 0.0
                var i = 0
                while (i < cb.bottom.count) {
                    ex.rebar(cb.startMm + coverMm + i * gap, yb + (xb.bottom.diaMm + cb.bottom.diaMm) / 2.0, cb.bottom.diaMm)
                    i += thinStep(cb.bottom.count)
                }
            }
            // The concrete's right edge, not a point beyond the line: the label belongs outside the section it measures.
            ex.addDimensionV(secXY, secXY + thicknessMm, widthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0,
                elementXmm = widthMm)
        }

        // SECTION along the first Y band, mirrored.
        yBands.firstOrNull()?.let { yb ->
            ex.addViewTitle(0.0, secYY + thicknessMm + stub + th * 1.5, "SECTION ${yb.tag} (ALONG Y)", th * 1.1, "TEXT")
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
            listOf(yb.bottom.diaMm to bb, yb.top.diaMm to tt).forEach { (dia, y) ->
                cutOfBand(yb, dia)?.jointsMm?.forEach { j -> ex.vLine(coverMm + j, y - th * 0.5, y + th * 0.5, "REBAR") }
            }
            cutOfBand(yb, yb.bottom.diaMm)?.let { c ->
                if (c.jointsMm.isNotEmpty()) ex.addText(coverMm + c.jointsMm.first() + th * 0.6, bb + th * 1.3, "LAP " + fmt(c.lapMm), th * 0.7, "TEXT")
            }
            xBands.forEach { cb ->
                val gap = if (cb.bottom.count > 1) (cb.widthMm - 2 * coverMm) / (cb.bottom.count - 1) else 0.0
                var i = 0
                while (i < cb.bottom.count) {
                    ex.rebar(cb.startMm + coverMm + i * gap, bb + (yb.bottom.diaMm + cb.bottom.diaMm) / 2.0, cb.bottom.diaMm)
                    i += thinStep(cb.bottom.count)
                }
            }
            ex.addDimensionV(secYY, secYY + thicknessMm, lengthMm + th * 3.0, fmt(thicknessMm), offset = th * 2.0,
                elementXmm = lengthMm)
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
            // The same joint in plan: one line across the band at each stock end, so the plan shows the splice the schedule cuts.
            cutOfBand(b, b.bottom.diaMm)?.jointsMm?.forEach { j ->
                ex.vLine(coverMm + j, b.startMm + coverMm, b.startMm + b.widthMm - coverMm, "REBAR")
            }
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
            cutOfBand(b, b.bottom.diaMm)?.jointsMm?.forEach { j ->
                ex.hLine(b.startMm + coverMm, coverMm + j, b.startMm + b.widthMm - coverMm, "REBAR")
            }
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
        // Each shape carries the schedule's own cut length and, when the bar is cut into pieces, the STOCK line that names them.
        xBands.forEach { b ->
            val cb = cutOfBand(b, b.bottom.diaMm)
            val ct = cutOfBand(b, b.top.diaMm)
            shapes += BarShape(mark = markOf[b.tag + "B"].toString(), path = listOf(0.0 to 0.0, xLen to 0.0), diameterMm = b.bottom.diaMm, spacingMm = b.bottom.spacingMm, count = b.bottom.count, cutMm = cb?.cutLengthMm ?: 0.0, basis = stockLine(cb))
            shapes += BarShape(mark = markOf[b.tag + "T"].toString(), path = listOf(0.0 to 0.0, xLen to 0.0), diameterMm = b.top.diaMm, spacingMm = b.top.spacingMm, count = b.top.count, cutMm = ct?.cutLengthMm ?: 0.0, basis = stockLine(ct))
        }
        yBands.forEach { b ->
            val cb = cutOfBand(b, b.bottom.diaMm)
            val ct = cutOfBand(b, b.top.diaMm)
            shapes += BarShape(mark = markOf[b.tag + "B"].toString(), path = listOf(0.0 to 0.0, yLen to 0.0), diameterMm = b.bottom.diaMm, spacingMm = b.bottom.spacingMm, count = b.bottom.count, cutMm = cb?.cutLengthMm ?: 0.0, basis = stockLine(cb))
            shapes += BarShape(mark = markOf[b.tag + "T"].toString(), path = listOf(0.0 to 0.0, yLen to 0.0), diameterMm = b.top.diaMm, spacingMm = b.top.spacingMm, count = b.top.count, cutMm = ct?.cutLengthMm ?: 0.0, basis = stockLine(ct))
        }
        barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes.filter { it.count > 0 && it.diameterMm > 0.0 }, "REINFORCEMENT DETAILING")
        // The plan outline dimension hangs below y = 0 with its arrow ticks; the notes start below that band.
        // One line naming the cut, when the raft has one: the fabricator reads the note, not the panel, for the joint rule.
        val cutNote = bands.mapNotNull { b -> cutOfBand(b, b.bottom.diaMm) }.firstOrNull { it.pieces > 1 }?.let { c ->
            "Bars longer than the stock are cut into " + c.pieces + " pieces of " + fmt(c.segmentMm) + " mm with " + (c.pieces - 1) +
                (if (c.pieces == 2) " lap of " else " laps of ") + fmt(c.lapMm) + " mm, cut length " + fmt(c.cutLengthMm) +
                " mm including the laps; the joints are marked on the sections and the plan."
        }
        return ex.notes(title, widthMm, sheetH, "${fmt(widthMm)} x ${fmt(lengthMm)} x ${fmt(thicknessMm)} mm", "COVER ${fmt(coverMm)} mm", notes + listOfNotNull(cutNote), topGap = (minOf(widthMm, lengthMm) * 0.22).coerceIn(30.0, 180.0))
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
        /** Steel yield in MPa; with [fcuMpa] and a code that has a lap rule the schedule splits bars over the 12 m stock (ECP and SBC, each with its own lap). */
        fyMpa: Double = 0.0,
        /** Cube strength fcu in MPa (ECP pages). */
        fcuMpa: Double = 0.0,
        /** Selected design code: ECP and SBC split a bar over the 12 m stock with their own lap rule and bar-size limit, ACI states the bar on its row. */
        code: String = "SBC"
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
        // The panel's width is no longer a fraction of the element: it is a column of the paper, solved by notes(...)
        // from the scale the drawing fits at. A fraction of the element is what squeezed the captions into fragments at
        // a coarse scale, because the caption height scales with the denominator and the width did not.
        val sheetH = transY + thicknessMm + stub + th * 5.0
        val yb = secY + coverMm
        val yt = secY + thicknessMm - coverMm

        // SECTION ALONG THE STRIP: longitudinal bars run with the section (marks 1 bottom, 2 top), transverse bars show as dots (mark 3).
        ex.addViewTitle(0.0, secY + thicknessMm + stub + th * 1.5, "SECTION ALONG THE STRIP", th * 1.1, "TEXT")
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
        ex.addViewTitle(0.0, transY + thicknessMm + stub + th * 1.5, "SECTION A-A", th * 1.1, "TEXT")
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
        // Every code goes through the same entry: ECP and SBC split to the 12 m stock with their own lap rules and
        // their own bar-size limits, ACI states the bar instead of inventing a splice.
        val wire1 = Detailing.stockWire(code, "1", longLen, bottomBar.diaMm, fyMpa, fcuMpa, 0.0, false)
        val wire2 = Detailing.stockWire(code, "2", longLen, topBar.diaMm, fyMpa, fcuMpa, 0.0, false)
        val wire3 = Detailing.stockWire(code, "3", transLen, transverseBar.diaMm, fyMpa, fcuMpa, 0.0, false)
        val shapes = listOf(
            BarShape(mark = "1", path = listOf(0.0 to 0.0, longLen to 0.0), diameterMm = bottomBar.diaMm, spacingMm = bottomBar.spacingMm, count = bottomBar.count, cutMm = wire1.first?.totalCutMm ?: 0.0, stock = wire1.first, basis = listOfNotNull(wire1.second)),
            BarShape(mark = "2", path = listOf(0.0 to 0.0, longLen to 0.0), diameterMm = topBar.diaMm, spacingMm = topBar.spacingMm, count = topBar.count, cutMm = wire2.first?.totalCutMm ?: 0.0, stock = wire2.first, basis = listOfNotNull(wire2.second)),
            BarShape(mark = "3", path = listOf(0.0 to 0.0, transLen to 0.0), diameterMm = transverseBar.diaMm, spacingMm = transverseBar.spacingMm, count = transverseBar.count, cutMm = wire3.first?.totalCutMm ?: 0.0, stock = wire3.first, basis = listOfNotNull(wire3.second))
        ).filter { it.count > 0 && it.diameterMm > 0.0 }
        // The panel's captions are set in the paper's body size and the panel keeps a column of the paper, so the sheet
        // is fitted from the drawing and the panel follows the scale it chose. The column is measured from the widest
        // line the panel must print (SheetColumns), which keeps the characters a caption holds the same at every scale -
        // the panel used to be a fraction of the element, so a coarser scale squeezed its captions into fragments.
        val panelColumnMm = SheetColumns.panelColumnMm(PANEL_LONGEST_TOKEN_CHARS)
        // The office letter T names the bar type, not its strength, so the yield the design used is printed here.
        val gradeNotes = if (fyMpa > 0.0) notes + "STEEL fy = ${fmt(fyMpa)} MPa. THE BAR MARK LETTER T IS THE OFFICE'S LETTER FOR A DEFORMED HIGH-GRADE BAR, NOT ITS YIELD." else notes
        ex.notes(
            title, panelLeft, sheetH, "${fmt(lengthMm)} x ${fmt(widthMm)} x ${fmt(thicknessMm)} mm",
            "COVER ${fmt(coverMm)} mm", gradeNotes,
            panelColumnMm = panelColumnMm,
            drawPanel = { panelEx, denominator, columnLeft, columnTop ->
                barShapesPanel(
                    panelEx, columnLeft, columnTop,
                    SheetColumns.columnModelMm(panelColumnMm, denominator), columnTop,
                    shapes, "REINFORCEMENT DETAILING",
                    labelHeightMm = SheetPaper.BODY_TEXT_MM * denominator
                )
            }
        )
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
        // No floor: a tie spacing of 0.0 means the result states no ties, and a 50 mm pitch would be a layout nothing
        // designed.
        if (tieSpacingMm > 0.0) {
            var x = coverMm
            while (x <= L - coverMm) {
                ex.vLine(x, coverMm, D - coverMm, "STIRRUPS")
                x += tieSpacingMm
            }
        }
        val th = (L / 95.0).coerceIn(20.0, 150.0)
        val k = 4.0
        val sd = D * k
        val sx = sd / 2.0 + th * 2.0
        val sy = D + th * 8.0 + sd / 2.0
        ex.addViewTitle(sx - sd / 2.0, sy + sd / 2.0 + th * 1.5, "SECTION A-A (SCALE x4 OF THE ELEVATION)", th * 1.1, "TEXT")
        ex.addCircle(sx, sy, sd / 2.0, "FOOTINGS")
        ex.addCircle(sx, sy, (D / 2.0 - coverMm - tieDiaMm / 2.0) * k, "STIRRUPS")
        angles.forEach { a -> ex.rebar(sx + r * k * Math.sin(a), sy + r * k * Math.cos(a), mainBarDiaMm * k) }
        ex.addDimensionH(sx - sd / 2.0, sx + sd / 2.0, sy - sd / 2.0 - th * 2.5, fmt(D), offset = th * 2.0)
        val tx = sx + sd / 2.0 + th * 4.0
        ex.addText(tx, sy + th * 2.0, "$mainBarCount Ø${fmt(mainBarDiaMm)} MAIN BARS", th * 1.1, "TEXT")
        ex.addText(tx, sy, "TIES " + SheetBarCallout.spacingText(0, tieDiaMm, tieSpacingMm), th * 1.1, "TEXT")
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
        ex.addViewTitle(0.0, planY + capWidthMm + th * 6.5, "CAP PLAN", th * 1.1, "TEXT")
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
        // The sheet is a drawing first. Every engine warning printed in full made a notes band deeper than the drawing,
        // and the paper-fit scale answered by shrinking the drawing to a thumbnail. The band may take a quarter of the
        // paper; what does not fit is replaced by one line saying how many notes there are and that the report prints
        // them all. Nothing is cut mid-sentence: a fragment of a warning reads as a different warning.
        ex.notes(
            title,
            sheetW,
            planY + capWidthMm + th * 9.0,
            "CAP ${fmt(capLengthMm)} x ${fmt(capWidthMm)} x ${fmt(capThicknessMm)} mm, $pattern",
            if (capBars > 0 && capBarDiaMm > 0.0) "CAP BOTTOM " + SheetBarCallout.spacingText(capBars, capBarDiaMm, capBarSpacingMm) else "CAP REINFORCEMENT: NOT DEFINED",
            notes + warningLines(warnings),
            bandShareOfPaper = 0.25,
            overflowLine = { n ->
                // Not "engine notes": the lines the band dropped are the tail of the block as a whole, which holds the
                // sheet's own notes as well as the engine's. The count is what was left out, whatever it was.
                "$n more " + (if (n == 1) "note is" else "notes are") +
                    " printed in the design report; this drawing does not restate them."
            }
        )
    }

    /** Bars of one retaining wall / tank element per metre run: diameter in mm and number of bars per metre (the calc's own bar selection). */
    data class BarsPerM(val diaMm: Double, val countPerM: Int, /** The design's own spacing (mm); 0 = not passed, derived from the count. */ val spacingMm: Double = 0.0)

    /**
     * One bar of the wall's own schedule as the sheet prints it. The rows are the report's and the BOQ's rows
     * (BbsGenerator.generateRetainingWallBbs), not a per-metre take-off: [cutMm] and [weightKg] are the schedule's own
     * numbers, so the sheet's total is that list's total and never a second computation of it.
     * [straightMm] and [hookMm] are what the shape is drawn from, so the shape and the cut length beside it agree.
     */
    data class ScheduledBar(
        val mark: String,
        val diameterMm: Double,
        val straightMm: Double,
        val hookMm: Double,
        val count: Int,
        val cutMm: Double,
        val weightKg: Double,
        val basis: List<String> = emptyList()
    )

    /** The wall's schedule in the sheet's own terms: one [ScheduledBar] per row, keeping each row's cut length and weight. */
    fun scheduledBars(entries: List<com.civileg.app.domain.calculations.utils.BbsEntry>): List<ScheduledBar> = entries.map { e ->
        ScheduledBar(
            mark = e.barMark,
            diameterMm = e.diameter.toDouble(),
            straightMm = e.lengthA,
            hookMm = e.lengthC,
            count = e.count,
            cutMm = e.totalLengthPerBar,
            weightKg = e.totalWeightKg,
            // Two lines, each written whole rather than left to the panel's wrap. The panel wraps a caption at
            // ((width x 0.92) / (labelH x 0.62)) characters, which is 21 at the default panel - a 38-character caption
            // broke there and the break fell wherever it fell, which is why one row printed its hook leg as if it were
            // the bar. Split here, both lines stay inside the allowance at every width the sheet uses: the first holds
            // the diameter and the two lengths a fabricator sets the hook out from, the second the cut and the count.
            basis = listOf(
                "\u00D8${fmt(e.diameter.toDouble())}: " +
                    (if (e.lengthC > 0.0) "${fmt(e.lengthA)} + ${fmt(e.lengthC)}" else "${fmt(e.lengthA)}"),
                "= ${fmt(e.totalLengthPerBar)} CUT, ${e.count} BARS"
            )
        )
    }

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
        /** The second vertical mesh on the face opposite the design steel (ECP 203 6-5-2-6). Null = one mesh per face. */
        innerStemBars: BarsPerM? = null,
        view: SheetView = SheetView.ALL,
        /** Engine earth-pressure values (0 = not recorded, not drawn): Rankine Ka, active thrust Pa and surcharge thrust Ps in kN per m run. */
        ka: Double = 0.0,
        paKnPerM: Double = 0.0,
        /** The parts of [paKnPerM] the engine computed: soil, surcharge and water, kN per m run. They add to it. */
        paSoilKnPerM: Double = 0.0,
        paSurchargeKnPerM: Double = 0.0,
        paWaterKnPerM: Double = 0.0,
        /** The water table below the backfill surface, m. 0 or >= the wall height = dry, and the diagram has no break. */
        waterTableDepthM: Double = 0.0,
        /** The surcharge intensity on the backfill, kPa: what the pressure line starts at instead of zero. */
        surchargeKpa: Double = 0.0,
        psKnPerM: Double = 0.0,
        soilDensityKnM3: Double = 0.0,
        frictionAngleDeg: Double = 0.0,
        maxBearingKpa: Double = 0.0,
        minBearingKpa: Double = 0.0,
        /** Code lines for the notes block (clause or table the value comes from). */
        codeRefs: List<String> = emptyList(),
        /** The wall's own bar schedule (the report's and the BOQ's rows). Empty = no schedule for this sheet, and the panel keeps the per-metre shapes. */
        wallSchedule: List<ScheduledBar> = emptyList(),
        /** The wall length the schedule was taken off, mm. 0 = not stated, no length in the caption. */
        wallLengthMm: Double = 0.0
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
        // Every string on this sheet is the paper's body size at the scale it fits (1:50), the height its table already
        // prints at. The section's own labels used to be sized from the element instead - r x 0.9 and r x 0.8, which is
        // 43 to 48.6 model mm on a 3 m wall and 0.86 to 0.97 mm on the paper, under the 2.0 mm the paper gate measures.
        // A label nobody can read is not a label, so they take the sheet's size and the section's layout makes room.
        val labelH = SheetPaper.BODY_TEXT_MM * 50.0

        // One numbering per sheet: with the wall's schedule on the panel the section's callouts carry the schedule's
        // marks, so a reader follows one number from the bar to the table. A shape study with no schedule keeps the
        // numbers it always had.
        val schedMarks = wallSchedule.map { it.mark }.toSet()
        fun schedMark(scheduleMark: String, shapeStudyMark: String) = if (scheduleMark in schedMarks) scheduleMark else shapeStudyMark
        // The circle is sized for the number it holds: a mark that prints at the sheet's body size does not fit a
        // circle drawn for a smaller one, so the radius follows the label height.
        fun markR(mark: String) = maxOf(labelH * 0.72, if (mark.length > 1) r * 1.35 else r)
        // The schedule's own shapes, drawn from the schedule's straight length and hook leg.
        val schedShapes = wallSchedule.map { b ->
            val pts = if (b.hookMm > 0.0) listOf(0.0 to b.straightMm, 0.0 to 0.0, b.hookMm to 0.0)
            else listOf(0.0 to b.straightMm, 0.0 to 0.0)
            BarShape(mark = b.mark, path = pts, diameterMm = b.diameterMm, count = b.count, cutMm = b.cutMm, weightKg = b.weightKg, basis = b.basis)
        }

        ex.addPolyline(listOf(0.0 to 0.0, bw to 0.0, bw to tb, 0.0 to tb), "FOOTINGS", closed = true)
        ex.addPolyline(listOf(toeLengthMm to tb, xb to tb, xb to totalH, xf to totalH), "WALLS", closed = true)

        val shapes = mutableListOf<BarShape>()
        // 1: stem main bars, BOTH faces, run down into the base. The stem cage is two faces (Ahmed's ruling, 23 Dec):
        // a section that draws one face draws half the wall's stem steel, which is how the per-metre table came to be
        // read as the whole cage. The front face is inclined with the taper, so its bar line follows it.
        val xm = xb - c - barDiaMm / 2.0
        // The front face is its own mesh where the engine designed one (ECP 203 6-5-2-6): different bar, different
        // spacing, its own schedule row. Where it did not, the front face carries the same bar as the back and both
        // callouts point at row 01.
        val innerDia = innerStemBars?.diaMm ?: barDiaMm
        val innerSpacing = innerStemBars?.spacingMm?.takeIf { it > 0.0 }
            ?: (innerStemBars?.let { if (it.countPerM > 0) 1000.0 / it.countPerM else barSpacingMm } ?: barSpacingMm)
        val frontMark = if (innerStemBars != null) schedMark("06", "6") else schedMark("01", "1")
        val xmFrontBase = xb - stemThicknessMm + c + innerDia / 2.0
        val xmFrontTop = xf + c + innerDia / 2.0
        val lenM = totalH - 2.0 * c
        if (showBars) ex.addLine2D(xm, c, xm, totalH - c, "REBAR")
        if (showBars) ex.addLine2D(xmFrontBase, c, xmFrontTop, totalH - c, "REBAR")
        val nMain = if (barSpacingMm > 0.0) Math.round(1000.0 / barSpacingMm).toInt() else 0
        shapes += BarShape("1", listOf(0.0 to 0.0, 0.0 to lenM), barDiaMm, barSpacingMm, nMain, cutMm = lenM, basis = listOf("tension face, per 1 m run of wall"))
        if (innerStemBars != null) {
            val nInner = if (innerSpacing > 0.0) Math.round(1000.0 / innerSpacing).toInt() else 0
            shapes += BarShape("6", listOf(0.0 to 0.0, 0.0 to lenM), innerDia, innerSpacing, nInner, cutMm = lenM, basis = listOf("inner face, per 1 m run of wall"))
        }
        if (showBars) callout(ex, schedMark("01", "1"), xb + r * 2.5, totalH * 0.62, xm, totalH * 0.62, markR(schedMark("01", "1")), textH = labelH)
        if (showBars) callout(ex, frontMark, xb + r * 2.5, totalH * 0.30, xmFrontBase + (xmFrontTop - xmFrontBase) * 0.30, totalH * 0.30, markR(frontMark), textH = labelH)
        // 2: bottom base bars (toe design bars).
        if (toeBars != null && toeBars.countPerM > 0) {
            val y = c + toeBars.diaMm / 2.0
            if (showBars) ex.addLine2D(c, y, bw - c, y, "REBAR")
            shapes += BarShape("2", listOf(0.0 to 0.0, (bw - 2.0 * c) to 0.0), toeBars.diaMm, 1000.0 / toeBars.countPerM, toeBars.countPerM, cutMm = bw - 2.0 * c, basis = listOf("per 1 m run of wall"))
            if (showBars) callout(ex, schedMark("03", "2"), bw * 0.5, -dim * 4.4, bw * 0.5, y, markR(schedMark("03", "2")), textH = labelH)
        }
        // 3: top heel bars.
        if (heelBars != null && heelBars.countPerM > 0) {
            val y = tb - c - heelBars.diaMm / 2.0
            if (showBars) ex.addLine2D(c, y, bw - c, y, "REBAR_TOP")
            shapes += BarShape("3", listOf(0.0 to 0.0, (bw - 2.0 * c) to 0.0), heelBars.diaMm, 1000.0 / heelBars.countPerM, heelBars.countPerM, cutMm = bw - 2.0 * c, basis = listOf("per 1 m run of wall"))
            if (showBars) callout(ex, schedMark("05", "3"), bw + r * 2.5, tb + r * 3.0, bw - c * 2.0, y, markR(schedMark("05", "3")), textH = labelH)
        }
        // 04: base longitudinal bars, running along the wall, drawn as dots across the base at the bottom layer. The
        // section never drew them, so the schedule carried a bar with nothing on the section to point at. Drawn only
        // when the wall's schedule is on the sheet: a shape study has no mark to give them.
        if (schedShapes.isNotEmpty() && toeBars != null && toeBars.countPerM > 0) {
            val spL = 1000.0 / toeBars.countPerM
            val yL = c + toeBars.diaMm / 2.0
            var xL = c + toeBars.diaMm / 2.0
            var lastXL = xL
            while (xL <= bw - c) {
                if (showBars) ex.rebar(xL, yL, toeBars.diaMm)
                lastXL = xL
                xL += spL
            }
            if (showBars) callout(ex, schedMark("04", "4"), lastXL, tb + r * 2.4, lastXL, yL, markR(schedMark("04", "4")), textH = labelH)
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
            if (showBars) callout(ex, schedMark("02", "4"), xf - r * 3.5, lastY, xFront + c + distBars.diaMm / 2.0, lastY, markR(schedMark("02", "4")), textH = labelH)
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
            ex.addText(xf - r * 2.0, totalH + r * 1.2, "TOP t=${fmt(stemTopThicknessMm)}", labelH, "TEXT")
            // Element names and the soil side.
            ex.addText(toeLengthMm * 0.15, tb + r * 1.2, "TOE", labelH, "TEXT")
            if (heelMm > 0.0) ex.addText(xb + heelMm * 0.35, tb + r * 1.2, "HEEL", labelH, "TEXT")
            ex.addText(xb + r * 1.5, totalH + r * 1.2, "BACKFILL SIDE", labelH, "TEXT")
        }
        if (showPressure) {
            // Backfill surface and the engine's active earth pressure on the back face (Rankine, level backfill as designed).
            if (heelMm > 0.0) ex.addLine2D(xb, totalH, bw, totalH, "DIMENSIONS")
            if (ka > 0.0 && paKnPerM > 0.0) {
                val pw = (bw * 0.22).coerceAtLeast(r * 4.0)
                // The pressure the design was computed on, drawn as the profile the components describe: the
                // surcharge's constant intensity at the surface, a linear run to the water table, and below it the
                // steeper slope of the submerged soil plus the water's own triangle. A plain triangle asserted a dry
                // level backfill with no surcharge, which is false for any surcharged wall and for every wet one.
                val wallH = (totalH - tb).coerceAtLeast(1.0)
                val wallHm = wallH / 1000.0
                val zWater = if (waterTableDepthM > 0.0 && waterTableDepthM < wallHm) waterTableDepthM else wallHm
                val gamma = if (soilDensityKnM3 > 0.0) soilDensityKnM3 else 18.0
                val pTop = ka * surchargeKpa
                val zW = zWater.coerceIn(0.0, wallHm)
                val pWater = pTop + ka * gamma * zW
                val pBase = pWater + ka * (gamma - 9.81) * (wallHm - zW) + 9.81 * (wallHm - zW)
                fun w(p: Double) = if (pBase > 0.0) pw * p / pBase else 0.0
                val yTop = totalH
                val yBase = tb
                val yWater = yTop - (yTop - yBase) * (zW / wallHm)
                val profile = buildList {
                    add(xb to yTop)
                    add(xb + w(pTop) to yTop)
                    if (zW > 0.0 && zW < wallHm) add(xb + w(pWater) to yWater)
                    add(xb + w(pBase) to yBase)
                    add(xb to yBase)
                }
                ex.addPolyline(profile, "DIMENSIONS", closed = true)
                // One fact per line, at the sheet's text size: a single line carrying KA, GAMMA and PHI together ran
                // from the back face across the schedule panel and printed through the panel's 5900 dimension. Each
                // line here is short enough to stay in the section, and the block stacks upward from mid-height.
                // Five lines, the five master drew, at the same positions. The block grows upward from mid-height
                // (below), so a line added to it reaches into the "01" mark that sits at 0.62 of the height - the
                // page's overlap check caught exactly that, 126.5 x 108.8 mm of the new line inside the mark. So the
                // parts take the line the theory label held, and the theory joins the PA line: the widest line here
                // is 23 characters against the 24 of "(ACTIVE THRUST, RANKINE)", which puts the block's box inside
                // the box the sheet already had instead of beside a new one.
                val pressureLines = buildList {
                    add("KA=${"%.3f".format(ka)}")
                    if (soilDensityKnM3 > 0.0 && frictionAngleDeg > 0.0) {
                        add("GAMMA=${fmt(soilDensityKnM3)} kN/m3")
                        add("PHI=${fmt(frictionAngleDeg)} DEG")
                    }
                    add("PA=${"%.1f".format(paKnPerM)} kN/m (RANKINE)")
                    // The parts and their sum to PA, the unit carried on the PA line above. The surcharge is one of
                    // the parts now, so a Ps line beside a total that already contains it would double-count it.
                    // A wall with a water table makes this line longer, and the page asks for the depth now, so the
                    // wet case reaches this block: the WATER part is appended when there is one. The depth itself is
                    // stated in the summary block (RetainingWallWaterNote), not here, because a sixth line in this
                    // block reaches into the "01" mark the page's overlap check measures.
                    if (paSoilKnPerM > 0.0 || paSurchargeKnPerM > 0.0 || paWaterKnPerM > 0.0) {
                        add("SOIL ${"%.1f".format(paSoilKnPerM)}+SURCH ${"%.1f".format(paSurchargeKnPerM)}" +
                            (if (paWaterKnPerM > 0.0) "+WATER ${"%.1f".format(paWaterKnPerM)}" else "") + "=PA")
                    } else {
                        add("(ACTIVE THRUST, RANKINE)")
                    }
                }
                pressureLines.forEachIndexed { i, line ->
                    ex.addText(xb + r * 1.5, totalH * 0.5 + r * 1.2 * (pressureLines.size - 1 - i), line, labelH, "TEXT")
                }
            }
        }

        val panelW = maxOf(1800.0, bw * 0.9)
        val panelLeft = bw + r * 14.0
        // The wall's schedule when the caller has it; the per-metre shape study only when no schedule could be built,
        // and then the caption says so instead of passing a per-metre take-off off as the wall's steel.
        val panelShapes = if (schedShapes.isNotEmpty()) schedShapes else shapes
        val panelHeading = if (schedShapes.isNotEmpty())
            "BAR SCHEDULE" + (if (wallLengthMm > 0.0) " - WALL ${fmt(wallLengthMm)} mm LONG" else "")
        else "BAR SHAPES (PER 1 m RUN OF WALL) - NO SCHEDULE WAS AVAILABLE FOR THIS SHEET"
        // A schedule is what makes one label per mark right; the shape study, which has no marks, keeps the labels it
        // has always printed. The condition is "this panel carries a schedule", not "this is the wall sheet" - the same
        // sheet draws both.
        val scheduledPanel = schedShapes.isNotEmpty()
        if (showBars) barShapesPanel(
            ex, panelLeft, totalH, panelW, totalH, panelShapes, panelHeading, includeTable = false,
            labelHeightMm = labelH, cutLabelOnly = scheduledPanel, wrapHeading = scheduledPanel
        )
        val sheetW = if (showBars) panelLeft + panelW else bw + dim * 8.0
        ex.a4Notes(
            title, sheetW, totalH,
            "STEM H=${fmt(h)} ABOVE BASE",
            "BASE t=${fmt(tb)}, TOTAL H=${fmt(totalH)} mm",
            listOf(
                if (innerStemBars != null)
                    "STEM TWO MESHES, EACH FACE (TWO FACES) (ECP 203 6-5-2-6): TENSION FACE " + SheetBarCallout.spacingText(SheetBarCallout.runCount(stemHeightMm, coverMm, barSpacingMm), barDiaMm, barSpacingMm) +
                        ", INNER FACE " + SheetBarCallout.spacingText(SheetBarCallout.runCount(stemHeightMm, coverMm, innerSpacing), innerDia, innerSpacing) + ", COVER ${fmt(c)} mm (EARTH FACE)."
                else "STEM MAIN " + SheetBarCallout.spacingText(SheetBarCallout.runCount(stemHeightMm, coverMm, barSpacingMm), barDiaMm, barSpacingMm) + " EACH FACE (TWO FACES), COVER ${fmt(c)} mm (EARTH FACE).",
                if (schedShapes.isEmpty()) "BARS ARE DRAWN STRAIGHT. ANCHORAGE, LAPS AND BENDS BY THE DETAILER. PRELIMINARY."
                // Two lines, not one: the single sentence printed as one string wide enough to cross the sheet
                // border, and the paper gate measured the crossing. Each half is its own note line now.
                else "CUT LENGTHS: STRAIGHT LENGTH BETWEEN COVERS PLUS ONE 12 PHI HOOK LEG AT THE BASE END (ECP 203 TABLE 4-7 L HOOK, BEND ARC NOT ADDED).",
                if (schedShapes.isEmpty()) ""
                else if (schedShapes.maxOf { it.cutMm } <= 12000.0) "NO LAP IS INCLUDED: EVERY BAR IS SHORTER THAN THE 12 m STOCK."
                else "A BAR LONGER THAN THE 12 m STOCK IS NOT SPLIT OR LAPPED ON THIS SHEET."
            ) + (if (maxBearingKpa > 0.0) listOf("BEARING UNDER BASE (ENGINE): QMAX=${"%.0f".format(maxBearingKpa)} kPa" + (if (minBearingKpa != 0.0) ", QMIN=${"%.0f".format(minBearingKpa)} kPa." else ".")) else emptyList()) + codeRefs,
            topGap = dim * 5.0, schedule = if (showBars) panelShapes else emptyList(),
            weightDecimals = 2
        )
    }

    /** Mark callout: numbered circle at (cx, cy) with a leader line to the bar at (tx, ty). Same numbers as the bar shapes panel and schedule. */
    /**
     * A bar's number written ON the bar (reference sheet, 21 Dec): the circle is centred on the run and the number
     * sits inside it, so the mark reads as part of the bar instead of pointing at it from a distance. Drawn on the
     * bar's own layer, so the number and the steel it names are one colour.
     */
    private fun markOnBar(ex: DxfExporter, mark: String, x: Double, y: Double, r: Double, layer: String) {
        ex.addCircle(x, y, r, layer)
        ex.addText(x - r * 0.3 * mark.length, y - r * 0.35, mark, r * 0.9, layer)
    }

    /**
     * A bar's number set clear of the line it names, with a short leader to it.
     *
     * A stirrup is drawn as a vertical line and the number for it cannot sit on that line: the digit and the line
     * touch and neither reads (Ahmed, 21 Dec: «الارقام على الكانة مش مقروءة»). The circle stands beside the line and a
     * leader of one radius joins it, so the mark still says which line it belongs to.
     */
    private fun markOffLine(ex: DxfExporter, mark: String, x: Double, y: Double, tx: Double, ty: Double, r: Double, layer: String) {
        val d = kotlin.math.hypot(tx - x, ty - y).coerceAtLeast(1e-6)
        ex.addLine2D(x + (tx - x) / d * r, y + (ty - y) / d * r, tx, ty, layer)
        ex.addCircle(x, y, r, layer)
        ex.addText(x - r * 0.3 * mark.length, y - r * 0.35, mark, r * 0.9, layer)
    }

    private fun callout(
        ex: DxfExporter, mark: String, cx: Double, cy: Double, tx: Double, ty: Double, r: Double,
        /** The number's height, model mm. 0 = the circle's own proportion, which is what every sheet prints today. */
        textH: Double = 0.0
    ) {
        val d = kotlin.math.hypot(tx - cx, ty - cy).coerceAtLeast(1e-6)
        ex.addLine2D(cx + (tx - cx) / d * r, cy + (ty - cy) / d * r, tx, ty, "TEXT")
        ex.addCircle(cx, cy, r, "TEXT")
        ex.addCircle(tx, ty, r * 0.12, "TEXT")
        val h = if (textH > 0.0) textH else r * 0.9
        ex.addText(cx - h * 0.33 * mark.length, cy - h * 0.35, mark, h, "TEXT")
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
        topExtensionMm: Double = 0.0,
        /** False when the design's bar schedule was withheld: no count is printed, because a count from a schedule that
         *  is not issued is not final. Diameters and spacings stay. */
        scheduleIssued: Boolean = true,
        /** Anchorage length of the bottom bar, the number its end lap case is decided against (0 = not known). */
        bottomAnchorageMm: Double = 0.0,
        /** True = the overhang reaches the anchorage length, so the bottom bar carries one leg, alternating. */
        bottomBarOneLeg: Boolean = false,
        /** The sentence printed beside the bottom bar's shape: which lap case was taken, on which numbers, or why none was. */
        bottomBarLapBasis: List<String> = emptyList()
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
        ex.barWithBends(listOf(x0 to (y0 + hook), x0 to y0, x1 to y1, x1 to (y1 + hook)), barDiaMm, 1.0, "0_REBAR_BOTTOM")
        // Top bars at both supports (the design reference Sec 1-1: hooked top bar at the support and into the landing).
        // Size from the calc (ECP 203-2025 Eq. 6-2); extension = max(L/4 of the flight length, development length per ECP 4-2-5-1).
        if (topBarDiaMm > 0.0) {
            val ot = waistThicknessMm * ux - off
            val ext = if (topExtensionMm > 0.0) topExtensionMm.coerceAtMost(barLen / 2.0) else (barLen / 4.0).coerceAtMost(barLen / 2.0)
            val tx0 = ot * nx
            val ty0 = ot * ny
            ex.barWithBends(listOf(tx0 to (ty0 - hook), tx0 to ty0, ext * ux + tx0 to ext * uy + ty0), topBarDiaMm, 1.0, "0_REBAR_TOP")
            val sx = (barLen - ext) * ux + tx0
            val sy = (barLen - ext) * uy + ty0
            ex.barWithBends(listOf(sx to sy, runMm + tx0 to totalRise + ty0, runMm + tx0 to (totalRise + ty0 - hook)), topBarDiaMm, 1.0, "0_REBAR_TOP")
        }
        // Step bar at every step: up the riser and along the tread nose (the design reference: one bar per step with links).
        if (stepBarDiaMm > 0.0) {
            for (i in 0 until steps) {
                val xs = i * stepRun + coverMm
                val yTop = waistThicknessMm + (i + 1) * riseMm - coverMm
                val yBase = waistThicknessMm + i * riseMm - coverMm
                ex.barWithBends(listOf(xs to (yBase.coerceAtLeast(0.0)), xs to yTop, (i + 1) * stepRun - coverMm to yTop), stepBarDiaMm, 1.0, "0_REBAR_DISTRIBUTION")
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
            // Drawn at the adopted spacing, not at a floor: a 40 mm adopted pitch is drawn at 40.
            val step = distBarSpacingMm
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
        // The counts the plan summary and the bar-shape panel both print, computed once here so the two cannot disagree
        // about how many bars a mark holds. Hoisted above the plan-view block on purpose: the panel is its sibling, not
        // its child, so a count declared inside the plan would not reach it. Each count is the count in the direction its
        // bar is placed, which is the arithmetic the bar schedule uses - main across the stair width, top across it at
        // BOTH support ends (the schedule's own 2 x across(spacing)), distribution along the incline. Zero means no count
        // to print: no width, no row, or a schedule that was not issued.
        val planInclineMm = kotlin.math.hypot(runMm, totalRise)
        // The number of bars a mark holds, computed once and used for BOTH the ink and the printed count. The ink used
        // to be a second expression - start at cover + spacing/2 and step while inside the covered width - and on the
        // stairs sheet the two disagreed: the note and the schedule said 10 main bars, the plan drew 9, because 1150 /
        // 125 leaves a half step at each end and the loop counted neither edge. A sheet that schedules ten bars and
        // draws nine is short of steel on the paper, which is the copy a reviewer reads.
        //
        // A row count is what the geometry holds and does not depend on whether the schedule is issued; the printed
        // count is zero when it is not, which is what the note has always done.
        // A count across a covered length runs between bar centre lines, so the length it closes is the
        // cover-to-cover length less one bar diameter, and the count is ceil(that / pitch) + 1 - the
        // arithmetic StairQuantityReviewer uses for the take-off, and the only one that keeps the drawn
        // pitch at or below the design pitch. This counted floor((length - 2c) / pitch) + 1, which omits the
        // diameter and then spreads the bars it found uniformly from cover line to cover line: on a 1200 mm
        // flight at 125 mm it drew ten bars at a 127.8 mm pitch, over the spacing the design issued, while
        // the schedule and the take-off carried eleven. The count and the length it closes are one fact and
        // now come from one function.
        val mainClearMm = stairWidthMm - 2.0 * coverMm - barDiaMm
        val topClearMm = stairWidthMm - 2.0 * coverMm - topBarDiaMm
        val secondaryClearMm = planInclineMm - 2.0 * coverMm - distBarDiaMm
        val mainRows = if (barSpacingMm > 0.0 && mainClearMm > 0.0)
            com.civileg.app.domain.calculations.utils.StairQuantityReviewer.barsAcross(mainClearMm, barSpacingMm) else 0
        val topRows = if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0 && topClearMm > 0.0)
            com.civileg.app.domain.calculations.utils.StairQuantityReviewer.barsAcross(topClearMm, topBarSpacingMm) else 0
        val secondaryRows = if (distBarDiaMm > 0.0 && distBarSpacingMm > 0.0 && secondaryClearMm > 0.0)
            com.civileg.app.domain.calculations.utils.StairQuantityReviewer.barsAcross(secondaryClearMm, distBarSpacingMm) else 0
        val mainCount = if (scheduleIssued) mainRows else 0
        val topCount = if (scheduleIssued) 2 * topRows else 0
        val secondaryCount = if (scheduleIssued) secondaryRows else 0
        // Plan view above the section (the design reference: plan with main bars, secondary bars, top bars and the step lines).
        // Bar positions come from the calc spacing; lengths are plan dimensions, not cutting lengths.
        var sheetH = totalRise + waistThicknessMm
        if (stairWidthMm > 0.0) {
            val py0 = sheetH + 400.0
            val w = stairWidthMm
            val th = (minOf(runMm, w) / 14.0).coerceIn(25.0, 70.0)
            ex.addViewTitle(0.0, py0 + w + th * 1.5, "PLAN VIEW", th, "TEXT")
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
                ex.addText(0.0, py0 + w + th * 3.2, "7 = STIRRUP CAGE PER STEP, ${fmt(cageH)} x ${fmt(cageL)} MM" + (if (stepCageDiaMm > 0.0) " | Ø${fmt(stepCageDiaMm)}" else "") + (if (stepCageSpacingMm > 0.0) " | SPACING ${fmt(stepCageSpacingMm)} MM" else "") + (if (stepCageDiaMm <= 0.0 || stepCageSpacingMm <= 0.0) " | NOT SCHEDULED: DIAMETER OR SPACING NOT ENTERED" else ""), th * 0.8, "TEXT")
            }
            // Main bars: mainRows of them, from one covered edge to the other, so the ink is the count by
            // construction. The actual spacing that produces (span / (rows - 1)) is never greater than the design
            // spacing, which is the property the note claims when it says the count closes both covered edge lines.
            if (mainRows > 1) {
                val span = w - 2.0 * coverMm - barDiaMm
                for (i in 0 until mainRows) {
                    val y = coverMm + span * i / (mainRows - 1)
                    ex.addLine2D(coverMm, py0 + y, runMm - coverMm, py0 + y, "0_REBAR_BOTTOM")
                }
            }
            // Secondary (distribution) bars: secondaryRows of them across the flight, at the count's own positions.
            //
            // The count is taken along the inclined length, because that is the length the bars are set out on, while
            // the plan is a horizontal projection of it: drawing the incline spacing directly on the run gave 15 lines
            // for a schedule of 18. Placing the count over the run keeps the count and shrinks the plan spacing, which
            // is what a projection does.
            if (secondaryRows > 1) {
                val span = runMm - 2.0 * coverMm
                for (i in 0 until secondaryRows) {
                    val x = coverMm + span * i / (secondaryRows - 1)
                    ex.addLine2D(x, py0 + coverMm, x, py0 + w - coverMm, "0_REBAR_DISTRIBUTION")
                }
            }
            // Top bars at both supports, extension L/4 (derived, code page pending).
            // Top bars: topRows positions, each drawn as the two segments the mark holds - so the ink is twice the
            // row count, which is exactly the 2 x the schedule's own count states.
            if (topRows > 1) {
                val ext = runMm / 4.0
                val span = w - 2.0 * coverMm - topBarDiaMm
                for (i in 0 until topRows) {
                    val y = coverMm + span * i / (topRows - 1)
                    ex.addLine2D(coverMm, py0 + y, ext, py0 + y, "0_REBAR_TOP")
                    ex.addLine2D(runMm - ext, py0 + y, runMm - coverMm, py0 + y, "0_REBAR_TOP")
                }
            }
            ex.addText(runMm * 0.30, py0 + w + th * 1.5, "MAIN " + SheetBarCallout.spacingText(mainCount, barDiaMm, barSpacingMm) + " | SECONDARY " + SheetBarCallout.spacingText(secondaryCount, distBarDiaMm, distBarSpacingMm) + (if (topBarDiaMm > 0.0 && topBarSpacingMm > 0.0) " | TOP " + SheetBarCallout.spacingText(topCount, topBarDiaMm, topBarSpacingMm) else ""), th * 0.8, "TEXT")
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
            // The ends follow the lap case: one leg, alternating from bar to bar, when the straight length past
            // the support face reaches the anchorage length; a leg at both ends when it does not. The sheet prints
            // which case it took and on which numbers, and when the page carries no landing there is no overhang
            // to compare, so it prints that instead of picking a case.
            val p1 = if (bottomBarOneLeg) listOf(0.0 to hk, 0.0 to 0.0, barLen to 0.0)
            else listOf(0.0 to hk, 0.0 to 0.0, barLen to 0.0, barLen to hk)
            shapes += BarShape("1", p1, barDiaMm, barSpacingMm, mainCount,
                cutMm = Detailing.cutLength(p1, barDiaMm), basis = bottomBarLapBasis)
            if (topBarDiaMm > 0.0) {
                val ext = if (topExtensionMm > 0.0) topExtensionMm.coerceAtMost(barLen / 2.0) else (barLen / 4.0).coerceAtMost(barLen / 2.0)
                val p2 = listOf(0.0 to -hk, 0.0 to 0.0, ext to 0.0)
                // Named for what it is. This is the flight steel anchored into the support - the leg turning into
                // the landing beam and the straight length past the support face. A stair has no column, so the
                // footing's starter wording does not describe this bar and is not borrowed for it.
                val anchorageBasis = listOf(
                    "Anchorage into the support: the leg turns into the landing beam, and the straight length past " +
                        "the support face is Ld = ${fmt(bottomAnchorageMm)} mm" +
                        (if (bottomAnchorageMm > 0.0 && ext < bottomAnchorageMm)
                            " - the drawn extension (${fmt(ext)} mm) is shorter, so the drawn bar does not carry the anchorage"
                        else "")
                )
                shapes += BarShape("2", p2, topBarDiaMm, topBarSpacingMm, topCount,
                    cutMm = Detailing.cutLength(p2, topBarDiaMm), basis = anchorageBasis)
            }
            if (distBarDiaMm > 0.0 && stairWidthMm > 0.0) {
                shapes += BarShape("3", listOf(0.0 to 0.0, stairWidthMm - 2.0 * coverMm to 0.0), distBarDiaMm, distBarSpacingMm, secondaryCount, cutMm = stairWidthMm - 2.0 * coverMm)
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
                ex.addViewTitle(sx0, sy0 + waistThicknessMm + 420.0, "SECTION 1-1", th, "TEXT")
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
                // A mark with no bar is not a mark. The cage is drawn from its size alone and the plan says so, but a
                // schedule row naming mark 7 with "-" in DIA and COUNT tells a detailer to look up a bar that does not
                // exist, and the sheet check reads it as a row with no diameter - it was flagged on both stair captures.
                // The row is written only when there is a bar to write; otherwise the plan note carries the refusal.
                if (cageCount > 0 && stepCageDiaMm > 0.0) {
                    shapes += BarShape("7", closedStirrupPath(cageL, cageH, STAIR_CAGE_HOOK_MM), stepCageDiaMm, stepCageSpacingMm, cageCount, setOf(3, 4, 5), cageCut, mapOf(0 to "hook"),
                        listOf(if (cageDerivedH && cageDerivedL) "size from waist, cover and step" else "size: user input"))
                }
            }
            // Supporting beam section with closed stirrup (the design reference Sec 3-3 Sec 1-1). Stirrup dia and spacing are user inputs.
            if (beam != null && beam.stirrupDiaMm > 0.0 && beam.stirrupSpacingMm > 0.0) {
                val bx0 = secRight + 100.0
                val by0 = 700.0
                val th = 60.0
                val cw = beam.widthMm - 2.0 * beam.coverMm
                val ch = beam.depthMm - 2.0 * beam.coverMm
                val hookLen = Detailing.stirrupExt(beam.stirrupDiaMm)
                ex.addViewTitle(bx0, by0 + beam.depthMm + 420.0, "BEAM SECTION", th, "TEXT")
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
     * Tank section through the plan width: base slab, both walls with their inner faces on the clear span 0 and [widthMm] (so
     * the drawn tank holds the capacity the engine sizes; overall = [widthMm] + 2t) and the bars the calc selected, with a bar
     * schedule per 1 m run. Wall main bars sit on the water (inner) face and run down into the base; base bars lie along the
     * bottom. Bars are drawn straight: anchorage, laps and bends are not in the calc, so the schedule is PRELIMINARY.
     * Defaults keep the older call shape (base as thick as the wall, wall bars only).
     */
    fun tankSection(
        title: String,
        widthMm: Double,
        heightMm: Double,
        wallThicknessMm: Double,
        coverMm: Double,
        barDiaMm: Double,
        barSpacingMm: Double,
        /**
         * Bars per metre on the main wall face, as the result records it. Zero = not passed, and the sheet falls back to
         * the engines' own rule, ceil(1000/spacing), which is what [TankSheetBarCount] states.
         */
        wallCountPerM: Int = 0,
        /** false when the engine refused the wall row: no bar shape, no callout, and the notes say so. */
        wallPlaceable: Boolean = true,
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
        warnings: List<String> = emptyList(),
        /** Anchorage and lap lengths the engine computed; all zero = not recorded, and the joint draws no lap. */
        bondLengths: TankBondLengths = TankBondLengths()
    ): DxfDrawable = DxfDrawable { ex ->
        val showBars = view == SheetView.ALL || view == SheetView.REINFORCEMENT
        val showDims = view == SheetView.ALL || view == SheetView.SECTION || view == SheetView.PRESSURE
        val t = wallThicknessMm
        val tb = baseThicknessMm
        val c = coverMm
        // [widthMm] is the clear (water) span the engine sizes - capacity = L x W x depth - so the walls stand outside it and the
        // base slab runs from the outer face of one wall to the outer face of the other: overall = widthMm + 2t. Standing the
        // walls inside [widthMm] drew the tank one wall thickness narrow on every face: a 50 m3 design as a 41.5 m3 drawing.
        val x0 = -t
        val x1 = widthMm + t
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
        if (showBars && wallPlaceable) {
            ex.addLine2D(xl, c, xl, totalH - c, "REBAR")
            ex.addLine2D(xr, c, xr, totalH - c, "REBAR")
        }
        val nWall = TankSheetBarCount.perMetre(wallCountPerM, barSpacingMm, wallPlaceable)
        // The cut length carries the lap the engine recorded: a straight-bar cut is a quantity short by one lap per
        // spliced bar. With no recorded length the cut stays straight and the basis line says the lap is missing.
        val wallCut = TankJointDetail.cutLengthMm(lenW, bondLengths)
        if (wallPlaceable && nWall > 0) shapes += BarShape(
            "1", listOf(0.0 to 0.0, 0.0 to lenW), barDiaMm, barSpacingMm, nWall, cutMm = wallCut,
            basis = listOf("per 1 m run of wall, each wall", TankJointDetail.cutBasis(bondLengths))
        )
        if (showBars && wallPlaceable) callout(ex, "1", xl + (xr - xl) * 0.5, totalH * 0.6, xl, totalH * 0.6, r)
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
            // Mark 2 is the BASE bar, and its basis line said "per 1 m run of wall": on a sheet whose notes also
            // give the wall's horizontal bar (shown as dots, not scheduled) a reader had two bars at the same
            // spacing and nothing saying which was which, and read the table's diameter as the note's.
            shapes += BarShape("2", listOf(0.0 to 0.0, len to 0.0), baseBars.diaMm, baseBars.spacingMm.takeIf { it > 0.0 } ?: (1000.0 / baseBars.countPerM), baseBars.countPerM, cutMm = len, basis = listOf("per 1 m run of base, each way; this section cuts one direction"))
            if (showBars) callout(ex, "2", (x0 + x1) / 2.0, -dim * 4.4, (x0 + x1) / 2.0, y, r)
        }

        if (showDims) {
            ex.addDimensionH(x0, x0 + t, -dim, fmt(t), offset = dim)
            ex.addDimensionH(x0 + t, x1 - t, -dim, fmt(widthMm), offset = dim)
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
                ex.addViewTitle(xi0 + r * 1.5, yW + r * 0.5, "WATER LEVEL h=${fmt(waterDepthMm)} mm", r * 0.9, "TEXT")
                ex.addText(xi0 + r * 1.5, yW + r * 0.5 + r * 1.4, "FREEBOARD ${fmt(heightMm - waterDepthMm)} mm", r * 0.9, "TEXT")
                val pw = ((xi1 - xi0) * 0.2).coerceAtLeast(r * 4.0)
                ex.addPolyline(listOf(xi0 to yW, xi0 to tb, xi0 + pw to tb), "DIMENSIONS", closed = true)
                if (basePressureKpa > 0.0) ex.addText(xi0 + r * 1.5, tb + r * 1.2, "P AT BASE = ${"%.1f".format(basePressureKpa)} kN/m2", r * 0.9, "TEXT")
            }
            // Wall-base construction joint: the water-stop position is marked at the joint level on both walls.
            ex.addLine2D(x0 - r * 0.8, tb, x0 + t + r * 0.8, tb, "DIMENSIONS")
            ex.addLine2D(x1 - t - r * 0.8, tb, x1 + r * 0.8, tb, "DIMENSIONS")
            ex.addText(x0 + t + r * 1.5, tb - r * 1.6, "WATER-STOP AT WALL-BASE JOINT", r * 0.8, "TEXT")
            // The lap the engine computed, drawn up from the joint on both wall bars. This drawing never derives a lap
            // of its own: when the result records no length it draws none and the notes say why.
            val lapLabel = TankJointDetail.lapText(bondLengths)
            val lapTop = TankJointDetail.lapTopMm(tb, bondLengths)
            if (showBars && wallPlaceable && lapLabel != null && lapTop != null) {
                val yLap = minOf(lapTop, totalH - c)
                val dx = barDiaMm * 0.9
                ex.addLine2D(xl + dx, tb + c, xl + dx, yLap, "REBAR")
                ex.addLine2D(xr - dx, tb + c, xr - dx, yLap, "REBAR")
                ex.addDimensionV(tb, yLap, x0 - dim * 3.6, lapLabel, offset = dim)
            }
        }

        val panelW = maxOf(1800.0, (x1 - x0) * 0.6)
        val panelLeft = x1 + r * 8.0
        if (showBars) barShapesPanel(ex, panelLeft, totalH, panelW, totalH, shapes, "BAR SHAPES (PER 1 m RUN OF WALL)")
        val sheetW = if (showBars) panelLeft + panelW - x0 else (x1 - x0) + dim * 8.0
        ex.notes(
            title, sheetW, totalH,
            "WALL ${fmt(t)} BASE ${fmt(tb)} mm",
            "",
            TankSheetBarNotes.lines(nWall, barDiaMm, barSpacingMm, wallHDiaMm, wallHSpacingMm, c, wallPlaceable) + listOf(
                TankJointDetail.lapText(bondLengths)?.let {
                    "WALL-BASE JOINT: $it DRAWN ON THE WALL BARS. EVERY OTHER BAR IS STRAIGHT, WITH BENDS BY THE DETAILER."
                } ?: TankJointDetail.NO_LAP_NOTE
            ) + (if (baseBars != null && baseBars.countPerM > 0) listOf(
                "BASE STEEL IS TWO-WAY. THIS SECTION CUTS ONE DIRECTION ONLY; THE SECOND DIRECTION IS IN THE BAR SCHEDULE (SHAPE 2), SAME BAR AND SPACING, AT THE SAME COVER."
            ) else emptyList()) + codeRefs + warningLines(warnings),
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
    /**
     * The wall opening's detail as a sheet of its own: the elevation and Section A-A, dimensioned.
     *
     * The page draws this with Compose and has no way to hand it to anyone, so nothing leaves it but pixels. Every
     * dimension comes from a value the caller has - nothing here derives a missing one: an opening offset that was not
     * entered is drawn centred and the sheet says so, rather than being left blank or filled with a round number.
     *
     * What the sheet does not draw is named on it, per item. A partial sheet that stays silent reads as a complete
     * detail, which is the failure this row exists to close.
     */
    fun wallOpeningElevationSheet(
        title: String,
        wallLengthMm: Double,
        wallHeightMm: Double,
        wallThicknessMm: Double,
        openingWidthMm: Double,
        openingHeightMm: Double,
        openingFromBaseMm: Double,
        /** Distance from the left end of the wall to the opening; null when the user did not enter one. */
        openingOffsetLeftMm: Double?,
        coverMm: Double,
        code: String
    ): DxfDrawable = DxfDrawable { ex ->
        val r = (wallLengthMm / 55.0).coerceIn(20.0, 120.0)
        val dim = r * 2.2
        val fmt = { v: Double -> "%.0f".format(v) }

        ex.addPolyline(
            listOf(0.0 to 0.0, wallLengthMm to 0.0, wallLengthMm to wallHeightMm, 0.0 to wallHeightMm),
            "WALL", closed = true
        )
        val ox = openingOffsetLeftMm ?: ((wallLengthMm - openingWidthMm) / 2.0)
        val oy = openingFromBaseMm
        val openTop = oy + openingHeightMm
        ex.addPolyline(
            listOf(ox to oy, (ox + openingWidthMm) to oy, (ox + openingWidthMm) to openTop, ox to openTop),
            "OPENING", closed = true
        )

        ex.addDimensionH(0.0, wallLengthMm, -dim, fmt(wallLengthMm), offset = dim)
        ex.addDimensionV(0.0, wallHeightMm, -dim, fmt(wallHeightMm), offset = dim)
        ex.addDimensionH(ox, ox + openingWidthMm, openTop + dim * 0.6, fmt(openingWidthMm), offset = dim * 0.6)
        ex.addDimensionV(oy, openTop, (ox + openingWidthMm) + dim * 0.6, fmt(openingHeightMm), offset = dim * 0.6)
        ex.addDimensionV(0.0, oy, ox - dim * 0.6, fmt(openingFromBaseMm), offset = dim * 0.6)
        ex.addDimensionH(0.0, ox, wallHeightMm + dim, fmt(ox), offset = dim)

        // At the paper's body height, not r * 1.4: the title's printed size followed the WALL's length, so a 3 m wall
        // and a 15 m wall printed at different sizes on the same page, and at 1:100 a 5 m wall's title came out 1.3 mm
        // against the 2.0 mm this exporter floors dimensions at. Queued here, written once the sheet has a denominator.
        ex.addPaperText(0.0, wallHeightMm + dim * 3.2, "ELEVATION")

        // Section A-A: the wall at its thickness, the opening void through it, and the strip of wall that stays above
        // the opening - the difference between two entered heights, not the lintel the engine designs.
        val sx = wallLengthMm + dim * 5.0
        ex.addPolyline(
            listOf(sx to 0.0, (sx + wallThicknessMm) to 0.0, (sx + wallThicknessMm) to wallHeightMm, sx to wallHeightMm),
            "WALL", closed = true
        )
        ex.addPolyline(
            listOf(
                sx to oy, (sx + wallThicknessMm) to oy,
                (sx + wallThicknessMm) to openTop, sx to openTop
            ),
            "OPENING", closed = true
        )
        ex.addDimensionH(sx, sx + wallThicknessMm, -dim, fmt(wallThicknessMm), offset = dim)
        val wallAbove = wallHeightMm - openTop
        if (wallAbove > 0.0) {
            ex.addDimensionV(openTop, wallHeightMm, (sx + wallThicknessMm) + dim * 0.6, fmt(wallAbove), offset = dim * 0.6)
        }
        ex.addPaperText(sx, wallHeightMm + dim * 3.2, "SECTION A-A")

        // The sheet's own door: paper, a stated scale, a title block and the notes, instead of free text on an unstated
        // page. This builder drew its title, its code line and its two "NOT ON THIS SHEET" lines as addText at r * 0.9 -
        // a fraction of the wall - and drew no border and no title block at all, so nothing measured the page and the
        // strings printed at whatever the PDF's own page did with them. The door measures the drawing it is given,
        // chooses a standard denominator, and sets every string it prints at the paper's body size.
        //
        // The drawing's own geometry keeps its r-based sizes in this commit: only the strings move onto the door. If
        // that turns out to change the drawing's proportions against the paper, that is a decision for its own change.
        ex.a4Notes(
            title, sx + wallThicknessMm, wallHeightMm,
            "CODE: $code. WALL THICKNESS bw = ${fmt(wallThicknessMm)} mm. COVER = ${fmt(coverMm)} mm.",
            "",
            listOf(
                if (openingOffsetLeftMm == null) "OPENING OFFSET NOT ENTERED: DRAWN CENTRED." else "",
                "NOT ON THIS SHEET: RESULT BLOCK.",
                "NOT ON THIS SHEET: LINTEL BARS, LINTEL STIRRUPS, OPENING TRIM, WALL VERTICAL MESH, WALL HORIZONTAL MESH."
            ),
            topGap = dim * 4.0, schedule = emptyList()
        )
    }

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
        /** Steel yield in MPa; with [fcuMpa] and a code that has a lap rule the schedule splits bars over the 12 m stock (ECP and SBC, each with its own lap). */
        fyMpa: Double,
        /** Cube strength fcu in MPa (ECP pages). */
        fcuMpa: Double,
        /** Selected design code: ECP and SBC split a bar over the 12 m stock with their own lap rule and bar-size limit, ACI states the bar on its row. */
        code: String,
        /**
         * The engine's refusal for a top row it could not place, or null when the row is placed. A refused row is not
         * drawn (no top line, no mark 5, no shape) and the sheet says so in its notes: a sheet that silently omits a
         * bar reads as a beam that needs none, which is the opposite of what the engine decided.
         */
        topRefusalNote: String? = null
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
        ex.addViewTitle(0.0, planCy + maxW / 2.0 + th * 2.5, "PLAN", th * 1.2, "TEXT")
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
        ex.addViewTitle(x1, dBeam + th * 2.0, "STRAP LONGITUDINAL SECTION", th * 1.1, "TEXT")
        ex.rect(x1, 0.0, distanceMm, dBeam, "BEAMS")
        val yTop = dBeam - c - topDiaMm / 2.0
        val yBot = c + bottomDiaMm / 2.0
        // No top line for a row that is not issued: a line here drew a bar the engine had refused to place.
        if (topBars > 0) ex.addLine2D(x1 + c, yTop, x2 - c, yTop, "REBAR_TOP")
        ex.addLine2D(x1 + c, yBot, x2 - c, yBot, "REBAR")
        if (stirrupSpacingMm > 0.0) {
            var sx = x1 + c
            while (sx <= x2 - c) { ex.vLine(sx, c, dBeam - c, "STIRRUPS"); sx += stirrupSpacingMm }
        }
        ex.addDimensionV(0.0, dBeam, x1 - th * 3.0, fmt(dBeam), offset = th * 3.0)

        // STRAP CROSS-SECTION x3
        val csx = planRight + th * 10.0
        ex.addViewTitle(csx, dBeam * k + th * 2.0, "STRAP SECTION (x3)", th * 1.1, "TEXT")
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
        // Every code goes through the same entry: ECP and SBC split to the 12 m stock with their own lap rules and
        // their own bar-size limits, ACI states the bar instead of inventing a splice.
        fun pad(markX: String, markY: String, p: StrapPad) {
            if (p.bars < 1) return
            val lx = p.lengthMm - 2 * c
            val ly = p.widthMm - 2 * c
            val wx = Detailing.stockWire(code, markX, lx, p.diaMm, fyMpa, fcuMpa, 0.0, false)
            val wy = Detailing.stockWire(code, markY, ly, p.diaMm, fyMpa, fcuMpa, 0.0, false)
            shapes += BarShape(markX, listOf(0.0 to 0.0, lx to 0.0), p.diaMm, p.spacingMm, p.bars, cutMm = wx.first?.totalCutMm ?: lx, stock = wx.first, basis = listOfNotNull(wx.second))
            shapes += BarShape(markY, listOf(0.0 to 0.0, ly to 0.0), p.diaMm, p.spacingMm, p.bars, cutMm = wy.first?.totalCutMm ?: ly, stock = wy.first, basis = listOfNotNull(wy.second))
        }
        pad("1", "2", pad1)
        pad("3", "4", pad2)
        val lb = distanceMm - 2 * c
        val wire5 = Detailing.stockWire(code, "5", lb, topDiaMm, fyMpa, fcuMpa, 0.0, false)
        val wire6 = Detailing.stockWire(code, "6", lb, bottomDiaMm, fyMpa, fcuMpa, 0.0, false)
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
        barShapesPanel(ex, panelLeft, sheetH, panelW, sheetH, shapes, "BAR SHAPES", includeTable = false)
        // Anchorage of the pad bars, from the column face to the bar end less cover, in the direction the bar runs. Pad 1
        // is flush with the property line, so the property-line side has no length at all and the note says so instead of
        // printing a number; the far side is checked normally. Pad 2 is centred on its column, so both sides are equal and
        // the governing direction is the smaller of the two.
        val padBars = ArrayList<FootingDevelopmentNote.Bar>()
        if (pad1.bars > 0) {
            padBars += FootingDevelopmentNote.Bar("pad 1 at the property line", pad1.diaMm, 0.0 - c)
            padBars += FootingDevelopmentNote.Bar(
                "pad 1 away from the property line", pad1.diaMm,
                minOf(pad1.lengthMm - c - col1DepthMm, pad1.widthMm / 2.0 - col1WidthMm / 2.0 - c)
            )
        }
        if (pad2.bars > 0) {
            padBars += FootingDevelopmentNote.Bar(
                "pad 2", pad2.diaMm,
                minOf(pad2.lengthMm / 2.0 - col2DepthMm / 2.0 - c, pad2.widthMm / 2.0 - col2WidthMm / 2.0 - c)
            )
        }
        // Marks 5 and 6 anchor into the columns, not into the pads. The bar is drawn from c past column 1's centre to c
        // short of column 2's centre, so the length it has past either column face is half that column's depth less the
        // cover, and the shallower column governs both marks. These two were the only bars on the sheet with no verdict:
        // the line said "no anchorage drawn: detailer", which is true of the drawing and says nothing about whether the
        // bar can develop, and they are the bars the strap beam itself carries.
        val strapBarAnchorageMm = minOf(col1DepthMm, col2DepthMm) / 2.0 - c
        val strapBars = ArrayList<FootingDevelopmentNote.Bar>()
        if (topBars > 0) strapBars += FootingDevelopmentNote.Bar("5", topDiaMm, strapBarAnchorageMm)
        if (bottomBars > 0) strapBars += FootingDevelopmentNote.Bar("6", bottomDiaMm, strapBarAnchorageMm)
        // A bar longer than the 12 m stock is split with the code's lap, and every lap on this sheet is computed from the
        // strengths the design record carries. A record that carries none - one saved before the result stamped them, or
        // one built by hand - cannot form a splice, and the sheet says that rather than leaving the row unsplit and silent,
        // which a detailer would read as a bar that needs no splice.
        val longestBarMm = maxOf(pad1.lengthMm, pad1.widthMm, pad2.lengthMm, pad2.widthMm, distanceMm) - 2.0 * c
        val noStrengthLapNote: String? = if ((fyMpa <= 0.0 || fcuMpa <= 0.0) && longestBarMm > Detailing.STOCK_MM)
            "LAP NOT COMPUTED: NO STRENGTH ON THIS RECORD. A bar here is longer than the " + fmt(Detailing.STOCK_MM) +
                " mm stock and this design record carries no " +
                (if (fyMpa <= 0.0 && fcuMpa <= 0.0) "steel or concrete strength" else if (fyMpa <= 0.0) "steel strength" else "concrete strength") +
                ", so no splice length is formed. The detailer provides the splice."
        else null
        ex.a4Notes(
            title, panelLeft + panelW, sheetH,
            "STRAP FOOTING",
            "",
            listOf(
                "COVER ${fmt(c)} mm AS USED IN THE CALC (CODE COVER NOT VERIFIED).",
                "PAD BARS: ${pad1.bars} EACH WAY IN PAD 1, ${pad2.bars} EACH WAY IN PAD 2, STRAIGHT BETWEEN COVERS.",
                "STRAP BARS (MARKS 5 AND 6) RUN THE COLUMN SPACING AND ARE DRAWN STRAIGHT, ENDING AT HALF THE COLUMN " +
                    "DEPTH LESS THE COVER PAST EACH COLUMN FACE: NO HOOK OR BEND IS DRAWN, AND THE ANCHORAGE BELOW IS " +
                    "THE CHECK ON THE LENGTH DRAWN."
            ) + FootingDevelopmentNote.notes(code, fyMpa, fcuMpa, padBars + strapBars) + listOfNotNull(noStrengthLapNote) + (if (topRefusalNote.isNullOrBlank()) emptyList() else listOf(
                "TOP MAT NOT PLACED - REFUSED BY THE BAR PLACEMENT CHECK: " + topRefusalNote
            )),
            topGap = th * 4.0, schedule = shapes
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

    /**
     * A steel member's sheet, drawn as the shape the member is.
     *
     * Every steel export used to call [steelISection], so a channel, angle, tube or tee was drawn as an I on a file
     * that carried the member's real name and capacities: the drawing was the wrong member and nothing on the sheet
     * said so. The shape is decided by [steelSheetShapeOf] and there is no fallback - a section with no shape returns
     * null here, and the page refuses the export and names it, because a fallback is how this defect survived.
     */
    fun steelSheet(
        title: String,
        section: com.civileg.app.domain.entities.SteelSectionType,
        summaryLines: List<String> = emptyList(),
        warnings: List<String> = emptyList()
    ): DxfDrawable? = when (steelSheetShapeOf(section)) {
        null -> null
        SteelSheetShape.I -> steelISection(
            title = title,
            heightMm = (section as com.civileg.app.domain.entities.SteelSectionType.ISection).h,
            widthMm = section.bf,
            webThicknessMm = section.tw,
            flangeThicknessMm = section.tf,
            summaryLines = summaryLines,
            warnings = warnings
        )
        SteelSheetShape.CHANNEL -> steelChannel(title, section as com.civileg.app.domain.entities.SteelSectionType.CSection, summaryLines, warnings)
        SteelSheetShape.ANGLE -> steelAngle(title, section as com.civileg.app.domain.entities.SteelSectionType.LSection, summaryLines, warnings)
        SteelSheetShape.TUBE_ROUND -> steelTubeRound(title, section, summaryLines, warnings)
        SteelSheetShape.TUBE_RECT -> steelTubeRect(title, section as com.civileg.app.domain.entities.SteelSectionType.RHS, summaryLines, warnings)
        SteelSheetShape.TEE -> steelTee(title, section as com.civileg.app.domain.entities.SteelSectionType.TSection, summaryLines, warnings)
        SteelSheetShape.PLATE_GIRDER -> steelPlateGirder(title, section as com.civileg.app.domain.entities.SteelSectionType.PlateGirder, summaryLines, warnings)
    }

    /** Channel: web down one side, two flanges turned the same way. */
    private fun steelChannel(
        title: String,
        s: com.civileg.app.domain.entities.SteelSectionType.CSection,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val canvasW = maxOf(s.bf, s.h * 2.6)
        ex.sheetFrame(canvasW, s.h)
        ex.rect(0.0, 0.0, s.tw, s.h, "COLUMNS")
        ex.rect(0.0, 0.0, s.bf, s.tf, "COLUMNS")
        ex.rect(0.0, s.h - s.tf, s.bf, s.tf, "COLUMNS")
        dimensionOutline(ex, s.bf, s.h)
        ex.notes(
            title, canvasW, s.h,
            "h=${fmt(s.h)} bf=${fmt(s.bf)} mm", "tw=${fmt(s.tw)} tf=${fmt(s.tf)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Equal or unequal angle: two legs, the thickness on the outside of the corner. */
    private fun steelAngle(
        title: String,
        s: com.civileg.app.domain.entities.SteelSectionType.LSection,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val canvasW = maxOf(s.legA, s.legB) * 2.0
        val canvasH = maxOf(s.legA, s.legB)
        ex.sheetFrame(canvasW, canvasH)
        ex.rect(0.0, 0.0, s.legA, s.thickness, "COLUMNS")
        ex.rect(0.0, 0.0, s.thickness, s.legB, "COLUMNS")
        dimensionOutline(ex, s.legA, s.legB)
        ex.notes(
            title, canvasW, canvasH,
            "legA=${fmt(s.legA)} legB=${fmt(s.legB)} mm", "t=${fmt(s.thickness)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Circular hollow section or pipe: outside diameter and the wall inside it. */
    private fun steelTubeRound(
        title: String,
        section: com.civileg.app.domain.entities.SteelSectionType,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val outer = when (section) {
            is com.civileg.app.domain.entities.SteelSectionType.CHS -> section.outerDiameter
            is com.civileg.app.domain.entities.SteelSectionType.Pipe -> section.outerDiameter
            else -> 0.0
        }
        val wall = when (section) {
            is com.civileg.app.domain.entities.SteelSectionType.CHS -> section.thickness
            is com.civileg.app.domain.entities.SteelSectionType.Pipe -> section.wallThickness
            else -> 0.0
        }
        val r = outer / 2.0
        val canvasW = outer * 2.6
        ex.sheetFrame(canvasW, outer)
        ex.addCircle(r, r, r, "COLUMNS")
        ex.addCircle(r, r, (r - wall).coerceAtLeast(1.0), "COLUMNS")
        dimensionOutline(ex, outer, outer)
        ex.notes(
            title, canvasW, outer,
            "OD=${fmt(outer)} mm", "wall t=${fmt(wall)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Rectangular or square hollow section: outside rectangle and the wall inside it. */
    private fun steelTubeRect(
        title: String,
        s: com.civileg.app.domain.entities.SteelSectionType.RHS,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val h = s.height
        val b = s.width
        val canvasW = maxOf(b, h * 2.6)
        ex.sheetFrame(canvasW, h)
        ex.rect(0.0, 0.0, b, h, "COLUMNS")
        ex.rect(s.thickness, s.thickness, (b - 2 * s.thickness).coerceAtLeast(1.0), (h - 2 * s.thickness).coerceAtLeast(1.0), "COLUMNS")
        dimensionOutline(ex, b, h)
        ex.notes(
            title, canvasW, h,
            "h=${fmt(h)} b=${fmt(b)} mm", "wall t=${fmt(s.thickness)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Tee: flange at the top, web hanging from its middle. */
    private fun steelTee(
        title: String,
        s: com.civileg.app.domain.entities.SteelSectionType.TSection,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val h = s.webDepth
        val bf = s.flangeWidth
        val canvasW = maxOf(bf, h * 2.6)
        ex.sheetFrame(canvasW, h)
        ex.rect(0.0, h - s.flangeThickness, bf, s.flangeThickness, "COLUMNS")
        ex.rect((bf - s.webThickness) / 2.0, 0.0, s.webThickness, h - s.flangeThickness, "COLUMNS")
        dimensionOutline(ex, bf, h)
        ex.notes(
            title, canvasW, h,
            "d=${fmt(h)} bf=${fmt(bf)} mm", "tw=${fmt(s.webThickness)} tf=${fmt(s.flangeThickness)} mm",
            summaryLines + warningLines(warnings)
        )
    }

    /** Plate girder: asymmetric flanges, the web between them, and the stiffener positions when one is given. */
    private fun steelPlateGirder(
        title: String,
        s: com.civileg.app.domain.entities.SteelSectionType.PlateGirder,
        summaryLines: List<String>,
        warnings: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val b = maxOf(s.bfTop, s.bfBot)
        val canvasW = maxOf(b, s.h * 2.6)
        ex.sheetFrame(canvasW, s.h)
        ex.rect(0.0, 0.0, s.bfBot, s.tfBot, "COLUMNS")
        ex.rect(0.0, s.h - s.tfTop, s.bfTop, s.tfTop, "COLUMNS")
        ex.rect((b - s.tw) / 2.0, s.tfBot, s.tw, s.h - s.tfBot - s.tfTop, "COLUMNS")
        if (s.stiffenerSpacing > 0.0) {
            var x = s.stiffenerSpacing
            while (x < s.h) {
                ex.addLine2D((b - s.tw) / 2.0, s.tfBot + x, (b + s.tw) / 2.0, s.tfBot + x, "STIRRUPS")
                x += s.stiffenerSpacing
            }
        }
        dimensionOutline(ex, b, s.h)
        ex.notes(
            title, canvasW, s.h,
            "h=${fmt(s.h)} bf top=${fmt(s.bfTop)} bot=${fmt(s.bfBot)} mm",
            "tw=${fmt(s.tw)} tf top=${fmt(s.tfTop)} bot=${fmt(s.tfBot)} mm" +
                if (s.stiffenerSpacing > 0.0) " stiffeners @ ${fmt(s.stiffenerSpacing)} mm" else "",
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

    /**
     * The closed ring tie of a circular column: a polyline around the bar centreline at the tie's diameter, with one 135
     * degree hook tail at the start. The ring has no corners, so there is no corner set to label and nothing to
     * straighten: the panel draws the ring, and the cut length beside it comes from
     * [Detailing.stirrupCutCircular], which is the circumference plus the two hooks.
     */
    fun closedRingPath(innerDiameterMm: Double, hook: Double, segments: Int = 36): List<Pair<Double, Double>> {
        val r = innerDiameterMm / 2.0
        val ring = (0..segments).map { i ->
            val a = 2.0 * Math.PI * i / segments
            (r + r * kotlin.math.cos(a)) to (r + r * kotlin.math.sin(a))
        }
        val t = hook * 0.7071
        return listOf(ring.first().first - t to ring.first().second + t) + ring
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
     * Bar detailing values and cutting lengths. Hook constants are SBC 304-CR-2018 (Chapter 25); the flexural
     * bend comes from HookGeometry (ECP 203 Table 4-7).
     * Lap splices: SBC path needs cylinder f'c; the ECP path works from cube fcu directly. ECP 203-2025:
     * development length lb per clause 4-2-5-4-1 (Eq. 4-66/4-67 with Tables 4-7, 4-8 and 4-9), delegated to
     * RcDevelopmentLength.ecpTension, the single ECP implementation; lap = 1.3 x lb per clause 4-2-5-4-1
     * (verified on the code scan, printed eq. 4-57/4-58).
     * PRELIMINARY: the fabricator confirms bend allowances.
     */
    object Detailing {
        // 12 m commercial stock bar length, the project owner's rule (Dec 3); not a code value. One home:
        // SlabBarDetailing's schedules cut at the same number, so the lap drawn here is the lap the schedule prices.
        const val STOCK_MM = com.civileg.app.domain.calculations.detailing.StockLength.DEFAULT_MM
        /**
         * Minimum inside bend diameter for a main bar: D in ECP 203-2025 clause 4-2-5-1 and the footnote to its
         * Table 4-7 - 4 db for plain steel 240, 6 db for 6 < db <= 25 and 8 db for db >= 25. The office's workbook
         * states the same row from the other end, a centreline radius of 3.5 db below 25 mm and 4.5 db above, so a
         * centreline diameter of 7 db and 9 db; take the bar's own diameter out of the centreline and the two
         * notations are the same bar, 6 db and 8 db of former. Only where the print states it was ever in doubt.
         *
         * [fyMpa] is the steel the bar is made of. A call site that knows the grade should pass it, because a plain
         * 240 bar is allowed the tighter 4 db bend: giving it the ribbed 6 db is stricter than the code, which is
         * a choice, and this is where it is stated rather than left silent.
         *
         * No call site passes a grade today, so the 4 db row is available and unused: that is a gap to close, not
         * a decision to keep. Closing it means deciding, per call site, whether the element's steel is known
         * there - the app designs one grade per element and prints it on the sheet, so most of them can. Above 36 mm the app keeps 10 db: SBC 304-CR-2018
         * Table 25.3.1 gives 10 db for Dia 45 and Dia 60 and has no row between Dia 36 and Dia 45, so 40 and 43 mm
         * keep the stricter 10 db rather than a row the table does not carry.
         *
         * The rows and the 25 mm boundary now live in HookGeometry, which is the one place the app reads them from:
         * the print overlaps at exactly 25 mm (the middle row's upper bound and the third row's lower bound both
         * include it), all three rows are minimums, so the greater governs and 25 mm bends at 8 db.
         */
        fun mainBendDia(db: Double, fyMpa: Double? = null) =
            com.civileg.app.domain.calculations.detailing.HookGeometry.bendDiaMm(db, fyMpa)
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
        /**
         * Cutting length of a circular column's closed ring tie, mm: the developed length around the bar centreline,
         * pi (D - 2c - db), plus the two 135 degree hooks with their arcs. A ring has no corners, so the rectangular
         * stirrup's corner correction has no counterpart here and is not applied - the ring is one continuous bend.
         */
        fun stirrupCutCircular(innerDiameterMm: Double, db: Double): Double {
            val rc = stirrupBendDia(db) / 2.0 + db / 2.0
            val per = Math.PI * (innerDiameterMm - db)
            val hook = 2.0 * ((135.0 / 180.0) * Math.PI * rc + stirrupExt(db))
            return kotlin.math.ceil((per + hook) / 10.0) * 10.0
        }

        /**
         * Cutting length of a closed tie whose centreline is the polygon [centrelineMm], for a bar of diameter [db].
         *
         * The same physics [stirrupCut] applies to a rectangle, written for any corner angle instead of four right
         * angles: the centreline path, less what each bend eats (two straight tangents replaced by one arc) and plus the
         * arc itself, plus the two 135 degree hooks. A tie around a T has six convex corners and two re-entrant ones, and
         * an L five and one - the bend at a re-entrant corner turns the other way, and this reads the sign of each turn
         * rather than assuming every corner is square.
         *
         * Rounded up to the next 10 mm, as [stirrupCut] is, so the schedule and the cutting list agree.
         */
        fun tieCutPolygon(centrelineMm: List<Pair<Double, Double>>, db: Double): Double {
            val n = centrelineMm.size
            require(n >= 3) { "a tie needs at least three centreline vertices, not $n" }
            val rc = stirrupBendDia(db) / 2.0 + db / 2.0
            var path = 0.0
            for (i in 0 until n) {
                val a = centrelineMm[i]
                val b = centrelineMm[(i + 1) % n]
                path += kotlin.math.hypot(b.first - a.first, b.second - a.second)
            }
            var bends = 0.0
            for (i in 0 until n) {
                val prev = centrelineMm[(i - 1 + n) % n]
                val here = centrelineMm[i]
                val next = centrelineMm[(i + 1) % n]
                val inX = here.first - prev.first; val inY = here.second - prev.second
                val outX = next.first - here.first; val outY = next.second - here.second
                val inLen = kotlin.math.hypot(inX, inY); val outLen = kotlin.math.hypot(outX, outY)
                if (inLen <= 0.0 || outLen <= 0.0) continue
                val cross = (inX * outY - inY * outX) / (inLen * outLen)
                val dot = (inX * outX + inY * outY) / (inLen * outLen)
                // The turn, unsigned: a bend of a given angle costs the same whichever way it turns.
                val turn = kotlin.math.abs(kotlin.math.atan2(cross, dot))
                require(turn < Math.PI - 1e-6) {
                    "the tie folds back on itself at vertex $i (turn ${Math.toDegrees(turn)} degrees), which is not a bend"
                }
                if (turn > 1e-9) bends += 2.0 * rc * kotlin.math.tan(turn / 2.0) - rc * turn
            }
            val hook = 2.0 * ((135.0 / 180.0) * Math.PI * rc + stirrupExt(db))
            return kotlin.math.ceil((path - bends + hook) / 10.0) * 10.0
        }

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
         * prints instead. A null pair for any other code, missing strengths, or a bar that fits the stock. A bar
         * over [MAX_LAP_DIA_MM] longer than the stock may not be lap spliced (ECP 203-2025 4-2-5-4-1): no split
         * is computed and the warning sends the fabricator to welded or mechanical splices.
         */
        fun ecpStockWire(code: String, mark: String, requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, top: Boolean): Pair<StockSplit?, String?> {
            if (code != "ECP" || fyMpa <= 0.0 || fcuMpa <= 0.0 || requiredMm <= STOCK_MM) return null to null
            if (db > MAX_LAP_DIA_MM) {
                return null to ("MARK " + mark + " Ø" + Math.round(db) + ": BAR " + Math.round(requiredMm) + " mm LONGER THAN THE 12 m STOCK; LAP SPLICES NOT PERMITTED OVER Ø" + Math.round(MAX_LAP_DIA_MM) + " (ECP 203 4-2-5-4-1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
            }
            return stockSplit(requiredMm, db, fyMpa, fcuMpa, 0.0, top) to null
        }

        /** Largest bar diameter that may be lap spliced, SBC 304-CR-2018 25.5.1.1: bars larger than Dia 36 take welded or mechanical splices. Separate from [MAX_LAP_DIA_MM] because the two codes set different limits. */
        const val MAX_LAP_DIA_SBC_MM = 36.0

        /** Cube-to-cylinder conversion the app uses when a page holds only fcu: f'c = 0.8 fcu. A convention, not a clause, so [stockWire] prints it with the row. */
        const val FC_FROM_FCU = 0.8

        /**
         * SBC Class B tension lap, SBC 304-CR-2018 25.5.2.1 with Table 25.5.2.1: the greater of 1.3 ld and 300 mm.
         * Class B is the class because a stock split puts every splice of the bar at one section, so 100 per cent of
         * the bars are spliced within the required lap length. ld is 25.4.2.1(a) by Table 25.4.2.2, which is [ld].
         */
        fun lapSbc(db: Double, fyMpa: Double, fcPrimeMpa: Double, top: Boolean): Double =
            maxOf(1.3 * ld(db, fyMpa, fcPrimeMpa, top), 300.0)

        /**
         * Production wiring of one bar to the 12 m stock, for every code. Returns the split to schedule and the line
         * the sheet prints with the row, or null to null for a bar that fits the stock.
         *  - ECP splits with [lapEcp] and refuses a lap over [MAX_LAP_DIA_MM] (ECP 203-2025 4-2-5-4-1).
         *  - SBC splits with [lapSbc] and refuses a lap over [MAX_LAP_DIA_SBC_MM] (SBC 304-CR-2018 25.5.1.1), and the
         *    row states the class, the clause and the strength the lap was computed from.
         *  - ACI computes nothing: no ACI reference is held in this app, and a splice length is not something to
         *    invent. The row says the bar as drawn is longer than the stock and the splice is left to the detailer.
         */
        fun stockWire(code: String, mark: String, requiredMm: Double, db: Double, fyMpa: Double, fcuMpa: Double, fcPrimeMpa: Double, top: Boolean): Pair<StockSplit?, String?> {
            if (requiredMm <= STOCK_MM || fyMpa <= 0.0) return null to null
            val head = "MARK " + mark + " Ø" + Math.round(db) + ": BAR " + Math.round(requiredMm) + " mm LONGER THAN THE 12 m STOCK; "
            if (code == "ECP") {
                if (fcuMpa <= 0.0) return null to (head + "NO LAP SPLICE IS COMPUTED (no concrete strength on this record)")
                if (db > MAX_LAP_DIA_MM) {
                    return null to (head + "LAP SPLICES NOT PERMITTED OVER Ø" + Math.round(MAX_LAP_DIA_MM) + " (ECP 203 4-2-5-4-1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
                }
                return stockSplit(requiredMm, db, fyMpa, fcuMpa, 0.0, top) to null
            }
            if (code == "SBC") {
                val fcGiven = fcPrimeMpa > 0.0
                val fc = if (fcGiven) fcPrimeMpa else FC_FROM_FCU * fcuMpa
                if (fc <= 0.0) return null to (head + "NO LAP SPLICE IS COMPUTED (no concrete strength on this record)")
                if (db > MAX_LAP_DIA_SBC_MM) {
                    return null to (head + "LAP SPLICES NOT PERMITTED OVER Dia " + Math.round(MAX_LAP_DIA_SBC_MM) + " (SBC 304 25.5.1.1): WELDED OR MECHANICAL SPLICES, SEGMENTATION NOT COMPUTED")
                }
                val split = stockSplit(requiredMm, db, fyMpa, 0.0, fc, top)
                val strength = if (fcGiven) "f'c = " + fmt(fc) + " MPa (the value entered)" else "f'c = 0.8 x " + fmt(fcuMpa) + " = " + fmt(fc) + " MPa (f'c is derived from the fcu = " + fmt(fcuMpa) + " MPa entered, fcu being a cube strength)"
                val rule = "SBC 304 25.5.2.1, Table 25.5.2.1: Class B tension lap = greater of 1.3 ld and 300 mm, the class that applies because a stock split lands every splice at one section (100 per cent spliced); ld by 25.4.2.1(a) from Table 25.4.2.2; " + strength
                return split to rule
            }
            // ACI and any code without a splice rule in hand: the bar is stated, not spliced.
            return null to (head + "NO SPLICE IS COMPUTED ON THIS SHEET: THE BAR AS DRAWN CANNOT BE SUPPLIED IN ONE PIECE, AND THE SPLICE IS LEFT TO THE DETAILER")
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
        /** Compression development length ldc, SBC 304-CR-2018 25.4.9.1 and 25.4.9.2 (psi_r = 1.0 as 25.4.9.3 permits, lambda = 1.0); sqrt(f'c) not above 8.3 MPa (25.4.1.4). */
        fun ldc(db: Double, fyMpa: Double, fcPrimeMpa: Double): Double =
            maxOf(0.24 * fyMpa * db / minOf(kotlin.math.sqrt(fcPrimeMpa), 8.3), 0.043 * fyMpa * db, 200.0)
        /**
         * Compression lap splice ls, SBC 304-CR-2018 25.5.5.1(a). Two rows: 0.071 fy db for fy up to 420 MPa, and
         * for fy above 420 the greater of (0.13 fy - 24) db and 300 mm. Both rows carry the 300 mm floor. The
         * boundary belongs to the low expression: 420 takes 0.071 fy db, so a test at 420 pins the branch direction.
         * The high row is not the low row continued - at 420 they differ (596 mm and 612 mm at db 20) - so an
         * implementation that evaluates one expression at every grade is wrong on both sides of the boundary.
         * Every caller that prints a compression lap prints this number: the footing sheet, the footing card and
         * the column sheet.
         */
        fun lsc(db: Double, fyMpa: Double): Double =
            maxOf(if (fyMpa <= 420.0) 0.071 * fyMpa * db else (0.13 * fyMpa - 24.0) * db, 300.0)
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
    /**
     * Draws one bar as it will be bent: the straight legs, with an arc of the bend diameter at every corner between
     * them instead of a square corner.
     *
     * The radius is the inside radius the bend table gives this bar ([Detailing.mainBendDia] / 2), so what is drawn
     * and the cut length the schedule prints come from one table. The legs are trimmed back to the arc tangents and
     * [pts] itself is untouched: every cut length is computed from the path by [Detailing.cutLength] and never from
     * what is drawn here, so drawing the arc cannot move a number.
     *
     * [scale] is model millimetres to drawing units - 1.0 on a sheet drawn at model size, the shape panel's own
     * scale for a shape sketch.
     */
    private fun DxfExporter.barWithBends(
        pts: List<Pair<Double, Double>>,
        dbMm: Double,
        scale: Double,
        layer: String
    ) {
        val r = if (dbMm > 0.0) Detailing.mainBendDia(dbMm) / 2.0 * scale else 0.0
        if (pts.size < 3 || r <= 1e-9) { addPolyline(pts, layer, closed = false); return }
        val startAt = ArrayList(pts)
        val endAt = ArrayList(pts)
        val arcs = ArrayList<DoubleArray>(pts.size)
        for (i in 1 until pts.size - 1) {
            val v = pts[i]
            val ax = pts[i - 1].first - v.first
            val ay = pts[i - 1].second - v.second
            val bx = pts[i + 1].first - v.first
            val by = pts[i + 1].second - v.second
            val la = kotlin.math.hypot(ax, ay)
            val lb = kotlin.math.hypot(bx, by)
            if (la < 1e-9 || lb < 1e-9) continue
            val u1x = ax / la; val u1y = ay / la       // back along the incoming leg
            val u2x = bx / lb; val u2y = by / lb       // along the outgoing leg
            val phi = kotlin.math.acos((u1x * u2x + u1y * u2y).coerceIn(-1.0, 1.0))
            if (phi < 1e-6 || kotlin.math.PI - phi < 1e-6) continue   // straight through: no bend to draw
            val half = phi / 2.0
            // Tangent length for the inside radius, capped at half a leg so two bends on a short leg cannot overlap.
            val tangent = minOf(r / kotlin.math.tan(half), minOf(la, lb) * 0.5)
            if (tangent <= 1e-9) continue
            val re = tangent * kotlin.math.tan(half)
            val t1x = v.first + u1x * tangent; val t1y = v.second + u1y * tangent
            val t2x = v.first + u2x * tangent; val t2y = v.second + u2y * tangent
            val bxv = u1x + u2x; val byv = u1y + u2y
            val lbis = kotlin.math.hypot(bxv, byv)
            if (lbis < 1e-9) continue
            val cd = re / kotlin.math.sin(half)
            val cx = v.first + bxv / lbis * cd
            val cy = v.second + byv / lbis * cd
            endAt[i] = t1x to t1y
            startAt[i] = t2x to t2y
            val a1 = Math.toDegrees(kotlin.math.atan2(t1y - cy, t1x - cx))
            val a2 = Math.toDegrees(kotlin.math.atan2(t2y - cy, t2x - cx))
            val ccw = ((a2 - a1) % 360.0 + 360.0) % 360.0
            // An arc is written counter-clockwise, so the shorter sweep is the one that goes round the inside.
            arcs.add(if (ccw <= 180.0) doubleArrayOf(cx, cy, re, a1, a2) else doubleArrayOf(cx, cy, re, a2, a1))
        }
        for (k in 0 until pts.size - 1) {
            val a = startAt[k]
            val b = endAt[k + 1]
            if (kotlin.math.hypot(b.first - a.first, b.second - a.second) > 1e-9) {
                addLine2D(a.first, a.second, b.first, b.second, layer)
            }
        }
        arcs.forEach { addArc(it[0], it[1], it[2], it[3], it[4], layer) }
    }

    fun barShapesPanel(
        ex: DxfExporter, left: Double, top: Double, width: Double, height: Double,
        shapes: List<BarShape>, heading: String, includeTable: Boolean = true,
        /** The layer each shape is drawn on. The default is the app's bottom-bar layer, which is what every sheet but the beam passes. */
        shapeLayer: (BarShape) -> String = { "0_REBAR_BOTTOM" },
        /** The share of the cell's width the shape starts at: the mark circle sits at the cell's left, clear of the shape. */
        shapeInset: Double = 0.13,
        /**
         * The height the panel's own captions and mark numbers print at, in model mm. 0 keeps the panel's own size,
         * which is what every sheet prints today (and which lands at 0.71 to 0.9 mm on paper - the row that says so
         * is where the other sheets get fixed). A caller that knows the paper's body size passes it, and the panel's
         * rows grow to hold the larger text and its mark circles grow with the numbers inside them.
         */
        labelHeightMm: Double = 0.0,
        /**
         * A scheduled panel prints no label on its shapes. A schedule is read by mark, and the row's caption already
         * carries the diameter, the cut length and the count; a label inside the cell collides with the mark in the
         * narrow column the panel has. Off by default: the other sheets keep the labels they print today.
         */
        cutLabelOnly: Boolean = false,
        /** Wrap the heading to the panel width. Off by default: see the note where the heading is written. */
        wrapHeading: Boolean = false,
        /**
         * One line written beside the mark circle, the bar's own size and cut. Empty keeps the panel as it was, so the
         * sheets that do not pass it print exactly what they printed before.
         */
        shapeLabel: (BarShape) -> String = { "" }
    ) {
        if (shapes.isEmpty()) return
        // A schedule is read by mark, so the rows print in mark order whatever order the take-off produced them in.
        val rows = shapes.sortedWith(compareBy<BarShape> { it.mark.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.mark })
        val th = (width / 28.0).coerceIn(22.0, 150.0)
        // The caption and mark size: the panel's own unless the caller passed the sheet's body size.
        val labelH = if (labelHeightMm > 0.0) labelHeightMm else th * 0.55
        val markH = if (labelHeightMm > 0.0) labelHeightMm else th * 0.8
        val markR = if (labelHeightMm > 0.0) labelHeightMm * 0.72 else th * 1.0
        // The heading is a caption too, so it prints at the caller's height when one is given, and it sits inside
        // the frame at that height rather than being placed for the smaller one.
        val headH = if (labelHeightMm > 0.0) labelH else th
        val headY = if (labelHeightMm > 0.0) top - labelH * 1.05 else top - th * 1.2
        // Opt-in: a heading that already fits, or a sheet that prints its heading on one line by its own convention,
        // keeps exactly the string it had. Wrapping splits a caption in the middle of a phrase ("PER 1 m RUN"), which
        // is a regression on every sheet that asserts its own wording, so only the caller that asked for it wraps.
        val headStep = if (labelHeightMm > 0.0) labelH * 1.35 else th * 1.2
        val headLines = if (wrapHeading)
            wrapToWidth(heading, ((width * 0.96) / (headH * 0.62)).toInt().coerceAtLeast(8))
        else listOf(heading)
        headLines.forEachIndexed { i, line -> ex.addText(left, headY - i * headStep, line, headH, "TEXT") }
        // A wrapped heading takes rows off the top of the panel: the body starts below the last line, so a second
        // heading line cannot land on the first row's mark.
        val headExtra = (headLines.size - 1) * headStep
        val rowH = th * 1.7
        val tableH = rowH * (rows.size + 2) + th
        // The frame is the sum of what the ROWS need, not a per-row constant: 6.5 caption heights per row was a guess,
        // and a row whose basis wraps to five lines needs 8.4 of them. Declared after rowH and tableH because it is
        // measured from them.
        val basisMaxChars = if (labelHeightMm > 0.0)
            ((width * 0.92) / (labelH * 0.62)).toInt().coerceAtLeast(12)
        else ((width * 0.92) / (th * 0.55 * 0.62)).toInt().coerceAtLeast(24)
        val basisStep = if (labelHeightMm > 0.0) labelH * 1.35 else th * 0.85
        // Wrapped here, before the frame that has to hold them, and printed from this list in the loop below: a value
        // measured and then not used is how a frame gets sized from a count instead of from its content.
        val rowBasis = rows.map { sh ->
            val raw = sh.basis + listOfNotNull(sh.stock?.takeIf { it.laps > 0 }?.let { sp ->
                "STOCK 12 m: " + sp.segments.joinToString(" + ") { fmt(it) } + " mm, " + sp.laps + " LAP x " + fmt(sp.lapMm) + " mm"
            })
            raw.flatMap { wrapToWidth(it, basisMaxChars) }
        }
        // One row needs every basis line at the pitch it prints at, plus the shape's own floor (th), the gap above it
        // (th * 1.4), the block's bottom margin (th * 0.5) and th of slack for the shape's label.
        // A panel the caller has not sized for captions keeps the cells it had: the rows divide the height the caller
        // passed, equally, and nothing about those sheets changes here.
        val rowNeededH = if (labelHeightMm > 0.0) rowBasis.map { it.size * basisStep + th * 4.2 } else emptyList()
        val cellsH = if (labelHeightMm > 0.0) rowNeededH.sum()
            else (height - th * 2.5 - tableH).coerceAtLeast(rows.size * th * 4.0)
        val bodyTop = (if (labelHeightMm > 0.0) top - labelH * 1.7 else top - th * 2.0) - headExtra
        // The frame is measured the same way the table is now placed: from the panel's top to the schedule's bottom rule.
        // It used to add th * 2.5 for the heading while the heading actually took labelH * 1.7 + headExtra, so on the
        // caption path the frame ended above the table it was supposed to hold.
        val frameH = if (labelHeightMm > 0.0)
            maxOf(height, (top - bodyTop) + cellsH + th * 0.5 + tableH)
        else height
        ex.addPolyline(listOf(left to top, left + width to top, left + width to top - frameH, left to top - frameH), "DIMENSIONS", closed = true)
        // A caption at the sheet's body size is several times the panel's own, and a cell that cannot hold it squeezes
        // the shape it belongs to to nothing. The frame is the height those captions need, and the cells take what is
        // left, so the drawing's extents grow with the panel and the fit measures it as it will print.
        // The table starts half a th below the cells (tTop, further down), so the cells must leave that much room
        // inside the frame. Without it the schedule's bottom rule printed th/2 BELOW the panel's frame: the border cut
        // through the panel's own schedule and the panel read as overflowing its box, which on the tank sheet is a
        // frame whose bottom is the tank's base line. The panel now ends at its frame.
        //
        // This does not fix text that hangs under the lowest LINE: the content bounds are updated by geometry only
        // (DxfExporter.addText registers a string for text-on-text avoidance but never calls updateBounds), so a caption
        // below the last rule is still invisible to anything placed from the drawing's extent, the notes band included.
        // That is its own row.
        // Each row takes the height its own lines need. This used to be cellsH / rows.size, one cell for every row:
        // a row with five wrapped basis lines beside a row with two got the average, so it ran up through the divider
        // above it and the panel printed a DIMENSIONS rule through its own caption - the crossing DxfLayoutLintTest
        // reports on the slab sheet, where the scheduled groups wrap to different numbers of lines. Dividing the total
        // equally is why six changes to the total never moved it.
        var rowTop = bodyTop
        val evenCellH = if (labelHeightMm > 0.0) 0.0 else cellsH / rows.size
        rows.forEachIndexed { i, sh ->
            val cellH = if (labelHeightMm > 0.0) rowNeededH[i] else evenCellH
            val cTop = rowTop
            rowTop -= cellH
            if (i > 0) ex.addLine2D(left, cTop, left + width, cTop, "DIMENSIONS")
            val dp = sh.drawPath ?: sh.path
            val xs = dp.map { it.first }
            val ys = dp.map { it.second }
            val bw = (xs.max() - xs.min()).coerceAtLeast(1.0)
            val bh = (ys.max() - ys.min()).coerceAtLeast(1.0)
            val areaW = width * 0.74
            // The row's basis lines were wrapped and counted before the frame was sized (rowBasis above); here they
            // are only printed, so the frame cannot be measured from one expression and the caption placed by another.
            val basisLines = rowBasis[i]
            val areaH = (cellH - th * 3.2 - basisLines.size * basisStep).coerceAtLeast(th)
            val sc = minOf(areaW / bw, areaH / bh)
            val ox = left + width * shapeInset - xs.min() * sc
            val oy = cTop - th * 1.4 - areaH + (areaH - bh * sc) / 2.0 - ys.min() * sc
            val pts = dp.map { (ox + it.first * sc) to (oy + it.second * sc) }
            ex.barWithBends(pts, sh.diameterMm, sc, shapeLayer(sh))
            // A scheduled panel prints no label on the shape at all: the caption on the mark's own row carries the
            // diameter, the cut length and the count, so the cell holds a shape and a mark and nothing else. A label
            // per segment put two numbers on one line whenever the cell was short (mark 05 printed 3900 and 1900 on
            // top of each other) and showed a mark's hook leg as if it were the bar (mark 01 carried its 192 mm hook leg
            // where every other mark carried its cut length); one label
            // at the shape's centre then collided with the mark itself, because "CUT 4092" is wider than the cell's
            // left column. The caption is the schedule entry and the mark is its key.
            if (!cutLabelOnly) {
                for (k in 0 until sh.path.size - 1) {
                    val (x1, y1) = sh.path[k]
                    val (x2, y2) = sh.path[k + 1]
                    val len = kotlin.math.hypot(x2 - x1, y2 - y1)
                    val mx = (pts[k].first + pts[k + 1].first) / 2.0
                    val my = (pts[k].second + pts[k + 1].second) / 2.0
                    val horizontal = kotlin.math.abs(pts[k + 1].first - pts[k].first) >= kotlin.math.abs(pts[k + 1].second - pts[k].second)
                    if (k in sh.noLabel) continue
                    val lab = sh.labels[k] ?: fmt(len)
                    // Queued, not written: the label prints at the sheet's dimension height, which is only known after
                    // the fit. The cell it has to live in goes with it: a label prints at the sheet's body height where
                    // the cell holds it, at the cell's height where it does not, and the flush refuses anything under the
                    // paper floor.
                    if (horizontal) ex.addShapeLabel(mx, my, lab, 0.0, cellH, heading)
                    else ex.addShapeLabel(mx, my, lab, 90.0, cellH, heading)
                }
            }
            basisLines.forEachIndexed { bi, line ->
                ex.addText(left + width * 0.04, cTop - cellH + th * 0.5 + (basisLines.size - 1 - bi) * basisStep, line, labelH, "TEXT")
            }
            // The bar's size and cut at the shape, where a reader looks for them, rather than only in the table: the
            // circle names the mark and the line beside it says which bar that mark is. It prints at the caption height,
            // like every other line in the row, so the bar's size reads at the paper's body size on the sheet; its
            // position comes from the panel's geometry (th), which is what puts it beside the circle.
            val shapeLine = shapeLabel(sh)
            if (shapeLine.isNotBlank()) {
                ex.addText(left + th * 3.0, cTop - th * 1.6 - markH * 0.35, shapeLine, labelH, "TEXT")
            }
            // Mark number only, in a circle at the cell's left. The circle is sized from the number it holds: a mark
            // that prints at the sheet's body size does not fit a circle drawn for a smaller one.
            ex.addCircle(left + th * 1.6, cTop - th * 1.6, markR, "TEXT")
            // The mark number prints at the body height, not at 0.7 of the heading: it is read with the shape it
            // names, and at th * 0.7 it printed at 1.75 mm on paper at 1:50 while the cell around it printed at 2.27.
            ex.addText(left + th * 1.6 - markH * 0.31 * sh.mark.length, cTop - th * 1.6 - markH * 0.35, sh.mark, markH, "TEXT")
        }
        if (!includeTable) return
        // Bar schedule table under the shapes, measured from where the cells actually start and not from the panel's top.
        //
        // The cells begin at bodyTop, which is top - labelH * 1.7 - headExtra when the caller passes a caption height and
        // top - th * 2.0 when it does not. The table used to start at top - th * 2.0 - cellsH - th * 0.5 whatever the
        // captions were, so on a sheet that passes labelHeightMm the table's top sat 1.7 labelH + headExtra - 2.5 th
        // ABOVE the bottom of the last cell: at the footing's body size against a panel's own th that is most of a cell,
        // and the schedule's header and its TOTAL row printed through the captions of the row above - the '1' of the
        // total on the word TOTAL, a header on its value. The beam, which passes no caption height, cannot show it, and
        // that is why the beam's pairs in the same artifact are the two-pass phantoms and the footing's is not.
        //
        // With labelHeightMm = 0 bodyTop is top - th * 2.0, so this is the same number the line always computed and no
        // sheet that does not pass a caption height moves by so much as a millimetre.
        val tTop = bodyTop - cellsH - th * 0.5
        val (heads, rowsText, totalText) = scheduleRows(rows)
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

    private data class ScheduleRows(val headers: List<String>, val values: List<List<String>>, val total: String)

    private fun scheduleRows(rows: List<BarShape>, weightDecimals: Int = 1): ScheduleRows {
        // The headers set each column's width on a narrow panel, so they are abbreviated to what a fabricator reads:
        // MK, CUT, SPC and NO carry the same meaning in fewer characters. The cells print at the sheet's body height
        // only when the columns fit it, and on the column panel the header lengths were what pushed them under.
        val heads = listOf("MK", "DIA", "CUT", "SPC", "NO", "KG")
        val weightFormat = "%." + weightDecimals + "f"
        // Cell texts first, so the column widths follow the longest text in each column (no letters over the next column).
        var totalKg = 0.0
        val rowsText = rows.map { sh ->
            var total = 0.0
            for (k in 0 until sh.path.size - 1) total += kotlin.math.hypot(sh.path[k + 1].first - sh.path[k].first, sh.path[k + 1].second - sh.path[k].second)
            val cutShown = if (sh.cutMm > 0.0) sh.cutMm else total
            val kg = if (sh.weightKg > 0.0) sh.weightKg else if (sh.diameterMm > 0.0 && sh.count > 0) Detailing.kgPerM(sh.diameterMm) * cutShown / 1000.0 * sh.count else 0.0
            totalKg += kg
            listOf(sh.mark, if (sh.diameterMm > 0.0) "Ø${fmt(sh.diameterMm)}" else "-", if (sh.diameterMm > 0.0) fmt(cutShown) else "-", if (sh.spacingMm > 0.0) fmt(sh.spacingMm) else "-", if (sh.count > 0) sh.count.toString() else "-", if (kg > 0.0) String.format(java.util.Locale.US, weightFormat, kg) else "-")
        }
        val totalText = String.format(java.util.Locale.US, weightFormat, totalKg)
        return ScheduleRows(heads, rowsText, totalText)
    }

    /** The WARNINGS block of a sheet's notes: one entry per warning; notes() wraps long lines, never cuts them. */
    private fun warningLines(warnings: List<String>): List<String> =
        if (warnings.isEmpty()) emptyList() else listOf("WARNINGS:") + warnings.map { "- $it" }

    /**
     * The shared paper, for a sheet builder that does not live in this file.
     *
     * [notes] is private to this object, so the paper it draws - the border, the title block, the scale the fit loop
     * chooses, and the notes band - has only ever been shared with builders written inside this file. A sheet built
     * anywhere else had no way in and drew its own furniture, or none: the soil-structure drawing is one, and it is
     * why a page can export a drawing that does not say what it is.
     *
     * This forwards to the same function, with the same behaviour and the same returned denominator. It is a door,
     * not a second implementation: if the paper changes, it changes in [notes] and both paths follow.
     *
     * @return the paper denominator (the scale) the fit settled on, or null when no standard scale fits.
     */
    fun DxfExporter.sheet(
        title: String,
        widthMm: Double,
        heightMm: Double,
        line1: String,
        line2: String,
        summaryLines: List<String> = emptyList(),
        topGap: Double = 0.0,
        titleBelowNotes: Boolean = false,
        drawingShareOfWidth: Double = 0.5,
        bandShareOfPaper: Double = 0.5,
        overflowLine: (Int) -> String = { n -> "$n more notes are printed in the report." }
    ): Int? = notes(
        title, widthMm, heightMm, line1, line2, summaryLines, topGap, titleBelowNotes,
        drawingShareOfWidth, bandShareOfPaper, overflowLine
    )

    /**
     * The plain entry point the top-level door calls. `sheet` above is a member extension, and a member extension is
     * only callable where this object's dispatch receiver is in scope, so a file that is not this object cannot reach
     * it however public it is. A plain member can be called as `ElementDxfDrawings.sheetOn(ex, ...)` from anywhere,
     * and [DxfExporter.sheet] at the end of this file does exactly that.
     */
    fun sheetOn(
        ex: DxfExporter,
        title: String,
        widthMm: Double,
        heightMm: Double,
        line1: String,
        line2: String,
        summaryLines: List<String> = emptyList(),
        topGap: Double = 0.0,
        titleBelowNotes: Boolean = false,
        drawingShareOfWidth: Double = 0.5,
        bandShareOfPaper: Double = 0.5,
        overflowLine: (Int) -> String = { n -> "$n more notes are printed in the report." }
    ): Int? = ex.notes(
        title, widthMm, heightMm, line1, line2, summaryLines, topGap, titleBelowNotes,
        drawingShareOfWidth, bandShareOfPaper, overflowLine
    )

    private fun DxfExporter.notes(
        title: String,
        widthMm: Double,
        heightMm: Double,
        line1: String,
        line2: String,
        summaryLines: List<String> = emptyList(),
        topGap: Double = 0.0,
        titleBelowNotes: Boolean = false,
        /**
         * When greater than zero, the notes band may take at most this share of the paper's height and the drawing gets
         * the rest. Zero keeps the old rule - the band grows to hold every line - which is right for a sheet whose notes
         * are its own few lines and wrong for one that carries a page of engine text: there the band is deeper than the
         * drawing, and the paper-fit scale answers by shrinking the drawing to a thumbnail.
         */
        /** The share of the paper's usable width the drawing keeps; the notes wrap in what is left. */
        drawingShareOfWidth: Double = 0.5,
        // Half the usable height of the paper, for the notes and the title block, by default. A default of 0.0 meant
        // uncapped, and only the one caller that remembered to set it was bounded: that is how the footing and column
        // paths ended up with a band that grew without limit while the retaining wall sheet was fine.
        bandShareOfPaper: Double = 0.5,
        /**
         * The line printed in place of the notes that did not fit the band, given how many were left out. A note is
         * never cut mid-sentence to fit: a fragment of a warning reads as a different warning.
         */
        overflowLine: (Int) -> String = { n -> "$n more notes are printed in the report." },
        /**
         * Paper millimetres kept clear at the right of the sheet for a bar panel, 0 for a sheet that draws none.
         *
         * A panel column is a third claimant on the same paper: the notes band already lives on the right and reserving
         * width for one narrows the other. So a sheet with a panel gets its notes at the FULL width below the drawing
         * instead - the drawing is fitted into what the column leaves, the notes wrap across the whole sheet, and
         * neither is squeezed by the other. A fourth column added later is not free either, for the same reason.
         */
        panelColumnMm: Double = 0.0,
        /**
         * Draws the panel once the scale is known, given the exporter, the denominator, and the column's left edge and
         * top edge in model millimetres.
         *
         * The panel is drawn here rather than before this call so it is not part of the extent the fit measures. When
         * the panel is inside that extent its width and the scale that decides its width feed back into each other, and
         * a caption can be set for a scale the sheet does not print at.
         */
        drawPanel: ((DxfExporter, Int, Double, Double) -> Unit)? = null
    ): Int? {
        // Text base: the sheet width, not the element height. A tall detail (a footing with its starter detail is
        // 8 m high) used to inflate every label to 120 mm, which grew the notes block to metres of sheet and
        // shrank the whole drawing on a phone page.
        // The three caps below (text, margin, title block) were absolute millimetres chosen for a footing sheet. On a
        // sheet that is metres wide - a footing plan 14 m across, a raft, a large plan - they held the notes at a
        // footing's size while the drawing's own labels were several times larger, so the notes read as a footnote
        // pinned to the corner and the title block shrank to a stamp. Each now grows with the sheet past the size the
        // old cap was written for; below that size nothing changes.
        // ── The sheet is a piece of paper ────────────────────────────────────────────────────────────────
        // The plot scale depends on the sheet's extent, the extent on the notes band, the band on the text height,
        // and the text height on the scale. Iterating that fixed point is what put a 2.0 x 2.0 m footing on A4 at
        // 1:500: the text height grows with the denominator, the band grows with the text, the extent grows with the
        // band, so every pass multiplied the denominator and the loop stopped wherever its third pass landed. It is
        // solved instead of iterated: take the smallest standard scale at which the sheet, set in the text that scale
        // prints, fits the paper. That condition is monotone in the denominator, so the first scale that fits is the
        // answer and it cannot overshoot.
        val pad = (maxOf(widthMm, heightMm) * 0.08).coerceIn(40.0, maxOf(260.0, widthMm * 0.03))
        val contentBottom = minOf(0.0, contentMinY())
        // The drawing as it was actually emitted, not as the caller described it. Dimension lines, callouts and view
        // titles sit outside the nominal box - a 300x600 section puts its vertical dimension at x = -66 - so a fit
        // measured on widthMm alone puts the paper's edge inside the drawing.
        //
        // The dimension strings are the half that only exists after the flush: writeDimension places a string clear of
        // the other dimension lines and records the box it wrote, but until it runs there is nothing to record. So the
        // queue is flushed HERE, before the fit, at the height the provisional scale implies - a string one paper step
        // off is a blemish, a string outside the border is a defect - and the bounds are read afterwards.
        // The queued dimensions are written once, after the fit, at the paper height. They used to be flushed here at
        // a provisional scale, and that flush is what put them on the sheet: the post-fit flush then found an empty
        // queue, so the denominator the sheet fitted at never reached the dimension style - the column printed style 43
        // on a 1:100 page, 1.07 mm on paper, under the 2.0 mm the gate asserts, while its notes printed at 2.50 mm.
        //
        // The fit does not need them written to measure them: the candidate loop asks pendingDimensionExtent for their
        // extents at each candidate's own text height, and the band's share of the paper bounds the whole thing.
        val contentLeft = minOf(0.0, contentMinX())
        val contentRight = maxOf(widthMm, contentMaxX())
        val contentTop = maxOf(heightMm, contentMaxY())

        data class Band(
            val th: Double, val wrapped: List<String>, val notesTop: Double, val extra: Double,
            val extentHeightMm: Double, val blockTop: Double, val blockBottom: Double,
            val blockWidthMm: Double, val blockHeightMm: Double
        )

        // The title block is the paper's, not the drawing's: 90 x 25 paper mm on every sheet, so a 300 mm beam section
        // and a 15 m plan print the same block. It used to be 0.55 x the drawing's width, which made it a 165 x 46 mm
        // stub on a small sheet (16 x 5 paper mm at 1:10, holding six lines of text) and a 4455 mm billboard on a
        // large one.
        val blockPaperW = 90.0
        val blockPaperH = 25.0

        val availableHeightMm = SheetPaper.SHEET.heightMm - 2.0 * SheetPaper.MARGIN_MM
        // The column comes out of the width the drawing is fitted into, and out of nothing else: the notes get the full
        // width below the drawing when there is a panel (see the parameter's note), which is why the wrap share below is
        // forced to 1 when a column is reserved.
        val availableWidthMm = SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM - panelColumnMm

        // The band hangs from the drawing's measured BOTTOM, not from its nominal one. The queue reports the four
        // numbers of everything it will print (pendingDimensionExtent, pendingShapeLabelExtent, pendingPaperTextExtent
        // all return left, bottom, right, top), and this file read three of them: a string that writeDimension pushed
        // clear of its neighbour, a row spreadDimensionRows stepped up, or a shape-label panel below the drawing sits
        // below contentBottom, and the notes then began inside it. Two text heights of slack absorbed the ordinary
        // case - a string centred on its line - and not a string that had moved.
        fun bandFor(textHeight: Double, denominator: Int, topMm: Double, bottomMm: Double): Band {
            val blockWidth = blockPaperW * denominator
            val blockH = blockPaperH * denominator
            val noteTextH = textHeight * 0.78
            val notePitch = textHeight * 1.45
            // The notes wrap at a share of the PAPER's usable width, not at a multiple of the element's own size. The old
            // expression was (widthMm + pad * 0.55) - the element plus a little - so on a 2 m footing the notes column
            // came out about 35 mm wide on paper, a paragraph that would run four lines at the sheet's width ran to
            // eighteen, the block set grew tall, and the fit answered the height by shrinking the drawing to 1:200. A
            // narrow column was choosing the scale for the whole sheet.
            //
            // The drawing gets the left of the paper and the notes the right of it, so the wrap width is that share of
            // the usable width converted into model mm at the denominator being tried.
            // With a panel column reserved the notes take the full width: the column and the notes are both on the
            // right of the paper, and sharing that side between them is how a notes column becomes three words wide.
            // drawingShareOfWidth is the DRAWING's share, and the notes get what is left of it - so full-width notes
            // are share 0, not share 1. Setting it to 1 left the notes a width of zero, which the wrap then floored at
            // its 24-character minimum: the band grew a line for every three words and ran down into the drawing, which
            // is the crossing DxfLayoutLintTest reports on the slab sheet.
            val share = if (panelColumnMm > 0.0) 0.0 else drawingShareOfWidth
            val notesWidth = availableWidthMm * (1.0 - share) * denominator
            val maxChars = (notesWidth / (noteTextH * 0.68)).toInt().coerceAtLeast(24)
            // The band's own budget, in wrapped lines, when it is capped: the cap less the fixed furniture it always
            // carries (the title line, the second line, the block above it), with one line kept for the overflow line.
            //
            // The cap is a share of the PAPER, so it has to be converted into the model units the pitch is measured in
            // before it is divided by it. It used to be compared as it stood: capMm is paper millimetres while fixedMm
            // and notePitch are model millimetres, so even with the share set the budget divided one ruler by another -
            // which is why the share could not simply be tuned to fix a runaway band.
            val capMm = if (bandShareOfPaper > 0.0)
                availableHeightMm * bandShareOfPaper * denominator else Double.MAX_VALUE
            val fixedMm = (if (line2.isNotBlank()) textHeight * 1.8 else 0.0) + textHeight * 2.5
            val lineBudget = if (bandShareOfPaper > 0.0)
                ((capMm - fixedMm) / notePitch).toInt().coerceAtLeast(1) else Int.MAX_VALUE
            val wrapped = ArrayList<String>()
            var dropped = 0
            for ((i, source) in summaryLines.withIndex()) {
                val lines = wrapNoteLine(source, maxChars)
                if (wrapped.size + lines.size <= lineBudget - (if (bandShareOfPaper > 0.0) 1 else 0)) wrapped.addAll(lines)
                else { dropped = summaryLines.size - i; break }
            }
            if (dropped > 0) wrapped.addAll(wrapNoteLine(overflowLine(dropped), maxChars))
            val notesTop = bottomMm - textHeight * 2.0 - topGap
            val notesHeight = (if (line2.isNotBlank()) textHeight * 1.8 else 0.0) + wrapped.size * notePitch + textHeight * 0.5
            val notesBottom = notesTop - notesHeight
            val blockTop = notesBottom - textHeight - blockH * 0.25
            val blockBottom = blockTop - blockH
            // The frame's bottom sits at the nominal pad unless the title block had to go below it, in which case this
            // is how far. It is the frame's overhang only: the band is already inside the extent below, and adding the
            // band here as well counted it twice and made a 2.0 m drawing need 6 m of paper.
            val extra = maxOf(0.0, -(pad + 40.0) - blockBottom) + (if (titleBelowNotes) blockH * 0.35 else 0.0)
            // The sheet's own extent: the drawing from its top down to the bottom of the title block, with one margin
            // at each end. The notes band is inside that distance, so it is counted once.
            // The same top the scale loop checks, so the height that is checked is the height that is fitted. It used
            // to read contentTop while the loop checked an augmented top, and a value computed and not used is how a
            // patch that looked right changed nothing.
            val extentHeight = topMm - blockBottom + 2.0 * pad
            return Band(textHeight, wrapped, notesTop, extra, extentHeight, blockTop, blockBottom, blockWidth, blockH)
        }

        // The fit measures the band it will print. No cap on the text height: the runaway is bounded by the band's
        // share of the paper inside bandFor, which is a real constraint on the layout rather than a trick on the
        // measurement, so there is nothing left to reconcile between what is measured and what is written.
        fun bandAt(denominator: Int, topMm: Double, bottomMm: Double) =
            bandFor(SheetPaper.BODY_TEXT_MM * denominator, denominator, topMm, bottomMm)
        // Before the loop nothing has been measured yet, so the band starts from the drawing's own bottom; every
        // candidate then hangs it from the lowest number the queue reports for the height that candidate prints at.
        var band = bandAt(SheetPaper.STANDARD_SCALES.last(), contentTop, contentBottom)
        // The queued dimension strings are part of the drawing even though they are written later: a string pushed
        // clear of its extension lines sits outside the endpoints the queue reported. Each candidate is measured with
        // the strings it would print at its own text height, so the scale that is chosen is one the annotation fits.
        var left = contentLeft
        var right = contentRight
        var top = contentTop
        for (candidate in SheetPaper.STANDARD_SCALES) {
            // Anything queued after the flush above (a sheet that adds a dimension at the end) is still measured here.
            // The bound is for the MEASUREMENT, not for the write. Without it the height the loop tries grows with
            // the candidate it is testing, the measured extent grows with it, and the fit can never satisfy itself on a
            // small sheet: a 2 x 2 m footing fell through to the largest standard scale and reported an extent of
            // 88900 mm. Capped by the sheet's own short side, the term is bounded whatever candidate is being tried, and
            // the loop converges. What is WRITTEN is sized from the paper, below.
            val dims = pendingDimensionExtent(SheetPaper.BODY_TEXT_MM * candidate * 0.85)
            // The shape labels are queued by a panel drawn before this loop, so at this point they are not on the
            // sheet either. They print at the dimension style's own height, which is the paper text height at this
            // candidate, so they are measured at that height rather than at the panel's own.
            val labels = pendingShapeLabelExtent(RbctDimStyles.PAPER_TEXT_MM * candidate)
            val titles = pendingPaperTextExtent(SheetPaper.BODY_TEXT_MM * candidate)
            // The lowest thing the candidate would print, from all three queues: index 1 is the bottom each of them
            // returns, and it is what decides where the notes band starts. A view title is never the lowest thing on a
            // sheet, and reading it here costs the same minOf and stops it being an assumption.
            val b = minOf(
                contentBottom, dims?.get(1) ?: contentBottom, labels?.get(1) ?: contentBottom,
                titles?.get(1) ?: contentBottom
            )
            val candidateBand = bandAt(
                candidate, maxOf(contentTop, dims?.get(3) ?: contentTop, labels?.get(3) ?: contentTop), b
            )
            val l = minOf(
                contentLeft, dims?.get(0) ?: contentLeft, labels?.get(0) ?: contentLeft, titles?.get(0) ?: contentLeft
            )
            val r = maxOf(
                contentRight, dims?.get(2) ?: contentRight, labels?.get(2) ?: contentRight, titles?.get(2) ?: contentRight
            )
            val t = maxOf(
                contentTop, dims?.get(3) ?: contentTop, labels?.get(3) ?: contentTop, titles?.get(3) ?: contentTop
            )
            if (t - candidateBand.blockBottom + 2.0 * pad <= availableHeightMm * candidate &&
                r - l + 2.0 * pad <= availableWidthMm * candidate) {
                band = candidateBand
                left = l; right = r; top = t
                break
            }
        }
        val fit = SheetPaper.fit(
            SheetPaper.SHEET, right - left + 2.0 * pad, band.extentHeightMm, availableWidthMm, availableHeightMm
        )
        val extent = doubleArrayOf(left, right, top, band.extentHeightMm)
        lastSheetExtent = extent
        // The extent and the scale the sheet fitted at, for the artifact: 03-drawing.txt prints both beside the entity
        // counts, so a question about why a sheet landed on one scale rather than another is answered by the sheet's
        // own numbers instead of by a bound derived from the ladder. It reports a value this function already computes.
        SheetFit.recordFit(extent, fit.denominator)
        // The split behind that height: the extent alone says the sheet missed a scale, not which term missed it.
        SheetFit.recordParts(
            doubleArrayOf(top, contentBottom, band.notesTop, band.blockTop, band.blockBottom, band.blockHeightMm)
        )
        // Queued paper titles print at the height the page sets, once the page has chosen its scale.
        flushPaperText(SheetPaper.BODY_TEXT_MM * fit.denominator)
        // The band that is laid out and printed is the paper's, at the denominator the fit chose - not the capped one
        // the loop measured with. On a sheet where the cap never binds, as the column at 1:100, the two are the same
        // band and nothing moves; where it does bind, the text is the paper height and the layout is what has to give,
        // which the layout lint can see.
        // Measured and written are the same band by construction: bandAt() already builds it at the paper height, and
        // the only thing that could have made them differ was a cap on the text height, which is gone.
        val written = band
        val th = written.th
        // The dimension strings are written below, after the panel: the panel queues its own labels, and a label queued
        // after the flush would be written by the exporter's final safety flush at no paper denominator at all.
        // Body text prints at the height the sheet sets, on the paper, with nothing taken off it. This used to be
        // th * 0.78, and th itself was capped at a twentieth of the element's short side, so a 400 mm footing at 1:25
        // printed its notes at 0.62 mm on paper against the 2.5 mm SheetPaper sets - the sheet said one size and
        // printed another. Dimension text keeps its 0.85 (2.125 mm on paper), which clears the 2.0 mm floor; the two
        // were set differently and the gate was reporting the body text, not the dimensions.
        val noteTextH = th
        val notePitch = th * 1.45
        // The frame IS the paper, drawn as the paper and nothing else.
        //
        // This used to hand the paper's size to addSheetFrame(contentWidth, contentHeight), a function that frames
        // CONTENT: it pads its content by up to 260 model mm on every side and draws its title band below the
        // content's bottom edge. Given the paper as its content it drew a border 15370 model mm wide where A4 at 1:50
        // is 14850 - the 260 cap twice, 10.4 paper mm of it on each side - and hung the whole title block 3.2 to
        // 3.9 m under the paper. A sheet that says A4 has to be A4, and its title block has to be on it.
        //
        // The block goes in the space the notes band already reserves for it (blockTop..blockBottom in bandFor), so
        // nothing moves except the border, which stops being padded.
        // The paper's own margin, not the content's breathing space, decides where the border sits. pad is 8% of the
        // element and shrinks with it: on a 3.3 m column it was 264 model mm, so the border, the content and the title
        // block all sat 2.64 mm apart on paper against the 10 mm the sheet declares. fit() already chose the
        // denominator so the content fits inside the paper minus its margins, so using the margin here puts the content
        // inside the band by construction - and the paper moves outward around the drawing rather than the drawing
        // shrinking or the border growing.
        val edge = maxOf(pad, SheetPaper.MARGIN_MM * fit.denominator)
        // The paper is centred on the drawing rather than hung off its left edge: the drawing is emitted at the origin and
        // cannot be moved after the fact, so the paper moves around it by half the width the sheet has spare.
        val spareWidth = (fit.paper.widthMm * fit.denominator - (right - left) - 2.0 * edge).coerceAtLeast(0.0)
        val paperLeft = left - edge - spareWidth / 2.0
        val paperBottom = written.blockBottom - edge
        val paperRight = paperLeft + fit.paper.widthMm * fit.denominator
        val paperTop = paperBottom + fit.paper.heightMm * fit.denominator
        // The panel's column is the paper's right edge, inside the margin. It is drawn before the dimension flush so the
        // labels it queues print at the paper height the flush sets, and after the fit so it was never measured by it:
        // the drawing chose the scale, the panel follows it.
        if (drawPanel != null && panelColumnMm > 0.0) {
            drawPanel(
                this, fit.denominator,
                paperRight - edge - SheetColumns.columnModelMm(panelColumnMm, fit.denominator),
                paperTop - edge
            )
        }
        // The denominator the fit chose is passed with the height, so the dimension style is sized against the paper
        // rather than against a height that may have been capped.
        flushDimensionText(th * 0.85, fit.denominator)
        addPolyline(
            listOf(paperLeft to paperBottom, paperRight to paperBottom, paperRight to paperTop, paperLeft to paperTop),
            "SHEET", closed = true
        )
        run {
            // The block is the paper's: 90 x 25 paper mm at the bottom right of every sheet, in paper text heights.
            val bw = written.blockWidthMm
            val bh = written.blockHeightMm
            val bx = paperRight - edge - bw
            val by = paperBottom + edge
            addPolyline(listOf(bx to by, bx + bw to by, bx + bw to by + bh, bx to by + bh), "TITLE", closed = true)
            addLine2D(bx + bw * 0.55, by, bx + bw * 0.55, by + bh, "TITLE")
            // The row divider stops at the column split. Run the full width it crosses the right column's text - on
            // the column sheet it drew a line straight through DATE.
            addLine2D(bx, by + bh * 0.42, bx + bw * 0.55, by + bh * 0.42, "TITLE")
            val paperMm = fit.denominator.toDouble()
            fun cell(text: String, x: Double, y: Double, paperHeightMm: Double, cellWidth: Double) {
                if (text.isBlank()) return
                val wanted = paperHeightMm * paperMm
                val h = minOf(wanted, cellWidth * 0.94 / (text.length.coerceAtLeast(1) * TITLE_ADVANCE))
                addText(x, y, text, h, "TITLE")
            }
            val leftCol = bw * 0.55
            val rightCol = bw * 0.42
            cell(title, bx + bw * 0.02, by + bh * 0.70, 3.5, leftCol * 0.96)
            cell(line1, bx + bw * 0.02, by + bh * 0.50, 2.5, leftCol * 0.96)
            cell("PROJECT: $sheetProject", bx + bw * 0.02, by + bh * 0.30, 2.0, leftCol * 0.96)
            cell("ENGINEER: $sheetEngineer", bx + bw * 0.02, by + bh * 0.12, 2.0, leftCol * 0.96)
            cell("SCALE: ${fit.scaleLabel}", bx + bw * 0.57, by + bh * 0.70, 2.5, rightCol)
            // EXPORTED, not DATE. This is the day the file was written, and a date on a drawing reads as the date of
            // the thing drawn: the design may be months old, and a reader has no way to tell the two apart. The label
            // says which one it is, and there is no design date to print instead - nothing in the app records one.
            cell("EXPORTED: ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())}",
                bx + bw * 0.57, by + bh * 0.50, 2.0, rightCol)
            // The units note stays on the sheet: it is title-block furniture, not a note under the drawing, and it is
            // the one line that stops a reader misreading every number on a printed sheet. "DO NOT SCALE FROM
            // DRAWING" was the duplicate copy - the report states it - so the paper takes that cell instead.
            // 2.0 mm, and short enough for the cell to print it: 29 characters in a 37.8 mm column cap at 1.678 mm,
            // which is the number that sat under the floor while every other string on the sheet converted correctly.
            cell("ALL DIMENSIONS IN mm", bx + bw * 0.57, by + bh * 0.30, 2.0, rightCol)
            cell("PAPER: ${fit.paper.name.uppercase()}", bx + bw * 0.57, by + bh * 0.12, 2.0, rightCol)
        }
        var y = written.notesTop
        if (line2.isNotBlank()) addText(widthMm * 0.55, y, line2, th * 0.8, "TEXT")
        y -= th * 1.8
        // The notes start at the PAPER's left margin. They were written at the model origin - 0.0, not the drawing's
        // left edge and not the paper's - and the paper is centred on the drawing, so on a sheet whose paper sits
        // left of the origin every note line began inside the page and ran off it. At 1:50 on the slab sheets a
        // wrapped line 18212.5 model mm long (364 paper mm) started at 0.0 and ended 5110.5 mm past the right edge,
        // which the lint reports as OUTSIDE_SHEET twice, on both sheets, at the same length.
        // paperLeft + edge + the wrapped width is the paper's usable width by construction, so no element size can
        // put a note line past the border.
        written.wrapped.forEach { line ->
            addText(paperLeft + edge, y, line, noteTextH, "TEXT")
            y -= notePitch
        }
        // The scale this sheet was composed at. A caller that lays the drawing out itself needs it: the drawing's text
        // height and the denominator are one decision, and this function is the one that makes it.
        return fit.denominator
    }

    /**
     * The advance a DXF text character takes, as a fraction of its height, for laying text out inside a cell.
     *
     * Measured, not assumed: on the column sheet the title "COLUMN RECTANGULAR" - 18 characters at 3.5 mm - runs about
     * 46 mm in the rendered artifact, which is 0.73 per character. The 0.62 used elsewhere in the writer is a collision
     * estimate for annotations; in a fixed cell it is optimistic enough that the title touches the column split.
     */
    private const val TITLE_ADVANCE = 0.73

    /**
     * Wind load sheet from the calc: the elevation the wind acts on, the pressure profile the design used, and the
     * plan with the face it acts on. Every figure drawn is one the design computed - the pressure, the base shear and
     * the moment come from the result, the dimensions from the inputs - and the sheet draws no shape the page did not
     * collect. The three views were a raster before this: a picture of numbers with no textual twin, so a reader could
     * not check one against the other.
     */
    fun windLoadSheet(
        title: String,
        basicSpeedMs: Double,
        heightM: Double,
        widthM: Double,
        depthM: Double,
        designPressureKpa: Double,
        baseShearKn: Double,
        overturningMomentKnM: Double,
        gustFactor: Double,
        kzAtTop: Double,
        exposureLabel: String,
        terrainCategory: String,
        summaryLines: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val h = heightM * 1000.0
        val b = widthM * 1000.0
        val l = depthM * 1000.0
        // Three views across the paper, so the text unit comes from the width they share rather than from one view.
        val usableWidthMm = SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM
        val th = SheetPaper.HEADING_TEXT_MM * ((b + h + l + b * 0.2) / usableWidthMm)
        val gap = th * 6.0

        // ELEVATION: the face the windward pressure acts on, arrows pointing at it.
        ex.addViewTitle(0.0, h + th * 3.0, "ELEVATION - WINDWARD FACE", th * 1.1, "TEXT")
        ex.rect(0.0, 0.0, b, h, "BEAMS")
        var ay = th * 2.0
        while (ay < h - th) {
            ex.addLine2D(-th * 5.0, ay, -th * 1.0, ay, "DIMENSIONS")
            ex.addLine2D(-th * 2.0, ay + th * 0.6, -th * 1.0, ay, "DIMENSIONS")
            ex.addLine2D(-th * 2.0, ay - th * 0.6, -th * 1.0, ay, "DIMENSIONS")
            ay += th * 4.0
        }
        ex.addText(-th * 5.0, h + th * 1.4, "V = ${fmt(basicSpeedMs)} m/s", th * 0.9, "TEXT")
        ex.addDimensionV(0.0, h, -th * 7.0, "H = ${fmt(heightM)} m", offset = th * 1.5)
        ex.addDimensionH(0.0, b, -th * 2.0, "B = ${fmt(widthM)} m", offset = th * 1.5)

        // PRESSURE: the profile the design applied, drawn to the pressure it computed at the top of the building.
        val px = b + gap
        ex.addViewTitle(px, h + th * 3.0, "PRESSURE PROFILE", th * 1.1, "TEXT")
        val pw = h * 0.5
        ex.addLine2D(px, 0.0, px, h, "DIMENSIONS")
        ex.addLine2D(px, h, px + pw, h, "DIMENSIONS")
        ex.addLine2D(px + pw, h, px, 0.0, "DIMENSIONS")
        ex.addText(px + pw * 0.15, h * 0.55, "p = ${"%.2f".format(designPressureKpa)} kN/m2", th * 0.9, "TEXT")
        ex.addText(px, -th * 2.5, "Kz at roof = ${"%.2f".format(kzAtTop)}", th * 0.85, "TEXT")
        ex.addText(px, -th * 4.2, "G = ${"%.3f".format(gustFactor)}", th * 0.85, "TEXT")

        // PLAN: the two faces, with the depth the pressure acts over.
        val lx = px + pw + gap
        ex.addViewTitle(lx, l + th * 3.0, "PLAN", th * 1.1, "TEXT")
        ex.rect(lx, 0.0, b, l, "BEAMS")
        var ax = lx + th * 2.0
        while (ax < lx + b - th) {
            ex.addLine2D(ax, l + th * 5.0, ax, l + th * 1.0, "DIMENSIONS")
            ex.addLine2D(ax - th * 0.6, l + th * 2.0, ax, l + th * 1.0, "DIMENSIONS")
            ex.addLine2D(ax + th * 0.6, l + th * 2.0, ax, l + th * 1.0, "DIMENSIONS")
            ax += th * 4.0
        }
        ex.addDimensionH(lx, lx + b, -th * 2.0, "B = ${fmt(widthM)} m", offset = th * 1.5)
        ex.addDimensionV(0.0, l, lx + b + th * 2.0, "L = ${fmt(depthM)} m", offset = th * 1.5)

        // The three figures the page exists for, on the sheet as numbers as well as geometry.
        ex.addText(0.0, -th * 6.5,
            "BASE SHEAR ${"%.1f".format(baseShearKn)} kN    OVERTURNING MOMENT ${"%.1f".format(overturningMomentKnM)} kN.m    " +
                "EXPOSURE $exposureLabel    TERRAIN $terrainCategory",
            th * 0.9, "TEXT")

        ex.a4Notes(
            title, lx + b, maxOf(h, l),
            "WIND LOAD - TERRAIN $terrainCategory, EXPOSURE $exposureLabel",
            "",
            summaryLines,
            topGap = th * 5.0, schedule = emptyList()
        )
    }

    /**
     * The ECP 201 wind page's sheet. The page had no export at all; this is the same three-view layout the SBC wind
     * sheet uses, drawn from the ECP result instead: the windward face with the external pressure it is designed for,
     * the same face with the internal pressure at its own height, and the plan the side walls act on.
     *
     * The pressures are passed in, not recomputed here: the page's own result is the only place they come from, and a
     * drawing that recomputed them could disagree with the screen it is exported from.
     */
    fun windEcpSheet(
        title: String,
        heightM: Double,
        leastPlanDimensionM: Double,
        externalPressureKpa: Double,
        internalPressureKpa: Double,
        externalHeightM: Double,
        internalHeightM: Double,
        line1: String,
        summaryLines: List<String>,
        /** The page's own route sentence for V, carried onto the sheet so the exported number keeps its provenance. */
        routeLines: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val h = heightM * 1000.0
        val b = leastPlanDimensionM * 1000.0
        val usableWidthMm = SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM
        val th = SheetPaper.HEADING_TEXT_MM * ((b + h + b * 0.6) / usableWidthMm)
        val gap = th * 6.0

        // ELEVATION: the face the external pressure acts on, arrows pointing at it, at the height it is read at.
        ex.addViewTitle(0.0, h + th * 3.0, "ELEVATION - EXTERNAL PRESSURE", th * 1.1, "TEXT")
        ex.rect(0.0, 0.0, b, h, "BEAMS")
        var ay = th * 2.0
        while (ay < h - th) {
            ex.addLine2D(-th * 5.0, ay, -th * 1.0, ay, "DIMENSIONS")
            ex.addLine2D(-th * 2.0, ay + th * 0.6, -th * 1.0, ay, "DIMENSIONS")
            ex.addLine2D(-th * 2.0, ay - th * 0.6, -th * 1.0, ay, "DIMENSIONS")
            ay += th * 4.0
        }
        ex.addText(-th * 5.0, h + th * 1.4, "P_e = ${"%.2f".format(externalPressureKpa)} kN/m2 (Eq 7-1)", th * 0.9, "TEXT")
        ex.addDimensionV(0.0, h, -th * 7.0, "H = ${fmt(heightM)} m", offset = th * 1.5)
        ex.addDimensionH(0.0, b, -th * 2.0, "b = ${fmt(leastPlanDimensionM)} m", offset = th * 1.5)

        // INTERNAL: the same face from inside, at the internal height - a different height, which is the whole reason
        // the page asks for two.
        val ix = b + gap
        ex.addViewTitle(ix, h + th * 3.0, "INTERNAL PRESSURE", th * 1.1, "TEXT")
        ex.rect(ix, 0.0, b, h, "BEAMS")
        val iy = h * (internalHeightM / maxOf(heightM, 1e-9)).coerceIn(0.02, 0.98)
        ex.addLine2D(ix + b + th * 1.0, iy, ix + b + th * 5.0, iy, "DIMENSIONS")
        ex.addLine2D(ix + b + th * 3.0, iy + th * 0.6, ix + b + th * 1.0, iy, "DIMENSIONS")
        ex.addLine2D(ix + b + th * 3.0, iy - th * 0.6, ix + b + th * 1.0, iy, "DIMENSIONS")
        ex.addText(ix + b + th * 1.0, iy + th * 1.2,
            "P_i = ${"%.2f".format(internalPressureKpa)} kN/m2 at ${fmt(internalHeightM)} m (Eq 7-2)", th * 0.9, "TEXT")

        // PLAN: the side walls, which the figure gives C_e = -0.7 on both.
        val px = ix + b + gap
        ex.addViewTitle(px, h + th * 3.0, "PLAN - SIDE WALLS", th * 1.1, "TEXT")
        ex.rect(px, 0.0, b, b * 0.6, "BEAMS")
        var ax = px + th * 2.0
        while (ax < px + b - th) {
            ex.addLine2D(ax, b * 0.6 + th * 5.0, ax, b * 0.6 + th * 1.0, "DIMENSIONS")
            ex.addLine2D(ax - th * 0.6, b * 0.6 + th * 2.0, ax, b * 0.6 + th * 1.0, "DIMENSIONS")
            ex.addLine2D(ax + th * 0.6, b * 0.6 + th * 2.0, ax, b * 0.6 + th * 1.0, "DIMENSIONS")
            ax += th * 4.0
        }

        ex.a4Notes(
            title, px + b, maxOf(h, b * 0.6),
            "WIND PRESSURE - ECP 201 CHAPTER 7, FACES FROM FIGURE 7-2",
            line1,
            summaryLines + routeLines,
            topGap = th * 5.0, schedule = emptyList()
        )
    }

    private fun DxfExporter.a4Notes(
        title: String, widthMm: Double, heightMm: Double, line1: String, line2: String,
        summaryLines: List<String>, topGap: Double, schedule: List<BarShape>,
        /**
         * Decimals on the schedule's weight column and its total. One by default, which is what every sheet printed;
         * the retaining wall passes two so its total reads 443.95, the same number the report and the bill of quantities
         * carry, rather than a rounded 444.0 beside them.
         */
        weightDecimals: Int = 1,
        /**
         * Paper millimetres kept clear at the right of the sheet for a bar panel, 0 for a sheet that draws none.
         *
         * The same partition notes(...) uses: the column comes out of the width the drawing is fitted into, so the
         * scale is the drawing's and the panel follows it instead of feeding back into it.
         */
        panelColumnMm: Double = 0.0,
        /** Draws the panel once the scale is known: the exporter, the denominator, and the column's left and top edge. */
        drawPanel: ((DxfExporter, Int, Double, Double) -> Unit)? = null
    ) {
        // Builders still size their own geometry labels. Measure the emitted dimension blocks before laying out
        // paper, rather than enlarging legacy labels in place or estimating an annotation band.
        // The dimensions are written AFTER the scale is chosen, at the height the paper sets. Flushing here, before `d`
        // exists, wrote them at (min(w,h)/20) x 0.85 model mm with no relation to the denominator the sheet would print:
        // on the strap footing that put eight strings at 0.600 mm on paper and on the retaining wall four at 0.450, both
        // under the 2.0 mm the paper gate asserts, while the notes beside them printed at 2.50. A sheet states its scale
        // once and its dimensions are that scale's text, not a number derived from the element's size.
        val left = minOf(0.0, contentMinX())
        val right = maxOf(widthMm, contentMaxX())
        val bottom = minOf(0.0, contentMinY())
        val top = maxOf(heightMm, contentMaxY())
        val paper = SheetPaper.SHEET
        val usableWidth = paper.widthMm - 2 * SheetPaper.MARGIN_MM
        val usableHeight = paper.heightMm - 2 * SheetPaper.MARGIN_MM
        // Use an advance greater than the DXF writer's 0.62-height width estimate, with room for the frame inset.
        val chars = ((usableWidth - SheetPaper.bodyTextMm(1.6)) / SheetPaper.bodyTextMm(0.8)).toInt()
        fun wrap(lines: List<String>) = lines.filter { it.isNotBlank() }.flatMap { wrapNoteLine(it, chars) }
        val notes = wrap(listOf(line2) + summaryLines)
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        fun titleLines(scale: String) = wrap(listOf(title, line1,
            "PROJECT: $sheetProject", "ENGINEER: $sheetEngineer", "DATE: $date", "SCALE: $scale",
            "ALL DIMENSIONS IN mm", "DO NOT SCALE FROM DRAWING"))
        val table = schedule.takeIf { it.isNotEmpty() }?.let { shapes ->
            val data = scheduleRows(shapes.sortedWith(compareBy<BarShape> { it.mark.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.mark }), weightDecimals)
            listOf(data.headers) + data.values + listOf(listOf("TOTAL (PRELIMINARY)", "", "", "", "", data.total))
        }.orEmpty()
        // One full-width row band, separate from the shape sketches and title. Give every column enough room for
        // the actual strings at the body size, including the longest heading. The total spans the first five columns.
        val widths = if (table.isEmpty()) emptyList() else List(6) { c ->
            table.dropLast(1).maxOf { it[c].length }.let { if (c == 5) maxOf(it, table.last()[5].length) else it } *
                SheetPaper.bodyTextMm(0.8) + SheetPaper.bodyTextMm(1.6)
        }
        fun writeSchedule(x: Double, y: Double, scale: Double) {
            table.forEachIndexed { i, row ->
                val upper = y - i * SheetPaper.bodyTextMm(2.0) * scale
                addLine2D(x, upper, x + widths.sum() * scale, upper, "DIMENSIONS")
                var cellX = x
                row.forEachIndexed { c, value ->
                    if (value.isNotBlank()) addText(
                        cellX + SheetPaper.bodyTextMm(0.8) * scale,
                        upper - SheetPaper.bodyTextMm(1.5) * scale,
                        value, SheetPaper.BODY_TEXT_MM * scale, "TEXT"
                    )
                    cellX += widths[c] * scale
                }
            }
            if (table.isNotEmpty()) {
                val floor = y - table.size * SheetPaper.bodyTextMm(2.0) * scale
                addLine2D(x, floor, x + widths.sum() * scale, floor, "DIMENSIONS")
            }
        }
        val tableHeight = if (table.isEmpty()) 0.0 else SheetPaper.bodyTextMm(2.0) * table.size + SheetPaper.bodyTextMm(1.2)
        fun reservedHeight(d: Int) = SheetPaper.bodyTextMm(1.6) + SheetPaper.bodyTextMm(1.8) * titleLines("1:$d").size +
            SheetPaper.bodyTextMm(1.8) * notes.size + SheetPaper.bodyTextMm(2.4) + tableHeight
        val d = SheetPaper.STANDARD_SCALES.firstOrNull { den ->
            // A title queued at the paper's body height is part of the drawing the scale has to hold: it is not
            // geometry, so contentMaxY never saw it, and a title above the drawing chose a scale that could not
            // print it.
            val titles = pendingPaperTextExtent(SheetPaper.BODY_TEXT_MM * den)
            val topWithTitles = maxOf(top, titles?.get(3) ?: top)
            maxOf((right - left) / den, widths.sum()) <= usableWidth - SheetPaper.bodyTextMm(1.6) - panelColumnMm &&
                (topWithTitles - bottom + topGap) / den + reservedHeight(den) <= usableHeight
        }
        if (d == null) {
            // Nothing in the A4 family fits. Retain the model drawing without claiming a measured plot scale - and with
            // no paper there is no paper text height either, so the strings keep the size the sheet can hold.
            flushDimensionText((minOf(widthMm, heightMm) / 20.0) * 0.85)
            val th = minOf(widthMm, heightMm) * 0.025
            // No paper, so no paper height: the queued titles print at the size the drawing can hold rather than
            // being dropped. A title that vanishes is worse than one at the wrong size, and this branch already says
            // it is not a measured plot.
            flushPaperText(th)
            val y = bottom - topGap
            writeSchedule(left, y, th / SheetPaper.BODY_TEXT_MM)
            (listOf(line2) + summaryLines).filter { it.isNotBlank() }.forEachIndexed { i, line ->
                addText(left, y - tableHeight * (th / SheetPaper.BODY_TEXT_MM) - th * (1.5 + i * 1.4), line, th, "TEXT")
            }
            addSheetFrame(widthMm, heightMm, title, subtitle = line1)
            return
        }
        // The paper's body height, not the drawing's units: every queued title prints at the size the page sets.
        flushPaperText(SheetPaper.BODY_TEXT_MM * d)
        val margin = SheetPaper.MARGIN_MM * d
        // The paper is centred on the drawing rather than hung off its left edge: the drawing is drawn at the origin and
        // cannot be moved after the fact, so the paper moves instead. The spare width is what is left of the sheet once
        // the drawing, its margins and the block's own inset are taken out.
        val spareWidth = (paper.widthMm * d - (right - left) - 2.0 * margin - 4.0 * d).coerceAtLeast(0.0)
        val paperLeft = left - margin - 2.0 * d - spareWidth / 2.0
        val contentBottom = bottom - topGap
        val paperBottom = contentBottom - margin - reservedHeight(d) * d
        // The panel's column is the paper's right edge, inside the margin, and it is drawn before the dimension flush so
        // the labels it queues print at the paper height the flush sets. It is drawn after the fit, so it was never part
        // of the extent that fit measured: the drawing chose the scale, the panel follows it.
        if (drawPanel != null && panelColumnMm > 0.0) {
            val paperTop = paperBottom + paper.heightMm * d
            drawPanel(
                this, d,
                paperLeft + paper.widthMm * d - margin - SheetColumns.columnModelMm(panelColumnMm, d),
                paperTop - margin
            )
        }
        // The chosen scale is the sheet's text height: the dimension style is sized from it, so every string prints at
        // 0.85 of the paper's body size on this sheet whatever the element measures.
        flushDimensionText(SheetPaper.BODY_TEXT_MM * d * 0.85, d)
        // The notes and the schedule start at the PAPER's left margin, not at the drawing's left edge. The paper is
        // centred on the drawing (paperLeft above), so on a drawing wider than the sheet's spare width the drawing's
        // left edge sits to the RIGHT of the paper's, and every note line then started inside the page and ran off it:
        // on the slab sheets at 1:50 a wrapped note line 364 paper mm long began 158 mm into a 400 mm column and ended
        // 102 mm past the border (text to x 18212.5 against a right edge of 13102.0, OUTSIDE_SHEET in the lint). The
        // wrap width was already the paper's; only the origin was the drawing's. Anchored to paperLeft, the line's
        // right end is paperLeft + margin + the wrapped width, which no drawing size can push past the border.
        val notesLeft = paperLeft + margin
        writeSchedule(notesLeft, contentBottom, d.toDouble())
        notes.forEachIndexed { i, line ->
            addText(
                notesLeft, contentBottom - (tableHeight + SheetPaper.bodyTextMm(1.8) * (i + 1)) * d, line,
                SheetPaper.BODY_TEXT_MM * d, "TEXT"
            )
        }
        addSheetFrameOnPaper(paperLeft, paperBottom, d, titleLines("1:$d"))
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
        val elevTitle = "RIB ELEVATION (ALONG X, SPAN ${fmt(lxMm)} mm)"
        val elevTitleH = r * 0.9
        ex.addViewTitle(0.0, elevY + hTot + 150.0, elevTitle, elevTitleH, "TEXT")
        ex.rect(0.0, elevY, lxMm, ribHeightMm, "SLABS")
        ex.rect(0.0, elevY + ribHeightMm, lxMm, toppingMm, "SLABS")
        val yb = elevY + coverMm + stirDia + bottomDiaMm / 2.0
        ex.addLine2D(coverMm, yb, lxMm - coverMm, yb, "0_REBAR_BOTTOM")
        if (withStir) {
            var x = coverMm
            while (x <= lxMm - coverMm) { ex.addLine2D(x, elevY + coverMm, x, elevY + hTot - coverMm, "0_REBAR_STIRRUP"); x += stirrupSpacingMm }
        }
        callout(ex, "1", lxMm * 0.30, yb - r * 2.6, lxMm * 0.30, yb, r)
        // The stirrup callout's leader is vertical, and at 0.6 x the span it ran straight through the elevation's own
        // title: on the 6.0 m rib sheet it crossed 'RIB ELEVATION (ALONG X, SPAN 6000 mm)' from y 4674 to 4754.4,
        // 80.4 mm into a 172.8 mm text - a real crossing (lint LINE_CROSSES_TEXT, chord 80.4 against a 34.6 mm
        // threshold). The callout moves clear of the title's own width and of the bubble's own radius; the crossing
        // band is not relaxed to ignore it.
        if (withStir) {
            val sCallX = minOf(maxOf(lxMm * 0.60, elevTitle.length * 0.62 * elevTitleH + r * 1.5), lxMm - coverMm)
            callout(ex, "S", sCallX, elevY + hTot + r * 3.4, sCallX, elevY + hTot - coverMm - 10.0, r)
        }
        // The span dimension sits one text height clear of the mark-1 callout that hangs under the bottom bar:
        // at elevY - 420 the line ran through the callout text (rib sheet, lint LINE_CROSSES_TEXT).
        ex.addDimensionH(0.0, lxMm, elevY - 700.0, fmt(lxMm), offset = 100.0)
        // Plan of one panel, true scale: ribs both ways, quarter heads and columns at the corners
        val planY = elevY + hTot + 900.0 + 2.0 * r
        ex.addViewTitle(0.0, planY + lyMm + 150.0, if (oneWay) "PLAN (${ribCount} RIBS ALONG THE SPAN)" else "PLAN (ONE PANEL, RIB LAYOUT SCHEMATIC)", r * 0.9, "TEXT")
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
        // (segment line printed in the panel). The rib page's own code enum carries one non-ECP value covering SBC
        // and ACI together, so a non-ECP rib bar is stated on its row and given no lap: the sheet cannot tell SBC
        // from ACI here, and an SBC lap printed under an ACI heading would be a wrong citation, not a conservative one.
        val ribCode = if (code == com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP) "ECP" else "SBC_ACI"
        val wire1 = Detailing.stockWire(ribCode, "1", barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false)
        shapes += BarShape("1", listOf(0.0 to 0.0, barLen to 0.0), bottomDiaMm, 0.0, bottomCount * nRibsX, cutMm = wire1.first?.totalCutMm ?: barLen, stock = wire1.first, basis = listOfNotNull(wire1.second))
        if (hasY) {
            val barLenY = lyMm - 2.0 * coverMm
            val wire3 = Detailing.stockWire(ribCode, "3", barLenY, bottomDiaYMm, fyMpa, fcuMpa, 0.0, false)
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
        if (oneWay) n += "The panel drawn is the case's own: ${ribCount} ribs at ${fmt(ribSpacingMm)} mm centres, ${fmt(lyMm)} mm wide. This sheet carries no paper frame and no fixed plot scale, so a wide panel makes a wide drawing rather than a smaller one; measure from the dimensions, not from the print"
        ex.notes(title, panelLeft + panelW, sheetH, "RIB ${fmt(ribWidthMm)} x ${fmt(hTot)} AT ${fmt(ribSpacingMm)} mm CENTRES", "", reviewNotes + n +
            (if (warnings.isEmpty()) emptyList() else listOf("WARNINGS:") + warnings.map { "- $it" }))
    }
}

/**
 * The door in the corridor.
 *
 * [ElementDxfDrawings.notes] and `sheet` inside that object are member extensions, and a member extension is only
 * callable where the object's dispatch receiver is in scope. So a public one is still unreachable from another file:
 * the soil-structure drawing could not see `sheet` and the first cut of this door compiled nowhere. A door with no
 * callers is a shape nobody tested, which is why the compiler found it and the prose did not.
 *
 * This is the same function, reachable from anywhere: the same parameters, the same defaults and the same returned
 * denominator, forwarding to the one implementation so the paper cannot be drawn two ways.
 */
fun DxfExporter.sheet(
    title: String,
    widthMm: Double,
    heightMm: Double,
    line1: String,
    line2: String,
    summaryLines: List<String> = emptyList(),
    topGap: Double = 0.0,
    titleBelowNotes: Boolean = false,
    drawingShareOfWidth: Double = 0.5,
    bandShareOfPaper: Double = 0.5,
    overflowLine: (Int) -> String = { n -> "$n more notes are printed in the report." }
): Int? = ElementDxfDrawings.sheetOn(
    this, title, widthMm, heightMm, line1, line2, summaryLines, topGap, titleBelowNotes,
    drawingShareOfWidth, bandShareOfPaper, overflowLine
)
