package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The third state on a shear row: a check that could not run is neither a pass nor a fail, and it does not vanish.
 *
 * Two lies were available before this. Encoded as a failure, the design reads as unsafe on a row nothing judged and a
 * reader redraws a correct section. Dropped from the list, it disappears from the tally - the dangerous direction,
 * because the design then reads as having passed everything it was judged on when one of those checks never ran.
 *
 * The empty case is the same fault one step earlier: `all` over an empty list is true, so a review that produced no
 * rows read as a pass on no evidence.
 */
class BeamShearNotAssessedTest {

    /** 300 x 500, d 445, 105.6 kN, T10 two legs at 200 - the case the critical-section test uses. */
    private fun review(coverMm: Double) = BeamShearCodeReview.review(
        DesignCode.ECP, 30.0, 420.0, 300.0, 500.0, 445.0, 105.6, 10.0, 2, 200.0,
        coverMm = coverMm
    )

    @Test
    fun aRowThatCannotRunStaysInTheListWithItsReason() {
        // No cover is supplied, so the link closure cannot be formed against the section. The row used to be skipped.
        val row = review(0.0).checks.firstOrNull { it.name == "Link closure inside the section" }
        assertNotNull("the row must not vanish when it cannot run: " + review(0.0).checks.map { it.name }, row)
        assertTrue("and it must say it was not assessed: $row", row!!.notAssessed)
        assertNotNull("with the input it is missing: $row", row.reason)
        assertEquals("a row that did not run prints no comparison", "", row.numbers)
    }

    @Test
    fun aRowThatCouldNotRunCannotFailTheDesign() {
        // The other rows pass on these numbers, so a not-assessed row that counted as a failure would turn this red.
        val r = review(0.0)
        assertTrue(
            "a row nothing judged must not fail the design: " + r.checks.filterNot { it.passed }.map { it.name },
            r.numericChecksPass
        )
    }

    @Test
    fun aRowThatCouldNotRunCannotPassTheDesignOnItsOwn() {
        // The only row is one that did not run: there is no verdict to be had, and the tally must refuse rather than
        // pass on an empty field.
        val onlyNotAssessed = BeamShearCodeReview.Review(
            basis = "ECP 203",
            capacityKn = 0.0,
            checks = listOf(
                BeamShearCodeReview.Check(
                    name = "Link closure inside the section", value = 0.0, limit = Double.NaN, unit = "",
                    passed = false, clause = "", redesign = "",
                    notAssessed = true, reason = "no cover supplied"
                )
            ),
            unresolved = emptyList()
        )
        assertFalse("not-assessed rows are not verdicts: ${onlyNotAssessed.checks}", onlyNotAssessed.numericChecksPass)
    }

    @Test
    fun aReviewWithNoRowsRefusesInsteadOfPassing() {
        // `all` over an empty list is true. A design judged on nothing must not read as having passed it.
        val empty = BeamShearCodeReview.Review(
            basis = "ECP 203", capacityKn = 0.0, checks = emptyList(), unresolved = emptyList()
        )
        assertFalse("an empty review is a check that cannot fail: ${empty.checks}", empty.numericChecksPass)
    }
}
