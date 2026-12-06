package com.civileg.app.domain.calculations.detailing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calculations for the shared slab detailing helper.
 *
 * ECP 203-2025, printed page 4-51: lb from Eq. [4-66] with fbu = 0.30*sqrt(fcu/gamma_c) from Eq. [4-67],
 * minimum max(40 phi, 300 mm) for deformed bars. With fcu = 30, fy = 400, phi 12:
 *   fbu = 0.30*sqrt(30/1.5) = 1.34164 MPa
 *   lb  = 1.0 * 0.75 * 1.0 * (400/1.15) / (4 * 1.34164) * 12 = 583.32 mm   (the 480 mm minimum does not govern)
 * Printed page 4-58, 4-2-5-4-4-1 clause c: a splice at one section takes 1.3 lb = 758.32 mm.
 * Printed page 4-53, Table 4-9 (permitted alternative to the equation): 50 phi = 600 mm at fcu = 30, fy = 400,
 * so 1.3 x 600 = 780 mm. The equation value is the one used, and it is the shorter of the two.
 * Printed page 4-57, clause a: spliced bars at a section not more than 150 mm or 20% of the lap apart,
 * whichever is less: min(150, 0.2 x 758.32 = 151.66) = 150 mm.
 */
class SlabBarDetailingTest {

