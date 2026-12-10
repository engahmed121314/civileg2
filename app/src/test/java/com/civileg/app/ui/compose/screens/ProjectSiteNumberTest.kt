package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The site page's two number rules: what a typed field reads as, and what counts as a dimension.
 *
 * [parseSiteNumber] is the reading rule and is deliberately permissive about the characters an Arabic keyboard
 * produces - Arabic-Indic digits, the Arabic decimal separator, the Arabic comma and the Latin comma all reach it -
 * and deliberately indifferent to sign, because -5 is a number. [siteDimension] is the rule the page applies to
 * length, width and depth, and it is the one that refuses a value the drawing could not use.
 *
 * What this does not prove: that the page calls siteDimension everywhere it should. That is the screen's own
 * source, and it is read by the reader rather than by this test.
 */
class ProjectSiteNumberTest {

    @Test
    fun theParserReadsEveryDigitAndSeparatorAnArabicKeyboardProduces() {
        assertEquals(4.0, parseSiteNumber("4")!!, 0.0)
        assertEquals(4.0, parseSiteNumber("٤")!!, 0.0)                       // Arabic-Indic digit
        assertEquals(4.0, parseSiteNumber("۴")!!, 0.0)                       // Eastern Arabic-Indic digit
        assertEquals(1.5, parseSiteNumber("1٫5")!!, 0.0)                     // Arabic decimal separator
        assertEquals(1.5, parseSiteNumber("1,5")!!, 0.0)                     // comma as the separator
        assertEquals(1500.0, parseSiteNumber("1,500")!!, 0.0)                // thousands group
        assertEquals(1500.0, parseSiteNumber("1٬500")!!, 0.0)                // Arabic thousands separator
    }

    @Test
    fun theParserRefusesWhatIsNotANumber() {
        assertNull(parseSiteNumber("   "))
        assertNull(parseSiteNumber("abc"))
        assertNull(parseSiteNumber("1 500"))
        // Not this patch's business, and pinned so it is visible rather than discovered: a negative length
        // parses here. What refuses it is siteDimension, the one rule all three site dimensions read through.
        assertEquals(-5.0, parseSiteNumber("-5")!!, 0.0)
    }

    @Test
    fun aSiteDimensionMustBeGreaterThanZero() {
        assertEquals(4.0, siteDimension("4")!!, 0.0)
        assertEquals(1.5, siteDimension("1٫5")!!, 0.0)
        assertEquals(1500.0, siteDimension("1,500")!!, 0.0)
        assertNull(siteDimension("0"))
        assertNull(siteDimension("-5"))
        assertNull(siteDimension(""))
        assertNull(siteDimension("abc"))
    }
}
