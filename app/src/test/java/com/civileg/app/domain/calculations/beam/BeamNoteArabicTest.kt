package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The beam page shows Arabic, and each note names the clause it comes from.
 *
 * These cases pin the three things the page depends on: a note keeps its numbers when it is worded in
 * Arabic, a note that is the app's own says so instead of borrowing a clause, and a line that carries
 * nothing but a clause number is not shown at all.
 */
class BeamNoteArabicTest {

    @Test
    fun `a clause note keeps its numbers and names the clause`() {
        val ar = BeamNoteArabic.note(
            "q_cu(uncracked) = 0.731 MPa [Eq.4-29]"
        )
        // The reference carries U+200E on both sides, as every clause reference in this file does: inside an
        // Arabic run the shaper draws an unwrapped "4-29" as "29-4". ArabicReferenceOrderTest is the guard for
        // the whole sweep; this case pins the wording of the note that carries the equation number.
        assertEquals("q_cu (غير متشققة) = 0.731 ميجاباسكال [ECP 203 معادلة \u200e4-29\u200e]", ar)
    }

    @Test
    fun `the over-reinforced warning keeps both K values and its clause`() {
        val ar = BeamNoteArabic.note(
            "Section is over the single-reinforcement limit (K=0.1234 > K_max=0.1111 = Rmax/gamma_c, " +
                "ECP 203 Table 4-1 and Eq 4-4; fy between table rows interpolated). " +
                "Compression steel required (Eq 4-6, 4-7) "
        )!!
        assertTrue(ar, ar.contains("K=0.1234"))
        assertTrue(ar, ar.contains("K_max=0.1111"))
        assertTrue(ar, ar.contains("4-1"))
    }

    @Test
    fun `the compression-steel refusal is worded in Arabic and is not the over-reinforced warning`() {
        // The card prints this sentence in place of a bar count when the engine refuses the row, so it is the one note
        // the page shows without a warning beside it. BeamNoteArabicCoverageTest does not reach it: that test reads
        // warnings.add and codeNotes.add, and this sentence travels in placementProblem. The case is here deliberately.
        val ar = BeamNoteArabic.note(
            "Section needs compression steel: K = 0.1234 is over the singly reinforced limit K_max = 0.0912 " +
                "at fcu = 25 N/mm2 and fy = 500 N/mm2 (ECP 203 4-2-1-2-د, Table 4-1 and Eq 4-4). No steel is " +
                "issued for this row: the design needs a doubly reinforced section, which this path does not design."
        )!!
        assertTrue(ar, ar.contains("K = 0.1234"))
        assertTrue(ar, ar.contains("K_max = 0.0912"))
        assertTrue(ar, ar.contains("25"))
        assertTrue(ar, ar.contains("500"))
        assertTrue(ar, ar.contains("لا يُصدر تسليح"))

        // Different sentences, so they must not share wording: the warning asks for compression steel, the refusal
        // says none was issued.
        val warning = BeamNoteArabic.note(
            "Section is over the single-reinforcement limit (K=0.1234 > K_max=0.1111 = Rmax/gamma_c, " +
                "ECP 203 Table 4-1 and Eq 4-4; fy between table rows interpolated). " +
                "Compression steel required (Eq 4-6, 4-7) "
        )
        assertNotEquals(ar, warning)
    }

    @Test
    fun `a bar-layout note is worded as an app assumption, not as a code rule`() {        val ar = BeamNoteArabic.note(
            "Bar layout: 3 dia 16: one row of 3 (3 fit per row at 25 mm clear)"
        )!!
        assertTrue(ar, ar.contains("افتراض تطبيقي وليس اشتراطاً من الكود"))
        assertTrue(ar, ar.contains("3"))
    }

    @Test
    fun `a clause-only citation line is not shown`() {
        assertNull(BeamNoteArabic.note("ECP 203: Section 4-2-1 (clause not verified)"))
        assertNull(BeamNoteArabic.note("ECP 203: Section 4-2-2 (clause not verified)"))
    }

    @Test
    fun `a bar alternative with no clause behind it is not shown`() {
        assertNull(BeamNoteArabic.note("Economical: 4Ø12 (82%)"))
        assertNull(BeamNoteArabic.note("Safest: 2Ø25 (97%)"))
    }

    @Test
    fun `an unrecognised note is kept rather than lost`() {
        // Not an engine note: every engine note is worded, which the coverage test enforces. This is the map's fallback.
        val unknown = "A note no wording covers."
        assertEquals(unknown, BeamNoteArabic.note(unknown))
    }

