// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArabicClauseRefsTest {

    @Test
    fun wrapsAClauseReferenceInsideArabicText() {
        val before = "فحص الجساءة (6-7-3-2)"
        val after = ArabicClauseRefs.isolate(before)
        assertEquals("فحص الجساءة (\u200e6-7-3-2\u200e)", after)
        assertEquals(before, after.replace("\u200e", ""))
    }

    @Test
    fun wrapsEveryReferenceInOneString() {
        val before = "غير جاسئة: اشتراطات 6-7-3-2 غير متحققة؛ القاعدة مرنة (6-7-3-3)"
        val after = ArabicClauseRefs.isolate(before)
        assertEquals(emptyList<String>(), ArabicClauseRefs.unprotected(after))
        assertEquals(2, after.count { it == ArabicClauseRefs.LRM } / 2)
        assertEquals(before, after.replace("\u200e", ""))
    }

    @Test
    fun wrapsEditionRangesAsWellAsClauseNumbers() {
        val before = "الانبعاج (ECP 203-2025 6-4-5)"
        val after = ArabicClauseRefs.isolate(before)
        assertEquals("الانبعاج (ECP \u200e203-2025\u200e \u200e6-4-5\u200e)", after)
    }

    @Test
    fun isIdempotent() {
        val once = ArabicClauseRefs.isolate("معادلة 4-11 وجدول 4-13 والبند 6-2-5-2-b")
        assertEquals(once, ArabicClauseRefs.isolate(once))
    }

    @Test
    fun leavesLatinOnlyTextAlone() {
        val latin = "q_u = Q_u/(b·d) [4-24]"
        assertEquals(latin, ArabicClauseRefs.isolate(latin))
        assertEquals(emptyList<String>(), ArabicClauseRefs.unprotected(latin))
    }

    @Test
    fun keepsTextThatAlreadyCarriesItsMarksAsItIs() {
        val done = "\u200f\u200eECP 203-2025\u200e جدول \u200e6-7\u200e"
        assertEquals(done, ArabicClauseRefs.isolate(done))
        assertEquals(emptyList<String>(), ArabicClauseRefs.unprotected(done))
    }

    @Test
    fun treatsAReferenceInsideAnAlreadyIsolatedPhraseAsDone() {
        val done = "حيث fy لا تزيد عن 420 N/mm2 \u200e(ECP 203-2025, Eq 4-12-a)\u200e"
        assertEquals(done, ArabicClauseRefs.isolate(done))
        assertEquals(emptyList<String>(), ArabicClauseRefs.unprotected(done))
    }

    @Test
    fun everyArabicResourceReferenceIsHeldInOrder() {
        val failures = mutableListOf<String>()
        var strings = 0
        var references = 0
        for (dir in arabicResourceDirs()) {
            for (file in dir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!file.isFile || !file.name.endsWith(".xml")) continue
                for ((name, value) in stringEntries(file)) {
                    if (!ArabicClauseRefs.hasArabic(value)) continue
                    strings++
                    references += ArabicClauseRefs.references(value).size
                    val open = ArabicClauseRefs.unprotected(value)
                    if (open.isNotEmpty()) failures += "${file.name}:$name prints $open backwards"
                }
            }
        }
        assertTrue("the guard found no Arabic resource strings at all", strings > 1000)
        assertTrue("the guard found no references to check at all", references > 100)
        assertTrue(
            "Arabic resources still print references in reverse (${failures.size}):\n" +
                failures.joinToString("\n"),
            failures.isEmpty()
        )
    }

    @Test
    fun stripRigidityNoteStillCarriesItsMarks() {
        assertEquals(
            "فحص الجساءة (\u200e6-7-3-2\u200e)",
            resourceValue("strings.xml", "strip_rigidity")
        )
        assertEquals(
            "غير جاسئة: اشتراطات \u200e6-7-3-2\u200e غير متحققة؛ القاعدة مرنة وتحتاج تحليلًا على أساس مرن (\u200e6-7-3-3\u200e)",
            resourceValue("strings.xml", "strip_rigidity_not_rigid")
        )
    }

    private val entryPattern =
        Regex("""<(?:string|item)\b[^>]*\bname="([^"]+)"[^>]*>(.*?)</(?:string|item)>""", RegexOption.DOT_MATCHES_ALL)

    private fun stringEntries(file: File): List<Pair<String, String>> =
        entryPattern.findAll(file.readText(Charsets.UTF_8))
            .map { it.groupValues[1] to it.groupValues[2] }
            .toList()

    private fun resourceValue(fileName: String, key: String): String =
        stringEntries(File(arabicResourceDirs().first(), fileName))
            .firstOrNull { it.first == key }
            ?.second
            ?: error("$fileName has no string named $key")

    private fun arabicResourceDirs(): List<File> {
        val relative = "src/main/res/values-ar"
        var dir: File? = File("").absoluteFile
        repeat(4) {
            val candidate = File(dir, relative)
            if (candidate.isDirectory) return listOf(candidate)
            dir = dir?.parentFile
        }
        error("cannot find $relative from ${File("").absolutePath}")
    }
}
