package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A slab save with no solved inputs writes nothing and says so.
 *
 * The store's own defaults for the four inputs a slab record carries - spanX 4.0, spanY 5.0, fcu 25.0, fy 360.0 - are
 * numbers nobody entered, and a record written from them reads on reopen as though the engineer had. The page refuses
 * instead, the way FootingViewModel refuses a save with no solved inputs, and it says why: a save that quietly does
 * nothing is worse than the wrong record, because the engineer believes it saved.
 *
 * The refusal is a fence rather than a fix for a live wrong number: lastInputs is assigned only beside the result and
 * cleared only by clearResult(), which nulls the result first, so no result reaches saveSlab without its inputs today.
 * The assertion is still worth having - it is what keeps a future caller from reopening the path.
 */
@RunWith(RobolectricTestRunner::class) // LiveData and the engine's Android-side defaults
@Config(sdk = [34])
class SlabSaveWithoutInputsRefusedTest {

    @Test
    fun `a save with no solved inputs writes nothing and shows why`() {
        val repository = mockk<DesignRepository>(relaxed = true)
        val vm = SlabViewModel(repository, CalculatorEngine(mockk(relaxed = true)))
        val result = CalculatorEngine.SlabResult(type = CalculatorEngine.SlabType.SOLID, isSafe = true)

        vm.saveSlab(1L, "S1", result)

        coVerify(exactly = 0) {
            repository.saveSlabDesign(
                any(), any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
        val message = vm.error.value
        assertNotNull("a refused save must say why, not fail quietly", message)
        assertTrue(
            "the message must name the reason: '$message'",
            message!!.contains("No solved inputs") || message.contains("أعد التصميم")
        )
    }
}
