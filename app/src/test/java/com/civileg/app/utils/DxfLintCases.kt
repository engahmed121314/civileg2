package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.SupportType
import com.civileg.app.domain.modeler.FrameDxfBuilder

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
/**
 * One sheet the lint examines.
 *
 * Two shapes, because not every sheet reaches the lint as a [DxfDrawable]. A sheet a page draws is a builder;
 * a sheet produced as DXF text - the frame modeler's, whose writer takes an Android Context and gets its content
 * from [FrameDxfBuilder] as a String - cannot be one, and leaving it out of the list entirely is how it went
 * unlinted. The lint parses text anyway (DxfLayoutLint.parse), so a text case needs no change in the lint.
 */
class LintCase private constructor(
    val name: String,
    private val drawable: (() -> DxfDrawable)?,
    private val text: (() -> String)?
) {
    constructor(name: String, build: () -> DxfDrawable) : this(name, build, null)

    /** The DXF text this case examines, from whichever shape it was built with. */
    fun render(exporter: DxfExporter): String =
        text?.invoke() ?: exporter.renderToString(drawable!!.invoke())

    companion object {
        fun ofText(name: String, build: () -> String) = LintCase(name, null, build)
    }
}

object DxfLintCases {

    // ---- Beam ----
    private val beam = listOf(
        LintCase("beam section 300x600") { ElementDxfDrawings.beamSection("BEAM B1", 300.0, 600.0, 25.0, 20.0, 4, 8.0, 150.0) },
        LintCase("beam elevation 5.0 m") { ElementDxfDrawings.beamElevation("BEAM B1", 5000.0, 600.0, 25.0, 20.0, 8.0, 150.0) },
        LintCase("beam sheet 300x600 span 5.0 m") {
            ElementDxfDrawings.beamSheet(
                "BEAM B1", 300.0, 600.0, 5000.0, 25.0, 20.0, 4, 16.0, 2, 8.0, 100.0, 200.0,
                fyMpa = 400.0, fcuMpa = 30.0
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
        LintCase("slab sheet 4.0 x 5.0 m") { ElementDxfDrawings.slabSheet("SLAB S1", 4000.0, 5000.0, 150.0, 20.0, 10.0, 150.0, 8.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.SBC) },
        LintCase("slab sheet square 4.0 x 4.0 m with top mesh") {
            ElementDxfDrawings.slabSheet("SLAB S2", 4000.0, 4000.0, 160.0, 20.0, 10.0, 125.0, 10.0, 125.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.SBC, topDiaMm = 10.0, topSpacingMm = 200.0)
        },
        // ECP with a span over the 12 m stock: mark 1 splits with ECP lap splices.
        LintCase("slab sheet ECP 14.0 x 5.0 m stock laps") {
            ElementDxfDrawings.slabSheet("SLAB S3", 14000.0, 5000.0, 150.0, 20.0, 12.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.ECP)
        },
        // ECP with a Ø40 main bar over the stock: no lapped schedule, the no-lap warning prints under the shape.
        LintCase("slab sheet ECP 14.0 m oversize bar no-lap warning") {
            ElementDxfDrawings.slabSheet("SLAB S4", 14000.0, 5000.0, 200.0, 20.0, 40.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.ECP)
        },
        // Scheduled path: the shared slab helper's lists drive the panel (stock split + 1.3 lb lap on the
        // 14 m mark, half the bottom bars cranked at 45 deg), one schedule row per piece.
        LintCase("slab sheet scheduled ECP laps and cranks") {
            ElementDxfDrawings.slabSheet("SLAB S5", 14000.0, 5000.0, 150.0, 20.0, 12.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.ECP, slabGroups = listOf(
                SlabBarDetailing.Group("1", 12, 34, SlabBarDetailing.Role.BOTTOM, 13960.0, clearSpanMm = 13960.0, crankRiseMm = 98.0, crankFraction = 0.5, barSpacingMm = 150.0),
                SlabBarDetailing.Group("2", 10, 70, SlabBarDetailing.Role.BOTTOM, 4960.0, clearSpanMm = 4960.0, crankRiseMm = 100.0, crankFraction = 0.5, barSpacingMm = 200.0)
            ), slabCtx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0))
        },
        // Scheduled path with an oversize ECP bar: geometric cut and the no-lap warning, no lapped pieces.
        LintCase("slab sheet scheduled ECP oversize no-lap warning") {
            ElementDxfDrawings.slabSheet("SLAB S6", 14000.0, 5000.0, 200.0, 20.0, 40.0, 150.0, 10.0, 200.0, fyMpa = 400.0, fcuMpa = 30.0, code = DesignCode.ECP, slabGroups = listOf(
                SlabBarDetailing.Group("1", 40, 34, SlabBarDetailing.Role.BOTTOM, 13960.0, barSpacingMm = 150.0)
            ), slabCtx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0))
        }
    )