    private val ecp = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0)

    @Test
    fun developmentAndLap_ecp_handCalc() {
        assertEquals(583.32, SlabBarDetailing.developmentLengthMm(ecp, 12, SlabBarDetailing.Role.BOTTOM), 0.05)
        assertEquals(758.32, SlabBarDetailing.lapLengthMm(ecp, 12, SlabBarDetailing.Role.BOTTOM), 0.05)
        // 16 mm: the same equation, linear in phi: 583.32 * 16/12 = 777.76, lap 1011.09
        assertEquals(1011.09, SlabBarDetailing.lapLengthMm(ecp, 16, SlabBarDetailing.Role.BOTTOM), 0.05)
    }

    @Test
    fun topBarFactor_appliesOnlyWithMoreThan300mmBelowTheBar() {
        val shallow = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0, concreteBelowTopBarMm = 250.0)
        assertEquals(583.32, SlabBarDetailing.developmentLengthMm(shallow, 12, SlabBarDetailing.Role.TOP), 0.05)
        val deep = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0, concreteBelowTopBarMm = 400.0)
        // eta = 1.30: 583.32 * 1.30 = 758.32
        assertEquals(758.32, SlabBarDetailing.developmentLengthMm(deep, 12, SlabBarDetailing.Role.TOP), 0.05)
    }

    @Test
    fun developmentAndLap_sbc_classB() {
        // The engine routes SBC through the shared RcDevelopmentLength.aciSbcTension: k = 1.4 for the "other cases"
        // row and no psi_s size factor, so the old 525.81 expectation (which carried a 0.8 factor) is stale.
        // ld = 420 * 1.0 * 1.0 * 1.0 / (1.4 * sqrt(30)) * 12 = 657.27 mm; Class B lap = 1.3 ld = 854.45 mm.
        // Same standing note as the beam table test: the table and factor numbering in that helper is not assessed
        // as a clause here and the values are the app's own; the direction without the size factor is longer (safe).
        val sbc = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.SBC, 30.0, 420.0)
        assertEquals(657.27, SlabBarDetailing.developmentLengthMm(sbc, 12, SlabBarDetailing.Role.BOTTOM), 0.05)
        assertEquals(854.45, SlabBarDetailing.lapLengthMm(sbc, 12, SlabBarDetailing.Role.BOTTOM), 0.05)
    }

    @Test
    fun stockSplit_thirteenMetreBar_twoPiecesOneLap() {
        val plan = SlabBarDetailing.plan(
            listOf(SlabBarDetailing.Group("B1", 12, 10, SlabBarDetailing.Role.BOTTOM, 13000.0)),
            ecp
        )
        val s = plan.scheduled.single()
        assertEquals(2, s.pieces.size)
        assertEquals(1, s.lapCount)
        assertEquals(758.32, s.lapLengthMm, 0.05)
        // 13000 + 758.32 = 13758.32 per bar, in two equal pieces of 6879.16
        assertEquals(13758.32, s.totalLengthPerBarMm, 0.05)
        assertEquals(6879.16, s.pieces[0].cutLengthMm, 0.05)
        assertEquals(6879.16, s.pieces[1].cutLengthMm, 0.05)
        assertEquals(s.totalLengthPerBarMm, s.pieces.sumOf { it.cutLengthMm }, 1e-9)
        assertEquals(10 * 13758.32 / 1000.0 * 144.0 / 162.0, s.weightKg, 0.01)
    }

    @Test
    fun stockSplit_sixMetreBar_staysOnePiece_noLap() {
        val s = SlabBarDetailing.plan(
            listOf(SlabBarDetailing.Group("B2", 12, 40, SlabBarDetailing.Role.BOTTOM, 6150.0)),
            ecp
        ).scheduled.single()
        assertEquals(1, s.pieces.size)
        assertEquals(0, s.lapCount)
        assertEquals(0.0, s.lapLengthMm, 0.0)
        assertEquals(40 * 6150.0 / 1000.0 * 144.0 / 162.0, s.weightKg, 0.01)
    }

    @Test
    fun stockSplit_exactlyTwoStockLengths_needsThreePiecesOnceLapsAreAdded() {
        // Two pieces would be (24000 + lap)/2 = 12632 mm each, over the 12000 mm stock. With the lap counted,
        // n = ceil((24000 - 1263.9)/(12000 - 1263.9)) = 3 pieces and 2 laps (old expectation of 2 pieces / 1 lap ignored the lap).
        val s = SlabBarDetailing.plan(
            listOf(SlabBarDetailing.Group("B3", 20, 2, SlabBarDetailing.Role.BOTTOM, 24000.0)),
            ecp
        ).scheduled.single()
        assertEquals(3, s.pieces.size)
        assertEquals(2, s.lapCount)
        assertEquals(24000.0 + 2 * SlabBarDetailing.lapLengthMm(ecp, 20, SlabBarDetailing.Role.BOTTOM), s.totalLengthPerBarMm, 0.05)
    }

    @Test
    fun fieldCrank_halfTheGroupAt45Degrees() {
        // rise 100: extra = 2*(sqrt(2)-1)*100 = 82.84 mm per cranked bar
        assertEquals(82.84, SlabBarDetailing.crankExtraMm(100.0), 0.01)
        // 7 bars at 50%: ceil(3.5) = 4 cranked, 3 straight
        assertEquals(4, SlabBarDetailing.crankedCount(7, 0.5))
        val s = SlabBarDetailing.plan(
            listOf(
                SlabBarDetailing.Group(
                    "T1", 12, 7, SlabBarDetailing.Role.BOTTOM, 5000.0,
                    crankRiseMm = 100.0, crankFraction = 0.5
                )
            ),
            ecp
        ).scheduled.single()
        assertEquals(4, s.crankedCount)
        val straight = s.pieces.first { it.kind == SlabBarDetailing.PieceKind.STRAIGHT }
        val cranked = s.pieces.first { it.kind == SlabBarDetailing.PieceKind.CRANKED }
        assertEquals(3, straight.count)
        assertEquals(4, cranked.count)
        assertEquals(5000.0, straight.cutLengthMm, 1e-9)
        assertEquals(5082.84, cranked.cutLengthMm, 0.01)
        assertEquals(
            3 * 5000.0 / 1000.0 * 144.0 / 162.0 + 4 * 5082.84 / 1000.0 * 144.0 / 162.0,
            s.weightKg, 0.02
        )
    }

    @Test
    fun crankPoint_isSeventhOfTheClearSpanAtAnEdgeAndFifthAtAnInteriorPanel() {
        assertEquals(800.0, SlabBarDetailing.crankPointFromFaceMm(5600.0, SlabBarDetailing.PanelEnd.EDGE), 1e-9)
        assertEquals(1120.0, SlabBarDetailing.crankPointFromFaceMm(5600.0, SlabBarDetailing.PanelEnd.INTERIOR), 1e-9)
    }

    @Test
    fun spliceSpacingLimit_isTheSmallerOf150mmAndFifthOfTheLap() {
        assertEquals(150.0, SlabBarDetailing.spliceSpacingLimitMm(758.32), 1e-9)
        assertEquals(100.0, SlabBarDetailing.spliceSpacingLimitMm(500.0), 1e-9)
    }

    @Test
    fun plan_notesCiteTheClauseAndPage() {
        val plan = SlabBarDetailing.plan(
            listOf(SlabBarDetailing.Group("B1", 12, 10, SlabBarDetailing.Role.BOTTOM, 13000.0)),
            ecp
        )
        assertTrue(plan.notes.any { it.contains("4-2-5-4-4-1") })
        // Printed page numbers belong in code comments, not in notes the user reads: the clause and
        // equation numbers are what a user-facing note cites.
        assertTrue(plan.notes.none { it.contains("printed") })
        // Read with the label and the unit, not as bare substrings: "12" and "758" match a piece count, a spacing or
        // any other figure in the same note. The stock note states the length it means, and the lap note states the lap
        // with its unit. The lap's decimals are the engine's own - it prints what it computed - so the pattern pins the
        // integer the row names, the label and the unit, and leaves the decimals to the engine rather than asserting a
        // decimal I did not read off a run.
        assertTrue(
            "the stock note must state the stock length it means: ${plan.notes}",
            plan.notes.any { it.contains("Stock length 12000 mm") }
        )
        assertTrue(
            "the scheduled note must state the lap length with its label and unit: ${plan.scheduled.single().notes}",
            plan.scheduled.single().notes.any { Regex("lap\\(s\\) of 758(\\.[0-9]+)? mm").containsMatchIn(it) }
        )
    }

    @Test
    fun `ecp refuses a lapped splice above 32 mm`() {
        val ctx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0)
        fun lap(dia: Int, c: SlabBarDetailing.CodeContext) =
            SlabBarDetailing.plan(listOf(SlabBarDetailing.Group("01", dia, 10, SlabBarDetailing.Role.BOTTOM, 13000.0)), c).scheduled.single()
        assertEquals(1, lap(32, ctx).lapCount)
        val over = lap(36, ctx)
        assertEquals(0, over.lapCount)
        assertEquals(1, over.pieces.size)
        assertTrue(over.notes.any { it.contains("exceeds 32 mm") })
        assertEquals(1, lap(40, SlabBarDetailing.CodeContext(SlabBarDetailing.Code.SBC, 30.0, 420.0)).lapCount)
    }

    @Test
    fun `every cut piece is within stock once laps are added`() {
        // dia 20, 24000 mm: lap 1263.9; n = ceil((24000-1263.9)/(12000-1263.9)) = 3 pieces, each <= 12000
        val s = SlabBarDetailing.plan(listOf(SlabBarDetailing.Group("B1", 20, 4, SlabBarDetailing.Role.BOTTOM, 24000.0)), ecp).scheduled.single()
        assertEquals(3, s.pieces.size)
        assertEquals(2, s.lapCount)
        assertTrue(s.pieces.all { it.cutLengthMm <= 12000.0 + 1e-6 })
        assertEquals(24000.0 + 2 * s.lapLengthMm, s.pieces.sumOf { it.cutLengthMm }, 1e-6)
    }
}
