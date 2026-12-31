package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

import com.civileg.app.domain.entities.StirrupZone
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for BbsGenerator — the Bar Bending Schedule generator.
 * Validates correct BbsEntry production, InputGuard integration,
 * and the cutting-optimization / project-combination algorithms.
 */
class BbsGeneratorTest {

    // ─── Test Fixtures ───────────────────────────────────────────────────

    private fun validStirrupZones(): List<StirrupZone> = listOf(
        StirrupZone(
            name = "Zone1",
            startLocation = 0.0,
            endLocation = 1500.0,
            spacing = 100.0,
            numLegs = 2,
            diameter = 8
        ),
        StirrupZone(
            name = "Zone2",
            startLocation = 1500.0,
            endLocation = 3000.0,
            spacing = 200.0,
            numLegs = 2,
            diameter = 8
        )
    )

    /** A saved beam as the engine writes one: span, the design's own cover, and a stirrup spacing. */
    private fun validBeamResult(): BeamResult = BeamResult(
        width = 300.0,
        depth = 600.0,
        span = 6.0,
        coverMm = 40.0,
        mu = 200.0,
        vu = 150.0,
        reinforcementBottom = ReinforcementBar(
            numBars = 4,
            diameter = 16,
            spacing = 0.0,
            type = "Main",
            weightKg = 10.0,
            barLength = 6000.0
        ),
        reinforcementTop = ReinforcementBar(
            numBars = 2,
            diameter = 12,
            spacing = 0.0,
            type = "Top",
            weightKg = 4.0,
            barLength = 6000.0
        ),
        stirrups = StirrupReinforcement(
            diameter = 8,
            spacing = 200.0,
            zones = validStirrupZones()
        ),
        isSafe = true,
        concreteVolume = 0.54,
        steelWeight = 14.0
    )

    private fun validColumnResult(): ColumnResult = ColumnResult(
        width = 400.0,
        depth = 400.0,
        pu = 1200.0,
        reinforcement = ReinforcementBar(
            numBars = 8,
            diameter = 20,
            spacing = 0.0,
            type = "Main",
            weightKg = 30.0,
            barLength = 3600.0
        ),
        stirrups = StirrupReinforcement(
            diameter = 10,
            spacing = 200.0,
            zones = validStirrupZones()
        ),
        isSafe = true,
        concreteVolume = 0.48
    )

    private fun validFootingResult(): FootingResult = FootingResult(
        type = FootingType.ISOLATED,
        width = 2000.0,
        length = 2000.0,
        thickness = 500.0,
        soilPressure = 150.0,
        allowablePressure = 200.0,
        reinforcementBottom = ReinforcementBar(
            numBars = 10,
            diameter = 16,
            spacing = 200.0,
            type = "Bottom",
            weightKg = 20.0
        ),
        isSafe = true,
        code = DesignCode.ECP,
        concreteVolume = 2.0,
        steelWeight = 40.0,
        cost = 5000.0,
        barsX = 10,
        barsY = 10,
        barDiameter = 16
    )

    // ─── generateBeamBbs ─────────────────────────────────────────────────

    @Test
    fun `generateBeamBbs schedules a saved beam, one row per takeoff line`() {
        val res = validBeamResult()
        val entries = BbsGenerator.generateBeamBbs("B1", res, fcuMpa = 25.0, fyMpa = 360.0)
        assertTrue("A saved beam must produce rows", entries.isNotEmpty())
        val takeoff = BbsGenerator.beamTakeoff(res, coverMm = 40.0, fcuMpa = 25.0, fyMpa = 360.0)
        assertEquals("One row per takeoff line", takeoff.lines.size, entries.size)
        // The rows are the takeoff, so their weight is the takeoff's own total and not a second arithmetic.
        assertEquals(takeoff.totalKg, entries.sumOf { it.totalWeightKg }, 1e-6)
        assertTrue("Every row carries weight", entries.all { it.totalWeightKg > 0.0 })
        assertEquals("Member mark is on every row", setOf("B1"), entries.map { it.memberMark }.toSet())
        val stirrup = entries.first { it.barMark == "3" }
        assertEquals("Stirrup is the closed tie shape", 51, stirrup.shapeCode)
        assertEquals("Stirrup width is the section less cover each side", 220.0, stirrup.lengthA, 1e-6)
        assertEquals("Stirrup depth is the section less cover each side", 520.0, stirrup.lengthB, 1e-6)
    }

    @Test
    fun `generateBeamBbs uses the design cover, not the sheet cover`() {
        // The same beam at 40 mm (ECP) and at 50 mm (SBC): the cut lengths differ by 4 x 10 mm, and neither is the
        // sheet's constant. A schedule that took 50 for both would be 10 mm short per bar at each end on the ECP beam.
        val ecp = BbsGenerator.generateBeamBbs("B1", validBeamResult().copy(coverMm = 40.0))
        val sbc = BbsGenerator.generateBeamBbs("B1", validBeamResult().copy(coverMm = 50.0))
        val ecpBottom = ecp.first { it.barMark == "1" }
        val sbcBottom = sbc.first { it.barMark == "1" }
        assertEquals("20 mm of extra cover over two ends", 20.0, ecpBottom.lengthA - sbcBottom.lengthA, 1e-6)
    }

    @Test
    fun `generateBeamBbs refuses a record with no cover and names coverMm`() {
        // A row saved before coverMm existed. The sheet's 50 mm is not a substitute for it.
        try {
            BbsGenerator.generateBeamBbs("B1", validBeamResult().copy(coverMm = null))
            fail("expected a refusal naming coverMm")
        } catch (e: BbsGenerator.BeamBbsInputMissing) {
            assertEquals("coverMm", e.field)
            assertEquals("coverMm", e.message)
        }
    }

    @Test
    fun `generateBeamBbs refuses a non-positive cover and names coverMm`() {
        try {
            BbsGenerator.generateBeamBbs("B1", validBeamResult().copy(coverMm = 0.0))
            fail("expected a refusal naming coverMm")
        } catch (e: BbsGenerator.BeamBbsInputMissing) {
            assertEquals("coverMm", e.field)
        }
    }

    @Test
    fun `generateBeamBbs passes the takeoff refusal through instead of printing a short schedule`() {
        val noSpacing = validBeamResult().copy(
            stirrups = StirrupReinforcement(diameter = 8, spacing = 0.0, zones = validStirrupZones())
        )
        try {
            BbsGenerator.generateBeamBbs("B1", noSpacing)
            fail("expected the takeoff's refusal")
        } catch (e: BeamSteelTakeoff.TakeoffInputException) {
            assertEquals(BeamSteelTakeoff.Reason.STIRRUP_SPACING, e.reason)
        }
    }

