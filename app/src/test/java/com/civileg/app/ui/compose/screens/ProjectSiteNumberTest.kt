package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The site page reads its typed numbers with the app's one parser. These tests pin the two cells where it
 * used to disagree with every other page: a grouped thousand read as a decimal, and a lone comma guessed at.
 * A test that only checked "12٫5 becomes 12.5" would have passed on the buggy code, so each case below is a
 * value the old implementation got wrong rather than a value it happened to get right.
 */
class ProjectSiteNumberTest {

    @Test
    fun aGroupedThousandIsNotADecimal() {
        // The page used to rewrite every comma to a dot, so 1,500 m became 1.5 m and the excavation volume
        // with it. Grouping in threes is a thousand here as everywhere else in the app.
        assertEquals(1500.0, parseSiteNumber("1,500")!!, 0.0)
        assertEquals(1500.0, parseSiteNumber("1\u066C500")!!, 0.0)
        assertEquals(1234567.0, parseSiteNumber("1,234,567")!!, 0.0)
    }

    @Test
    fun anAmbiguousCommaIsRefusedNotGuessed() {
        // "1,5" is a decimal comma on some keyboards and a typo on others. The page refuses it, as every
        // other page does, instead of choosing 1.5 for the engineer and saying nothing.
        assertNull(parseSiteNumber("1,5"))
        assertNull(parseSiteNumber("1,50"))
        assertNull(parseSiteNumber("12,5"))
        assertNull(parseSiteNumber("1,500,50"))
    }

    @Test
    fun theArabicSeparatorsStillReadAsThemselves() {
        assertEquals(1.5, parseSiteNumber("1\u066B5")!!, 0.0)
        assertEquals(1500.0, parseSiteNumber("1\u060C500")!!, 0.0)
        assertEquals(12.5, parseSiteNumber("12.5")!!, 0.0)
        assertEquals(12.5, parseSiteNumber("\u0661\u0662\u066B\u0665")!!, 0.0)
    }

    @Test
    fun unreadableTextIsNullNeverZero() {
        assertNull(parseSiteNumber(""))
        assertNull(parseSiteNumber("   "))
        assertNull(parseSiteNumber("abc"))
        assertNull(parseSiteNumber("1 500"))
        // Not this patch's business, and pinned so it is visible rather than discovered: a negative length
        // parses here. The depth field refuses it later (d <= 0), the length and width fields do not.
        assertEquals(-5.0, parseSiteNumber("-5")!!, 0.0)
    }
}
