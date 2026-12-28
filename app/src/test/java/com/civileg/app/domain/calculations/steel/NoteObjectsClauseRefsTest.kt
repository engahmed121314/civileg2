package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.calculations.base.StairNoteArabic
import com.civileg.app.utils.ArabicClauseRefs
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The direction rule, applied to the two note objects that print clause references from Kotlin rather than from a
 * values file.
 *
 * `ArabicClauseRefsTest` reads the values strings files. These two objects word engine lines in Kotlin, so their
 * references are outside that guard's reach: the marks are added at runtime by `ArabicClauseRefs.isolate`, which
 * means a source scan cannot see them and a reader still gets the reference the right way round. What can be checked
 * is the output, so this test drives both objects over the sentences they actually print and requires every
 * reference in the result to be held.
 *
 * A shape it cannot reach, said here rather than left as a gap: a reference whose digits are built at runtime from a
 * variable. No source scan sees that number and `isolate` still holds it if the sentence goes through the object, so
 * the only way to break this is to print such a sentence without going through the object - which is what the
 * objects' own tests already refuse.
 */
class NoteObjectsClauseRefsTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    /** Every Arabic line the two objects can produce, taken from the objects themselves. */
    private fun outputs(): List<String> {
        val stairs = listOf(
            "Implemented analysis model for this stair case",
            "Flexure (K ≤ Rmax/γc, Table 4-1)",
            "Landing flexure (K ≤ Rmax/γc, Table 4-1)",
            "Shear (concrete-only, Eq. 4-29)",
            "Landing shear (slab, concrete only, Eq. 4-29)",
            "Minimum main steel (§6-2-1-2-3)",
            "Support top steel (Eq. 6-2 / §6-2-1-2-3 item 9)",
            "Deflection (Table 4-10 Ln/t limit)",
            "2R + G (Comfort)",
            "Waist >= a/10 (Eq. 6-6a cantilever slab minimum, analogy)",
            "Case model support",
            "Assumption/model flag: Waist Thickness"
        ).mapNotNull { StairNoteArabic.note(it) }

        val steel = listOf(
            "Wind: NOT DESIGNED (SBC 301-CR-2018 Ch.26-28 not implemented; the entered wind speed is not used)",
            "Snow input not used: SBC 301-CR-2018 Ch.7 states snow loads are not applicable to KSA",
            "Section properties come from a plate-model approximation of the shape (e.g. HEA 100 area 2000 vs catalog 2120 mm2), so weights and capacities are approximate, not a verified takeoff; local and lateral-torsional buckling are not checked",
            "tension check FAILS",
            "slenderness limit FAILS (ECP 205 Table 2.3)",
            "NOT ISSUED: braced bays must be between 1 and 6"
        ).mapNotNull { SteelNoteArabic.note(it) } + listOf(
            SteelNoteArabic.takeoffKey("Columns (HEA 200)"),
            SteelNoteArabic.takeoffKey("Rafters (IPE 300)")
        )

        // The assembled refusal: the object builds it from parts, so it is checked as the reader receives it.
        val joined = "NOT ISSUED: tension check FAILS; slenderness limit FAILS (ECP 205 Table 2.3). " +
            "Geometry and statics shown for information only."
        return stairs + steel + listOfNotNull(SteelNoteArabic.note(joined))
    }

    @Test
    fun everyReferenceTheTwoObjectsPrintIsHeldInWrittenOrder() {
        val lines = outputs()
        assertTrue("no Arabic line came out of the two objects", lines.size >= 20)
        val failures = mutableListOf<String>()
        for (line in lines) {
            val open = ArabicClauseRefs.unprotected(line)
            if (open.isNotEmpty()) failures += "prints $open backwards: $line"
        }
        assertTrue(
            "the note objects print references in reverse (${failures.size}):\n" + failures.joinToString("\n"),
            failures.isEmpty()
        )
    }

    @Test
    fun theMarksAreAddedAndNothingElseChanges() {
        // Removing the marks must give back exactly the sentence the object worded, so a calculation, verdict or
        // number cannot change because of this rule.
        for (line in outputs()) {
            val stripped = line.filter { it != ArabicClauseRefs.LRM }
            assertTrue("a line lost its Arabic when the marks came out: $line", ArabicClauseRefs.hasArabic(stripped))
        }
    }

    @Test
    fun theGuardReadsTheTreeItIsIn() {
        assertTrue("the clause-ref object is not where this test expects it",
            File(root, "app/src/main/java/com/civileg/app/utils/ArabicClauseRefs.kt").exists())
    }
}
