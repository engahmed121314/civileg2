package com.civileg.app.domain.calculations.utils

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignDao
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.StairDao
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.StairResultGate
import com.civileg.app.viewmodel.StairViewModel
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A failed stair result must not reach a sheet, a drawing, a PDF, a saved project record or a quantity.
 *
 * Two producers make a failed result, and both are driven here through the paths the screen and the
 * repository actually call:
 *  - the input refusal: bars entered by hand on a lane that does not apply them (a public input, no
 *    exception forced);
 *  - the catch-all: a 20 mm landing leaves no effective depth, so the landing design throws inside the
 *    engine.
 *
 * Every assertion below is a guard that a reader could otherwise only take on trust.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StairFailedCalculationGateTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun engine() = CalculatorEngine(mockk(relaxed = true))

    /** Producer 1: hand-entered bars on a lane that does not apply them are refused before any design. */
    private fun refusedThroughInput() = engine().designStaircase(
        type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0, preferredDiameter = 12,
        code = DesignCode.ACI, stairWidthMm = 1400.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
        manualMainDia = 16, manualMainSpacing = 150.0
    )

    /** Producer 2: a 20 mm landing leaves no effective depth, so the landing design throws. */
    private fun thrownInsideTheDesign() = engine().designStaircase(
        type = CalculatorEngine.StairType.DOUBLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0, preferredDiameter = 12,
        code = DesignCode.ECP, stairWidthMm = 1400.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
        landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 20.0
    )

    /** Every way a result can leave the engine, asserted against one failed result. */
    private fun assertEveryPathRefuses(
        producer: String,
        result: CalculatorEngine.StairResult,
        vm: StairViewModel,
        repo: DesignRepository
    ) {
        assertTrue("$producer: the result is marked failed", result.calculationFailed)
        assertFalse("$producer: a failed result is not a usable design", StairResultGate.isDesignUsable(result))
        assertFalse("$producer: and the marker alone refuses it whatever status it carries",
            StairResultGate.isDesignUsable(result.copy(analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED)))
        assertTrue("$producer: the view model holds the failed result the screen would read",
            vm.result.value?.calculationFailed == true)

        // Drawing and DXF.
        assertNull("$producer: no sheet is built", vm.buildDxfDrawing())
        var dxf: java.io.File? = java.io.File("sentinel")
        vm.exportToDxf(context) { dxf = it }
        assertNull("$producer: no DXF file is produced", dxf)

        // PDF, and the bitmap captured before the guard: the one path that relies on a downstream clear.
        vm.pendingDrawingBitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var pdf: java.io.File? = java.io.File("sentinel")
        vm.exportToPdf(context) { pdf = it }
        assertNull("$producer: no PDF file is produced", pdf)
        assertNull("$producer: the bitmap captured before the guard is dropped, not carried into a PDF",
            vm.pendingDrawingBitmap)

        // Saved project record, view-model leg: the mocked repository is never asked, which proves
        // StairViewModel.saveStair refuses. The repository's own guard is proven separately, below,
        // because a mock of the repository cannot exercise a guard that lives inside it.
        vm.saveStair(1L, "ST1")
        coVerify(exactly = 0) { repo.saveStairDesign(any(), any(), any()) }

        // The refusal is stated, not silent, and it uses the page's own words so the reader can act on it.
        val shown = vm.error.value.orEmpty()
        assertTrue("$producer: the refusal is stated", shown.contains(StairViewModel.CALCULATION_FAILED_REFUSAL))
        val reason = StairResultGate.failureReason(result)
        if (reason == null) {
            assertEquals("$producer: the catch-all carries no reason of its own, so the title stands alone",
                StairViewModel.CALCULATION_FAILED_REFUSAL, shown)
        } else {
            assertTrue("$producer: the refusal repeats the reason the page shows", shown.contains(reason))
        }

        // Bar schedule and quantities.
        val refused = assertThrows("$producer: the bar schedule refuses", IllegalArgumentException::class.java) {
            BbsGenerator.generateStairBbs(mark = "ST1", result = result, stairWidthMm = 1400.0)
        }
        assertTrue("$producer: the refusal says why", refused.message.orEmpty().contains("not an assessed design"))
        assertTrue("$producer: no quantity rows are billed",
            BoqEstimator.stairRows(result, 1.4, "ST1").isEmpty())
    }

    @Test
    fun `bars entered on a lane that does not apply them reach no path`() {
        val repo = mockk<DesignRepository>(relaxed = true)
        val vm = StairViewModel(repo, engine())
        vm.calculateStairPro(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0, preferredDiameter = 12,
            code = DesignCode.ACI, stairWidthMm = 1400.0,
            supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
            manualMainDia = 16, manualMainSpacing = 150.0
        )
        assertEveryPathRefuses("refusal", refusedThroughInput(), vm, repo)
    }

    @Test
    fun `a design that throws reaches no path`() {
        val repo = mockk<DesignRepository>(relaxed = true)
        val vm = StairViewModel(repo, engine())
        vm.calculateStairPro(
            type = CalculatorEngine.StairType.DOUBLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0, preferredDiameter = 12,
            code = DesignCode.ECP, stairWidthMm = 1400.0,
            supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
            landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 20.0
        )
        assertEveryPathRefuses("catch-all", thrownInsideTheDesign(), vm, repo)
    }

    @Test
    fun `the catch-all carries no engineering numbers`() {
        val r = thrownInsideTheDesign()
        assertTrue("the landing design must actually throw for this input", r.calculationFailed)
        assertFalse(r.isSafe)
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertEquals(0.0, r.steelWeight, 0.0)
        assertTrue("the failure is stated, not implied by zeros",
            r.suggestions.any { it.contains("Calculation failed") })
    }

    /**
     * The real repository over relaxed DAOs. The guard lives inside saveStairDesign, so the class under
     * test has to be the real one; only the DAOs are mocks, and they are the thing that must stay untouched.
     */
    private fun realRepository(designDao: DesignDao, stairDao: StairDao) = DesignRepository(
        designDao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), stairDao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
    )

    private fun assertRepositoryRefuses(result: CalculatorEngine.StairResult) {
        val designDao = mockk<DesignDao>(relaxed = true)
        val stairDao = mockk<StairDao>(relaxed = true)
        val repository = realRepository(designDao, stairDao)

        kotlinx.coroutines.runBlocking { repository.saveStairDesign(1L, "ST1", result) }

        coVerify(exactly = 0) { designDao.insertDesign(any()) }
        coVerify(exactly = 0) { stairDao.insertStair(any()) }
    }

    @Test
    fun `the repository refuses a refused result before the database`() {
        assertRepositoryRefuses(refusedThroughInput())
    }

    @Test
    fun `the repository refuses a thrown result before the database`() {
        assertRepositoryRefuses(thrownInsideTheDesign())
    }

    @Test
    fun `the same repository writes a usable result, so the refusal is the guard and not the wiring`() {
        val designDao = mockk<DesignDao>(relaxed = true)
        val stairDao = mockk<StairDao>(relaxed = true)
        val repository = realRepository(designDao, stairDao)
        // The control is about wiring, not about the engine: the same failed result with the marker
        // cleared and an implemented case is the one shape the repository is allowed to write.
        val usable = refusedThroughInput().copy(
            calculationFailed = false,
            analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
        )
        assertTrue("the control must be a result the gate lets through", StairResultGate.isDesignUsable(usable))

        kotlinx.coroutines.runBlocking { repository.saveStairDesign(1L, "ST1", usable) }

        coVerify(exactly = 1) { designDao.insertDesign(any()) }
        coVerify(exactly = 1) { stairDao.insertStair(any()) }
    }

    @Test
    fun `the input refusal states its reason`() {
        val r = refusedThroughInput()
        assertTrue(r.calculationFailed)
        assertTrue("the reader is told which lane applies the entered bars",
            r.suggestions.any { it.contains("applied on the ECP lane only") })
    }
}
