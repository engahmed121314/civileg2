package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab
import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The bar row (todo-01M93MND5S4BMGKENW8PP99B9G): the effective depth a result reports is the depth of the section the
 * design produced, so it is formed on the bar the design chose and not on the bar the site assumed before choosing.
 *
 * Every assertion is a relation between numbers the result itself carries - the bar it chose, the perimeter or the
 * capacity it formed - so there is no hand number here to tune, and each case states that the chosen bar differs from
 * the seed the site used to assume: a case whose bar happened to equal its seed would pass on the old code and prove
 * nothing, so that check is part of the test rather than a note about it.
 *
 * SBC 304-CR-2018 Table 20.6.1.3.1 gives the cover, and [SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER] is the row
 * for a slab not exposed to weather (20 mm), which is the member every case below designs.
 */
class AdvancedSlabBarDrivesDepthTest {

    private val row = SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    private val cover = row.coverMm

    /** Vc = 0.17 λ √f'c b d with λ = 1 and b = 1000 mm, the expression ACIAdvancedSlab forms for a one-metre strip. */
    private fun aciShearPerMetre(fcPrime: Double, d: Double): Double = 0.17 * sqrt(fcPrime) * d

    @Test
    fun `a flat plate's punching section is formed on the bar its flexure design chose`() {
        val thickness = 200.0
        val column = 400.0
        val fcu = 30.0
        val r = ACIAdvancedSlab(row).designSlab(
            SlabType.FlatPlate(thickness, 6.0, 7.5, column), fcu, 420.0, 8.0, 12.0, null, LoadCombination.DEAD_LIVE
        )

        val chosen = r.flexureResult.barDiameter
        assertTrue(
            "the chosen bar must differ from the Φ${ACIAdvancedSlab.SEED_BAR_SLAB_MM} seed, or this case cannot tell " +
                "the seed depth from the design depth; it chose Φ$chosen",
            chosen != ACIAdvancedSlab.SEED_BAR_SLAB_MM
        )

        // bo = 2(c1 + d) + 2(c2 + d) = 2(c1 + c2) + 4d, so the perimeter the check reports carries its own d.
        val dFromPerimeter = (r.punchingShearCheck!!.criticalPerimeter - 2.0 * (column + column)) / 4.0
        val dOnChosenBar = thickness - cover - chosen / 2.0
        assertEquals(
            "punching d must be the depth of the section the flexure design placed: h - cover - Φ$chosen/2",
            dOnChosenBar, dFromPerimeter, 1e-6
        )
        assertEquals(
            "the flexure Vc must be formed at the same depth",
            aciShearPerMetre(0.8 * fcu, dOnChosenBar), r.flexureResult.shearCapacity, 1e-9
        )
    }

    @Test
    fun `a lightly loaded flat plate forms both depths on the small bar it chose`() {
        val thickness = 200.0
        val column = 400.0
        val fcu = 30.0
        val r = ACIAdvancedSlab(row).designSlab(
            SlabType.FlatPlate(thickness, 6.0, 7.5, column), fcu, 420.0, 1.0, 1.0, null, LoadCombination.DEAD_LIVE
        )

        val chosen = r.flexureResult.barDiameter
        assertTrue(
            "the chosen bar must differ from the Φ${ACIAdvancedSlab.SEED_BAR_SLAB_MM} seed, or this case proves " +
                "nothing; it chose Φ$chosen",
            chosen != ACIAdvancedSlab.SEED_BAR_SLAB_MM
        )

        val dFromPerimeter = (r.punchingShearCheck!!.criticalPerimeter - 2.0 * (column + column)) / 4.0
        val dOnChosenBar = thickness - cover - chosen / 2.0
        assertEquals(
            "the light case's punching d must also be formed on the bar it chose",
            dOnChosenBar, dFromPerimeter, 1e-6
        )
        assertEquals(
            "the light case's Vc must be formed at the same depth",
            aciShearPerMetre(0.8 * fcu, dOnChosenBar), r.flexureResult.shearCapacity, 1e-9
        )
    }

    @Test
    fun `the ACI topping's shear capacity is formed at the depth its chosen bar gives`() {
        val toppingThickness = 100.0
        val fcPrime = 24.0
        val r = ACIAdvancedSlab(row).designToppingSlab(
            toppingThickness = toppingThickness, fcPrime = fcPrime, fy = 420.0, wu = 10.0, ribSpacing = 600.0
        )

        val chosen = r.barDiameter
        assertTrue(
            "the topping bar is chosen from the market diameters, all of them larger than the " +
                "Φ${ACIAdvancedSlab.SEED_BAR_TOPPING_MM} seed, so the two depths must differ",
            chosen > ACIAdvancedSlab.SEED_BAR_TOPPING_MM
        )
        val dOnChosenBar = toppingThickness - cover - chosen / 2.0
        assertEquals(
            "the topping's shear capacity must be formed at h - cover - Φ$chosen/2",
            aciShearPerMetre(fcPrime, dOnChosenBar), r.shearCapacity, 1e-9
        )
    }

    @Test
    fun `the SBC hordi rib is sheared at the depth its chosen rib bar gives`() {
        val totalThickness = 300.0
        val blockHeight = 200.0
        val ribWidth = 150.0
        val ribSpacing = 600.0
        val r = SBCAdvancedSlab().designOneWayHordiSlab(
            fcu = 30.0,
            fy = 420.0,
            totalThickness = totalThickness,
            ribWidth = ribWidth,
            ribSpacing = ribSpacing,
            blockWidth = 400.0,
            blockHeight = blockHeight,
            span = 6000.0,
            supportConditions = SlabSupportConditions(
                EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS,
                EdgeCondition.CONTINUOUS, EdgeCondition.CONTINUOUS
            ),
            totalLoad = 12.0,
            coverRow = row
        )

        val ribBar = r.reinforcementLayout.bottomBars.diameter
        val dOnChosenBar = blockHeight - cover - ribBar / 2.0
        assertEquals(
            "the rib's shear section must be the depth of the section its own Φ$ribBar bar gives",
            dOnChosenBar, r.shearCheck.criticalSection, 1e-9
        )
        // SBC 304 9.3 strength reduction factor for shear is 0.75, and the capacity is the same expression per rib.
        assertEquals(
            "the rib's Vc must be formed at the same depth",
            0.75 * 0.17 * sqrt(0.8 * 30.0) * ribWidth * dOnChosenBar / 1000.0, r.shearCheck.shearCapacity, 1e-9
        )
    }
}
