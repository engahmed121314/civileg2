// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The advanced column's P-M diagram is a capacity of the same column, and it is the one the biaxial check and the
 * advanced page's moment verdict read. It took fy as entered while the axial capacity of the same column held the
 * entered grade to the ECP 203-2025 4-2-1-5 item 4 ceiling of 420 N/mm2, so a 500 grade bought moment capacity the
 * code does not allow. Both now read [EcpColumnRules.columnFy].
 */
class EcpAdvancedColumnFyOneDefinitionTest {

    @Test
    fun `the advanced interaction diagram is formed at the cap, not at the entered grade`() {
        val atCap = ECPAdvancedColumn().generateInteractionDiagram(25.0, 420.0, 400.0, 400.0, 2400.0)
        val above = ECPAdvancedColumn().generateInteractionDiagram(25.0, 500.0, 400.0, 400.0, 2400.0)
        assertEquals("the same sweep of neutral-axis depths", atCap.size, above.size)
        atCap.indices.forEach { i ->
            assertEquals("point $i axial", atCap[i].phiPn, above[i].phiPn, 1e-9)
            assertEquals("point $i moment", atCap[i].phiMn, above[i].phiMn, 1e-9)
            assertEquals(
                "point $i tension-controlled verdict",
                atCap[i].isTensionControlled,
                above[i].isTensionControlled
            )
        }
    }
}
