// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.ui.DesignCodeStore
import com.civileg.app.utils.SettingsManager
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The columns page opens on the user's Default Design Code, and a reset returns to it.
 *
 * Both used to be a hardcoded ECP: the page seeded ColumnUiState's own default, and reset() rebuilt the state from
 * scratch, so a user whose default was SBC or ACI got an ECP page on open and had it changed back on reset without
 * anything on screen saying so.
 *
 * Nothing on this path calculates: the engine and the repository are mocks and are not expected to be called.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ColumnViewModelDesignCodeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun store(code: DesignCode) {
        context.getSharedPreferences(DesignCodeStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(DesignCodeStore.KEY_DESIGN_CODE, code.name).commit()
    }

    private fun viewModel() = ColumnViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = mockk<CalculatorEngine>(relaxed = true),
        settingsManager = SettingsManager(context),
        // The page reads a plan only when it is opened from one; nothing on this path loads it.
        planRepository = mockk(relaxed = true)
    )

    @Test
    fun opensOnTheStoredDefault() {
        store(DesignCode.SBC)
        assertEquals(DesignCode.SBC, viewModel().uiState.value.designCode)
    }

    @Test
    fun resetKeepsTheStoredDefault() {
        store(DesignCode.SBC)
        val vm = viewModel()
        vm.reset()
        assertEquals(DesignCode.SBC, vm.uiState.value.designCode)
    }

    @Test
    fun resetLeavesACombinationTheCodeOffers() {
        store(DesignCode.ACI)
        val vm = viewModel()
        vm.reset()
        val state = vm.uiState.value
        assertEquals(DesignCode.ACI, state.designCode)
        assertTrue(
            "reset left ${state.loadCombination} on ACI, which does not offer it",
            state.loadCombination in LoadCombination.getByCode(DesignCode.ACI)
        )
    }
}
