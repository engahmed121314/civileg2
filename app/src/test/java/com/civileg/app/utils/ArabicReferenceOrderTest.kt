// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Bidi

/**
 * The Arabic notes the engines build print dashed references (clause numbers such as 4-2-2-1-6 and edition years
 * such as 203-2025). A reference sitting inside a right-to-left run is laid out right-to-left by the platform
 * shaper, so "(4-2-2-1-6)" is drawn as "(6-1-2-2-4)". Each such reference carries U+200E on both sides, written in
 * the source as the escape \u200e so a reviewer sees it.
 *
 * This is the guard for the engine string-literal sweep, and the same shape as ArabicClauseRefsTest for the
 * resources: it reads the swept sources, resolves every reference the way the shaper would, and fails naming the
 * file, the line, the drawn order and the note the reference sits in when one comes out reversed. Adding a family is
 * one line in [SWEPT].
 *
 * A reference that the read shows already in order is left alone rather than wrapped; the guard does not require
 * marks, it requires order, which is the property that matters and the one a new reference cannot fake.
 */
class ArabicReferenceOrderTest {

    @Test
    fun everyReferenceInTheSweptSourcesIsDrawnInWrittenOrder() {
        val found = mutableListOf<String>()
        var count = 0
        for (relative in SWEPT) {
            for ((line, literal) in literals(source(relative))) {
                for (match in REFERENCE.findAll(literal)) {
                    count++
                    val drawn = drawnOrder(literal, match.range.first, match.range.last + 1)
                    if (drawn != match.value) found += describe(relative, line, literal, match, drawn)
                }
            }
        }
        assertTrue("no references were read from the swept sources, so this guard proves nothing", count >= 60)
        assertTrue(
            "swept notes still draw references in reverse (${found.size}):\n" + found.joinToString("\n"),
            found.isEmpty()
        )
    }

    @Test
    fun theMarksSitOnTheReferenceAndNotAroundTheSentence() {
        val beam = source("src/main/java/com/civileg/app/domain/calculations/beam/BeamNoteArabic.kt").readText()
        assertTrue(beam.contains("البند \\u200e4-2-2-1-6\\u200e"))
        assertTrue(beam.contains("جدول \\u200e4-1\\u200e"))
        assertTrue(beam.contains("معادلة \\u200e4-40\\u200e"))
        assertTrue(beam.contains("معادلة \\u200e4-27\\u200e"))

        val wall = source("src/main/java/com/civileg/app/domain/calculations/shearwall/ShearWallNoteArabic.kt").readText()
        assertTrue(wall.contains("بند \\u200e6-8\\u200e"))
        assertTrue(wall.contains("للبند \\u200e6-8-3-5\\u200e"))
        assertTrue(wall.contains("معادلة \\u200e6-65\\u200e"))
        assertTrue(wall.contains("جدول \\u200e6-14\\u200e"))
    }

    @Test
    fun aReversedReferenceNamesTheNoteItSitsIn() {
        // The failure a lane sees has to name the string, not only the file: three Arabic notes were repaired today and
        // each one needed a search from the file and line to the sentence that carried the reference.
        val literal = "عزوم الأعمدة (6-2-5-5 البند هـ) في البلاطة المسطحة"
        val match = REFERENCE.find(literal)!!
        val message = describe("SomeNote.kt", 42, literal, match, drawnOrder(literal, match.range.first, match.range.last + 1))
        assertTrue("the failure does not name the file and line: $message", message.contains("SomeNote.kt:42"))
        assertTrue("the failure does not name the reference: $message", message.contains(match.value))
        assertTrue("the failure does not quote the note: $message", message.contains("عزوم الأعمدة"))
        assertTrue("the failure does not say how it is drawn: $message", message.contains("is drawn as"))
    }

    /**
     * The failure line for one reversed reference. It names the file and line, the reference, how the shaper draws it,
     * and the note it sits in: without the note a lane has to search from the file and line to the sentence, and that
     * search happened three times on 15 December.
     */
    private fun describe(relative: String, line: Int, literal: String, match: MatchResult, drawn: String): String {
        val from = maxOf(0, match.range.first - 40)
        val to = minOf(literal.length, match.range.last + 1 + 40)
        val excerpt = literal.substring(from, to).replace("\n", " ").trim()
        val lead = if (from > 0) "..." else ""
        val tail = if (to < literal.length) "..." else ""
        return "  $relative:$line: ${match.value} is drawn as $drawn\n      in the note: $lead$excerpt$tail"
    }

    /** Normal string literals of [file] with Kotlin escapes resolved; comments, raw strings and chars skipped. */
    private fun literals(file: File): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        for ((index, line) in file.readLines().withIndex()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) continue
            var i = 0
            while (i < line.length) {
                when {
                    line.startsWith("\"\"\"", i) -> {
                        val end = line.indexOf("\"\"\"", i + 3)
                        i = if (end < 0) line.length else end + 3
                    }
                    line[i] == '\'' -> {
                        var j = i + 1
                        while (j < line.length && line[j] != '\'') { if (line[j] == '\\') j++; j++ }
                        i = j + 1
                    }
                    line[i] == '"' -> {
                        var j = i + 1
                        while (j < line.length && line[j] != '"') { if (line[j] == '\\') j++; j++ }
                        val raw = line.substring(i + 1, minOf(j, line.length))
                        if (ARABIC.containsMatchIn(raw) && REFERENCE.containsMatchIn(raw)) {
                            out += (index + 1) to unescape(raw)
                        }
                        i = j + 1
                    }
                    else -> i++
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
                        if (hex.length == 4) { sb.append(hex.toInt(16).toChar()); i += 6 } else { sb.append(c); i++ }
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
     * The order the shaper lays [start, end) out in at a right-to-left base: UAX#9 L2 over the levels of the whole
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

    private fun source(relative: String): File {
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
        val SWEPT = listOf(
            "src/main/java/com/civileg/app/domain/calculations/beam/BeamNoteArabic.kt",
            "src/main/java/com/civileg/app/domain/calculations/shearwall/ShearWallNoteArabic.kt",
            "src/main/java/com/civileg/app/domain/calculations/ecp/ECPStoreyDrift.kt",
            "src/main/java/com/civileg/app/domain/calculations/ecp/ECPFlatSlab.kt",
            "src/main/java/com/civileg/app/domain/calculations/wallopenings/ECPWallOpening.kt"
        )
        val ARABIC = Regex("[\\u0600-\\u06FF]")
        val REFERENCE = Regex("\\d+(?:-\\d+)+(?:-[A-Za-z])?")
    }
}
