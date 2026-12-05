package com.civileg.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reach guard only protects the paths that call it. On c1df47f21 it protected two, and fifty press call sites
 * across the instrumentation suite went straight to performClick with no verdict at all, so a control under the
 * keyboard or behind a bar could be pressed, do nothing, and leave the suite reporting whatever came next.
 *
 * SampleKit.press() is now the one place a press happens. This test is what keeps it that way: it reads the
 * instrumentation sources and fails when a press site appears outside the choke point. It also fails when the count
 * DROPS without the baseline being lowered in the same commit, so the list can only be worked down on purpose and
 * the numbers in the reach-guard row stay true.
 *
 * This is a source check, not a behavioural one: it can see a raw performClick, it cannot see a press that goes
 * through some other API. The runtime counter in SampleKit covers the presses that do run.
 *
 * What the choke point now covers, counted on test/reach-guard-press: 95 app press call sites in 13 test files, all
 * of them ending at SampleKit.press() or SampleKit.pressOnClick(). None is unguarded. Three further presses exist
 * outside the app's tree - the system ANR dismissals below - and they are named by a test of their own, because the
 * reach rule measures a control against the app's page root and cannot judge another process's dialog.
 */
class PressChokePointTest {

    private val tokens = listOf(
        "performClick()",
        "performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)",
        "performSemanticsAction(SemanticsActions.OnClick)"
    )

    private fun repoRoot(): File {
        val candidates = listOf("src/androidTest", "../app/src/androidTest", "app/src/androidTest")
        for (c in candidates) {
            val f = File(c)
            if (f.isDirectory) return f
        }
        var d: File? = File(".").absoluteFile
        repeat(6) {
            val f = File(d, "app/src/androidTest")
            if (f.isDirectory) return f
            d = d?.parentFile
        }
        throw AssertionError("androidTest sources not found from " + File(".").absolutePath)
    }

    private fun counts(root: File): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.sortedBy { it.path }.forEach { f ->
            val text = f.readText()
            val n = tokens.sumOf { t -> Regex(Regex.escape(t)).findAll(text).count() }
            if (n > 0) out[f.path.replace(File.separatorChar, '/').substringAfter("java/com/civileg/app/")] = n
        }
        return out
    }

    private fun baseline(): Map<String, Int> {
        val f = listOf("src/test/resources/press-sites-baseline.txt", "app/src/test/resources/press-sites-baseline.txt")
            .map { File(it) }.firstOrNull { it.isFile }
            ?: throw AssertionError("press-sites-baseline.txt not found")
        return f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
            val parts = line.split('\t')
            parts[0] to parts[1].trim().toInt()
        }
    }

    @Test
    fun pressesHappenOnlyThroughTheChokePoint() {
        val found = counts(repoRoot())
        val base = baseline()

        val grown = mutableListOf<String>()
        val shrunk = mutableListOf<String>()
        // SampleKit.kt is the choke point itself: its two presses are pinned by theChokePointItselfHoldsExactlyTwoPresses,
        // not by the bypass baseline, so it is not a "grown" site.
        (found.keys + base.keys).sorted().filter { it != "SampleKit.kt" }.forEach { file ->
            val now = found[file] ?: 0
            val was = base[file] ?: 0
            if (now > was) grown += "  " + file + ": " + was + " -> " + now
            if (now < was) shrunk += "  " + file + ": " + was + " -> " + now
        }
        assertTrue(
            "A press site was added outside SampleKit.press(): press through the kit so the reach verdict applies.\n" +
                grown.joinToString("\n"),
            grown.isEmpty()
        )
        assertTrue(
            "A press site was removed. Lower press-sites-baseline.txt in this commit so the count can only go down.\n" +
                shrunk.joinToString("\n"),
            shrunk.isEmpty()
        )
    }

    /**
     * The presses that are not the app's. A system ANR dialog ("Pixel Launcher isn't responding") is another
     * process's window: the reach rule compares a control with the app's page root and the navigation bars, and
     * applying it to a dialog button would judge that button by a layout it is not in. They are named here rather
     * than wrapped, so a fourth one cannot appear without this list changing.
     */
    @Test
    fun pressesOutsideTheAppTreeAreNamed() {
        val root = repoRoot()
        val files = root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .filter { f -> f.readLines().any { it.contains("ACTION_CLICK") } }
            .map { it.name }.toList().sorted()
        assertEquals(
            "A press outside the app's tree was added or removed. These are system-dialog dismissals, not page " +
                "controls, and the reach rule cannot judge them; change this list deliberately.",
            listOf("DrawingSampleUiTest.kt", "ReachabilityUiTest.kt", "TypographySampleUiTest.kt"),
            files
        )
    }

    @Test
    fun theChokePointItselfHoldsExactlyTwoPresses() {
        val sampleKit = counts(repoRoot())["SampleKit.kt"] ?: 0
        assertEquals(
            "SampleKit must hold exactly two press calls: press() and pressOnClick(). Found " + sampleKit,
            2,
            sampleKit
        )
    }
}
