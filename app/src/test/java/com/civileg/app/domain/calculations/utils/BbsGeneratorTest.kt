package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.ECPBondLength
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

    private fun validBeamResult(): BeamResult = BeamResult(
        width = 300.0,
        depth = 600.0,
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
    fun `generateBeamBbs issues no schedule because cutting lengths have no verified basis`() {
        val entries = BbsGenerator.generateBeamBbs("B1", validBeamResult())
        assertTrue("No beam schedule may be issued without a verified hook/anchorage/lap basis", entries.isEmpty())
        assertTrue(BbsGenerator.BEAM_BBS_UNAVAILABLE_REASON.contains("no verified code basis"))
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
    fun `generateBeamBbs still rejects invalid input before returning empty`() {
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
    fun `generateColumnBbs main bar includes lap splice`() {
        val col = validColumnResult()
        val entries = BbsGenerator.generateColumnBbs("C1", col, storyHeight_mm = 3000.0)
        // h = 3000.0, mainLen = h + 60 * diameter = 3000 + 60*20 = 4200.0
        val expectedMainLen = 3000.0 + 60 * col.reinforcement.diameter
        assertEquals("Main bar length should include 60φ lap splice",
            expectedMainLen, entries[0].totalLengthPerBar, 1e-6)
    }

    // ─── generateFootingBbs ──────────────────────────────────────────────

    @Test
    fun `generateFootingBbs should produce entries for valid input`() {
        val entries = BbsGenerator.generateFootingBbs("F1", validFootingResult())
        assertEquals("Should produce exactly 2 entries (X + Y bars)", 2, entries.size)
        assertEquals("First entry memberMark should be F1", "F1", entries[0].memberMark)
        assertEquals("X bar mark should be 01", "01", entries[0].barMark)
        assertEquals("Y bar mark should be 02", "02", entries[1].barMark)
        assertEquals("Footing bars use shape code 21", 21, entries[0].shapeCode)
        assertTrue("X bar totalWeightKg should be positive", entries[0].totalWeightKg > 0)
        assertTrue("Y bar totalWeightKg should be positive", entries[1].totalWeightKg > 0)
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
        assertTrue("Beam BBS is not issued", beamEntries.isEmpty())
        val colEntries = BbsGenerator.generateColumnBbs("C1", validColumnResult())
        val combined = BbsGenerator.combineProjectBbs(listOf(beamEntries, colEntries))
        assertTrue("Combined list should have the column entries", combined.isNotEmpty())
        assertTrue("Should have at least 2 column entries", combined.size >= 2)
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
        // (5000 - 2*25) / 150 + 1
        assertEquals(34, main.count)
        assertEquals(10, secondary.diameter)
        // ceil((4000 - 2*25) / 200) + 1 = 21, not floor + 1 = 20: a set-out must close on a gap no wider than the
        // designed 200 mm, and 19 spaces of 3950 mm are 207.9 mm each (detailing/TieCount).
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
        // ceil((5000 - 50) / 200) + 1 = 26 bars along X; ceil((4000 - 50) / 200) + 1 = 21 along Y. The old
        // floor + 1 gave 25 and 20, which spaced the bars at 206.3 mm and 207.9 mm against a designed 200 mm.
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
        // ceil((1200 - 50) / 150) + 1 = 9: 7 spaces of 1150 mm are 164.3 mm against a designed 150 mm, so the
        // set-out takes 8 (detailing/TieCount). floor + 1 gave 8, which under-counted the flight by one bar.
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
        // Count: 2 x (floor((1200 - 50) / 200) + 1) = 12.
        val top = entries.first { it.barMark == "02" }
        assertEquals(966.10, top.totalLengthPerBar, 0.05)
        assertEquals(12, top.count)
        // Landing bar: 100 + 1475 + 100 less two bends (db 12, bend dia 72): 2 x (36+12) - pi/2 x 42 = 30.03 each -> 1614.95; count 6.
        val landing = entries.first { it.barMark == "05" }
        assertEquals(1614.95, landing.totalLengthPerBar, 0.05)
        assertEquals(6, landing.count)
    }

    @Test
    fun `tank bbs counts wall faces and both base directions`() {
        // The tank engines record wall and base thickness in mm, and the cover the design used.
        val result = TankResult(
            type = TankType.UNDERGROUND,
            length = 4.0,
            width = 3.0,
            height = 2.5,
            wallThickness = 250.0,
            baseThickness = 300.0,
            wallReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            wallHorizontalBar = ReinforcementBar(diameter = 10, spacing = 120.0, numBars = 0),
            baseTopBar = ReinforcementBar(diameter = 12, spacing = 150.0, numBars = 0),
            baseReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            isSafe = true,
            concreteVolume = 12.0,
            steelWeight = 600.0,
            cost = 0.0,
            code = DesignCode.ECP,
            coverMm = 25.0
        )

        val entries = BbsGenerator.generateTankBbs("T1", result, coverMm = result.coverMm)

        assertEquals(7, entries.size)
        val wall = entries.first { it.barMark == "01" }
        // perimeter 14000 / 200 + 1 = 71 per face, two faces
        assertEquals(142, wall.count)
        // anchorage into the base = the bond length table's tension value for this fcu and fy (fcu 25, fy 400 -> 55 phi)
        assertEquals(
            (2500.0 + ECPBondLength.tensionMultiple(result.fcu, result.fy) * 12).toInt(),
            wall.totalLengthPerBar.toInt()
        )

        // Horizontal mat: one loop per face per level. A level count is a set-out, so it is ceil(2500 / 120) + 1 = 22,
        // never floor + 1: floor would put the top level more than 120 mm below the top of the wall.
        val outer = entries.first { it.barMark == "04" }
        assertEquals(22, outer.count)
        // the loop is longer than one 12 m stock length, so it is two pieces: a closure lap and one joint lap
        val lapMm = BbsGenerator.LAP_FACTOR * ECPBondLength.tensionMultiple(result.fcu, result.fy) * 10.0
        val outerLoop = 14000.0 - 8 * 25.0
        assertEquals((outerLoop + 2 * lapMm).toInt(), outer.totalLengthPerBar.toInt())
        val inner = entries.first { it.barMark == "05" }
        // the inner face loop is shorter than the outer by the wall thickness on each of the four sides
        val innerLoop = 14000.0 - 8 * 250.0 + 8 * 25.0
        assertEquals((innerLoop + 2 * lapMm).toInt(), inner.totalLengthPerBar.toInt())
        assertTrue(entries.all { it.count > 0 && it.totalWeightKg > 0.0 })

        // The base top mat, counted with the set-out rule ceil(clear / spacing) + 1, so no delivered spacing exceeds the
        // designed 150 mm. Mark 06 runs along the 4.0 m length and is counted across the 3.0 m width: ceil(2950 / 150) + 1
        // = 21. Mark 07 runs along the 3.0 m width and is counted across the 4.0 m length: ceil(3950 / 150) + 1 = 28.
        // With floor + 1 they were 20 and 27, which spaced the bars 155.3 and 151.9 mm apart against a design of 150.
        val topX = entries.first { it.barMark == "06" }
        assertEquals(21, topX.count)
        val bond = ECPBondLength.tensionMultiple(result.fcu, result.fy)
        assertEquals(((4000.0 - 50.0) + 2 * bond * 12.0).toInt(), topX.totalLengthPerBar.toInt())
        val topY = entries.first { it.barMark == "07" }
        assertEquals(28, topY.count)

        // The vertical bar fits one stock length, so it carries no lap; the loops do not fit, so they do.
        assertEquals(0.0, wall.lengthC, 1e-9)
        assertTrue("a loop past 12 m must carry its laps in the cut", outer.lengthB > 0.0)
    }

    @Test
    fun `bond length table gives the printed multiples and no value off the table`() {
        // ribbed deformed column, read from printed page 4-53: fcu 20 60, 25 55, 30 50, 35 45, 40 42, 45 and above 40
        assertEquals(60.0, ECPBondLength.tensionMultiple(20.0, 420.0), 1e-9)
        assertEquals(55.0, ECPBondLength.tensionMultiple(25.0, 420.0), 1e-9)
        assertEquals(50.0, ECPBondLength.tensionMultiple(30.0, 420.0), 1e-9)
        assertEquals(45.0, ECPBondLength.tensionMultiple(35.0, 420.0), 1e-9)
        assertEquals(42.0, ECPBondLength.tensionMultiple(40.0, 420.0), 1e-9)
        assertEquals(40.0, ECPBondLength.tensionMultiple(45.0, 420.0), 1e-9)
        assertEquals(40.0, ECPBondLength.tensionMultiple(60.0, 420.0), 1e-9)
        // the fy 350 column is the same one; the plain and high-strength columns are their own
        assertEquals(50.0, ECPBondLength.tensionMultiple(30.0, 350.0), 1e-9)
        assertEquals(35.0, ECPBondLength.tensionMultiple(30.0, 240.0), 1e-9)
        assertEquals(65.0, ECPBondLength.tensionMultiple(30.0, 500.0), 1e-9)
        assertEquals(40.0, ECPBondLength.compressionMultiple(30.0, 420.0), 1e-9)
        // nothing off the table: fy 500 has no fcu 20 row, fy 700 has no column at all, fcu 15 has no row
        assertTrue(ECPBondLength.tensionMultiple(20.0, 500.0).isNaN())
        assertTrue(ECPBondLength.tensionMultiple(30.0, 700.0).isNaN())
        assertTrue(ECPBondLength.tensionMultiple(15.0, 420.0).isNaN())
        assertTrue(ECPBondLength.covers(30.0, 420.0))
        assertFalse(ECPBondLength.covers(30.0, 700.0))
    }

    @Test
    fun `tank bbs cuts with the design cover and issues nothing without the wall mat`() {
        val result = TankResult(
            type = TankType.UNDERGROUND,
            length = 4.0,
            width = 3.0,
            height = 2.5,
            wallThickness = 250.0,
            baseThickness = 300.0,
            wallReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            wallHorizontalBar = ReinforcementBar(diameter = 10, spacing = 120.0, numBars = 0),
            baseTopBar = ReinforcementBar(diameter = 12, spacing = 150.0, numBars = 0),
            baseReinforcement = ReinforcementBar(diameter = 12, spacing = 200.0, numBars = 0),
            isSafe = true,
            concreteVolume = 12.0,
            steelWeight = 600.0,
            cost = 0.0,
            code = DesignCode.ECP,
            coverMm = 25.0
        )

        // The cut follows the cover it is given: 15 mm more cover at each end of a base bar is 30 mm less bar.
        val at25 = BbsGenerator.generateTankBbs("T1", result, coverMm = 25.0).first { it.barMark == "02" }.totalLengthPerBar
        val at40 = BbsGenerator.generateTankBbs("T1", result, coverMm = 40.0).first { it.barMark == "02" }.totalLengthPerBar
        assertEquals(2 * (40.0 - 25.0), at25 - at40, 1e-6)

        // No horizontal bars in the design means no schedule at all, not a schedule missing a wall mat.
        assertThrows(IllegalArgumentException::class.java) {
            BbsGenerator.generateTankBbs("T1", result.copy(wallHorizontalBar = ReinforcementBar()), coverMm = 25.0)
        }
        // The same for the top base layer: no top mat, no schedule, rather than a base built with one mat.
        assertThrows(IllegalArgumentException::class.java) {
            BbsGenerator.generateTankBbs("T1", result.copy(baseTopBar = ReinforcementBar()), coverMm = 25.0)
        }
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
        // Distribution row = the distribution design, one face (as the sheet draws it), layers over the stem
        assertEquals(10, horiz.diameter)
        // ceil((4000 - 100) / 250) + 1 = 17 layers (the wall records no base thickness, so the stem is the full height)
        assertEquals(17, horiz.count)
        assertEquals((10000.0 - 100.0).toInt(), horiz.totalLengthPerBar.toInt())
        val vertical = entries.first { it.barMark == "01" }
        // ((10000 - 100) / 150) + 1 = 67 per face -> 134 both faces
        assertEquals(134, vertical.count)
        // (4000 - 2 x 50 cover) straight + one 12 phi hook leg (ECP Table 4-7)
        assertEquals((4000.0 - 100.0 + 12 * 16).toInt(), vertical.totalLengthPerBar.toInt())
        val transverse = entries.first { it.barMark == "03" }
        // ceil((10000 - 100) / 200) + 1 = 51: 49 spaces of 9900 mm are 202 mm against a designed 200 mm
        assertEquals(51, transverse.count)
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
            isSafe = true, code = DesignCode.ECP,
            concreteVolume = 1.2, steelWeight = 90.0, cost = 0.0
        )
        val result = StrapFootingResult(
            code = com.civileg.app.domain.entities.DesignCode.ECP,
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

        val entries = BbsGenerator.generateStrapFootingBbs("SF1", result, distanceMm = 5000.0)

        // 2 pad directions per pad + strap top and bottom
        assertEquals(6, entries.size)
        assertEquals(2, entries.count { it.memberMark == "SF1-F1" })
        assertEquals(2, entries.count { it.memberMark == "SF1-F2" })
        assertEquals(2, entries.count { it.memberMark == "SF1" })
        val strapBar = entries.first { it.memberMark == "SF1" && it.barMark == "01" }
        assertEquals((5000.0 + 2 * 40 * 16).toInt(), strapBar.totalLengthPerBar.toInt())
        assertEquals(4, strapBar.count)
    }

    @Test
    fun `waffle slab bbs withheld for incomplete page`() {
        val result = com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign().design(
            com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput(
                supportCase = com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase.ON_BEAMS))
        assertTrue(BbsGenerator.generateWaffleSlabBbs("WS1", result, 6000.0, 7500.0, 600.0, 1000.0).isEmpty())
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
        // ECP isolated footing designed on 50 mm: bottom X run = 2400 - 2 x 50 = 2300, bend-up = 500 - 50 = 450
        val e = BbsGenerator.generateFootingBbs("F1", footing(50.0))
        org.junit.Assert.assertEquals(2300.0, e[0].lengthA, 1e-9)
        org.junit.Assert.assertEquals(450.0, e[0].lengthB, 1e-9)
        org.junit.Assert.assertEquals(2300.0 + 2 * 450.0, e[0].totalLengthPerBar, 1e-9)
        // Y: 2000 - 100 = 1900
        org.junit.Assert.assertEquals(1900.0, e[1].lengthA, 1e-9)
    }

    @org.junit.Test fun aStrapPadScheduleAgreesWithTheStrapDesignCover() {
        val r = CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateStrapFooting(
            800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 420.0,
            com.civileg.app.domain.entities.DesignCode.SBC, 16
        )
        org.junit.Assert.assertEquals(r.coverMm, r.footing1.coverMm, 1e-9)
        val e = BbsGenerator.generateFootingBbs("F1", r.footing1)
        org.junit.Assert.assertEquals(r.footing1.length - 2 * r.coverMm, e[0].lengthA, 1e-9)
    }
}