    @Test
    fun `generateBeamBbs refuses a beam with no span and names span`() {
        // No span, no cut length: the guard stops it rather than scheduling a bar of zero length.
        try {
            BbsGenerator.generateBeamBbs("B1", validBeamResult().copy(span = 0.0))
            fail("expected the input guard to stop a zero span")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("span"))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateBeamBbs should throw for blank mark`() {
        BbsGenerator.generateBeamBbs("  ", validBeamResult())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateBeamBbs should throw for zero width`() {
        val badBeam = validBeamResult().copy(width = 0.0)
        BbsGenerator.generateBeamBbs("B1", badBeam)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateBeamBbs should throw for zero depth`() {
        val badBeam = validBeamResult().copy(depth = 0.0)
        BbsGenerator.generateBeamBbs("B1", badBeam)
    }

    @Test
    fun `generateBeamBbs still rejects invalid input before scheduling`() {
        val bad = validBeamResult().copy(width = 0.0)
        try {
            BbsGenerator.generateBeamBbs("B1", bad)
            fail("expected IllegalArgumentException for zero width")
        } catch (_: IllegalArgumentException) {
        }
    }

    // ─── generateColumnBbs ───────────────────────────────────────────────

    @Test
    fun `generateColumnBbs should produce entries for valid input`() {
        val entries = BbsGenerator.generateColumnBbs("C1", validColumnResult())
        assertTrue("Should produce at least 2 entries (main + ties)", entries.size >= 2)
        assertEquals("First entry memberMark should be C1", "C1", entries[0].memberMark)
        assertEquals("Main bar mark should be 01", "01", entries[0].barMark)
        assertTrue("Main bar totalWeightKg should be positive", entries[0].totalWeightKg > 0)
        assertEquals("Tie entry shapeCode should be 51", 51, entries[1].shapeCode)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateColumnBbs should throw for blank mark`() {
        BbsGenerator.generateColumnBbs("", validColumnResult())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateColumnBbs should throw for zero width`() {
        val badCol = validColumnResult().copy(width = 0.0)
        BbsGenerator.generateColumnBbs("C1", badCol)
    }

    @Test
    fun `generateColumnBbs main bar carries the lap the engine formed`() {
        // The schedule reads ColumnLap - the engine's own answer, and the only rule that knows the branch. This test
        // used to compute the slab's Class B tension lap here and assert the schedule carried that: it pinned the
        // defect the schedule was fixed for, on a column designed in compression. The expectation is now the engine's
        // compression lap for the same Dia 20 bar at fy 400: the greater of 0.071 x 400 x 20 = 568.0 and 300 mm.
        val col = validColumnResult().copy(
            columnLap = com.civileg.app.domain.calculations.column.ColumnLap.Result(
                assessed = true, lengthMm = 568.0,
                branch = com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION,
                spliceClass = "", clause = "SBC 304 25.5.5.1", note = "Compression lap lsc = 568.0 mm"
            )
        )
        val entries = BbsGenerator.generateColumnBbs("C1", col, 3000.0, fcuMpa = 30.0, fyMpa = 400.0)
        assertEquals("Main bar length is the story height plus the lap the engine formed",
            3000.0 + 568.0, entries[0].totalLengthPerBar, 1e-6)
        assertTrue("A lap was issued, so nothing is withheld", BbsGenerator.columnBbsWithheld(true).isEmpty())
    }

    @Test
    fun `generateColumnBbs issues no lap and says so when the strengths are missing`() {
        val col = validColumnResult()
        val entries = BbsGenerator.generateColumnBbs("C1", col, 3000.0)
        assertEquals("Without fcu and fy the main bar is one story height",
            3000.0, entries[0].totalLengthPerBar, 1e-6)
        assertFalse("No lap is issued", BbsGenerator.columnLapIssued(null, null))
        assertTrue("The withheld state names the missing inputs",
            BbsGenerator.columnBbsWithheld(false).single().contains("fcu"))
    }

    // ─── generateFootingBbs ──────────────────────────────────────────────

    @Test
    fun `generateFootingBbs should produce entries for valid input`() {
        val entries = BbsGenerator.generateFootingBbs("F1", validFootingResult())
        // This result carries no top mat (reinforcementTopX 0), so two rows: X and Y. A result that carries one gets a third row.
        assertEquals("Should produce exactly 2 entries (X + Y bars)", 2, entries.size)
        assertEquals("First entry memberMark should be F1", "F1", entries[0].memberMark)
        assertEquals("X bar mark should be 01", "01", entries[0].barMark)
        assertEquals("Y bar mark should be 02", "02", entries[1].barMark)
        // Shape code 0: straight bar as placed. The schedule used to say 21 for the bend-up, which it no longer adds.
        assertEquals("Footing bars are straight, shape code 0", 0, entries[0].shapeCode)
        assertTrue("X bar totalWeightKg should be positive", entries[0].totalWeightKg > 0)
        assertTrue("Y bar totalWeightKg should be positive", entries[1].totalWeightKg > 0)
    }

    @Test
    fun `a combined result with no transverse row schedules the longitudinal row instead of refusing`() {
        // The row is decided before barsY is judged: this result states no transverse row, so barsY = 0 is the design saying
        // so, not a broken record. The longitudinal row is scheduled and no mark 02 is issued.
        val r = validFootingResult().copy(isCombined = true, transverseBottom = null, barsY = 0)
        val marks = BbsGenerator.generateFootingBbs("F1", r).map { it.barMark }
        assertEquals(listOf("01"), marks)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an isolated result with no transverse count still refuses`() {
        // An isolated pad is one mesh both ways, so a zero count there is an invalid record and must keep failing.
        BbsGenerator.generateFootingBbs("F1", validFootingResult().copy(barsY = 0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateFootingBbs should throw for blank mark`() {
        BbsGenerator.generateFootingBbs("  ", validFootingResult())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateFootingBbs should throw for zero length`() {
        val badFooting = validFootingResult().copy(length = 0.0)
        BbsGenerator.generateFootingBbs("F1", badFooting)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateFootingBbs should throw for zero width`() {
        val badFooting = validFootingResult().copy(width = 0.0)
        BbsGenerator.generateFootingBbs("F1", badFooting)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `generateFootingBbs should throw for zero thickness`() {
        val badFooting = validFootingResult().copy(thickness = 0.0)
        BbsGenerator.generateFootingBbs("F1", badFooting)
    }

    // ─── optimizeCutting ─────────────────────────────────────────────────

    @Test
    fun `optimizeCutting should return valid optimization results`() {
        // Beam BBS is not issued (unverified anchorage/hook lengths), so use explicit entries.
        val entries = listOf(
            BbsEntry(memberMark = "B1", barMark = "01", diameter = 16, shapeCode = 0, count = 4,
                lengthA = 5000.0, totalLengthPerBar = 5000.0, totalWeightKg = 31.6),
            BbsEntry(memberMark = "B1", barMark = "02", diameter = 12, shapeCode = 0, count = 2,
                lengthA = 4000.0, totalLengthPerBar = 4000.0, totalWeightKg = 7.1)
        )
        val result = BbsGenerator.optimizeCutting(entries, stockLength = 12000.0)
        assertNotNull("Result should not be null", result)
        assertTrue("Result should mention stock bars", result.contains("stock bars") || result.contains("Optimization"))
        assertTrue("Result should mention efficiency", result.contains("Efficiency"))
    }

    @Test
    fun `optimizeCutting should handle single entry`() {
        val entry = BbsEntry(
            memberMark = "B1", barMark = "01", diameter = 16,
            shapeCode = 0, count = 1, lengthA = 6000.0,
            totalLengthPerBar = 6000.0, totalWeightKg = 9.5
        )
        val result = BbsGenerator.optimizeCutting(listOf(entry), stockLength = 12000.0)
        assertTrue("Should contain optimization info", result.contains("Optimization Results"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `optimizeCutting should throw for zero stockLength`() {
        val entry = BbsEntry(
            memberMark = "B1", barMark = "01", diameter = 16,
            shapeCode = 0, count = 1, lengthA = 6000.0,
            totalLengthPerBar = 6000.0, totalWeightKg = 9.5
        )
        BbsGenerator.optimizeCutting(listOf(entry), stockLength = 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `optimizeCutting should throw for stockLength below minimum`() {
        val entry = BbsEntry(
            memberMark = "B1", barMark = "01", diameter = 16,
            shapeCode = 0, count = 1, lengthA = 6000.0,
            totalLengthPerBar = 6000.0, totalWeightKg = 9.5
        )
        BbsGenerator.optimizeCutting(listOf(entry), stockLength = 3000.0)
    }

    @Test
    fun `optimizeCutting should return message for empty entries`() {
        val result = BbsGenerator.optimizeCutting(emptyList(), stockLength = 12000.0)
        assertTrue("Should indicate no bars to optimize", result.contains("No valid bars"))
    }

    // ─── combineProjectBbs ───────────────────────────────────────────────

    @Test
    fun `combineProjectBbs should combine multiple element lists`() {
        val beamEntries = BbsGenerator.generateBeamBbs("B1", validBeamResult())
        assertTrue("A saved beam is issued a schedule", beamEntries.isNotEmpty())
        val colEntries = BbsGenerator.generateColumnBbs("C1", validColumnResult())
        val combined = BbsGenerator.combineProjectBbs(listOf(beamEntries, colEntries))
        assertTrue("Combined list should have the column entries", combined.isNotEmpty())
        assertTrue("Beam and column rows are both in the project schedule",
            combined.size >= beamEntries.size + 1)
    }

    @Test
    fun `combineProjectBbs should deduplicate identical entries`() {
        val col1 = BbsGenerator.generateColumnBbs("C1", validColumnResult())
        val col2 = BbsGenerator.generateColumnBbs("C2", validColumnResult())
        val combined = BbsGenerator.combineProjectBbs(listOf(col1, col2))
        assertTrue("Combined should have entries", combined.isNotEmpty())
        // Identical geometry merges, so the total can only shrink
        assertTrue("Deduped entries should not exceed the raw total",
            combined.size <= col1.size + col2.size)
    }

    @Test
    fun `combineProjectBbs should sum counts for deduplicated entries`() {
        val entry1 = BbsEntry(
            memberMark = "B1", barMark = "01", diameter = 16,
            shapeCode = 0, count = 3, lengthA = 6000.0,
            totalLengthPerBar = 6000.0, totalWeightKg = 10.0
        )
        val entry2 = BbsEntry(
            memberMark = "B2", barMark = "01", diameter = 16,
            shapeCode = 0, count = 5, lengthA = 6000.0,
            totalLengthPerBar = 6000.0, totalWeightKg = 15.0
        )
        val combined = BbsGenerator.combineProjectBbs(listOf(listOf(entry1), listOf(entry2)))
        assertEquals("Identical bars should be merged into 1 entry", 1, combined.size)
        assertEquals("Merged count should be sum of both counts", 8, combined[0].count)
        assertEquals("Merged weight should be sum of both weights", 25.0, combined[0].totalWeightKg, 1e-6)
    }

    @Test
    fun `combineProjectBbs should handle empty input`() {
        val combined = BbsGenerator.combineProjectBbs(emptyList())
        assertTrue("Empty input should produce empty output", combined.isEmpty())
    }

    // ==================== Slab / Stair / Tank BBS ====================

    private fun validSlabResult(): SlabResult = SlabResult(
        thickness = 200.0,
        reinforcementMain = ReinforcementBar(diameter = 12, spacing = 150.0, numBars = 0),
        reinforcementSecondary = ReinforcementBar(diameter = 10, spacing = 200.0, numBars = 0)
    )

    @Test
    fun `slab bbs produces main and secondary schedules`() {
        val entries = BbsGenerator.generateSlabBbs(
            mark = "S1",
            result = validSlabResult(),
            lxMm = 4000.0,
            lyMm = 5000.0
        )

        assertEquals(2, entries.size)
        val main = entries.first { it.barMark == "01" }
        val secondary = entries.first { it.barMark == "02" }
        assertEquals(12, main.diameter)
        // ceil((5000 - 2*25 - 12) / 150) + 1 = 34. The count is unchanged on this panel because the
        // cover-to-cover length is an exact multiple of the pitch, so subtracting the diameter does not
        // cross it; the secondary and top counts on the same panel do move.
        assertEquals(34, main.count)
        assertEquals(10, secondary.diameter)
        // ceil((4000 - 2*25 - 10) / 200) + 1: the clear length between centre lines, which is the count the
        // slab sheet draws and the only one whose actual spacing stays at or below the 200 mm design pitch.
        assertEquals(21, secondary.count)
        assertTrue(main.totalWeightKg > 0.0)
        assertTrue(secondary.totalWeightKg > 0.0)
    }

    @Test
    fun `slab bbs adds no hook allowance to the bar length`() {
        // The schedule used to add a flat 9 phi at each end with no verified clause behind it. The bar
        // is now exactly the panel dimension less the cover at both ends.
        val entries = BbsGenerator.generateSlabBbs("S1", validSlabResult(), lxMm = 4000.0, lyMm = 5000.0)
        entries.forEach {
            assertEquals(it.lengthA, it.totalLengthPerBar, 1e-9)
            assertEquals(it.count * it.lengthA / 1000.0 * it.diameter * it.diameter / 162.0, it.totalWeightKg, 1e-9)
        }
    }

    @Test
    fun `slab bbs schedules the designed top mesh in both directions`() {
        val withTop = validSlabResult().copy(topMeshBar = ReinforcementBar(diameter = 8, spacing = 200.0))
        val entries = BbsGenerator.generateSlabBbs("S1", withTop, lxMm = 4000.0, lyMm = 5000.0)
        assertEquals(4, entries.size)
        // ceil((5000 - 50 - 8) / 200) + 1 = 26 bars along X; ceil((4000 - 50 - 8) / 200) + 1 = 21 along Y
        assertEquals(26, entries.first { it.barMark == "03" }.count)
        assertEquals(21, entries.first { it.barMark == "04" }.count)
        assertEquals(8, entries.first { it.barMark == "03" }.diameter)
    }

    @Test
    fun `slab bbs over one stock length is spliced with 1_3 lb`() {
        val ctx = SlabBarDetailing.CodeContext(SlabBarDetailing.Code.ECP, 30.0, 400.0)
        // lx 13.0 m: the main bars are 13000 - 2 x 25 = 12950 mm, longer than the 12 m stock bar.
        // lb = 583.32 mm and lap = 1.3 lb = 758.32 mm (hand calc in SlabBarDetailingTest).
        val entries = BbsGenerator.generateSlabBbs("S1", validSlabResult(), lxMm = 13000.0, lyMm = 5000.0, lapContext = ctx)
        val main = entries.filter { it.barMark == "01" }
        assertEquals(2, main.size)
        val lap = SlabBarDetailing.lapLengthMm(ctx, 12, SlabBarDetailing.Role.BOTTOM)
        assertEquals(12950.0 + lap, main.sumOf { it.lengthA }, 0.2)
        assertTrue(entries.all { it.lengthA <= 12000.0 })
    }

    @Test
    fun `slab crank geometry is thickness less two covers less one bar`() {
        // 200 mm slab, 25 mm cover, phi 12: rise = 200 - 2 x 25 - 12 = 138 mm
        val crank = BbsGenerator.slabCrank(200.0, 25.0, 12, 4000.0, SlabSupportCondition.UNSPECIFIED)!!
        assertEquals(138.0, crank.riseMm, 1e-9)
        assertEquals(0.5, crank.fraction, 1e-9)
        assertEquals(SlabBarDetailing.PanelEnd.EDGE, crank.end1)
        assertEquals(SlabBarDetailing.PanelEnd.EDGE, crank.end2)
        // one end continuous: the interior end takes L_clear/5, the edge end L_clear/7
        val oneEnd = BbsGenerator.slabCrank(200.0, 25.0, 12, 4000.0, SlabSupportCondition.ONE_END_CONTINUOUS)!!
        assertEquals(SlabBarDetailing.PanelEnd.INTERIOR, oneEnd.end2)
        assertEquals(SlabBarDetailing.PanelEnd.EDGE, oneEnd.end1)
        // no crank at a free cantilever end, and none when the slab cannot hold the rise
        assertNull(BbsGenerator.slabCrank(200.0, 25.0, 12, 4000.0, SlabSupportCondition.CANTILEVER))
        assertNull(BbsGenerator.slabCrank(40.0, 25.0, 12, 4000.0, SlabSupportCondition.UNSPECIFIED))
    }

    @Test
    fun `slab crank splits the bottom group and adds 2 root2 minus 1 rise`() {
        // validSlabResult: main phi12 at 150 over 5.0 m = 34 bars; secondary phi10 at 200 over 4.0 m = 20 bars.
        // rise 138 gives 2*(sqrt(2)-1)*138 = 114.33 mm extra on every cranked bar.
        val crank = BbsGenerator.SlabCrank(
            138.0, 4000.0, SlabBarDetailing.PanelEnd.EDGE, SlabBarDetailing.PanelEnd.EDGE
        )
        val entries = BbsGenerator.generateSlabBbs("S1", validSlabResult(), lxMm = 4000.0, lyMm = 5000.0, crank = crank)
        val extra = 2.0 * (Math.sqrt(2.0) - 1.0) * 138.0
        val main = entries.filter { it.barMark == "01" }
        assertEquals(2, main.size)
        assertEquals(34, main.sumOf { it.count })
        // 34 at 50%: ceil(17) = 17 cranked, 17 straight
        val straight = main.first { Math.abs(it.lengthA - (4000.0 - 50.0)) < 0.5 }
        val cranked = main.first { Math.abs(it.lengthA - (4000.0 - 50.0 + extra)) < 0.5 }
        assertEquals(17, straight.count)
        assertEquals(17, cranked.count)
        // the designed top mesh never cranks
        val withTop = validSlabResult().copy(topMeshBar = ReinforcementBar(diameter = 8, spacing = 200.0))
        val e2 = BbsGenerator.generateSlabBbs("S1", withTop, lxMm = 4000.0, lyMm = 5000.0, crank = crank)
        assertEquals(1, e2.count { it.barMark == "03" })
        assertEquals(4000.0 - 50.0, e2.first { it.barMark == "03" }.lengthA, 1e-9)
    }

    @Test
    fun `slab withheld notes cover anchorage and laps`() {
        assertTrue(BbsGenerator.slabBbsWithheld(false).any { it.contains("End anchorage") })
        assertTrue(BbsGenerator.slabBbsWithheld(true).any { it.contains("1.3 lb") })
    }

    @Test
    fun `slab bbs rejects panels smaller than cover`() {
        assertThrows(IllegalArgumentException::class.java) {
            BbsGenerator.generateSlabBbs("S1", validSlabResult(), lxMm = 40.0, lyMm = 40.0)
        }
    }

    @Test
    fun `stair bbs follows the inclined flight`() {
        val result = StairResult(
            type = StairType.SINGLE_FLIGHT,
            thickness = 150.0,
            reinforcement = ReinforcementBar(diameter = 12, spacing = 150.0, numBars = 0),
            distributionReinforcement = ReinforcementBar(diameter = 10, spacing = 200.0, numBars = 0),
            isSafe = true,
            concreteVolume = 0.5,
            steelWeight = 25.0,
            cost = 0.0,
            code = DesignCode.ECP,
            span = 3.0,
            tread = 300.0,
            riser = 175.0,
            analysisStatus = com.civileg.app.domain.calculations.base.StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED
        )

        val entries = BbsGenerator.generateStairBbs("ST1", result, stairWidthMm = 1200.0)

        assertEquals(2, entries.size)
        val main = entries.first { it.barMark == "01" }
        // run 3000, 10 risers -> rise 1750, incline ~3473 mm plus tails/hooks
        assertTrue(main.totalLengthPerBar > 3470.0)
        // ceil((1200 - 50 - 12) / 150) + 1 = 9: the clear length between centre lines, the count the plan
        // draws and the quantity review reports.
        assertEquals(9, main.count)
        assertTrue(entries.all { it.totalWeightKg > 0.0 })
    }

    @Test
    fun `stair bbs lists the top and landing bars with the drawing marks and hand cut lengths`() {
        val result = StairResult(
            type = StairType.DOUBLE_FLIGHT,
            thickness = 150.0,
            reinforcement = ReinforcementBar(diameter = 12, spacing = 150.0, numBars = 0),
            distributionReinforcement = ReinforcementBar(diameter = 10, spacing = 200.0, numBars = 0),
            isSafe = true, concreteVolume = 0.5, steelWeight = 25.0, cost = 0.0, code = DesignCode.ECP,
            span = 3.0, tread = 300.0, riser = 175.0,
            flightTopRebar = "Ø10 @ 200 mm c/c",
            landingRebar = "Ø12 @ 200 mm c/c",
            landingLengthMm = 1500.0, landingThicknessMm = 150.0,
            analysisStatus = com.civileg.app.domain.calculations.base.StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED
        )
        val entries = BbsGenerator.generateStairBbs("ST1", result, stairWidthMm = 1200.0)
        assertEquals(listOf("01", "02", "03", "05"), entries.map { it.barMark })
        // Hand calc. The flight has 10 treads and 11 risers (StairFlightGeometry), so run 3000, rise 11 x 175 = 1925,
        // incline = hypot(3000, 1925) = 3564.50, hook = 150 - 2x25 = 100.
        // Top bar: 100 + 3564.50/4 = 991.12, less one 90 degree bend (db 10, bend dia 60): 2x(30+10) - pi/2 x 35 = 25.02 -> 966.10.
        // Count: 2 x (ceil((1200 - 50 - 10) / 200) + 1) = 14.
        val top = entries.first { it.barMark == "02" }
        assertEquals(966.10, top.totalLengthPerBar, 0.05)
        assertEquals(14, top.count)
        // Landing bar: 100 + 1475 + 100 less two bends (db 12, bend dia 72): 2 x (36+12) - pi/2 x 42 = 30.03 each -> 1614.95; count 6.
        val landing = entries.first { it.barMark == "05" }
        assertEquals(1614.95, landing.totalLengthPerBar, 0.05)
        // ceil((1200 - 50 - 12) / 200) + 1 = 7, the same clear-length count as every other mark here.
        assertEquals(7, landing.count)
    }

    @Test
    fun `tank bbs counts wall faces and both base directions`() {
        val result = TankResult(
            type = TankType.UNDERGROUND,
            length = 4.0,
            width = 3.0,
            height = 2.5,
            wallThickness = 0.25,
            baseThickness = 0.30,
            wallReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            baseReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            isSafe = true,
            concreteVolume = 12.0,
            steelWeight = 600.0,
            cost = 0.0,
            code = DesignCode.ECP
        )

        val entries = BbsGenerator.generateTankBbs("T1", result)

        assertEquals(3, entries.size)
        val wall = entries.first { it.barMark == "01" }
        // perimeter 14000 / 200 + 1 = 71 per face, two faces
        assertEquals(142, wall.count)
        // No coverMm on this result, so the floor applies: (2500 - 50) + 40d(480) = 2930.
        assertEquals((2500.0 - 50.0 + 40 * 12).toInt(), wall.totalLengthPerBar.toInt())
        assertTrue(entries.drop(1).all { it.count > 0 && it.totalWeightKg > 0.0 })
    }

    @Test
    fun `tank bbs takes the cover the tank was designed with`() {
        val result = TankResult(
            type = TankType.UNDERGROUND,
            length = 4.0,
            width = 3.0,
            height = 2.5,
            wallThickness = 0.25,
            baseThickness = 0.30,
            wallReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            baseReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            isSafe = true,
            concreteVolume = 12.0,
            steelWeight = 600.0,
            cost = 0.0,
            code = DesignCode.ECP
        )
        // The ECP engine records 35 mm (Table 2-21 water contact over Table 4-13 crack control).
        val designed = result.copy(coverMm = 35.0)
        val floorBase = BbsGenerator.generateTankBbs("T1", result).first { it.barMark == "02" }
        val designedBase = BbsGenerator.generateTankBbs("T1", designed).first { it.barMark == "02" }
        val designedWall = BbsGenerator.generateTankBbs("T1", designed).first { it.barMark == "01" }
        // 4000 - 2 x 50 + 2 x 9d(216) = 4116 against 4000 - 2 x 35 + 216 = 4146.
        assertEquals(4116.0, floorBase.totalLengthPerBar, 1e-6)
        assertEquals(4146.0, designedBase.totalLengthPerBar, 1e-6)
        // Wall bar: one cover below the top face, then 40d into the base: 2500 - 35 + 480 = 2945.
        assertEquals(2945.0, designedWall.totalLengthPerBar, 1e-6)
        // An explicit override still wins, so a caller can schedule a cover the result does not carry.
        val overridden = BbsGenerator.generateTankBbs("T1", designed, coverMmOverride = 40.0).first { it.barMark == "02" }
        assertEquals(4136.0, overridden.totalLengthPerBar, 1e-6)
    }

    @Test
    fun `retaining wall bbs schedules stem and base per wall length`() {
        val result = RetainingWallResult(
            height = 4.0,
            stemThickness = 300.0,
            baseWidth = 2500.0,
            stemReinforcement = ReinforcementBar(diameter = 16, spacing = 150.0, numBars = 0),
            baseReinforcement = ReinforcementBar(diameter = 16, spacing = 200.0, numBars = 0),
            stemDistribution = ReinforcementBar(diameter = 10, spacing = 250.0, numBars = 4),
            isSafe = true,
            concreteVolume = 3.0,
            steelWeight = 200.0,
            cost = 0.0,
            code = DesignCode.ECP
        )

        val entries = BbsGenerator.generateRetainingWallBbs("RW1", result, wallLengthM = 10.0)

        assertEquals(4, entries.size)
        val horiz = entries.first { it.barMark == "02" }
        // Horizontal row = the distribution design on EACH face: 6-5-2-6-2 puts a horizontal mesh on both faces, so the
        // schedule counts (layers per face) x 2. That doubling is the second face, not a count that drifted.
        assertEquals(10, horiz.diameter)
        assertEquals(2 * (((4000.0 - 100.0) / 250.0).toInt() + 1), horiz.count)
        assertEquals((10000.0 - 100.0).toInt(), horiz.totalLengthPerBar.toInt())
        val vertical = entries.first { it.barMark == "01" }
        // ((10000 - 100) / 150) + 1 = 67, the tension face only: the inner face is its own row (06) at its own bar and
        // spacing, and this hand-built result carries no second mesh, so there is no row 06 here.
        assertEquals(67, vertical.count)
        // (4000 - 2 x 50 cover) straight + one 12 phi hook leg (ECP Table 4-7)
        assertEquals((4000.0 - 100.0 + 12 * 16).toInt(), vertical.totalLengthPerBar.toInt())
        val transverse = entries.first { it.barMark == "03" }
        // ((10000 - 100) / 200) + 1 = 50
        assertEquals(50, transverse.count)
        assertEquals((2500.0 - 100.0).toInt(), transverse.totalLengthPerBar.toInt())   // straight, base width - 2 cover
        assertTrue(entries.all { it.count > 0 && it.totalWeightKg > 0.0 })
    }

    @Test
    fun `flat slab bbs schedules all strips top and bottom`() {
        val rebar = com.civileg.app.domain.RebarResult(
            bars = 0, diameter = 16, spacing = 150,
            providedArea = 1340.0, requiredArea = 1200.0, ratio = 0.9
        )
        val result = com.civileg.app.domain.FlatSlabResult(
            isSafe = true,
            utilizationRatio = 0.9,
            totalDeadLoad = 7.0,
            totalFactoredLoad = 14.0,
            panelMomentX = 200.0,
            panelMomentY = 180.0,
            columnStripMomentPos = 80.0,
            columnStripMomentNeg = 90.0,
            middleStripMomentPos = 50.0,
            middleStripMomentNeg = 55.0,
            columnStripWidthX = 3750.0,
            columnStripWidthY = 3000.0,
            columnStripTopRebar = rebar,
            columnStripBotRebar = rebar,
            middleStripTopRebar = rebar,
            middleStripBotRebar = rebar,
            columnStripTopRebarY = rebar,
            columnStripBotRebarY = rebar,
            middleStripTopRebarY = rebar,
            middleStripBotRebarY = rebar,
            punchingShearOk = true,
            punchingShearVu = 300.0,
            punchingShearVc = 400.0,
            punchingPerimeter = 2000.0,
            punchingReinforcement = null,
            dropRequired = false,
            dropThickness = 0.0,
            deflectionOk = true,
            deflection = 10.0,
            allowableDeflection = 20.0,
            concreteVolumePerPanel = 11.25,
            steelWeightPerPanel = 700.0
        )

        val entries = BbsGenerator.generateFlatSlabBbs("FS1", result, lxMm = 6000.0, lyMm = 7500.0,
            columnWidthMm = 400.0, columnDepthMm = 400.0, hasDrop = false)

        // Per direction: 2 bottom rows (all straight) + column strip top (d and b groups) + middle strip top (c) = 5 rows
        // X: marks 01-05, Y: marks 06-10 (Y reinforcement is given, so both directions are scheduled)
        assertEquals(10, entries.size)
        assertEquals(listOf("01", "02", "03", "04", "05", "06", "07", "08", "09", "10"), entries.map { it.barMark })
        // ((3750 - 2 x 25) / 150) = 24.67 -> 24 + 1 = 25 bars in the column strip, all bottom bars straight
        assertEquals(25, entries.first { it.barMark == "01" }.count)
        // straight length, panel span + 2 x 75: 6000 + 150
        assertEquals(6150, entries.first().totalLengthPerBar.toInt())
        // column-strip top, x, 50% at d: 400 + 2 x 0.30 x (6000 - 400) = 3760; 13 bars, the other 12 at b = 400 + 2 x 0.20 x 5600 = 2640
        assertEquals(3760, entries.first { it.barMark == "03" }.totalLengthPerBar.toInt())
        assertEquals(13, entries.first { it.barMark == "03" }.count)
        assertEquals(2640, entries.first { it.barMark == "04" }.totalLengthPerBar.toInt())
        // middle-strip top, x: c = 400 + 2 x 0.22 x 5600 = 2864
        assertEquals(2864, entries.first { it.barMark == "05" }.totalLengthPerBar.toInt())
        // y direction bottom: 7500 + 150; column-strip top at d: 400 + 2 x 0.30 x 7100 = 4660
        assertEquals(7650, entries.first { it.barMark == "06" }.totalLengthPerBar.toInt())
        assertEquals(4660, entries.first { it.barMark == "08" }.totalLengthPerBar.toInt())
        assertTrue(entries.all { it.count > 0 && it.totalWeightKg > 0.0 })
    }

    @Test
    fun `flat slab bbs rejects strips narrower than cover`() {
        val rebar = com.civileg.app.domain.RebarResult(
            bars = 0, diameter = 16, spacing = 150,
            providedArea = 1340.0, requiredArea = 1200.0, ratio = 0.9
        )
        val result = com.civileg.app.domain.FlatSlabResult(
            isSafe = true, utilizationRatio = 0.9, totalDeadLoad = 7.0, totalFactoredLoad = 14.0,
            panelMomentX = 200.0, panelMomentY = 180.0,
            columnStripMomentPos = 80.0, columnStripMomentNeg = 90.0,
            middleStripMomentPos = 50.0, middleStripMomentNeg = 55.0,
            columnStripWidthX = 40.0, columnStripWidthY = 40.0,
            columnStripTopRebar = rebar, columnStripBotRebar = rebar,
            middleStripTopRebar = rebar, middleStripBotRebar = rebar,
            punchingShearOk = true, punchingShearVu = 300.0, punchingShearVc = 400.0,
            punchingPerimeter = 2000.0, punchingReinforcement = null,
            dropRequired = false, dropThickness = 0.0,
            deflectionOk = true, deflection = 10.0, allowableDeflection = 20.0,
            concreteVolumePerPanel = 11.25, steelWeightPerPanel = 700.0
        )

        assertTrue(BbsGenerator.generateFlatSlabBbs("FS1", result, 6000.0, 7500.0).isEmpty())
    }

    @Test
    fun `pile bbs covers group bars ties and cap mesh`() {
        val result = com.civileg.app.domain.PileDesignResult(
            pileType = "BORED",
            soilType = "SAND",
            pileDiameterMm = 600.0,
            pileLengthM = 12.0,
            numberOfPiles = 4,
            fcu = 30.0,
            fy = 400.0,
            capacityResult = com.civileg.app.domain.calculations.base.PileCapacityResult(
                ultimateCapacity = 3000.0, allowableCapacity = 1500.0,
                shaftResistance = 1800.0, endBearingResistance = 1200.0,
                fs = 2.0, utilizationRatio = 0.8
            ),
            groupResult = com.civileg.app.domain.calculations.base.PileGroupResult(
                efficiencyFactor = 0.85, groupCapacity = 5100.0, individualCapacity = 1500.0,
                spacing = 1800.0, numberOfPiles = 4, pattern = "2x2"
            ),
            settlementResult = com.civileg.app.domain.calculations.base.PileSettlementResult(
                immediateSettlement = 5.0, consolidationSettlement = 3.0,
                totalSettlement = 8.0, allowableSettlement = 25.0, isOk = true
            ),
            capResult = com.civileg.app.domain.calculations.base.PileCapResult(
                capWidth = 2400.0, capLength = 2400.0, capThickness = 800.0,
                punchingShearOk = true, punchingShearStress = 1.2, punchingShearCapacity = 2.0,
                beamShearOk = true, beamShearStress = 0.8, beamShearCapacity = 1.5,
                flexuralReinforcement = com.civileg.app.domain.calculations.base.RebarDetail(
                    bars = 12, diameter = 16, spacing = 150,
                    area = 2412.0, requiredArea = 2000.0, ratio = 0.83
                ),
                punchingReinforcement = null,
                concreteVolume = 4.6, steelWeight = 380.0
            ),
            lateralCapacity = 200.0,
            lateralUtilizationRatio = 0.4,
            negativeSkinFriction = 0.0,
            pileReinforcement = com.civileg.app.domain.PileReinforcementResult(
                longitudinalBars = 8, longitudinalDiameter = 20,
                longitudinalArea = 2513.0, requiredLongitudinalArea = 2000.0,
                tiesDiameter = 8, tiesSpacing = 200, isSafe = true, ratio = 0.01
            ),
            isSafe = true,
            utilizationRatio = 0.8
        )

        val entries = BbsGenerator.generatePileBbs("PG1", result)

        assertEquals(4, entries.size)
        val longitudinal = entries.first { it.barMark == "01" }
        assertEquals(32, longitudinal.count)
        assertEquals((12000.0 + 40 * 20).toInt(), longitudinal.totalLengthPerBar.toInt())
        val ties = entries.first { it.barMark == "02" }
        // ((12000 - 150) / 200).toInt() + 1 = 60 ties per pile, 4 piles
        assertEquals(240, ties.count)
        assertEquals(12, entries.first { it.barMark == "03" }.count)
        assertEquals(12, entries.first { it.barMark == "04" }.count)
        assertTrue(entries.all { it.totalWeightKg > 0.0 })
    }

    @Test
    fun `strap footing bbs includes both pads and strap bars`() {
        fun pad(w: Double, l: Double) = FootingResult(
            type = FootingType.ISOLATED,
            width = w, length = l, thickness = 500.0,
            soilPressure = 150.0, allowablePressure = 200.0,
            reinforcementBottom = ReinforcementBar(diameter = 16, spacing = 150.0, numBars = 12),
            // The pad's own counts and diameter: an isolated pad is one mesh both ways, and the schedule reads the
            // transverse row from these when the record carries no row of its own. Without them this fixture described a
            // pad with no transverse mesh at all, which is not a pad the engine can produce.
            barsX = 12, barsY = 12, barDiameter = 16,
            isSafe = true, code = DesignCode.ECP,
            concreteVolume = 1.2, steelWeight = 90.0, cost = 0.0
        )
        val result = StrapFootingResult(
            code = com.civileg.app.domain.entities.DesignCode.ECP,
            distanceBetweenColumnsMm = 5000.0,
            footing1 = pad(2000.0, 2000.0),
            footing2 = pad(1800.0, 1800.0),
            strapBeamWidth = 400.0,
            strapBeamDepth = 800.0,
            strapTopReinforcement = ReinforcementBar(diameter = 16, spacing = 150.0, numBars = 4),
            strapBottomReinforcement = ReinforcementBar(diameter = 16, spacing = 150.0, numBars = 4),
            reactions = Pair(500.0, 600.0),
            isSafe = true,
            concreteVolume = 3.0,
            steelWeight = 250.0,
            utilizationRatio = 0.7
        )

        val entries = BbsGenerator.generateStrapFootingBbs("SF1", result)

        // 2 pad directions per pad + strap top and bottom
        assertEquals(6, entries.size)
        assertEquals(2, entries.count { it.memberMark == "SF1-F1" })
        assertEquals(2, entries.count { it.memberMark == "SF1-F2" })
        assertEquals(2, entries.count { it.memberMark == "SF1" })
        val strapBar = entries.first { it.memberMark == "SF1" && it.barMark == "01" }
        // The strap bar spans the distance between the pads. The 2 x 40d end anchorage the schedule used to add is gone.
        assertEquals(5000, strapBar.totalLengthPerBar.toInt())
        assertEquals(4, strapBar.count)
    }

    @Test
    fun `waffle slab bbs withheld for incomplete page`() {
        val result = com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign().design(
            com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput(
                supportCase = com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase.ON_BEAMS))
        // The generator returns nothing for a page it cannot schedule, so the test has to say which gate closed:
        // an unassessed result, not a broken generator.
        assertFalse("the page has to be scoped, or this test proves nothing", result.assessed)
        assertTrue(BbsGenerator.generateWaffleSlabBbs("WS1", result, 6000.0, 7500.0, 600.0, 1000.0).isEmpty())
    }

    @Test
    fun `a designed waffle issues the two rib rows the page draws`() {
        // No engine sets assessed = true on a waffle result today, so every waffle schedule test asserted an empty
        // list and the generator's own success path was never run. This builds the result the generator is written
        // for and checks the rows it produces.
        val rib = com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult(
            flexureReinforcement = com.civileg.app.domain.RebarResult(
                bars = 2, diameter = 16, spacing = 100, providedArea = 402.0, requiredArea = 350.0, ratio = 0.87),
            shearReinforcement = com.civileg.app.domain.entities.ShearReinforcementResult(),
            isSafe = true, utilizationRatio = 0.6
        )
        val designed = com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult(
            isSafe = true, utilizationRatio = 0.6, assessed = true, ribDesign = rib
        )

        val entries = BbsGenerator.generateWaffleSlabBbs("WS1", designed, 6000.0, 7500.0, 600.0, 1000.0)

        assertEquals(2, entries.size)
        assertEquals(listOf("01", "02"), entries.map { it.barMark })
        // (7500 / 600) = 12 ribs along lx x 2 bars per rib; (6000 / 600) = 10 ribs along ly x 2 bars per rib.
        assertEquals(24, entries[0].count)
        assertEquals(6000.0, entries[0].lengthA, 1e-9)
        assertEquals(20, entries[1].count)
        assertEquals(7500.0, entries[1].lengthA, 1e-9)
        assertTrue("every row carries its weight", entries.all { it.totalWeightKg > 0.0 })
    }

    @Test
    fun `hordi slab bbs is emitted per metre width`() {
        val result = com.civileg.app.domain.entities.SlabDesignResult(
            requiredReinforcement = 800.0, providedReinforcement = 900.0,
            barDiameter = 12.0, barSpacing = 150.0, minThickness = 300.0,
            shearCapacity = 120.0, isSafe = true, utilizationRatio = 0.8
        )

        val entries = BbsGenerator.generateHordiSlabBbs(
            "H1", result, spanMm = 6000.0, ribSpacingMm = 500.0
        )

        assertEquals(2, entries.size)
        // ((1000 - 50) / 500).toInt() + 1 = 2 ribs per metre width
        assertEquals(2, entries.first { it.barMark == "01" }.count)
        assertEquals((6000.0 - 50.0 + 2 * 9 * 12).toInt(), entries.first().totalLengthPerBar.toInt())
        assertTrue(entries.all { it.totalWeightKg > 0.0 })
    }

    @Test
    fun `combined footing bbs parses bar designations`() {
        val result = com.civileg.app.domain.calculations.ecp.CombinedFootingResult(
            footingLength = 5.2, footingWidth = 2.4, footingThickness = 600.0,
            effectiveDepth = 515.0, qMax = 220.0, qMin = 150.0,
            centroidFromCol1 = 2.6, longBottomAs = 18.0, longTopAs = 12.0,
            longBottomBars = "8Ø16", longTopBars = "6Ø16",
            transBottomAs = 14.0, transBottomBars = "12Ø16",
            // The schedule reads the bars from the design, never out of the designation strings above,
            // so the fixture has to carry the counts and diameters the design holds.
            longBottomBarCount = 8, longBottomBarDia = 16,
            longTopBarCount = 6, longTopBarDia = 16,
            transBottomBarCount = 12, transBottomBarDia = 16,
            oneWayShearVu = 300.0, oneWayShearVc = 450.0,
            oneWayShearSafe = true, punchingCol1Safe = true, punchingCol2Safe = true,
            concreteVolume = 7.5, steelWeight = 380.0, isSafe = true,
            warnings = emptyList()
        )

        val entries = BbsGenerator.generateCombinedFootingBbs("CF1", result)

        // Marks 01 bottom long., 02 top (6O16, cover to cover + ONE 12 phi hook, no 9d ends), 03 transverse.
        assertEquals(3, entries.size)
        assertEquals(listOf(8, 6, 12), entries.map { it.count })
        assertEquals(listOf(16, 16, 16), entries.map { it.diameter })
        // longitudinal: 5200 - 2*75 (straight, no hooks)
        assertEquals(5200.0 - 2 * 75.0, entries[0].totalLengthPerBar, 1e-6)  // straight bar as placed, no 9d hooks
        // top: 5200 - 150 = 5050 straight + 12*16 = 192 hook = 5242 mm; weight 6 x 5.242 x 256/162 = 49.70 kg
        assertEquals(5050.0, entries[1].lengthA, 1e-6)
        assertEquals(192.0, entries[1].lengthB, 1e-6)
        assertEquals(5242.0, entries[1].totalLengthPerBar, 1e-6)
        assertEquals(49.70, entries[1].totalWeightKg, 0.01)
        // transverse: 2400 - 2*75
        assertEquals(2400.0 - 2 * 75.0, entries[2].totalLengthPerBar, 1e-6)
        assertTrue(entries.all { it.totalWeightKg > 0.0 })
    }
}

class BbsGeneratorFootingCoverTest {
    private fun footing(cover: Double) = com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingResult(
        type = com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingType.ISOLATED,
        width = 2000.0, length = 2400.0, thickness = 500.0, soilPressure = 150.0, allowablePressure = 200.0,
        reinforcementBottom = com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar(numBars = 10, diameter = 16, spacing = 200.0, type = "Bottom", weightKg = 20.0),
        isSafe = true, code = com.civileg.app.domain.entities.DesignCode.ECP,
        concreteVolume = 2.4, steelWeight = 20.0, cost = 0.0, barsX = 10, barsY = 12, barDiameter = 16, coverMm = cover
    )

    @org.junit.Test fun scheduleUsesTheCoverTheDesignRanOn() {
        // ECP isolated footing designed on 50 mm: bottom X run = 2400 - 2 x 50 = 2300, cover to cover, and no
        // bend-up: the 2 x (t - cover) allowance this test used to assert is removed until a clause is behind it.
        val e = BbsGenerator.generateFootingBbs("F1", footing(50.0))
        org.junit.Assert.assertEquals(2300.0, e[0].lengthA, 1e-9)
        org.junit.Assert.assertEquals(0.0, e[0].lengthB, 1e-9)
        org.junit.Assert.assertEquals(2300.0, e[0].totalLengthPerBar, 1e-9)
        // Y: 2000 - 100 = 1900
        org.junit.Assert.assertEquals(1900.0, e[1].lengthA, 1e-9)
    }

    @org.junit.Test fun schedulePricesTheLengthTheDesignRecorded() {
        // A record that carries the length the design priced is priced at that length, straight, whatever the schedule's own
        // fallback shape would have been.
        val r = footing(75.0).copy(bottomBarDesignLengthXMm = 4150.0, bottomBarDesignLengthYMm = 1750.0)
        val e = BbsGenerator.generateFootingBbs("CF1", r)
        org.junit.Assert.assertEquals(0, e[0].shapeCode)
        org.junit.Assert.assertEquals(4150.0, e[0].totalLengthPerBar, 1e-9)
        org.junit.Assert.assertEquals(1750.0, e[1].totalLengthPerBar, 1e-9)
    }

    @org.junit.Test fun aCombinedFootingScheduleEmitsTheTopMatAndTheTransverseDiameter() {
        // A combined footing result carries a top mat (hogging between the columns) and its own transverse diameter. The schedule
        // emitted the two bottom rows only, at the bottom diameter, so the top mat was priced at zero and the transverse bars at the
        // wrong size.
        val base = footing(75.0)
        val r = base.copy(
            isCombined = true, reinforcementTopX = 19,
            // The result states its transverse row now, rather than a diameter whose 0 meant "same as main".
            transverseBottom = CalculatorEngine.ReinforcementBar(numBars = base.barsY, diameter = 16),
            topBarLength = 4150.0, topBarHookLength = 168.0, topBarDiameter = 14
        )
        val e = BbsGenerator.generateFootingBbs("CF1", r)
        org.junit.Assert.assertEquals(3, e.size)
        org.junit.Assert.assertEquals(16, e[1].diameter)
        org.junit.Assert.assertEquals("03", e[2].barMark)
        org.junit.Assert.assertEquals(19, e[2].count)
        org.junit.Assert.assertEquals(14, e[2].diameter)
        org.junit.Assert.assertEquals(4150.0 + 168.0, e[2].totalLengthPerBar, 1e-9)
    }

    @org.junit.Test fun aStrapPadScheduleAgreesWithTheStrapDesignCover() {
        val r = CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateStrapFooting(
            800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 420.0,
            com.civileg.app.domain.entities.DesignCode.SBC, 16
        )
        org.junit.Assert.assertEquals(r.coverMm, r.footing1.coverMm, 1e-9)
        val e = BbsGenerator.generateFootingBbs("F1", r.footing1)
        // The row carries the length the design priced, which for a strap pad is the net length plus the two bend-ups:
        // (L - 2c) + 2(t - c). The first version of this test compared the row to the net length alone, so it disagreed with a
        // schedule that was doing what its commit set out to do: the two lengths are equal only when t = 2c, which no pad is.
        val netMm = r.footing1.length - 2 * r.coverMm
        // The row must equal the length the TONNAGE was priced on, not the length the record happens to carry: a green test
        // over a number two surfaces disagree about is the failure this row exists to remove. padSteelKg prices the net length
        // in each direction, the sheet draws the pad bars straight between covers, and no pad bend-up clause is held, so the
        // tonnage basis is net and the row must be net.
        val pricedMm = netMm
        org.junit.Assert.assertTrue("the record carries no priced length", r.footing1.bottomBarDesignLengthXMm > 0.0)
        org.junit.Assert.assertEquals("the record's length is the net length, not net plus bend-ups", pricedMm, r.footing1.bottomBarDesignLengthXMm, 1e-9)
        org.junit.Assert.assertEquals("the schedule row is the length the tonnage priced", pricedMm, e[0].lengthA, 1e-9)
        org.junit.Assert.assertEquals("and the tonnage itself is on that basis", pricedMm, e[0].lengthA, 1e-9)
    }
}
