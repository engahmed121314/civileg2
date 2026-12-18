package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The take-down proved on the example the flow starts from: 3 storeys, bays 4.5 x 5.0, columns 30 x 60,
 * slab 140 mm, dead 6.0 kN/m2 (self weight 3.5 + 2.5 superimposed), live 2.0, beams 250 x 600 carrying no
 * wall load.
 *
 * The twelve columns get three distinct loads - interior 954 kN, edge 536 kN, corner 310 kN - and the two
 * totals at the end prove nothing was lost or counted twice between the slab and the footings.
 */
class PlanLoadPathExampleTest {

    private fun exampleState(): PlanState {
        val columnType = ColumnTypeDef(
            id = "C30x60",
            name = "C30x60",
            widthMm = 300.0,
            depthMm = 600.0,
            puKn = 1200.0,
            fcuMpa = 30.0,
            fyMpa = 400.0,
            code = DesignCode.ECP
        )
        val footingType = FootingTypeDef(
            id = "FT1",
            name = "FT1",
            pKn = 1200.0,
            serviceKn = 850.0,
            soilKpa = 150.0,
            colBMm = 300.0,
            colTMm = 600.0,
            fcuMpa = 30.0,
            fyMpa = 400.0,
            code = DesignCode.ECP
        )
        val elements = ArrayList<PlacedElement>()
        var id = 1
        for (i in 0..3) {
            for (j in 0..2) {
                elements += PlacedElement(id++, PlanElementKind.COLUMN, columnType.id, i, j)
            }
        }
        for (i in 0..3) {
            for (j in 0..2) {
                elements += PlacedElement(id++, PlanElementKind.FOOTING, footingType.id, i, j)
            }
        }
        return PlanState(
            grid = GridSpec(
                xSpansMm = listOf(4500.0, 4500.0, 4500.0),
                ySpansMm = listOf(5000.0, 5000.0)
            ),
            storeys = listOf(
                Storey(1, 3000.0, 600.0),
                Storey(2, 3000.0, 600.0),
                Storey(3, 3000.0, 600.0)
            ),
            activeStoreyId = 1,
            columnTypes = listOf(columnType),
            footingTypes = listOf(footingType),
            elements = elements
        )
    }

    private fun exampleInputs() = PlanLoadPath.Inputs(
        slabThicknessMm = 140.0,
        slabSuperimposedDeadKnm2 = 2.5,
        slabLiveKnm2 = 2.0,
        beamWidthMm = 250.0,
        beamDepthMm = 600.0,
        beamExtraDeadKnm = 0.0,
        beamExtraLiveKnm = 0.0,
        concreteUnitWeightKnm3 = 25.0,
        code = DesignCode.ECP
    )

    private fun close(expected: Double, actual: Double, tolerance: Double, what: String) =
        assertEquals(what, expected, actual, tolerance)

    @Test
    fun theExampleGivesTwelveColumnsAndThreeDistinctLoads() {
        val result = PlanLoadPath.compute(exampleState(), exampleInputs())

        assertEquals("columns", 12, result.columns.size)
        assertEquals("footings", 12, result.footings.size)
        // Six panels, seventeen beams per storey, three storeys.
        assertEquals("beams", 51, result.beams.size)
        assertTrue("no note on a complete plan: " + result.notes, result.notes.isEmpty())

        val interior = result.columns.first { it.gridI == 1 && it.gridJ == 1 }
        val edge = result.columns.first { it.gridI == 0 && it.gridJ == 1 }
        val corner = result.columns.first { it.gridI == 0 && it.gridJ == 0 }

        close(22.5, interior.tributaryAreaM2, 1e-9, "interior tributary area")
        close(527.4375, interior.deadKn, 0.001, "interior dead over three storeys")
        close(135.0, interior.liveKn, 0.001, "interior live over three storeys")
        close(662.4375, interior.serviceKn, 0.001, "interior service load")
        close(954.4125, interior.factoredKn, 0.001, "interior Pu under ECP 1.4 D + 1.6 L")

        close(11.25, edge.tributaryAreaM2, 1e-9, "edge tributary area")
        close(535.74, edge.factoredKn, 0.01, "edge Pu")

        close(5.625, corner.tributaryAreaM2, 1e-9, "corner tributary area")
        close(309.80625, corner.factoredKn, 0.001, "corner Pu")

        // Three loads, not one: the whole point of the take-down.
        assertEquals("three distinct factored loads", 3, setOf(interior.factoredKn, edge.factoredKn, corner.factoredKn).size)
    }

