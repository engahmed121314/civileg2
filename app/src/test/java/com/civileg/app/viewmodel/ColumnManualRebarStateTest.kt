package com.civileg.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The state behind the column rebar card. With manual bars on, an empty bar count is an error on a card that
 * has to be on the page. The page shows that card when a result exists OR manual bars are on (ColumnScreen), and
 * this pins the state that rule depends on: the manual choice survives, nothing is prefilled, and no result exists.
 * The on-screen half is ColumnRebarCardUiTest (instrumented, not run here).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ColumnManualRebarStateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun viewModel() = ColumnViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = mockk<CalculatorEngine>(relaxed = true),
        settingsManager = SettingsManager(context)
    )

    @Test
    fun manualBarsOnWithNoResultReportsTheEmptyBarCountAndKeepsTheChoice() {
        val vm = viewModel()
        vm.updateAutoOptimize(false)
        vm.calculateManual()
        val s = vm.uiState.value
        assertNull(s.result)
        assertFalse("the manual choice is not flipped back to auto", s.autoOptimize)
        assertEquals("nothing is prefilled", "", s.manualNumBars)
        assertNotNull(s.validation)
        assertTrue(s.validation!!.issues.any { it.fieldId == "manualNumBars" })
    }
}
