package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318M-14 11.7.2.1, cast-in-place wall: "Spacing s of longitudinal bars in cast-in-place walls shall not exceed the
 * lesser of 3h and 450 mm." ACI 318M-14 7.7.2.3, slab or footing strip: "Maximum spacing s of deformed reinforcement
 * shall be the lesser of 3h and 450 mm." SBC 304-CR-18 prints 11.7.2.1 with the same text.
 *
 * A 1 m design strip carries one bar per 1000/n mm, so a ceiling of C mm means at least ceil(1000/C) bars whatever the
 * required area is. Both engines used to pass CEILING_NOT_READ here and answered the area alone, which is how a 400 mm
 * footing came back with a single bar at 1000 mm on centres.
 */
class AciSbcRetainingWallCeilingTest {

    private val input = RetainingWallInput(
        wallHeight = 4.0,
        stemBaseThickness = 0.40,
        stemTopThickness = 0.30,
        baseWidth = 3.0,
        baseThickness = 0.40,
        toeLength = 0.80,
        heelLength = 1.60,
        soilDensity = 18.0,
        frictionAngle = 30.0,
        surchargeLoad = 10.0,
        waterTableDepth = 10.0,
        fcu = 25.0,
        fy = 420.0,
        baseFrictionCoeff = 0.5,
        soilBearingCapacity = 200.0
    )

    /** The ceiling the clause gives for a member of this thickness, in mm. */
    private fun ceilingFor(thicknessMm: Double) = minOf(3.0 * thicknessMm, 450.0)

    private fun count(rebar: String): Int {
        val digits = rebar.takeWhile { it.isDigit() }
        assertTrue("a bar callout starts with a count: '$rebar'", digits.isNotEmpty())
        return digits.toInt()
    }

    /** The fewest bars a 1 m strip can carry under a ceiling of [ceilingMm]. */
    private fun fewestBars(ceilingMm: Double): Int = Math.ceil(1000.0 / ceilingMm).toInt()

    private fun assertSpacingWithin(rebar: String, thicknessMm: Double, where: String) {
        val n = count(rebar)
        val spacing = 1000.0 / n
        val ceiling = ceilingFor(thicknessMm)
        assertTrue(
            "$where: $rebar is ${"%.0f".format(spacing)} mm on centres, above the ${"%.0f".format(ceiling)} mm " +
                "ceiling for a ${"%.0f".format(thicknessMm)} mm member",
            spacing <= ceiling + 1e-9
        )
    }

    private val sbc by lazy { SBCRetainingWall().designRetainingWall(input) }
    private val aci by lazy { ACIRetainingWall().designRetainingWall(input) }

    @Test fun sbcStemMainBarsRespectTheCeiling() =
        assertSpacingWithin(sbc.stemMainRebar, 400.0, "SBC stem main")

    @Test fun sbcStemDistributionBarsRespectTheCeiling() =
        assertSpacingWithin(sbc.stemDistributionRebar, 300.0, "SBC stem distribution")

    @Test fun sbcToeBarsRespectTheCeiling() =
        assertSpacingWithin(sbc.toeRebar, 400.0, "SBC toe")

    @Test fun sbcHeelBarsRespectTheCeiling() =
        assertSpacingWithin(sbc.heelRebar, 400.0, "SBC heel")

    @Test fun aciStemMainBarsRespectTheCeiling() =
        assertSpacingWithin(aci.stemMainRebar, 400.0, "ACI stem main")

    @Test fun aciStemDistributionBarsRespectTheCeiling() =
        assertSpacingWithin(aci.stemDistributionRebar, 300.0, "ACI stem distribution")

    @Test fun aciToeBarsRespectTheCeiling() =
        assertSpacingWithin(aci.toeRebar, 400.0, "ACI toe")

    @Test fun aciHeelBarsRespectTheCeiling() =
        assertSpacingWithin(aci.heelRebar, 400.0, "ACI heel")

    /**
     * The ceiling is a maximum spacing, not a target: the count must be the fewest the clause allows for this area. A
     * count above it means the thickness reached the clause in the wrong unit - a stem 0.40 m taken as 0.40 mm gives a
     * 1.2 mm ceiling and twelve bars at 83 mm, which no assertion on "within the ceiling" would notice.
     */
    private fun assertCountIsTheMinimum(rebar: String, thicknessMm: Double, where: String) {
        val n = count(rebar)
        val expected = fewestBars(ceilingFor(thicknessMm))
        assertTrue(
            "$where: $rebar is $n bars, and a ${"%.0f".format(ceilingFor(thicknessMm))} mm ceiling over 1 m asks for " +
                "$expected and no more",
            n == expected
        )
    }

    @Test fun sbcCountsAreTheMinimumTheCeilingNeeds() {
        assertCountIsTheMinimum(sbc.stemMainRebar, 400.0, "SBC stem main")
        assertCountIsTheMinimum(sbc.stemDistributionRebar, 300.0, "SBC stem distribution")
        assertCountIsTheMinimum(sbc.toeRebar, 400.0, "SBC toe")
        assertCountIsTheMinimum(sbc.heelRebar, 400.0, "SBC heel")
    }

    @Test fun aciCountsAreTheMinimumTheCeilingNeeds() {
        assertCountIsTheMinimum(aci.stemMainRebar, 400.0, "ACI stem main")
        assertCountIsTheMinimum(aci.stemDistributionRebar, 300.0, "ACI stem distribution")
        assertCountIsTheMinimum(aci.toeRebar, 400.0, "ACI toe")
        assertCountIsTheMinimum(aci.heelRebar, 400.0, "ACI heel")
    }

    @Test
    fun aThinMemberTakesThreeHNotTheFlat() {
        assertTrue("a 100 mm member gives 300 mm",
            FootingBarSpacingCeiling.lesserOfCeilingMm(100.0) == 300.0)
        assertTrue("a 400 mm footing gives the flat 450",
            FootingBarSpacingCeiling.lesserOfCeilingMm(400.0) == 450.0)
        assertTrue("a 150 mm member is exactly the flat",
            FootingBarSpacingCeiling.lesserOfCeilingMm(150.0) == 450.0)
    }
}
