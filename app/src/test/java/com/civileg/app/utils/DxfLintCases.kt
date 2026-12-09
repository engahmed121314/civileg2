package com.civileg.app.utils

import com.civileg.app.domain.calculations.detailing.SlabBarDetailing

/**
 * Sample sheets checked by [DxfLayoutLintTest]. One entry per generated drawing.
 *
 * Page owners add their own sheets here: append a [LintCase] to the list for the page, using the
 * same call the page's ViewModel makes to build its DxfDrawable (real calc-sized numbers, one case
 * per drawing variant: each view/part, a square and a long plan, with and without optional bars).
 * The lint reports every overlapping text, text outside the sheet or in a title block that is not
 * its own, and every dimension line or leader that runs through text, with coordinates.
 */
class LintCase(val name: String, val build: () -> DxfDrawable)

object DxfLintCases {

    // ---- Beam ----
    private val beam = listOf(
        LintCase("beam section 300x600") { ElementDxfDrawings.beamSection("BEAM B1", 300.0, 600.0, 25.0, 20.0, 4, 8.0, 150.0) },
        LintCase("beam elevation 5.0 m") { ElementDxfDrawings.beamElevation("BEAM B1", 5000.0, 600.0, 25.0, 20.0, 8.0, 150.0) },
        LintCase("beam sheet 300x600 span 5.0 m") {
            ElementDxfDrawings.beamSheet(
                "BEAM B1", 300.0, 600.0, 5000.0, 25.0, 20.0, 4, 16.0, 2, 8.0, 100.0, 200.0,
                fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        }
    )

    // ---- Column ----
    private val column = listOf(
        LintCase("column section 300x500") { ElementDxfDrawings.columnSection("COLUMN C1", 300.0, 500.0, 40.0, 16.0, 8, 8.0, 200.0) },
        LintCase("column section circular D400") { ElementDxfDrawings.columnSectionCircular("COLUMN C2", 400.0, 40.0, 16.0, 8, 8.0, 200.0) },
        LintCase("column sheet 300x500 H 3.0 m with warnings") { ElementDxfDrawings.columnSheet("COLUMN C1", 300.0, 500.0, 3000.0, 40.0, 16.0, 8, 8.0, 200.0, 400.0, warnings = listOf("Slenderness ratio 42 exceeds the 34 limit: second-order effects are not computed on this sheet", "Tie volume 0.21% of the concrete volume is below the 0.25% minimum")) }
    )

    // ---- Slab ----
    private val slab = listOf(
        LintCase("slab section span 4.0 m") { ElementDxfDrawings.slabSection("SLAB S1", 4000.0, 150.0, 20.0, 10.0, 150.0, 8.0) },
        LintCase("slab sheet 4.0 x 5.0 m") { ElementDxfDrawings.slabSheet("SLAB S1", 4000.0, 5000.0, 150.0, 20.0, 10.0, 150.0, 8.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP") },
        LintCase("slab sheet square 4.0 x 4.0 m with top mesh") {
            ElementDxfDrawings.slabSheet("SLAB S2", 4000.0, 4000.0, 160.0, 20.0, 10.0, 125.0, 10.0, 125.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP", topDiaMm = 10.0, topSpacingMm = 200.0)
        },
        // ECP (fcCylMpa = 0) with a span over the 12 m stock: mark 1 splits with ECP lap splices.
        LintCase("slab sheet ECP 14.0 x 5.0 m stock laps") {
            ElementDxfDrawings.slabSheet("SLAB S3", 14000.0, 5000.0, 150.0, 20.0, 12.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP")
        },
        // ECP with a Ø40 main bar over the stock: no lapped schedule, the no-lap warning prints under the shape.
        LintCase("slab sheet ECP 14.0 m oversize bar no-lap warning") {
            ElementDxfDrawings.slabSheet("SLAB S4", 14000.0, 5000.0, 200.0, 20.0, 40.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP")
        },
        // Scheduled path: the shared slab helper's lists drive the panel (stock split + 1.3 lb lap on the
        // 14 m mark, half the bottom bars cranked at 45 deg), one schedule row per piece.
        LintCase("slab sheet scheduled ECP laps and cranks") {
            ElementDxfDrawings.slabSheet("SLAB S5", 14000.0, 5000.0, 150.0, 20.0, 12.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP", slabGroups = listOf(
                SlabBarDetailing.Group("1", 12, 34, SlabBarDetailing.Role.BOTTOM, 13960.0, clearSpanMm = 13960.0, crankRiseMm = 98.0, crankFraction = 0.5, barSpacingMm = 150.0),
                SlabBarDetailing.Group("2", 10, 70, SlabBarDetailing.Role.BOTTOM, 4960.0, clearSpanMm = 4960.0, crankRiseMm = 100.0, crankFraction = 0.5, barSpacingMm = 200.0)
            ), slabCtx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0))
        },
        // Scheduled path with an oversize ECP bar: geometric cut and the no-lap warning, no lapped pieces.
        LintCase("slab sheet scheduled ECP oversize no-lap warning") {
            ElementDxfDrawings.slabSheet("SLAB S6", 14000.0, 5000.0, 200.0, 20.0, 40.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP", slabGroups = listOf(
                SlabBarDetailing.Group("1", 40, 34, SlabBarDetailing.Role.BOTTOM, 13960.0, barSpacingMm = 150.0)
            ), slabCtx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0))
        }
    )

    // ---- Footing ----
    private val footing = listOf(
        LintCase("footing section 2.0 m") { ElementDxfDrawings.footingSection("FOOTING ISOLATED", 2000.0, 500.0, 75.0, 16.0, 150.0, 300.0) },
        LintCase("footing sheet 2.0 x 2.0 m") {
            ElementDxfDrawings.footingSheet("FOOTING SQ", 2000.0, 2000.0, 500.0, 75.0, 16.0, 200.0, 300.0, 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC")
        },
        // The sheet from the field report: the 2.0 x 2.0 m footing as the app draws it when the review notes are on
        // it. The notes are the ones FootingViewModel passes on the real export path, not text written to look like
        // the screenshot, and the schedule total row is drawn by footingSheet itself, so this case draws the same
        // sheet that was photographed rather than the same element with an empty notes block.
        LintCase("footing sheet 2.0 x 2.0 m with the review notes") {
            ElementDxfDrawings.footingSheet(
                title = "FOOTING ISOLATED",
                widthMm = 2000.0, lengthMm = 2000.0, thicknessMm = 500.0,
                coverMm = 75.0, barDiaMm = 16.0, barSpacingMm = 200.0,
                columnWidthMm = 300.0, columnDepthMm = 500.0,
                fyMpa = 400.0, fcuMpa = 30.0, code = "SBC",
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Cover 75 mm from the calc",
                    "Bar values: SBC 304-CR-2018 Table 25.3.1 (90 deg hook 12 db, bend 6 db)",
                    "Same bars both directions (the calc gives one spacing)",
                    "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing. Cut lengths PRELIMINARY; steel cost NOT ISSUED"
                )
            )
        },
        LintCase("footing sheet 1.8 x 2.6 m") {
            ElementDxfDrawings.footingSheet("FOOTING RECT", 1800.0, 2600.0, 600.0, 75.0, 16.0, 200.0, 300.0, 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC")
        },
        // ECP footing wider than the 12 m stock: both mesh marks split with ECP lap splices (layout exercise of the segment lines).
        LintCase("footing sheet ECP 14.0 m stock laps") {
            ElementDxfDrawings.footingSheet("FOOTING ECP", 14000.0, 14000.0, 800.0, 75.0, 16.0, 200.0, 600.0, 600.0, fyMpa = 400.0, fcuMpa = 30.0, code = "ECP")
        },
        LintCase("combined footing 5.5 m") {
            ElementDxfDrawings.combinedFootingSection(
                "FOOTING COMBINED", 5500.0, 700.0, 75.0, 16.0, 150.0, 400.0, listOf(250.0, 3250.0),
                widthMm = 2500.0, longBottomCount = 14, transCount = 24, transDiaMm = 14.0, topCount = 10, topDiaMm = 14.0
            )
        }
    )

    // ---- Pile ----
    private val pile = listOf(
        LintCase("pile elevation D600 L 12 m") { ElementDxfDrawings.pileElevation("PILE BORED", 12000.0, 600.0, 75.0, 16.0, 8, 8.0, 200.0) },
        LintCase("pile cap 2x2 D600 2.6 x 2.6 m with warnings") {
            ElementDxfDrawings.pileCapSheet(
                "PILE BORED", 2600.0, 2600.0, 900.0, 600.0, "2x2", 4, 1500.0, 400.0, 400.0,
                16, 16.0, 160.0, 12000.0, 75.0, 16.0, 8, 8.0, 200.0,
                warnings = listOf(
                    "Pile group efficiency 0.78: the group capacity is the single-pile capacity times this factor",
                    "Cap reinforcement is from the flexural check only; punching shear around the column is not on this sheet"
                )
            )
        }
    )

    // ---- Raft, strip, strap, rib ----
    private val foundations = listOf(
        LintCase("raft 6.0 x 3.0 m with section") {
            ElementDxfDrawings.raftSheet(
                "RAFT", 6000.0, 3000.0, 600.0, 50.0,
                listOf(Triple(1000.0, 1500.0, Pair(400.0, 400.0)), Triple(5000.0, 1500.0, Pair(400.0, 400.0))),
                listOf(ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0,
                    ElementDxfDrawings.SheetBar(16.0, 21, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0))),
                listOf("note one")
            )
        },
        LintCase("strip 6.0 m two columns") {
            ElementDxfDrawings.stripSheet(
                "STRIP", 6000.0, 1000.0, 700.0, 50.0,
                listOf(Triple(1000.0, 400.0, 400.0), Triple(5000.0, 400.0, 400.0)), 300.0,
                ElementDxfDrawings.SheetBar(16.0, 6, 180.0), ElementDxfDrawings.SheetBar(12.0, 5, 200.0), ElementDxfDrawings.SheetBar(12.0, 31, 193.0),
                listOf("note one"), code = "SBC"
            )
        },
        LintCase("strip 5.0 m under wall") {
            ElementDxfDrawings.stripSheet(
                "STRIP", 5000.0, 1500.0, 500.0, 50.0, emptyList(), 300.0,
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0), ElementDxfDrawings.SheetBar(12.0, 8, 207.0), ElementDxfDrawings.SheetBar(12.0, 25, 204.0),
                listOf("note one"), code = "SBC"
            )
        },
        // Soil-structure sheet from the page: plan, section with the water table, and the contact-pressure diagram.
        // Three cases on purpose: q_max under q_allow, q_max level with q_allow (the two labels then share a row and
        // have to stack), and q_min negative with no q_allow entered (the bar dips below the baseline).
        LintCase("soil structure 2.5 x 2.0 m with water table") {
            ElementDxfDrawings.soilStructureSheet(
                "SOIL-STRUCTURE (ECP)", 2500.0, 2000.0, 600.0, 1500.0, 400.0, 600.0, 2.0, 180.0, 120.0, 200.0,
                listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "q_max and q_min are the contact pressures from statics at the entered load and moment; the calculation produces no ultimate bearing capacity. q_allow is the entered allowable pressure."
                )
            )
        },
        LintCase("soil structure q_max level with q_allow") {
            ElementDxfDrawings.soilStructureSheet(
                "SOIL-STRUCTURE (SBC)", 2500.0, 2000.0, 600.0, 1500.0, 400.0, 600.0, 1.2, 190.0, 150.0, 200.0,
                listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        },
        LintCase("soil structure uplift, no q_allow entered") {
            ElementDxfDrawings.soilStructureSheet(
                "SOIL-STRUCTURE (ACI)", 2500.0, 2000.0, 600.0, 1500.0, 400.0, 600.0, null, 180.0, -60.0, 0.0,
                listOf("REVIEW ONLY - NOT A FABRICATION DETAIL", "Water table depth not entered: no water line is drawn.")
            )
        },
        // ECP strip longer than the 12 m stock: the longitudinal bars split with ECP lap splices.
        LintCase("strip ECP 20.0 m stock laps") {
            ElementDxfDrawings.stripSheet(
                "STRIP (ECP)", 20000.0, 1200.0, 700.0, 50.0,
                listOf(Triple(4000.0, 400.0, 400.0), Triple(12000.0, 400.0, 400.0)), 300.0,
                ElementDxfDrawings.SheetBar(16.0, 6, 180.0), ElementDxfDrawings.SheetBar(16.0, 6, 180.0), ElementDxfDrawings.SheetBar(12.0, 98, 202.0),
                listOf("note one"), fyMpa = 400.0, fcuMpa = 30.0, code = "ECP"
            )
        }
    )

    // ---- Walls, tanks, steel ----
    private val other = listOf(
        // Wall-opening sheet from the page: the elevation with the opening where the calculation put it, the lintel
        // section with its bars, and the schedule. Two cases: a calculated lintel, and a code that produced none.
        LintCase("wall opening 5.0 x 3.0 m with lintel and warnings") {
            ElementDxfDrawings.wallOpeningSheet(
                title = "WALL OPENING (ECP)", codeLabel = "ECP 203-2025",
                wallLengthMm = 5000.0, wallHeightMm = 3000.0, wallThicknessMm = 250.0,
                openingWidthMm = 1000.0, openingHeightMm = 2000.0, openingFromBaseMm = 800.0,
                openingOffsetLeftMm = 2000.0, coverMm = 25.0,
                lintelDepthMm = 200.0, lintelBarCount = 3, lintelBarDiaMm = 12.0,
                stirrupDiaMm = 8.0, stirrupLegs = 2, stirrupSpacingMm = 150.0,
                verticalMeshDiaMm = 8.0, verticalMeshSpacingMm = 200.0,
                horizontalMeshDiaMm = 8.0, horizontalMeshSpacingMm = 200.0,
                spanToDepth = 10.0, fcuMpa = 25.0, fyMpa = 360.0, fcLabel = "f'cu",
                verticalRowEn = "walls not exceeding 100 mm thick",
                notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL"),
                warnings = listOf("The load above the opening is a factored line load the engineer entered.")
            )
        },
        LintCase("wall opening 3.2 x 2.8 m no lintel section") {
            ElementDxfDrawings.wallOpeningSheet(
                title = "WALL OPENING (ACI)", codeLabel = "ACI 318-19",
                wallLengthMm = 3200.0, wallHeightMm = 2800.0, wallThicknessMm = 200.0,
                openingWidthMm = 900.0, openingHeightMm = 2100.0, openingFromBaseMm = 0.0,
                openingOffsetLeftMm = 1150.0, coverMm = 20.0,
                lintelDepthMm = 0.0, lintelBarCount = 0, lintelBarDiaMm = 0.0,
                stirrupDiaMm = 0.0, stirrupLegs = 0, stirrupSpacingMm = 0.0,
                verticalMeshDiaMm = 0.0, verticalMeshSpacingMm = 0.0,
                horizontalMeshDiaMm = 0.0, horizontalMeshSpacingMm = 0.0,
                spanToDepth = 0.0, fcuMpa = 30.0, fyMpa = 420.0, fcLabel = "f'c",
                notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL", "This code's calculation produced no lintel section: the section view carries no bars.")
            )
        },
        LintCase("wall elevation 4.0 x 3.0 m") { ElementDxfDrawings.wallElevation("WALL W1", 4000.0, 3000.0, 25.0, 12.0, 200.0, 10.0, 200.0, thicknessMm = 200.0) },
        LintCase("retaining wall 3.0 m stem") { ElementDxfDrawings.retainingWallSection("RETAINING WALL", 2400.0, 400.0, 3000.0, 300.0, 50.0, 16.0, 200.0) },
        LintCase("tank section 4.0 x 3.0 m with warnings") { ElementDxfDrawings.tankSection("TANK", 4000.0, 3000.0, 250.0, 40.0, 12.0, 150.0, warnings = listOf("Wall thickness 250 mm is below the 300 mm minimum for the declared capacity: the design is a conservative estimate", "Crack width is not computed on this sheet")) },
        LintCase("steel I section with warnings") { ElementDxfDrawings.steelISection("IPE 300", 300.0, 150.0, 7.1, 10.7, warnings = listOf("Slender section: Q factors applied, local buckling governs at the supports", "Utilization is a preliminary check; the connection is not designed on this sheet")) },
        LintCase("base plate 400 x 400") { ElementDxfDrawings.basePlate("BASE PLATE", 400.0, 400.0, 25.0, 20.0, 4, 200.0, 200.0) },
        LintCase("strap footing 5.0 m") {
            ElementDxfDrawings.strapFootingSheet(
                "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
                ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
                ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
                400.0, 700.0, 60.0, 4, 20.0, 3, 20.0, 8.0, 150.0, code = "SBC"
            )
        },
        LintCase("rib slab 6.0 x 5.0 m") {
            ElementDxfDrawings.ribSheet(
                "RIB SLAB", 6000.0, 5000.0, 600.0, 120.0, 250.0, 70.0, 800.0, 300.0, 25.0, 16.0, 3, 8.0, 150.0,
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, fyMpa = 400.0, fcuMpa = 30.0,
                warnings = listOf(
                    "Rib width 120 mm is below the 150 mm minimum for a two-way ribbed slab: the ribs are checked as a one-way strip",
                    "Deflection is a deemed-to-satisfy ratio only; the calculated deflection is not computed on this sheet"
                )
            )
        }
    )


    // ---- 2D plan ----
    private val plan = listOf(
        LintCase("plan 2d, 3x2 grid, quantities schedule") {
            val state = com.civileg.app.domain.plan2d.PlanState(
                grid = com.civileg.app.domain.plan2d.GridSpec.uniform(3, 5000.0, 2, 4000.0),
                elements = listOf(
                    com.civileg.app.domain.plan2d.PlacedElement(1, com.civileg.app.domain.plan2d.PlanElementKind.COLUMN, "c1", 0, 0),
                    com.civileg.app.domain.plan2d.PlacedElement(2, com.civileg.app.domain.plan2d.PlanElementKind.FOOTING, "f1", 0, 0)
                )
            )
            val table = com.civileg.app.domain.plan2d.PlanQuantities.PlanQuantityTable(
                elements = listOf(
                    com.civileg.app.domain.plan2d.PlanQuantities.ElementRow("C1", com.civileg.app.domain.plan2d.PlanElementKind.COLUMN, "COL 300x500", 0.45, 4.8, 52.3, true),
                    com.civileg.app.domain.plan2d.PlanQuantities.ElementRow("F1", com.civileg.app.domain.plan2d.PlanElementKind.FOOTING, "FTG 2200x2200", 2.42, 4.4, 78.1, false)
                ),
                bbs = emptyList(), byDiameter = emptyList(),
                totalConcreteM3 = 2.87, totalFormworkM2 = 9.2, totalBbsSteelKg = 130.4,
                failures = emptyList(),
                columnSizes = mapOf("c1" to (300.0 to 500.0)),
                footingSizes = mapOf("f1" to (2200.0 to 2200.0))
            )
            com.civileg.app.domain.plan2d.PlanDxfBuilder(
                state, table.columnSizes, table.footingSizes, quantities = table
            )
        }
    )

    // ---- Seismic ----
    private val seismic = listOf(
        // The page's own run: 5 storeys at 3.0 m, W = 5000 kN, zone 3, soil C, R 5.00 with 6-8-2-2 unconfirmed.
        LintCase("seismic sheet ECP 5 storeys 3.0 m W 5000 kN") {
            SeismicDxfSheet.build(SeismicSheetFixtures.ecpFiveStoreys())!!
        },
        // A taller building: the elevation scale drops and the storey table grows, the layout the lint must hold too.
        LintCase("seismic sheet ECP 20 storeys 3.0 m W 20000 kN") {
            SeismicDxfSheet.build(SeismicSheetFixtures.ecp(storeys = 20, storeyHeightM = 3.0, weightKn = 20000.0))!!
        },
        // Storeys of different heights: the elevation's levels are uneven and the result table has to say the storey
        // height varies instead of printing one of them.
        LintCase("seismic sheet ECP 3 storeys 3.0 4.0 3.0 m W 3000 kN") {
            SeismicDxfSheet.build(SeismicSheetFixtures.ecpVariedHeights(listOf(3.0, 4.0, 3.0), 3000.0))!!
        }
    )

    // ---- Wind load ----
    // The sheet from the wind-load page: the elevation with an arrow per storey, the storey table, and the block that
    // names the code. Two cases: a five-storey building with a shape the calculation does not read, and a 25-storey
    // tower whose storey table runs long.
    private val wind = listOf(
        LintCase("wind load 15.0 x 20.0 m five storeys") {
            ElementDxfDrawings.windLoadSheet(
                title = "WIND LOAD (SBC 301)", codeLabel = "SBC 301-CR-2018",
                buildingWidthM = 15.0, buildingHeightM = 20.0, basicSpeedMs = 30.0, exposureLabel = "C",
                kzt = 1.0, kd = 0.85, gustFactor = 0.85, qhKpa = 0.61,
                extWindwardKpa = 0.65, extLeewardKpa = -0.32, extSideKpa = -0.45, extRoofKpa = -0.58,
                internalKpa = 0.11, netWindwardKpa = 0.54, netLeewardKpa = -0.21,
                baseShearKn = 123.4, overturningKnM = 1234.5,
                importanceEntered = 1.0, partiallyEnclosed = false,
                storeys = (1..5).map {
                    ElementDxfDrawings.WindStorey(
                        level = it, heightM = 4.0 * it, velocityMs = 30.0 + it,
                        dynamicPressureKpa = 0.55 + 0.01 * it, externalPressureKpa = 0.6 + 0.01 * it,
                        netPressureKpa = 0.44 + 0.02 * (it - 1)
                    )
                },
                notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        },
        LintCase("wind load 20.0 x 100.0 m twenty-five storeys") {
            ElementDxfDrawings.windLoadSheet(
                title = "WIND LOAD (SBC 301)", codeLabel = "SBC 301-CR-2018",
                buildingWidthM = 20.0, buildingHeightM = 100.0, basicSpeedMs = 50.0, exposureLabel = "D",
                kzt = 1.1, kd = 0.85, gustFactor = 1.02, qhKpa = 1.85,
                extWindwardKpa = 1.92, extLeewardKpa = -0.74, extSideKpa = -1.29, extRoofKpa = -1.66,
                internalKpa = 0.33, netWindwardKpa = 1.59, netLeewardKpa = -0.41,
                baseShearKn = 2450.7, overturningKnM = 98432.1,
                importanceEntered = 1.15, partiallyEnclosed = false,
                storeys = (1..25).map {
                    ElementDxfDrawings.WindStorey(
                        level = it, heightM = 4.0 * it, velocityMs = 40.0 + 0.4 * it,
                        dynamicPressureKpa = 1.0 + 0.03 * it, externalPressureKpa = 1.1 + 0.03 * it,
                        netPressureKpa = 0.9 + 0.03 * it
                    )
                },
                notes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        }
    )

    // ---- Concrete mix ----
    // The sheet from the concrete mix page: four proportion bars, the trial batch table and the block that says which
    // numbers were entered and which the calculation chose. Two cases: a plain mix, and one with an admixture, an
    // exposure limit that bound and a w/c between two table rows.
    private val concreteMix = listOf(
        LintCase("concrete mix 400 180 700 1100") {
            ElementDxfDrawings.concreteMixSheet(
                title = "CONCRETE MIX DESIGN", codeLabel = "ACI 211.1",
                targetStrengthMpa = 30.0, requiredStrengthMpa = 38.5,
                waterCementRatio = 0.432, effectiveWcRatio = 0.432,
                wcBracket = ElementDxfDrawings.MixTableBracket(35.0, 0.45, 40.0, 0.42),
                wcLimitedByExposureTo = null, cementRaisedToExposureMinimum = null,
                waterContentBeforeLimit = null, coarseSizeTabulated = true,
                cementContent = 400.0, waterContent = 180.0, fineAggContent = 700.0, coarseAggContent = 1100.0,
                airContentPct = 2.0, admixtureContent = 0.0, unitWeight = 2380.0,
                mixRatio = "1 : 1.75 : 2.75",
                cementTypeLabel = "Ordinary Portland Cement", exposureLabel = "Severe",
                slumpMm = 100.0, slumpEntered = true,
                batch = ElementDxfDrawings.ConcreteMixBatch(0.05, 20.0, 9.0, 35.0, 55.0, 0.0, 0.0),
                notes = listOf("REVIEW ONLY - NOT A FABRICATION OR A BATCHING INSTRUCTION")
            )
        },
        LintCase("concrete mix admixture, exposure limits, interpolated w/c") {
            ElementDxfDrawings.concreteMixSheet(
                title = "CONCRETE MIX DESIGN", codeLabel = "ACI 211.1",
                targetStrengthMpa = 40.0, requiredStrengthMpa = 47.2,
                waterCementRatio = 0.362, effectiveWcRatio = 0.325,
                wcBracket = ElementDxfDrawings.MixTableBracket(45.0, 0.38, 50.0, 0.35),
                wcLimitedByExposureTo = 0.45, cementRaisedToExposureMinimum = 350.0,
                waterContentBeforeLimit = 255.3, coarseSizeTabulated = false,
                cementContent = 550.0, waterContent = 199.0, fineAggContent = 640.0, coarseAggContent = 1080.0,
                airContentPct = 1.0, admixtureContent = 11.0, unitWeight = 2469.0,
                mixRatio = "1 : 1.16 : 1.96",
                cementTypeLabel = "Sulfate Resisting Cement", exposureLabel = "Very Severe (aggressive)",
                slumpMm = 150.0, slumpEntered = true,
                batch = ElementDxfDrawings.ConcreteMixBatch(0.05, 27.5, 9.95, 32.0, 54.0, 0.55, 1.2),
                notes = listOf("REVIEW ONLY - NOT A FABRICATION OR A BATCHING INSTRUCTION", "Superplasticizer: water -20%, effective w/c = 0.325")
            )
        }
    )

    // ---- Rebar tool: one sheet per tab ----
    private val rebar = listOf(
        LintCase("rebar weight 16 mm 12.0 m x 40") {
            ElementDxfDrawings.rebarWeightSheet(
                "REBAR WEIGHT TAKE-OFF", "MASS FROM THE BAR'S NOMINAL MASS PER METRE",
                16.0, 12.0, 40, 1.5783, 480.0, 757.58,
                notes = listOf("REVIEW ONLY - A WEIGHT TAKE-OFF, NOT A CUTTING LIST")
            )
        },
        LintCase("rebar development length 16 mm ACI bottom bar") {
            ElementDxfDrawings.rebarDevLengthSheet(
                "DEVELOPMENT LENGTH", "ACI 318", 16.0, 360.0, 25.0, false, 1.0,
                920.0, 920.0, 1.0, 1.0, 1.0,
                notes = listOf("REVIEW ONLY - A DEVELOPMENT LENGTH, NOT A FABRICATION DETAIL")
            )
        },
        LintCase("rebar lap splice 16 mm tension") {
            ElementDxfDrawings.rebarLapSheet(
                "LAP SPLICE LENGTH", "ACI 318", 16.0, "TENSION", 640.0, 1.0, 640.0,
                notes = listOf("REVIEW ONLY - A LAP LENGTH, NOT A FABRICATION DETAIL")
            )
        },
        LintCase("rebar schedule beam two marks") {
            ElementDxfDrawings.rebarScheduleSheet(
                "BAR BENDING SCHEDULE", "MASS FROM THE BAR'S NOMINAL MASS PER METRE", "BEAM",
                listOf(
                    ElementDxfDrawings.RebarScheduleRow("1", 16, 40, 5.00, 200.00, 1.5783, 315.66, "straight", "bottom main"),
                    ElementDxfDrawings.RebarScheduleRow("2", 10, 80, 4.00, 320.00, 0.6165, 197.29, "stirrup", "stirrups")
                ),
                120, 512.95,
                notes = listOf("REVIEW ONLY - A SCHEDULE, NOT A CUTTING LIST")
            )
        },
        LintCase("rebar crack width 16 mm at 150 mm") {
            ElementDxfDrawings.rebarCrackSheet(
                "CRACK WIDTH", "ECP 203", 16.0, 0.28, 0.30, true, 200.0, 150.0, 50.0,
                notes = listOf("REVIEW ONLY - A CRACK WIDTH CHECK, NOT A SERVICEABILITY VERDICT FOR THE MEMBER")
            )
        }
    )

    val all: List<LintCase> = beam + column + slab + footing + foundations + pile + plan + other + seismic + wind + concreteMix + rebar
}
