package com.civileg.app.domain.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UserNumberTest {
    @Test fun westernArabicIndicAndExtendedDigitsGiveTheSameNumber() {
        assertEquals(350.0, "350".parseUserDouble()!!, 0.0)
        assertEquals(350.0, "\u0663\u0665\u0660".parseUserDouble()!!, 0.0)
        assertEquals(350.0, "\u06F3\u06F5\u06F0".parseUserDouble()!!, 0.0)
    }

    @Test fun theDecimalSeparatorsAreTheDotAndTheArabicSeparator() {
        assertEquals(2.5, "2.5".parseUserDouble()!!, 0.0)
        assertEquals(2.5, "\u0662\u066B\u0665".parseUserDouble()!!, 0.0)
    }

    @Test fun aCommaGroupsThousandsInThreesAndIsNeverADecimalMark() {
        assertEquals(1500.0, "1,500".parseUserDouble()!!, 0.0)
        assertEquals(1234567.0, "1,234,567".parseUserDouble()!!, 0.0)
        assertEquals(1500.5, "1,500.5".parseUserDouble()!!, 0.0)
        assertNull("1,5".parseUserDouble())
        assertNull("1,50".parseUserDouble())
        assertNull("12,5".parseUserDouble())
    }

    @Test fun unreadableTextIsNullNeverAnotherNumber() {
        for (bad in listOf("", " ", "abc", "5d", "NaN", "Infinity", "0x10", "--5", "5 5")) {
            assertNull("'$bad' must not parse", bad.parseUserDouble())
        }
    }

    @Test fun wholeNumbersOnlyForInt() {
        assertEquals(16, "16".parseUserInt())
        assertEquals(16, "\u0661\u0666".parseUserInt())
        assertEquals(16, "16.0".parseUserInt())
        assertNull("16.5".parseUserInt())
        assertNull("99999999999".parseUserInt())
    }

    @Test fun messageNamesTheFieldAndQuotesTheValue() {
        assertEquals("Width: \"5x\" is not a number", unreadableNumberMessage("Width", " 5x "))
    }
}
