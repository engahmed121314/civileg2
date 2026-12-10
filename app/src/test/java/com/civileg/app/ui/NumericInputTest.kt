package com.civileg.app.ui

import com.civileg.app.ui.compose.components.normalizeNumericInput
import org.junit.Assert.assertEquals
import org.junit.Test

class NumericInputTest {
    @Test fun arabicIndicDigitsBecomeWestern() = assertEquals("350", normalizeNumericInput("\u0663\u0665\u0660"))
    @Test fun extendedArabicIndicDigits() = assertEquals("12.5", normalizeNumericInput("\u06F1\u06F2.\u06F5"))
    @Test fun arabicDecimalSeparator() = assertEquals("2.75", normalizeNumericInput("2\u066B75"))
    // A comma is a thousands separator, never a decimal mark, so it survives normalisation as typed
    // and the parser refuses "1,5" instead of reading 1500 mm as 1.5 mm.
    @Test fun commaIsNotTurnedIntoADecimalPoint() = assertEquals("1,5", normalizeNumericInput("1,5"))
    @Test fun arabicThousandsSeparatorBecomesAComma() = assertEquals("1,500", normalizeNumericInput("\u0661\u066C\u0665\u0660\u0660"))
    @Test fun commaWithDotUntouched() = assertEquals("1,000.5", normalizeNumericInput("1,000.5"))
    @Test fun invalidTextStaysInvalid() = assertEquals("abc", normalizeNumericInput("abc"))
}
