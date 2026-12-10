package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The grade every page opens with.
 *
 * Ten fy defaults used to be "360", a grade ECP 203 Table 4-1 does not print: the field said 360 while the design
 * ran on the 400 row, so the steel came out less than 360 requires. They are 400 now, a printed grade, and this test
 * pins the two facts that make that a default rather than a different guess: 400 is printed, 360 is not, and the
 * limit a page will read for 400 is the printed 400 row.
 *
 * What this does not prove: that each screen still passes its own default. That needs a test per page that opens it
 * untouched and designs, and those live with the UI suite.
 */
class PageDefaultSteelGradeTest {

    @Test fun `the default every page opens with is a printed grade`() {
        assertTrue("400 must be one of the seven grades Table 4-1 prints", ECP2025FlexureLimits.isPrinted(400.0))
        assertEquals(0.189 / 1.5, ECP2025FlexureLimits.kMax(400.0), 1e-12)
    }

    @Test fun `the grade the app used to default to is not printed`() {
        assertFalse("360 is not a printed grade and must not come back as a default", ECP2025FlexureLimits.isPrinted(360.0))
        assertFalse(ECP2025FlexureLimits.isPrinted(280.0))
        assertFalse(ECP2025FlexureLimits.isPrinted(520.0))
    }

    @Test fun `the printed grades are the seven of Table 4-1 and nothing else`() {
        assertEquals(listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0), ECP2025FlexureLimits.PRINTED_GRADES)
        for (fy in ECP2025FlexureLimits.PRINTED_GRADES) assertTrue("$fy is printed", ECP2025FlexureLimits.isPrinted(fy))
    }
}
