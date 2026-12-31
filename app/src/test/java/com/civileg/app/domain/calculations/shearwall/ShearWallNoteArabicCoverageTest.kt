package com.civileg.app.domain.calculations.shearwall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
        "Wall shear, SBC 304 11.5.4: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1.",
        "Wall shear, ACI 318 via SBC 304: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1.",
        "Wall shear, SBC 304 18.10.4: d = 0.8 lw = 2400 mm, Vn = 500.0 kN (cap 700.0 kN), " +
            "phi*Vn(0.75) = 375.0 kN vs Vu = 300.0 kN. Entered strength used as f'c, lambda = 1. " +
            "The wall is taken as one of a group of vertical segments sharing a common lateral force, so the " +
            "group cap 0.66 Acv governs (18.10.4.4). The same clause caps any one vertical segment at 0.83 Acw; " +
            "a wall entered as a single segment has Acw = Acv, so that cap is the higher of the two and does not " +
            "govern here.",
        // 21.2.4.1 selects the factor, so the note carries a branch this list did not cover: the 0.60 case and the
        // evaluated 0.75 case, each ending in the sentence that the formation is this app's reading.
        "Wall shear, SBC 304 18.10.4: d = 0.8 lw = 3200 mm, Vn = 2000.0 kN (cap 5000.0 kN), " +
            "phi*Vn(0.60) = 1200.0 kN vs Vu = 800.0 kN. Entered strength used as f'c, lambda = 1." +
            " SBC 304 21.2.4.1: Vn = 2000.0 kN is below the shear at the nominal moment strength, so phi = 0.60, " +
            "and the steel was sized at 0.60 because the condition held at the 0.75 design. The clause states " +
            "the condition in words and gives no formation for it; the shear at the nominal moment strength is " +
            "taken here as Mn x Vu / Mu = 20000.0 x 800.0 / 3000.0 = 5333.3 kN, this app's reading of it.",
        "Wall shear, ACI 318 via SBC 304: d = 0.8 lw = 3200 mm, Vn = 2000.0 kN (cap 5000.0 kN), " +
            "phi*Vn(0.75) = 1500.0 kN vs Vu = 800.0 kN. Entered strength used as f'c, lambda = 1." +
            " SBC 304 21.2.4.1 evaluated: the clause states the condition in words and gives no formation " +
            "for it; the shear at the nominal moment strength is taken here as Mn x Vu / Mu = 2000.0 x 800.0 / " +
            "3000.0 = 533.3 kN, this app's reading of it, and Vn = 2000.0 kN is not below that, so phi = 0.75."
    )

    /** Emissions whose argument is a variable, with the text each variable can carry. */
    private val variableSamples = mapOf(
        // "tieNote" was listed here with the two cross-tie note texts. The engine builds those notes as literals now,
        // so the scan reads the text itself and there is nothing left to sample; the entry went with the variable.
        "note" to shearNoteSamples,
        // The wall shear row's name is built at run time because it carries the factor 21.2.4.1 selected.
        "rowName" to listOf(
            "Wall shear Vu <= phi Vn (SBC 18.10.4, phi 0.60 per 21.2.4.1)",
            "Wall shear Vu <= phi Vn (ACI 318 via SBC 304 18.10.4, phi 0.75 per 21.2.4.1)"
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
        // "Cross ties not required (" was here. That row is gone: it could only pass, and it stood on exactly the
        // wall that needed no ties. Both cross-tie cases are notes now, and the engine emits them as literals.
        "Wall shear Vu <= phi Vn (" to "Wall shear Vu <= phi Vn (ACI 318 via SBC 304 18.10.4)"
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

    /**
     * The sample a band note is checked with has to sit inside the band the note names, or the harness is
     * asserting a sentence against a state the engine cannot produce. Read from the engine's own literals rather
     * than from a copy typed here, so a band that is re-worded or re-banded is covered by the same check.
     */
    @Test
    fun `a band note is sampled with a ratio its own band allows`() {
        val src = File(root, "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPShearWall.kt").readText()
        val bands = emissionArgs(src)
            .filter { it.literal && it.text.startsWith("Coupling beam (6-8-3-7") && it.text.contains("Ln/h = ") }
        assertEquals("the three band notes are the ones this checks: $bands", 3, bands.size)
        for (arg in bands) {
            val ratio = Regex("""Ln/h = (\S+?),""").find(arg.text)?.groupValues?.get(1)?.toDoubleOrNull()
            assertNotNull("this band note carries no ratio: ${arg.text}", ratio)
            when {
                arg.text.contains("at or above 4") ->
                    assertTrue("sampled below its own band: ${arg.text}", ratio!! >= 4.0)
                arg.text.contains("at or below 2") ->
                    assertTrue("sampled above its own band: ${arg.text}", ratio!! <= 2.0)
                arg.text.contains("between 2 and 4") ->
                    assertTrue("sampled outside its own band: ${arg.text}", ratio!! > 2.0 && ratio < 4.0)
            }
        }
    }

    @Test
    fun `an unrecognised note is kept rather than lost`() {
        val unknown = "A note no wording covers."
        assertEquals(unknown, ShearWallNoteArabic.note(unknown))
    }

    /**
     * An English note may name a clause item by its Arabic letter: the ductile cross-tie clause is 6-8-3-3-2 ج.
     * The wording pass used to return every line containing an Arabic letter untouched, so that note - and the row
     * that carried the same clause - printed in English on the Arabic page.
     *
     * What is asserted is that the note is worded, not that the letter survived. An assertion on the letter can be
     * satisfied by typing the letter into the English string, which is the defect and not the fix; so the line has
     * to come back Arabic, keep the clause number, and keep none of the English sentence.
     */
    @Test
    fun `a note that names an Arabic item letter is worded in both languages`() {
        val english = "Cross ties (6-8-3-3-2 ج): 0.26 % of the section is distributed vertical steel, not above " +
            "the 1.00 % beyond which the clause requires closed cross ties; no cross ties are required for this " +
            "wall, and this page does not schedule them"
        val ar = ShearWallNoteArabic.note(english)
        assertNotNull("a note naming an item letter came back unworded", ar)
        assertNotEquals(english, ar)
        assertTrue("the Arabic line lost the clause number: $ar", ar!!.contains("6-8-3-3-2"))
        assertTrue("the Arabic line kept the English sentence: $ar", !ar.contains("no cross ties are required"))
        assertTrue("the Arabic line is not Arabic: $ar", ar.any { it.code in 0x0600..0x06FF })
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
            ShearWallNoteArabic.checkName("Flexure Mu <= Mn (strain compatibility)", arabic = true)
        )
        assertEquals(
            "قص الحائط Vu ≤ phi Vn (SBC 18.10.4)",
            ShearWallNoteArabic.checkName("Wall shear Vu <= phi Vn (SBC 18.10.4)", arabic = true)
        )
        val reason = ShearWallNoteArabic.reason(
            "Coupling beam (SBC 304 18.10.7): the beam demand is not computed from the wall analysis", arabic = true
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
        (Regex("""(?:warnings|codeNotes|unassessed)\.add\(""").findAll(src)
            .map { argument(src, it.range.last + 1) } +
            // The basis lines reach the page through the same Arabic list as the notes, so they are scanned here too:
            // an unworded basis would print in English beside a verdict the user is meant to check.
            Regex("""basisNotes = listOf\(""").findAll(src)
                .map { argument(src, it.range.last + 1) }).toList()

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

    /**
     * `%.2f` becomes a number the sentence it sits in can be true of, and `%d` becomes 1, so a formatted note
     * reads like the text the engine emits.
     *
     * The number used to be 1.2 for every placeholder, and that turned a band note into a contradiction: the
     * sentence for Ln/h at or above 4 was sampled as "Ln/h = 1.2, at or above 4", which is not a state the page
     * can reach - the engine picks one of three literals by the band - and the failure it produced read as a page
     * defect rather than a harness sample. A ratio is now taken from the band the sentence itself names, so the
     * sample cannot contradict the text it is checking.
     */
    private fun sampleValues(s: String): String {
        val ratio = when {
            s.contains("at or above 4") -> "4.00"
            s.contains("at or below 2") -> "1.20"
            s.contains("between 2 and 4") -> "3.00"
            else -> null
        }
        return printf.replace(s) { m ->
            when (m.groupValues[1]) {
                "%" -> "%"
                "d" -> "1"
                "f" -> ratio ?: "1.2"
                "s" -> "X"
                else -> "1"
            }
        }
    }

    /**
     * Reads one call argument. A literal is returned with `$x` and `${...}` replaced by 0, `%` placeholders
     * replaced by sample values, and concatenation joined; anything else is returned as its own expression
     * text so the caller can look it up.
     */
    private fun argument(src: String, from: Int): Arg {
        var i = from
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
            if (justClosed && depth == 0 && (c == ',' || c == ')')) break
            when (c) {
                '"' -> { inString = true; sawString = true; i++ }
                '(' -> { depth++; i++ }
                ')' -> { if (depth == 0) break else { depth--; i++ } }
                else -> i++
            }
        }
        return Arg(sawString, sampleValues(sb.toString()), src.substring(from, i).trim())
    }
}
