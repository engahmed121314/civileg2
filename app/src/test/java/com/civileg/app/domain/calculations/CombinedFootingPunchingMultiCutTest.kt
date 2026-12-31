package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing page's own inputs, on the SBC lane, through CalculatorEngine.calculateFooting.
 *
 * Three properties, no arithmetic pinned: the multi-edge geometry is reachable from the page's fields, that geometry's
 * punching check is PERFORMED and carries its numbers, and a genuinely designed footing on the same page reports a
 * performed punching check too. The numbers themselves are left to the hand-check files; this test only holds the
 * states, so moving the perimeter arithmetic later moves the numbers without breaking the properties.
 *
 * This file was named for the decline that used to exist. Since 31 Dec a perimeter cut by more than one footing edge is
 * the corner case - alpha_s 20, SBC 304 22.6.5.3 - and is designed, so the class is named for what it now holds. Which
 * of the two shapes that geometry leaves, and the sentence saying so, are pinned at the check level in
 * SBCCombinedFootingHandCheckTest; this file holds the page path.
 */
class CombinedFootingPunchingMultiCutTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    /** Positional order as the footing page passes it (FootingViewModel.calculate -> CalculatorEngine.calculateFooting). */
    private fun combined(
        p1: Double, p2: Double, distance: Double, column: Double, soil: Double, thickness: Double
    ) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = p1, fcu = 25.0, fy = 360.0, soil = soil, colB = column, colT = column,
        // Both columns the same size: this test is about the punching geometry, and the second column is stated rather
        // than assumed, as the page now requires.
        col2B = column, col2T = column,
        code = DesignCode.SBC, p2 = p2, distance = distance, combinedThickness = thickness,
        // The service loads the page asks for, at this code's averaged factor: the engine refuses a combined design
        // without them, and Pu/1.55 is exactly the number its own divide used to recover.
        serviceLoad1Kn = p1 / 1.55, serviceLoad2Kn = p2 / 1.55
    )

    /**
     * 600 + 600 kN, 3000 mm apart, 500x500 columns, 250 kPa, 600 mm thick: the bearing area gives a 850 mm wide,
     * 3800 mm long footing (d = 515), so each side face sits 175 mm from the column face, inside d/2 = 257.5 mm,
     * and the 150 mm end overhang the engine builds in is inside d/2 as well. Three cut edges on each column.
     */
    @Test
    fun theMultiEdgeGeometryIsReachableFromThePagesOwnFields() {
        val r = combined(600.0, 600.0, 3000.0, 500.0, 250.0, 600.0)
        val d = r.thickness - r.coverMm
        val sideMargin = (r.width - r.column1Size.first) / 2.0
        assertTrue(
            "W = ${r.width} mm for a ${r.column1Size.first} mm column, d = $d mm, side margin $sideMargin mm",
            sideMargin < d / 2.0
        )
        // The same geometry is narrower than the column plus its effective depth, which is what puts the side
        // faces inside the critical section.
        assertTrue(r.width < r.column1Size.first + d)
    }

    /**
     * The multi-cut check is performed and carries its numbers. It used to be reported not assessed, and this test
     * pinned that - which was right then and is the behaviour the corner-value cut removes.
     *
     * What is NOT pinned here: whether the overall verdict is safe, and what else the result lists as incomplete. Both
     * are the aggregate's business rather than this row's, and the check on this fixture is a real one that can fail on
     * its own numbers.
     */
    @Test
    fun theMultiCutPunchingCheckIsPerformedAndCarriesItsNumbers() {
        val r = combined(600.0, 600.0, 3000.0, 500.0, 250.0, 600.0)
        val punching = r.safetyChecks.first { it.name == "Punching Shear" }

        assertFalse("the row is performed now, not declined", punching.notAssessed)
        assertTrue("no applied value on a performed check", punching.value > 0.0)
        assertTrue("no capacity on a performed check", punching.limit > 0.0)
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
