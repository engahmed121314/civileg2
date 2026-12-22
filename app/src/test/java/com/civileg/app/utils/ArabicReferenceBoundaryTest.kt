package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The clause references the engines print are held in written order at the one boundary both surfaces cross, not
 * string by string.
 *
 * The rule itself lives in [ArabicClauseRefs] and is applied in two places: [PdfTextSegmenter.buildMixedParagraph]
 * for the PDF and `arabicUiText` for the screen. This guard reads the Arabic notes out of the sources and asks the
 * helper about each one, so a new note is covered the day it is written rather than the day someone remembers to
 * mark it. The number of notes it must find is asserted too: a scan that finds nothing proves nothing.
 */
class ArabicReferenceBoundaryTest {

    @Test
    fun everyArabicNoteInTheSourcesComesOutProtected() {
        val failures = mutableListOf<String>()
        var notes = 0
        var references = 0
        for (file in mainSources()) {
            for ((line, literal) in literals(file)) {
                notes++
                references += ArabicClauseRefs.references(literal).size
                val open = ArabicClauseRefs.unprotected(ArabicClauseRefs.isolate(literal))
                if (open.isNotEmpty()) failures += "${file.name}:$line still prints $open in reverse"
            }
        }
        assertTrue("the scan found $notes Arabic notes; it must find the whole sweep", notes >= 300)
        assertTrue("the scan found $references references; it must find the real ones", references >= 300)
        assertTrue(
            "notes still leave the boundary unprotected (${failures.size}):\n" + failures.joinToString("\n"),
            failures.isEmpty()
        )
    }

    @Test
    fun theMarksAlreadyInTheSourcesAreKeptAndOnlyMarksAreAdded() {
        var marked = 0
        var completed = 0
        val rewritten = mutableListOf<String>()
        for (file in mainSources()) {
            for ((line, literal) in literals(file)) {
                if (!literal.any { it in MARKS }) continue
                marked++
                val after = ArabicClauseRefs.isolate(literal)
                // The marks are invisible and carry no meaning: strip them and the note must be the same note. A note
                // that was marked by hand and missed a reference is completed, not rewritten, so it is counted.
                if (after != literal) completed++
                if (after.filter { it != ArabicClauseRefs.LRM } != literal.filter { it != ArabicClauseRefs.LRM }) {
                    rewritten += "${file.name}:$line"
                }
            }
        }
        assertTrue("the scan found only $marked marked notes; the sweep has more", marked >= 80)
        assertEquals("marked notes had text changed, not only marks added: $rewritten", emptyList<String>(), rewritten)
        assertTrue("no hand-marked note needed completing, so the sweep is not what was measured", completed > 0)
    }

    @Test
    fun aReferenceTravelsInOneLatinRunCarryingItsOwnHyphen() {
        val runs = PdfTextSegmenter.segmentForTest(ArabicClauseRefs.isolate("بند 6-8 من الكود المصري"))
        val reference = runs.filter { it.first.contains("6-8") }
        assertEquals("the reference did not stay in one run: $runs", 1, reference.size)
        assertTrue("the reference was handed to the Arabic font: $runs", !reference.single().second)
        assertTrue("the run lost its marks: $runs", reference.single().first.contains("\u200e6-8\u200e"))
        assertTrue(
            "the hyphen was left in an Arabic run, where the font draws it as an empty box: $runs",
            runs.none { it.second && it.first.contains('-') }
        )
    }

    @Test
    fun anArabicRunNeverTakesACharacterItsFontCannotDraw() {
        val runs = PdfTextSegmenter.segmentForTest("بند (6-8)/2 من الكود")
        val arabic = runs.filter { it.second }.joinToString("") { it.first }
        for (c in "()-/") {
            assertTrue("$c rides in the Arabic run: $runs", !arabic.contains(c))
        }
    }

    @Test
    fun bothSurfacesCallTheOneHelper() {
        val pdf = source("src/main/java/com/civileg/app/utils/PdfTextSegmenter.kt").readText()
        assertTrue("the PDF boundary does not isolate", pdf.contains("ArabicClauseRefs.isolate("))
        val screen = source("src/main/java/com/civileg/app/ui/theme/ArabicUiTypography.kt").readText()
        assertTrue("the screen boundary does not isolate", screen.contains("ArabicClauseRefs.isolate("))
    }

    /** Normal string literals carrying Arabic and a dashed reference, with Kotlin escapes resolved. */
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

    private fun mainSources(): List<File> = source("src/main/java").walkTopDown()
        .filter { it.isFile && it.name.endsWith(".kt") }
        .sortedBy { it.path }
        .toList()

    private fun source(relative: String): File {
        var dir: File? = File("").absoluteFile
        repeat(4) {
            for (prefix in listOf("", "app/")) {
                val candidate = File(dir, prefix + relative)
                if (candidate.exists()) return candidate
            }
            dir = dir?.parentFile
        }
        error("cannot find $relative from ${File("").absolutePath}")
    }

    private companion object {
        val MARKS = setOf('\u200e', '\u200f', '\u2066', '\u2067', '\u2068', '\u2069')
        val ARABIC = Regex("[\\u0600-\\u06FF]")
        val REFERENCE = Regex("\\d+(?:-\\d+)+(?:-[A-Za-z])?")
    }
}
