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
 * The facade section: what it draws, where every number comes from, and what it refuses to print.
 *
 * The three rules the page is held to are tested here rather than on the screen, because each of them is a claim
 * about a number: a member is drawn at the size its own design returned, a member with no design carries no size and
 * no bars, and a member is priced only when every rate it needs was typed on the plan.
 */
class Plan2DSectionTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val section = Plan2DSection(engine)
    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG", 1200.0, 850.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP)

    private fun plan(storeys: List<Storey>, prices: MaterialPrices = MaterialPrices()): PlanState =
        PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            storeys = storeys,
            activeStoreyId = storeys.firstOrNull()?.id,
            prices = prices,
            columnTypes = listOf(col),
            footingTypes = listOf(ftg)
        )
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)

    private fun oneStorey(depthMm: Double? = 600.0) = listOf(Storey(1, 3000.0, depthMm))

    @Test
    fun `a plan with no grid cuts no section and says why`() {
        val d = section.build(PlanState(), SectionSettings())

        assertEquals(listOf(Plan2DSection.Gap.NO_GRID), d.gaps)
        assertTrue(d.members.isEmpty())
    }

    @Test
    fun `a plan with no column on any line cuts no section and says why`() {
        val state = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            storeys = oneStorey(),
            columnTypes = listOf(col)
        )

        val d = section.build(state, SectionSettings())

        assertEquals(listOf(Plan2DSection.Gap.NO_COLUMN_ON_LINE), d.gaps)
        assertTrue(d.members.isEmpty())
    }

    @Test
    fun `two columns one bay make two columns a beam a slab and the footing the plan places`() {
        val d = section.build(plan(oneStorey()), SectionSettings())

        assertEquals(2, d.members.count { it.kind == Plan2DSection.Kind.COLUMN })
        assertEquals(1, d.members.count { it.kind == Plan2DSection.Kind.BEAM })
        assertEquals(1, d.members.count { it.kind == Plan2DSection.Kind.SLAB })
        assertEquals(1, d.members.count { it.kind == Plan2DSection.Kind.FOOTING })
        assertTrue(d.gaps.isEmpty())
    }

    @Test
    fun `a column is drawn at the width its own design returned, with the bars that design produced`() {
        val d = section.build(plan(oneStorey()), SectionSettings())
        val column = d.members.first { it.kind == Plan2DSection.Kind.COLUMN }

        val design = runCatching {
            engine.designColumn(
                width = 300.0, depth = 600.0, pu = 1200.0,
                fcu = 30.0, fy = 400.0, code = DesignCode.ECP, clearHeight = 2400.0
            )
        }.getOrNull()

        if (design == null) {
            // The engine refused this section: the member must then carry no size and no bars at all.
            assertTrue(column.facts.verdict is Plan2DSection.Verdict.NotDesigned)
            assertNull(column.facts.widthMm)
            assertTrue(column.facts.bars.isEmpty())
        } else {
            assertEquals(design.width, column.facts.widthMm!!, 0.001)
            assertEquals(design.depth, column.facts.depthMm!!, 0.001)
            assertEquals(design.width, column.rect.widthMm, 0.001)
            // Bars, strictly. A member whose design ran and failed a check HAS steel, and widening this to "bars or a
        // reason" would let a design that placed nothing and said nothing pass it - which is the third state the
        // engine must not produce at all. The refusal case is a different member with its own test.
        assertTrue("a check-failed design must draw its bars: ${column.facts.noBarsReason}",
            column.facts.bars.isNotEmpty())
            assertFalse(column.facts.verdict is Plan2DSection.Verdict.NotDesigned)
        }
    }

    @Test
    fun `a storey with no structural depth designs nothing, and the card is told which input is missing`() {
        val d = section.build(plan(oneStorey(depthMm = null)), SectionSettings())
        val column = d.members.first { it.kind == Plan2DSection.Kind.COLUMN }

        val verdict = column.facts.verdict
        assertTrue(verdict is Plan2DSection.Verdict.NotDesigned)
        assertEquals(Plan2DSection.Gap.NO_STOREY_DEPTH, (verdict as Plan2DSection.Verdict.NotDesigned).gap)
        assertTrue(column.facts.bars.isEmpty())
        // The volume is geometry from his section and his storey height, so it stands even with no design.
        assertTrue(column.facts.cost.concreteM3 > 0.0)
    }

    @Test
    fun `a member is not priced until every rate it needs was typed on the plan`() {
        val d = section.build(plan(oneStorey()), SectionSettings())
        val column = d.members.first { it.kind == Plan2DSection.Kind.COLUMN }

        assertNull(column.facts.cost.amount)
        assertTrue(column.facts.cost.missingRates.contains(Plan2DSection.RateKind.CONCRETE))
        assertTrue(column.facts.cost.missingRates.contains(Plan2DSection.RateKind.STEEL))
    }

    @Test
    fun `a priced member is its own quantities at the rates he typed, and nothing else`() {
        val prices = MaterialPrices(concretePerM3 = 2000.0, steelPerTon = 30000.0, formworkPerM2 = 300.0)
        val d = section.build(plan(oneStorey(), prices), SectionSettings())
        val column = d.members.first { it.kind == Plan2DSection.Kind.COLUMN }
        val cost = column.facts.cost

        val expected = cost.concreteM3 * 2000.0 + cost.steelKg / 1000.0 * 30000.0 + cost.formworkM2 * 300.0
        assertNotNull(cost.amount)
        assertEquals(expected, cost.amount!!, 0.01)
        assertTrue(cost.amount!! > 0.0)
        assertTrue(cost.missingRates.isEmpty())
    }

    @Test
    fun `the slab is drawn at the thickness its design asks for, or the design says it is not safe`() {
        val d = section.build(plan(oneStorey()), SectionSettings(slabTrialThicknessMm = 100.0))
        val slab = d.members.first { it.kind == Plan2DSection.Kind.SLAB }

        val thickness = slab.facts.thicknessMm
        val required = slab.facts.requiredThicknessMm
        assertNotNull(thickness)
        assertNotNull(required)
        assertTrue(thickness!! >= 100.0)
        assertTrue(required!! > 0.0)
        // Either the drawn slab is at least what the design requires, or the design itself is not a pass. A slab
        // drawn thinner than its own design demands, and reported safe, is the defect this assertion exists for.
        assertTrue(thickness >= required || slab.facts.verdict is Plan2DSection.Verdict.NotSafe)
    }

    @Test
    fun `the footing sits one foundation depth below ground and is as thick as its design`() {
        val settings = SectionSettings(foundationDepthMm = 1500.0)
        val d = section.build(plan(oneStorey()), settings)
        val footing = d.members.first { it.kind == Plan2DSection.Kind.FOOTING }
        val thickness = footing.facts.thicknessMm

        assertEquals(-1500.0, footing.rect.y1Mm, 0.001)
        if (thickness != null) assertEquals(-1500.0 - thickness, footing.rect.y0Mm, 0.001)
    }

    @Test
    fun `a column the plan places no footing under is named, and no footing is drawn for it`() {
        // The plan's own footing is under C1; nothing was placed under C2. A footing drawn under C2 would be a member
        // nobody designed, so the drawing carries none there and the page is told which column to name.
        val d = section.build(plan(oneStorey()), SectionSettings())

        assertEquals(listOf("C2"), d.missingFootingMarks)
        assertEquals(1, d.members.count { it.kind == Plan2DSection.Kind.FOOTING })
    }

    @Test
    fun `a footing under every column on the line leaves nothing to name`() {
        val state = plan(oneStorey()).place(PlanElementKind.FOOTING, "FT1", 1, 0)

        val d = section.build(state, SectionSettings())

        assertTrue(d.missingFootingMarks.isEmpty())
        assertEquals(2, d.members.count { it.kind == Plan2DSection.Kind.FOOTING })
    }

    @Test
    fun `a plan with no storey uses the standard height and the drawing says so`() {
        val d = section.build(plan(emptyList()), SectionSettings())

        assertTrue(d.storeyHeightFromSettings)
        assertEquals(3000.0, d.totalHeightMm, 0.001)
        // One floor level, the ground line the building stands on, and the foundation level the drawing always
        // prints. Ground was drawn as a line with no label and no row in the levels list before.
        assertEquals(3, d.levels.size)
        assertTrue(d.levels.any { it.yMm == 0.0 })
    }

    @Test
    fun `the storeys on the plan decide the floor levels, not the standard`() {
        val d = section.build(
            plan(listOf(Storey(1, 3000.0, 600.0), Storey(2, 3300.0, 600.0))),
            SectionSettings()
        )

        assertFalse(d.storeyHeightFromSettings)
        assertEquals(6300.0, d.totalHeightMm, 0.001)
        assertEquals(4, d.levels.size)
        assertTrue(d.levels.any { it.yMm == 3000.0 })
        assertTrue(d.levels.any { it.yMm == 6300.0 })
        assertTrue(d.levels.any { it.yMm == 0.0 })
    }

    @Test
    fun `a member whose design result exists but failed a check reads as not safe, never blank`() {
        // A load the section cannot carry: the design still runs and still returns a size and bars, and the verdict it
        // returns is the failure. A page that dropped a failed verdict, or defaulted it to safe, is the defect this
        // assertion exists for.
        val heavy = ColumnTypeDef("CT2", "COL 300x600 heavy", 300.0, 600.0, 9000.0, 30.0, 400.0, DesignCode.ECP)
        val state = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            storeys = oneStorey(),
            activeStoreyId = 1,
            columnTypes = listOf(heavy),
            footingTypes = listOf(ftg)
        ).place(PlanElementKind.COLUMN, "CT2", 0, 0)

        val d = section.build(state, SectionSettings())
        val column = d.members.first { it.kind == Plan2DSection.Kind.COLUMN }

        assertTrue(column.facts.verdict is Plan2DSection.Verdict.NotSafe)
        // The design did run: a member that was never designed is a different case, and it must not be able to pass
        // this test by being blank.
        assertNotNull(column.facts.widthMm)
        // The bars assertion moved, and the reason is this branch's own invariant rather than a number that changed:
        // 9000 kN on a 300 x 600 at 30/400 asks for more steel than the section may hold, so the engine refuses at the
        // steel ceiling and returns NO bars - a refusal does not carry a schedule, because a drawing would then take
        // off steel the section may not hold. This assertion used to read `bars.isNotEmpty()`, which was true when a
        // refused design still carried the arrangement it had chosen. What replaces it is the sentence that makes the
        // empty section readable: a member with no bars and no reason is the third state this branch removed.
        assertTrue("the refusal must be stated, not left as an empty section: ${column.facts.noBarsReason}",
            !column.facts.noBarsReason.isNullOrBlank())
        // And the verdict names the check that failed: a card that says only "not safe" leaves him nothing to act on.
        val failing = (column.facts.verdict as Plan2DSection.Verdict.NotSafe).failing
        assertTrue(failing.isNotEmpty())
        assertTrue(failing.all { it.name.isNotBlank() })
    }

    @Test
    fun `the standards are the ones the slab and beam pages already seed`() {
        val s = SectionSettings()

        assertEquals(3000.0, s.storeyHeightMm, 0.0)
        assertEquals(1500.0, s.foundationDepthMm, 0.0)
        assertEquals(2.5, s.slabDeadLoadKnm2!!, 0.0)
        assertEquals(3.0, s.slabLiveLoadKnm2!!, 0.0)
        assertEquals(15.0, s.beamDeadLoadKnm!!, 0.0)
        assertEquals(10.0, s.beamLiveLoadKnm!!, 0.0)
        assertEquals(150.0, s.slabTrialThicknessMm, 0.0)
        assertEquals(250.0, s.beamWidthMm, 0.0)
        assertEquals(600.0, s.beamDepthMm, 0.0)
    }

    @Test
    fun `the loads a slab and a beam were designed on are carried on their cards`() {
        val d = section.build(plan(oneStorey()), SectionSettings())
        val slab = d.members.first { it.kind == Plan2DSection.Kind.SLAB }
        val beam = d.members.first { it.kind == Plan2DSection.Kind.BEAM }

        if (slab.facts.verdict !is Plan2DSection.Verdict.NotDesigned) {
            assertEquals(2.5, slab.facts.deadLoad!!, 0.0)
            assertEquals(3.0, slab.facts.liveLoad!!, 0.0)
            assertFalse(slab.facts.loadIsPerMetre)
        }
        if (beam.facts.verdict !is Plan2DSection.Verdict.NotDesigned) {
            assertEquals(15.0, beam.facts.deadLoad!!, 0.0)
            assertEquals(10.0, beam.facts.liveLoad!!, 0.0)
            assertTrue(beam.facts.loadIsPerMetre)
        }
    }
}
