package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP sliding factor of safety is the clause's own resisting forces, with no passive resistance at the toe.
 *
 * ECP 202 7/2/4/3 names them: cohesion or friction between the wall base and the soil, and between the stem and the
 * base or the shear resistance of a key joining them. Passive resistance in front of the toe is not on that list. The
 * engine added half of a Rankine passive at the footing thickness, so the number on the sheet depended on a resistance
 * the clause does not name, and on soil that may be excavated before the wall has to work.
 *
 * The values below are pinned rather than derived: the point of the change is the number, and a test that re-derives
 * the engine's own weight arithmetic would agree with whatever the engine did. For the 4.0 m wall the factor was
 * 1.6845 with the passive term and is 1.6493 without it.
 */
class EcpSlidingResistanceTest {

    private fun wall(h: Double, stem: Double, baseT: Double, toe: Double, heel: Double, mu: Double = 0.5) =
        RetainingWallInput(
            wallHeight = h, stemBaseThickness = stem, stemTopThickness = 0.25,
            baseWidth = toe + heel + stem, baseThickness = baseT, toeLength = toe, heelLength = heel,
            soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = h,
            fcu = 30.0, fy = 420.0, baseFrictionCoeff = mu
        )

    @Test
    fun `the factor of safety is base friction alone`() {
        val r = ECPRetainingWall().designRetainingWall(wall(4.0, 0.30, 0.40, 1.0, 2.2))
        assertEquals(1.6493, r.slidingFS, 5e-5)
    }

    @Test
    fun `the row says which resisting forces it counted`() {
        val row = ECPRetainingWall().designRetainingWall(wall(4.0, 0.30, 0.40, 1.0, 2.2))
            .safetyChecks.first { it.name == "Sliding FS" }
        assertTrue(row.description, row.description.contains("ECP 202 7/2/4/3"))
        assertTrue("the row must not credit passive resistance: " + row.description,
            row.description.contains("passive resistance at the toe not credited"))
        assertFalse("the old app-value disclosure must be gone: " + row.description,
            row.description.contains("app value"))
    }

    @Test
    fun `the limit is the clause's 2-point-00`() {
        val row = ECPRetainingWall().designRetainingWall(wall(4.0, 0.30, 0.40, 1.0, 2.2))
            .safetyChecks.first { it.name == "Sliding FS" }
        assertEquals(2.0, row.limit, 1e-9)
    }
}
