package com.civileg.app.utils

import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The two shapes a dump row comes in, read from the shear wall page's own lines.
 *
 * The safety-checks card stacks each check's name above its value, and prints a clause line or a verdict sentence
 * between them. Run 52253518014's `page/shear_wall` dump is the shape, verbatim below: the horizontal-steel check at
 * `top=13970`, its clause at `top=13980`, its value at `top=14020`, all at `left=80`. [PageDumpRows.rowValue] reads a
 * row whose label and value share a top, so it found each label alone and answered "a label with nothing beside it" -
 * which the harness recorded as the row being absent from a page that had printed it. [PageDumpRows.stackedValue] is
 * the other reading.
 *
 * What this pins:
 *
 *  - all four rows the run names are read, including the two whose value has a verdict sentence above it;
 *  - the engine's name carries bidi marks the page's dump does not, and the reading matches through them;
 *  - a label with no value under it answers null rather than taking the next check's number;
 *  - and the side-by-side row the beam card prints is still read by [PageDumpRows.rowValue] and is not claimed by the
 *    stacked reading, so the new shape cannot swallow the old one.
 */
class PageDumpRowsStackedRowTest {

    // Verbatim from run 52253518014's 01-page.txt (page/shear_wall), plus the beam card's side-by-side rows as the
    // control: their neighbouring text is not a value pair, so the stacked reading leaves them to the same-top one.
    private val dump = listOf(
        "top=13850 left=80 تباعد أسياخ التسليح الرأسي (بند 6-8-3-3-1/2)",
        "top=13910 left=80 200.00 / 200.00 mm",
        "top=13970 left=80 التسليح الأفقي في الوجهين (بند 6-8-3-3-1/2)",
        "top=13980 left=80 ECP 203 6-8-3-5 (Eq 6-65)",
        "top=14020 left=80 0.39 / 0.25 %",
        "top=14200 left=80 قص الحائط: qu ≤ qumax (معادلة 6-65)",
        "top=14250 left=80 0.78 / 1.39 N/mm2",
        "top=14310 left=80 التسليح الرأسي، مجموع الوجهين (بند 6-8-3-3-1)",
        "top=14330 left=80 Special Confined Boundary Element, zone = NaN mm, As = 1244 mm2 against 1200 mm2, ties 96 mm (bound: tie diameter not entered)",
        "top=14360 left=80 0.39 / 0.25 %",
        "top=14420 left=80 تسليح منطقة الطرف الرأسي (As,req ≤ As,prov)",
        "top=14440 left=80 Special Confined Boundary Element, zone = NaN mm, As = 1244 mm2 against 1200 mm2, ties 96 mm (bound: tie diameter not entered)",
        "top=14460 left=80 تباعد أسياخ التسليح الأفقي (بند 6-8-3-3-1/2)",
        "top=14480 left=80 1244.07 / 1200.00 mm2",
        "top=14500 left=80 200.00 / 200.00 mm",
        // The beam card's side-by-side rows, the control.
        "top=5000 left=900 أسفل",
        "top=5000 left=400 4Φ16",
        "top=5200 left=900 أعلى",
        "top=5200 left=400 6Φ16"
    ).joinToString("\n")

    /** The page's own spelling of an engine check name: the name is English in the spec, Arabic on the page. */
    private fun printed(english: String) = ShearWallNoteArabic.checkName(english)

    @Test
    fun `all four rows the run names are read from the page's own spellings`() {
        assertEquals("0.39 / 0.25 %", PageDumpRows.stackedValue(dump, printed("Horizontal steel, both faces (6-8-3-3-1/2)")))
        assertEquals("0.78 / 1.39 N/mm2", PageDumpRows.stackedValue(dump, printed("Wall shear qu <= qumax (Eq 6-65)")))
        assertEquals("0.39 / 0.25 %", PageDumpRows.stackedValue(dump, printed("Vertical steel, total of both faces (6-8-3-3-1)")))
        assertEquals("1244.07 / 1200.00 mm2", PageDumpRows.stackedValue(dump, printed("End-zone vertical steel (As,req <= As,prov)")))
    }

    @Test
    fun `the clause line and the verdict sentence between a name and its value are skipped`() {
        assertEquals("0.39 / 0.25 %", PageDumpRows.stackedValue(dump, printed("Horizontal steel, both faces (6-8-3-3-1/2)")))
        assertEquals("0.39 / 0.25 %", PageDumpRows.stackedValue(dump, printed("Vertical steel, total of both faces (6-8-3-3-1)")))
    }

    @Test
    fun `the same-top reading cannot see these rows, which is the defect this reading exists for`() {
        assertNull(PageDumpRows.rowValue(dump, printed("Horizontal steel, both faces (6-8-3-3-1/2)")))
    }

    @Test
    fun `the engine's own spelling is read through the bidi marks it carries`() {
        val withMarks = printed("Wall shear qu <= qumax (Eq 6-65)")
        assertEquals("0.78 / 1.39 N/mm2", PageDumpRows.stackedValue(dump, withMarks))
        assertNull("the English name is not on an Arabic page", PageDumpRows.rowValue(dump, "Wall shear qu <= qumax (Eq 6-65)"))
        assertNull("and the stacked reading does not invent it", PageDumpRows.stackedValue(dump, "Wall shear qu <= qumax (Eq 6-65)"))
    }

    @Test
    fun `a label with no value under it answers null rather than reaching into the next check`() {
        val withTrailingLabel = dump + "\n" + "top=16000 left=80 حد أقصى للتباعد"
        assertNull(PageDumpRows.stackedValue(withTrailingLabel, "حد أقصى للتباعد"))
    }

    @Test
    fun `the side-by-side row is read by the old reading and not claimed by the new one`() {
        assertEquals("4Φ16", PageDumpRows.rowValue(dump, "أسفل"))
        assertEquals("6Φ16", PageDumpRows.rowValue(dump, "أعلى"))
        assertNull("a label with a value beside it is not a stacked row", PageDumpRows.stackedValue(dump, "أسفل"))
        assertNull(PageDumpRows.stackedValue(dump, "أعلى"))
    }
}
