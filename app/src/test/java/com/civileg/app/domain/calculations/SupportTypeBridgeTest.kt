// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The beam page sends CalculatorEngine.SupportType into the code engines through toDomain(). A beam declared
 * fixed at both ends is continuous at both ends, and each deflection table prints its own row for that:
 * ECP 203-2025 Table 4-10 gives 16 for a stiff beam where it gives 12 for a simply supported
 * one, and SBC 304-CR-18 Table 9.3.1.1 gives l/21 where it gives l/16.
 *
 * FIXED_FIXED used to fall through to SIMPLY_SUPPORTED, so the declared condition never reached the table.
 */
class SupportTypeBridgeTest {

    private val span = 6.0      // m
    private val depth = 500.0   // mm, so clear span / total depth = 12
    private val rho = 0.01
    private val fy = 420.0      // Grade 420: the Eq 4-81 and 9.3.1.1.1 factors are 1.0 in both codes

    @Test fun `each declared support type maps to its own row`() {
        assertEquals(SupportCondition.CONTINUOUS, CalculatorEngine.SupportType.FIXED_FIXED.toDomain())
        assertEquals(SupportCondition.ONE_END_CONTINUOUS, CalculatorEngine.SupportType.FIXED_HINGED.toDomain())
        assertEquals(SupportCondition.CANTILEVER, CalculatorEngine.SupportType.CANTILEVER.toDomain())
        assertEquals(SupportCondition.SIMPLY_SUPPORTED, CalculatorEngine.SupportType.HINGED_HINGED.toDomain())
        assertEquals(SupportCondition.SIMPLY_SUPPORTED, CalculatorEngine.SupportType.ROLLER_HINGED.toDomain())
    }

    @Test fun `ecp fixed fixed beam is not checked on the simply supported row`() {
        val beam = ECPBeam()
        val declared = beam.checkDeflection(span, depth, rho, CalculatorEngine.SupportType.FIXED_FIXED.toDomain(), fy)
        val continuous = beam.checkDeflection(span, depth, rho, SupportCondition.CONTINUOUS, fy)
        val simplySupported = beam.checkDeflection(span, depth, rho, SupportCondition.SIMPLY_SUPPORTED, fy)
        assertEquals(continuous.ratio, declared.ratio, 1e-9)
        assertNotEquals(simplySupported.ratio, declared.ratio, 1e-9)
    }

    @Test fun `sbc fixed fixed beam takes l over 21`() {
        // SBC 304-CR-18 Table 9.3.1.1: l/16 simply supported, l/21 both ends continuous. 12 / 21 = 0.5714.
        val ratio = SBCBeam().checkDeflection(span, depth, rho, CalculatorEngine.SupportType.FIXED_FIXED.toDomain(), fy).ratio
        assertEquals(12.0 / 21.0, ratio, 1e-9)
    }

    @Test fun `aci fixed fixed beam takes l over 21`() {
        val ratio = ACIBeam().checkDeflection(span, depth, rho, CalculatorEngine.SupportType.FIXED_FIXED.toDomain(), fy).ratio
        assertEquals(12.0 / 21.0, ratio, 1e-9)
    }
}
