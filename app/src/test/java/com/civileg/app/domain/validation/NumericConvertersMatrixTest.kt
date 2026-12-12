package com.civileg.app.domain.validation

import com.civileg.app.ui.compose.components.normalizeNumericInput
import com.civileg.app.ui.compose.screens.normalizeNumericText
import com.civileg.app.ui.compose.screens.parseSiteNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The table that decided this row, as a test.
 *
 * Five converters were read and compared before any of them changed; four of them now delegate to
 * [ArabicDigits] and the fifth, the PDF reporter's private renderer, was left alone on purpose: it prints
 * digits rather than parsing input, so an input rule has nothing to say to it.
 *
 * Every case asserts the VALUE the input produces, because the text was never what broke. Three of the
 * five used to read "1,250" as 1.25 and hand back a number instead of an error, and that is the case this
 * matrix exists to keep dead.
 */
class NumericConvertersMatrixTest {

    /** The inputs the comparison used: both decimal forms, both minus forms, both groupings, a leading zero. */
    private val inputs = listOf(
        "\u0663\u066B\u0665",          // ٣٫٥  Arabic-Indic digits with the Arabic decimal separator
        "\u0663.\u0665",               // ٣.٥  Arabic-Indic digits with a dot
        "-\u0663",                     // -٣   ASCII minus
        "\u2212\u0663",                // −٣   U+2212, what a phone keyboard can produce
        "\u0661\u066C\u0662\u0665\u0660", // ١٬٢٥٠ Arabic thousands separator
        "1,250",                       // ASCII grouping
        "\u0660\u0665",                // ٠٥   leading zero
        "1\u060C250"                   // Arabic comma: a punctuation mark, not a separator
    )

    @Test
    fun `the text converters agree with the rule set`() {
        assertEquals("3.5", normalizeNumericInput(inputs[0]))
        assertEquals("3.5", normalizeNumericInput(inputs[1]))
        assertEquals("-3", normalizeNumericInput(inputs[2]))
        assertEquals("-3", normalizeNumericInput(inputs[3]))
        assertEquals("1250", normalizeNumericInput(inputs[4]))
        assertEquals("1250", normalizeNumericInput(inputs[5]))
        assertEquals("5", normalizeNumericInput(inputs[6]))
        assertEquals("the Arabic comma is refused, so the text comes back as typed", "1\u060C250", normalizeNumericInput(inputs[7]))

        assertEquals("3.5", normalizeNumericText(inputs[0]))
        assertEquals("3.5", normalizeNumericText(inputs[1]))
        assertEquals("-3", normalizeNumericText(inputs[2]))
        assertEquals("-3", normalizeNumericText(inputs[3]))
        assertEquals("1250", normalizeNumericText(inputs[4]))
        assertEquals("1250", normalizeNumericText(inputs[5]))
        assertEquals("5", normalizeNumericText(inputs[6]))
        assertEquals("1\u060C250", normalizeNumericText(inputs[7]))
    }

    @Test
    fun `the two parsers agree with the text converters`() {
        assertEquals(3.5, parseSiteNumber(inputs[0])!!, 0.0)
        assertEquals(3.5, parseSiteNumber(inputs[1])!!, 0.0)
        assertEquals(-3.0, parseSiteNumber(inputs[2])!!, 0.0)
        assertEquals(-3.0, parseSiteNumber(inputs[3])!!, 0.0)
        assertEquals(1250.0, parseSiteNumber(inputs[4])!!, 0.0)
        assertEquals("1,250 is 1250 and never 1.25", 1250.0, parseSiteNumber(inputs[5])!!, 0.0)
        assertEquals(5.0, parseSiteNumber(inputs[6])!!, 0.0)
        assertNull(parseSiteNumber(inputs[7]))

        assertEquals(3.5, FormValidator.parseNumber(inputs[0])!!, 0.0)
        assertEquals(3.5, FormValidator.parseNumber(inputs[1])!!, 0.0)
        assertEquals(-3.0, FormValidator.parseNumber(inputs[2])!!, 0.0)
        assertEquals(-3.0, FormValidator.parseNumber(inputs[3])!!, 0.0)
        assertEquals(1250.0, FormValidator.parseNumber(inputs[4])!!, 0.0)
        assertEquals("1,250 is 1250 and never 1.25", 1250.0, FormValidator.parseNumber(inputs[5])!!, 0.0)
        assertEquals(5.0, FormValidator.parseNumber(inputs[6])!!, 0.0)
        assertNull(FormValidator.parseNumber(inputs[7]))
    }

    @Test
    fun `every converter refuses the same malformed grouping`() {
        assertEquals("1,25", normalizeNumericInput("1,25"))
        assertEquals("1,25", normalizeNumericText("1,25"))
        assertNull(parseSiteNumber("1,25"))
        assertNull(FormValidator.parseNumber("1,25"))
    }

    @Test
    fun `FormValidator still accepts the exponent it accepted before the helper`() {
        assertEquals(1000.0, FormValidator.parseNumber("1e3")!!, 0.0)
    }
}
