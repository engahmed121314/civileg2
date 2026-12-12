package com.civileg.app.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A class that runs under Robolectric must pin its SDK, or it never runs at all.
 *
 * Robolectric's DefaultSdkPicker throws IllegalArgumentException at initialisation when the class carries no
 * `@Config(sdk = ...)`, and the failure is an `initializationError`: the test reports red, none of its assertions run, and
 * a reader is left guessing whether the code or the test failed. RaftPageSheetTest shipped exactly that way - it was the
 * one Robolectric class in the tree without the annotation - so this guard exists to make the next one impossible.
 *
 * It reads the test sources and requires every class annotated `@RunWith(RobolectricTestRunner::class)` to carry a
 * `@Config` that names an sdk. A `@Config` without an sdk is the same omission written differently - `@Config(manifest =
 * ...)` still leaves DefaultSdkPicker with nothing to pick - so it fails too, and the failure names the file and the line
 * to add, because a guard whose red does not say what to do gets read once and ignored.
 */
class RobolectricSdkConfigGuardTest {

    /** What the failure tells the author to write. Every Robolectric class in the app pins this SDK. */
    private val fix = "@Config(sdk = [34]) directly under @RunWith(RobolectricTestRunner::class)"

    /** The annotation that makes a class a Robolectric class. */
    private val robolectricClass = "@RunWith(RobolectricTestRunner::class)"

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/test/java").isDirectory }
        ?: error("run from the repository: app/src/test/java not found above ${System.getProperty("user.dir")}")

    /** Every Kotlin source the app's JVM tests are built from, the guard's own file excluded. */
    private fun sources(): List<File> {
        val dirs = listOf(File(root, "app/src/test/java"), File(root, "app/src/androidTest/java"))
        val files = dirs.filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        }
        // This file names the annotation in order to look for it; it is not a Robolectric class and must not flag itself.
        return files.filter { it.name != "RobolectricSdkConfigGuardTest.kt" }
    }

    @Test
    fun `every Robolectric class pins its sdk`() {
        val sources = sources()
        // A guard that scans nothing is not a guard: fail rather than pass over an empty set.
        assertTrue("no Kotlin test sources were found under app/src/test/java: the guard checked nothing", sources.isNotEmpty())

        val robolectric = sources.filter { stripComments(it.readText()).contains(robolectricClass) }
        assertTrue(
            "no class carries $robolectricClass: the guard would pass over an empty set, so either the runner changed " +
                "or the annotation is written differently and this guard no longer looks for it",
            robolectric.isNotEmpty()
        )

        val broken = robolectric.filterNot { carriesSdk(stripComments(it.readText())) }
            .map { it.relativeTo(root).path }

        assertEquals(
            "these classes run under Robolectric with no sdk pinned, so DefaultSdkPicker throws at initialisation and " +
                "the class never runs - none of its assertions are exercised:\n" +
                broken.joinToString("\n") { "  $it -> add $fix" },
            0, broken.size
        )
    }

    /** True when the file carries at least one `@Config(...)` whose arguments name an sdk. */
    private fun carriesSdk(text: String): Boolean =
        configArguments(text).any { args -> Regex("\\bsdk\\b").containsMatchIn(args) }

    /** The argument text of every `@Config(` in the file, read to its matching close bracket. */
    private fun configArguments(text: String): List<String> {
        val out = ArrayList<String>()
        val marker = "@Config"
        var i = text.indexOf(marker)
        while (i >= 0) {
            val open = text.indexOf('(', i + marker.length)
            if (open < 0) break
            var depth = 0
            var j = open
            while (j < text.length) {
                when (text[j]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                j++
            }
            if (j < text.length) out += text.substring(open + 1, j)
            i = text.indexOf(marker, j.coerceAtLeast(i + marker.length))
        }
        return out
    }

    /** Drops line and block comments, so an annotation named in a comment does not make a class Robolectric. */
    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
}
