package com.civileg.app.domain.entities

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the design's plastic modulus comes from.
 *
 * The member page used to build an ISection from the printed row's h/bf/tf/tw and design on the entity's
 * geometry formula, which has no root fillets: IPE 300 designed on 602.1 cm3 while the tables screen printed
 * 628.0 for the same row. Two numbers for one section, and the printed one was the real one.
 *
 * The rule now: a section picked from a table row carries the row's Zx, and a section with no row keeps the
 * formula. Both paths are asserted here, because a test that only covered the table path would leave the
 * custom path unproven.
 */
class SteelSectionZxTest {

    private val ipe300: SteelSectionType.ISection? = CalculatorEngine()
        .getSteelSectionLibrary().values.flatten()
        .filterIsInstance<SteelSectionType.ISection>()
        .firstOrNull { it.sectionName == "IPE 300" }

    @Test
    fun `a table-picked IPE 300 designs on the printed Zx`() {
        assertTrue("IPE 300 must be in the section library", ipe300 != null)
        // 628.0 cm3 is the table's own Zx for IPE 300, in mm3.
        assertEquals(628_000.0, ipe300!!.zx, 1e-6)
        assertEquals(ZxSource.Table, ipe300.zxSource)
    }

    @Test
    fun `a section with no table entry keeps the geometry formula`() {
        // Same dimensions as IPE 300, no catalogue value: bf*tf*(h-tf) + tw*(h-2tf)^2/4
        // = 150*10.7*289.3 + 7.1*278.6^2/4 = 464326.5 + 137771.95 mm3.
        val custom = SteelSectionType.ISection(
            h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1, grade = SteelGrade.ST37
        )
        assertEquals(602_098.45, custom.zx, 0.01)
        assertEquals(ZxSource.Geometry, custom.zxSource)
    }
}
