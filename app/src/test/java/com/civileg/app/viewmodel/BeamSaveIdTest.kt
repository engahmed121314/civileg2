// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.db.SavedRows
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The beam page hands the rows it wrote last back to the store, so a second save replaces that row instead of
 * inserting a second one.
 *
 * The store takes an id and returns the pair it wrote, and only the slab page was passing it back: every save on
 * this page called the insert path, so the same beam counted twice in the BOQ, in ProjectSummary and in the design
 * count. The assertion is on the call the page makes - a first save with no id, then the id the store returned - and
 * the second save carries a different design, so a page that silently repeated the first one cannot pass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamSaveIdTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<DesignRepository>(relaxed = true)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = BeamViewModel(repository, mockk<CalculatorEngine>(relaxed = true))

    private fun beam(concrete: Double, depth: Double = 600.0) = CalculatorEngine.BeamResult(
        width = 250.0, depth = depth, concreteVolume = concrete, steelWeight = concrete * 45.0,
        appliedMoment = 80.0, span = 5.0, isSafe = true, utilizationRatio = 0.82
    )

    private data class Save(val id: Long, val detailId: Long, val name: String, val volume: Double, val depth: Double)

    /** Records every save the page makes and answers like the store: the first write gets ids, later ones keep them. */
    private fun recordSaves(): MutableList<Save> {
        val saves = mutableListOf<Save>()
        coEvery {
            repository.saveBeamDesign(any(), any(), any(), any(), any(), any(), any(), any())
        } coAnswers {
            val save = Save(
                id = arg<Long>(6), detailId = arg<Long>(7),
                name = arg<String>(1), volume = arg<CalculatorEngine.BeamResult>(2).concreteVolume,
                depth = arg<CalculatorEngine.BeamResult>(2).depth
            )
            saves += save
            if (saves.size == 1) SavedRows(101L, 202L) else SavedRows(save.id, save.detailId)
        }
        return saves
    }

    @Test
    fun `a second save of the same beam replaces the row the first one wrote`() = runTest(dispatcher) {
        val saves = recordSaves()
        val vm = viewModel()

        vm.saveBeam(1L, "B1", beam(3.75))
        advanceUntilIdle()
        // A recalculation: a different design, so a no-op second save cannot pass as a fix.
        vm.saveBeam(1L, "B1", beam(4.10, depth = 700.0))
        advanceUntilIdle()

        assertEquals(2, saves.size)
        assertEquals("a first save of a design is an insert", 0L, saves[0].id)
        assertEquals(0L, saves[0].detailId)
        assertEquals("the second save hands back the design row the first one wrote", 101L, saves[1].id)
        assertEquals("and the beam row beside it", 202L, saves[1].detailId)
        assertEquals(4.10, saves[1].volume, 1e-9)
        assertEquals(700.0, saves[1].depth, 1e-9)
    }

    @Test
    fun `save as new writes a second record`() = runTest(dispatcher) {
        val saves = recordSaves()
        val vm = viewModel()

        vm.saveBeam(1L, "B1", beam(3.75))
        advanceUntilIdle()
        vm.saveBeamAsNew(1L, "B2", beam(3.75))
        advanceUntilIdle()

        assertEquals(2, saves.size)
        assertEquals("saving as new clears the ids, so the store inserts", 0L, saves[1].id)
        assertEquals(0L, saves[1].detailId)
    }

    @Test
    fun `saving into another project inserts instead of moving the row`() = runTest(dispatcher) {
        val saves = recordSaves()
        val vm = viewModel()

        vm.saveBeam(1L, "B1", beam(3.75))
        advanceUntilIdle()
        vm.saveBeam(2L, "B1", beam(3.75))
        advanceUntilIdle()

        assertEquals(2, saves.size)
        assertEquals("the other project gets its own row", 0L, saves[1].id)
    }
}
