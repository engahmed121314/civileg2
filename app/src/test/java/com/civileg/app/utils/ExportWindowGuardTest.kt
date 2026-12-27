// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for the export window: the number a helper waits is the number it reports, nothing in an export path presses
 * Back, and every failure sentence interpolates the value it waited instead of writing a number beside it.
 *
 * The defect it pins was a second attempt with heal() between the two waits. heal() presses Back when the app has a
 * tree but no scrollable node, which is the state a result page is in, so the retry pressed Back while the first export
 * was still writing: a slow but correct 45 s export failed the 30 s first attempt, and the same export either passed on
 * the second tap or lost its file at 60 s. No test in the suite would have failed if that shape came back, because the
 * suite's own verdict was the thing being taken from a page that was mid-export.
 *
 * Source scan rather than a run: the helpers are instrumented tests that need an emulator, and the properties here are
 * about what the code says, not about what one device did.
 */
class ExportWindowGuardTest {

    private companion object {
        const val SELF = "ExportWindowGuardTest.kt"
        const val SAMPLE_KIT = "app/src/androidTest/java/com/civileg/app/SampleKit.kt"
        const val PAGE_ARTIFACT = "app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt"
        const val TANK = "app/src/androidTest/java/com/civileg/app/TankSampleUiTest.kt"
        const val WINDOW = 60_000L
    }

    private fun file(path: String): File =
        TestSourceScan.testFiles(setOf(SELF)).firstOrNull { TestSourceScan.pathOf(it) == path }
            ?: throw AssertionError("$path not found under the repository root " + TestSourceScan.repositoryRoot())

    /**
     * The member [declaration] and everything up to the brace that closes it, with comments stripped.
     *
     * Comments are stripped because the helpers explain in prose why there is no retry and no Back press, and a scan
     * that read the explanation as the code would fail on its own documentation.
     */
    private fun memberBody(path: String, declaration: String): String {
        val text = TestSourceScan.codeLines(file(path), blankStrings = false).joinToString("\n") { it.second }
        val start = text.indexOf(declaration)
        assertTrue("$path: no \"$declaration\" to read", start >= 0)
        val open = text.indexOf('{', start)
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
            i++
        }
        throw AssertionError("$path: \"$declaration\" is never closed")
    }

    private val interpolation = Regex("\\$\\{(\\w+) / 1000\\}s")

    /** The sentence a failed export writes, taken from the source and evaluated at [valueMs]. */
    private fun sentenceAt(template: String, valueMs: Long): String =
        template.replace(interpolation) { (valueMs / 1000).toString() + "s" }

    @Test
    fun `the window a helper waits is the window it reports`() {
        val kit = memberBody(SAMPLE_KIT, "fun export(")
        assertTrue("SampleKit.export must take its window from EXPORT_WINDOW_MS", kit.contains("waitMs: Long = EXPORT_WINDOW_MS"))
        val kitText = file(SAMPLE_KIT).readText()
        assertTrue(
            "SampleKit must declare EXPORT_WINDOW_MS = 60_000L, one window for both helpers",
            kitText.contains("const val EXPORT_WINDOW_MS = ${WINDOW.toString().dropLast(3)}_000L")
        )

        val dxf = memberBody(PAGE_ARTIFACT, "private fun exportDxf(")
        assertTrue(
            "PageArtifactTest.exportDxf must take the same window",
            dxf.contains("waitMs: Long = SampleKit.EXPORT_WINDOW_MS")
        )
        assertTrue(
            "the DXF helper must record the window it actually waited, measured rather than assumed",
            dxf.contains("lastDxfWaitMs = System.currentTimeMillis() - startedAt")
        )
        val dxfSentences = Regex("no \\.dxf file appeared in the app documents folder within \\$\\{lastDxfWaitMs / 1000\\}s")
            .findAll(file(PAGE_ARTIFACT).readText()).count()
        // Count the call sites instead of pinning a number: a fixed count goes stale the moment a case is added, which is
        // how this read 4 while the file already had five sites that each print their window. Every site must print it,
        // and the page must not drop below the four cases this guard was written for.
        val dxfCallSites = TestSourceScan.codeLines(file(PAGE_ARTIFACT))
            .count { (_, line) -> line.contains("exportDxf(") && !line.contains("fun exportDxf(") }
        assertEquals(
            "every DXF call site must print the window it waited: $dxfCallSites sites, $dxfSentences sentences",
            dxfCallSites, dxfSentences
        )
        assertTrue("the page must still exercise at least the four DXF cases this guard was written for", dxfCallSites >= 4)

        val tank = memberBody(TANK, "private fun exportDxf(")
        assertTrue("the tank wait and its sentence must come from one value", tank.contains("val windowMs = 30_000L"))
        assertTrue("and the deadline must use it", tank.contains("System.currentTimeMillis() + windowMs"))
        assertTrue("and the sentence must print it", tank.contains("within \${windowMs / 1000}s"))
    }

    @Test
    fun `no export path presses Back and no export path retries`() {
        for ((path, declaration) in listOf(
            SAMPLE_KIT to "fun export(",
            PAGE_ARTIFACT to "private fun exportDxf(",
            TANK to "private fun exportDxf("
        )) {
            val body = memberBody(path, declaration)
            assertFalse(
                "$path: an export path must not call heal() - it presses Back when the page has no scrollable node, " +
                    "which is the state a result page is in",
                body.contains("heal()")
            )
            assertFalse("$path: an export path must not send Back", body.contains("KEYCODE_BACK"))
            assertFalse(
                "$path: an export path must not retry the press - a page that only passes on the second tap is a " +
                    "finding about the page",
                body.contains("for (attempt")
            )
        }
    }

    @Test
    fun `every failure sentence is an interpolation of the value it waited`() {
        val templates = listOf(
            "SampleKit.export" to Regex("no \\.\\\$ext file appeared within (\\\$\\{\\w+ / 1000\\}s)")
                .find(memberBody(SAMPLE_KIT, "fun export("))?.groupValues?.get(1),
            "PageArtifactTest.exportDxf" to Regex("no \\.dxf file appeared in the app documents folder within (\\\$\\{\\w+ / 1000\\}s)")
                .find(file(PAGE_ARTIFACT).readText())?.groupValues?.get(1),
            "TankSampleUiTest.exportDxf" to Regex("no \\.dxf file appeared in Documents/DXF within (\\\$\\{\\w+ / 1000\\}s)")
                .find(memberBody(TANK, "private fun exportDxf("))?.groupValues?.get(1)
        )
        for ((helper, template) in templates) {
            assertTrue("$helper: the sentence names no window it waited", template != null)
            val at60 = sentenceAt(template!!, 60_000)
            val at45 = sentenceAt(template, 45_000)
            assertEquals("$helper: 60000 must print as 60s", "60s", at60)
            assertEquals("$helper: 45000 must print as 45s", "45s", at45)
            assertNotEquals("$helper: the sentence does not follow its value", at60, at45)
        }
    }
}
