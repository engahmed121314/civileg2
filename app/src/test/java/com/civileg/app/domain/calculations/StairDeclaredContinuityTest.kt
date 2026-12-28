package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL
import com.civileg.app.domain.calculations.base.STAIR_STEP_SUPPORT_CONTRADICTION
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.StaircaseResult
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A declared CONTINUOUS_OVER_LANDING is either analysed as continuous or refused. A simply
 * supported flight presented beside the declared continuity is not a design of that continuity:
 * the hogging moment at the landing is never computed, so the top steel it needs is never designed.
 */
class StairDeclaredContinuityTest {

    private val lanes: Map<String, StaircaseDesign> = mapOf(
        "ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase()
    )

    private fun input(
        type: StairType = StairType.STRAIGHT,
        support: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
        landing: Boolean = false
    ) = StaircaseInput(
        stairType = type, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
        fcu = 25.0, fy = 400.0, supportCondition = support,
        landingLengthMm = if (landing) 1200.0 else null,
        landingWidthMm = if (landing) 1200.0 else null,
        landingThicknessMm = if (landing) 150.0 else null
    )

    private fun caseModelRow(r: StaircaseResult) = r.safetyChecks.single { it.name == "Case model support" }

    private fun assertRefused(lane: String, r: StaircaseResult, where_: String) {
        assertEquals("$lane $where_", StairAnalysisStatus.UNSUPPORTED_CASE, r.analysisStatus)
        assertFalse("$lane $where_: a refused case is not a safe design", r.isSafe)
        val row = caseModelRow(r)
        assertTrue("$lane $where_: the case row did not run", row.notAssessed)
        assertFalse("$lane $where_: the case row passed", row.isSafe)
        assertEquals("$lane $where_", STAIR_CONTINUITY_REFUSAL, row.description)
        assertFalse("$lane $where_: the row still claims an implemented model",
            row.description.contains("Implemented analysis model"))
        assertTrue("$lane $where_: the note does not carry the refusal",
            r.codeNotes.any { it == STAIR_CONTINUITY_REFUSAL })
        // The refusal has to say what the engineer still owes: neither model on the page gives the
        // landing top steel, so the landing's top reinforcement is a separate design.
        assertTrue("$lane $where_: the refusal does not send the landing top steel to a separate design",
            row.description.contains("landing's top reinforcement must be designed separately"))
    }

    @Test
    fun `a declared continuous flight is refused in every lane instead of designed simply supported`() {
        for ((lane, engine) in lanes) {
            for (withLanding in listOf(false, true)) {
                assertRefused(lane, engine.designStaircase(
                    input(StairType.STRAIGHT, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = withLanding)
                ), "straight landing=$withLanding")
            }
        }
    }

    @Test
    fun `a declared continuous double flight is refused with or without landing dimensions`() {
        for ((lane, engine) in lanes) {
            for (withLanding in listOf(false, true)) {
                assertRefused(lane, engine.designStaircase(
                    input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = withLanding)
                ), "dog-leg landing=$withLanding")
            }
        }
    }

    @Test
    fun `the ECP open well declared continuous is refused, not designed per flight simply supported`() {
        assertRefused("ECP", ECPStaircase().designStaircase(
            input(StairType.THREE_FLIGHT, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = true)
        ), "open well")
    }

    @Test
    fun `the declared support the lane does analyse keeps its implemented status`() {
        for ((lane, engine) in lanes) {
            val r = engine.designStaircase(input(StairType.STRAIGHT, StairSupportCondition.SIMPLY_SUPPORTED))
            assertEquals(lane, StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, r.analysisStatus)
            assertTrue("$lane", caseModelRow(r).isSafe)
            assertFalse("$lane", caseModelRow(r).notAssessed)
        }
    }

    @Test
    fun `a row that did not run carries the engine's reason, not a claim that the model ran`() {
        for ((lane, engine) in lanes) {
            val row = caseModelRow(engine.designStaircase(input(StairType.STRAIGHT, StairSupportCondition.UNSPECIFIED)))
            assertTrue("$lane", row.notAssessed)
            assertFalse("$lane: the row still claims a model ran: ${row.description}",
                row.description.contains("Implemented analysis model") ||
                    row.description.contains("Analysis model available"))
            assertTrue("$lane: the reason does not say what was analysed: ${row.description}",
                row.description.contains("simply supported"))
        }
    }

    @Test
    fun `a support condition declared on a step model is refused, never read as part of the design`() {
        // The step models take no support condition: the step is fixed at the wall, spine or central
        // column. A declaration that arrives with one is not quietly dropped - the old behaviour
        // designed the step and printed the declaration beside it, which reads as a basis it never was.
        for ((lane, engine) in lanes) {
            for (type in listOf(StairType.CANTILEVER, StairType.SPIRAL)) {
                val undeclared = engine.designStaircase(input(type, StairSupportCondition.UNSPECIFIED))
                assertEquals("$lane $type", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, undeclared.analysisStatus)
                assertTrue("$lane $type must pass the case check", caseModelRow(undeclared).isSafe)
                for (support in listOf(StairSupportCondition.SIMPLY_SUPPORTED,
                        StairSupportCondition.CONTINUOUS_OVER_LANDING)) {
                    val r = engine.designStaircase(input(type, support))
                    assertEquals("$lane $type $support", StairAnalysisStatus.UNSUPPORTED_CASE, r.analysisStatus)
                    val row = caseModelRow(r)
                    assertTrue("$lane $type $support: the case row did not run", row.notAssessed)
                    assertEquals("$lane $type $support", STAIR_STEP_SUPPORT_CONTRADICTION, row.description)
                    assertTrue("$lane $type $support: the note does not carry the refusal",
                        r.codeNotes.any { it == STAIR_STEP_SUPPORT_CONTRADICTION })
                    // The refusal is a refusal, not a design with a warning beside it.
                    assertFalse("$lane $type $support: a refused case is not a safe design", r.isSafe)
                }
            }
        }
    }

    @Test
    fun `no support condition declared still takes the conservative simply supported flight`() {
        for ((lane, engine) in lanes) {
            val r = engine.designStaircase(input(StairType.STRAIGHT, StairSupportCondition.UNSPECIFIED))
            assertEquals(lane, StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED, r.analysisStatus)
        }
    }

    @Test
    fun `the refusal carries the same simply supported numbers it would not issue`() {
        // The refused run still computes wL²/8 internally, and the declared continuity must not
        // have been credited: the flight moment equals the simply-supported one, which is exactly
        // why the design cannot be issued under the declared condition.
        for ((lane, engine) in lanes) {
            val continuous = engine.designStaircase(
                input(StairType.STRAIGHT, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = true))
            val simply = engine.designStaircase(input(StairType.STRAIGHT, StairSupportCondition.SIMPLY_SUPPORTED))
            assertEquals(lane, simply.maxMoment, continuous.maxMoment, 1e-9)
        }
    }
}
