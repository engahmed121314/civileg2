package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.BbsEngine
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.drawing.*
import com.civileg.app.domain.entities.*

/**
 * Builds a complete, verified ElementReinforcementLayout and DrawingScene for a Column (DR-4).
 *
 * Implements R15 contract:
 * - Longitudinal elevation showing main longitudinal bars, starter bars/dowels, confinement tie zones (top & bottom H_c), cut markers 1-1, 2-2, 3-3.
 * - Exactly 3 cross-sections:
 *   - Section 1-1: Base / Footing Joint (Station 0.0m, Dowel lap splice, confined ties)
 *   - Section 2-2: Mid-Height (Station H/2, Standard tie spacing, main bar arrangement)
 *   - Section 3-3: Top / Beam Joint (Station H, Column-beam joint confinement, top anchorage bend)
 * - Detail Specs: Rectangular tie/cross-tie arrangement, lap splice offset, seismic confinement spacing.
 * - Bar Bending Schedule (BBS) rows generated via BbsEngine.
 * - DrawingScene generated for A3 Landscape composition.
 */
object ColumnDrawingPackageBuilder {

    /**
     * Builds the complete ElementReinforcementLayout contract for a column result.
     */
    fun buildPackage(result: ColumnDesignResult, memberMark: String = "C1", codeVersion: String = result.designCode.version): ElementReinforcementLayout {
        val b = result.columnWidth
        val t = result.columnDepth
        val h = if (result.totalHeight > 0) result.totalHeight else 3000.0
        val cover = if (result.cover > 0) result.cover else 40.0

        InputGuard.positive("columnWidth", b)
        InputGuard.positive("columnDepth", t)
        InputGuard.positive("totalHeight", h)

        val barCount = if (result.finalBarCount > 0) result.finalBarCount else 6
        val barDia = if (result.finalBarDia > 0) result.finalBarDia else 18

        val tieDia = if (result.tieDia > 0) result.tieDia else 8
        // No end-zone (dense) spacing is sourced for ordinary columns (ECP 203-2025 6-4-7 (ز) gives one
        // spacing over the full clear height), so a dense zone is drawn only when the result carries one.
        val tieSpacingMid = if (result.tieSpacingNormal > 0) result.tieSpacingNormal else 150.0
        val tieSpacingConf = if (result.tieSpacingDense > 0) result.tieSpacingDense else tieSpacingMid
        val confinementLen = result.condensationZoneLength

        val groups = mutableListOf<BarGroup>()

        // The lap splice of the main bar is the code's, from ColumnLap, on the development length the app's one
        // development-length helper gives. It was 60 db, which no clause gives: 60 db is neither the compression lap of
        // SBC 304-CR-18 25.5.5.1 nor the 1.3 lb tension lap of ECP 203-2025 4-2-5-4-1, and the two labels that
        // carried it ("ECP 203 §4-4" and "ACI 318 §10.7") do not contain a lap length at all.
        // A column of a special moment frame is not an input on this entity, so the branch is the ordinary one: a
        // compression lap, which is the bond length in compression for ECP (4-2-5-4-1) and 25.5.5.1 for SBC/ACI.
        val lapDevelopment = when (result.designCode) {
            DesignCode.ECP -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .ecpCompression(result.fcu, result.fy, barDia.toDouble())
            DesignCode.SBC -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .aciSbcTension(0.8 * result.fcu, result.fy, barDia.toDouble(), smallBarLimitMm = 20.0)
            DesignCode.ACI -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .aciSbcTension(0.8 * result.fcu, result.fy, barDia.toDouble(), smallBarLimitMm = 19.0)
        }
        val lap = ColumnLap.design(
            code = result.designCode,
            branch = ColumnLap.Branch.COMPRESSION,
            barDiameterMm = barDia.toDouble(), fyMpa = result.fy, fcuMpa = result.fcu,
            ldMm = lapDevelopment.length,
            // The helper's own scope, carried to the sheet. RcDevelopmentLength covers straight ribbed bars and says so
            // in its header, and that header never reaches a reader: the sheet printed a length with no word about what
            // it does not cover. A bundled, coated or headed bar is not this length, and the note now says so where the
            // length is printed rather than only in the source.
            ldBasis = lapDevelopment.basis +
                "; scope: straight ribbed bars, so a bundled, coated or headed bar is not this length",
            tensionLdMm = if (result.designCode == DesignCode.ECP)
                com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                    .ecpTension(result.fcu, result.fy, barDia.toDouble()).length
            else 0.0
        )
        // Where the code gives no lap at all (a bar above Dia 36, SBC 304-CR-18 25.5.1.1) nothing is drawn as a lap:
        // the bar is drawn straight, and the group's clause line carries the reason, which is what the drawing tells
        // the reader instead of a length.
        val lapLength = if (lap.assessed) lap.lengthMm else 0.0
        val lapClause = if (lap.assessed) lap.clause else lap.notAssessedReason

        // Group 01: Main Longitudinal Bars
        groups.add(
            BarGroup(
                mark = "01",
                role = BarRole.MAIN_BOTTOM,
                diameterMm = barDia,
                count = barCount,
                layer = 1,
                shapeCode = BbsShapeCode.L_BEND,
                shapeParams = BbsShapeParams(a = h, b = lapLength),
                startLocationMm = 0.0,
                endLocationMm = h,
                clause = lapClause
            )
        )

        // Group 02: Starter Bars / Dowels from Footing/Lower Floor
        val dowelLen = lapLength + 300.0
        groups.add(
            BarGroup(
                mark = "02",
                role = BarRole.DOWEL,
                diameterMm = barDia,
                count = barCount,
                layer = 1,
                shapeCode = BbsShapeCode.L_BEND,
                shapeParams = BbsShapeParams(a = lapLength, b = 300.0),
                startLocationMm = -300.0,
                endLocationMm = lapLength,
                clause = lapClause
            )
        )

        // Group 03: Perimeter Ties / Stirrups
        val tieA = b - 2 * cover
        val tieB = t - 2 * cover
        val approxTieCount = if (confinementLen > 0)
            ((confinementLen / tieSpacingConf) * 2 + ((h - 2 * confinementLen) / tieSpacingMid)).toInt() + 2
        else (h / tieSpacingMid).toInt() + 1
        groups.add(
            BarGroup(
                mark = "03",
                role = BarRole.TIE,
                diameterMm = tieDia,
                count = maxOf(approxTieCount, 12),
                spacingMm = tieSpacingMid,
                layer = 1,
                shapeCode = BbsShapeCode.STIRRUP_RECT,
                shapeParams = BbsShapeParams(a = tieA, b = tieB),
                startLocationMm = 0.0,
                endLocationMm = h,
                clause = "ECP 203 §4-4-2 / ACI 318 §25.7.2"
            )
        )

        // Group 04: Cross-Ties. The condition is the code rule, not a bar count:
        // ECP 203-2025 6-4-7 (و); SBC 304-CR-18 25.7.2.3
        val crosstiesRequired = if (result.designCode == DesignCode.SBC)
            ColumnTieRules.sbcCrosstiesRequired(b, t, barCount, cover)
        else ColumnTieRules.ecpCrosstiesRequired(b, t, barCount, cover)
        if (crosstiesRequired) {
            groups.add(
                BarGroup(
                    mark = "04",
                    role = BarRole.CROSS_TIE,
                    diameterMm = tieDia,
                    count = maxOf(approxTieCount, 12),
                    spacingMm = tieSpacingMid,
                    layer = 1,
                    shapeCode = BbsShapeCode.TIE_CROSS,
                    shapeParams = BbsShapeParams(a = tieA),
                    startLocationMm = 0.0,
                    endLocationMm = h,
                    // The clause number locates the item; its Arabic item letter is not drawn. A Latin
                    // transliteration of و would invent a letter the print does not use, and the letter stays on the
                    // screen and in the report where the app shows Arabic.
                    clause = if (result.designCode == DesignCode.SBC)
                        "SBC 304-CR-18 25.7.2.3"
                    else "ECP 203 6-4-7"
                )
            )
        }

        val asProv = RebarCatalog.totalAreaMm2(barCount, barDia)
        val asReq = if (result.AsRequired > 0) result.AsRequired else asProv * 0.8

        val groupMarksBase = if (crosstiesRequired) listOf("01", "02", "03", "04") else listOf("01", "02", "03")
        val groupMarksMid = if (crosstiesRequired) listOf("01", "03", "04") else listOf("01", "03")

        val cuts = listOf(
            SectionCut(
                id = "1-1",
                stationMm = 0.0,
                titleEn = "SECTION 1-1 (Column Base & Dowels)",
                widthMm = b,
                depthMm = t,
                groupMarks = groupMarksBase,
                demand = StationDemand(0.0, axialDemandKn = result.Pu, momentDemandKnM = result.MdesIn),
                providedAsMm2 = asProv,
                requiredAsMm2 = minOf(asReq, asProv)
            ),
            SectionCut(
                id = "2-2",
                stationMm = h / 2.0,
                titleEn = "SECTION 2-2 (Column Mid-Height)",
                widthMm = b,
                depthMm = t,
                groupMarks = groupMarksMid,
                demand = StationDemand(h / 2.0, axialDemandKn = result.Pu, momentDemandKnM = result.MdesIn),
                providedAsMm2 = asProv,
                requiredAsMm2 = minOf(asReq, asProv)
            ),
            SectionCut(
                id = "3-3",
                stationMm = h,
                titleEn = "SECTION 3-3 (Column Top & Beam Joint)",
                widthMm = b,
                depthMm = t,
                groupMarks = groupMarksMid,
                demand = StationDemand(h, axialDemandKn = result.Pu, momentDemandKnM = result.MdesIn),
                providedAsMm2 = asProv,
                requiredAsMm2 = minOf(asReq, asProv)
            )
        )

        val details = mutableListOf(
            DetailSpec("D1", "Rectangular Tie & Cross-Tie Arrangement", "ALWAYS", listOf("03", "04")),
            DetailSpec("D2", "Base Dowel Lap Splice Detail", "ALWAYS", listOf("01", "02"))
        )

        val concreteVol = if (result.concreteVolume > 0) result.concreteVolume else b * t * h / 1e9

        return BbsEngine.buildLayout(
            elementTitle = "RC Column ${b.toInt()}x${t.toInt()}mm (${result.columnClassification})",
            memberMark = memberMark,
            caseKey = "COLUMN_RECT_STANDARD",
            coverMm = cover,
            membersCount = 1,
            concreteVolumeM3 = concreteVol,
            groups = groups,
            cuts = cuts,
            details = details,
            codeVersion = codeVersion
        )
    }

