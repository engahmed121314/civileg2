package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import com.civileg.app.ui.compose.components.drawings.retainingWallCheckValueCell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two spacing ceilings the wall sheet prints, and the fact that they are constraints rather than checks.
 *
 * The wall's bars are spaced under the code's wall clause, and the sheet has to say which ceiling capped which member -
 * the stem's bars and the base strips' are read from different clauses. Neither row is a check: there is no demand to
 * compare against a ceiling the design already satisfies, so neither may print an "actual / limit" cell and neither
 * may reach a pass count or the wall's verdict.
 *
 * What this pins:
 *
 *  - both rows exist on both codes, marked informational, with the clause that belongs to that member;
 *  - a ceiling row prints no value cell while a real check row still does - the page's own decision, asserted here
 *    rather than on a device;
 *  - and a ceiling row cannot change the verdict: it is always satisfied, and the result's verdict is the conjunction
 *    of the rows that carry a verdict.
 */
class RetainingWallCeilingRowsTest {

    private fun wall(h: Double, stemBaseM: Double, baseTM: Double, toeM: Double, heelM: Double) = RetainingWallInput(
        wallHeight = h, stemBaseThickness = stemBaseM, stemTopThickness = 0.25,
        baseWidth = toeM + heelM + stemBaseM, baseThickness = baseTM, toeLength = toeM, heelLength = heelM,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = h,
        fcu = 30.0, fy = 420.0
    )

    private val input = wall(4.0, 0.30, 0.40, 1.0, 2.2)

    @Test
    fun `the ACI wall prints both ceilings with the clause that belongs to each member`() {
        val rows = ACIRetainingWall().designRetainingWall(input).safetyChecks
        val stem = rows.first { it.name == "Max Bar Spacing" }
        val base = rows.first { it.name == "Max Bar Spacing (base)" }
        assertTrue("stem row is informational", stem.informational)
        assertTrue("base row is informational", base.informational)
        assertEquals("ACI 318 11.7.2.1", stem.description.substringAfter("(").substringBefore(")"))
        assertEquals("ACI 318 7.7.2.3", base.description.substringAfter("(").substringBefore(")"))
        assertEquals(450.0, stem.value, 1e-9)
        assertEquals(450.0, base.value, 1e-9)
    }

    @Test
    fun `the SBC wall prints both ceilings with the clause that belongs to each member`() {
        val rows = SBCRetainingWall().designRetainingWall(input).safetyChecks
        val stem = rows.first { it.name == "Max Bar Spacing" }
        val base = rows.first { it.name == "Max Bar Spacing (base)" }
        assertTrue(stem.informational)
        assertTrue(base.informational)
        assertEquals("SBC 304 11.7.2.1", stem.description.substringAfter("(").substringBefore(")"))
        assertEquals("SBC 304 7.7.2.3", base.description.substringAfter("(").substringBefore(")"))
    }

    @Test
    fun `a ceiling row prints no value cell and a check row still does`() {
        for (engine in listOf(ACIRetainingWall().designRetainingWall(input), SBCRetainingWall().designRetainingWall(input))) {
            val ceiling = engine.safetyChecks.first { it.name == "Max Bar Spacing" }
            assertNull("a ceiling is not a measurement",
                retainingWallCheckValueCell(ceiling.informational, ceiling.notAssessed, ceiling.value, ceiling.limit, "mm"))
            val check = engine.safetyChecks.first { it.name == "OT FS" }
            assertNotNull("a check still prints its pair",
                retainingWallCheckValueCell(check.informational, check.notAssessed, check.value, check.limit, ""))
        }
    }

    @Test
    fun `a ceiling row cannot change the wall's verdict`() {
        for (engine in listOf(ACIRetainingWall().designRetainingWall(input), SBCRetainingWall().designRetainingWall(input))) {
            val ceiling = engine.safetyChecks.filter { it.informational }
            assertEquals(2, ceiling.size)
            assertTrue("a constraint is always satisfied: " + ceiling.map { it.name }, ceiling.all { it.isSafe })
            val verdicts = engine.safetyChecks.filter { !it.informational }.map { it.isSafe }
            assertEquals("the verdict is the conjunction of the rows that carry one", verdicts.all { it }, engine.isSafe)
        }
    }
}
