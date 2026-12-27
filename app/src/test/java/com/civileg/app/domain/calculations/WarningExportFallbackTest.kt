// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The export rule for warnings, at the helper every sheet uses.
 *
 * Two failure modes, one test each: an English line with no twin must survive (replacing it would lose the warning),
 * and a localized line with no twin must never reach an English-only sheet (the export guard refuses it, and a
 * fabricator cannot read it) while still saying plainly that a warning exists and is not a pass.
 */
class WarningExportFallbackTest {

    private val arabic = "تركيب الأحمال المستخدم في التصميم: 1.4D + 1.6L"

    @Test
    fun anEnglishWarningWithNoTwinIsKeptAsItIs() {
        val exported = exportWarnings(listOf("Group capacity is insufficient"), null)
        assertEquals(listOf("Group capacity is insufficient"), exported)
    }

    @Test
    fun aLocalizedWarningWithNoTwinIsStatedButNotPrinted() {
        val exported = exportWarnings(listOf(arabic), null)

        assertEquals("the line is kept, not dropped", 1, exported.size)
        assertFalse(
            "no Arabic may reach an English-only sheet: $exported",
            exported.single().any { it.code in 0x0600..0x06FF }
        )
        assertTrue("the line must say a warning exists", exported.single().startsWith("WARNING"))
        assertTrue("the line must not read as a pass", exported.single().contains("NOT a pass"))
        assertTrue("the line must say where to read it", exported.single().contains("read it in the app"))
    }

    @Test
    fun theEnglishTwinIsUsedWhenItExists() {
        val exported = exportWarnings(listOf(arabic), listOf("Design load combination applied: 1.4D + 1.6L"))
        assertEquals(listOf("Design load combination applied: 1.4D + 1.6L"), exported)
    }

    @Test
    fun aMixedListKeepsEveryLineInOrder() {
        val exported = exportWarnings(
            listOf(arabic, "Group capacity is insufficient"),
            listOf("Design load combination applied: 1.4D + 1.6L", "Group capacity is insufficient")
        )
        assertEquals(
            listOf("Design load combination applied: 1.4D + 1.6L", "Group capacity is insufficient"),
            exported
        )
    }
}
