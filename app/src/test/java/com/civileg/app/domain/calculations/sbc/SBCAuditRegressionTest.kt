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
 *   Mu_wall = 9.81 * 2.5^3 / 6 * 1.4 = 35.77 kN.m/m   (fluid factor 5.3.7(a))
 *   Vu_wall = 9.81 * 2.5^2 / 2 * 1.4 = 42.92 kN/m
 *   wall rho_min limit (Table 11.6.1, fy>=420) = 0.0012
 * Circular (L=W=6000, H=4000, hW=3500, fcu=35): service hoop stress vs
 *   fr = 0.62*sqrt(0.8*35) = 3.28 MPa (19.2.3.1).
 * Flat slab default input: D = 25*0.25 + 2.0 = 8.25; U = 1.4D + 1.7*3.0 = 16.65
 *   (Table 5.3.1).
 * Joist/hordi min steel (9.6.1.2): max(0.25*sqrt(0.8*30)/420, 1.4/420) = 0.003333
 *   x 150 x 239 = 119.5 mm2, with d = 280 - 25 - 8 - 16/2 = 239 mm (SBC rib effective depth
 *   from the top of the topping to the main-bar centre). The joist span is a MILLIMETRE
 *   input: 4000 / 280 = 14.3 and 6000 / 280 = 21.4 against the Table 9.3.1.1 limit of 16.0.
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

    // ═══ Joist + hordi rib minimum steel and the deflection verdict (C-31, C-49) ═══

    /**
     * Span is a MILLIMETRE input to SBCHordiSlabDesign; the rest of the rib geometry is in mm too
     * (ribWidth 150, totalThickness 280). This helper used to hard-code span = 6.0, i.e. a six
     * MILLIMETRE member, and every span-dependent check then read l/h = 0.0 and passed: a 6 m joist
     * and a 4 m joist both came out assessed with no failure. The span is a parameter now, so each
     * test builds the member its name claims.
     */
    private fun joistResult(spanMm: Double) =
        SBCHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 650.0,
            totalThickness = 280.0, toppingThickness = 50.0, span = spanMm,
            designMoment = 1.0, designShear = 2.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 16.0,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )

    // The SBCJoistSlab twin of this check was deleted with the dead engine (it is unreachable from
    // CalculationFactory, which routes SBC to SBCHordiSlabDesign). The live engine keeps the check.
    //
    // The 9.6.1.2 minimum is rhoMin x b x d, not rhoMin x b x totalThickness: the d that goes with
    // the steel is the rib effective depth 280 - 25 - 8 - 16/2 = 239 mm, so the floor is
    // 0.003333 x 150 x 239 = 119.5 mm2. The old "provided >= 125.0" could not fail: the engine
    // coerces to at least 2 bars of at least 12 mm, so provided is 226.19 for ANY demand here.
    @Test
    fun `sbc hordi - 4 m rib passes deflection at l over h 14_3 and is held at the 9_6_1_2 steel minimum`() {
        val r = joistResult(4000.0)

        // Recomputed here, so the asserted minimum is arithmetic rather than a recorded constant.
        val d = 280.0 - 25.0 - 8.0 - 16.0 / 2.0                                    // 239.0
        val rhoMin = maxOf(0.25 * sqrt(0.8 * 30.0) / 420.0, 1.4 / 420.0)           // 0.0033333
        assertEquals(119.50, rhoMin * 150.0 * d, 0.01)
        assertEquals(rhoMin * 150.0 * d, r.requiredReinforcement, 0.01)

        // provided is the bar floor (2 dia 12 = 226.19 mm2), not the demand: an equality, and equal to
        // 2 x pi/4 x 12^2, so a change of bar floor or of diameter shows up here.
        assertEquals(226.19, r.providedReinforcement, 0.01)
        assertEquals(2.0 * Math.PI / 4.0 * 12.0 * 12.0, r.providedReinforcement, 0.01)

        // 9.8 gives a joist no span/depth table, so there is no PASS line and no l/h ratio for this member: the page
        // states the geometry it checked and declares the deflection not assessed, because 24.2.1 and 24.2.2 require
        // a calculation this page does not make. Was:
        //     val deflection = r.codeNotes.first { it.contains("Deflection deemed-to-satisfy") }
        //     assertTrue(deflection, deflection.contains("PASS"))
        //     assertTrue(deflection, deflection.contains("l/h = 14.3 vs limit 16.0"))
        val deflection = r.codeNotes.firstOrNull { it.contains("9.8.1.2") }
        assertTrue("the page must state the geometry it checked. notes: ${r.codeNotes}", deflection != null)
        assertTrue("it declares the deflection not assessed: $deflection", deflection!!.contains("NOT assessed"))
        assertTrue(
            "and names the clauses it owes: $deflection",
            deflection.contains("24.2.1") && deflection.contains("24.2.2")
        )
        assertFalse("no ratio is stated for a member 9.8 gives no table to: $deflection", deflection.contains("l/h ="))
        assertFalse("no assessed check may fail on a passing member", r.assessedFailure ?: true)
        assertTrue("no failed-check reasons on a passing member", r.failedCheckReasons.orEmpty().isEmpty())

        // The verdict stays INCOMPLETE on purpose, and now for a stronger reason than an approximation: the
        // deflection this member owes under 24.2 is not calculated, so nothing here is a serviceability acceptance.
        assertEquals(false, r.serviceabilityCodeAcceptance ?: true)
        assertFalse("an open deflection is not assessed", r.serviceabilityAssessed)
    }

    @Test
    fun `sbc hordi - 6 m rib at 280 mm meets the 9_8 geometry and its deflection is not assessed`() {
        val r = joistResult(6000.0)

        // This fixture used to assert that the 6 m rib FAILS Table 9.3.1.1 at l/h 21.4. 9.3.1.1's subject is beams
        // and 9.8 gives a joist no span/depth rule at all, so the ratio was never this member's check; what the code
        // requires of it is a calculated deflection under 24.2.1 and 24.2.2, which this page does not make. The old
        // assertions are kept as the record of what the fixture encoded:
        //     assertTrue("the deflection check must be assessed, not skipped", r.serviceabilityAssessed)
        //     assertTrue("a 6 m rib at 280 mm must fail the ratio", r.assessedFailure ?: false)
        //     val warning = r.warnings.first { it.contains("Deflection deemed-to-satisfy FAILED") }
        //     assertTrue(warning, warning.contains("l/h = 21.4 vs limit 16.0"))
        assertFalse("the deflection is not assessed: this page does not calculate it", r.serviceabilityAssessed)
        assertFalse("so it cannot be carried as a code acceptance", r.serviceabilityCodeAcceptance ?: false)
        assertFalse("and the member is not reported safe on a check that was not made", r.isSafe)
        assertFalse("nothing failed, so assessedFailure must not be true", r.assessedFailure ?: false)
        val sentence = (r.codeNotes + r.warnings).firstOrNull { it.contains("24.2.1") }
        assertTrue(
            "the page must state the deflection it does not assess. notes: ${r.codeNotes} warnings: ${r.warnings}",
            sentence != null
        )
        assertTrue("it names 24.2.2 as well: $sentence", sentence!!.contains("24.2.2"))
        assertTrue("it states the geometry it did check: $sentence", sentence.contains("9.8.1.2"))
        assertFalse(
            "it does not claim a failed table ratio this member never had: $sentence",
            sentence.contains("l/h = 21.4")
        )
    }
}
