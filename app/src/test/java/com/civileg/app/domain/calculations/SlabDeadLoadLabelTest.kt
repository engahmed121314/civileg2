package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculationValidator
import com.civileg.app.domain.calculations.utils.slabSelfWeightKnM2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slab page now says what its dead-load field means: the total, the slab's own weight included, because the
 * engine designs on the figure exactly as typed and adds nothing. The page prints the derived own weight under
 * the field so the engineer can build that total.
 *
 * This is a label and a printed line, not a calculation change, so there is no design to compare here. What is
 * checkable is that the printed number is what the slab's own weight means (t x 25 kN/m3) and that the guard for
 * the new contract still fires where the contract can be broken: a typed total below the slab's own weight.
 */
class SlabDeadLoadLabelTest {

    @Test fun thePrintedOwnWeightIsThicknessTimesTwentyFive() {
        assertEquals(150.0 / 1000.0 * 25.0, slabSelfWeightKnM2(150.0), 0.0)
        assertEquals(200.0 / 1000.0 * 25.0, slabSelfWeightKnM2(200.0), 0.0)
        assertEquals(3.75, slabSelfWeightKnM2(150.0), 0.0)
    }

    @Test fun aTotalBelowTheSlabsOwnWeightIsStillWarnedAbout() {
        val own = slabSelfWeightKnM2(150.0)
        val below = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to 150.0), own - 0.1)
        assertTrue("a total below the slab's own weight has to be flagged", below.warnings.isNotEmpty())
        assertTrue(
            "the warning has to carry the comparison that failed",
            below.warnings.first().en.contains("%.2f".format(own))
        )
    }

    @Test fun aTotalAtOrAboveTheSlabsOwnWeightIsNotWarnedAbout() {
        val own = slabSelfWeightKnM2(150.0)
        val atOwn = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to 150.0), own)
        val above = CalculationValidator.inspectDeadLoadConsistency("SLAB", mapOf("thickness" to 150.0), own + 1.5)
        assertTrue("a total equal to the slab's own weight is a real total", atOwn.warnings.isEmpty())
        assertTrue("finishes on top of the slab are the normal case", above.warnings.isEmpty())
    }
}
