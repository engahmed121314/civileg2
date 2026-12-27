package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.StairResultGate
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unsupported stair cases must never be offered as a usable design by any consumer.
 *
 * After the statics refactor every lane designs all five stair types (single flight, double flight,
 * three-flight, cantilever, spiral) on the statics they share: the type changes geometry, load path
 * and detailing, the code changes the resistance and the limits. What is still refused is a declared
 * support condition no lane analyses - a declared continuity on a flight, and any declared condition
 * on a step model.
 */
class StairUnsupportedGateTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        type: CalculatorEngine.StairType,
        code: DesignCode = DesignCode.ECP,
        support: StairSupportCondition = StairSupportCondition.UNSPECIFIED
    ) = engine.designStaircase(
        type = type, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
        code = code, supportCondition = support
    )

    @Test
    fun `every lane designs the cases it used to refuse`() {
        // ACI and SBC refused the three-flight, cantilever and spiral cases because the case was routed
        // per code. The statics is the same in every code; each lane now keeps only its own resistance,
        // limits and detailing.
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            for (t in listOf(CalculatorEngine.StairType.CANTILEVER, CalculatorEngine.StairType.SPIRAL)) {
                val res = design(t, code)
                assertEquals("$code $t", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, res.analysisStatus)
                assertTrue("$code $t must be usable", StairResultGate.isDesignUsable(res))
                assertTrue("$code $t must carry a design, not a refusal", res.concreteVolume > 0.0)
            }
            // A three-flight with no support chosen takes the conservative flight, the same rule a single
            // flight with no support chosen follows: a design, with the restraint it does not credit named
            // in its status. Declaring the support makes it an implemented model.
            val undeclared = design(CalculatorEngine.StairType.TRIPLE_FLIGHT, code)
            assertEquals("$code three-flight undeclared",
                StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED, undeclared.analysisStatus)
            assertTrue("$code three-flight undeclared stays usable", StairResultGate.isDesignUsable(undeclared))
            assertEquals("$code three-flight declared", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
                design(CalculatorEngine.StairType.TRIPLE_FLIGHT, code, StairSupportCondition.SIMPLY_SUPPORTED).analysisStatus)
        }
    }

    @Test
    fun `a support condition declared on a step model is refused by every lane`() {
        // The refusal that is left: a step model takes no support condition, so a declared one is refused
        // rather than designed with the declaration unread. The gate must block it on every lane.
        for (code in DesignCode.entries) {
            for (t in listOf(CalculatorEngine.StairType.CANTILEVER, CalculatorEngine.StairType.SPIRAL)) {
                val res = design(t, code, StairSupportCondition.CONTINUOUS_OVER_LANDING)
                assertEquals("$code $t", StairAnalysisStatus.UNSUPPORTED_CASE, res.analysisStatus)
                assertFalse("$code $t must not be usable", StairResultGate.isDesignUsable(res.analysisStatus))
                assertFalse("$code $t must never claim code acceptance", res.codeAcceptanceComplete)
            }
        }
    }

    @Test
    fun `the ECP lane designs the cantilever and spiral step models`() {
        for (t in listOf(CalculatorEngine.StairType.CANTILEVER, CalculatorEngine.StairType.SPIRAL)) {
            val res = design(t)
            assertEquals("$t must report CASE_MODEL_IMPLEMENTED", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, res.analysisStatus)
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
            code = DesignCode.ECP
        )
        CalculationValidator.validateStair(res)
        com.civileg.app.ui.compose.components.drawings.stairDrawingSummary(res)
        com.civileg.app.domain.calculations.utils.StairFlightGeometry.from(res.span, res.riser, res.tread)
        // The ECP lane designs this case, so the consumers run on a real result rather than on a refusal.
        assertTrue(StairResultGate.isDesignUsable(res))
    }

    /**
     * A case every lane still refuses: a support condition declared on a step model. The fixture used to
     * be an ACI cantilever, which the statics refactor made a supported case - a gate whose fixture became
     * supported is a gate that scans nothing, so the fixture moves to the refusal that is left.
     */
    private fun unsupported() = engine.designStaircase(
        type = CalculatorEngine.StairType.CANTILEVER, span = 4.0, riser = 150.0, tread = 300.0,
        deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
        code = DesignCode.ECP,
        supportCondition = com.civileg.app.domain.calculations.base.StairSupportCondition.CONTINUOUS_OVER_LANDING
    )

    /**
     * The fixture must be a refusal, not a thrown run: the gates below are meant to block a case that was
     * analysed and refused, and they would pass for the wrong reason over a calculation that failed on
     * its own account.
     */
    @Test
    fun `the refused fixture is a refusal, not a failed run`() {
        val res = unsupported()
        assertEquals(StairAnalysisStatus.UNSUPPORTED_CASE, res.analysisStatus)
        assertFalse("a refusal is not a calculation failure", res.calculationFailed)
        assertFalse(StairResultGate.isDesignUsable(res))
    }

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
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
            code = DesignCode.ECP, stairWidthMm = 1400.0,
            supportCondition = com.civileg.app.domain.calculations.base.StairSupportCondition.SIMPLY_SUPPORTED,
            landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 20.0,
            landingSpanDirection = LandingSpanDirection.SHORT_SIDE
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
    fun `save never reaches the repository for an unsupported case`() {
        val repo = mockk<com.civileg.app.db.DesignRepository>(relaxed = true)
        val vm = com.civileg.app.viewmodel.StairViewModel(repo, engine)
        vm.saveStair(1L, "x", unsupported())
        io.mockk.coVerify(exactly = 0) { repo.saveStairDesign(any(), any(), any()) }
    }

    @Test
    fun `supported single flight still builds BBS and BOQ`() {
        val ok = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 4.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = 360.0,
            code = DesignCode.ECP
        )
        BbsGenerator.generateStairBbs(mark = "ST1", result = ok, stairWidthMm = 1200.0)
        assertTrue(BoqEstimator.stairRows(ok, 1.2, "ST1").isNotEmpty())
    }
}
