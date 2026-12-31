package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parse a page reads a field with. Its whole job is to refuse to invent a number, so these assertions are about
 * what it does NOT return.
 */
class FieldNumberTest {

    @Test
    fun aBlankFieldIsNothing() {
        assertNull("an empty field must not become a number", FieldNumber.orNull(""))
        assertNull(FieldNumber.orNull("   "))
        assertNull(FieldNumber.orNull(null))
        assertTrue(FieldNumber.isBlank("  "))
    }

    @Test
    fun aNumberTheEngineerTypedComesBackUnchanged() {
        assertEquals(20.0, FieldNumber.orNull("20")!!, 1e-9)
        assertEquals(7.5, FieldNumber.orNull(" 7.5 ")!!, 1e-9)
        assertEquals(-3.0, FieldNumber.orNull("-3")!!, 1e-9)
    }

    @Test
    fun aZeroIsANumberAndNotAnEmptyField() {
        // The guard refuses a non-positive value by name; this parse must not report a filled field as empty.
        assertEquals(0.0, FieldNumber.orNull("0")!!, 1e-9)
    }

    @Test
    fun textThatIsNotANumberIsNothing() {
        assertNull(FieldNumber.orNull("abc"))
        assertNull(FieldNumber.orNull("12 mm"))
        assertNull(FieldNumber.orNull("1,5"))
    }

    @Test
    fun anInfiniteOrNanValueIsNothing() {
        assertNull("1e999 overflows to infinity", FieldNumber.orNull("1e999"))
        assertNull(FieldNumber.orNull("NaN"))
    }

    @Test
    fun aCountIsWholeOrNothing() {
        assertEquals(3, FieldNumber.intOrNull("3"))
        assertNull(FieldNumber.intOrNull("3.5"))
        assertNull(FieldNumber.intOrNull(""))
    }
}
