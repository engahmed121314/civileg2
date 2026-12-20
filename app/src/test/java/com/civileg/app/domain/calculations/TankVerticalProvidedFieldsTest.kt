package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A circular tank wall provides two different sets of steel, and the result carries both.
 *
 * astProvided on that path is the hoop area over its two layers. The vertical steel the same page judges against clause
 * 6-5-2-2-1's four limits was computed and never exposed. It is carried out now as a per-face area and a two-face total.
 *
 * The case that made this worth fixing is the one where the two areas coincided: 3141.59 against 1570.80 was read for a
 * day as a units disagreement because on that input the hoop and the vertical happened to be the same number. So the test
 * carries a tank where they do not coincide as well - the field is the hoop, and equality with the vertical is an
 * accident of the input, not a definition.
 *
 * The fields are nullable on purpose: a design saved before they existed has no value in them, and absent must read as
 * "not recorded" rather than as a wall with no vertical steel.
 */
class TankVerticalProvidedFieldsTest {

    @Test
    fun `a circular wall carries its vertical steel beside the hoop area`() {
        val res = ECPTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val wall = res.wallReinforcement
        val perFace = wall.verticalProvidedPerFaceMm2
        val total = wall.verticalProvidedTotalMm2
        assertNotNull("the circular path records the vertical steel per face", perFace)
        assertNotNull("and over the two faces", total)
        assertEquals("the total is the two faces", 2.0 * perFace!!, total!!, 1e-9)
    }

    @Test
    fun `the hoop area and the vertical area are two numbers, not one`() {
        // The hoop force grows with the radius; the wall's vertical steel is set by the height and the fixity, so widening
        // the tank separates the two. If they ever print the same value again, this fails instead of costing a day.
        val wide = ECPTank().calculateTank(12000.0, 12000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val wall = wide.wallReinforcement
        val vertical = wall.verticalProvidedTotalMm2
        assertNotNull(vertical)
        assertNotEquals("astProvided is the hoop area, not the vertical steel", wall.astProvided, vertical!!, 1e-6)
    }

    @Test
    fun `a rectangular wall records no vertical pair`() {
        val res = ECPTank().calculateTank(4000.0, 3000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertNull(res.wallReinforcement.verticalProvidedPerFaceMm2)
        assertNull(res.wallReinforcement.verticalProvidedTotalMm2)
    }
}
