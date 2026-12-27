// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The call sites read a typed number through [NumericText] and carry no digit map of their own.
 *
 * A converter that is copied into a screen drifts: the six that existed disagreed about the thousands separator, and
 * three of them read a grouped 1,250 as 1.25. This guard is what stops a seventh being written, and what stops one of
 * these four growing a private rule again. It reads the source, because the thing being prevented is a shape of code
 * and not a value.
 *
 * Two sites are deliberately not in the list. AdvancedDesignScreen's numOrNull() and the English PDF reporter keep
 * their own conversion: the first is a function named "or null" that throws, which is its own row, and a reporter does
 * not need input rules because it prints what was typed. They are named here so that a reader does not take this list
 * as "every place in the app".
 */
class NumericCallSitesTest {

    private val converted = listOf(
        "app/src/main/java/com/civileg/app/ui/compose/components/NumericInput.kt",
        "app/src/main/java/com/civileg/app/domain/validation/FormValidator.kt",
        "app/src/main/java/com/civileg/app/ui/compose/screens/ProjectSiteScreen.kt",
        "app/src/main/java/com/civileg/app/domain/boq/BoqRateSheet.kt",
        // The 2D plan's own fields. Its grid was the last one reading with toDoubleOrNull, which refused every digit
        // an Arabic keyboard produces on a page drawn in Arabic; the storeys, the type definitions, the unit rates
        // and the section's settings had the same refusal and are now on the same reading.
        "app/src/main/java/com/civileg/app/ui/compose/screens/Plan2DScreen.kt",
        "app/src/main/java/com/civileg/app/ui/compose/screens/Plan2DSectionScreen.kt"
    )

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("../$path"), File("../../$path"))
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("source not found from " + File(".").absolutePath + ": $path")
        return file.readText()
    }

    @Test
    fun `every converted call site reads through NumericText`() {
        converted.forEach { path ->
            // FormValidator is the field-level entry to the same rules (parseNumber is NumericText.read), and a screen
            // that reads through it is on the one reading as surely as one that calls NumericText itself.
            val src = source(path)
            assertTrue(
                "$path must read its numbers through NumericText, directly or through FormValidator",
                src.contains("NumericText") || src.contains("FormValidator")
            )
        }
    }

    @Test
    fun `no converted call site carries its own digit map`() {
        converted.forEach { path ->
            assertFalse(
                "$path still maps Arabic-Indic digits by hand; the map belongs to NumericText",
                source(path).contains("\\u0660")
            )
        }
    }
}
