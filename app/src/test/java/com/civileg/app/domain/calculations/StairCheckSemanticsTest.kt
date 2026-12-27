// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairCheckKind
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import com.civileg.app.domain.calculations.base.StairSafetyCheck
import com.civileg.app.domain.calculations.base.mainSteelStepPass
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.base.FlexureCardState
import com.civileg.app.domain.calculations.base.flexureRatioOf
import com.civileg.app.domain.calculations.base.flexureCardState

/**
 * An unverified table applicability or unverified restraint must never read as a pass, and a row that is not a code
 * strength check (practical minimum, model flag, IBC geometry) must never count as code-passed.
 */
class StairCheckSemanticsTest {

    private val lanes: Map<String, StaircaseDesign> = mapOf(
        "ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase()
    )

    private fun input(support: StairSupportCondition) = StaircaseInput(
        stairType = StairType.STRAIGHT, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
        fcu = 25.0, fy = 400.0, supportCondition = support
    )

    @Test
    fun `deflection and minimum-steel rows with no applicability source are deleted from all stair lanes`() {
        for ((name, lane) in lanes) for (support in listOf(StairSupportCondition.UNSPECIFIED, StairSupportCondition.SIMPLY_SUPPORTED)) {
            val row = lane.designStaircase(input(support)).safetyChecks.single { it.name.startsWith("Deflection") }
            run {
                // ECP Table 4-10, SBC and ACI Table 7.3.1.1 are sourced span/depth limits: a real pass/fail, no label
                assertFalse("$name $support", row.notAssessed)
                assertFalse("$name $support", row.name.contains("NOT ASSESSED"))
                assertTrue("$name $support", row.isSafe == (row.value <= row.limit))
            }
        }
    }

    @Test
    fun `unspecified restraint is not assessed, declared simply supported is`() {
        for ((name, lane) in lanes) {
            val unspec = lane.designStaircase(input(StairSupportCondition.UNSPECIFIED)).safetyChecks.single { it.name == "Case model support" }
            assertTrue(name, unspec.notAssessed)
            assertFalse(name, unspec.isSafe)
            val declared = lane.designStaircase(input(StairSupportCondition.SIMPLY_SUPPORTED)).safetyChecks.single { it.name == "Case model support" }
            assertFalse(name, declared.notAssessed)
            assertTrue(name, declared.isSafe)
        }
    }

    @Test
    fun `non code rows carry their kind and never count as code checks`() {
        for ((name, lane) in lanes) {
            val checks = lane.designStaircase(input(StairSupportCondition.SIMPLY_SUPPORTED)).safetyChecks
            // Counts below were counted from the engine source (each lane adds the comfort, riser and going rows
            // unconditionally; only ECPStaircase adds the waist-minimum analogy row). They have NOT been executed:
            // CI is their first test, and a disagreement there is a finding about the engine, not a flaky test.
            val expectedGeometry = 3
            val expectedAssumption = if (name == "ECP") 3 else 2
            // The filters below are the subject of the assertions, so each one is proven to match something
            // before it is asserted about: a rename that leaves the filter matching nothing used to turn this
            // test green, because a loop over an empty list makes no assertion at all.
            val geometryRows = checks.filter { it.name.startsWith("2R + G") || it.name.startsWith("Riser") || it.name.startsWith("Going") }
            assertTrue("$name: the geometry filter matched no row, so its kind assertion checks nothing", geometryRows.isNotEmpty())
            assertEquals("$name: geometry rows by name filter", expectedGeometry, geometryRows.size)
            // Relational: the filter and the engine's own kind tag must select the same rows, so a row renamed out of
            // the filter (still tagged GEOMETRY) or a row tagged wrongly shows up as a count mismatch.
            assertEquals("$name: rows the engine tags GEOMETRY", geometryRows.size, checks.count { it.kind == StairCheckKind.GEOMETRY })
            for (c in geometryRows) assertEquals("$name ${c.name}", StairCheckKind.GEOMETRY, c.kind)
            val assumptionRows = checks.filter { it.name.startsWith("Waist Thickness") || it.name.startsWith("Case model support") || it.name.startsWith("Waist >=") }
            assertTrue("$name: the assumption filter matched no row, so its kind assertion checks nothing", assumptionRows.isNotEmpty())
            assertEquals("$name: assumption rows by name filter", expectedAssumption, assumptionRows.size)
            assertEquals("$name: rows the engine tags ASSUMPTION", assumptionRows.size, checks.count { it.kind == StairCheckKind.ASSUMPTION })
            for (c in assumptionRows) assertEquals("$name ${c.name}", StairCheckKind.ASSUMPTION, c.kind)
            assertTrue("$name ${checks.map { it.name }}", checks.any { it.kind == StairCheckKind.CODE && it.name.startsWith("Flexure") })
            val nonCodeRows = checks.filter { it.kind != StairCheckKind.CODE }
            assertEquals("$name: non-code rows are exactly the geometry and assumption rows", expectedGeometry + expectedAssumption, nonCodeRows.size)
            assertTrue(name, nonCodeRows.all { it.displayName != it.name })
        }
    }

