package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The site page's dimension rule: length, width and depth must be greater than zero.
 *
 * [siteDimension] reads through [parseSiteNumber], and how that function treats a comma is a separate question with
 * its own test. Every input here reads the same under any rule for the comma, so this file asks only what
 * [siteDimension] adds: it refuses zero, a negative and anything that is not a number, and it keeps a positive
 * value a keyboard in either script can type.
 *
 * What this does not prove: that the page calls siteDimension everywhere it should. That is the screen's own
 * source, and it is read by the reader rather than by this test.
 */
class ProjectSiteDimensionTest {

    @Test
    fun aPositiveDimensionReadsInEitherScript() {
        assertEquals(4.0, siteDimension("4")!!, 0.0)
        assertEquals(1.5, siteDimension("1.5")!!, 0.0)
        assertEquals(4.0, siteDimension("\u0664")!!, 0.0)          // Arabic-Indic digit
        assertEquals(1.5, siteDimension("1\u066B5")!!, 0.0)        // Arabic decimal separator
    }

    @Test
    fun zeroANegativeAndNonNumbersAreRefused() {
        assertNull(siteDimension("0"))
        assertNull(siteDimension("-5"))
        assertNull(siteDimension(""))
        assertNull(siteDimension("   "))
        assertNull(siteDimension("abc"))
    }
}
