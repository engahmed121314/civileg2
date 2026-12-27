// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A note that reaches a reader carries its clause references in written order, on the phone and on the sheet.
 *
 * The PDF does no bidi work: iText lays out the string it is given, so a reference typed inside an Arabic run comes out
 * backwards on paper while Compose - which is bidi-aware - shows it correctly on the phone. That is the failure this
 * test exists to prevent: a fix that makes the screen look right and leaves the sheet wrong is not a fix.
 *
 * The isolation is applied once, at [ArabicClauseRefs.notes], and both surfaces call it - the two formula cards on the
 * screen and the PDF reporter's two note blocks. This test pins the assembly function and the four call sites, so a
 * later change at any of them cannot drop it silently.
 */
class ArabicClauseRefsNotesTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `a multi-part reference comes out of the assembly function held in written order`() {
        val before = "الحد الأدنى للحديد وفق البند 4-2-1-2-ح ومعادلة 4-9 وجدول 4-13"
        val after = ArabicClauseRefs.notes(listOf(before)).single()
        assertEquals("one line in, one line out", 1, ArabicClauseRefs.notes(listOf(before)).size)
        assertEquals("no reference is left unprotected", emptyList<String>(), ArabicClauseRefs.unprotected(after))
        assertEquals("every reference is held on both sides", 3, after.count { it == ArabicClauseRefs.LRM } / 2)
        assertEquals(
            "removing the marks gives back the text that went in",
            before, after.filter { it != ArabicClauseRefs.LRM }
        )
    }

    @Test
    fun `latin notes are untouched`() {
        val latin = "Vc = 0.17 sqrt(f'c) b d per ECP 203 Table 4-7"
        assertEquals(listOf(latin), ArabicClauseRefs.notes(listOf(latin)))
    }

    @Test
    fun `both surfaces apply the assembly function`() {
        assertTrue(
            "the screen's pair formula card no longer prepares its notes",
            source("ui/compose/components/SharedComponents.kt").contains("ArabicClauseRefs.isolate(")
        )
        assertTrue(
            "the screen's line formula card no longer prepares its notes",
            source("ui/compose/components/ProfessionalComponents.kt").contains("ArabicClauseRefs.notes(formulas)")
        )
        val pdf = source("utils/exporters/ProfessionalEnglishPdfReporter.kt")
        assertEquals(
            "both PDF note blocks must prepare their notes: design notes and connection notes",
            2, Regex("ArabicClauseRefs\\.notes\\(notes\\)").findAll(pdf).count()
        )
    }
}
