package com.civileg.app.viewmodel

import com.civileg.app.R
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.base.OutOfScopeReason
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The ECP two-way coefficient method (Table 6-1) covers live loads up to 5 kN/m2.
 * Above that the page must show one standing line built from a string resource,
 * with the entered load and the limit filled in, and produce no result and no verdict.
 * Panel: 4.0 x 5.0 m (r = 1.25), t 150 mm, fcu 25, fy 400, 2.5 kN/m2 dead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SlabOutOfScopeLiveLoadTest {

    private fun vm() =
        SlabViewModel(mockk<DesignRepository>(relaxed = true), CalculatorEngine(mockk(relaxed = true)))

    private fun solve(vm: SlabViewModel, liveLoad: Double) = vm.calculateSlabPro(
        lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = liveLoad,
        fcu = 25.0, fy = 400.0, ts = 150.0, preferredDiameter = 12,
        type = CalculatorEngine.SlabType.SOLID, code = DesignCode.ECP,
        prestressForce = 0.0, dropPanelThickness = 0.0, columnSize = 0.0,
        openingWidth = 0.0, openingLength = 0.0, ribWidth = 0.0, ribSpacing = 0.0,
        exposureClass = 1, deflectionConditionsConfirmed = true
    )

    @Test
    fun `above the limit the page shows one standing line and no result`() {
        val vm = vm()
        solve(vm, 6.0)
        assertNull("no result above the method limit", vm.result.value)
        assertNull("the standing line is not an error message", vm.error.value)
        val prompt = vm.outOfScope.value
        assertNotNull("the page must say why", prompt)
        assertEquals(OutOfScopeReason.ECP_TWO_WAY_LIVE_LOAD_ABOVE_METHOD_LIMIT, prompt!!.reason)
        assertEquals(6.0, prompt.entered, 1e-9)
        assertEquals(5.0, prompt.limit, 1e-9)
        val text = RuntimeEnvironment.getApplication()
            .getString(R.string.slab_out_of_scope_live_load, prompt.entered, prompt.limit)
        assertTrue(text, text.contains("6.0 kN/m2"))
        assertTrue(text, text.contains("5.0 kN/m2"))
        assertTrue(text, text.contains("ECP 203/2025 Table 6-1"))
        assertFalse("the forbidden label must not appear", text.contains("NOT ASSESSED"))
    }

    @Test
    fun `the line clears when the input changes`() {
        val vm = vm()
        solve(vm, 6.0)
        assertNotNull(vm.outOfScope.value)
        vm.clearResult()
        assertNull(vm.outOfScope.value)
    }

    @Test
    fun `at the limit the panel is designed`() {
        val vm = vm()
        solve(vm, 5.0)
        assertNotNull("5 kN/m2 is inside the method", vm.result.value)
        assertNull("no standing line at the limit", vm.outOfScope.value)
    }
}
