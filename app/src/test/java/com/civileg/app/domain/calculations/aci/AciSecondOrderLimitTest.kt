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
 * Two cases, both 400 x 400, fcu 24 MPa, fy 420 MPa, Pu 1000 kN, Mx 20 kN.m, My 10 kN.m, fixed at both ends, and both
 * slender with k = 1.0 per ACI 318 6.6.4.4.3:
 *   - at 5.0 m, k Lu / r = 5000 / 120 = 41.7, Pc = 3878.2 kN, delta = 1.524, above the 1.4 of 6.2.5.3;
 *   - at 4.0 m, k Lu / r = 33.3, Pc = 6060.4 kN, delta = 1.282, below it.
 * They used to be 300 x 300 and 400 x 400 at 5.0 m with k = 0.65, where the first was slender at 36.1 and the second was
 * short. k = 1.0 makes both slender, so the pair had to move to keep one case on each side of the limit.
 */
class AciSecondOrderLimitTest {

    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    private fun advanced(section: Double, length: Double = 5.0): AdvancedColumnResult =
        ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(section, section),
            fcu = 24.0,
            fy = 420.0,
            axialLoad = 1000.0,
            momentX = 20.0,
            momentY = 10.0,
            unsupportedLength = length,
            endConditions = endConditions,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    @Test
    fun theDecisiveCaseReportsItsMagnifierAndFailsTheLimit() {
        val r = advanced(400.0)

        assertTrue("400 x 400 at 5.0 m is slender", r.isSlender)
        // k = 1.0 for a nonsway member (ACI 318 6.6.4.4.3), r = 0.3h (6.2.5.1(a)): 5000 / 120 = 41.6667. It read 36.1
        // on the 3250 mm k Lu that the app's own 0.65 factor gave a 300 x 300, which is not a route 6.6.4.4.3 permits.
        assertEquals("slenderness ratio", 41.666666666666664, r.slendernessRatio, 1e-6)

        val delta = r.secondOrderDelta
        assertNotNull("a slender ACI column reports its magnifier", delta)
        // 1.62433, derived from this call site's own inputs rather than copied from the engine:
        //   section 400 x 400, fcu 24 -> f'c = 0.8 x 24 = 19.2, Ec = 4700 sqrt(19.2) = 20594.4 MPa   (ACI 19.2.2.1)
        //   NOT 4700 sqrt(24): this engine forms f'c as 0.8 fcu, and taking fcu here gives 23021.7 MPa and a 1.52
        //   magnifier that the engine never produces. That is the mistake this comment is here to save the next reader.
        //   Ig  = 400 x 400^3 / 12 = 2.133333e9 mm4
        //   EI  = 0.4 x 20594.4 x 2.133333e9 / (1 + 1.0) = 8.786930e12 N.mm2         (6.6.4.4.4(a), beta_dns = 1.0)
        //   K   = 1.0 (nonsway, ACI 318 6.6.4.4.3), Lu = 5000 mm -> K Lu = 5000 mm
        //   Pc  = pi^2 x 8.786930e12 / 5000^2 = 3469.0 kN                           (6.6.4.4.2)
        //   Cm  = 1.0 (calculateMomentMagnification's default), Pu = 1000 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 3469.0)) = 1 / (1 - 0.384336) = 1.62433  (6.6.4.5.2)
        // The k in that line was 0.65 before, which made this a 300 x 300 with a 3250 mm k Lu and a 2.0544 magnifier; the
        // factor was the app's own alignment-chart average and is in neither route 6.6.4.4.3 permits.
assertEquals("magnifier about both axes", 1.62433, delta!!, 0.005)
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
        val r = advanced(400.0, 4.0)

        val delta = r.secondOrderDelta
        assertNotNull(delta)
        // Same derivation at 4.0 m: k = 1.0 (6.6.4.4.3), k Lu = 4000 mm, and the stiffness of the line above:
        //   Pc  = pi^2 x 8.786930e12 / 4000^2 = 5419.5 kN
        //   delta = 1 / (1 - 1000 / (0.75 x 5419.5)) = 1 / (1 - 0.246027) = 1.326246         (6.6.4.5.2)
        // It read 1.19388 on the 3250 mm k Lu that k = 0.65 gave this column.
        assertEquals("400 x 400 magnifier at 4.0 m", 1.32625, delta!!, 0.005)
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
