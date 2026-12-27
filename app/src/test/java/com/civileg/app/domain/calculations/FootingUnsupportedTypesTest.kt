// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Footing types without a real engine path must be refused, never answered with an isolated-pad result. */
class FootingUnsupportedTypesTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun run(type: CalculatorEngine.FootingType, p2: Double = 0.0, distance: Double = 0.0) =
        engine.calculateFooting(type, 1200.0, 25.0, 360.0, 150.0, 300.0, 500.0, DesignCode.ECP, ps = 800.0, p2 = p2, distance = distance, coverMm = 50.0)

    @Test fun strapStripRaftAndPileCapAreRefused() {
        listOf(
            CalculatorEngine.FootingType.STRAP, CalculatorEngine.FootingType.STRIP,
            CalculatorEngine.FootingType.RAFT, CalculatorEngine.FootingType.PILE_CAP
        ).forEach { t ->
            val e = assertThrows(IllegalArgumentException::class.java) { run(t) }
            assertTrue(t.name + ": " + e.message, e.message!!.contains("page") || e.message!!.contains("not supported"))
        }
    }

    @Test fun combinedWithoutSecondColumnIsRefusedNotDesignedAsIsolated() {
        assertThrows(IllegalArgumentException::class.java) { run(CalculatorEngine.FootingType.COMBINED) }
        assertThrows(IllegalArgumentException::class.java) { run(CalculatorEngine.FootingType.COMBINED, p2 = 1000.0) }
    }

    @Test fun isolatedStillDesigns() {
        val r = run(CalculatorEngine.FootingType.ISOLATED)
        assertTrue(r.width > 0 && r.length > 0)
    }
}
