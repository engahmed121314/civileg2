package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/**
 * Unit tests for ECPStaircase — ECP 203-2020 staircase design engine.
 * Covers geometry, loading, flexural design, shear design,
 * InputGuard validation, and edge cases.
 */
class ECPStaircaseTest {

    private lateinit var stair: ECPStaircase

    @Before
    fun setup() {
        stair = ECPStaircase()
    }

    // ═══════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════

    private fun defaultInput(
        stairType: StairType = StairType.STRAIGHT,
        span: Double = 3.0,
        totalRise: Double = 1.8,
        stairWidth: Double = 1.2,
        waistThickness: Double = 200.0,
        fcu: Double = 25.0,
        fy: Double = 360.0,
        deadLoad: Double = 6.0,
        liveLoad: Double = 4.0,
        riserCount: Int = 0,
        going: Double = 0.0
    ) = StaircaseInput(
        stairType, span, totalRise, stairWidth, waistThickness,
        fcu, fy, deadLoad, liveLoad, riserCount, going
    )

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path
    // ═══════════════════════════════════════════════════════════════

    // ── Minimum steel is a share of the actual concrete area, ECP 203 6-2-1-2-3 item 1 ──
    // The clause states the ratio on Ac, which for a stair slab is the waist: b x h. The engine read it on b x d,
    // so the floor sat under the clause by h/d - 15.5 per cent low on a 200 mm waist with a 169 mm effective depth.
    @Test
    fun `minimum main steel is the slab ratio on the gross waist, not on the effective depth`() {
        val fcu = 25.0
        val fy = 420.0
        val waist = 200.0
        val result = stair.designStaircase(defaultInput(fcu = fcu, fy = fy, waistThickness = waist))
        val minCheck = result.safetyChecks.first { it.name.contains("Minimum main steel") }
        val ratio = EcpMinSteel.ratioSlab(fcu, fy)

        assertEquals("As,min is ratio x b x h", ratio * 1000.0 * waist, minCheck.limit, 1e-6)
        // The old reading, on the first-pass effective depth (h - 25 cover - 6 mm bar radius), was smaller.
        val dFirstPass = waist - 25.0 - 6.0
        assertTrue(
            "the b x d reading must not survive: ${minCheck.limit} vs ${ratio * 1000.0 * dFirstPass}",
            minCheck.limit > ratio * 1000.0 * dFirstPass
        )
    }

    @Test
    fun `designStaircase_validInputs_producesResult`() {
        val result = stair.designStaircase(defaultInput())
        assertNotNull(result)
        assertEquals(DesignCode.ECP, result.designCode)
    }

