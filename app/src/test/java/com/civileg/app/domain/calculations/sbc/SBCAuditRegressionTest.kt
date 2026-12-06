package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

/**
 * Regression tests for the worker-C SBC 304 audit fixes:
 *  C-2/C-14/C-15/C-51/C-52 (tank), C-28/C-29/C-44/C-45/C-46 (flat slab),
 *  C-47/C-48/C-49 (joist), C-31/C-50 (hordi).
 *
 * Tank vectors (rectangular, L=6000 W=4000 H=3000 hW=2500, fcu=30, fy=420):
 *   Mu_wall = 9.81 * 2.5^3 / 6 * 1.4 = 35.77 kN.m/m   (fluid factor 5.3.7(a), p.30)
 *   Vu_wall = 9.81 * 2.5^2 / 2 * 1.4 = 42.92 kN/m
 *   wall rho_min limit (Table 11.6.1, p.87, fy>=420) = 0.0012
 * Circular (L=W=6000, H=4000, hW=3500, fcu=35): service hoop stress vs
 *   fr = 0.62*sqrt(0.8*35) = 3.28 MPa (19.2.3.1, p.151).
 * Flat slab default input: D = 25*0.25 + 2.0 = 8.25; U = 1.4D + 1.7*3.0 = 16.65
 *   (Table 5.3.1, printed p.32).
 * Joist/hordi min steel (9.6.1.2, p.67): max(0.25*sqrt(24)/420, 1.4/420) = 0.003333
 *   x 150 x 250 = 125.0 mm2 (d = 280 - 20 - 10).
 */
class SBCAuditRegressionTest {

    // ═══ Tank: SBCTank (C-2, C-14, C-15, C-51, C-52) ═══

    @Test
    fun `sbc tank - rectangular wall moment and shear factored by 1_4`() {
        val r = SBCTank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(35.77, r.maxMomentWall, 0.05)
        assertEquals(42.92, r.maxShearWall, 0.05)
    }

    @Test
    fun `sbc tank - wall min steel check uses Table 11_6_1 gross ratio`() {
        val r = SBCTank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Reinforcement Ratio" }
        // The row prints the ratio as a percent, the same scale as its sibling "Wall Flexural Minimum": the
        // Table 11.6.1 minimum on the gross area is 0.0012 as a ratio and prints as 0.12 %. The unit is asserted
        // beside the number so a change of scale cannot pass on the number alone.
        assertEquals(0.12, check.limit, 1e-9)
        assertEquals("%", check.unit)
    }

    @Test
    fun `sbc tank - circular hoop crack check is service stress in MPa`() {
        val r = SBCTank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 420.0, TankType.CIRCULAR_GROUND)
        val check = r.safetyChecks.first { it.name.contains("Hoop Tension") }
        assertEquals("MPa", check.unit)
        assertEquals(0.62 * sqrt(0.8 * 35.0), check.limit, 0.01)
        assertTrue("service hoop stress well under fr for a 200mm wall", check.isSafe)
    }

    // ═══ Flat slab: SBCFlatSlab (C-44 gravity combination) ═══

    @Test
    fun `sbc flat slab - gravity combination is 1_4D + 1_7L`() {
        val r = SBCFlatSlab().design(FlatSlabInput())
        assertEquals(8.25, r.totalDeadLoad, 0.01)
        assertEquals(16.65, r.totalFactoredLoad, 0.01)
    }

    // ═══ Joist + hordi rib minimum steel (C-31, C-49) ═══

    private fun joistResult(engine: com.civileg.app.domain.calculations.base.HordiSlabDesign) =
        engine.designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 650.0,
            totalThickness = 280.0, toppingThickness = 50.0, span = 6.0,
            designMoment = 1.0, designShear = 2.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 16.0,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )

    @Test
    fun `sbc joist - rib min steel 9_6_1_2 governs under tiny moment`() {
        val r = joistResult(SBCJoistSlab())
        assertTrue("provided >= 9.6.1.2 minimum 125.0 mm2 (d = 280-20-10 = 250)",
            r.providedReinforcement >= 125.0)
    }

    @Test
    fun `sbc hordi - rib min steel 9_6_1_2 governs under tiny moment`() {
        val r = joistResult(SBCHordiSlabDesign())
        assertTrue("provided >= 9.6.1.2 minimum", r.providedReinforcement >= 125.0)
    }
}
