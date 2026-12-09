package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page offers a stair type only where that code's lane analyses it. Six of the page's fifteen
 * cells used to offer a choice and then compute nothing: ACI and SBC return UNSUPPORTED_CASE for
 * triple flight, cantilever and spiral, so the case row printed a phrase, the result was unusable,
 * the bar schedule threw and the quantities came back empty.
 *
 * This pins the two halves together: the list the page reads, and what the lanes actually do. A lane
 * that starts analysing a type, or stops, fails here rather than silently changing what the page offers.
 */
class StairTypeScopePerCodeTest {

    private val lanes: Map<DesignCode, StaircaseDesign> = mapOf(
        DesignCode.ECP to ECPStaircase(),
        DesignCode.ACI to ACIStaircase(),
        DesignCode.SBC to SBCStaircase()
    )

    private fun input(type: StairType) = StaircaseInput(
        stairType = type, span = 3.0, totalRise = 1.8, stairWidth = 1.2,
        waistThickness = 200.0, fcu = 25.0, fy = 400.0,
        supportCondition = StairSupportCondition.UNSPECIFIED
    )

    private val expected: Map<DesignCode, Set<StairType>> = mapOf(
        DesignCode.ECP to StairType.values().toSet(),
        DesignCode.ACI to setOf(StairType.STRAIGHT, StairType.DOG_LEG),
        DesignCode.SBC to setOf(StairType.STRAIGHT, StairType.DOG_LEG)
    )

    @Test
    fun `the offered types are the types each lane analyses`() {
        for (code in DesignCode.values()) {
            assertEquals("$code: the offered list", expected.getValue(code),
                StairType.analysedBy(code).toSet())
        }
    }

    @Test
    fun `every cell of the page agrees with its lane`() {
        for (code in DesignCode.values()) {
            val lane = lanes.getValue(code)
            for (type in StairType.values()) {
                val status = lane.designStaircase(input(type)).analysisStatus
                val analysed = status != StairAnalysisStatus.UNSUPPORTED_CASE
                assertEquals(
                    "$code / ${type.displayName}: offered=${type in expected.getValue(code)}, analysed=$analysed, status=$status",
                    type in expected.getValue(code), analysed
                )
            }
        }
    }

    @Test
    fun `a type the lane does not carry says so in its own reason`() {
        val res = lanes.getValue(DesignCode.ACI).designStaircase(input(StairType.CANTILEVER))
        assertEquals(StairAnalysisStatus.UNSUPPORTED_CASE, res.analysisStatus)
        val row = res.safetyChecks.single { it.name == "Case model support" }
        assertTrue("the reason must name the type, was: ${row.description}", row.description.contains("CANTILEVER"))
    }
}
