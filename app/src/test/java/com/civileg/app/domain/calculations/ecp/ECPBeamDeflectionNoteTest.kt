package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.SupportCondition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The note a user reads cites the clause and the table, never a printed page number.
 *
 * The out-of-scope branch used to print the note letter with a folio beside it. A folio is a locator for the person holding the
 * book, not for the engineer reading a result, and the app has no way to keep it correct when the print it was
 * read from changes. The clause reference is what belongs there.
 */
class ECPBeamDeflectionNoteTest {

    private fun note(span: Double, fy: Double = 420.0) = ECPBeam().checkDeflection(
        span = span,
        totalDepth = 0.5,
        reinforcementRatio = 0.01,
        supportCondition = SupportCondition.SIMPLY_SUPPORTED,
        fy = fy
    ).message

    @Test
    fun anOutOfScopeSpanNamesTheTableAndNoPage() {
        val n = note(span = 9.0)
        assertTrue("the note must name the table it refused to use", n.contains("Table 4-10"))
        assertFalse("a printed page number reached a user-facing note", n.contains("p.4-"))
        assertFalse("a printed page number reached a user-facing note", n.contains("page 4-"))
    }

    @Test
    fun anInScopeSpanNamesTheRatioAndNoPage() {
        val n = note(span = 5.0)
        assertTrue(n.contains("Table 4-10"))
        assertFalse(n.contains("p.4-"))
    }
}
