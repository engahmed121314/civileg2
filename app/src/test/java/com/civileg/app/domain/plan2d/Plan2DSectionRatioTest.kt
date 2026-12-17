package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ratio the section prints is the design's own number, and the flags on it are the plan's own thresholds.
 *
 * Three claims are tested here rather than on the screen, because each is a claim about a number: the ratio is the
 * one the member's design reported rather than a second one formed on this page, a column's ratio is the same number
 * the plan's table prints for it, and a member with no design carries neither a ratio nor a flag.
 */
class Plan2DSectionRatioTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val section = Plan2DSection(engine)
    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)
    private val storey = Storey(1, 3000.0, 600.0)

    private fun plan(withTypes: Boolean = true): PlanState {
        val state = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            storeys = listOf(storey),
            activeStoreyId = storey.id,
            prices = MaterialPrices(),
            columnTypes = if (withTypes) listOf(col) else emptyList(),
            footingTypes = if (withTypes) listOf(ftg) else emptyList()
        )
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
        return state
    }

    @Test
    fun `a footing carries the ratio its own design reported, in the plan's format`() {
        val drawing = section.build(plan(), SectionSettings())
        val footing = drawing.members.first { it.kind == Plan2DSection.Kind.FOOTING }

        val design = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED,
            p = ftg.pKn, ps = ftg.serviceKn, fcu = ftg.fcuMpa, fy = ftg.fyMpa,
            soil = ftg.soilKpa, colB = ftg.colBMm, colT = ftg.colTMm, code = ftg.code
        )

        assertEquals(design.utilizationRatio, footing.facts.utilization!!, 1e-9)
        assertEquals(PlanDrawing.ratioFmt(design.utilizationRatio), footing.facts.ratioText)
    }

    @Test
    fun `a column carries the ratio the plan's table prints for it, from the same function`() {
        val state = plan()
        val drawing = section.build(state, SectionSettings())
        val column = drawing.members.first { it.kind == Plan2DSection.Kind.COLUMN }

        val row = PlanQuantities(engine).compute(state).elements.first { it.kind == PlanElementKind.COLUMN }
        val design = engine.designColumn(
            width = col.widthMm, depth = col.depthMm, pu = col.puKn,
            fcu = col.fcuMpa, fy = col.fyMpa, code = col.code, clearHeight = storey.clearHeightMm!!
        )

        // One number on both sheets: the table's row and the section's member are the same ratio.
        assertEquals(row.utilization!!, column.facts.utilization!!, 1e-9)
        assertEquals(PlanElementReport.columnUtilization(design)!!, column.facts.utilization!!, 1e-9)
        // And it is the max of the three terms, not the axial one alone.
        assertTrue(column.facts.utilization!! >= design.appliedAxial / design.axialCapacity - 1e-9)
    }

    @Test
    fun `a member with no design carries no ratio and no flag`() {
        val drawing = section.build(plan(withTypes = false), SectionSettings())

        assertTrue(drawing.members.isNotEmpty())
        for (member in drawing.members) {
            assertTrue(member.facts.verdict is Plan2DSection.Verdict.NotDesigned)
            assertNull(member.id, member.facts.utilization)
            assertNull(member.id, member.facts.ratioText)
            assertTrue(member.id, member.facts.risks.isEmpty())
        }
    }

    @Test
    fun `a flag is present exactly when the number it is about reaches its threshold`() {
        val drawing = section.build(plan(), SectionSettings())

        for (member in drawing.members) {
            val ratio = member.facts.utilization ?: continue
            assertEquals(
                member.id,
                ratio >= PlanElementReport.SAFETY_ALERT_RATIO,
                member.facts.risks.contains(PlanElementReport.Risk.LOW_SAFETY)
            )
            // The ratio the drawing prints is the one the card prints, and a ratio is never drawn without one.
            assertNotNull(member.id, member.facts.ratioText)
        }
    }

    @Test
    fun `a box holds both labels only when it is tall enough for the two of them and wide enough for the ratio`() {
        // A box that holds the mark and the ratio with room to spare.
        assertTrue(Plan2DSection.labelsFit(200f, 100f, 20f, 40f, 20f))
        // Tall enough for the mark alone: the ratio would land on it or outside the member.
        assertFalse(Plan2DSection.labelsFit(200f, 44f, 20f, 40f, 20f))
        // Wide enough for the mark but not for the ratio beside it.
        assertFalse(Plan2DSection.labelsFit(30f, 100f, 20f, 40f, 20f))
    }
}
