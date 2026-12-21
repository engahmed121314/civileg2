package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One place answers the maximum distribution-steel spacing on a footing, and it never borrows a number.
 *
 * ECP has a citation and therefore a number; ACI and SBC have neither in this tree, and say so instead of falling
 * back on the 450/3d/750 that traced to no clause and whose 750 was a rib clear-spacing value.
 */
class FootingDistributionSpacingTest {

    @Test
    fun `ECP carries the cited 200`() {
        val rule = FootingDistributionSpacing.of(DesignCode.ECP)
        assertTrue(rule is FootingDistributionSpacing.Rule.Known)
        assertEquals(200.0, (rule as FootingDistributionSpacing.Rule.Known).limitMm, 0.0)
        assertTrue(rule.clause.contains("6-2-1-2-6 item 4"))
        assertTrue(rule.clause.contains("printed page 6-7"))
    }

    @Test
    fun `ACI and SBC say the rule is not in hand rather than borrowing one`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val rule = FootingDistributionSpacing.of(code)
            assertTrue("$code returned a number with no citation", rule is FootingDistributionSpacing.Rule.NotInHand)
            assertTrue((rule as FootingDistributionSpacing.Rule.NotInHand).reason.contains("not in hand"))
        }
    }
}
