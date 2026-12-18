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

    private val engines = listOf(
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBarLayout.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/utils/BeamShearCodeReview.kt"
    )

    /** Shapes whose wording depends on the interpolated text, so the sample has to look like a real note. */
    private val samples = listOf(
        "Bar layout: " to "Bar layout: 3 dia 16: one row of 3 (3 fit per row at 25 mm clear)",
        "SBC 304-CR 18.6.2.1(b): beam width " to
            "SBC 304-CR 18.6.2.1(b): beam width 300mm against the limit 400mm " +
            "(lesser of 0.3h = 400mm and 250mm): below the limit"
    )

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    @Test
    fun `every engine note is worded or deliberately not shown`() {
        val unworded = mutableListOf<String>()
        val unsampled = mutableListOf<String>()
        for (path in engines) {
            val file = File(root, path)
            assertTrue("engine source is missing: $path", file.isFile)
            for (raw in emissionSamples(file.readText())) {
                if (raw.isBlank()) continue
                if (raw.any { it.code in 0x0600..0x06FF }) continue
                val known = samples.firstOrNull { raw.startsWith(it.first) }
                // A note whose text was built around an interpolated value renders that value as 0 here, and its
                // wording may depend on the text itself. When no sample covers such a note the lookup below can
                // only fail, so it is reported as a missing sample rather than as a missing wording - the two are
                // different faults and the old single assertion named the wrong one.
                val interpolating = raw.contains(" 0") || raw.contains("=0") || raw.contains("(0")
                if (known == null && interpolating) {
                    unsampled += "$path -> $raw"
                    continue
                }
                val sample = known?.second ?: raw
                if (BeamNoteArabic.note(sample) == sample) unworded += "$path -> $raw"
            }
        }
        // Two assertions, two messages: one names a note the sample table does not cover, the other names a note
        // the map does not word. A failure that names the wrong subsystem costs the next person the same hour.
        assertEquals(
            "these notes carry an interpolated value and no entry in `samples` covers them, so their wording " +
                "cannot be checked - add a sample for each:\n" + unsampled.joinToString("\n"),
            0, unsampled.size
        )
        assertEquals(
            "these engine notes have no wording in BeamNoteArabic and would print in English:\n" +
                unworded.joinToString("\n"),
            0, unworded.size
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
        for (m in Regex("""(?:warnings|codeNotes)\.add\(""").findAll(src)) {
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
        return out
    }
}
