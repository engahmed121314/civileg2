// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Comprehensive unit tests for SBCStaircase — SBC 304-2018 staircase design engine.
 *
 * Covers:
 *  - designStaircase: happy path, validation, edge cases
 *  - Safety checks: all safety checks have valid values
 *  - Geometric checks: riser/going comfort formula
 *  - SBC-specific: higher cover, higher ρmin, hot climate notes
 *  - InputGuard: zero/negative values throw IllegalArgumentException
 */
class SBCStaircaseTest {

    private lateinit var engine: SBCStaircase

    @Before
    fun setup() {
        engine = SBCStaircase()
    }

    companion object {
        private fun typicalInput() = StaircaseInput(
            stairType = StairType.STRAIGHT,
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0,
            deadLoad = 6.0, liveLoad = 4.0
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 1. Happy Path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `typical straight stair produces valid result`() {
        val result = engine.designStaircase(typicalInput())
        assertEquals("Should be SBC code", DesignCode.SBC, result.designCode)
        assertTrue("Should have risers", result.numberOfRisers > 0)
        assertTrue("Should have treads", result.numberOfTreads > 0)
        assertTrue("Riser should be positive", result.riser > 0)
        assertTrue("Going should be positive", result.going > 0)
        assertTrue("Slope angle should be positive", result.slopeAngle > 0)
        assertTrue("Inclined length should be positive", result.inclinedLength > 0)
    }

    @Test
    fun `typical stair has valid loads`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue("Factored load should be positive", result.factoredLoad > 0)
        assertTrue("Horizontal load should be positive", result.horizontalLoad > 0)
        assertTrue("Max moment should be positive", result.maxMoment > 0)
        assertTrue("Max shear should be positive", result.maxShear > 0)
    }

    @Test
    fun `typical stair has valid reinforcement`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue("Main rebar area should be positive", result.mainRebarArea > 0)
        assertTrue("Effective depth should be positive", result.effectiveDepth > 0)
        assertTrue("Reinforcement ratio should be positive", result.reinforcementRatio > 0)
    }

