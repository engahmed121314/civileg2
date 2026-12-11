package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The beam page shows Arabic, so an engine note that nobody has worded yet must not reach it.
 *
 * The wording lives in [BeamNoteArabic], next to the engines rather than inside them, because the engines
 * also feed the English PDF and sheets. That separation has one failure mode: a note added to an engine
 * later would print in English and nobody would notice until a user did. This test closes it. It reads the
 * engine sources, takes the text of every `warnings.add(...)` and `codeNotes.add(...)` call, and requires
 * each one to be either worded by [BeamNoteArabic] or deliberately not shown. Add a note to any of these
 * engines without wording it, and this goes red.
 *
 * A string the engine already composes in Arabic is covered by construction, so it is skipped. Interpolated
 * values are replaced by 0 before the lookup, which is enough for the wording to be found; the two shapes
 * whose wording depends on the interpolated text itself carry a sample.
 */
class BeamNoteArabicCoverageTest {

    /**
     * Every list a note is added to in these engines. The engines do not all take the same receiver: two take
     * [warnings] and [codeNotes] as parameters, and the rest build a local list first, which the old scan did not
     * read at all, so a note added there reached the page in English with nothing to catch it.
     */
    private val noteLists = listOf("warnings", "codeNotes", "codeNotesList", "allWarnings", "notes")

    private val addCall = Regex("""\b([A-Za-z_][A-Za-z0-9_]*)\.(add|addAll)\(""")

    private val plusAssign = Regex("""\b([A-Za-z_][A-Za-z0-9_]*)\s*\+=""")

    private val engines = listOf(
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/BeamDesignEngine.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/BeamDesignEngine_Part2.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBarLayout.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/utils/BeamShearCodeReview.kt"
    )

    /** Shapes whose wording depends on the interpolated text, so the sample has to look like a real note. */
    private val samples = listOf(
        "Bar layout: " to "Bar layout: 3 dia 16: one row of 3 (3 fit per row at 25 mm clear)",
        "SBC 304-CR-18 18.6.2.1(b): beam width " to
            "SBC 304-CR-18 18.6.2.1(b): beam width 300mm against the limit 400mm " +
            "(lesser of 0.3h = 400mm and 250mm): below the limit"
    )

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    @Test
    fun `every engine note is worded or deliberately not shown`() {
        val unworded = mutableListOf<String>()
        for (path in engines) {
            val file = File(root, path)
            assertTrue("engine source is missing: $path", file.isFile)
            for (raw in emissionSamples(file.readText())) {
                if (raw.isBlank()) continue
                if (raw.any { it.code in 0x0600..0x06FF }) continue
                val sample = samples.firstOrNull { raw.startsWith(it.first) }?.second ?: raw
                if (BeamNoteArabic.note(sample) == sample) unworded += "$path -> $raw"
            }
        }
        assertEquals("these engine notes have no wording and would print in English:\n" + unworded.joinToString("\n"), 0, unworded.size)
    }

    @Test
    fun `every note-producing call shape is one this scan reads`() {
        val unknown = mutableListOf<String>()
        for (path in engines) {
            val src = File(root, path).readText()
            fun lineOf(index: Int) = src.take(index).count { it == '\n' } + 1
            for (m in addCall.findAll(src)) {
                val recv = m.groupValues[1]
                if (recv in noteLists) continue
                if (!recv.contains("note", ignoreCase = true) && !recv.contains("warn", ignoreCase = true)) continue
                unknown += "$path:${lineOf(m.range.first)} -> $recv.${m.groupValues[2]}("
            }
            for (m in plusAssign.findAll(src)) {
                val recv = m.groupValues[1]
                if (recv in noteLists) continue
                if (!recv.contains("note", ignoreCase = true) && !recv.contains("warn", ignoreCase = true)) continue
                unknown += "$path:${lineOf(m.range.first)} -> $recv +="
            }
        }
        assertEquals(
            "this scan does not read these note-producing call shapes, so a note added there would reach the " +
                "page in English with nothing to catch it. Add the receiver to noteLists and word what it carries:\n" +
                unknown.joinToString("\n"),
            0, unknown.size
        )
    }

    @Test
    fun `every safety-check name on the beam page is worded`() {
        val source = File(root, "app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt").readText()
        val beam = source.substringAfter("fun designBeam(").substringBefore("\n    fun ")
        val names = Regex("""DesignSafetyCheck\(\s*"((?:[^"\\]|\\.)*)"""").findAll(beam).map { it.groupValues[1] }.toList()
        assertTrue("no safety checks found in designBeam: the scan is stale", names.isNotEmpty())
        val unworded = names.filter { BeamNoteArabic.checkName(it) == it }
        assertEquals("these safety-check names would print in English: $unworded", emptyList<String>(), unworded)
    }

    /**
     * The first argument of every `warnings.add(` / `codeNotes.add(` call, with `$x` and `${...}` replaced
     * by 0 and string concatenation joined, so the result reads like the note the engine builds.
     */
    private fun emissionSamples(src: String): List<String> {
        val out = mutableListOf<String>()
        for (m in Regex("""(?:""" + noteLists.joinToString("|") + """)(?:\.add|\.addAll)\(""").findAll(src)) {
            var i = m.range.last + 1
            val sb = StringBuilder()
            var depth = 0
            var inString = false
            var template = 0
            while (i < src.length) {
                val c = src[i]
                if (template > 0) {
                    if (c == '{') template++
                    if (c == '}') {
                        template--
                        if (template == 0) { sb.append("0"); i++; continue }
                    }
                    i++; continue
                }
                if (inString) {
                    if (c == '\\') { i += 2; continue }
                    if (c == '"') { inString = false; i++; continue }
                    if (c == '$' && i + 1 < src.length && src[i + 1] == '{') { template = 1; i += 2; continue }
                    if (c == '$' && i + 1 < src.length && (src[i + 1].isLetter() || src[i + 1] == '_')) {
                        var k = i + 1
                        while (k < src.length && (src[k].isLetterOrDigit() || src[k] == '_')) k++
                        sb.append("0"); i = k; continue
                    }
                    sb.append(c); i++; continue
                }
                when (c) {
                    '"' -> { inString = true; i++ }
                    '(' -> { depth++; i++ }
                    ')' -> { if (depth == 0) break else { depth--; i++ } }
                    else -> i++
                }
            }
            out += sb.toString()
        }
        for (m in Regex("""(?:""" + noteLists.joinToString("|") + """)\s*\+=\s*\"""").findAll(src)) {
            var i = m.range.last
            val sb = StringBuilder()
            var inString = false
            var template = 0
            while (i < src.length) {
                val c = src[i]
                if (template > 0) {
                    if (c == '{') template++
                    if (c == '}') { template--; if (template == 0) { sb.append("0"); i++; continue } }
                    i++; continue
                }
                if (inString) {
                    if (c == '\\') { i += 2; continue }
                    if (c == '"') break
                    if (c == '$' && i + 1 < src.length && src[i + 1] == '{') { template = 1; i += 2; continue }
                    sb.append(c); i++; continue
                }
                if (c == '"') { inString = true; i++ } else i++
            }
            out += sb.toString()
        }
        return out
    }
}
