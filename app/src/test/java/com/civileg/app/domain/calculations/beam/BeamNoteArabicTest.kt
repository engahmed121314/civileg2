package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPBeam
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
        assertEquals("q_cu (غير متشققة) = 0.731 ميجاباسكال [ECP 203-2025 معادلة \u200e4-29\u200e]", ar)
    }

    @Test
    fun `the over-reinforced warning keeps both K values and its clause`() {
        val ar = BeamNoteArabic.note(
            "Section is over the single-reinforcement limit (K=0.1234 > K_max=0.1111 = Rmax/gamma_c, " +
                "ECP 203-2025 Table 4-1 and Eq 4-4; fy between table rows interpolated). " +
                "Compression steel required (Eq 4-6, 4-7) "
        )!!
        assertTrue(ar, ar.contains("K=0.1234"))
        assertTrue(ar, ar.contains("K_max=0.1111"))
        assertTrue(ar, ar.contains("4-1"))
    }

    @Test
    fun `a bar-layout note is worded as an app assumption, not as a code rule`() {
        val ar = BeamNoteArabic.note(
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
                "Minimum reinforcement applied per ECP 203-2025 4-2-1-2-h item 1, Eq 4-9 (ratios on b x d)"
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

    @Test
    fun `the cracked-basis notes are worded, and the old minimum-basis sentence is gone`() {
        val screen = BeamNoteArabic.note("Links designed on the cracked share (Eq 4-30)")
        assertTrue("the basis is named on screen: $screen", screen!!.contains("المشققة"))
        assertTrue("and names Eq 4-30: $screen", screen.contains("4-30"))

        val basis = BeamNoteArabic.note(
            "Shear basis: every beam is designed on the cracked concrete share of Eq [4-30], q_cu = 0.537 N/mm2 " +
                "(0.12 sqrt(fcu/gamma_c), multiplied by the axial factor delta = 1.000 for Pu/Ac = 0.0000), then " +
                "raised to the 6-1-2-2-4(a) minimum of 251 mm2/m (Eq [4-40], and the 5 phi 8 per metre floor). " +
                "The minimum governs here: the designed area was 51.4 mm2/m."
        )!!
        assertTrue("the coefficient is carried: $basis", basis.contains("0.537"))
        assertTrue("the floor is carried: $basis", basis.contains("251"))
        assertTrue("and the designed area with its verdict: $basis", basis.contains("51.4"))

        val notTaken = BeamNoteArabic.note(
            "The concrete-only case of 6-1-2-2-4(d)(2) is not taken. That clause requires the element to be a " +
                "buried beam or a hollow slab and its web to satisfy Eq [4-41], which this app does not compute, " +
                "so taking the case would claim a basis it cannot honour. A beam under the uncracked capacity " +
                "therefore still gets designed links rather than the minimum."
        )!!
        assertTrue("the reason is Eq 4-41: $notTaken", notTaken.contains("4-41"))
        assertTrue("and it is a scope statement, not a caveat: $notTaken", notTaken.contains("غير مأخوذة"))

        assertEquals(
            "the old minimum-basis sentence is unreachable and must not be worded any more",
            "Shear reinforcement at minimum per code",
            BeamNoteArabic.note("Shear reinforcement at minimum per code")
        )
    }

    @Test
    fun `a basis note whose numbers cannot be read is not worded at all`() {
        // The Arabic carries the coefficient and the floor. If the English stops carrying one, the mapping must
        // refuse rather than print a sentence with the figure missing - that is what the coverage test checks.
        val noCoefficient = "Shear basis: every beam is designed on the cracked concrete share of Eq [4-30], " +
            "then raised to the 6-1-2-2-4(a) minimum of 251 mm2/m. The minimum governs here: the designed area was 51.4 mm2/m."
        assertNull("no coefficient means no Arabic sentence", BeamNoteArabic.note(noCoefficient))
        val failed = BeamNoteArabic.outcome(noCoefficient)
        assertTrue("and it is a failure, not a declared omission: $failed", failed is BeamNoteArabic.Outcome.Failed)
        assertTrue(
            "which names what could not be read: $failed",
            (failed as BeamNoteArabic.Outcome.Failed).reason.contains("q_cu")
        )
        val noVerdict = "Shear basis: every beam is designed on the cracked concrete share of Eq [4-30], q_cu = 0.537 N/mm2 " +
            "(0.12 sqrt(fcu/gamma_c)), then raised to the 6-1-2-2-4(a) minimum of 251 mm2/m."
        assertNull("no governing verdict means no Arabic sentence", BeamNoteArabic.note(noVerdict))
        assertTrue(
            "and it is a failure, not an omission",
            BeamNoteArabic.outcome(noVerdict) is BeamNoteArabic.Outcome.Failed
        )
    }

    @Test
    fun `a real shear result keeps the cracked-basis note on the page`() {
        // The guard above can only fail if the note is missing from a real result, so this asserts its presence:
        // if the English drifts and the mapping refuses, this test goes red rather than the line vanishing quietly.
        val result = ECPBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 250.0, effectiveDepth = 850.0,
            designShear = 130.0, axialLoad = 0.0,
            loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, totalDepthMm = 900.0
        )
        val shown = BeamNoteArabic.notes(result.warnings + result.codeNotes)
        assertTrue(
            "the basis line must reach the page: ${result.warnings + result.codeNotes} -> $shown",
            shown.any { it.contains("المشققة") }
        )
        assertTrue(
            "and so must the basis note with its figures: $shown",
            shown.any { it.contains("أساس القص") && it.contains("0.537") }
        )
        assertTrue(
            "and the not-taken scope statement: $shown",
            shown.any { it.contains("4-41") }
        )
    }
}
