package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC rib chooser's fallback, and why it is the largest bar rather than a number.
 *
 * The chooser walks the page's list (12, 14, 16, 20, 25, 32 mm) and takes the first diameter whose whole
 * number of bars fits the rib in ONE row at SBC 304-CR 2018 25.2.1 clear spacing. When no diameter passes,
 * the rule has run out of bars to step to, and the fallback is the last one it tried - the largest in the
 * list. It used to be the literal 16.0 mm, which is neither the largest bar nor the bar the rule steps to:
 * 16 mm is one of the diameters the one-row test had just refused, so the page reported a bar its own rule
 * had rejected, and nothing on the page chose it.
 *
 * Section for both cases (mm): fcu 30 -> f'c = 0.8 x 30 = 24, fy 420, bw 160, h 540, topping 60, cover 20
 * (the Table 20.6.1.3.1 joist minimum), link 8, main bar dia 16, so d = 540 - 20 - 8 - 16/2 = 504 measured
 * from the top of the topping (HordiEffectiveDepth). rho_min = max(0.25 sqrt(24)/420, 1.4/420) = 0.003333.
 *
 * One row at 25.2.1 clear spacing (the greater of 25 mm, db and 4/3 x 20 = 26.67 mm) across
 * 160 - 2 x (20 + 8) = 104 mm: 3 bars of 12, 14 or 16 mm, 2 bars of 20, 25 or 32 mm. So the most steel one
 * row of this rib can carry is 2 phi 32 = 1608.50 mm2, and every demand above that has no one-row answer.
 */
class SBCHordiSlabRibBarFallbackTest {

    private fun design(designMoment: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0,
        fy = 420.0,
        ribWidth = 160.0,
        ribSpacing = 600.0,
        totalThickness = 540.0,
        toppingThickness = 60.0,
        span = 6000.0, // l/h = 6000/540 = 11.1 <= 16 (Table 9.3.1.1, simply supported, fy 420)
        designMoment = designMoment,
        designShear = 20.0, // phi Vc = 55.4 kN, so shear passes and cannot be the reason for a verdict
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 20.0,
        linkDiaMm = 8.0,
        mainBarDiaMm = 16.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    )

    @Test
    fun `no diameter fits one row, so the largest bar is reported and the arrangement is the failure`() {
        // Mu 245: Rn = 245e6/(0.9*160*504^2) = 6.6980, disc = 1 - 2*6.6980/20.4 = 0.34334,
        // rho = (20.4/420)*(1 - sqrt(0.34334)) = 0.020111 > rho_min, As = 0.020111*160*504 = 1621.75.
        // The walk at 1621.75: 12 mm -> 15 bars in 5 rows, 14 -> 11 in 4, 16 -> 9 in 3, 20 -> 6 in 3,
        // 25 -> 4 in 2, 32 -> 3 in 2. None is one row, so the fallback decides the bar: 32 mm.
        val r = design(designMoment = 245.0)

        assertEquals("nothing fits one row, so the largest bar in the list is the fallback",
            32.0, r.barDiameter!!, 0.0)
        // 3 phi 32 = 2412.74 mm2, laid out 2 + 1 at 2 per row, which is the failure this section carries.
        assertEquals(2412.7431, r.providedReinforcement, 1e-3)
        assertTrue("the fallback must cover the demand it was asked for: provided " +
            "${r.providedReinforcement} against required ${r.requiredReinforcement}",
            r.providedReinforcement >= r.requiredReinforcement)
        assertTrue("the arrangement is what fails, and it must be named: ${r.warnings}",
            r.warnings.any { it.contains("need 2 rows (2 + 1)") })
        assertTrue("the failed check must carry the arrangement reason: ${r.failedCheckReasons}",
            r.failedCheckReasons?.any { it.contains("need 2 rows (2 + 1)") } == true)
        assertTrue("the page must say the chooser found nothing rather than leave the largest bar " +
            "unexplained: ${r.codeNotes}",
            r.codeNotes.any { it.contains("no diameter in 12, 14, 16, 20, 25, 32 mm fits this rib in one row") })
        assertTrue("the bar that is reported must be the one the note prints: ${r.codeNotes}",
            r.codeNotes.any { it.contains("Main: 3Ø32") })
        assertFalse("a rib whose bars need two rows is not a safe section", r.isSafe)
        assertTrue("a refused arrangement is a failed check, not a missing input", r.assessedFailure == true)
    }

    @Test
    fun `the largest bar chosen by the rule in one row is not the fallback`() {
        // Mu 240: As = 1577.39, which is below the one-row capacity of 2 phi 32 = 1608.50, so the walk
        // reaches 32 mm and it passes on its own merit: 2 bars in one row. Same bar as the case above,
        // chosen by the rule rather than by the fallback, so the fallback note must not appear.
        val r = design(designMoment = 240.0)

        assertEquals(32.0, r.barDiameter!!, 0.0)
        assertEquals("2 phi 32 in one row", 1608.4951, r.providedReinforcement, 1e-3)
        assertFalse("32 mm passed the one-row test here, so the chooser did not fall back: ${r.codeNotes}",
            r.codeNotes.any { it.contains("no diameter in") })
        assertFalse("two bars in one row is an arrangement this rib builds: ${r.warnings}",
            r.warnings.any { it.contains("need 2 rows") })
    }
}
