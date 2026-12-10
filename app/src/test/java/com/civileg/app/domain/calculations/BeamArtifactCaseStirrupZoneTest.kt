package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The case the nightly page-artifacts run drives, pinned at the engine.
 *
 * PageArtifactTest declares it at PageArtifactTest.kt:555: span 6.0 m, 300 x 500, dead 15, live 10 kN/m, fcu 30, one
 * 16 mm bar diameter, steel 420. On ECP that is d = 444 mm, wu = 37 kN/m and 111 kN of shear at the support axis.
 *
 * The case is degenerate for the stirrup-zone feature, and that is exactly why it is worth pinning: the 200 mm cap
 * governs at the face and at mid-span, so the zone the rule produces is zero and the sheet carries one spacing. A
 * degenerate case that is pinned cannot quietly become non-degenerate when someone moves a cap or a minimum - and if
 * it does move, this test is where it shows, instead of a nightly sheet nobody diffs.
 *
 * The count is the takeoff's, from the engine's own zone and spacings: 2 x ceil(0 / 200) + ceil(6000 / 200) = 30.
 */
class BeamArtifactCaseStirrupZoneTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun artifactCase() = engine.designBeam(
        width = 300.0, height = 500.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16,
        code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
    )

    @Test
    fun theArtifactCaseHasOneSpacingAndAZeroZone() {
        val s = artifactCase().stirrups
        assertEquals(200.0, s.spacingAtSupport, 1e-9)
        assertEquals(200.0, s.spacingAtMidspan, 1e-9)
        assertEquals("the zone rule must produce no boundary on this case", 0.0, s.condensationZoneLength, 1e-9)
        assertEquals(1, s.zones.size)
        assertEquals(200.0, s.zones.first().spacing, 1e-9)
    }

    @Test
    fun theTakeoffSchedulesThirtyStirrupsOnThatZone() {
        val s = artifactCase().stirrups
        val takeoff = BeamSteelTakeoff.of(
            spanMm = 6000.0, widthMm = 300.0, depthMm = 500.0,
            bottomDiaMm = 16.0, bottomCount = 4,
            stirrupDiaMm = s.diameter.toDouble(), stirrupLegs = s.numLegs,
            supportSpacingMm = s.spacingAtSupport, midSpacingMm = s.spacingAtMidspan,
            supportZoneMm = s.condensationZoneLength
        )
        assertEquals(30, takeoff.line("3")!!.count)
    }
}
