package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "Case model support" row of a stair carries a reason that says what is true of this design, in every lane.
 * Input: a straight flight, 3.0 m span, support UNSPECIFIED: the engine analyses it simply supported (a fallback), so the row did not run as
 * a matching model. With SIMPLY_SUPPORTED declared the matching model runs and the row has nothing to explain.
 */
class StairCaseModelRowReasonTest {
    private val lanes: Map<String, StaircaseDesign> = mapOf("ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase())

    private fun input(support: StairSupportCondition) = StaircaseInput(
        stairType = StairType.STRAIGHT, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
        fcu = 25.0, fy = 400.0, supportCondition = support
    )

    @Test
    fun unspecifiedSupportRowSaysWhatIsTrueWithoutTheBannedLabel() {
        for ((name, lane) in lanes) {
            val row = lane.designStaircase(input(StairSupportCondition.UNSPECIFIED)).safetyChecks.first { it.name == "Case model support" }
            assertTrue("row: Case model support, $name, fallback model did not run as the declared case", row.notAssessed)
            assertTrue("row: Case model support, $name, names the declared support", row.description.contains("The declared support is not used in the analysis"))
            assertFalse("row: Case model support, $name, reason is a fact, not the banned label", row.description.contains("not assessed", ignoreCase = true))
        }
    }

    @Test
    fun matchingModelRowIsNotFlagged() {
        for ((name, lane) in lanes) {
            val row = lane.designStaircase(input(StairSupportCondition.SIMPLY_SUPPORTED)).safetyChecks.first { it.name == "Case model support" }
            assertFalse("row: Case model support, $name, matching model ran", row.notAssessed)
        }
    }
}