    // ---- Flat slab typical panel ----
    // The sheet the flat slab page draws and nothing had ever linted: it was recorded in
    // dxf_lint_cases_baseline.json as a known gap until this case existed. The inputs are the ones
    // FlatSlabDxfSheetTest uses, so a layout regression shows up here as well as there.
    private val flatSlab = listOf(
        LintCase("flat slab typical panel 6.0 x 7.5 m") {
            val input = FlatSlabInput(
                panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
                lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
                dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
                columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
                liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
            )
            FlatSlabDxfSheet.typicalPanelSheet(
                input,
                CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input),
                "ECP 203", "fcu = 30.0 MPa (cube)"
            )
        }
    )

    // ---- Stairs ----
    // The stair section the stairs page draws, also recorded as a known gap until now. The call is the one
    // DxfExporterTest renders, kept identical so the two cannot drift apart.
    private val stairs = listOf(
        LintCase("stair section 3.9 m run 14 risers") {
            ElementDxfDrawings.stairSection(
                "STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0,
                treadCount = 13, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0
            )
        }
    )

    // ---- Wind load ----
    // The sheet the wind page exports, the third of the three that had never been linted. The summary lines are
    // the shapes WindLoadViewModel builds - a pressure and base shear, an overturning moment, the gust factor and
    // the Kz note - so the lint sees the text the page really prints rather than a placeholder.
    private val wind = listOf(
        LintCase("wind load sheet 45 m/s 12.0 x 20.0 m terrain C") {
            ElementDxfDrawings.windLoadSheet(
                title = "WIND LOAD",
                basicSpeedMs = 45.0, heightM = 12.0, widthM = 20.0, depthM = 15.0,
                designPressureKpa = 1.20, baseShearKn = 324.0, overturningMomentKnM = 1944.0,
                gustFactor = 1.90, kzAtTop = 1.10,
                exposureLabel = "B", terrainCategory = "C",
                summaryLines = listOf(
                    "TOP PRESSURE 1.20 kN/m2, BASE SHEAR 324.0 kN.",
                    "OVERTURNING MOMENT 1944.0 kN.m ABOUT THE BASE.",
                    "GUST FACTOR G = 1.900 (as entered).",
                    "Kz AT ROOF 1.10 - exposure B.",
                    "PRESSURES ARE THE DESIGN VALUES THIS CALC APPLIED. NO COMBINATION WITH DEAD OR LIVE LOAD IS DRAWN."
                )
            )
        }
    )

    // ---- Frame modeler ----
    // The sheet the frame page exports. FrameDxfExporter writes a File and needs a Context, so this case goes
    // through FrameDxfBuilder - the function that actually produces the text - and not through the writer.
    // The portal is the four-node frame the analysis tests solve, so a layout regression on the frame sheet
    // shows up with a name attached to it.
    private val frame = listOf(
        LintCase.ofText("frame modeler portal 6.0 m two columns") {
            val colSection = ConcreteSectionProps(300.0, 300.0, 25.0, 400.0, 50.0)
            val beamSection = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
            val nodes = listOf(
                FrameNode(1, 0.0, 0.0, SupportType.Fixed),
                FrameNode(2, 0.0, 4.0, SupportType.Free),
                FrameNode(3, 6.0, 4.0, SupportType.Free),
                FrameNode(4, 6.0, 0.0, SupportType.Fixed)
            )
            val members = listOf(
                FrameMember(1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Column, colSection, name = "LeftCol"),
                FrameMember(2, 2, 3, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection, name = "Beam"),
                FrameMember(3, 4, 3, FrameMaterialType.Concrete, FrameMemberType.Column, colSection, name = "RightCol")
            )
            FrameDxfBuilder.build(nodes, members, emptyList(), emptyList(), emptyList())
        }
    )

    // ---- Footing ----
    private val footing = listOf(
        LintCase("footing section 2.0 m") { ElementDxfDrawings.footingSection("FOOTING ISOLATED", 2000.0, 500.0, 75.0, 16.0, 150.0, 300.0) },
        LintCase("footing sheet 2.0 x 2.0 m") {
            ElementDxfDrawings.footingSheet("FOOTING SQ", 2000.0, 2000.0, 500.0, 75.0, 16.0, 200.0, 300.0, 500.0, fyMpa = 400.0, fcuMpa = 30.0)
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
                fyMpa = 400.0, fcuMpa = 30.0,
                reviewNotes = listOf(
                    "REVIEW ONLY - NOT A FABRICATION DETAIL",
                    "Cover 75 mm from the calc",
                    com.civileg.app.domain.calculations.detailing.HookGeometry.LEG_NOTE,
                    "Same bars both directions (the calc gives one spacing)",
                    "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing. Cut lengths PRELIMINARY; steel cost NOT ISSUED"
                )
            )
        },
        LintCase("footing sheet 1.8 x 2.6 m") {
            ElementDxfDrawings.footingSheet("FOOTING RECT", 1800.0, 2600.0, 600.0, 75.0, 16.0, 200.0, 300.0, 500.0, fyMpa = 400.0, fcuMpa = 30.0)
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
                listOf("note one")
            )
        },
        LintCase("strip 5.0 m under wall") {
            ElementDxfDrawings.stripSheet(
                "STRIP", 5000.0, 1500.0, 500.0, 50.0, emptyList(), 300.0,
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0), ElementDxfDrawings.SheetBar(12.0, 8, 207.0), ElementDxfDrawings.SheetBar(12.0, 25, 204.0),
                listOf("note one")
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
                400.0, 700.0, 60.0, 4, 20.0, 3, 20.0, 8.0, 150.0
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

    val all: List<LintCase> = beam + column + slab + flatSlab + stairs + wind + frame + footing + foundations + pile + plan + other + seismic
}
