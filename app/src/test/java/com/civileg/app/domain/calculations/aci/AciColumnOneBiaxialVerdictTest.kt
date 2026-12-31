package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced ACI column carried two biaxial verdict methods: Bresler's reciprocal load method, and a load contour
 * with a fitted exponent, while the steel itself was chosen by a strain-compatibility contour. A section could
 * therefore be sized by one method and condemned by another.
 *
 * At 400 x 400, fcu 30, fy 420, Pu 1500 kN, Mx 60 kN.m, My 200 kN.m the contour chooses 7854 mm2 and accepts the
 * section, and the second method reported 1.127 and printed a failure. That case is pinned here as the regression that
 * proves the two methods were ever different, and the same file pins that the removal did not remove real alarms: an
 * under-reinforced section of the same size still fails, and a section too small to carry the load still fails on the
 * page.
 *
 * Every assertion here fails on the tree before the two methods were deleted, except the two that assert a real alarm
 * still fires - those pass on both trees, which is the point of them.
 */
class AciColumnOneBiaxialVerdictTest {

    private val engine = ACIAdvancedColumn()

    private fun advanced(side: Double, mx: Double, my: Double, pu: Double = 1500.0, lengthM: Double = 3.0) = engine.designAdvancedColumn(
        columnType = ColumnType.Rectangular(side, side),
        fcu = 30.0, fy = 420.0, axialLoad = pu, momentX = mx, momentY = my,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    )

    private fun bars(count: Int, side: Double, dPrime: Double, area: Double) =
        ACIColumn().layoutPerimeterBars(count, side, side, dPrime)
            .map { Triple(it.first - side / 2.0, it.second - side / 2.0, area) }

    @Test
    fun `the section the sizing accepts is not condemned by a second method`() {
        // 2.4 m keeps this a verdict case rather than a slenderness case: at k = 1.0 (6.6.4.4.3) a 400 square is short
        // up to 2.64 m, so nothing is magnified, the contour sizes on the demand as entered, and the steel stays the
        // 7854 this case has always pinned. At 3.0 m the door now magnifies and the steel becomes 9651, which would make
        // this a second copy of the sizing test's divergence case instead of the verdict regression it is here.
        val result = advanced(400.0, 60.0, 200.0, lengthM = 2.4)
        assertEquals("the contour's steel", 7854.0, result.reinforcementResult.astProvided, 1.0)
        assertTrue("the sizing accepted this section", result.reinforcementResult.isSafe)
        val verdict = result.biaxialCheck
        assertNotNull("a biaxial demand must produce a verdict", verdict)
        assertTrue(
            "one verdict: the method that sized the steel accepts the section it sized (reported ${verdict!!.interactionFactor})",
            verdict.isSafe
        )
        assertTrue("demand over capacity", verdict.interactionFactor <= 1.0)
        assertTrue(
            "no biaxial failure warning on a section the sizing accepts: ${result.warnings}",
            result.warnings.none { it.contains("الانحناء الثنائي") }
        )
    }

    @Test
    fun `under-reinforced section still fails the one verdict`() {
        val dPrime = 40.0 + 10.0 + 25.0 / 2.0
        val eight = bars(8, 400.0, dPrime, 3928.0 / 8)
        val sixteen = bars(16, 400.0, dPrime, 7854.0 / 16)
        assertTrue(
            "the accepted steel passes",
            ACIColumn().checkBiaxial(30.0, 420.0, 400.0, 400.0, sixteen, 1500.0 * 1000.0, 60.0 * 1.0e6, 200.0 * 1.0e6)
        )
        assertFalse(
            "half the steel does not carry the same demand",
            ACIColumn().checkBiaxial(30.0, 420.0, 400.0, 400.0, eight, 1500.0 * 1000.0, 60.0 * 1.0e6, 200.0 * 1.0e6)
        )
    }

    /**
     * The old method read this section SAFE at 0.145 while the sizing could not find a bar count that carries it, so
     * this is the case where deleting the second method does not remove an alarm but adds one. It is pinned for the
     * same reason as the case above: a verdict that cannot fail is the defect being cleared here, and one of the two
     * methods could not fail in either direction.
     */
    @Test
    fun `a section the sizing rejects is not reported safe by the verdict`() {
        val result = advanced(400.0, 50.0, 50.0, pu = 4000.0)
        assertFalse("24 bars cannot carry 4000 kN on this section", result.reinforcementResult.isSafe)
        val verdict = result.biaxialCheck
        assertNotNull(verdict)
        assertFalse("and the verdict must not call it safe", verdict!!.isSafe)
        assertTrue("no capacity exists in the demand direction", verdict.interactionFactor > 1.0)
    }

    @Test
    fun `a section too small for the load still fails on the page`() {
        val result = advanced(250.0, 60.0, 200.0)
        assertFalse("the sizing cannot find a bar count that carries this", result.reinforcementResult.isSafe)
        val verdict = result.biaxialCheck
        assertNotNull(verdict)
        assertFalse("the one verdict fails it too", verdict!!.isSafe)
        assertTrue(
            "and the page still says so: ${result.warnings}",
            result.warnings.any { it.contains("الانحناء الثنائي") }
        )
    }
}