    @Test
    fun `result carries the not-computed note and has no deflection row`() {
        // The NOT ASSESSED rows were deleted (commit 226d9194); the engine result can be all-safe, so the
        // incomplete state is carried by this note and by the screen/PDF/save incomplete flags.
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(StairSupportCondition.SIMPLY_SUPPORTED))
            // none {} is true of an empty list, so the row the absence is asserted of has to exist first. Each lane
            // adds exactly one Deflection row - ECPStaircase.kt:544, ACIStaircase.kt:401, SBCStaircase.kt:385 - and that
            // row is what this test is about: a lane that emitted no checks at all, or lost the row, used to satisfy
            // the absence below perfectly. The count comes from those three call sites, not from a run.
            assertEquals(
                "$name: the lane must emit its one Deflection row: ${r.safetyChecks.map { it.name }}",
                1, r.safetyChecks.count { it.name.startsWith("Deflection") }
            )
            assertTrue(name, r.safetyChecks.none { it.name.contains("Deflection") && it.notAssessed })
            assertTrue(name, r.codeNotes.contains("Deflection is not computed"))
        }
    }

    @Test
    fun `main steel step follows flexure not the overall not-assessed result`() {
        val flexOk = StairSafetyCheck(name = "Flexure (K <= K_bal)", value = 0.1, limit = 0.2, unit = "", isSafe = true, description = "")
        val defl = StairSafetyCheck(name = "Deflection NOT ASSESSED: x", value = 1.0, limit = 2.0, unit = "", isSafe = false, notAssessed = true, description = "")
        assertEquals(true, mainSteelStepPass(listOf(flexOk, defl)))
        val flexBad = flexOk.copy(isSafe = false)
        assertEquals(false, mainSteelStepPass(listOf(flexBad, defl)))
        assertNull(mainSteelStepPass(listOf(defl)))
    }
}

class StairFlexureRatioTest {
    private fun row(name: String, v: Double, l: Double, na: Boolean = false) =
        com.civileg.app.domain.calculations.base.StairSafetyCheck(name = name, value = v, limit = l, unit = "", isSafe = v <= l && !na, notAssessed = na)

    @Test
    fun `ratio is the unclamped flexure row value over limit with its basis`() {
        val aci = flexureRatioOf(listOf(row("Flexure (ρ ≤ ρ_max_tc)", 0.0123, 0.0100)))!!
        assertEquals(1.23, aci.ratio, 1e-9); assertEquals("rho/rho_max", aci.basis)
        val ecp = flexureRatioOf(listOf(row("Flexure (K ≤ K_bal)", 0.05, 0.156)))!!
        assertEquals(0.05 / 0.156, ecp.ratio, 1e-9); assertEquals("K/K_bal", ecp.basis)
        assertEquals(0.02, flexureRatioOf(listOf(row("Flexure (K ≤ K_bal)", 0.002, 0.1)))!!.ratio, 1e-9)
    }

