package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Bidi

/**
 * The Arabic beam notes print dashed references (clause numbers such as 4-2-2-1-6 and edition years such as
 * 203-2025). A reference sitting inside a right-to-left run is laid out right-to-left by the platform shaper, so
 * "(4-2-2-1-6)" is drawn as "(6-1-2-2-4)". Each such reference carries U+200E on both sides so its digits hold the
 * order they are written in.
 *
 * This guards the literals in BeamNoteArabic.kt the way ArabicClauseRefsTest guards the resources: it reads the
 * source, resolves every reference the way the shaper would, and fails naming the line and the reference if any of
 * them comes out reversed. A reference added next month therefore cannot land unmarked without a red test.
 */
class BeamNoteArabicRefsTest {

    @Test
    fun everyReferenceInTheBeamNotesIsDrawnInWrittenOrder() {
        val references = mutableListOf<Triple<Int, String, String>>() // line, reference, drawn order
        for ((line, literal) in literals()) {
            for (match in REFERENCE.findAll(literal)) {
                val drawn = drawnOrder(literal, match.range.first, match.range.last + 1)
                references += Triple(line, match.value, drawn)
            }
        }
        assertTrue("no references were found in BeamNoteArabic.kt, so this guard proves nothing", references.size >= 40)
        val reversed = references.filter { it.second != it.third }
        assertTrue(
            "beam notes still draw references in reverse (${reversed.size}):\n" +
                reversed.joinToString("\n") { "  line ${it.first}: ${it.second} is drawn as ${it.third}" },
            reversed.isEmpty()
        )
    }

    @Test
    fun theMarksAreOnTheReferenceAndNotAroundTheSentence() {
        val text = source().readText()
        // The four references this test's own first cut found reversed, pinned with their marks.
        assertTrue(text.contains("البند \\u200e4-2-2-1-6\\u200e"))
        assertTrue(text.contains("جدول \\u200e4-1\\u200e"))
        assertTrue(text.contains("معادلة \\u200e4-40\\u200e"))
        assertTrue(text.contains("معادلة \\u200e4-27\\u200e"))
    }

    /** The literals of [source], with Kotlin escapes resolved, skipping comments and raw strings. */
    private fun literals(): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        for ((index, line) in source().readLines().withIndex()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) continue
            if (line.contains("\"\"\"")) continue
            var i = 0
            while (i < line.length) {
                if (line[i] == '"') {
                    var j = i + 1
                    while (j < line.length && line[j] != '"') {
                        if (line[j] == '\\') j++
                        j++
                    }
                    val raw = line.substring(i + 1, j.coerceAtMost(line.length))
                    if (ARABIC.containsMatchIn(raw) && REFERENCE.containsMatchIn(raw)) {
                        out += (index + 1) to unescape(raw)
                    }
                    i = j + 1
                } else {
                    i++
                }
            }
        }
        return out
    }

    private fun unescape(raw: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    'u' -> {
                        val hex = raw.substring(i + 2, minOf(i + 6, raw.length))
                        if (hex.length == 4) {
                            sb.append(hex.toInt(16).toChar())
                            i += 6
                        } else {
                            sb.append(c); i++
                        }
                    }
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    else -> { sb.append(raw[i + 1]); i += 2 }
                }
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }

    /**
     * The order the shaper lays [start, end) out in, right-to-left base: UAX#9 L2 over the levels of the whole
     * literal. Equal to the written text when the reference is drawn in order.
     */
    private fun drawnOrder(text: String, start: Int, end: Int): String {
        val bidi = Bidi(text, Bidi.DIRECTION_RIGHT_TO_LEFT)
        val levels = IntArray(text.length) { bidi.getLevelAt(it) }
        val chars = text.toCharArray()
        val order = IntArray(text.length) { it }
        var max = 0
        var lowestOdd = Int.MAX_VALUE
        for (level in levels) {
            if (level > max) max = level
            if (level and 1 == 1 && level < lowestOdd) lowestOdd = level
        }
        if (lowestOdd != Int.MAX_VALUE) {
            for (level in max downTo lowestOdd) {
                var i = 0
                while (i < chars.size) {
                    if (levels[i] >= level) {
                        var j = i
                        while (j + 1 < chars.size && levels[j + 1] >= level) j++
                        var a = i
                        var b = j
                        while (a < b) {
                            val c = chars[a]; chars[a] = chars[b]; chars[b] = c
                            val o = order[a]; order[a] = order[b]; order[b] = o
                            a++; b--
                        }
                        i = j + 1
                    } else {
                        i++
                    }
                }
            }
        }
        val sb = StringBuilder()
        for (i in chars.indices) if (order[i] in start until end) sb.append(chars[i])
        return sb.toString()
    }

    private fun source(): File {
        val relative = "src/main/java/com/civileg/app/domain/calculations/beam/BeamNoteArabic.kt"
        var dir: File? = File("").absoluteFile
        repeat(4) {
            for (prefix in listOf("", "app/")) {
                val candidate = File(dir, prefix + relative)
                if (candidate.isFile) return candidate
            }
            dir = dir?.parentFile
        }
        error("cannot find $relative from ${File("").absolutePath}")
    }

    private companion object {
        val ARABIC = Regex("[\\u0600-\\u06FF]")
        val REFERENCE = Regex("\\d+(?:-\\d+)+(?:-[A-Za-z])?")
    }
}
