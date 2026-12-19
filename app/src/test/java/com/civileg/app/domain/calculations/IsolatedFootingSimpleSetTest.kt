package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The simple set designs a footing on its own, with nothing defaulted inside.
 *
 * The page's rule is that a man brings the data he has - the loads, the column, the soil, the strengths, the cover -
 * and gets a design. Everything else the page asks for is advanced, and an advanced input nobody entered must not
 * produce a row about itself.
 *
 * So the simple set is pinned here, as the only inputs this design gets: footing type, fcu, fy, column width and
 * depth, Pu, Ps, soil bearing capacity and cover. What the test then holds is that the design is complete from those
 * alone - the cover it reports is the one given, both directions state their rows, and no check row is a refusal
 * about an input the simple set does not carry. If a row here comes back declined, either the input belongs in the
 * simple set or the engine is asking for something it should compute.
 */
class IsolatedFootingSimpleSetTest {

    private val coverMm = 50.0

    private fun design() = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        fcu = 25.0, fy = 360.0,
        colB = 400.0, colT = 400.0,
        p = 1500.0, ps = 1000.0,
        soil = 200.0,
        code = DesignCode.ECP,
        coverMm = coverMm
    )

    @Test
    fun theSimpleSetDesignsTheFootingWithNothingDefaulted() {
        val r = design()
        assertEquals("the design did not use the cover it was given", coverMm, r.coverMm, 0.0)
        assertTrue("the design states no bar diameter", r.barDiameter > 0)
        assertTrue("the design states no spacing", r.reinforcementBottom.spacing > 0.0)
        assertTrue("the design states no transverse row", r.transverseBottom != null)
        assertTrue("the design produced no plan", r.width > 0.0 && r.length > 0.0 && r.thickness > 0.0)
    }

    /**
     * The same rule on the combined footing, which is the only other type this page designs.
     *
     * Its simple set is the two columns' loads and the distance between them - a man designing a combined footing knows
     * both loads and the spacing, so they are basic data, not advanced. STRIP, RAFT, PILE_CAP and STRAP are not designed
     * from this page at all: calculateFooting refuses them by name and sends them to their own screens.
     */
    private fun combined() = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        fcu = 25.0, fy = 360.0,
        colB = 400.0, colT = 400.0,
        p = 1500.0, p2 = 1800.0, distance = 4000.0,
        soil = 200.0,
        code = DesignCode.ECP,
        coverMm = coverMm
    )

    @Test
    fun theCombinedFootingDesignsFromItsOwnSimpleSetWithNoDeclinedRow() {
        val r = combined()
        assertTrue("the combined design produced no plan", r.width > 0.0 && r.length > 0.0 && r.thickness > 0.0)
        assertTrue("the combined design states no bottom row", r.reinforcementBottom.spacing > 0.0)
        val declined = r.safetyChecks.filter { it.notAssessed }
        assertTrue(
            "a check did not run on a combined design that was given every simple input: " +
                declined.joinToString("; ") { "${it.name} - ${it.reason ?: "no reason given"}" },
            declined.isEmpty()
        )
    }

    @Test
    fun noCheckRowIsARefusalAboutAnInputTheSimpleSetDoesNotCarry() {
        val r = design()
        val declined = r.safetyChecks.filter { it.notAssessed }
        assertTrue(
            "a check did not run on a design that was given every simple input: " +
                declined.joinToString("; ") { "${it.name} - ${it.reason ?: "no reason given"}" },
            declined.isEmpty()
        )
    }
}
