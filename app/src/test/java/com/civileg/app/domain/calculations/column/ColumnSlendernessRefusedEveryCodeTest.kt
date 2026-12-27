// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bracing condition is an input on every code, not only on ECP, and this class is the guard that keeps it that way.
 *
 * ECP needs it with the two end ratios to form He by 6-4-5. ACI 318 and SBC 304 do not form He another way: their path
 * takes k = 1.0 for a nonsway frame and Cm = 1.0, and both of those ARE the answer to the bracing question. k = 1.0 is
 * the smallest k, so it gives the largest Pcr and the smallest delta: a sway column checked with it is under-designed by
 * an amount the reader cannot see. So a missing bracing condition refuses the column on every code, and an unbraced one
 * refuses on the two codes whose sway magnifier this engine does not form.
 *
 * Every loop here is over DesignCode.values(), not over a written-out list: a code added to the enum is refused without
 * a bracing condition on the day it is added, rather than inheriting the assumption quietly.
 */
class ColumnSlendernessRefusedEveryCodeTest {

    private val engine = testCalculatorEngine()

    private fun design(code: DesignCode, bracing: ColumnBracing?): CalculatorEngine.ColumnResult =
        engine.designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = code,
            isCircular = true, clearHeight = 3000.0,
            bracing = bracing,
            alpha1 = if (bracing == null) null else 1.0,
            alpha2 = if (bracing == null) null else 1.0
        )

    private fun slendernessRow(r: CalculatorEngine.ColumnResult) =
        r.safetyChecks.firstOrNull { it.name == "Slenderness" }

    // ── missing bracing condition: every code refuses, none prints a capacity ──

    @Test
    fun everyCodeRefusesWithoutABracingCondition() {
        for (code in DesignCode.values()) {
            val r = design(code, null)
            val row = slendernessRow(r)
            assertNotNull("$code: the slenderness row must be printed, not dropped", row)
            assertTrue("$code: a column with no bracing condition must be reported as not assessed", row!!.notAssessed)
            assertNotNull("$code: the not-assessed row must carry the reason", row.reason)
            assertFalse("$code: no verdict for a column whose slenderness was not checked", r.isSafe)
        }
    }

    // ── unbraced: the two codes whose sway magnifier is not formed refuse, and say it is the engine ──

    @Test
    fun everyNonEcpCodeRefusesAnUnbracedColumn() {
        for (code in DesignCode.values().filter { it != DesignCode.ECP }) {
            val r = design(code, ColumnBracing.Unbraced)
            val row = slendernessRow(r)
            assertNotNull("$code: the slenderness row must be printed", row)
            assertTrue("$code: an unbraced column must be reported as not assessed", row!!.notAssessed)
            val reason = row.reason
            assertNotNull("$code: the refusal must carry the reason", reason)
            assertTrue(
                "$code: the reason must say the sway magnifier is what this engine cannot form",
                reason!!.contains("sway magnifier")
            )
            assertFalse("$code: no verdict for a column whose second-order moment was not formed", r.isSafe)
        }
    }

    // ── the case the engine does form: braced, on every code, is assessed and designed ──

    @Test
    fun everyCodeAssessesABracedColumn() {
        for (code in DesignCode.values()) {
            val r = design(code, ColumnBracing.Braced)
            val row = slendernessRow(r)
            assertNotNull("$code: the slenderness row must be printed", row)
            assertFalse("$code: a braced column is assessed", row!!.notAssessed)
            assertNull("$code: an assessed row carries no refusal reason", row.reason)
        }
    }
}
