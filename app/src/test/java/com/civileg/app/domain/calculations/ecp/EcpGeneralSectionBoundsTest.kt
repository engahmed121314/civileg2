package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two bounds a general section is judged by, in one reading.
 *
 * Table 6-7's third column gives a general section a short-column limit - lambda_i 50 braced, 35 unbraced - and
 * Table 6-8's third column gives it a ceiling - lambda_u 100 braced, 70 unbraced. A classifier that reads only the
 * first judges the section against the limit that starts the slender case and never against the one that ends it, and
 * the column then has no upper bound at all.
 *
 * `checkShortColumnVsLongColumn` is where that happened: it picked its limit in a `when` of its own, printed no
 * ceiling, and compared every shape against a literal 100 that happens to be the general section's braced ceiling.
 * These tests pin both numbers per shape and the advisory that reads the ceiling.
 *
 * The function has no caller in the app today; it is pinned because it is the only remaining place a general section
 * could be judged by one bound, and a future caller must not inherit the half rule.
 */
class EcpGeneralSectionBoundsTest {

    private val fixedEnds = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    private fun classify(type: ColumnType, lengthM: Double = 6.0) =
        ECPAdvancedColumn().checkShortColumnVsLongColumn(
            unsupportedLength = lengthM,
            width = 400.0,
            depth = 400.0,
            endConditions = fixedEnds,
            columnType = type
        )

    @Test
    fun generalSectionCarriesBothThirdColumns() {
        val r = classify(ColumnType.LShaped(legWidth = 500.0, legDepth = 500.0, thickness = 300.0))
        assertEquals(50.0, r.shortColumnLimit, 0.0)      // Table 6-7, third column, braced
        assertEquals(100.0, r.maxSlendernessLimit, 0.0)  // Table 6-8, third column, braced
    }

    @Test
    fun rectangularAndCircularKeepTheirOwnPairs() {
        val rect = classify(ColumnType.Rectangular(400.0, 400.0))
        assertEquals(15.0, rect.shortColumnLimit, 0.0)
        assertEquals(30.0, rect.maxSlendernessLimit, 0.0)
        val circ = classify(ColumnType.Circular(400.0))
        assertEquals(12.0, circ.shortColumnLimit, 0.0)
        assertEquals(25.0, circ.maxSlendernessLimit, 0.0)
    }

    /** Both numbers reach the notes, so the page prints the ceiling beside the lower bound and not one of them. */
    @Test
    fun bothLimitsArePrinted() {
        val r = classify(ColumnType.TShaped(600.0, 150.0, 300.0, 500.0))
        assertTrue(r.notes.any { it.contains("λ_lim = 50") })
        assertTrue(r.notes.any { it.contains("λ_max = 100") })
        assertTrue(r.notes.any { it.contains("مقطع عام") })
    }

    /**
     * The advisory reads the ceiling, not a literal 100: at He/i = 135 a general section is above its 100 and is told
     * so, and a rectangular section at He/t = 32.5 is above its 30 and is told so, where the literal said nothing to it.
     */
    @Test
    fun aboveTheCeilingIsSaidForEachShape() {
        val general = classify(ColumnType.LShaped(legWidth = 500.0, legDepth = 500.0, thickness = 200.0), lengthM = 12.0)
        assertTrue("He/i = ${general.slendernessRatio} should be above 100", general.slendernessRatio > 100.0)
        assertTrue(general.notes.any { it.contains("above the Table 6-8 limit for this shape (100)") })

        val rect = classify(ColumnType.Rectangular(400.0, 400.0), lengthM = 20.0)
        assertTrue("He/t = ${rect.slendernessRatio} should be above 30", rect.slendernessRatio > 30.0)
        assertTrue(rect.notes.any { it.contains("above the Table 6-8 limit for this shape (30)") })
    }
}
