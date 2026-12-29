package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The bar selection is as tight as the lane's own spacing clause and no tighter.
 *
 * It used to floor the count at five bars whatever the requirement - the count was clamped, not a rule - so a
 * lightly loaded landing was billed five bars where the clause allowed three. The floor is now the lane's
 * spacing cap expressed as a count: min(3h, 450) on ACI and SBC, 200 on ECP where §6-2-1-2-3 item 4 caps the
 * main-bar spacing in the moment zones.
 *
 * The assertions are contracts: what was selected covers the lane's own required area and does not exceed it
 * by more than the cap forces, the printed spacing sits inside the lane's cap, and the count is the one the
 * cap allows rather than a fixed number. No expected bar string is transcribed.
 */
class StairBarSelectionSpacingTest {

    private fun landingInput(fy: Double) = StaircaseInput(
        stairType = StairType.DOG_LEG, span = 3.0, totalRise = 1.65, stairWidth = 1.2,
        waistThickness = 150.0, fcu = 25.0, fy = fy, deadLoad = 5.0, liveLoad = 3.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
        landingLengthMm = 1500.0, landingWidthMm = 1200.0, landingThicknessMm = 150.0,
        landingSpanDirection = LandingSpanDirection.SHORT_SIDE
    )

    private fun area(label: String): Double {
        val count = label.substringBefore(" ").toInt()
        val dia = label.substringAfter("Ø").substringBefore(" ").toDouble()
        return count * PI * dia * dia / 4.0
    }

    private fun count(label: String) = label.substringBefore(" ").toInt()

    private fun spacing(label: String) = label.substringAfter("@ ").substringBefore(" mm").toDouble()

    private fun design(code: String, fy: Double) = when (code) {
        "ACI" -> ACIStaircase().designStaircase(landingInput(fy))
        "SBC" -> SBCStaircase().designStaircase(landingInput(fy))
        else -> ECPStaircase().designStaircase(landingInput(fy))
    }

    /**
     * The landing's required area, read from the lane's own row. The lanes print the pair in opposite order:
     * ACI and SBC put the required area in `value` (As,required against As,provided), ECP's landing flexure row
     * carries K and its minimum-steel row carries the area in `limit`.
     */
    private fun landingRequired(code: String, fy: Double): Double {
        val r = design(code, fy)
        return if (code == "ECP") {
            r.safetyChecks.first { it.unit == "mm²/m" && it.name.contains("Minimum main steel") }.limit
        } else {
            r.safetyChecks.first { it.name.startsWith("Landing flexure") }.value
        }
    }

    @Test
    fun theCountIsWhatTheLanesSpacingCapAllows() {
        // ACI and SBC: the cap is min(3h, 450) = 450 mm on a 150 mm slab, so three bars per metre is legal and
        // the old five-bar floor is what this asserts the selection no longer applies.
        for (code in listOf("ACI", "SBC")) {
            val r = design(code, 420.0)
            val label = r.landingRebar
            val required = landingRequired(code, 420.0)
            assertTrue("$code: the five-bar floor is gone ($label for $required mm²/m)", count(label) < 5)
            assertTrue("$code: the printed spacing respects 3h = 450 mm ($label)", spacing(label) <= 450.0)
            assertTrue("$code: what was selected covers the requirement ($label)", area(label) >= required - 1e-6)
            assertTrue("$code: and not by more than half ($label = ${area(label)} vs $required)",
                area(label) <= required * 1.5)
        }
        // ECP: the 200 mm cap keeps the count at five or more, so the selection stays where it was.
        val ecp = design("ECP", 360.0)
        val required = landingRequired("ECP", 360.0)
        assertTrue("ECP: the item 4 cap keeps at least five bars (${ecp.landingRebar})", count(ecp.landingRebar) >= 5)
        assertTrue("ECP: the printed spacing respects 200 mm (${ecp.landingRebar})", spacing(ecp.landingRebar) <= 200.0)
        assertTrue("ECP: what was selected covers the requirement (${ecp.landingRebar})",
            area(ecp.landingRebar) >= required - 1e-6)
        assertTrue("ECP: and stays within what the 200 mm cap forces (${ecp.landingRebar} = ${area(ecp.landingRebar)} vs $required)",
            area(ecp.landingRebar) <= required * 2.0)
    }

    @Test
    fun theFlightSteelMovesWithTheLanding() {
        val r = design("ACI", 420.0)
        assertTrue("the flight main steel takes the same selection (${r.mainRebar})", count(r.mainRebar) < 5)
        assertTrue("and the printed flight spacing respects the same cap (${r.mainRebar})", spacing(r.mainRebar) <= 450.0)
    }
}
