// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item 4 caps a column's longitudinal steel at 420 N/mm2, and the symbol list of 4-2-1-3 puts
 * the same cap inside the definition of fy. The column page refuses a grade above it instead of designing with a
 * capped one: a silent cap reports a section that does not exist for the bar the engineer entered.
 */
class ColumnFyLimitTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(fy: Double, code: DesignCode) = engine.designColumn(
        width = 300.0, depth = 300.0, pu = 500.0, mx = 60.0, my = 0.0, fcu = 25.0, fy = fy,
        code = code, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false
    )

    @Test fun `fy at the code limit of 420 still designs`() {
        val r = design(420.0, DesignCode.ECP)
        assertEquals(8, r.reinforcement.numBars)
        assertTrue(r.mxCapacity > 0.0)
    }

    @Test fun `fy above the code limit is refused with the clause that caps it`() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(500.0, DesignCode.ECP) }
        val m = e.message.orEmpty()
        assertTrue(m, m.contains("4-2-1-5"))
        assertTrue(m, m.contains("420"))
        assertTrue(m, m.contains("500"))
    }

    @Test fun `the condition itself is ECP's and it bites only above 420`() {
        assertTrue(EcpColumnRules.columnFyRefused(DesignCode.ECP, 421.0))
        assertFalse("420 is the limit, not above it", EcpColumnRules.columnFyRefused(DesignCode.ECP, 420.0))
        assertFalse(EcpColumnRules.columnFyRefused(DesignCode.ACI, 500.0))
        assertFalse(EcpColumnRules.columnFyRefused(DesignCode.SBC, 500.0))
    }

    @Test fun `the cap is ECP's own - an ACI design with fy 500 is not refused by it`() {
        val refused = runCatching { design(500.0, DesignCode.ACI) }.exceptionOrNull()
        assertTrue("refused by the ECP cap: ${refused?.message}",
            refused == null || !refused.message.orEmpty().contains("4-2-1-5"))
    }
}
