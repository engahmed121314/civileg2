// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.testing.AwaitState
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A dead load below the slab's own weight is computed by the validator and must reach the engineer.
 *
 * Worked case (device triage): thickness 150 mm, dead load entered 2.5 kN/m2.
 * Self-weight = 0.150 m x 25 kN/m3 = 3.75 kN/m2, and 2.5 < 0.95 x 3.75 = 3.5625, so the warning
 * fires and carries both numbers: the entered 2.50 and the computed 3.75. The comparison is the
 * warning - a caution without the two numbers cannot be checked.
 *
 * The screen card and the PDF section read the same list (SlabViewModel.validationReport, which the
 * exporter is handed), so asserting the list carries both numbers covers both artifacts at the seam
 * they share.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SlabDeadLoadWarningTest {

    private fun viewModel() = SlabViewModel(
        mockk<DesignRepository>(relaxed = true),
        CalculatorEngine(mockk(relaxed = true))
    )

    private fun calculate(vm: SlabViewModel, deadLoad: Double) = vm.calculateSlabPro(
        lx = 4.0, ly = 5.0,
        deadLoad = deadLoad, liveLoad = 3.0,
        fcu = 25.0, fy = 360.0,
        ts = 150.0, preferredDiameter = 12,
        code = DesignCode.ECP,
        type = CalculatorEngine.SlabType.SOLID,
        prestressForce = 0.0,
        dropPanelThickness = 0.0,
        columnSize = 0.0,
        openingWidth = 0.0,
        openingLength = 0.0,
        ribWidth = 0.0,
        ribSpacing = 0.0
    )

    @Test
    fun `dead load 2_5 against a 3_75 self weight reaches the screen and the report with both numbers`() {
        val vm = viewModel()
        calculate(vm, 2.5)

        val warnings = AwaitState.value("the validation report the card and the PDF both read") { vm.validationReport }
            .warnings.map { it.en }
        val w = warnings.firstOrNull { it.contains("own weight") }
        assertNotNull("the dead-load comparison must reach validationReport: $warnings", w)
        assertTrue("the entered dead load must be in the warning: $w", w!!.contains("2.50"))
        assertTrue("the computed self-weight must be in the warning: $w", w.contains("3.75"))
        assertTrue("the warning must name the thickness it was computed at: $w", w.contains("150"))
    }

    @Test
    fun `a dead load at the slab self weight raises nothing`() {
        val vm = viewModel()
        calculate(vm, 3.75)

        val warnings = AwaitState.value("the validation report for the 3.75 case") { vm.validationReport }
            .warnings.map { it.en }
        assertTrue(
            "3.75 entered against a 3.75 self-weight is not a defect: $warnings",
            warnings.none { it.contains("own weight") }
        )
    }

    @Test
    fun `the validator states the comparison in units`() {
        val r = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to 150.0), 2.5)
        val w = r.warnings.single().display
        assertTrue(w, w.contains("2.50") && w.contains("3.75") && w.contains("kN/m2"))
    }
}
