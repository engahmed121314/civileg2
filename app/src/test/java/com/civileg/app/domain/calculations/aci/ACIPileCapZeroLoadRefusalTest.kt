package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A zero or negative axial load on a pile cap refuses; it does not design for a substituted 1 kN.
 *
 * designPileCap passed `input.axialLoad.coerceAtLeast(1.0)` to InputGuard.positive, so the guard could never
 * refuse: a zero or negative load became 1.0 kN, the guard passed on that substitution, and the cap was sized,
 * detailed and given a verdict for a load nobody entered. The clamp was not protecting a division - the load is
 * only multiplied into the factored load and the moments - so the guard is the right place to refuse.
 *
 * TEST-PILECAP-ZERO-1: axialLoad = 0 and axialLoad = -250 both throw IllegalArgumentException;
 * TEST-PILECAP-ZERO-2: a positive load still designs, so the refusal is the guard and not a blanket failure.
 */
class ACIPileCapZeroLoadRefusalTest {

    private fun cap(axialLoad: Double) = PileCapInput(
        axialLoad = axialLoad, momentX = 0.0, numberOfPiles = 4, pileDiameter = 600.0,
        pileSpacing = 1800.0, columnWidth = 500.0, columnLength = 500.0, cover = 75.0, fcu = 30.0, fy = 400.0
    )

    @Test(expected = IllegalArgumentException::class)
    fun zeroAxialLoadRefuses() {
        ACIPileFoundation().designPileCap(cap(0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeAxialLoadRefuses() {
        ACIPileFoundation().designPileCap(cap(-250.0))
    }

    @Test
    fun positiveAxialLoadStillDesigns() {
        val r = ACIPileFoundation().designPileCap(cap(2000.0))
        assertTrue("cap width must be sized", r.capWidth > 0.0)
        assertTrue("cap thickness must be sized", r.capThickness > 0.0)
    }
}
