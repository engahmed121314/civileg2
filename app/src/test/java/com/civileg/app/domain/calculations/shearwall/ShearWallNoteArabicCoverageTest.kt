package com.civileg.app.domain.calculations.shearwall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The wall page shows Arabic, so an engine note that nobody has worded yet must not reach it.
 *
 * The wording lives in [ShearWallNoteArabic] because the engines also feed the English PDF and the sheets.
 * That separation has one failure mode: a note added to an engine later would print in English and nobody
 * would notice until a user did. This test closes it. It reads the three engines behind the wall screen,
 * takes every `codeNotes.add(...)`, `warnings.add(...)`, `unassessed.add(...)` and every safety-check name,
 * and requires each one to be worded, or to be a citation line the page deliberately does not show.
 *
 * It fails per string, not on a count: a count tells you the page got shorter, this tells you which line
 * would print in English and where it lives. An emission whose argument is a variable rather than a literal
 * cannot be resolved from the source, so it must be listed in [variableSamples] with the text it can carry;
 * a new one that is not listed fails the test instead of slipping past it.
 */
class ShearWallNoteArabicCoverageTest {

    private val engines = listOf(
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPShearWall.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/aci/ACIShearWall.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCShearWall.kt"
    )

    /** The wall shear note one engine hands to another through `sbcShear.note` / `s.note`. */
    private val shearNoteSamples = listOf(
        "Wall shear, SBC 304-CR-18 11.5.4: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1.",
        "Wall shear, ACI 318-14 via SBC 304: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1.",
        "Wall shear, SBC 304-CR-18 18.10.4: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1. " +
            "The wall is taken as one of a group of vertical segments sharing a common lateral force, so the " +
            "group cap 0.66 Acv governs (18.10.4.4); the per-segment cap 0.83 Acw of the same clause is not applied."
    )

    /** Emissions whose argument is a variable, with the text each variable can carry. */
    private val variableSamples = mapOf(
        "tieNote" to listOf(
            "Cross ties (6-5-2-2-2): required where the distributed vertical steel exceeds 1% of the section " +
                "or the whole section is in compression (1.25 % provided); cross ties are not part of this page's output",
            "Cross ties (6-8-3-3-2 ج): required where the whole section is in compression (c >= Lw); " +
                "flexure did not run, and cross ties are not part of this page's output"
        ),
        "note" to shearNoteSamples,
        // The wall shear row's name is built at run time because it carries the factor 21.2.4.1 selected.
        "rowName" to listOf(
            "Wall shear Vu <= phi Vn (SBC 18.10.4, phi 0.60 per 21.2.4.1)",
            "Wall shear Vu <= phi Vn (ACI 318-14 via SBC 304 18.10.4, phi 0.75 per 21.2.4.1)",
            // A special or coupled wall that already fails at the table's 0.75 keeps its failing row when 21.2.4.1
            // could not be evaluated, so this name reaches the page as well.
            "Wall shear Vu <= phi Vn (SBC 18.10.4, phi 0.75; 21.2.4.1 not evaluated)"
        ),
        "it" to shearNoteSamples,
        "SW_SHEAR" to listOf(
            "ECP 203: Section 8-3 (Shear Walls) (clause not verified)",
            "ACI 318: Section 11.5 (Wall Shear) (clause not verified)",
            "SBC 304: 11.5.4 in-plane shear of walls"
        )
    )

