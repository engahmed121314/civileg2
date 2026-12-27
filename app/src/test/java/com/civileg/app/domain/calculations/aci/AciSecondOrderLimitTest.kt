// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318 6.2.5.3: Mu including second-order effects shall not exceed 1.4 Mu from first-order effects.
 *
 * The numbers below are the ones the engines produce for these inputs. A probe produced them once; these assertions are
 * what keeps them true, so a page that starts accepting a magnifier above the limit fails here instead of printing a
 * number a reader takes as acceptable.
 *
 * Case: 300 x 300, fcu 24 MPa, fy 420 MPa, Pu 1000 kN, Mx 20 kN.m, My 10 kN.m, unsupported length 5.0 m, fixed at both
 * ends. Slenderness 36.1 against the 22 limit, magnifier 1.74 about both axes, which is above 1.4.
 */
class AciSecondOrderLimitTest {

    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    private fun advanced(section: Double): AdvancedColumnResult =
        ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(section, section),
            fcu = 24.0,
            fy = 420.0,
            axialLoad = 1000.0,
            momentX = 20.0,
            momentY = 10.0,
            unsupportedLength = 5.0,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    @Test
    fun theDecisiveCaseReportsItsMagnifierAndFailsTheLimit() {
        val r = advanced(300.0)

        assertTrue("300 x 300 at 5.0 m is slender", r.isSlender)
        assertEquals("slenderness ratio", 36.111111111111114, r.slendernessRatio, 1e-6)

        val delta = r.secondOrderDelta
        assertNotNull("a slender ACI column reports its magnifier", delta)
        // 2.0544, derived from this call site's own inputs rather than copied from the engine:
        //   section 300 x 300, fcu 24 -> f'c = 19.2, Ec = 4700 sqrt(19.2) = 20594.37 MPa
        //   Ig  = 300 x 300^3 / 12                     = 6.750000e8 mm4
        //   EI  = 0.4 x 20594.37 x 6.750000e8 / (1 + 1.0) = 2.780240e12 N.mm2   (6.6.4.4.4(a), beta_dns = 1.0 default)
        //   K   = 0.65 (FIXED/FIXED, EndCondition.FIXED), Lu = 5000 mm -> K Lu = 3250 mm
        //   Pc  = pi^2 x 2.780240e12 / 3250^2           = 2597.857 kN           (6.6.4.4.2)
        //   Cm  = 1.0 (calculateMomentMagnification's default), Pu = 1000 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 2597.857))   = 1 / (1 - 0.513244) = 2.054415     (6.6.4.5.2)
        // The 1.74 this used to pin was not reproducible from these inputs at the old beta_dns of 0.6 either: the same
        // expression gives 1.6966 there, and 1.1493 on the 400 below against the 1.16 it pinned. Those were engine
        // values copied into a golden, which is the thing this test is no longer allowed to do.
        assertEquals("magnifier about both axes", 2.0544, delta!!, 0.005)
        assertTrue("the magnifier is above the 1.4 limit", delta > 1.4)

        assertTrue("0.75 Pc is still above Pu, so a finite factor exists", r.secondOrderStable)
        assertFalse("the row must fail past 1.4", r.secondOrderOk)

        // The design moment is the honest magnified one, not a clamped number.
        assertEquals("design moment X is delta times the first-order M2", 20.0 * delta, r.designMomentX!!, 1e-9)
        assertEquals("design moment Y is delta times the first-order M2", 10.0 * delta, r.designMomentY!!, 1e-9)

        // The page says why, in the reader's language, next to the numbers it qualifies.
        assertTrue(
            "the page warns that the magnifier is past the limit",
            r.warnings.any { it.contains("1.4") && it.contains("2.05") }
        )
    }

    @Test
    fun aColumnBelowTheLimitStillPassesTheRow() {
        val r = advanced(400.0)

        val delta = r.secondOrderDelta
        assertNotNull(delta)
        // Same derivation, 400 x 400:
        //   Ig  = 400 x 400^3 / 12 = 2.133333e9 mm4
        //   EI  = 0.4 x 20594.37 x 2.133333e9 / 2 = 8.786930e12 N.mm2
        //   Pc  = pi^2 x 8.786930e12 / 3250^2 = 8210.511 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 8210.511)) = 1 / (1 - 0.162393) = 1.193878
        assertEquals("400 x 400 magnifier", 1.19388, delta!!, 0.005)
        assertTrue("below 1.4 passes", r.secondOrderOk)
        assertTrue("no warning below the limit", r.warnings.none { it.contains("1.4") })
    }

    @Test
    fun anEcpAdvancedColumnReportsNoSecondOrderRow() {
        val r = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(300.0, 300.0),
            fcu = 24.0,
            fy = 420.0,
            axialLoad = 1000.0,
            momentX = 20.0,
            momentY = 10.0,
            unsupportedLength = 5.0,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // 6-4-5 gives the additional moment as its own quantity: there is no 1.4 cap, and the exemption must not turn
        // into a row an ECP column never had.
        assertNull("ECP reports no second-order ratio", r.secondOrderDelta)
        assertTrue("and therefore nothing to fail", r.secondOrderOk)
    }

    @Test
    fun theStandalonePageStillReportsTheSameRatioAndTheSameFailure() {
        // The engine's one constructor argument is a SettingsManager, and that now needs its SharedPreferences store, so
        // SettingsManager() has no candidate. The shared test helper builds the engine with a store that throws on every
        // read, which also keeps this test proving that the column path reads no settings.
        // The bracing condition is an input on every code now: the ratio this test pins is the nonsway one, so the
        // fixture enters braced rather than leaving the engine to take that answer on the engineer's behalf.
        val r = testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 1000.0, mx = 20.0, my = 10.0,
            fcu = 24.0, fy = 420.0, code = DesignCode.ACI, clearHeight = 5000.0,
            bracing = ColumnBracing.Braced
        )

        val row = r.safetyChecks.firstOrNull { it.name == "Second-order moment (6.2.6)" }
        assertNotNull("the standalone page keeps its row", row)
        assertEquals("its ratio does not move", 1.6792739072407434, row!!.value, 1e-9)
        assertEquals("its limit does not move", 1.4, row.limit, 0.0)
        assertFalse("and it still refuses past the limit", row.isSafe)
    }
}