    @Test
    fun `no shown note carries the words not verified`() {
        val shown = BeamNoteArabic.notes(
            listOf(
                "ECP 203: Section 4-2-1 (clause not verified)",
                "Minimum reinforcement applied per ECP 203 4-2-1-2-h item 1, Eq 4-9 (ratios on b x d)"
            )
        )
        assertEquals(1, shown.size)
        assertTrue(shown.none { it.contains("not verified") || it.contains("لم يُتحقق") })
    }

    @Test
    fun `a failed shear-review row keeps its numbers, its clause and its Arabic redesign`() {
        val ar = BeamNoteArabic.note(
            "Web steel per unit length: 0.60 mm2/mm; limit 0.40. " +
                "Increase link area/legs or reduce spacing [4-40]"
        )!!
        assertTrue(ar, ar.contains("0.60"))
        assertTrue(ar, ar.contains("0.40"))
        assertTrue(ar, ar.contains("[4-40]"))
        assertTrue(ar, ar.contains("زد مساحة الكانة"))
    }

    @Test
    fun `an unresolved item is worded as the app assumption it is, not as a bare warning`() {
        val ar = BeamNoteArabic.note(
            "PRELIMINARY: Confirm ordinary nonprestressed gravity beam applicability, " +
                "no torsion/seismic design requirement"
        )!!
        assertTrue(ar, ar.contains("افتراض تطبيقي وليس اشتراطاً من الكود"))
        assertTrue(ar, !ar.contains("PRELIMINARY"))
    }

    @Test
    fun `a line stating what the page does not do is not shown`() {
        assertNull(
            BeamNoteArabic.note(
                "SBC 304-CR-18 18.6.3.2: positive moment strength at the joint face at least half the " +
                    "negative moment strength. Printed, not checked: the page has no joint-face moments to compare."
            )
        )
    }

    @Test
    fun `the beam page safety checks are named in Arabic`() {
        assertEquals("العزم — علوي", BeamNoteArabic.checkName("Flexure - Top"))
        assertEquals("سعة القص", BeamNoteArabic.checkName("Shear Capacity"))
        // The minimum-stirrup notes of the ACI shear path: the exemption, and the two ways the minimum is applied.
        // A note with no Arabic wording prints English inside the Arabic card.
        val exemptNote = "Av,min not required: h = 250 mm is not more than 250 mm, row 1 of the exemption table of " +
            "ACI 318 Table 9.6.3.1, and Vu is above 0.5 phi Vc and not above phi Vc"
        assertNotNull(BeamNoteArabic.note(exemptNote))
        assertNotEquals(exemptNote, BeamNoteArabic.note(exemptNote))
        assertNotNull(BeamNoteArabic.note("Minimum shear reinforcement applied per ACI 318 9.6.3.1: Vu is above 0.5 phi Vc and the section is not exempt"))
        assertNotNull(BeamNoteArabic.note("Minimum shear reinforcement applied per ACI 318 9.6.3.1: the section depth was not supplied, so the shallow depth exemption cannot be shown and the minimum stands"))
        // The page's spacing row is named here too: a row added to the card without a name here prints its English
        // title in the Arabic UI, and the fallback that hides it is the one this test exists to catch.
        assertEquals("تباعد الكانات", BeamNoteArabic.checkName("Stirrup spacing"))
        assertTrue(BeamNoteArabic.checkName("Stirrup spacing") != "Stirrup spacing")
        assertEquals("فحص الترخيم", BeamNoteArabic.checkName("Deflection Check"))
    }

    /**
     * The card prints a NONE_POSSIBLE result's own cause, so every cause [BeamBentUpBars] can produce has to be
     * worded. The reasons are read from the engine source rather than copied here, so a cause added to the engine
     * cannot arrive unworded and print in English on an Arabic page.
     */
    @Test
    fun `every no-bent-bar cause is worded`() {
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java").isDirectory }
            ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")
        val src = File(root, "app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBentUpBars.kt").readText()
        val reasons = Regex("Status\\.NONE_POSSIBLE,\\s*\"([^\"]+)\"")
            .findAll(src).map { it.groupValues[1] }.toList()
        assertTrue("no NONE_POSSIBLE reason found in BeamBentUpBars", reasons.isNotEmpty())
        for (r in reasons) {
            val ar = BeamNoteArabic.note(r)
            assertNotNull("no Arabic for: " + r, ar)
            assertNotEquals("still English: " + r, r, ar)
        }
    }
}
