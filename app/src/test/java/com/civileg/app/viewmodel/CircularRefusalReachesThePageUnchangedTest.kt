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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A refusal the engine has already made reaches the page in the engine's words, and the bar-fit gate never runs on it.
 *
 * The page fits bars to the automatic design before it shows a result, and a refused design carries an empty
 * ReinforcementBar - 0 bars of Dia 12, the type's defaults rather than an arrangement anyone chose. Fitting that fails
 * on the minimum bar count, the economic search then finds no layout carrying a requirement that is above the section's
 * maximum steel, and the page replaced the refusal with "No valid bar layout fits this section (the automatic 0 dia 12
 * cannot be placed)". A reader can act on that sentence, and acting on it is wrong: the section is not short of room
 * for bars, it has no capacity at the load asked for.
 *
 * 300 mm circle at 20 000 kN is the case: Ag = 70 686 mm2, the 4 per cent ceiling is 2 827 mm2, and the load is far
 * above the ring's pure compression, so the engine refuses before any bar arrangement exists.
 *
 * This fails on the head before the change twice over: the page published no result at all (the gate returned with
 * `result = null`), and the error it published named a bar layout.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CircularRefusalReachesThePageUnchangedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // One settings manager for the engine and the view model, which is what the app injects.
    private val settingsManager = SettingsManager(context)

    private fun viewModel() = ColumnViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = CalculatorEngine(settingsManager),
        settingsManager = settingsManager,
        planRepository = mockk(relaxed = true)
    )

    /** The two slenderness inputs the page requires before it designs. A fixture, not a recommendation. */
    private fun ColumnViewModel.withSlenderness() = apply {
        updateBracing(ColumnSlendernessInputs.BRACED)
        updateEndCondition(ColumnSlendernessInputs.FIXED_FIXED)
    }

    /** The design runs on Dispatchers.Default, so the state is read once the work has landed. */
    private fun ColumnViewModel.awaitResult(): CalculatorEngine.ColumnResult {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            uiState.value.result?.let { return it }
            Thread.sleep(20)
        }
        throw AssertionError(
            "no design landed within 10 s: the page held " + uiState.value.errors +
                " instead of the engine's refusal"
        )
    }

    @Test
    fun `a refused circular design reaches the page as the engine's refusal, not as a bar-fit error`() {
        val vm = viewModel()
        vm.updateInputs(width = "300", depth = "300", fcu = "30", fy = "420", deadLoad = "20000", isCircular = true)
        vm.withSlenderness()
        vm.calculateManual()

        val result = vm.awaitResult()
        assertFalse("a section whose capacity cannot be formed must not come back safe", result.isSafe)
        val reason = result.refusalReason
        assertNotNull("the refusal must travel with the result", reason)
        assertTrue("the refusal must be the engine's own: $reason", reason!!.contains("could not be formed"))
        assertTrue("and name the limit that stopped it: $reason", reason.contains("pure compression"))
        // The capital is the page's, not the engine's: the engine composes its refusal from fragments and this one
        // begins mid-sentence, which reads as a fragment of something else when it is the only sentence on the card.
        assertTrue("the refusal card opens with a capital: $reason", reason.first() in 'A'..'Z')

        val errors = vm.uiState.value.errors.joinToString(" | ")
        assertFalse(
            "the page must not replace a refusal with a bar-layout error: $errors",
            errors.contains("bar layout", ignoreCase = true)
        )
        assertFalse(
            "and must not report an automatic arrangement that never existed: $errors",
            errors.contains("cannot be placed", ignoreCase = true)
        )
    }
}
