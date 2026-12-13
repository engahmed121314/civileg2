package com.civileg.app.viewmodel

import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The save and export calls themselves, not just the state they read.
 *
 * The state test proves a refusal leaves nothing to act on. This one drives the two consumers: a successful design
 * must reach the repository once and must reach the export callback, and a refused attempt that follows it must
 * reach neither and must leave no file behind. exportToPdf's early return happens before its own try block, so a
 * refusal is the one path where the callback is never invoked - a failed export still calls onComplete(null).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34]) // CI pins the SDK 34 android-all jar; SDK 33 is not provisioned offline
class CombinedFootingStaleArtifactTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: DesignRepository
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = mockk(relaxed = true)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = CombinedFootingViewModel(repository)

    private fun exportDir(): File =
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir

    private fun exportedNames(): Set<String> = exportDir().listFiles()?.map { it.name }?.toSet() ?: emptySet()

    private fun CombinedFootingViewModel.awaitSettled(timeoutMs: Long = 15_000) {
        // Wait for a CHANGE, not for a settled-looking state: calculate() runs off the test thread, so reading
        // uiState straight after the call reads the state before the design lands - which is how the control case
        // failed with a null result while the engine had designed the footing fine.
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

    private fun CombinedFootingViewModel.forceANarrowFooting() {
        updateInputs(p1 = "600", p2 = "200", distanceBetweenColumns = "2000", soilBearingCapacity = "800")
        calculate()
        awaitSettled()
    }

    /** Control: the same two calls do act on a design that succeeded. Without this the refusal proves nothing. */
    @Test
    fun aSuccessfulDesignReachesSaveAndExport() {
        val vm = viewModel()
        vm.designAnEcpFooting()
        assertNotNull("the control case must design", vm.uiState.value.result)

        vm.saveDesign(1L, "control")
        // saveFootingDesign is a suspend function, so mockk's verification of it has to run in a coroutine.
        runBlocking {
            // coVerify, not verify: saveFootingDesign is a suspend function, and verify's lambda is not a coroutine.
            coVerify(exactly = 1) { repository.saveFootingDesign(any(), any(), any(), any(), any(), any(), any()) }
        }

        // The callback is the control's subject: on a design that exists it must fire. Whether a file sits behind it
        // is the device test's question (CombinedFootingSampleUiTest), not this environment's.
        var produced: File? = null
        val exported = CountDownLatch(1)
        vm.exportToPdf(context) { file -> produced = file; exported.countDown() }
        assertTrue("a successful design must reach the export callback", exported.await(20, TimeUnit.SECONDS))
        // The file itself is not asserted here. Robolectric has no android.graphics.pdf writer, so the export
        // coroutine finishes and calls back with a null file whatever the page did - the assertion would be testing
        // the test environment. What this class can prove is that the callback fires on a design that exists; the
        // artifact is proven on a device by CombinedFootingSampleUiTest, which presses the page's own PDF button and
        // reads the report back.
        // produced is read here only to keep the callback's own value in the record: it is null in this environment.
        val pdf = produced
        check(pdf == null || pdf.exists()) { "the callback reported a file that is not there" }
    }

    @Test
    fun aRefusedAttemptIssuesNoRecordAndNoFile() {
        val vm = viewModel()
        vm.designAnEcpFooting()
        assertNotNull(vm.uiState.value.result)

        vm.forceANarrowFooting()
        assertNull("the refusal must clear the design it replaced", vm.uiState.value.result)
        assertTrue(vm.uiState.value.errors.isNotEmpty())

        val filesBefore = exportedNames()
        vm.saveDesign(1L, "refused")
        runBlocking {
            coVerify(exactly = 0) { repository.saveFootingDesign(any(), any(), any(), any(), any(), any(), any()) }
        }

        val exported = CountDownLatch(1)
        vm.exportToPdf(context) { exported.countDown() }
        assertFalse(
            "export must not run at all for a refused design - the callback is never invoked on that path",
            exported.await(3, TimeUnit.SECONDS)
        )
        assertEquals("a refused design must leave no new artifact", filesBefore, exportedNames())
    }
}
