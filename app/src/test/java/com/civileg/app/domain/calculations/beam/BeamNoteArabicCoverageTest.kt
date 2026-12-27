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
 * This test reads source text. It executes no engine - not the per-code ones and not CalculatorEngine - so what it
 * proves is that the notes these engines emit are worded, not that CalculatorEngine.designBeam reaches them. The
 * production path is covered by the design tests that call it, and its own safety-check names are scanned by the
 * second test below. Stated here because a green from this file has been cited as if it covered the page's path.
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
        "app/src/main/java/com/civileg/app/domain/calculations/utils/BeamShearCodeReview.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCAdvancedBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPAdvancedBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIAdvancedBeam.kt"
    )

    /**
     * How many engine notes still have no wording: a ceiling, not a target.
     *
     * The three advanced-beam engines joined this test at a baseline rather than at zero, because their notes are
     * hundreds of lines and a cliff would have blocked every other fix behind one large translation. The number is
     * what the engines read when they joined: SBCAdvancedBeam is at zero, and the remainder is ECPAdvancedBeam and
     * ACIAdvancedBeam. It only ratchets down - word a note and lower it in the same commit; add a note without
     * wording it and this goes red.
     */
    private val BASELINE_UNWORDED = 46

    /** Shapes whose wording depends on the interpolated text, so the sample has to look like a real note. */
    private val samples = listOf(
        "Bar layout: " to "Bar layout: 3 dia 16: one row of 3 (3 fit per row at 25 mm clear)",
        "SBC 304 18.6.2.1(b): beam width " to
            "SBC 304 18.6.2.1(b): beam width 300mm against the limit 400mm " +
            "(lesser of 0.3h = 400mm and 250mm): below the limit",
        "Load Combination: " to "Load Combination: Dead + Live Load (1.4D+1.6L / 1.2D+1.6L)",
        "Beam Type: " to "Beam Type: Simply Supported Beam",
        "Concrete cover: " to
            "Concrete cover: 40mm (SBC 304 §20.6.1.3.1 - exposed to weather, Dia 18 to Dia 50)"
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
                // A sample with no letter in it is not a note: it is a call whose sentence is built from named halves
                // (an engine that holds one val per language adds them together), which this scan reads as "0 / 0".
                // Counting that as an unworded English note would be a false positive in the direction that hides the
                // real question - whether the sentence itself is worded - so it is skipped, and the halves are checked
                // where they are written.
                if (raw.none { it.isLetter() }) continue
                val sample = samples.firstOrNull { raw.startsWith(it.first) }?.second ?: raw
                if (BeamNoteArabic.note(sample) == sample) unworded += "$path -> $raw"
            }
        }
        assertTrue(
            "these engine notes have no wording and would print in English:\n" + unworded.joinToString("\n") +
                "\n" + unworded.size + " unworded, against a baseline of " + BASELINE_UNWORDED,
            unworded.size <= BASELINE_UNWORDED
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
