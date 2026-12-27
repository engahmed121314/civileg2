// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.testing.AwaitState
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.spyk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A refused design produces no sheet and no saved record, and it reaches the page as a result the card can print.
 *
 * The case is the reported one: the form validates, the engine has no cover to design on, and the sentence used to end
 * in a snackbar. Here the refusal is a result the page holds, and everything downstream that could turn it into a
 * drawing, a schedule or a saved record is checked to be absent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FootingRefusalViewModelTest {

    private val repo = mockk<DesignRepository>(relaxed = true)

    private fun vm() = FootingViewModel(repo, spyk(CalculatorEngine(mockk(relaxed = true))))

    private fun design(vm: FootingViewModel) = vm.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 500.0, ps = null, fcu = 25.0, fy = 360.0, soil = 250.0,
        colB = 400.0, colT = 400.0, code = DesignCode.ECP,
        p2 = 500.0, distance = 3.0, maxLeft = null, maxRight = null,
        excavationDepthM = 0.0, workingSpaceM = 0.0, blindingThicknessM = 0.0,
        combinedThickness = 500.0,
        serviceLoad1Kn = 333.33, serviceLoad2Kn = 333.33
    )

    @Test
    fun `a refused design is a result the page holds, not only a snackbar`() {
        val vm = vm()
        design(vm)
        val r = AwaitState.value("the refusal on the result") { vm.result }
        assertNotNull("the refusal is on the result the card reads", r.refusalEn)
        assertNull("nothing is thrown, so the snackbar path stays empty", vm.error.value)
        assertNotNull("the design ran and was refused, so the inputs are there", vm.solvedInputs.value)
    }

    @Test
    fun `a refused design produces no sheet`() {
        val vm = vm()
        design(vm)
        AwaitState.value("the refusal on the result") { vm.result }
        assertNull("no DXF sheet is built behind a refusal", vm.buildDxfDrawing())
    }

    @Test
    fun `a refused design is never saved`() {
        val vm = vm()
        design(vm)
        val r = AwaitState.value("the refusal on the result") { vm.result }
        vm.saveFooting(1L, "refused case", r)
        coVerify(exactly = 0) {
            repo.saveFootingDesign(any(), any(), any(), any(), any(), any(), any())
        }
    }
}
