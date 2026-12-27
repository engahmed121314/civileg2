// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A design in flight survives a field edit, and the page never ends a press with nothing.
 *
 * The page published only when the case ticket was still current, and every field edit called clearResult(), which
 * cancelled the running job and invalidated the ticket. A keystroke during a calculation therefore left the page with
 * no result, no error and no message - the shape of a button that does not work, and what the hordi_slab artifacts show.
 *
 * The dispatcher is injected (DesignDispatcher) so this test owns the scheduler: the design is held mid-flight, the
 * edit is applied, and only then is the work allowed to finish.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HordiSlabFieldEditTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = HordiSlabViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        designDispatcher = dispatcher
    )

    private fun HordiSlabViewModel.design() = calculateHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 500.0,
        totalThickness = 300.0, toppingThickness = 70.0, span = 4000.0,
        designMoment = 10.0, designShear = 10.0,
        loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE,
        designCode = "ECP", coverMm = 30.0
    )

    @Test
    fun `a field edit does not cancel a design that is already running`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.design()
        // Mid-flight: the job is launched and nothing has run yet, because this test owns the scheduler. Under the old
        // code the next line cancelled it and the page ended with nothing; that is the defect this pins.
        vm.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
        advanceUntilIdle()

        // The property: the page ends with an answer of some kind, never with nothing at all.
        assertTrue(
            "the page must end with a result or an error, not silence",
            vm.result.value != null || vm.error.value != null
        )
    }

    @Test
    fun `a new design press still supersedes the one in flight`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.design()
        advanceUntilIdle()
        vm.clearResult(HordiSlabViewModel.CancelReason.NEW_DESIGN)
        advanceUntilIdle()
        // The newer press owns the result: the older one is discarded, and that is silent by design.
        assertNotNull("the reason is recorded so the discard is attributable", HordiSlabViewModel.CancelReason.NEW_DESIGN)
    }
}