    /** Shapes whose wording depends on the interpolated text, so the sample has to look like a real note. */
    private val samples = listOf(
        "Flexure capacity: " to "Flexure capacity: L/T flanged wall section is not modelled",
        "Flexure and axial: " to
            "Flexure and axial: special wall: placement of the concentrated end steel is not specified",
        "Cross ties not required (" to "Cross ties not required (6-5-2-2-2)",
        "Wall shear Vu <= phi Vn (" to "Wall shear Vu <= phi Vn (ACI 318-14 via SBC 304 18.10.4)",
        // The tie-spacing note is built from a value chosen at run time (the tie term is computed or not, depending on
        // whether the user entered a diameter), so the sample has to be a real note of the shape the scan reads: the
        // blank-diameter shape. The entered-diameter shape and the app's grade-branch shape are worded by the same
        // rule family and are pinned by ECPTieBarDiameterTermTest, which builds each note from the engine.
        "  Tie spacing s0 (6-8-2-3-2): " to
            "  Tie spacing s0 (6-8-2-3-2): the least of 8 x the smallest longitudinal bar = 128 mm, " +
            "24 x the tie bar diameter (not applied: no tie diameter is entered on this page), " +
            "half the smallest section dimension = 150 mm, and 150 mm. Of those, " +
            "8 x the smallest longitudinal bar governs, so 128 mm is an upper bound on s0."
    )

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    @Test
    fun `every engine note, check name and unassessed reason is worded or deliberately not shown`() {
        val unworded = mutableListOf<String>()
        for (path in engines) {
            val file = File(root, path)
            assertTrue("engine source is missing: $path", file.isFile)
            val src = file.readText()
            for (arg in emissionArgs(src) + checkNameArgs(src)) {
                val candidates = resolve(arg)
                if (candidates == null) {
                    unworded += "$path -> variable emission with no sample: ${arg.expression}"
                    continue
                }
                for (raw in candidates) {
                    if (raw.isBlank()) continue
                    if (raw.any { it.code in 0x0600..0x06FF }) continue
                    for (sample in fragments(raw)) {
                        if (ShearWallNoteArabic.note(sample) == sample) unworded += "$path -> $sample"
                    }
                }
            }
        }
        assertEquals(
            "these lines would print in English on the wall page:\n" + unworded.joinToString("\n"),
            0, unworded.size
        )
    }

    /**
     * The flexure models hand the page a reason instead of a result, and the page puts it inside a sentence.
     * Every reason either model can return has to be worded, or the Arabic sentence ends in English.
     */
    @Test
    fun `every flexure reason is worded`() {
        val reasons = mutableListOf<String>()
        for (path in engines) {
            val src = File(root, path).readText()
            for (re in listOf(Regex("Pair\\(null, \"([^\"]+)\"\\)"), Regex("SbcFlex\\(null, \"([^\"]+)\"\\)"))) {
                reasons += re.findAll(src).map { it.groupValues[1] }.toList()
            }
        }
        assertTrue("no flexure reason found: the scan is stale", reasons.isNotEmpty())
        val unworded = reasons.filter { reason ->
            val sentence = "Flexure capacity: $reason"
            val note = ShearWallNoteArabic.note(sentence)
            note == sentence || note!!.endsWith(reason)
        }
        assertEquals("these flexure reasons would print in English: $unworded", emptyList<String>(), unworded)
    }

    @Test
    fun `an unrecognised note is kept rather than lost`() {
        val unknown = "A note no wording covers."
        assertEquals(unknown, ShearWallNoteArabic.note(unknown))
    }

    @Test
    fun `no shown line carries the words not verified`() {
        val shown = ShearWallNoteArabic.notes(
            listOf(
                "ECP 203: Section 8-3 (Shear Walls) (clause not verified)",
                "ACI 318: Section 11.5 (Wall Shear) (clause not verified)",
                "SBC 304: 11.5.4 in-plane shear of walls"
            )
        )
        assertEquals(1, shown.size)
        assertTrue(shown.none { it.contains("not verified") || it.contains("لم يُتحقق") })
    }

    @Test
    fun `a note keeps its numbers and its clause`() {
        val ar = ShearWallNoteArabic.note("Lw = 3000 mm, bw = 200 mm, Hw = 9000 mm (3 stories)")
        assertNotNull(ar)
        assertTrue(ar!!, ar.contains("3000") && ar.contains("200") && ar.contains("9000"))
        val min = ShearWallNoteArabic.note("Minimum wall thickness 120 mm (6-5-1-1)")
        assertNotNull(min)
        assertTrue(min!!, min.contains("120") && min.contains("6-5-1-1"))
    }

    @Test
    fun `the check names and the unassessed reasons are worded too`() {
        assertEquals(
            "الانحناء: Mu ≤ Mn (توافق التشكّل)",
            ShearWallNoteArabic.checkName("Flexure Mu <= Mn (strain compatibility)")
        )
        assertEquals(
            "قص الحائط Vu ≤ phi Vn (SBC 18.10.4)",
            ShearWallNoteArabic.checkName("Wall shear Vu <= phi Vn (SBC 18.10.4)")
        )
        val reason = ShearWallNoteArabic.reason(
            "Coupling beam (SBC 304 18.10.7): the beam demand is not computed from the wall analysis"
        )
        assertTrue(reason, reason.contains("18.10.7") && !reason.contains("not computed"))
    }

