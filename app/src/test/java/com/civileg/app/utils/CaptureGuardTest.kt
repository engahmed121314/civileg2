// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for the frames this suite keeps: every picture is written through SampleKit.shot, and the one place that reads
 * the display asks what is in front of the page first.
 *
 * The defect it pins: run 51147968896 kept 01-page.png with an Android "Pixel Launcher isn't responding" card sitting
 * over the footing form, and the run recorded it as the page. Nothing in the artifact said the app had been covered, so
 * a reader could not tell a page that was blank, wrong or right from one nobody could see. SampleKit.shotHashed now
 * dismisses a system window and retakes, or fails the case with the dialog's own text and writes no frame.
 *
 * That is one path, and this source set has eight other files that take their own screenshot, so the next capture
 * somebody adds would be unguarded again. The count is what carries the value: a writer that gains a second frame fails
 * here, and so does a file that was never on the list.
 *
 * Grandfathered by name rather than fixed, and each line of [EVIDENCE_WRITERS] says why. Only a capture that produces
 * evidence is held: a bitmap that is measured and recycled - the orientation reads in ToolboxSampleUiTest and
 * ReachabilityUiTest - is not a picture of a page. Of the eight, three already check for a system window before the
 * frame (DrawingSampleUiTest, TypographySampleUiTest, ReachabilityUiTest) and the other five do not; that set is pinned
 * here, so the list reads as the work left rather than as an endorsement.
 *
 * Source scan rather than a run: these are instrumented tests that need an emulator, and the property here is about
 * what the code says.
 */
class CaptureGuardTest {

    private companion object {
        const val SELF = "CaptureGuardTest.kt"
        const val KIT = "app/src/androidTest/java/com/civileg/app/SampleKit.kt"

        /** How many code lines after a display read a written frame may appear on. */
        const val FRAME_LOOKAHEAD = 6

        /** How many code lines above a frame a dialog check counts as being in front of it. */
        const val GUARD_LOOKBEHIND = 30

        /** Every check a writer can make that the page, not a system window, is what the frame will hold. */
        val DIALOG_CHECKS = listOf(
            "systemWindowInFront()",
            "dismissSystemDialog()",
            "assertNoBlockingAnr()",
            "dismissKnownSystemAnr()"
        )

        /**
         * The files that write a frame themselves, and how many frames each one takes.
         *
         * Kept as they are rather than routed through the kit: each one owns its own artifact folder and its own page,
         * and moving eight files onto SampleKit.shot is a change to eight other lanes' artifacts. The count is pinned
         * so a second frame in one of these files has to be looked at, and the reason is pinned so the list cannot be
         * read as permission for a ninth.
         */
        val EVIDENCE_WRITERS = linkedMapOf(
            "app/src/androidTest/java/com/civileg/app/BeamValidationUiTest.kt" to
                "the beam drawing page frame, beside its own report - no dialog check",
            "app/src/androidTest/java/com/civileg/app/DrawingSampleUiTest.kt" to
                "the stair drawing page and its elevation, after dismissKnownSystemAnr()",
            "app/src/androidTest/java/com/civileg/app/HordiMaterialUiTest.kt" to
                "the bond selector's state frame, one screen, no dialog check",
            "app/src/androidTest/java/com/civileg/app/QuickToolsReachabilityTest.kt" to
                "eight tool routes, its own shot() helper, no dialog check",
            "app/src/androidTest/java/com/civileg/app/ReachabilityUiTest.kt" to
                "the reachability frames, after assertNoBlockingAnr()",
            "app/src/androidTest/java/com/civileg/app/SweepUnreachableShardTest.kt" to
                "one frame beside its own quicktools report, no dialog check",
            "app/src/androidTest/java/com/civileg/app/ToolboxSampleUiTest.kt" to
                "four tools in both orientations, no dialog check",
            "app/src/androidTest/java/com/civileg/app/TypographySampleUiTest.kt" to
                "the type specimen frames, after assertNoBlockingAnr()"
        )

        /** The frames pinned in [EVIDENCE_WRITERS], per file, so the pin and the source cannot drift apart. */
        val EVIDENCE_FRAMES = mapOf(
            "app/src/androidTest/java/com/civileg/app/BeamValidationUiTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/DrawingSampleUiTest.kt" to 2,
            "app/src/androidTest/java/com/civileg/app/HordiMaterialUiTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/QuickToolsReachabilityTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/ReachabilityUiTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/SweepUnreachableShardTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/ToolboxSampleUiTest.kt" to 1,
            "app/src/androidTest/java/com/civileg/app/TypographySampleUiTest.kt" to 1
        )

        /** The writers that check what is in front before the frame. The rest are the work left. */
        val GUARDED_WRITERS = setOf(
            "app/src/androidTest/java/com/civileg/app/DrawingSampleUiTest.kt",
            "app/src/androidTest/java/com/civileg/app/ReachabilityUiTest.kt",
            "app/src/androidTest/java/com/civileg/app/TypographySampleUiTest.kt"
        )
    }

