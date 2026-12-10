package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 6-8-1-3 (و) and 6-8-2-2-6 (أ) are seismic end-detailing clauses, not geometric ones: they set the critical length at
 * each end of a column and the tie spacing inside it. The end detailing used to be computed for an inclined member only,
 * so a VERTICAL column in a seismic zone was detailed at the general tie spacing from end to end and carried no critical
 * length at all, while an inclined member got it whether or not it was seismic.
 */
class ColumnSeismicEndDetailingTest {

    private val engine = testCalculatorEngine()

    private fun designRect(isSeismic: Boolean, inclinationDeg: Double = 0.0): CalculatorEngine.ColumnResult =
        engine.designColumn(
            width = 300.0, depth = 600.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            isCircular = false, clearHeight = 3000.0, isSeismic = isSeismic,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0,
            inclinationDeg = inclinationDeg
        )

    @Test
    fun aVerticalSeismicColumnIsDetailedAtItsEnds() {
        val det = designRect(isSeismic = true).detailing
        assertTrue("a vertical seismic ECP column must carry the end detailing", det != null)
        val d = det!!
        // L0 = max(Ho/6 = 500, the larger section side = 600, 500 mm) = 600
        assertEquals(600.0, d.criticalLengthMm, 1e-9)
        assertEquals(InclinedColumnDetailing.CriticalBasis.SECTION_SIDE, d.criticalBasis)
        // so = min(8 db or 6 db, 24 dt, half the smaller side = 150, 150), so it can never exceed 150
        assertTrue("so must not exceed the 150 mm cap, was ${d.tieSpacingCriticalMm}", d.tieSpacingCriticalMm <= 150.0 + 1e-9)
        assertEquals(d.tieSpacingCriticalMm / 2.0, d.firstTieFromFaceMm, 1e-9)
        assertEquals(minOf(2.0 * d.tieSpacingCriticalMm, 200.0), d.tieSpacingElsewhereMm, 1e-9)
        // a vertical column may be spliced; the no-lap requirement is the inclined member's, not this one's
        assertTrue(d.lapSplicesPermitted)
        // the note under the row prints the length along the axis, which for a vertical member is the clear height
        assertEquals(3000.0, designRect(isSeismic = true).axisLengthMm, 1e-9)
    }

    @Test
    fun aVerticalColumnWithoutTheSeismicFlagIsUntouched() {
        val plain = designRect(isSeismic = false)
        assertNull("no seismic flag, no end detailing: the vertical page keeps the numbers it had", plain.detailing)
        assertEquals(0.0, plain.axisLengthMm, 0.0)
    }

    @Test
    fun theTieCountFollowsTheEndZonesInsteadOfOneSpacing() {
        val plain = designRect(isSeismic = false)
        val seismic = designRect(isSeismic = true)
        val d = seismic.detailing!!
        val stations = InclinedColumnElevation.tieStations(
            clearMm = 3000.0, l0 = d.criticalLengthMm, s0 = d.tieSpacingCriticalMm,
            firstTie = d.firstTieFromFaceMm, sElsewhere = d.tieSpacingElsewhereMm
        )
        // so <= 150 and the middle spacing <= 200, so the end zones carry more ties than one uniform spacing would
        assertTrue("the end zones must produce ties", stations.size > (3000.0 / 200.0).toInt() + 1)
        assertTrue("tighter ties at the ends must weigh more, ${seismic.steelWeight} vs ${plain.steelWeight}",
            seismic.steelWeight > plain.steelWeight)
    }

    @Test
    fun anInclinedMemberThatIsNotSeismicIsNotDetailedToASeismicClause() {
        val r = designRect(isSeismic = false, inclinationDeg = 15.0)
        assertNull("a member that is not marked seismic gets ordinary column detailing", r.detailing)
        assertTrue(
            "the page must say why the rows are absent",
            r.warningsEn.orEmpty().any { it == "Seismic end detailing not applied: the member is not marked seismic." }
        )
    }

    @Test
    fun anInclinedSeismicMemberIsDetailedAndCarriesNoLap() {
        val det = designRect(isSeismic = true, inclinationDeg = 15.0).detailing
        assertTrue("an inclined seismic member is detailed at its ends", det != null)
        assertTrue("no lap splice is placed in an inclined member", !det!!.lapSplicesPermitted)
    }

    @Test
    fun aCircularSeismicColumnIsNotDetailedByTheRectangularTieRules() {
        val r = engine.designColumn(
            width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            isCircular = true, clearHeight = 3000.0, isSeismic = true,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
        )
        assertNull(r.detailing)
    }
}
