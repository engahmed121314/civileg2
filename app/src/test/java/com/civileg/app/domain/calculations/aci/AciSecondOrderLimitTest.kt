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
    fun aBracedColumnPastItsStabilityLimitIsNotDesignable() {
        val r = advanced(300.0)

        assertTrue("300 x 300 at 5.0 m is slender", r.isSlender)
        // k = 1.0 for a braced member (6.6.4.4.3), so the effective length is the full 5000 mm and the ratio is
        // 5000 / 90.0, where the old averaged 0.65 gave 3250 / 90.0 = 36.11.
        assertEquals("slenderness ratio at He = 5000 mm", 55.55555555555556, r.slendernessRatio, 1e-6)

        // This is the state the page could not reach while k was 0.65, and the reason this fixture stays where it is.
        // 6.6.4.4.4(a): EI = 0.4 Ec Ig / (1 + beta_dns) = 2.780240e12 N.mm2, so Pc = pi^2 x 2.780240e12 / 5000^2 =
        // 1098 kN and 0.75 Pc = 823 kN. Pu is 1000 kN, which is above it: there is no finite magnifier to report and
        // the member is not designable at this length, whatever the demand moment is.
        assertFalse("0.75 Pc is below Pu, so the member is past its stability limit", r.secondOrderStable)
        assertFalse("and the second-order row cannot pass", r.secondOrderOk)

        // The magnifier is the engine's own failure cap rather than a computed value, and the test says so rather than
        // pretending the 10.0 is a delta: calculateMomentMagnification returns 10.0 when Pu / (0.75 Pc) >= 1.
        val delta = r.secondOrderDelta
        assertNotNull("the row still reports the value it used", delta)
        assertEquals("the magnifier is the failure cap, not a computed factor", 10.0, delta!!, 1e-9)
    }

    @Test
    fun aColumnThatSatBelowTheLimitAtTheOldKIsPastItAtOnePointZero() {
        val r = advanced(400.0)

        val delta = r.secondOrderDelta
        assertNotNull(delta)
        // Same derivation, 400 x 400, at the full length:
        //   Ig  = 400 x 400^3 / 12 = 2.133333e9 mm4
        //   EI  = 0.4 x 20594.37 x 2.133333e9 / 2 = 8.786930e12 N.mm2
        //   Pc  = pi^2 x 8.786930e12 / 5000^2 = 3468.9 kN      (He = 5000 mm at k = 1.0, was 3250)
        //   delta = 1 / (1 - 1000 / (0.75 x 3468.9)) = 1 / (1 - 0.38437) = 1.624334
        // At the old averaged k the effective length was 3250 mm, Pc 8210.5 kN and this column sat at 1.1939, below
        // the 1.4 limit - which is why the test was named for a column below it. It is not below it any more.
        assertEquals("400 x 400 magnifier at k = 1.0", 1.624334, delta!!, 0.005)
        assertTrue("0.75 Pc is still above Pu, so a finite factor exists", r.secondOrderStable)
        assertFalse("1.624 is past the 1.4 limit of 6.2.5.3, so the row fails", r.secondOrderOk)
        assertTrue("and the page says so, with the number",
            r.warnings.any { it.contains("1.4") && it.contains("1.62") })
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
