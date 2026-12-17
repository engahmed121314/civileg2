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
        assertEquals("magnifier about both axes", 1.74, delta!!, 0.005)
        assertTrue("the magnifier is above the 1.4 limit", delta > 1.4)

        assertTrue("0.75 Pc is still above Pu, so a finite factor exists", r.secondOrderStable)
        assertFalse("the row must fail past 1.4", r.secondOrderOk)

        // The design moment is the honest magnified one, not a clamped number.
        assertEquals("design moment X is delta times the first-order M2", 20.0 * delta, r.designMomentX!!, 1e-9)
        assertEquals("design moment Y is delta times the first-order M2", 10.0 * delta, r.designMomentY!!, 1e-9)

        // The page says why, in the reader's language, next to the numbers it qualifies.
        assertTrue(
            "the page warns that the magnifier is past the limit",
            r.warnings.any { it.contains("1.4") && it.contains("1.74") }
        )
    }

    @Test
    fun aColumnBelowTheLimitStillPassesTheRow() {
        val r = advanced(400.0)

        val delta = r.secondOrderDelta
        assertNotNull(delta)
        assertEquals("400 x 400 magnifier", 1.16, delta!!, 0.005)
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
        val r = testCalculatorEngine().designColumn(
            width = 400.0, depth = 400.0, pu = 1000.0, mx = 20.0, my = 10.0,
            fcu = 24.0, fy = 420.0, code = DesignCode.ACI, clearHeight = 5000.0
        )

        val row = r.safetyChecks.firstOrNull { it.name == "Second-order moment (6.2.6)" }
        assertNotNull("the standalone page keeps its row", row)
        // The ratio is the magnifier at this section's own d', worked by hand. 400 x 400, fcu 24 (fc' 19.2), Pu 1000 plus
        // the column's own 1.2 x 20 kN of self weight = 1024 kN, Lu 5000. The design picks 12 D14, so d' = 40 + 10 + 7 = 57,
        // d = 343 and d - d' = 286:
        //   Ec = 4700 sqrt19.2 = 20 594 MPa; Ig = 400 x 400^3 / 12 = 2.1333e9 mm4; 0.2 Ec Ig = 8.787e12
        //   Ise = 1847.3 x 286^2 / 4 = 3.777e7; Es Ise = 7.555e12
        //   EI = (8.787e12 + 7.555e12) / 2 = 8.171e12 N.mm2; Pc = pi^2 x 8.171e12 / 5000^2 = 3225.8 kN
        //   0.75 Pc = 2419.3 kN; delta = 1 / (1 - 1024/2419.3) = 1.7339, still past the 1.4 limit.
        // It read 1.6793 while d' was cover + tie with no half-bar term, 50 mm.
        assertEquals("the ratio at the section's own d'", 1.7339, row!!.value, 1e-3)
        assertEquals("its limit does not move", 1.4, row.limit, 0.0)
        assertFalse("and it still refuses past the limit", row.isSafe)
    }
}
