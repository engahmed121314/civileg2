package com.civileg.app.viewmodel

import android.os.Looper
import com.civileg.app.db.DesignRepository
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The wind page's guards must be able to refuse.
 *
 * Every guard on that page used to take a parse with a default already substituted, so positive() and
 * inRange() passed on 30.0 / 20.0 / 15.0 / 10.0 / 1.0 / 1.0 / 5 / 1.0 / 0.02 and 0.02 whatever the user
 * had typed. A blank field now reaches the guard as NaN, the guard refuses, and the refusal names the
 * field on the error channel the screen reads.
 *
 * calculate() dispatches its maths to Dispatchers.Default, so the posted error lands on the main looper a
 * moment later; settle() drains the looper until one of the two channels has a value.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WindLoadGuardTest {

    private fun viewModel() = WindLoadViewModel(mockk<DesignRepository>(relaxed = true))

    private fun settle(vm: WindLoadViewModel) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (vm.error.value != null || vm.result.value != null) return
            Thread.sleep(10)
        }
    }

    @Test
    fun `a blank building height refuses and names the field`() {
        val vm = viewModel()
        vm.buildingHeight.value = ""
        vm.calculate()
        settle(vm)

        assertNull("a height the user did not enter must not produce a result", vm.result.value)
        val message = vm.error.value
        assertNotNull("the refusal must reach the error channel the screen shows", message)
        assertTrue("the refusal must name the field: $message", message!!.contains("buildingHeight"))
    }

    @Test
    fun `a blank damping ratio refuses instead of passing on 0_02`() {
        val vm = viewModel()
        vm.dampingRatio.value = "abc"
        vm.calculate()
        settle(vm)

        assertNull("a damping ratio the user did not enter must not produce a result", vm.result.value)
        val message = vm.error.value
        assertNotNull("the refusal must reach the error channel the screen shows", message)
        assertTrue("the refusal must name the field: $message", message!!.contains("dampingRatio"))
    }

    @Test
    fun `the pre-filled form still computes`() {
        val vm = viewModel()
        vm.calculate()
        settle(vm)

        assertNull("the default form must not raise a refusal: ${vm.error.value}", vm.error.value)
        assertNotNull("the default form must still produce a result", vm.result.value)
    }
}