    @Test
    fun `no assessed flexure row or invalid limit gives no ratio, never a fallback`() {
        val f = ::flexureRatioOf
        assertNull(f(emptyList()))
        assertNull(f(listOf(row("2R + G (Comfort)", 600.0, 630.0))))
        assertNull(f(listOf(row("Flexure (ρ ≤ ρ_max_tc)", 0.01, 0.0))))
        assertNull(f(listOf(row("Flexure (ρ ≤ ρ_max_tc)", 0.01, 0.02, na = true))))
        assertNull(f(listOf(row("Flexure (ρ ≤ ρ_max_tc)", Double.NaN, 0.02))))
    }

    @Test
    fun `card never reads approved while acceptance is incomplete and is unavailable without a ratio`() {
        val S = FlexureCardState.values()
        val c = ::flexureCardState
        assertEquals(FlexureCardState.UNAVAILABLE, c(null, true))
        assertEquals(FlexureCardState.UNAVAILABLE, c(null, false))
        assertEquals(FlexureCardState.PRELIMINARY, c(0.3, false))
        assertEquals(FlexureCardState.PRELIMINARY, c(0.95, false))
        assertEquals(FlexureCardState.EXCEEDS_LIMIT, c(1.2, false))
        assertEquals(FlexureCardState.WITHIN_LIMIT, c(0.3, true))
        assertEquals(4, S.size)
    }

    @Test
    fun `live lanes expose a measured flexure ratio equal to value over limit`() {
        val inp = StaircaseInput(stairType = StairType.STRAIGHT, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
            fcu = 25.0, fy = 400.0, supportCondition = StairSupportCondition.SIMPLY_SUPPORTED)
        for ((n, lane) in mapOf("ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase())) {
            val checks = lane.designStaircase(inp).safetyChecks
            val r = flexureRatioOf(checks)
            val row = checks.first { it.name.startsWith("Flexure") }
            if (r != null) assertEquals(n, row.value / row.limit, r.ratio, 1e-12)
        }
    }

    @Test
    fun `drawing strip names the flexure check or says n-a and never prints a generic UTIL`() {
        assertEquals("FLEXURE: n/a", com.civileg.app.ui.compose.components.drawings.stairFlexureStripText(null, ""))
        assertEquals("FLEXURE rho/rho_max: 29%", com.civileg.app.ui.compose.components.drawings.stairFlexureStripText(0.29, "rho/rho_max"))
        assertEquals("FLEXURE K/K_bal: 123%", com.civileg.app.ui.compose.components.drawings.stairFlexureStripText(1.23, "K/K_bal"))
    }

    @Test
    fun `ACI minimum main steel follows Table 7-6-1-1 as a real check`() {
        // hand values: Table 7.6.1.1 ratio of Ag: fy 300 -> 0.0020; fy 420 -> max(0.0018, 0.0014) = 0.0018; fy 500 -> 0.0018 x 420 / 500 = 0.001512
        val expected = mapOf(300.0 to 0.0020, 420.0 to 0.0018, 500.0 to 0.001512)
        for ((fy, ratio) in expected) {
            val r = ACIStaircase().designStaircase(StaircaseInput(stairType = StairType.STRAIGHT, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0, fcu = 25.0, fy = fy, supportCondition = StairSupportCondition.SIMPLY_SUPPORTED))
            val row = r.safetyChecks.single { it.name.startsWith("Minimum main steel") }
            assertFalse("fy=$fy", row.notAssessed)
            assertFalse(row.name.contains("NOT ASSESSED"))
            assertEquals("fy=$fy", ratio, row.value, 1e-9)
            assertTrue("fy=$fy", row.isSafe)
        }
    }
}
