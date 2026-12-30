package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The retaining wall's bar spacing is held to the code's wall clause, not left to the bar selector.
 *
 * Both engines passed `CEILING_NOT_READ` at all four call sites, so the number of bars a strip got was whatever the
 * selector chose for the area - a 1 m strip of distribution steel came out as one bar, a metre apart, on every wall
 * the app designed. The code's wall clause caps the spacing at the lesser of 3h and 450 mm, and the same chapter in
 * both prints states it, so the ceiling is the same number read from a wall clause rather than a slab one.
 *
 * What this pins:
 *
 *  - the wall clause the stem's bars are held to, in each code, and the footing strip still on its own clause;
 *  - the spacing every strip actually gets, for four walls, so a call site that goes back to no ceiling fails here;
 *  - and ECP held to its own wall clause, 6-5-2-5-1 at 250 mm, with the strips still on the slab clause at 200 mm.
 */
class RetainingWallBarSpacingCeilingTest {

    private fun wall(h: Double, stemBaseM: Double, baseTM: Double, toeM: Double, heelM: Double) = RetainingWallInput(
        wallHeight = h, stemBaseThickness = stemBaseM, stemTopThickness = 0.25,
        baseWidth = toeM + heelM + stemBaseM, baseThickness = baseTM, toeLength = toeM, heelLength = heelM,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = h,
        fcu = 30.0, fy = 420.0
    )

    private val walls = listOf(
        "3.0 m stem 250, base 300" to wall(3.0, 0.25, 0.30, 0.8, 1.8),
        "4.0 m stem 300, base 400" to wall(4.0, 0.30, 0.40, 1.0, 2.2),
        "5.0 m stem 400, base 500" to wall(5.0, 0.40, 0.50, 1.2, 2.8),
        "6.0 m stem 500, base 600" to wall(6.0, 0.50, 0.60, 1.5, 3.4)
    )

    /** The spacing a 1 m strip's count stands for, mm. */
    private fun spacingMm(rebar: String): Double {
        val count = rebar.takeWhile { it.isDigit() }.toIntOrNull()
            ?: throw AssertionError("the bar string carries no count: $rebar")
        return 1000.0 / count
    }

    @Test
    fun `the stem is held to the wall clause and the footing strip to its own`() {
        assertEquals("ACI 318 11.7.2.1", FootingBarSpacingCeiling.ofWall(DesignCode.ACI, 300.0).clause)
        assertEquals("SBC 304 11.7.2.1", FootingBarSpacingCeiling.ofWall(DesignCode.SBC, 300.0).clause)
        assertEquals(450.0, FootingBarSpacingCeiling.ofWall(DesignCode.ACI, 300.0).limitMm, 1e-9)
        // 3h binds below 150 mm of thickness, and no retaining wall stem is that thin; the flat term is what governs.
        assertEquals(450.0, FootingBarSpacingCeiling.ofWall(DesignCode.ACI, 600.0).limitMm, 1e-9)
        // The footing strip keeps the one-way slab clause the object was written for.
        assertEquals("ACI 318 7.7.2.3", FootingBarSpacingCeiling.of(DesignCode.ACI, 400.0).clause)
        assertEquals("SBC 304 7.7.2.3", FootingBarSpacingCeiling.of(DesignCode.SBC, 400.0).clause)
    }

    @Test
    fun `ECP's stem takes the wall clause at 250 mm and its strips keep the slab clause at 200 mm`() {
        // ECP 203 6-5-2-5-1: the spacing between a wall's vertical bars shall not exceed 250 mm.
        val wall = FootingBarSpacingCeiling.ofWall(DesignCode.ECP, 300.0)
        assertEquals(250.0, wall.limitMm, 1e-9)
        assertEquals("ECP 203 6-5-2-5-1", wall.clause)
        // The mat keeps 6-3-1-2-6-4 item (a) at 200 mm: a different clause, and the number it already applied.
        val mat = FootingBarSpacingCeiling.of(DesignCode.ECP, 400.0)
        assertEquals(200.0, mat.limitMm, 1e-9)
        assertEquals("ECP 203 6-3-1-2-6-4", mat.clause)
    }

    @Test
    fun `the ECP wall prints both ceilings and no stem strip is wider than the wall clause allows`() {
        for ((label, input) in walls) {
            val r = ECPRetainingWall().designRetainingWall(input)
            val stem = r.safetyChecks.single { it.name == "Max Bar Spacing" }
            assertEquals("$label stem row", 250.0, stem.limit, 1e-9)
            assertTrue("$label stem row is informational", stem.informational)
            assertTrue("$label stem row cites the wall clause", stem.description.contains("ECP 203 6-5-2-5-1"))
            val base = r.safetyChecks.single { it.name == "Max Bar Spacing (base)" }
            assertEquals("$label base row", 200.0, base.limit, 1e-9)
            for ((what, rebar) in listOf("stem" to r.stemMainRebar, "distribution" to r.stemDistributionRebar,
                                         "toe" to r.toeRebar, "heel" to r.heelRebar)) {
                assertTrue("$label $what: $rebar is ${spacingMm(rebar)} mm apart",
                    spacingMm(rebar) <= 250.0 + 1e-9)
            }
        }
    }

    @Test
    fun `every strip the ACI wall designs is inside the ceiling`() {
        for ((label, input) in walls) {
            val r = ACIRetainingWall().designRetainingWall(input)
            for ((what, rebar) in listOf("stem" to r.stemMainRebar, "distribution" to r.stemDistributionRebar,
                                         "toe" to r.toeRebar, "heel" to r.heelRebar)) {
                assertTrue("$label $what: $rebar is ${spacingMm(rebar)} mm apart",
                    spacingMm(rebar) <= 450.0 + 1e-9)
            }
        }
    }

    @Test
    fun `every strip the SBC wall designs is inside the ceiling`() {
        for ((label, input) in walls) {
            val r = SBCRetainingWall().designRetainingWall(input)
            for ((what, rebar) in listOf("stem" to r.stemMainRebar, "distribution" to r.stemDistributionRebar,
                                         "toe" to r.toeRebar, "heel" to r.heelRebar)) {
                assertTrue("$label $what: $rebar is ${spacingMm(rebar)} mm apart",
                    spacingMm(rebar) <= 450.0 + 1e-9)
            }
        }
    }
}
