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
        "app/src/main/java/com/civileg/app/domain/calculations/utils/BeamShearCodeReview.kt",
        // The advanced engines and the two detailing helpers were outside this scan, and a warning added to any of
        // them printed in English on the Arabic card with the guard green - the seismic stirrup note went in that way.
        // The three advanced engines are where the volume is: 49 emission sites in SBCAdvancedBeam, 75 in
        // ECPAdvancedBeam and 11 in ACIAdvancedBeam at the commit that added them here. BeamBentUpBars and BeamRowFit
        // emit none today; they are listed so the first note either of them gains is covered without anyone having to
        // remember this file exists.
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCAdvancedBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPAdvancedBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIAdvancedBeam.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBentUpBars.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/beam/BeamRowFit.kt"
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
