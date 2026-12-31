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
 * The advanced door takes k = 1.0 for a nonsway member (ACI 318M-14 6.6.4.4.3), so the length below is the member's own
 * length and the slenderness is L / (0.30 h) per axis (6.2.5.1(b)). Three cases, all at fcu 24 MPa, fy 420 MPa, Pu
 * 1000 kN, Mx 20 kN.m, My 10 kN.m, fixed at both ends, and each one is at a length that makes it say something:
 *
 *   400 x 400 at 4.0 m: slenderness 33.33, Pc 5420.2 kN, magnifier 1.326, below the 1.4 limit.
 *   400 x 400 at 5.0 m: slenderness 41.67, Pc 3468.9 kN, magnifier 1.624, above the 1.4 limit and still stable.
 *   300 x 300 at 5.0 m: slenderness 55.56, Pc 1097.6 kN, so 0.75 Pc = 823.2 kN is below Pu and there is no finite
 *                       magnifier at all. That is a different failure from exceeding the limit, and it has its own case.
 */
class AciSecondOrderLimitTest {

    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    private fun advanced(section: Double, lengthM: Double): AdvancedColumnResult =
        ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(section, section),
            fcu = 24.0,
            fy = 420.0,
            axialLoad = 1000.0,
            momentX = 20.0,
            momentY = 10.0,
            unsupportedLength = lengthM,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    @Test
    fun theDecisiveCaseReportsItsMagnifierAndFailsTheLimit() {
        val r = advanced(400.0, 5.0)

        assertTrue("400 x 400 at 5.0 m is slender", r.isSlender)
        assertEquals("slenderness ratio", 41.66666666666667, r.slendernessRatio, 1e-6)

        val delta = r.secondOrderDelta
        assertNotNull("a slender ACI column reports its magnifier", delta)
        // Derived from this call site's own inputs rather than copied from the engine:
        //   section 400 x 400, fcu 24 -> f'c = 19.2, Ec = 4700 sqrt(19.2) = 20594.37 MPa
        //   r   = 0.30 x 400 = 120 mm (6.2.5.1(b)), so slenderness = 5000 / 120 = 41.67 against the 22 limit
        //   Ig  = 400 x 400^3 / 12 = 2.133333e9 mm4
        //   EI  = 0.4 x 20594.37 x 2.133333e9 / (1 + 1.0) = 8.786930e12 N.mm2   (6.6.4.4.4(a), beta_dns = 1.0)
        //   K   = 1.0 (nonsway, 6.6.4.4.3), Lu = 5000 mm -> K Lu = 5000 mm
        //   Pc  = pi^2 x 8.786930e12 / 5000^2 = 3468.9 kN                       (6.6.4.4.2)
        //   Cm  = 1.0, Pu = 1000 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 3468.9)) = 1 / (1 - 0.384355) = 1.624334     (6.6.4.5.2)
        // The 300 x 300 that used to sit here moved to its own case below: at k = 1.0 its 0.75 Pc is 823.2 kN against
        // Pu 1000, so it no longer reports a magnifier over the limit - it reports that the column cannot carry the load.
        assertEquals("magnifier about both axes", 1.624334, delta!!, 0.005)
        assertTrue("the magnifier is above the 1.4 limit", delta > 1.4)

        assertTrue("0.75 Pc is still above Pu, so a finite factor exists", r.secondOrderStable)
        assertFalse("the row must fail past 1.4", r.secondOrderOk)

        // The design moment is the honest magnified one, not a clamped number.
        assertEquals("design moment X is delta times the first-order M2", 20.0 * delta, r.designMomentX!!, 1e-9)
        assertEquals("design moment Y is delta times the first-order M2", 10.0 * delta, r.designMomentY!!, 1e-9)

        // The page says why, in the reader's language, next to the numbers it qualifies.
        assertTrue(
            "the page warns that the magnifier is past the limit",
            r.warnings.any { it.contains("1.4") && it.contains("1.62") }
        )
    }

    @Test
    fun aColumnBelowTheLimitStillPassesTheRow() {
        // The fixture moved rather than the assertion: at k = 1.0 this section at 5.0 m gives 1.624, which is over the
        // limit, so a case named "below the limit" cannot sit there any more. 4.0 m keeps the section and the load and
        // puts the magnifier back under 1.4, which is what this case exists to check.
        val r = advanced(400.0, 4.0)

        val delta = r.secondOrderDelta
        assertNotNull(delta)
        // Same derivation at 4.0 m:
        //   slenderness = 4000 / 120 = 33.33 against the 22 limit
        //   Ig  = 400 x 400^3 / 12 = 2.133333e9 mm4
        //   EI  = 0.4 x 20594.37 x 2.133333e9 / 2 = 8.786930e12 N.mm2
        //   K Lu = 1.0 x 4000 mm -> Pc = pi^2 x 8.786930e12 / 4000^2 = 5420.2 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 5420.2)) = 1 / (1 - 0.245987) = 1.326247
        assertEquals("400 x 400 at 4.0 m magnifier", 1.326247, delta!!, 0.005)
        assertTrue("below 1.4 passes", r.secondOrderOk)
        assertTrue("no warning below the limit", r.warnings.none { it.contains("1.4") })
    }

    @Test
    fun aColumnThatCannotCarryTheLoadAtKOneReportsInstabilityRatherThanAMagnifier() {
        // The 300 x 300 that used to be the decisive case. At k = 1.0 its critical load is 1097.6 kN, so 0.75 Pc is
        // 823.2 kN against Pu 1000 kN: the elastic buckling load is below the applied load and no finite second-order
        // moment exists. That is a different fact from exceeding the 1.4 limit, and the engine says it differently -
        // the magnifier is reported at its 10.0 cap and the row is marked unstable. A row that printed 10.00 without
        // the word would read as a number a reader could try to work with.
        val r = advanced(300.0, 5.0)

        assertTrue("300 x 300 at 5.0 m is slender", r.isSlender)
        assertEquals("slenderness ratio", 55.55555555555556, r.slendernessRatio, 1e-6)
        assertFalse("0.75 Pc is below Pu, so no finite magnifier exists", r.secondOrderStable)
        assertEquals("the magnifier is the cap that says so", 10.0, r.secondOrderDelta!!, 1e-9)
        assertFalse("and the row fails", r.secondOrderOk)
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
            loadCombination = LoadCombination.DEAD_LIVE,
            braced = true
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