    private fun file(path: String): File =
        TestSourceScan.testFiles(setOf(SELF)).firstOrNull { TestSourceScan.pathOf(it) == path }
            ?: throw AssertionError("$path not found under the repository root " + TestSourceScan.repositoryRoot())

    /**
     * Every display read in [source], as its line number and whether the bitmap it returns is written as a frame.
     *
     * The line after the read is what separates the two: a frame is a bitmap compressed into a file, a measurement is
     * a width compared and recycled. Reading the code lines rather than the text keeps a sentence about a screenshot
     * from counting as one.
     */
    private fun reads(source: File): List<Pair<Int, Boolean>> {
        val code = TestSourceScan.codeLines(source)
        return code.mapIndexedNotNull { i, (number, line) ->
            if (!line.contains("takeScreenshot()")) null
            else number to code.drop(i + 1).take(FRAME_LOOKAHEAD).any { it.second.contains(".png") }
        }
    }

    /** The member [declaration] and everything up to the brace that closes it, with comments stripped. */
    private fun memberBody(path: String, declaration: String): String {
        val text = TestSourceScan.codeLines(file(path)).joinToString("\n") { it.second }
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

    @Test
    fun `every frame is written by the kit or by a named writer`() {
        val frames = ArrayList<Pair<String, Int>>()
        val seen = ArrayList<String>()
        for (source in TestSourceScan.testFiles(setOf(SELF))) {
            val path = TestSourceScan.pathOf(source)
            seen += path
            for ((number, written) in reads(source)) if (written) frames += path to number
        }

        assertTrue(
            "the scan must find the frames the suite writes rather than passing by finding none: found " + frames.size,
            frames.size >= 10
        )
        assertEquals(
            "SampleKit must write its frames from one place, and that place is shotHashed: " +
                frames.filter { it.first == KIT },
            1, frames.count { it.first == KIT }
        )

        val unlisted = frames.filter { it.first != KIT && it.first !in EVIDENCE_WRITERS }
        assertTrue(
            "a frame written outside the kit has to go through SampleKit.shot, or be named in EVIDENCE_WRITERS with " +
                "the reason it is still its own writer. Unlisted: " +
                unlisted.joinToString(", ") { it.first + ":" + it.second },
            unlisted.isEmpty()
        )

        val byFile = frames.filter { it.first != KIT }.groupingBy { it.first }.eachCount()
        for ((path, reason) in EVIDENCE_WRITERS) {
            assertTrue("$path is listed in EVIDENCE_WRITERS but is not in this source set any more", path in seen)
            assertEquals(
                "$path: EVIDENCE_WRITERS pins " + EVIDENCE_FRAMES[path] + " frame(s) (" + reason + "), the source has " +
                    (byFile[path] ?: 0) + " at " + frames.filter { it.first == path }.map { it.second },
                EVIDENCE_FRAMES[path], byFile[path] ?: 0
            )
        }
    }

    @Test
    fun `the kit reads the display once, behind the check for what is in front`() {
        val kit = reads(file(KIT))
        assertEquals(
            "SampleKit must read the display in exactly one place, and write a frame there: " + kit,
            1, kit.size
        )
        assertTrue("the one display read in the kit writes a frame", kit[0].second)

        val body = memberBody(KIT, "private fun shotHashed(")
        val check = body.indexOf("systemWindowInFront()")
        val read = body.indexOf("takeScreenshot()")
        val write = body.indexOf("\$name.png")
        assertTrue("shotHashed must ask what is in front of the page before it reads the display", check >= 0 && check < read)
        assertTrue("and before it writes the frame", write < 0 || check < write)

        val refusal = body.indexOf("if (still != null) {")
        val returns = body.indexOf("return null", refusal)
        assertTrue(
            "a system window that will not go must write no frame: the refusal has to return before the display is read",
            refusal >= 0 && returns > refusal && returns < read
        )
        assertTrue(
            "and the case has to hear the dialog's own text rather than a sentence about a screenshot",
            body.substring(refusal, returns).contains("still.second")
        )
    }

    @Test
    fun `the writers that already check what is in front keep doing so`() {
        val guarded = LinkedHashMap<String, Boolean>()
        for (path in EVIDENCE_WRITERS.keys) {
            val code = TestSourceScan.codeLines(file(path)).map { it.second }
            val frameLines = reads(file(path)).filter { it.second }.map { it.first }
            guarded[path] = frameLines.isNotEmpty() && frameLines.all { line ->
                (line - 2 downTo maxOf(0, line - 1 - GUARD_LOOKBEHIND)).any { above ->
                    DIALOG_CHECKS.any { check -> code[above].contains(check) }
                }
            }
        }
        assertEquals(
            "which writers check for a system window before the frame changed. The set is pinned so the list in " +
                "EVIDENCE_WRITERS stays the work left rather than reading as permission: " + guarded,
            GUARDED_WRITERS, guarded.filterValues { it }.keys
        )
    }
}
