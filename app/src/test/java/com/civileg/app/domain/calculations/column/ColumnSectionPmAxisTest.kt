package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * A T's diagram about y is not its diagram about x.
 *
 * The engines check one axis at a time, so a section whose two axes differ has to be formed twice; reusing the x diagram
 * for y is the stand-in this pins against. The numbers are the section's own, from the same engine the x axis uses.
 */
class ColumnSectionPmAxisTest {

    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)

    private fun curve(aboutY: Boolean) =
        ColumnSectionPm.ecp(tee, 40.0, 10.0, 25.0, 12, 30.0, 420.0, aboutY = aboutY)

    @Test
    fun `the two axes carry different moments at the same axial load`() {
        val aboutX = ColumnSectionPm.momentCapacityAt(curve(false), 2000.0, positiveMoment = true)
        val aboutY = ColumnSectionPm.momentCapacityAt(curve(true), 2000.0, positiveMoment = true)
        assertTrue("about x has a capacity", aboutX > 0.0)
        assertTrue("about y has a capacity", aboutY > 0.0)
        assertTrue(
            "the two axes differ: " + aboutX + " kN.m about x against " + aboutY + " kN.m about y",
            abs(aboutX - aboutY) > 1.0
        )
        // Flange in compression is the strong direction: 669.76 against 544.48 on this section.
        assertTrue("about x is the stronger axis here", aboutX > aboutY)
    }

    @Test
    fun `the pure axial end is the same about either axis`() {
        // P0 is a sum of areas and stresses; no axis enters it. If this ever fails, the axis swap has reached something
        // it must not touch.
        assertEquals(
            curve(false).points.maxOf { it.axialKn },
            curve(true).points.maxOf { it.axialKn },
            1e-6
        )
    }
}