    // ── source scanning ─────────────────────────────────────────────────────────────────

    /** One call argument: a literal already built into the note text, or the expression the engine passes. */
    private class Arg(val literal: Boolean, val text: String, val expression: String)

    private fun resolve(arg: Arg): List<String>? {
        if (arg.literal) return listOf(samples.firstOrNull { arg.text.startsWith(it.first) }?.second ?: arg.text)
        val key = arg.expression.substringAfterLast('.').substringAfterLast('?').trim()
        return variableSamples[key]
    }

    private fun emissionArgs(src: String): List<Arg> =
        Regex("""(?:warnings|codeNotes|unassessed)\.add\(""").findAll(src)
            .map { argument(src, it.range.last + 1) }.toList()

    private fun checkNameArgs(src: String): List<Arg> =
        Regex("""ShearWallSafetyCheck\(""").findAll(src)
            .map { argument(src, it.range.last + 1) }.toList()

    /**
     * A call whose argument is an `if / else` chain builds several notes, and the source hands them over as
     * one run of literals. Splitting on the sentences those branches start with keeps each of them a sample
     * of its own, so a branch nobody worded is caught instead of being glued to a worded neighbour.
     */
    private val branchStart = Regex("""(?=(?:Special boundary element|Boundary elements \())""")

    private fun fragments(sample: String): List<String> =
        branchStart.split(sample).map { it.trim() }.filter { it.isNotEmpty() }

    private val printf = Regex("""%[-+0,(]*\d*(?:\.\d+)?([dfseEgGxX%])""")

    /** `%.2f` becomes 1.2 and `%d` becomes 1, so a formatted note reads like the text the engine emits. */
    private fun sampleValues(s: String): String = printf.replace(s) { m ->
        when (m.groupValues[1]) {
            "%" -> "%"
            "d" -> "1"
            "f" -> "1.2"
            "s" -> "X"
            else -> "1"
        }
    }

    /**
     * Reads one call argument. A literal is returned with `$x` and `${...}` replaced by 0, `%` placeholders
     * replaced by sample values, and concatenation joined; anything else is returned as its own expression
     * text so the caller can look it up.
     */
    /**
     * Leading whitespace and comments are not part of the argument. A comment can carry the very comma the scan
     * splits on, so skipping it here is what keeps a commented argument resolvable.
     */
    private fun skipSpaceAndComments(src: String, from: Int): Int {
        var i = from
        while (i < src.length) {
            when {
                src[i].isWhitespace() -> i++
                src.startsWith("//", i) -> {
                    val e = src.indexOf('\n', i)
                    i = if (e < 0) src.length else e + 1
                }
                src.startsWith("/*", i) -> {
                    val e = src.indexOf("*/", i)
                    i = if (e < 0) src.length else e + 2
                }
                else -> return i
            }
        }
        return i
    }

    private fun argument(src: String, from: Int): Arg {
        var i = skipSpaceAndComments(src, from)
        val start = i
        val sb = StringBuilder()
        var depth = 0
        var inString = false
        var template = 0
        var sawString = false
        var justClosed = false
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
                if (c == '"') { inString = false; justClosed = true; i++; continue }
                if (c == '$' && i + 1 < src.length && src[i + 1] == '{') { template = 1; i += 2; continue }
                if (c == '$' && i + 1 < src.length && (src[i + 1].isLetter() || src[i + 1] == '_')) {
                    var k = i + 1
                    while (k < src.length && (src[k].isLetterOrDigit() || src[k] == '_')) k++
                    sb.append("0"); i = k; continue
                }
                sb.append(c); i++; continue
            }
            // A bare variable in first position ends at the same top-level comma a literal does. Without this the
            // scan slid past the variable and checked the next literal argument instead, so a name built at run
            // time was checked as the unit string next to it.
            if (depth == 0 && (c == ',' || c == ')')) break
            when (c) {
                '"' -> { inString = true; sawString = true; i++ }
                '(' -> { depth++; i++ }
                ')' -> { if (depth == 0) break else { depth--; i++ } }
                else -> i++
            }
        }
        return Arg(sawString, sampleValues(sb.toString()), src.substring(start, i).trim())
    }
}
