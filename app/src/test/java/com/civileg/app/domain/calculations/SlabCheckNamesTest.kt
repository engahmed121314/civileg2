// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A check name names the check; the status says what happened to it. The slab engine used to fold the
 * verdict into the name ("Deflection (required, NOT ASSESSED)", "Deflection (check exempt)"), so the
 * banned phrase reached the printed checks table through the name and the name changed shape with the
 * result. These tests pin the name and prove the status still travels in the flags.
 */
class SlabCheckNamesTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode) = engine.designSlab(
        lxM = 6.0, lyM = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
        code = code, type = CalculatorEngine.SlabType.SOLID,
        dropPanelThickness = 280.0, columnSize = 500.0, prestressForce = 1500.0
    )

    @Test
    fun noCheckNameCarriesTheVerdict() {
        listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI).forEach { code ->
            val result = slab(code)
            assertTrue("$code produced no checks", result.safetyChecks.isNotEmpty())
            result.safetyChecks.forEach { check ->
                assertFalse("$code: '${check.name}' carries the banned phrase", check.name.contains("NOT ASSESSED"))
                assertFalse("$code: '${check.name}' carries its status", check.name.contains("exempt") || check.name.contains("(required"))
            }
        }
    }

    @Test
    fun theServiceabilityChecksKeepTheirNamesAndTheirStatusFlags() {
        val ecp = slab(DesignCode.ECP)
        val names = ecp.safetyChecks.map { it.name }
        assertTrue("the deflection check is listed by name: $names", names.contains("Deflection"))
        assertTrue("the cracking check is listed by name: $names", names.contains("Cracking"))

        val defl = ecp.safetyChecks.first { it.name == "Deflection" }
        val crack = ecp.safetyChecks.first { it.name == "Cracking" }
        listOf(defl, crack).forEach { check ->
            // The status is the pair of flags, and they stay complementary: an exemption met is a pass,
            // an exemption not met is not assessed. Removing the wording from the name loses nothing.
            assertTrue("${check.name}: status flags must stay complementary", check.isSafe != check.notAssessed)
        }
    }

    @Test
    fun theSbcPathKeepsItsDeflectionRowAndHasNoCrackingRow() {
        val sbc = slab(DesignCode.SBC)
        val names = sbc.safetyChecks.map { it.name }
        assertTrue("the SBC slab lists its deflection check: $names", names.contains("Deflection"))
        assertFalse("SBC crack control is the spacing limit, not a separate row: $names", names.contains("Cracking"))
    }
}
