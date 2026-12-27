// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui

import com.civileg.app.ui.compose.components.normalizeNumericInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a numeric field shows while the user types. The field maps digits and leaves the rest alone: the reading, in
 * NumericText, is what decides whether the text is a number.
 */
class NumericInputTest {
    @Test fun arabicIndicDigitsBecomeWestern() = assertEquals("350", normalizeNumericInput("\u0663\u0665\u0660"))
    @Test fun extendedArabicIndicDigits() = assertEquals("12.5", normalizeNumericInput("\u06F1\u06F2.\u06F5"))
    @Test fun arabicDecimalSeparator() = assertEquals("2.75", normalizeNumericInput("2\u066B75"))

    // This test used to assert "1.5": a single comma with no dot became a decimal point in the field. That rule read a
    // grouped 1,250 as 1.25, so the field now leaves a comma as typed and the reading refuses a malformed grouping.
    @Test fun aCommaIsLeftAsTyped() = assertEquals("1,5", normalizeNumericInput("1,5"))
    @Test fun aGroupedNumberIsLeftAsTyped() = assertEquals("1,250", normalizeNumericInput("1,250"))
    @Test fun commaWithDotUntouched() = assertEquals("1,000.5", normalizeNumericInput("1,000.5"))

    // The keyboard's minus sign is mapped too, so a field holding it is not simply unreadable.
    @Test fun theKeyboardMinusBecomesHyphen() = assertEquals("-5", normalizeNumericInput("\u22125"))

    @Test fun invalidTextStaysInvalid() = assertEquals("abc", normalizeNumericInput("abc"))
}
