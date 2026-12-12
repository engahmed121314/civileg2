package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A refusal must take the previous result with it.
 *
 * Three ways a run can be refused, and the state after each has to be the same: an unreadable field, a value the
 * guard rejects before the engine is called, and an engine refusal. Before this, only the engine refusal set a
 * message, and none of the three cleared the result - so the page kept the last successful design, and both things
 * that read it (export and save) still had something to act on.
 *
 * These assertions are on state, which is what export and save read: exportToPdf returns early only when both
 * result fields are null, and saveDesign returns early on a null result.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CombinedFootingRefusalStateTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = CombinedFootingViewModel(mockk<DesignRepository>(relaxed = true))

    /** Inputs the ECP combined engine designs: 400 mm columns, 1500/2000 kN, 200 kPa, 500 mm thick. */
    /**
     * Wait for the design attempt to land.
     *
     * calculate() launches in viewModelScope and runs the engine in withContext(Dispatchers.Default). Dispatchers.setMain
     * controls the launch's own dispatcher, not that withContext, so the assertion written straight after calculate()
     * reads the state before the result or the error has been written. This waits for one of them instead of sleeping a
     * fixed time, and the caller's assertion then runs against a settled state.
     */
    private fun CombinedFootingViewModel.awaitSettled(timeoutMs: Long = 15_000) {
        // Wait for a CHANGE, not for a settled-looking state: after a refusal the previous result is still in place
        // until the coroutine clears it, so "result != null" would return on the stale value and the assertion would
        // read the old design.
        val start = uiState.value
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = uiState.value
            if (s.errors.isNotEmpty() || s.result !== start.result ||
                s.footingDesignResult !== start.footingDesignResult
            ) return
            Thread.sleep(20)
        }
    }

    private fun CombinedFootingViewModel.designAnEcpFooting() {
        updateInputs(
            p1 = "1500", p2 = "2000",
            col1Width = "400", col1Depth = "400", col2Width = "400", col2Depth = "400",
            distanceBetweenColumns = "5000", soilBearingCapacity = "200",
            footingThickness = "500", fcu = "25", fy = "360"
        )
        calculate()
        awaitSettled()
    }

    /** Same columns, a bearing capacity that leaves a width narrower than the column: the engine refuses. */
    private fun CombinedFootingViewModel.forceANarrowFooting() {
        updateInputs(p1 = "600", p2 = "200", distanceBetweenColumns = "2000", soilBearingCapacity = "800")
        calculate()
        awaitSettled()
    }

    @Test
    fun aValidDesignPopulatesTheResult() {
        val vm = viewModel()
        vm.designAnEcpFooting()
        assertNotNull("the valid case must design, or the refusals below prove nothing", vm.uiState.value.result)
        assertTrue(vm.uiState.value.errors.isEmpty())
    }

    @Test
    fun anEngineRefusalClearsTheResultItReplaced() {
        val vm = viewModel()
        vm.designAnEcpFooting()
        assertNotNull(vm.uiState.value.result)

        vm.forceANarrowFooting()

        assertNull("the refused design must not leave the previous footing on screen", vm.uiState.value.result)
        assertNull(vm.uiState.value.footingDesignResult)
        assertTrue("the refusal must say why", vm.uiState.value.errors.isNotEmpty())
        assertTrue(vm.uiState.value.isLoading.not())
    }

    @Test
    fun anUnreadableFieldClearsTheResultItReplaced() {
        val vm = viewModel()
        vm.designAnEcpFooting()

        vm.updateInputs(p1 = "abc")
        vm.calculate()

        assertNull(vm.uiState.value.result)
        assertTrue(vm.uiState.value.errors.any { it.contains("p1") })
    }

    @Test
    fun aGuardedValueClearsTheResultAndDoesNotThrow() {
        val vm = viewModel()
        vm.designAnEcpFooting()

        vm.updateInputs(p1 = "0")
        // Used to throw straight out of calculate() into the caller, with the old result left in state.
        vm.calculate()
        vm.awaitSettled()

        assertNull(vm.uiState.value.result)
        assertTrue(vm.uiState.value.errors.isNotEmpty())
    }

    @Test
    fun theAciResultVariantIsClearedToo() {
        val vm = viewModel()
        vm.updateDesignCode("ACI")
        vm.designAnEcpFooting()
        assertNotNull(
            "the ACI branch stores its result in the other field, and both have to be covered",
            vm.uiState.value.footingDesignResult
        )

        vm.updateInputs(soilBearingCapacity = "2000")
        vm.calculate()
        vm.awaitSettled()

        assertNull(vm.uiState.value.footingDesignResult)
        assertNull(vm.uiState.value.result)
        assertTrue(vm.uiState.value.errors.isNotEmpty())
    }
}
