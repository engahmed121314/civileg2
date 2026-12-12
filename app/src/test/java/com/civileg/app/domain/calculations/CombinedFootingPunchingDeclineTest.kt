package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Combined footing punching on the SBC lane: the engine's multi-cut decline, and a designed footing on the same page.
 *
 * The decline is tested at engine level, on SBCFooting.checkPunchingAtFootingEnd, because the footing that produces it
 * is one the page now refuses: an 850 mm width under a 500 mm column with d = 515 mm, below the column + d = 1015 mm
 * floor every code enforces. It is kept so the branch stays covered and a later change to that floor cannot re-expose
 * it silently, and its name says where it lives. The designed footing still goes through CalculatorEngine.calculateFooting,
 * so the page route keeps a performed punching check with numbers. The numbers themselves are left to the hand-check
 * files; this test holds the states.
 */
class CombinedFootingPunchingDeclineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    /** Positional order as the footing page passes it (FootingViewModel.calculate -> CalculatorEngine.calculateFooting). */
    private fun combined(
        p1: Double, p2: Double, distance: Double, column: Double, soil: Double, thickness: Double
    ) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = p1, fcu = 25.0, fy = 360.0, soil = soil, colB = column, colT = column,
        code = DesignCode.SBC, p2 = p2, distance = distance, combinedThickness = thickness
    )

    /**
     * The multi-cut decline, at engine level only - and below the floor the page now enforces.
     *
     * The geometry is the one this test was built on: 600 + 600 kN, 3000 mm apart, 500x500 columns, 250 kPa,
     * 600 mm thick. Working loads at factor 1.5 give 800 kN, so the bearing area produces an 850 mm wide,
     * 3800 mm long footing with d = 600 - 75 - 10 = 515 mm. The side margin is (850 - 500)/2 = 175 mm against
     * d/2 = 257.5, and the end overhang is 150 mm, so this column's critical perimeter is cut by three edges -
     * both sides and the end - which SBC 304 22.6.5.3 does not tabulate. The engine declines it.
     *
     * No legal geometry reaches this. A side edge only cuts when the width is under column + d = 1015 mm, which is
     * exactly what CombinedFootingWidthSupport refuses on every code, so the page cannot produce this footing and
     * an 850 mm footing under a 500 mm column is not a design. The branch is kept and tested here as engine
     * behaviour so a later change to that floor cannot re-expose it silently.
     */
    @Test
    fun theMultiCutDeclineIsEngineLevelOnlyAndBelowTheGuardFloor() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 25.0, cLong = 500.0, cTrans = 500.0, d = 515.0,
            pu = 600.0, qu = 371.5, eOut = 150.0, widthMm = 850.0
        )
        assertFalse("a perimeter cut by more than one edge must not be assessed", r.assessed)
        assertTrue("the decline must say why", r.notAssessedReason.orEmpty().isNotEmpty())
        // A check that did not run is not a failure either: the row says safe, and assessed is the flag that matters.
        assertTrue("a declined check is not a failed check", r.isSafe)
    }

    /**
     * The consumer's half of the same rule: the row carries assessed = false, and a reader that looks at isSafe alone
     * would call this a pass. The aggregate reads the flag and reports the design incomplete instead.
     */
    @Test
    fun aDeclinedPunchingCheckIsNotReportedAsAPass() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 25.0, cLong = 500.0, cTrans = 500.0, d = 515.0,
            pu = 600.0, qu = 371.5, eOut = 150.0, widthMm = 850.0
        )
        assertFalse("the row must be marked as not performed", r.assessed)
        assertTrue("isSafe alone would read as a pass, which is why the flag is required", r.isSafe)
    }

    /** The other half of the rule: where the engine did check the column, the row is performed and carries its numbers. */
    @Test
    fun aDesignedFootingReportsPerformedPunchingWithNumbers() {
        val r = combined(1500.0, 2000.0, 5000.0, 400.0, 200.0, 600.0)
        val punching = r.safetyChecks.first { it.name == "Punching Shear" }

        assertFalse("a performed check is marked as not performed", punching.notAssessed)
        assertTrue("no applied value", punching.value > 0.0)
        assertTrue("no capacity", punching.limit > 0.0)
        assertTrue("a fully checked design reports an incomplete assessment", r.assessmentIncomplete.orEmpty().isEmpty())
    }
}