    @Test
    fun `typical stair has safety checks`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue("Should have safety checks", result.safetyChecks.isNotEmpty())
    }

    @Test
    fun `typical stair has code notes`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. Stair Types
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `dog-leg stair produces valid result`() {
        val input = StaircaseInput(
            stairType = StairType.DOG_LEG,
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        )
        val result = engine.designStaircase(input)
        assertEquals("Should be SBC code", DesignCode.SBC, result.designCode)
        assertTrue("Should have risers", result.numberOfRisers > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. Geometric Variations
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `stair with specified riser count produces valid result`() {
        val input = StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0,
            riserCount = 12
        )
        val result = engine.designStaircase(input)
        assertEquals("Should have 12 risers", 12, result.numberOfRisers)
    }

    @Test
    fun `stair with specified going produces valid result`() {
        val input = StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0,
            going = 280.0
        )
        val result = engine.designStaircase(input)
        assertTrue("Should have valid going", result.going > 0)
    }

    @Test
    fun `longer span increases moment and shear`() {
        val resultShort = engine.designStaircase(StaircaseInput(
            span = 2.5, totalRise = 1.8, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        ))
        val resultLong = engine.designStaircase(StaircaseInput(
            span = 4.0, totalRise = 2.4, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        ))
        assertTrue("Longer span should produce higher moment",
            resultLong.maxMoment > resultShort.maxMoment)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. SBC-Specific Checks
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `SBC min steel ratio is the Table 7_6_1_1 value and notes carry no climate rule`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue("0.0020 for fy < 420", result.minSteelRatio >= 0.002)
        val notes = result.codeNotes.joinToString(" | ")
        assertTrue(notes, !notes.contains("hot/arid") && !notes.contains("hot climate") && !notes.contains("Section 7.7") && !notes.contains("Section 21"))
        assertTrue(notes, notes.contains("Table 7.6.1.1"))
    }

    @Test
    fun `narrow stair carries no seismic note because no SBC page supports one`() {
        // The old "Seismic detailing for narrow stairs is not assessed" note (width < 1000 mm) had no source
        // and only said "not assessed"; it was deleted with the other bare not-assessed notes.
        val input = StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 0.9,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        )
        val result = engine.designStaircase(input)
        // The absence is over the notes, so say the stair emitted its sourced notes: the sibling test above pins
        // notes.contains("Table 7.6.1.1"), and an engine that wrote no notes satisfies the absence for free.
        assertTrue("the stair must emit its Table 7.6.1.1 note",
            result.codeNotes.joinToString(" | ").contains("Table 7.6.1.1"))
        assertTrue(result.codeNotes.none { it.contains("Seismic") || it.contains("زلزال") })
    }

    // ══════════════════════════════════════════════════════════════════════
    // 5. Edge Cases
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `minimal valid stair dimensions produce result`() {
        val input = StaircaseInput(
            span = 1.5, totalRise = 1.0, stairWidth = 0.8,
            waistThickness = 150.0, fcu = 20.0, fy = 300.0
        )
        val result = engine.designStaircase(input)
        assertTrue("Should have risers", result.numberOfRisers > 0)
    }

    @Test
    fun `high concrete grade produces valid result`() {
        val input = StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 50.0, fy = 460.0
        )
        val result = engine.designStaircase(input)
        assertTrue("Should produce valid result with high fcu", result.numberOfRisers > 0)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. InputGuard Validation
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `zero fcu throws`() {
        engine.designStaircase(StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 0.0, fy = 360.0
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative fy throws`() {
        engine.designStaircase(StaircaseInput(
            span = 3.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = -360.0
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero span throws`() {
        engine.designStaircase(StaircaseInput(
            span = 0.0, totalRise = 2.1, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero totalRise throws`() {
        engine.designStaircase(StaircaseInput(
            span = 3.0, totalRise = 0.0, stairWidth = 1.2,
            waistThickness = 200.0, fcu = 25.0, fy = 360.0
        ))
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Safety Checks Validation
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `safety checks have valid names`() {
        val result = engine.designStaircase(typicalInput())
        for (check in result.safetyChecks) {
            assertTrue("Check name should not be empty", check.name.isNotEmpty())
        }
    }

    @Test
    fun `riser comfort check exists`() {
        val result = engine.designStaircase(typicalInput())
        val comfortCheck = result.safetyChecks.find { it.name.contains("2R") || it.name.contains("Comfort") }
        assertNotNull("Should have comfort check", comfortCheck)
    }

    @Test
    fun `SBC span-depth row has no NOT ASSESSED label and the not-computed note is present`() {
        val result = engine.designStaircase(typicalInput())
        assertTrue(result.safetyChecks.none { it.name.contains("Deflection") && it.notAssessed })
        assertTrue(result.codeNotes.any { it.contains("Deflection is not computed") })
    }

    @Test
    fun `SBC minimum main steel follows Table 7-6-1-1 as a real check`() {
        // hand values: Table 7.6.1.1 ratio of Ag: fy 300 -> 0.0020; fy 420 -> max(0.0018, 0.0014) = 0.0018; fy 500 -> 0.0018 x 420 / 500 = 0.001512
        val expected = mapOf(300.0 to 0.0020, 420.0 to 0.0018, 500.0 to 0.001512)
        for ((fy, ratio) in expected) {
            val r = engine.designStaircase(StaircaseInput(span = 3.0, totalRise = 2.1, stairWidth = 1.2, waistThickness = 200.0, fcu = 25.0, fy = fy))
            val row = r.safetyChecks.single { it.name.startsWith("Minimum main steel") }
            assertFalse("fy=$fy", row.notAssessed)
            assertFalse(row.name.contains("NOT ASSESSED"))
            assertEquals("fy=$fy", ratio, row.value, 1e-9)
            assertTrue("fy=$fy", row.isSafe)
        }
    }

    // SBC 304-CR-18 Table 7.6.1.1 and 24.4.3.2/24.4.3.3: per metre of flight

    private fun distSpacing(s: String) = s.substringAfter(" @ ").substringBefore(" mm").trim().toInt()

    @Test
    fun `min steel ratio follows fy and applies to gross area`() {
        val r360 = engine.designStaircase(typicalInput())
        assertEquals(0.0020, r360.minSteelRatio, 1e-12)
        val r420 = engine.designStaircase(typicalInput().copy(fy = 420.0))
        assertEquals(0.0018, r420.minSteelRatio, 1e-12)
        val r500 = engine.designStaircase(typicalInput().copy(fy = 500.0))
        assertEquals(0.0018 * 420.0 / 500.0, r500.minSteelRatio, 1e-12)
    }

    @Test
    fun `distribution steel is the Table 24_4_3_2 ratio on b x h and ignores stair width`() {
        val narrow = engine.designStaircase(typicalInput().copy(stairWidth = 1.0))
        val wide = engine.designStaircase(typicalInput().copy(stairWidth = 2.4))
        assertEquals(narrow.distributionRebar, wide.distributionRebar)
        // h = 200, fy = 360: 0.0020 x 1000 x 200 = 400 mm2/m
        assertTrue(narrow.distributionRebarArea >= 400.0 - 1e-6)
        val dia = narrow.distributionRebar.substringAfter("Ø").substringBefore(" ").toDouble()
        val sp = distSpacing(narrow.distributionRebar).toDouble()
        assertEquals(Math.PI * dia * dia / 4.0 * 1000.0 / sp, narrow.distributionRebarArea, 1e-6)
    }

    @Test
    fun `distribution spacing cap is lesser of 4h and 300`() {
        assertEquals(300, distSpacing(engine.selectDistBars(50.0, 150.0)))
        assertEquals(240, distSpacing(engine.selectDistBars(50.0, 60.0)))
        // requirement governs: 400 mm2/m with dia 10 -> 196 -> 190
        assertEquals(190, distSpacing(engine.selectDistBars(400.0, 200.0)))
    }

    @Test
    fun `distribution area is ratio times b x h independent of main steel`() {
        assertEquals(400.0, engine.distributionAreaPerM(360.0, 200.0), 1e-9)
        assertEquals(360.0, engine.distributionAreaPerM(420.0, 200.0), 1e-9)
        assertEquals(302.4, engine.distributionAreaPerM(500.0, 200.0), 1e-9)
        assertEquals(0.0014, engine.minSteelRatioFor(600.0), 1e-12)
    }
}
