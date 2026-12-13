package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * A twin list must be the same length as the list it twins, or the export silently prints Arabic.
 *
 * [exportWarnings] takes `warningsEn` only when it has one entry per warning; otherwise it falls back to
 * the Arabic, which on ProfessionalEnglishPdfReporter (Helvetica, English-only) means Arabic in a report
 * that cannot render it. Nothing errors. So an engine that fills its twin one line short produces exactly
 * the defect the twin exists to remove, quietly.
 *
 * This test reads the engine sources and, for every function that adds to a list and to its twin, requires
 * the two counts to match. It is a source-level guard on purpose: it needs no fixtures, it covers every
 * producer at once, and it names the function that broke, so a note added to one side and not the other
 * goes red in the same commit that adds it.
 *
 * A twin built by mapping the Arabic list (`warningsEn = rows.map { it.en }`) is parallel by construction
 * and shows zero adds on both sides, so it passes.
 */
class WarningTwinParityTest {

    private val twinPairs = listOf("warnings" to "warningsEn", "codeNotes" to "codeNotesEn")

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    private val sources: List<File> by lazy {
        val roots = listOf(File(root, "app/src/main/java"), File(root, "core"))
        roots.filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .filter { f -> f.readText().contains("warningsEn") }
            .sortedBy { it.path }
    }

    @Test
    fun `every producer fills its twin with one entry per note`() {
        val broken = mutableListOf<String>()
        for (file in sources) {
            val text = file.readText()
            for (span in functionSpans(text)) {
                for ((arabic, twin) in twinPairs) {
                    val a = span.countOf("$arabic.add(")
                    val b = span.countOf("$twin.add(")
                    if (b > 0 && a != b) {
                        broken += "${file.relativeTo(root).path}: $arabic has $a add(s), $twin has $b"
                    }
                }
            }
        }
        assertEquals(
            "these producers would make the export fall back to Arabic:\n" + broken.joinToString("\n"),
            0,
            broken.size
        )
    }

    @Test
    fun `the sources under test are the ones that carry twins`() {
        // A guard on the guard: if the scan stops finding the files, the parity test above passes for the
        // wrong reason. These two are the member-path producers and they must be in the set.
        val paths = sources.map { it.relativeTo(root).path }
        assertEquals(
            "the scan lost the SBC steel engine: $paths",
            1,
            paths.count { it.endsWith("sbc/SBCSteelDesignEngine.kt") }
        )
        assertEquals(
            "the scan lost the AISC steel engine: $paths",
            1,
            paths.count { it.endsWith("aci/AISCSteelDesignEngine.kt") }
        )
    }

    /** Text of each top-level-or-nested `fun` body, found by indentation, which is how these files are laid out. */
    /** How many times [needle] occurs in this text. String.count(String) does not exist: the stdlib count takes a
     *  Char predicate, which is what this call site was written against and could not compile. */
    private fun String.countOf(needle: String): Int {
        if (needle.isEmpty()) return 0
        var from = 0
        var n = 0
        while (true) {
            val at = indexOf(needle, from)
            if (at < 0) return n
            n++
            from = at + needle.length
        }
    }

    private fun functionSpans(text: String): List<String> {
        val lines = text.split('\n')
        val starts = lines.indices.filter { i ->
            val line = lines[i]
            val indent = line.takeWhile { it == ' ' }.length
            val trimmed = line.trimStart()
            indent <= 8 && (trimmed.startsWith("fun ") || trimmed.startsWith("private fun ") ||
                trimmed.startsWith("internal fun ") || trimmed.startsWith("public fun ") ||
                trimmed.startsWith("suspend fun ") || trimmed.contains(" fun "))
        }
        if (starts.isEmpty()) return listOf(text)
        val out = mutableListOf<String>()
        for ((n, start) in starts.withIndex()) {
            val end = if (n + 1 < starts.size) starts[n + 1] else lines.size
            out += lines.subList(start, end).joinToString("\n")
        }
        return out
    }
}