    @Test
    fun `designStaircase_geometryIsReasonable`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Number of risers >= 3", result.numberOfRisers >= 3)
        assertTrue("Number of treads >= 2", result.numberOfTreads >= 2)
        assertTrue("Riser > 0", result.riser > 0)
        assertTrue("Going > 0", result.going > 0)
    }

    @Test
    fun `designStaircase_slopeAngleIsPositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Slope angle > 0", result.slopeAngle > 0)
        assertTrue("Slope angle < 90", result.slopeAngle < 90.0)
    }

    @Test
    fun `designStaircase_inclinedLengthExceedsSpan`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Inclined length > span", result.inclinedLength >= defaultInput().span * 0.99)
    }

    @Test
    fun `designStaircase_momentAndShearArePositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Max moment > 0", result.maxMoment > 0)
        assertTrue("Max shear > 0", result.maxShear > 0)
    }

    @Test
    fun `designStaircase_reactionsArePositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Reaction A > 0", result.reactionA > 0)
        assertTrue("Reaction B > 0", result.reactionB > 0)
    }

    @Test
    fun `designStaircase_mainRebarIsNotEmpty`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Main rebar should be specified", result.mainRebar.isNotEmpty())
    }

    @Test
    fun `designStaircase_mainRebarAreaIsPositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Main rebar area > 0", result.mainRebarArea > 0)
    }

    @Test
    fun `designStaircase_effectiveDepthIsPositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Effective depth > 0", result.effectiveDepth > 0)
    }

    @Test
    fun `designStaircase_shearCapacityIsPositive`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Shear capacity > 0", result.shearCapacity > 0)
    }

    @Test
    fun `designStaircase_safetyChecksExist`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Should have safety checks", result.safetyChecks.isNotEmpty())
    }

    @Test
    fun `designStaircase_codeNotesExist`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Dog-leg stair
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designStaircase_dogLeg_reducesMoment`() {
        val straight = stair.designStaircase(defaultInput(stairType = StairType.STRAIGHT))
        val dogLeg = stair.designStaircase(defaultInput(stairType = StairType.DOG_LEG))
        // Dog-leg uses M = wL²/10 vs wL²/8 for simply supported
        assertTrue("Dog-leg moment should be less than or equal to straight",
            dogLeg.maxMoment <= straight.maxMoment * 1.01) // allow small tolerance
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. User-specified geometry
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designStaircase_specifiedRiserCount_respectsIt`() {
        val result = stair.designStaircase(defaultInput(riserCount = 10))
        assertEquals(10, result.numberOfRisers)
    }

    @Test
    fun `designStaircase_specifiedGoing_respectsIt`() {
        val result = stair.designStaircase(defaultInput(going = 280.0))
        // Going should be approximately 280 (may be adjusted)
        assertTrue("Going should be close to specified", result.going in 250.0..300.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroFcu`() {
        stair.designStaircase(defaultInput(fcu = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForNegativeFcu`() {
        stair.designStaircase(defaultInput(fcu = -25.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroFy`() {
        stair.designStaircase(defaultInput(fy = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroTotalRise`() {
        stair.designStaircase(defaultInput(totalRise = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroSpan`() {
        stair.designStaircase(defaultInput(span = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroDeadLoad`() {
        stair.designStaircase(defaultInput(deadLoad = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroLiveLoad`() {
        stair.designStaircase(defaultInput(liveLoad = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designStaircase_throwsForZeroStairWidth`() {
        stair.designStaircase(defaultInput(stairWidth = 0.0))
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. Edge cases
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designStaircase_veryShortSpan_producesResult`() {
        val result = stair.designStaircase(defaultInput(span = 1.5, totalRise = 1.0))
        assertTrue("Should handle short span", result.numberOfRisers > 0)
    }

    @Test
    fun `designStaircase_thickWaist_isSafe`() {
        val result = stair.designStaircase(defaultInput(waistThickness = 300.0))
        // A thick waist slab should be safe for flexure
        val flexCheck = result.safetyChecks.find { it.name.contains("Flexure") || it.name.contains("K") }
        if (flexCheck != null) {
            assertTrue("Thick waist should pass flexure", flexCheck.isSafe)
        }
    }

    @Test
    fun `designStaircase_comfortCheckExists`() {
        val result = stair.designStaircase(defaultInput())
        val comfortCheck = result.safetyChecks.find { it.name.contains("2R") }
        assertNotNull("Should have 2R+G comfort check", comfortCheck)
    }

    @Test
    fun `designStaircase_riserHeightCheckExists`() {
        val result = stair.designStaircase(defaultInput())
        val riserCheck = result.safetyChecks.find { it.name.contains("Riser") }
        assertNotNull("Should have riser height check", riserCheck)
    }

    @Test
    fun `designStaircase_goingCheckExists`() {
        val result = stair.designStaircase(defaultInput())
        val goingCheck = result.safetyChecks.find { it.name.contains("Going") }
        assertNotNull("Should have going check", goingCheck)
    }

    @Test
    fun `designStaircase_deflectionCheckExists`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("Table 4-10 span/depth row is a real check", result.safetyChecks.any { it.name.contains("Deflection") && !it.notAssessed })
        assertTrue(result.codeNotes.any { it.contains("not computed") })
    }

    @Test
    fun `ECP minimum main steel is assessed per 6-2-1-2-3 and the issued steel meets it`() {
        for (fy in listOf(240.0, 360.0, 400.0)) {
            val result = stair.designStaircase(defaultInput(fy = fy))
            val row = result.safetyChecks.single { it.name.startsWith("Minimum main steel") }
            assertFalse("fy=$fy must be assessed, not flagged", row.notAssessed)
            assertTrue("fy=$fy provided >= required", row.isSafe)
            assertTrue("fy=$fy provided >= limit", row.value >= row.limit - 1e-6)
        }
    }

    @Test
    fun `ECP minimum main steel ratio follows the slab clause max of 0-6 over fy and class floor`() {
        // fy=360, fcu=25: max(0.6/360, 0.0015) = 0.001667 of b*h, the waist (Ac), not of b*d
        val r = stair.designStaircase(defaultInput(fy = 360.0, fcu = 25.0))
        val row = r.safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertEquals(maxOf(0.6 / 360.0, 0.0015) * 1000.0 * 200.0, row.limit, 1e-6)
        // mild steel fy=240: floor 0.25% (= 0.6/240 anyway)
        val mild = stair.designStaircase(defaultInput(fy = 240.0, fcu = 25.0))
        val mildRow = mild.safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertEquals(0.0025 * 1000.0 * 200.0, mildRow.limit, 1e-6)
        // high-strength with fcu >= 40: floor 0.18%
        val strong = stair.designStaircase(defaultInput(fy = 400.0, fcu = 45.0))
        val strongRow = strong.safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertEquals(maxOf(0.6 / 400.0, 0.0018) * 1000.0 * 200.0, strongRow.limit, 1e-6)
    }

    @Test
    fun `the main-steel note prints the count the sheet draws, not the per-metre rate`() {
        val r = stair.designStaircase(defaultInput(stairWidth = 1.2))
        val note = r.codeNotes.single { it.startsWith("Main reinforcement") }
        // 1200 mm wide, 25 mm cover, 10 mm bars at 200 mm: 1140 mm clear over the pitch closes both covered
        // edge lines with seven bars, and that is the number the sheet's plan and its schedule carry. The
        // sentence names both widths on purpose - the clear width is what the seven bars span, the stair
        // width is what the page was given - so this pins both and fails if either drifts.
        assertTrue(note, note.contains("7 Ø10 across the 1140 mm clear width between bar covers on a 1200 mm stair width at 200 mm"))
        // The per-metre rate the checks read is stated as a rate beside the drawn count, not in its place.
        assertTrue(note, note.contains("5 bars per metre of flight"))
    }

    @Test
    fun `the printed steel class names the floor the design actually used`() {
        // 240 MPa is the plain-bar grade, so the 0.25 per cent floor applies and the sheet must say so.
        val mild = stair.designStaircase(defaultInput(fy = 240.0, fcu = 25.0))
            .safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertTrue("240 MPa takes the mild floor", mild.description.contains("floor 0.25% (mild steel)"))

        // 280 MPa lies between the 240 plain-bar grade and the 350 ribbed grades, so it takes the high-strength
        // floor. The sheet used to print 280 here and name the mild floor, which the design had not used.
        val between = stair.designStaircase(defaultInput(fy = 280.0, fcu = 25.0))
            .safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertFalse("280 MPa does not take the mild floor", between.description.contains("mild steel"))
        assertTrue("280 MPa names the high-strength floor", between.description.contains("high-strength steel"))
        assertTrue("280 MPa prints the floor it used", between.description.contains("floor 0.15%"))

        // fcu 45 puts the high-grade floor at 0.18 per cent, and the sentence must print the number the ratio used
        // rather than one of the two the old words spelled out.
        val strong = stair.designStaircase(defaultInput(fy = 400.0, fcu = 45.0))
            .safetyChecks.single { it.name.startsWith("Minimum main steel") }
        assertTrue("fcu 45 prints 0.18", strong.description.contains("floor 0.18% (high-strength steel"))

        // The threshold the sentence reads is the one the ratio uses.
        assertEquals(240.0, EcpMinSteel.MILD_STEEL_MAX_FY, 0.0)
        assertEquals(EcpMinSteel.floorRatio(25.0, 280.0), EcpMinSteel.floorRatio(25.0, 350.0), 1e-12)
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. ECP 203-2025 Table 4-1 flexure cap (was unconservative K_bal)
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `flexure limit is Table 4-1 Rmax over gamma_c, not the old balanced K`() {
        // fy=420: Rmax = 0.186 (no redistribution) → K_max = 0.186/1.5 = 0.124
        val row = stair.designStaircase(defaultInput(fy = 420.0))
            .safetyChecks.single { it.name.startsWith("Flexure") }
        assertEquals(0.186 / 1.5, row.limit, 1e-9)
        // fy=360: the next higher grade's row is 400 → Rmax 0.189, no interpolation
        val row360 = stair.designStaircase(defaultInput(fy = 360.0))
            .safetyChecks.single { it.name.startsWith("Flexure") }
        assertEquals(0.189 / 1.5, row360.limit, 1e-9)
    }

    @Test
    fun `section between old K_bal and the Table 4-1 cap now fails flexure`() {
        // span 5.3 m, waist 150 mm, fy=420, fcu=25 gives K ≈ 0.15:
        // old K_bal ≈ 0.180 passed it; Table 4-1 caps K at 0.124.
        val result = stair.designStaircase(
            defaultInput(span = 5.3, totalRise = 1.8, waistThickness = 150.0, fy = 420.0)
        )
        val row = result.safetyChecks.single { it.name.startsWith("Flexure") }
        assertTrue("K should sit in the previously-passing band: ${row.value}", row.value in 0.13..0.18)
        assertTrue("K exceeds the Table 4-1 cap", row.value > row.limit)
        assertFalse("must fail flexure", row.isSafe)
        assertFalse("result not safe", result.isSafe)
    }

    // ═══════════════════════════════════════════════════════════════
    // 7. Support top steel (Eq. 6-2 + top mesh for t > 160 mm)
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `support top steel is designed and meets Eq 6-2 plus the top mesh floor`() {
        // waist 200 mm > 160 mm → mesh floor max(20% main, 5Ø8/m = 251 mm²/m)
        val result = stair.designStaircase(defaultInput(waistThickness = 200.0))
        assertTrue("flightTopRebar filled", result.flightTopRebar.isNotEmpty())
        val row = result.safetyChecks.single { it.name.startsWith("Support top steel") }
        assertTrue(row.isSafe)
        assertTrue("top steel >= 5Ø8/m", row.value >= 251.0 - 1e-6)
    }

    @Test
    fun `support top steel exists for a thin waist governed by Eq 6-2 only`() {
        val result = stair.designStaircase(defaultInput(waistThickness = 140.0))
        assertTrue(result.flightTopRebar.isNotEmpty())
        val row = result.safetyChecks.single { it.name.startsWith("Support top steel") }
        assertTrue(row.isSafe)
        assertTrue(row.value >= row.limit - 1e-6)
    }

    // ═══════════════════════════════════════════════════════════════
    // 8. Distribution steel: 20% of main, ≥ 4 bars/m (spacing ≤ 250)
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `distribution steel meets 20 percent of main and the 4 bars per metre rule`() {
        val result = stair.designStaircase(defaultInput())
        assertTrue("20% of main", result.distributionRebarArea >= 0.2 * result.mainRebarArea - 1e-6)
        val spacing = Regex("@ (\\d+)").find(result.distributionRebar)!!.groupValues[1].toInt()
        assertTrue("spacing <= 250 mm (≥ 4 bars/m): $spacing", spacing <= 250)
    }

    // ── The transverse direction carries the item 9 top-mesh floor too, §6-2-1-2-3 item 9 ──
    // The print: the top mesh in a slab thicker than 160 mm is ≥ 20 per cent of the main steel and ≥ 5Ø8/m in each
    // direction. 5Ø8/m = 5 x 50.27 = 251 mm²/m. The main direction took that floor on the support top steel; the
    // transverse direction took only item 7's one-fifth, so on a 200 mm waist whose one-fifth of the main steel fell
    // below 251 mm²/m it was issued 4Ø8@250 = 201 mm²/m, below the floor the print asks for and unconservative.
    @Test
    fun `the transverse top mesh takes the item 9 floor on a waist over 160 mm`() {
        val result = stair.designStaircase(defaultInput(waistThickness = 200.0))
        val floor = 5.0 * Math.PI * 8.0 * 8.0 / 4.0 // 251.3 mm²/m
        assertTrue(
            "0.2 x main = ${0.2 * result.mainRebarArea} must not be the whole requirement on a 200 mm waist",
            result.distributionRebarArea >= floor - 1e-6
        )
        assertEquals(
            "the issued distribution steel is the 5Ø8/m floor",
            floor, result.distributionRebarArea, 1e-6
        )
    }

    @Test
    fun `the transverse floor does not apply at or below 160 mm`() {
        // Negative control. At exactly 160 mm the clause does not bite, so the requirement is item 7's one-fifth of
        // the main steel and nothing more: the spacing is the one that one-fifth asks for, not the one the 251 mm²/m
        // floor would force.
        val result = stair.designStaircase(defaultInput(waistThickness = 160.0))
        val required = 0.2 * result.mainRebarArea
        val bar8 = Math.PI * 8.0 * 8.0 / 4.0 // 50.27 mm²
        val spacingForItem7 = Math.floor(bar8 * 1000.0 / required / 10.0) * 10.0
        val expected = spacingForItem7.coerceAtMost(250.0)
        val spacing = Regex("@ (\\d+)").find(result.distributionRebar)!!.groupValues[1].toInt()
        // Premise of the control: one-fifth of the main steel is below the floor, so the two cases really differ and
        // the assertion below is not satisfied by both arms at once.
        assertTrue(
            "premise: 0.2 x main = $required mm²/m is below the 251.3 floor",
            required < 5.0 * Math.PI * 8.0 * 8.0 / 4.0
        )
        assertEquals("item 7 alone sets the spacing at 160 mm", expected.toInt(), spacing)
        assertTrue(
            "no floor entered: ${result.distributionRebarArea} mm²/m",
            result.distributionRebarArea < 5.0 * Math.PI * 8.0 * 8.0 / 4.0
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // 9. Thickness minimum a/35 (Eq. 6-6a), analysis-span consistency
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `waist minimum thickness follows Eq 6-6a a over 35`() {
        val row = stair.designStaircase(defaultInput(span = 3.5))
            .safetyChecks.single { it.name.startsWith("Waist >=") }
        assertEquals(3500.0 / 35.0, row.limit, 1e-6)
    }

    @Test
    fun `going follows the entered span when only the riser count is given`() {
        val r = stair.designStaircase(defaultInput(span = 3.0, riserCount = 10))
        assertEquals(3000.0 / 9.0, r.going, 1e-6)
        assertEquals(3000.0, r.adoptedRunMm, 1e-6)
    }

    @Test
    fun `analysis span is the larger of entered span and adopted run`() {
        val wider = stair.designStaircase(defaultInput(span = 3.05, riserCount = 11, going = 300.0))
        assertEquals(3.05, wider.analysisSpanM, 1e-9)
        val narrower = stair.designStaircase(defaultInput(span = 2.9, riserCount = 11, going = 300.0))
        assertEquals(3.0, narrower.analysisSpanM, 1e-9)
        assertEquals(3000.0, narrower.adoptedRunMm, 1e-9)
        assertTrue(narrower.codeNotes.any { it.contains("Adopted discrete run") })
    }

    // ═════════════════════════════════════════════════════════════
    // 10. Shear stress limit q_umax = min(0.70√(fcu/γc), 4.4) — Eq. 4-27
    // ═════════════════════════════════════════════════════════════

    @Test
    fun `q_umax takes the 4_4 MPa absolute cap at fcu 60`() {
        // Eq. 4-27: 0.70·√(60/1.5) = 0.70·√40 = 4.4272 MPa, above the 4.4 MPa absolute cap,
        // so q_umax = 4.4 MPa and the capacity is 4.4 N/mm² × 1000 mm × d / 1000 = 4.4·d kN/m.
        // Table 4-3 gives 4.40 for fcu 60.
        val result = stair.designStaircase(defaultInput(fcu = 60.0))
        val row = result.safetyChecks.single { it.name == "Shear Capacity" }
        assertEquals(4.4272, 0.7 * sqrt(60.0 / 1.5), 1e-4)
        assertEquals(4.4 * result.effectiveDepth, row.limit, 1e-6)
        assertTrue(
            "the cap must pull the limit below the uncapped formula: ${row.limit}",
            row.limit < 0.7 * sqrt(60.0 / 1.5) * result.effectiveDepth
        )
        assertTrue(
            "the binding cap is stated in the notes",
            result.codeNotes.any { it.contains("4.4 MPa absolute cap") }
        )
    }

    @Test
    fun `q_umax follows Eq 4-27 uncapped at fcu 25 and 50`() {
        // 0.70·√(25/1.5) = 2.857738 MPa and 0.70·√(50/1.5) = 4.041452 MPa, both below the cap.
        // The row limit is q_umax × 1000 mm × d / 1000 = q_umax·d kN/m, so divide d back out and
        // compare the stress itself: comparing q·d would scale the constant's rounding by d.
        listOf(25.0 to 2.857738, 50.0 to 4.041452).forEach { (fcu, q) ->
            val result = stair.designStaircase(defaultInput(fcu = fcu))
            val row = result.safetyChecks.single { it.name == "Shear Capacity" }
            assertEquals("q_umax at fcu $fcu", q, row.limit / result.effectiveDepth, 1e-5)
            assertFalse(
                "no cap note at fcu $fcu",
                result.codeNotes.any { it.contains("4.4 MPa absolute cap") }
            )
        }
    }
}
