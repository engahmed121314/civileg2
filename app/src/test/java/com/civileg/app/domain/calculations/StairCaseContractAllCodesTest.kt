package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stair case/support contract must be honoured identically by the ECP, ACI and SBC lanes. */
class StairCaseContractAllCodesTest {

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

    @Test
    fun `straight flight status follows the declared support in every lane`() {
        for ((name, lane) in lanes) {
            assertEquals(name, StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
                lane.designStaircase(input(support = StairSupportCondition.SIMPLY_SUPPORTED)).analysisStatus)
            assertEquals(name, StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED,
                lane.designStaircase(input()).analysisStatus)
        }
    }

    @Test
    fun `no lane credits an ungrounded landing restraint`() {
        for ((name, lane) in lanes) {
            val straight = lane.designStaircase(input())
            for ((r, withLanding) in listOf(
                lane.designStaircase(input(StairType.DOG_LEG)) to false,
                lane.designStaircase(input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING)) to false,
                lane.designStaircase(input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = true)) to true
            )) {
                assertEquals(name, StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED, r.analysisStatus)
                assertEquals(name, straight.maxMoment, r.maxMoment, 1e-9)
                // ECP designs the code-minimum support top steel (Eq. 6-2 partial fixity +
                // the t>160 mm top-mesh rule); that is not a credited landing restraint.
                if (name == "ECP") assertTrue(name, r.flightTopRebar.isNotEmpty())
                else assertEquals(name, "", r.flightTopRebar)
                // ECP designs the landing slab when its dimensions are supplied; the other lanes do not yet.
                if (name == "ECP" && withLanding) assertTrue(name, r.landingRebar.isNotEmpty())
                else assertEquals(name, "", r.landingRebar)
            }
        }
    }

    @Test
    fun `declared continuity with landing dimensions is reported as not credited`() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = true))
            assertTrue(name, r.codeNotes.any { it.contains("is not used in the analysis") })
        }
    }

    @Test
    fun `open well and spiral are designed on the ECP lane and refused by the lanes that do not carry them`() {
        for (t in listOf(StairType.OPEN_WELL, StairType.SPIRAL)) {
            val ecp = lanes.getValue("ECP").designStaircase(input(t, StairSupportCondition.SIMPLY_SUPPORTED))
            assertEquals("ECP $t", StairAnalysisStatus.CASE_MODEL_IMPLEMENTED, ecp.analysisStatus)
            assertTrue("ECP $t must pass the case check",
                ecp.safetyChecks.any { it.name == "Case model support" && it.isSafe })
        }
        for ((name, lane) in lanes.filterKeys { it != "ECP" }) {
            for (t in listOf(StairType.OPEN_WELL, StairType.SPIRAL)) {
                val r = lane.designStaircase(input(t, StairSupportCondition.SIMPLY_SUPPORTED))
                assertEquals("$name $t", StairAnalysisStatus.UNSUPPORTED_CASE, r.analysisStatus)
                assertTrue("$name $t must fail the case check", r.safetyChecks.any { it.name == "Case model support" && !it.isSafe })
                assertTrue("$name $t must not be safe", !r.isSafe)
            }
        }
    }
}

class StairDeflectionTable731Test {
    private fun check(lane: StaircaseDesign, t: Double, fy: Double = 420.0) =
        lane.designStaircase(StaircaseInput(span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = t, fcu = 25.0, fy = fy))
            .safetyChecks.first { it.name.startsWith("Deflection") }

    /** The span-depth row is a real pass or fail in this lane, not a flagged row that cannot fail. */
    private fun assertSpanDepthRowDecides(lane: StaircaseDesign) {
        val r = lane.designStaircase(StaircaseInput(span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0, fcu = 25.0, fy = 420.0))
        assertTrue(r.codeNotes.any { it.contains("Deflection is not computed") })
        assertEquals(20.0, check(lane, 200.0).limit, 1e-9)
        assertEquals(20.0 / (0.4 + 360.0 / 700.0), check(lane, 200.0, 360.0).limit, 1e-9)
        // Hand value 3000/200 = 15 <= 20 passes, and the row is assessed rather than flagged.
        check(lane, 200.0).let { assertTrue(it.value <= it.limit && it.isSafe && !it.notAssessed) }
        // 3000/120 = 25 > 20 fails the same row.
        assertTrue(!check(lane, 120.0).isSafe)
    }

    @Test fun `the ACI span-depth row decides on its own limit`() = assertSpanDepthRowDecides(ACIStaircase())

    @Test fun `the SBC span-depth row decides on its own limit`() = assertSpanDepthRowDecides(SBCStaircase())
}
