package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleRibCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rib flexure model on the T section a ribbed slab actually has: topping as the compression flange, web below it.
 *
 * Every expected number below is worked by hand from ECP 203-2025 Eq 4-1/4-2 and Eq 4-4 with Table 4-1, not read
 * back off the engine. fcu = 30, fy = 400, fcd = 0.67 x 30 / 1.5 = 13.4 MPa, fyd = 400 / 1.15 = 347.826 MPa,
 * rMax(400) = 0.189.
 */
class WaffleRibTeeFlexTest {

    private val tee = WaffleRibCalc.ecpT(fcu = 30.0, fy = 400.0, webWidth = 150.0, flangeWidth = 600.0, flangeThickness = 100.0)

    @Test
    fun theBlockStaysInTheFlange_andTheCapacityIsTheFlangeSection() {
        // d = 216 mm, As = 4 dia 12 = 452.39 mm2: T = 452.39 x 347.826 = 157,352 N.
        // fcd x bf x ts = 13.4 x 600 x 100 = 804,000 N > T, so the block is inside the topping:
        // x = 157,352 / (13.4 x 600) = 19.57 mm, lever = 216 - 9.79 = 206.21 mm, capped at 0.95d = 205.2 mm.
        // Mu = 157,352 x 205.2 / 1e6 = 32.29 kN.m.
        assertEquals(32.29, tee.capKnM(216.0, 452.39), 0.05)
    }

    @Test
    fun theWebAloneIsWeaker_onTheSameSectionAndTheSameSteel() {
        // Same steel on the web alone: x = 157,352 / (13.4 x 150) = 78.29 mm, lever = 216 - 39.14 = 176.86 mm,
        // Mu = 157,352 x 176.86 / 1e6 = 27.83 kN.m. The flange is 4.46 kN.m the web cannot see.
        val web = WaffleRibCalc.ecpFlex(30.0, 400.0, 150.0)
        assertEquals(27.83, web.capKnM(216.0, 452.39), 0.05)
        assertTrue("the T section must carry more than the web alone",
            tee.capKnM(216.0, 452.39) > web.capKnM(216.0, 452.39) + 4.0)
    }

    @Test
    fun theDuctilityLimitIsTheClausesOwnNeutralAxisRatio() {
        // Table 4-1, third column: c_max/d = 0.42 at fy 400. On this rib the block at As = 452.39 is
        // 19.57 mm deep at d = 216, so c/d = 0.091, four times inside the limit.
        // This is the quantity that replaced the web-only moment ceiling: Eq 4-4 (Mumax = Rmax fcu b d^2 / gc) is
        // stated on RECTANGULAR sections, and the only shape-independent column the table gives is c_max/d. On the
        // web alone that formula read 26.45 kN.m and would have failed a section that carries 32.29.
        val duct = tee.ductility!!
        assertEquals(0.42, duct.limit, 1e-9)
        assertEquals(19.57 / 216.0, duct.cOverD.invoke(216.0, 452.39), 0.001)
        assertTrue("the rib must sit well inside the ductility limit", duct.cOverD.invoke(216.0, 452.39) < duct.limit / 4.0)
        assertNull("a T section is not held to a rectangle's moment ceiling", tee.maxKnM)
        // The grade picks the table row, by the same next-higher-grade rule the Rmax column uses.
        assertEquals(0.45, WaffleRibCalc.ecpT(30.0, 350.0, 150.0, 600.0, 100.0).ductility!!.limit, 1e-9)
        assertEquals(0.39, WaffleRibCalc.ecpT(30.0, 500.0, 150.0, 600.0, 100.0).ductility!!.limit, 1e-9)
    }

    @Test
    fun aBlockDeeperThanTheTopping_countsTheFlangeOverhangPlusTheWeb() {
        // bf = 300, ts = 100, bw = 150, d = 216, As = 1500: T = 521,739 N.
        // Flange alone carries 13.4 x 300 x 100 = 402,000 N, so the overhang is fully in compression and the rest
        // sits in the web: x = (521,739 - 201,000) / (13.4 x 150) = 159.55 mm.
        // ybar = (201,000 x 50 + 320,739 x 79.78) / 521,739 = 68.32 mm, lever = 216 - 68.32 = 147.68 mm.
        // Mu = 521,739 x 147.68 / 1e6 = 77.05 kN.m.
        val deep = WaffleRibCalc.ecpT(fcu = 30.0, fy = 400.0, webWidth = 150.0, flangeWidth = 300.0, flangeThickness = 100.0)
        assertEquals(77.05, deep.capKnM(216.0, 1500.0), 0.2)
    }

    @Test
    fun theSteelRequirementIsTheInverseOfTheCapacity() {
        // Asking for the steel that carries 32.29 kN.m on this section returns the 452.39 mm2 the capacity was
        // checked at, and asking for more than the section can carry returns no area at all rather than a number.
        assertEquals(452.39, tee.reqAs(216.0, 32.29), 1.0)
        assertTrue("past the section, the requirement is not a number",
            tee.reqAs(216.0, 5000.0) == Double.POSITIVE_INFINITY)
    }
}
