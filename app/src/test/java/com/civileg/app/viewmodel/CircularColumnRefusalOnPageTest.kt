// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The circular refusal has to reach the state the card reads, not just the engine.
 *
 * This runs the REAL CalculatorEngine through the real ColumnViewModel, because the ViewModel's own design-code test
 * mocks the engine and would pass with the refusal deleted. If the refusal is removed from designColumn, the circular
 * case here goes red: a designed square comes back safe with its own checks and a curve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CircularColumnRefusalOnPageTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // One settings manager for the engine and the view model, which is what the app injects: CalculatorEngine takes
    // it, and the ViewModel takes the same instance.
    private val settingsManager = SettingsManager(context)

    private fun viewModel() = ColumnViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = CalculatorEngine(settingsManager),
        settingsManager = settingsManager,
        // The page reads a plan only when it is opened from one; this case opens it on its own.
        planRepository = mockk(relaxed = true)
    )

    /**
     * The two slenderness inputs the page requires before it will design anything. They are a fixture, not a
     * recommendation: this test says nothing about bracing or end restraint, it needs the design path to run so that
     * the circular refusal can be observed on the state the card reads. Braced with both ends fixed is the ordinary
     * case, and the least likely to trip a slenderness refusal before the circular one. The keys are the page's own.
     */
    private fun ColumnViewModel.withSlenderness() = apply {
        updateBracing(ColumnSlendernessInputs.BRACED)
        updateEndCondition(ColumnSlendernessInputs.FIXED_FIXED)
    }

    /**
     * The design runs on Dispatchers.Default, not on this test's scheduler, so the state is read once the work has
     * landed rather than at the instant the press returns. Reading it immediately found null on both cases - the
     * circular one and the rectangular control - which is a read too early, not a page that designed nothing.
     *
     * Ten seconds is this file's own bound. A run that never lands fails here with the case named, instead of failing
     * later on an assertion that would read as if the refusal were wrong.
     */
    private fun ColumnViewModel.awaitResult(): CalculatorEngine.ColumnResult {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            uiState.value.result?.let { return it }
            Thread.sleep(20)
        }
        throw AssertionError("no design landed within 10 s: the page is still holding a refusal it has not stated")
    }

    @Test
    fun aCircularColumnIsRefusedAndTheStateCarriesTheReason() {
        val vm = viewModel()
        // The inputs come before the slenderness choices, because each of those setters starts a design of the state as
        // it stands. Set the other way round, the setters design the page's default rectangular column, that design can
        // land after the circular press, and the state this test reads is then a safe rectangle - the refusal reported
        // missing when it was never asked for. Set this way, every design the page starts here is the circular one, so
        // whichever of them lands last is the refusal.
        vm.updateInputs(width = "600", depth = "600", fcu = "30", fy = "420", isCircular = true)
        vm.withSlenderness()
        vm.calculateManual()

        val result = vm.awaitResult()
        assertFalse("a refused section must not come back safe", result.isSafe)
        val check = result.safetyChecks.firstOrNull { it.name == "Circular section" }
        assertNotNull("the refusal must be one of the checks", check)
        assertTrue("the check must read as not assessed", check!!.notAssessed)
        val reason = check.reason.orEmpty()
        assertTrue("the reason must name the circular section: $reason", reason.contains("circular", ignoreCase = true))
        assertTrue("the reason must name the missing P-M: $reason", reason.contains("P-M", ignoreCase = true))

        assertTrue("no curve may reach the card", result.pmCurves.isEmpty)
        assertTrue(
            "the curve basis must carry the same reason",
            result.pmCurves.basis.contains("circular", ignoreCase = true)
        )
    }

    @Test
    fun aRectangularColumnIsNotRefusedByThisPath() {
        val vm = viewModel()
        // Same order as the circular case above, for the same reason.
        vm.updateInputs(width = "300", depth = "300", fcu = "25", fy = "400", isCircular = false)
        vm.withSlenderness()
        vm.calculateManual()

        val result = vm.awaitResult()
        assertNotEquals(
            "the rectangular path must not return the circular refusal",
            "Circular section",
            result.safetyChecks.firstOrNull()?.name
        )
        assertFalse(
            "the rectangular path must not carry the circular basis",
            result.pmCurves.basis.contains("no circular P-M", ignoreCase = true)
        )
    }
}
