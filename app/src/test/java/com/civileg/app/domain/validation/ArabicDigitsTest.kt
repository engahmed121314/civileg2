package com.civileg.app.domain.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The rules of [ArabicDigits], each asserted on the value a person's input produces.
 *
 * The matrix comes from a read of the five hand-written converters that preceded this object; the case
 * names say which disagreement each one pins. Values, not text, because the text was never what broke:
 * three of the five read "1,250" as 1.25 and printed a number instead of an error.
 */
class ArabicDigitsTest {

    private fun value(raw: String) = ArabicDigits.toDoubleOrNull(raw)

    // ---- 1. a separator is never a decimal point ----

    @Test
    fun `a single comma is not a decimal mark`() {
        assertNull("2,5 is not 2.5 and not 25: it is a malformed grouping", value("2,5"))
    }

    @Test
    fun `the Arabic comma is refused rather than read as a decimal`() {
        assertNull(value("2\u060C5"))
    }

    @Test
    fun `the Arabic comma inside a grouping is refused`() {
        assertNull(value("1\u060C250"))
    }

    // ---- 2. a well-formed grouping is stripped; anything else is refused ----

    @Test
    fun `ascii thousands grouping is stripped`() {
        assertEquals(1250.0, value("1,250")!!, 0.0)
        assertEquals(12345678.0, value("12,345,678")!!, 0.0)
    }

    @Test
    fun `arabic thousands separator is stripped`() {
        assertEquals(1250.0, value("1\u066C250")!!, 0.0)
    }

    @Test
    fun `grouping with a decimal part is stripped`() {
        assertEquals(1250.5, value("1,250.5")!!, 0.0)
        assertEquals(1250.5, value("1\u066C250\u066B5")!!, 0.0)
    }

    @Test
    fun `malformed grouping is refused`() {
        assertNull("two digits after the separator", value("1,25"))
        assertNull("four digits in the first group", value("1234,567"))
        assertNull("a short later group", value("12,345,67"))
        assertNull("a separator after the decimal point", value("1.250,5"))
    }

    // ---- 3. the typographic minus a phone keyboard produces ----

    @Test
    fun `U+2212 becomes an ascii minus`() {
        assertEquals(-3.0, value("\u22123")!!, 0.0)
        assertEquals(-1250.5, value("\u22121,250.5")!!, 0.0)
    }

    @Test
    fun `a minus inside the number is refused`() {
        assertNull(value("3-5"))
    }

    // ---- 4. leading zeros and both decimal forms ----

    @Test
    fun `leading zeros are dropped`() {
        assertEquals(5.0, value("05")!!, 0.0)
        assertEquals(5.0, value("\u0660\u0665")!!, 0.0)
        assertEquals(0.0, value("00")!!, 0.0)
    }

    @Test
    fun `both decimal separators are accepted`() {
        assertEquals(3.5, value("3.5")!!, 0.0)
        assertEquals(3.5, value("3\u066B5")!!, 0.0)
        assertEquals(3.5, value("\u0663\u066B\u0665")!!, 0.0)
        assertEquals(3.5, value("\u0663.\u0665")!!, 0.0)
    }

    @Test
    fun `a bare decimal point reads as zero point something`() {
        assertEquals(0.5, value(".5")!!, 0.0)
        assertNull(value("."))
    }

    // ---- the exponent FormValidator already accepted ----

    @Test
    fun `an exponent survives`() {
        assertEquals(1000.0, value("1e3")!!, 0.0)
        assertEquals(1250000.0, value("1,250e3")!!, 0.0)
        assertNull(value("1e"))
        assertNull(value("1ex"))
    }

    // ---- the text view the two screens use ----

    @Test
    fun `canonical text carries no separator and one decimal point`() {
        assertEquals("1250", ArabicDigits.canonicalNumber("1\u066C250"))
        assertEquals("-3.5", ArabicDigits.canonicalNumber("\u2212\u0663\u066B\u0665"))
        assertEquals("5", ArabicDigits.canonicalNumber("05"))
        assertNull(ArabicDigits.canonicalNumber("  "))
        assertNull(ArabicDigits.canonicalNumber("abc"))
    }
}