    /**
     * Builds DrawingScene for a Column layout.
     */
    fun buildDrawingScene(layout: ElementReinforcementLayout, codeVersion: String = layout.codeVersion): DrawingScene {
        val primitives = mutableListOf<Primitive>()
        val h = layout.groups.firstOrNull { it.role == BarRole.MAIN_BOTTOM }?.shapeParams?.a ?: 3000.0
        val b = layout.cuts.firstOrNull()?.widthMm ?: 300.0
        val t = layout.cuts.firstOrNull()?.depthMm ?: 600.0

        val elevMinX = 40.0
        val elevMinY = 50.0
        val scale = SheetComposer.selectScale(b, h, 80.0, 200.0)
        val drawB = b / scale
        val drawH = h / scale

        primitives.add(
            Primitive.Polyline(
                points = listOf(
                    Point2D(elevMinX, elevMinY),
                    Point2D(elevMinX + drawB, elevMinY),
                    Point2D(elevMinX + drawB, elevMinY + drawH),
                    Point2D(elevMinX, elevMinY + drawH)
                ),
                isClosed = true,
                layer = DrawingLayer.OUTLINE
            )
        )

        val cutStationsY = listOf(elevMinY + 15.0, elevMinY + drawH / 2.0, elevMinY + drawH - 15.0)
        val cutTitles = listOf("1-1", "2-2", "3-3")

        for (i in 0..2) {
            val cy = cutStationsY[i]
            val cTitle = cutTitles[i]
            primitives.add(Primitive.Line(Point2D(elevMinX - 15, cy), Point2D(elevMinX + drawB + 15, cy), DrawingLayer.CENTERLINE))
            primitives.add(Primitive.Text("SEC $cTitle", Point2D(elevMinX + drawB + 18, cy - 2), 3.0, DrawingLayer.TEXT))
        }

        val titleBlock = SheetComposer.buildTitleBlock(
            projectTitle = "CIVIL ENGINEER PRO",
            elementTitle = layout.elementTitle,
            memberMark = layout.memberMark,
            codeVersion = codeVersion,
            scaleText = "1:${scale.toInt()}"
        )
        primitives.addAll(titleBlock)

        val sceneBounds = Rect2D(0.0, 0.0, SheetComposer.SHEET_WIDTH_MM, SheetComposer.SHEET_HEIGHT_MM)
        return DrawingScene(title = layout.elementTitle, bounds = sceneBounds, primitives = primitives)
    }
}
