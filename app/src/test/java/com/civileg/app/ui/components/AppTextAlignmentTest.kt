// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.components

import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppTextAlignmentTest {
    @Test fun arabicSentenceAlignsRight() = assertEquals(TextAlign.Right, alignmentFromText("حمل ميت (kN/m²)"))
    @Test fun englishLabelAlignsLeft() = assertEquals(TextAlign.Left, alignmentFromText("Egyptian Code"))
    @Test fun leadingDigitsAndPunctuationAreSkipped() = assertEquals(TextAlign.Right, alignmentFromText("20.0 م"))
    @Test fun englishAfterNumberAlignsLeft() = assertEquals(TextAlign.Left, alignmentFromText("(1) Total steel"))
    @Test fun digitsOnlyKeepsDefault() = assertNull(alignmentFromText("12.5"))
    @Test fun emptyKeepsDefault() = assertNull(alignmentFromText(""))
}
