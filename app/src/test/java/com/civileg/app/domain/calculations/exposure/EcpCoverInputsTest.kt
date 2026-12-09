package com.civileg.app.domain.calculations.exposure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page designs nothing until both cover questions are answered, and it says which one is open. These cases pin the
 * decision, including its order: the class is asked first, so it is reported first.
 */
class EcpCoverInputsTest {

    @Test
    fun `no class is the first thing the page asks, whatever else is answered`() {
        val none = EcpCoverInputs.resolve(null, null, 30.0)
        assertTrue(none is CoverInputsOutcome.Missing)
        assertEquals(CoverInputMissing.ExposureClass, (none as CoverInputsOutcome.Missing).missing)

        val conditionOnly = EcpCoverInputs.resolve(null, EcpCarbonationCondition.MODERATE_HUMIDITY, 30.0)
        assertEquals(CoverInputMissing.ExposureClass, (conditionOnly as CoverInputsOutcome.Missing).missing)
    }

    @Test
    fun `a class without a condition is the second question`() {
        val outcome = EcpCoverInputs.resolve(EcpExposureClass.FIRST, null, 30.0)
        assertTrue(outcome is CoverInputsOutcome.Missing)
        assertEquals(CoverInputMissing.DurabilityCondition, (outcome as CoverInputsOutcome.Missing).missing)
    }

    @Test
    fun `both answers give the inputs the cover rule reads, with the row's own durability`() {
        val outcome = EcpCoverInputs.resolve(
            EcpExposureClass.THIRD,
            EcpCarbonationCondition.WET_AND_DRY_CYCLES,
            30.0
        )
        assertTrue(outcome is CoverInputsOutcome.Ready)
        val inputs = (outcome as CoverInputsOutcome.Ready).inputs
        assertEquals(EcpExposureClass.THIRD, inputs.exposureClass)
        assertEquals(30.0, inputs.fcuNmm2, 0.0)
        assertEquals(40.0, inputs.durability.mm, 0.0)
        assertEquals("Table 2-21", inputs.durability.governingTable)
    }
}
