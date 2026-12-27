// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvEncoderTest {
    @Test
    fun quotesEveryCellAndEscapesCsvSpecialCharacters() {
        assertEquals(
            "\"plain\",\"comma, value\",\"say \"\"hello\"\"\",\"line 1\nline 2\",\"\"",
            CsvEncoder.row(listOf("plain", "comma, value", "say \"hello\"", "line 1\nline 2", null))
        )
    }
}