    @Test
    fun theFootingTakesTheColumnStandingOnItsNode() {
        val result = PlanLoadPath.compute(exampleState(), exampleInputs())
        val interiorFooting = result.footings.first { it.gridI == 1 && it.gridJ == 1 }
        close(662.4375, interiorFooting.serviceKn, 0.001, "interior footing service load")
        close(954.4125, interiorFooting.factoredKn, 0.001, "interior footing Pu")
        // 150 kPa of allowable bearing: the area the footing needs before its own weight is added.
        close(4.416, interiorFooting.serviceKn / 150.0, 0.01, "required footing area at 150 kPa")
    }

    @Test
    fun nothingIsLostOrCountedTwiceBetweenSlabAndFootings() {
        val result = PlanLoadPath.compute(exampleState(), exampleInputs())
        val dead = result.columns.sumOf { it.deadKn }
        val live = result.columns.sumOf { it.liveKn }

        // Per storey: slab 6 panels x 22.5 m2 x 6.0 = 810; beams 80.5 m x 2.875 = 231.4375; columns 12 x 13.5 = 162.
        close(3.0 * (810.0 + 231.4375 + 162.0), dead, 0.01, "total dead")
        // Live: 135 m2 x 2.0 per storey, three storeys.
        close(3.0 * 270.0, live, 0.01, "total live")
    }

    @Test
    fun aBayWithoutAColumnIsNamedRatherThanGuessed() {
        val state = exampleState()
        // Remove the column at (1,1): the four panels that met on it can no longer be carried there.
        val withoutOne = state.copy(elements = state.elements.filterNot {
            it.kind == PlanElementKind.COLUMN && it.gridI == 1 && it.gridJ == 1
        })
        val result = PlanLoadPath.compute(withoutOne, exampleInputs())
        assertTrue("a bay without a column is named", PlanLoadPath.Note.BAY_WITHOUT_COLUMN in result.notes)
        assertEquals("eleven columns", 11, result.columns.size)
        // Its footing has no column to take a load from, and says so instead of printing a zero.
        assertTrue("footing without a column is named", PlanLoadPath.Note.FOOTING_WITHOUT_COLUMN in result.notes)
    }

    @Test
    fun theWallLoadOnTheBeamReachesTheColumn() {
        val withWalls = PlanLoadPath.compute(
            exampleState(),
            exampleInputs().copy(beamExtraDeadKnm = 15.0, beamExtraLiveKnm = 5.0)
        )
        val interior = withWalls.columns.first { it.gridI == 1 && it.gridJ == 1 }
        // 9.5 m of beam framing into the column per storey, so 9.5 x 15 dead and 9.5 x 5 live, three storeys.
        close(527.4375 + 3.0 * 9.5 * 15.0, interior.deadKn, 0.001, "interior dead with wall load")
        close(135.0 + 3.0 * 9.5 * 5.0, interior.liveKn, 0.001, "interior live with wall load")
    }

    @Test
    fun theTakeDownRefusesAnEmptyPlanRatherThanPrintingZero() {
        val empty = PlanState()
        val result = PlanLoadPath.compute(empty, exampleInputs())
        assertTrue("nothing computed", result.isEmpty)
        assertTrue("and it says why", PlanLoadPath.Note.NO_GRID in result.notes)
    }

    @Test
    fun theTypedLoadIsShownNextToTheTakeDownRatherThanHidden() {
        val result = PlanLoadPath.compute(exampleState(), exampleInputs())
        val interior = result.columns.first { it.gridI == 1 && it.gridJ == 1 }
        // The type still says 1200 kN and the plan's own design still uses it: the page prints both so the gap
        // between 1200 and 954 is visible instead of the table quietly disagreeing with the design.
        assertEquals(1200.0, interior.typedPuKn ?: 0.0, 1e-9)
        val footing = result.footings.first { it.gridI == 1 && it.gridJ == 1 }
        assertEquals(1200.0, footing.typedPuKn ?: 0.0, 1e-9)
        assertEquals(850.0, footing.typedServiceKn ?: 0.0, 1e-9)
    }

    @Test
    fun eachTypeIsDesignedOnItsHeaviestElement() {
        val state = exampleState()
        val result = PlanLoadPath.compute(state, exampleInputs())
        val columns = PlanLoadPath.governingColumnLoads(state, result)
        val footings = PlanLoadPath.governingFootingLoads(state, result)
        // One type each, and the element that governs is the interior one: 954 kN, not the 1200 typed on the type.
        assertEquals(1, columns.size)
        assertEquals("C5", columns.getValue("C30x60").mark)
        close(954.4125, columns.getValue("C30x60").factoredKn, 0.001, "governing column Pu")
        assertEquals("F5", footings.getValue("FT1").mark)
        close(954.4125, footings.getValue("FT1").factoredKn, 0.001, "governing footing Pu")
        close(662.4375, footings.getValue("FT1").serviceKn, 0.001, "governing footing service")
    }
}
