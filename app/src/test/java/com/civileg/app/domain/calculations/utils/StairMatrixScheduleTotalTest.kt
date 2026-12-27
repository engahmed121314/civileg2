// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The billed stair steel is the schedule's own total, and that has to hold on every lane that designs a stair, not on
 * one fixture. StairContractTest pins the relationship for one ECP single flight; this runs it over a small matrix -
 * three codes, two flight types, two support conditions - and prints the per-lane total it measured, so a magnitude
 * anyone quotes later comes from a run in CI instead of from a driver outside the repo.
 *
 * A case the lane has no model for carries no steel and is counted as refused, not billed at zero: its assertion is
 * skipped and the count printed, so a matrix that refused everything cannot pass silently.
 */
class StairMatrixScheduleTotalTest {

    // Same isolation as StairContractTest: the stair path does not read SettingsManager, and Android's unit-test
    // bootclasspath hides sun.misc, so the engine is allocated without its constructor.
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun design(
        code: DesignCode,
        type: CalculatorEngine.StairType,
        support: StairSupportCondition
    ) = engine().designStaircase(
        type, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, code, 1400.0, support
    )

    @Test
    fun everyLaneThatDesignsAStairBillsTheScheduleTotal() {
        var assessed = 0
        var refused = 0
        val perCode = LinkedHashMap<String, Double>()
        for (code in DesignCode.entries) {
            for (type in listOf(
                CalculatorEngine.StairType.SINGLE_FLIGHT,
                CalculatorEngine.StairType.DOUBLE_FLIGHT
            )) {
                for (support in listOf(
                    StairSupportCondition.UNSPECIFIED,
                    StairSupportCondition.SIMPLY_SUPPORTED
                )) {
                    // A refusal by exception is a refusal, not a failure of this test.
                    val r = runCatching { design(code, type, support) }.getOrNull()
                    if (r == null || r.steelWeight <= 0.0) {
                        refused++
                        continue
                    }
                    assessed++
                    val rows = BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm)
                    assertTrue(
                        "$code $type $support: a billed stair has schedule rows",
                        rows.isNotEmpty()
                    )
                    assertEquals(
                        "$code $type $support: the billed steel is the schedule total",
                        rows.sumOf { it.totalWeightKg }, r.steelWeight, 1e-8
                    )
                    perCode[code.name] = (perCode[code.name] ?: 0.0) + r.steelWeight
                }
            }
        }
        perCode.forEach { (code, kg) ->
            println("stair matrix $code: " + String.format(java.util.Locale.US, "%.1f", kg) + " kg over the assessed rows")
        }
        println("stair matrix: $assessed assessed, $refused refused")
        // A matrix that refused everything would satisfy the loop above and prove nothing.
        assertEquals("every lane produced at least one assessed row", DesignCode.entries.size, perCode.size)
        assertTrue("the matrix assessed rows at all, got $assessed", assessed > 0)
    }
}
