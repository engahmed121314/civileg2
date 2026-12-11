package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One verdict per joist page, with three states, asserted from the engine's own output.
 *
 * The flag [SlabDesignResult.isSafe] answers one question: did every check that ran pass? It does not
 * answer "is this member accepted", and it never did - it used to answer it by folding the deflection
 * into the flag, which made an unperformed check and a failed check print the same way, and made the
 * flag alone unreadable on every surface that trusted it.
 *
 * The three states live in [HordiVerdict.classify] and in [SlabDesignResult.engineeringAcceptance]:
 * FAIL when an assessed check failed, INCOMPLETE when nothing failed but a required check did not run
 * or did not amount to a code acceptance, COMPLETE only when everything needed ran and passed.
 *
 * The ECP joist has a ribbed row in Table 4-1, so all three states are reachable and each case below
 * reaches one. The SBC joist has no deemed-to-satisfy row of its own - 9.8.1 defers to the beam table -
 * so its deflection can never be a code acceptance and the two SBC cases both land on INCOMPLETE while
 * the flag reports that every check that ran passed. That is the widening: the flag is no longer the
 * verdict, and neither page can read COMPLETE without the check that the code actually accepts.
 */
class JoistVerdictThreeStatesTest {

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun ecp(
        span: Double,
        support: SlabSupportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loading: DeflectionLoadingApplicability = ordinary
    ): SlabDesignResult = ECPHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0,
        totalThickness = 250.0, toppingThickness = 50.0, span = span,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        barBondClass = BarBondClass.DEFORMED, supportCondition = support,
        loadingApplicability = loading)

    private fun sbc(
        span: Double,
        support: SlabSupportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loading: DeflectionLoadingApplicability = ordinary
    ): SlabDesignResult = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = 70.0, span = span,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 20.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED, supportCondition = support,
        loadingApplicability = loading)

    // ── ECP: the three states, one case each ────────────────────────────────────────────────────────

    @Test
    fun `missing support condition is INCOMPLETE, not FAIL and not COMPLETE`() {
        val r = ecp(4000.0, SlabSupportCondition.UNSPECIFIED)
        assertFalse("no support condition was declared, so the check did not run", r.serviceabilityAssessed)
        assertTrue("nothing failed, so there is no named failure: ${r.failedCheckReasons}", r.assessedFailure != true)
        assertEquals("an unperformed check is INCOMPLETE. reasons: ${r.failedCheckReasons}",
            HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classify(r).kind)
        assertFalse("an incomplete result is never accepted", r.engineeringAcceptance)
    }

    @Test
    fun `under the Table 4-1 limit is COMPLETE`() {
        // 4000/250 = 16.0 <= 20.59 x 0.80 = 16.47 (ribbed, simply supported, T-section delta)
        val r = ecp(4000.0)
        assertTrue(r.serviceabilityAssessed)
        assertEquals("a satisfied deemed-to-satisfy row is a code acceptance for a ribbed slab",
            true, r.serviceabilityCodeAcceptance)
        assertTrue("every check ran and passed, so the flag is true", r.isSafe)
        assertEquals(HordiVerdict.Kind.COMPLETE, HordiVerdict.classify(r).kind)
        assertTrue("nothing is outstanding, so the result is accepted", r.engineeringAcceptance)
    }

    @Test
    fun `over the Table 4-1 limit is FAIL`() {
        // 6000/250 = 24.0 > 16.47: the deemed-to-satisfy row is exceeded
        val r = ecp(6000.0)
        assertTrue(r.serviceabilityAssessed)
        assertTrue("an exceeded table is a named failure, not a missing input", r.assessedFailure == true)
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classify(r).kind)
        assertFalse("a failed check is never accepted", r.engineeringAcceptance)
    }

    // ── SBC: the flag stops lying, the verdict stays INCOMPLETE ────────────────────────────────────

    @Test
    fun `SBC joist under the beam table is INCOMPLETE while the flag reports the checks that ran`() {
        // 4000/350 = 11.4, inside the 9.3.1.1 beam row, but 9.8.1 states no joist row of its own
        val r = sbc(4000.0)
        assertTrue("every check the page runs passed, so the flag is true and no longer means certified",
            r.isSafe)
        assertTrue("the ratio was computed", r.serviceabilityAssessed)
        assertFalse("the beam table applied to a joist is not a code acceptance",
            r.serviceabilityCodeAcceptance == true)
        assertTrue(r.assessedFailure != true)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classify(r).kind)
        assertFalse("not a code acceptance, so never accepted", r.engineeringAcceptance)
    }

    @Test
    fun `SBC joist with an undeclared support condition is INCOMPLETE, not FAIL`() {
        val r = sbc(4000.0, SlabSupportCondition.UNSPECIFIED)
        assertFalse(r.serviceabilityAssessed)
        assertTrue(r.assessedFailure != true)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classify(r).kind)
        assertFalse(r.engineeringAcceptance)
    }
}
