// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Table 6-9-أ and 6-9-ب as read off the print: the 0.50 rows carry a column state, the 0.30 row
 * in each table has its حالة العمود cell ruled and empty, so it cannot be applied and is not offered.
 */
class EcpColumnRulesTable69Test {

    @Test
    fun `the unbraced rectangular branch cannot return the 0-point-30 row`() {
        // 30 @ 0.30 was previously listed as unbraced. At any ratio at or below 0.50 the answer is now 25 @ 0.50, and a
        // ratio above 0.50 gets no relief at all rather than a row the print does not label.
        for (ratio in listOf(0.0, 0.10, 0.29, 0.30, 0.40, 0.50)) {
            val row = EcpColumnRules.lambdaExtension(circular = false, braced = false, loadRatio = ratio)!!
            assertEquals("ratio $ratio must not reach the unlabelled row", 25.0, row.lambda, 1e-9)
            assertEquals(0.50, row.maxLoadRatio, 1e-9)
        }
        assertNull(EcpColumnRules.lambdaExtension(circular = false, braced = false, loadRatio = 0.51))
    }

    @Test
    fun `the unbraced circular branch cannot return the 0-point-30 row`() {
        for (ratio in listOf(0.0, 0.30, 0.50)) {
            val row = EcpColumnRules.lambdaExtension(circular = true, braced = false, loadRatio = ratio)!!
            assertEquals(20.0, row.lambda, 1e-9)
            assertEquals(0.50, row.maxLoadRatio, 1e-9)
        }
        assertNull(EcpColumnRules.lambdaExtension(circular = true, braced = false, loadRatio = 0.51))
    }

    @Test
    fun `the labelled braced rows are unchanged`() {
        assertEquals(35.0, EcpColumnRules.lambdaExtension(circular = false, braced = true, loadRatio = 0.50)!!.lambda, 1e-9)
        assertEquals(28.0, EcpColumnRules.lambdaExtension(circular = true, braced = true, loadRatio = 0.50)!!.lambda, 1e-9)
        assertNull(EcpColumnRules.lambdaExtension(circular = false, braced = true, loadRatio = 0.51))
    }
}
