// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.*
import com.civileg.app.domain.entities.DesignCode

import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.ElectrodeType
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Connection quick-tools must route through the code-specific engines.
 * ACI/SBC follow AISC 360 (identical); ECP uses its own connection engine
 * (threaded bolt area + ECP factors), so it differs.
 */
class SteelConnectionToolTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val boltDia = 20.0
    private val boltGrade = BoltGrade.GRADE_8_8

    @Test
    fun `ACI and SBC bolt capacities match (both AISC 360 based)`() {
        val aci = engine.calculateBoltCapacity(boltDia, boltGrade, 4, DesignCode.ACI)
        val sbc = engine.calculateBoltCapacity(boltDia, boltGrade, 4, DesignCode.SBC)
        assertTrue("ACI bolt capacity must be > 0", aci > 0.0)
        assertEquals("ACI and SBC use the same AISC bolt rule", aci, sbc, 1e-6)
    }

    @Test
    fun `ECP bolt capacity differs from AISC (threaded area + ECP factors)`() {
        val aci = engine.calculateBoltCapacity(boltDia, boltGrade, 1, DesignCode.ACI)
        val ecp = engine.calculateBoltCapacity(boltDia, boltGrade, 1, DesignCode.ECP)
        assertTrue("ECP bolt capacity must be > 0", ecp > 0.0)
        assertNotEquals("ECP must use its own connection engine", aci, ecp, 1e-6)
    }

    @Test
    fun `bolt capacity scales linearly with count`() {
        val one = engine.calculateBoltCapacity(boltDia, boltGrade, 1, DesignCode.ACI)
        val three = engine.calculateBoltCapacity(boltDia, boltGrade, 3, DesignCode.ACI)
        assertEquals(3 * one, three, 1e-6)
    }

    @Test
    fun `weld capacity is positive for every code`() {
        // ACI and SBC keep the AISC 360 J2 form; ECP 205 LRFD Eq 9.7 is read on the base metal Fu.
        val aci = engine.calculateWeldCapacity(8.0, 200.0, ElectrodeType.E70XX, DesignCode.ACI)
        val sbc = engine.calculateWeldCapacity(8.0, 200.0, ElectrodeType.E70XX, DesignCode.SBC)
        assertTrue("ACI weld capacity must be > 0", aci > 0.0)
        assertTrue("SBC weld capacity must be > 0", sbc > 0.0)
        // Fu 3.70 t/cm2 = 362.85 MPa: 0.7 x 8 x (0.4 x 362.85) x (200 - 16) / 1000 = 149.6 kN.
        val ecp = engine.calculateWeldCapacity(8.0, 200.0, ElectrodeType.E70XX, DesignCode.ECP, baseMetalFuMpa = 362.85)
        assertEquals(149.6, ecp, 0.2)
        // The AISC form at the same input is 0.75 x (0.60 x 482) x (0.707 x 8) x 200 = 245.4 kN.
        assertNotEquals("ECP must not use the AISC J2 form", aci, ecp, 1e-6)
    }

    @Test
    fun `ECP weld capacity needs the base metal Fu`() {
        try {
            engine.calculateWeldCapacity(8.0, 200.0, ElectrodeType.E70XX, DesignCode.ECP)
            throw AssertionError("ECP weld capacity without Fu must not be computed from an AISC form")
        } catch (expected: IllegalArgumentException) {
            // Eq 9.7 has no value without Fu.
        }
    }
}
