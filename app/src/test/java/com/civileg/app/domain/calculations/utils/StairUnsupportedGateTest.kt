package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.StairResultGate
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unsupported stair cases must never be offered as a usable design by any consumer.
 *
 * Supported set: the ECP lane designs all five stair types (single flight, double flight, triple
 * flight open well, cantilever, spiral). ACI and SBC carry the straight and dog-leg cases only, and
 * their dog-leg is a conservative fallback rather than an implemented model.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StairUnsupportedGateTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `save never reaches the repository for an unsupported case`() {
        val repo = mockk<com.civileg.app.db.DesignRepository>(relaxed = true)
        val vm = com.civileg.app.viewmodel.StairViewModel(repo, engine)
        // The save path can only act on the result the view model holds, so the unsupported case is put there
        // the way the page puts it there.
        vm.calculateStairPro(
            type = CalculatorEngine.StairType.CANTILEVER, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
            preferredDiameter = 12, code = DesignCode.ACI
        )
        assertTrue(
            "the view model must hold the unsupported result, was ${vm.result.value?.analysisStatus}, " +
                "error ${vm.error.value}",
            vm.result.value?.analysisStatus == StairAnalysisStatus.UNSUPPORTED_CASE
        )

        vm.saveStair(1L, "x")

        io.mockk.coVerify(exactly = 0) { repo.saveStairDesign(any(), any(), any()) }
        assertTrue("a case the lane does not carry is explained on the page, so the save stays quiet",
            vm.error.value == null)
    }

    private fun design(type: CalculatorEngine.StairType) = engine.designStaircase(
        type = type, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
        preferredDiameter = 12, code = DesignCode.ECP
    )

    @Test
    fun `cases a lane does not carry are gated as not usable`() {
        // The ECP lane carries all five types; ACI and SBC carry the straight and dog-leg cases only.
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            for (t in listOf(CalculatorEngine.StairType.CANTILEVER, CalculatorEngine.StairType.SPIRAL,
                CalculatorEngine.StairType.TRIPLE_FLIGHT)) {
                val res = engine.designStaircase(
                    type = t, span = 4.0, riser = 150.0, tread = 300.0,
                    deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
                    preferredDiameter = 12, code = code
                )
                assertTrue("$code $t must report UNSUPPORTED_CASE", res.analysisStatus == StairAnalysisStatus.UNSUPPORTED_CASE)
                assertFalse("$code $t must not be usable", StairResultGate.isDesignUsable(res.analysisStatus))
                assertFalse("$code $t must never claim code acceptance", res.codeAcceptanceComplete)
            }
        }
    }

    @Test
    fun `the ECP lane designs the cantilever spiral and open well cases`() {
        for (t in listOf(CalculatorEngine.StairType.CANTILEVER, CalculatorEngine.StairType.SPIRAL,
            CalculatorEngine.StairType.TRIPLE_FLIGHT)) {
            val res = design(t)
            assertTrue("$t must report CASE_MODEL_IMPLEMENTED", res.analysisStatus == StairAnalysisStatus.CASE_MODEL_IMPLEMENTED)
            assertTrue("$t must be usable", StairResultGate.isDesignUsable(res.analysisStatus))
        }
    }

    @Test
    fun `single flight with a supported model stays usable`() {
        val res = design(CalculatorEngine.StairType.SINGLE_FLIGHT)
        assertTrue(StairResultGate.isDesignUsable(res.analysisStatus))
    }

    @Test
    fun `gate blocks only the unsupported status`() {
        for (s in StairAnalysisStatus.values()) {
            assertTrue(StairResultGate.isDesignUsable(s) == (s != StairAnalysisStatus.UNSUPPORTED_CASE))
        }
    }
}

/** Consumers that run after a cantilever result exists must not throw (they run during composition). */
class StairUnsupportedConsumersTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `cantilever result can be validated and summarised without throwing`() {
        val res = engine.designStaircase(
            type = CalculatorEngine.StairType.CANTILEVER, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        CalculationValidator.validateStair(res)
        com.civileg.app.ui.compose.components.drawings.stairDrawingSummary(res)
        com.civileg.app.domain.calculations.utils.StairFlightGeometry.from(res.span, res.riser, res.tread)
        // The ECP lane designs this case, so the consumers run on a real result rather than on a refusal.
        assertTrue(StairResultGate.isDesignUsable(res))
    }

    /** A case the lane does not carry: the cantilever is designed on the ECP lane only. */
    private fun unsupported() = engine.designStaircase(
        type = CalculatorEngine.StairType.CANTILEVER, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
        preferredDiameter = 12, code = DesignCode.ACI
    )

    @Test
    fun `the repository refuses a failed result on its own account`() = kotlinx.coroutines.runBlocking {
        val stairDao = mockk<com.civileg.app.db.StairDao>(relaxed = true)
        val repo = com.civileg.app.db.DesignRepository(
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), stairDao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
        )
        // A 20 mm landing leaves no effective depth, so the landing design throws inside the engine.
        val failed = engine.designStaircase(
            type = CalculatorEngine.StairType.DOUBLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0, preferredDiameter = 12,
            code = DesignCode.ECP, stairWidthMm = 1400.0,
            supportCondition = com.civileg.app.domain.calculations.base.StairSupportCondition.SIMPLY_SUPPORTED,
            landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 20.0
        )
        assertTrue("the engine must mark this run failed", failed.calculationFailed)
        repo.saveStairDesign(1L, "x", failed)
        io.mockk.coVerify(exactly = 0) { stairDao.insertStair(any()) }
    }

    @Test
    fun `BBS builder rejects an unsupported case with an explicit message`() {
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BbsGenerator.generateStairBbs(mark = "ST1", result = unsupported(), stairWidthMm = 1200.0)
        }
        assertTrue(e.message.orEmpty().contains("not an assessed design"))
    }

    @Test
    fun `BOQ builder returns no rows for an unsupported case`() {
        assertTrue(BoqEstimator.stairRows(unsupported(), 1.2, "ST1").isEmpty())
    }

    @Test
    fun `supported single flight still builds BBS and BOQ`() {
        val ok = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        BbsGenerator.generateStairBbs(mark = "ST1", result = ok, stairWidthMm = 1200.0)
        assertTrue(BoqEstimator.stairRows(ok, 1.2, "ST1").isNotEmpty())
    }
}
