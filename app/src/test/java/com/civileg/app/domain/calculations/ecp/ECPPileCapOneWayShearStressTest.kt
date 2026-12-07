package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP pile cap: the one-way shear at the pile perimeter runs on the one-way shear stress of ECP 203 Eq 4-29,
 * qcu = 0.16 sqrt(fcu/gc), not on the punching stress 0.316 sqrt(fcu/gc). The two differ by 1.98 at every fcu, so the check
 * used to pass a cap that fails.
 *
 * Case: fcu 30, fy 400, pile diameter 400, 4 piles. gc = 1.5.
 *   spacing = max(3 x 400, 750) = 1200, edge distance = 500, cap 2200 x 2200, thickness = max(1200/3, 400) rounded up = 400,
 *   d = 400 - 50 (FootingCover, ECP member cast in ground) - 10 = 340.
 *   Pile-perimeter shear area = pi x 400 x 340 = 427,257 mm2 (the app's own model, not a clause).
 *   qcu, one-way (Eq 4-29) = 0.16 sqrt(30/1.5) = 0.16 x 4.4721 = 0.7155 N/mm2.
 *   The punching stress that was used instead = 0.316 x 4.4721 = 1.4132 N/mm2, 1.98 times larger.
 *
 * Loads 1300 kN over 4 piles: 325 kN per pile -> vu = 325,000 / 427,257 = 0.7607 N/mm2.
 *   0.7607 > 0.7155 -> fails one-way shear (and 0.7607 < 1.4132, so the old constant passed it).
 *   Punching at the same geometry: b0 = 4 x (400 + 340) = 2960 mm, vu = 1,300,000 / (2960 x 340) = 1.2917 N/mm2 against
 *   qcup = min(2.359, 2.120, 1.4132, 1.70) = 1.4132 -> punching passes. The cap is also reported unsafe on its strut angle
 *   (atan(340/600) = 29.5 deg against the app's 40 deg), a separate condition; what this file pins is the one-way shear warning,
 *   which is printed only when the demand exceeds the Eq 4-29 stress.
 *
 * Loads 900 kN over 4 piles: 225 kN per pile -> vu = 225,000 / 427,257 = 0.5266 N/mm2 < 0.7155 -> passes, so the warning is not
 * printed for every cap.
 */
class ECPPileCapOneWayShearStressTest {
    private val engine = ECPFooting()

    private fun cap(columnLoads: Double) = engine.designPileCap(
        fcu = 30.0, fy = 400.0, pileLoad = 600.0, numberOfPiles = 4, pileDiameter = 400.0, columnLoads = columnLoads
    )

    @Test
    fun `a cap that fails one-way shear says so, on the Eq 4-29 stress`() {
        val r = cap(1300.0)
        val qcu = 0.16 * sqrt(30.0 / 1.5)
        val shear = r.warnings.filter { it.contains("Eq 4-29") }
        assertTrue("the one-way shear warning is missing: ${r.warnings}", shear.isNotEmpty())
        assertTrue("the warning does not carry the demand: $shear", shear.any { it.contains("0.761") })
        assertTrue("the warning does not carry the Eq 4-29 capacity: $shear", shear.any { it.contains(String.format("%.3f", qcu)) })
        assertFalse("the cap is reported safe while it fails one-way shear", r.isSafe)
    }

    @Test
    fun `the same cap passes when the demand is below the one-way stress`() {
        val r = cap(900.0)
        assertTrue(
            "a shear warning is printed for a cap whose demand is below qcu: ${r.warnings}",
            r.warnings.none { it.contains("Eq 4-29") }
        )
    }

    @Test
    fun `the one-way stress is not the punching constant`() {
        // The guard against a revert: at fcu 30 the two constants are 0.7155 and 1.4132, and the cap above sits between them.
        val qcu = ECP2025ConcreteShear.oneWayQcu(30.0, 1.5)
        assertTrue("one-way qcu is not 0.16 sqrt(fcu/gc)", kotlin.math.abs(qcu - 0.16 * sqrt(20.0)) < 1e-9)
        assertTrue("one-way qcu has drifted towards the punching constant", qcu < 0.316 * sqrt(20.0) / 1.5)
    }
}
