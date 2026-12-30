package com.civileg.app.ui.compose.components

import com.civileg.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The check-name table is keyed on the engine's own spelling and matched without regard to case.
 *
 * The engine wrote "One-way Shear" while the table was written from "One-Way Shear", so that row printed English on an
 * Arabic card even though the app had the Arabic for it. A table maintained by hand will always be one capital out
 * somewhere, so the lookup folds the case and these tests pin that, and pin the spellings the engines actually emit.
 */
class CheckNameLookupTest {

    @Test
    fun `the lookup ignores case on both sides`() {
        assertEquals(R.string.check_one_way_shear, checkNameResourceFor("One-way Shear"))
        assertEquals(R.string.check_one_way_shear, checkNameResourceFor("One-Way Shear"))
        assertEquals(R.string.check_one_way_shear, checkNameResourceFor("one-way shear"))
    }

    @Test
    fun `the engine spellings resolve to the Arabic the app already had`() {
        // Spellings taken from the DesignSafetyCheck constructions in CalculatorEngine and the element engines.
        val engineSpellings = listOf(
            "Axial Capacity", "Biaxial Moment", "Column section", "Crack width", "Deflection Check",
            "Reinforcement Ratio", "Slenderness", "Stirrup spacing", "Circular section", "Heel Flexure",
            "Toe Flexure", "Second-order moment (6.2.6)", "Stem Anchorage", "Strap Beam Flexure (As)"
        )
        for (name in engineSpellings) assertNotNull("no Arabic entry for the engine's \"$name\"", checkNameResourceFor(name))
    }

    @Test
    fun `a composed name resolves on its own, not only through its parts`() {
        // The card asks "which resource words this name" and gets one answer, so a name the engine emits as a term plus
        // a qualifier has its own entry. The parts stay listed too: the suffix machinery still composes a qualifier the
        // table has no full entry for, and "Flexure" alone is the term a future "Flexure - Side" would hang on.
        assertNotNull(checkNameResourceFor("Flexure"))
        assertNotNull(checkNameResourceFor("Flexure - Bottom"))
        assertNotNull(checkNameResourceFor("Flexure - Top"))
    }
}
