// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.testing.AwaitState
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The page's thirteen inputs must reach the engine in their own slots.
 *
 * This is the one thing the engine's own tests cannot see: CalculatorEngineInputGuardTest and
 * StrapFootingSheetCoverTest call calculateStrapFooting directly, so they prove the engine's guards and the
 * engine's numbers, not that the view model hands col1W to col1W and col1D to col1D. Every value below is
 * distinct, so swapping any two of the four column dimensions - the pair a copy-paste mapping gets wrong -
 * fails on the slot it moved into.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StrapFootingScreenMappingTest {

    private val repo = mockk<DesignRepository>(relaxed = true)

    @Test
    fun `the page's inputs reach the engine in their own slots`() {
        val engine = spyk(CalculatorEngine(mockk(relaxed = true)))
        val vm = StrapFootingViewModel(repo, engine)

        vm.calculate(
            col1Load = 1200.0, col2Load = 1800.0, distance = 5000.0,
            col1W = 300.0, col1D = 600.0, col2W = 350.0, col2D = 700.0,
            soil = 150.0, fcu = 25.0, fy = 360.0,
            code = DesignCode.SBC, preferredDiameter = 18, strapWidth = 450.0
        )
        AwaitState.value("the strap footing result") { vm.result }

        // Positional, in the engine's own order: a named form would match by name and could hide a swapped pair.
        verify {
            engine.calculateStrapFooting(
                1200.0, 1800.0, 5000.0,
                300.0, 600.0, 350.0, 700.0,
                150.0, 25.0, 360.0,
                DesignCode.SBC, 18, 450.0,
                // This call passes no cover and no ECP inputs: SBC keeps its clause value, and an ECP strap would refuse.
                coverMm = null, ecpCover = null
            )
        }
    }
}
