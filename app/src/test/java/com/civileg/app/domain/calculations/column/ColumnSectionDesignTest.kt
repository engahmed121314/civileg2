package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine designs a T or an L on its own section, and the steel it asks for is not the steel its bounding rectangle
 * would ask for.
 *
 * Why this exists. ColumnSectionPm was written, tested and had no reader: the design path handed the engine a width and
 * a depth, so a T was designed as the rectangle that encloses it. At Pu = 2000 kN with 12 x 25 mm bars the rectangle
 * carries 855.04 kN.m where the T carries 669.76 kN.m, so the rectangle takes about a quarter less steel than the
 * section needs. The test pins the ORDER, not the two numbers, so a change to either number still fails if the order
 * ever swaps - which is the only way this defect can come back.
 */
class ColumnSectionDesignTest {

    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)

    @Test
    fun `a T is designed with more steel than the rectangle that encloses it`() {
        val engine = ECPColumn(coverMm = 40.0)
        val asRectangle = engine.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 700.0, depth = 650.0,
            axialLoad = 2000.0, momentX = 670.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = false
        )
        val asSection = engine.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 700.0, depth = 650.0,
            axialLoad = 2000.0, momentX = 670.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = false,
            section = tee
        )
        assertTrue(
            "the T needs more steel than its bounding rectangle: " + asSection.astRequired +
                " mm2 against " + asRectangle.astRequired + " mm2",
            asSection.astRequired > asRectangle.astRequired
        )
    }

    @Test
    fun `the gross area of a T is the section's, not width times depth`() {
        // The steel ceiling and the minimum are percentages of Ag. A T of 315000 mm2 inside a 700 x 650 bounding
        // rectangle has 455000 mm2, so a design formed on width x depth would apply both limits to 44 per cent more
        // concrete than the section has. 8 per cent of the section's own area is 25200 mm2.
        val engine = ECPColumn(coverMm = 40.0)
        val asSection = engine.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 700.0, depth = 650.0,
            axialLoad = 6000.0, momentX = 40.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = false,
            section = tee
        )
        assertTrue(
            "required steel stays inside 8 per cent of the T's own area: " + asSection.astRequired,
            asSection.astRequired <= 0.08 * tee.areaMm2 + 1e-6
        )
    }
}
