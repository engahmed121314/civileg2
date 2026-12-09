package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.ceil

/**
 * One definition of provided steel per metre: the density the chosen spacing delivers, barArea x 1000 / spacing.
 *
 * Counting the bar that closes the metre (ceil(1000 / spacing) bars, where the last one sits past 1000 mm) overstates the
 * section - 2010.62 mm2/m against the 1811.4 mm2/m the spacing delivers at 111 mm, 11 % high - and it was printed beside a
 * drawing that already carried the density. This pins the density for all three footing codes so a change cannot quietly
 * put the count back.
 */
class FootingProvidedSteelPerMetreTest {

    private fun assertDensity(astProvided: Double, barDiameter: Double, spacing: Double, code: String) {
        val barArea = PI * barDiameter * barDiameter / 4.0
        val density = barArea * 1000.0 / spacing
        assertEquals("$code: provided steel is the per-metre density", density, astProvided, 0.01)
        if (spacing * ceil(1000.0 / spacing) > 1000.0 + 1e-9) {
            val counted = ceil(1000.0 / spacing) * barArea
            assertTrue("$code: the density is below the count that closes the metre", astProvided < counted)
        }
    }

    @Test fun ecpProvidedIsTheDensity() {
        val r = ECPFooting().calculateFootingReinforcement(30.0, 400.0, 2000.0, 2000.0, 440.0, 100.0, FootingDirection.SHORT)
        assertDensity(r.astProvided, r.barDiameter, r.spacing, "ECP")
    }

    @Test fun aciProvidedIsTheDensity() {
        val r = ACIFooting().calculateFootingReinforcement(30.0, 400.0, 2000.0, 2000.0, 440.0, 100.0, FootingDirection.SHORT)
        assertDensity(r.astProvided, r.barDiameter, r.spacing, "ACI")
    }

    @Test fun sbcProvidedIsTheDensity() {
        val r = SBCFooting().calculateFootingReinforcement(30.0, 400.0, 2000.0, 2000.0, 440.0, 100.0, FootingDirection.SHORT)
        assertDensity(r.astProvided, r.barDiameter, r.spacing, "SBC")
    }
}
