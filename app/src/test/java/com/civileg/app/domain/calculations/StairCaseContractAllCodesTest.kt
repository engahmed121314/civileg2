package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.STAIR_CONTINUITY_REFUSAL
import com.civileg.app.domain.calculations.base.LandingSpanDirection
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
        landingThicknessMm = if (landing) 150.0 else null,
        landingSpanDirection = if (landing) LandingSpanDirection.SHORT_SIDE else null
    )

    @Test
    fun `straight flight status follows the declared support in every lane`() {
        for ((name, lane) in lanes) {
            assertEquals(name, StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
                lane.designStaircase(input(support = StairSupportCondition.SIMPLY_SUPPORTED)).analysisStatus)
            assertEquals(name, StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED,
                lane.designStaircase(input()).analysisStatus)
            // A declared continuity is refused: no lane analyses it, so no lane may design it.
            assertEquals(name, StairAnalysisStatus.UNSUPPORTED_CASE,
                lane.designStaircase(input(support = StairSupportCondition.CONTINUOUS_OVER_LANDING)).analysisStatus)
        }
    }

    /**
     * Every lane prints the slope it designed with, in the same words.
     *
     * SBC computed the angle and used it to convert the load onto the slope (factoredOnSlope) and never printed it,
     * so the SBC sheet and report carried no slope line while the ECP and ACI ones did. The assertion is the exact
     * string, digits and degree sign included: it pins the wording and the formatting together, which is what catches
     * a locale change turning the decimal point into something else on an English sheet.
     */
    @Test
    fun `every lane prints the same slope line for the same geometry`() {
        val expected = "Slope angle \u03B8 = " +
            String.format("%.1f", Math.toDegrees(kotlin.math.atan(1.8 / 3.0))) + "\u00B0"
        for ((name, lane) in lanes) {
            val slopeLines = lane.designStaircase(input()).codeNotes.filter { it.startsWith("Slope angle") }
            assertEquals(name, listOf(expected), slopeLines)
        }
    }

    @Test
    fun `no lane credits an ungrounded landing restraint`() {
        for ((name, lane) in lanes) {
            val straight = lane.designStaircase(input())
            val dogLeg = lane.designStaircase(input(StairType.DOG_LEG))
            assertEquals(name, StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED, dogLeg.analysisStatus)
            assertEquals(name, straight.maxMoment, dogLeg.maxMoment, 1e-9)
            // ECP designs the code-minimum support top steel (Eq. 6-2 partial fixity +
            // the t>160 mm top-mesh rule); that is not a credited landing restraint.
            if (name == "ECP") assertTrue(name, dogLeg.flightTopRebar.isNotEmpty())
            else assertEquals(name, "", dogLeg.flightTopRebar)
            // A declared continuity is refused rather than designed without the restraint it names,
            // and the numbers it computed are still the simply supported ones it could not issue.
            for (withLanding in listOf(false, true)) {
                val declared = lane.designStaircase(
                    input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = withLanding))
                assertEquals(name, StairAnalysisStatus.UNSUPPORTED_CASE, declared.analysisStatus)
                assertEquals(name, straight.maxMoment, declared.maxMoment, 1e-9)
                // Every lane designs the landing slab once its dimensions and the side it spans on are supplied.
                if (withLanding) assertTrue(name, declared.landingRebar.isNotEmpty())
                else assertEquals(name, "", declared.landingRebar)
            }
        }
    }

    @Test
    fun `declared continuity is refused with the missing model named`() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(StairType.DOG_LEG, StairSupportCondition.CONTINUOUS_OVER_LANDING, landing = true))
            assertEquals(name, StairAnalysisStatus.UNSUPPORTED_CASE, r.analysisStatus)
            assertTrue(name, r.codeNotes.any { it == STAIR_CONTINUITY_REFUSAL })
            val row = r.safetyChecks.single { it.name == "Case model support" }
            assertTrue(name, row.notAssessed)
            assertEquals(name, STAIR_CONTINUITY_REFUSAL, row.description)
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
