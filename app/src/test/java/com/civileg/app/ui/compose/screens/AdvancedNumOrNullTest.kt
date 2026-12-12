package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The optional-input reader on the advanced design page. Before this test, numOrNull checked for an empty field and
 * then called num, which throws on anything it cannot read: an optional field with "abc" in it aborted the whole
 * design with "Invalid number for this input". The four cases below are the contract the page needs.
 */
class AdvancedNumOrNullTest {
    @Test fun anEmptyFieldIsNoValue() {
        assertNull("".numOrNull())
        assertNull("   ".numOrNull())
    }

    @Test fun aNumberIsReadAsTyped() {
        assertEquals(12.5, "12.5".numOrNull()!!, 0.0)
        assertEquals(-3.0, "-3".numOrNull()!!, 0.0)
    }

    @Test fun aDecimalCommaIsADecimalPoint() {
        assertEquals(1.5, "1,5".numOrNull()!!, 0.0)
    }

    @Test fun textThatIsNotANumberIsNoValueAndNotAFailure() {
        assertNull("abc".numOrNull())
        assertNull("1.2.3".numOrNull())
        assertNull("2.5f".numOrNull())
        assertNull("NaN".numOrNull())
    }
}
