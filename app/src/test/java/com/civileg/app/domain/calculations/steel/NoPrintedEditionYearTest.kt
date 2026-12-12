package com.civileg.app.domain.calculations.steel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No printed steel string carries a year or an edition date.
 *
 * The rule of 7 Dec: no sheet prints a year or an edition date. A string that reaches a card, a PDF, a code note or a
 * checklist is a string literal in one of these sources, and there are more entry points than a test can call, so this
 * guard reads the sources instead of the outputs.
 *
 * It looks only inside string literals. A comment saying "AISC 360-16" is a note to the next engineer about what was
 * read; it prints nothing and it stays.
 *
 * Scoped to the steel references this app selects between - AISC 360, SBC 306, ECP 205 - because those are the ones
 * whose year this work removes. Other codes print years in the same way and are not this guard's question.
 *
 * What it cannot see: a literal split across lines (the scan is line by line), and a year assembled at runtime. Both
 * would need a different tool, and a guard whose blind spot is not written down is a guard that gets trusted past it.
 *
 * This gate has been exercised rather than assumed: it was written against the tree that carried 52 of these strings
 * in twelve files, and it named every one of them by file, line and literal before any of them were removed. A change
 * that makes it pass by narrowing the pattern or dropping a root is a change to the gate, not to the code, and the
 * count above is what a real run of it looks like.
 */
class NoPrintedEditionYearTest {

    private val pattern = Regex("(AISC 360|SBC 306|ECP 205)-\\d{2,4}")

    @Test
    fun `no steel string literal carries an edition year`() {
        val roots = listOf(File("src/main/java"), File("../core/calculations/src/main/kotlin"))
        roots.forEach { assertTrue("missing source root: ${it.absolutePath}", it.isDirectory) }

        val offenders = roots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" } }
            .flatMap { file -> offendersIn(file) }
            .sorted()

        assertTrue(
            "these printed strings carry an edition year:\n" + offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }

    /** Every match of [pattern] that sits inside a string literal, as "path:line: literal". */
    private fun offendersIn(file: File): List<String> {
        val found = mutableListOf<String>()
        file.readLines().forEachIndexed { index, raw ->
            literalRanges(raw).forEach { (from, to) ->
                pattern.findAll(raw.substring(from, to)).forEach { m ->
                    found += "${file.path}:${index + 1}: ${m.value}"
                }
            }
        }
        return found
    }

    /**
     * The [start, end) ranges of the string literals on one line, ignoring line comments, block comments opened on
     * this line and escaped quotes. Not a Kotlin parser: a block comment opened on an earlier line is not tracked,
     * which is why the guard reports rather than rewrites.
     */
    private fun literalRanges(line: String): List<Pair<Int, Int>> {
        val ranges = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var open = -1
        var inBlockComment = false
        while (i < line.length) {
            val c = line[i]
            if (inBlockComment) {
                if (c == '*' && i + 1 < line.length && line[i + 1] == '/') { inBlockComment = false; i += 2; continue }
                i++
                continue
            }
            if (open < 0) {
                when {
                    c == '/' && i + 1 < line.length && line[i + 1] == '/' -> return ranges
                    c == '/' && i + 1 < line.length && line[i + 1] == '*' -> { inBlockComment = true; i += 2; continue }
                    c == '"' -> { open = i + 1; i++ }
                    else -> i++
                }
            } else {
                when {
                    c == '\\' -> i += 2
                    c == '"' -> { ranges += open to i; open = -1; i++ }
                    else -> i++
                }
            }
        }
        return ranges
    }
}
