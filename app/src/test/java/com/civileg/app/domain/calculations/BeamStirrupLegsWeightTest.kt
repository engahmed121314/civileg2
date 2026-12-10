package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup steel of designBeam, pinned to a number worked out by hand rather than to the engine's own takeoff.
 *
 * The beam: 600 x 600, cover 50 mm, fcu 25, fy 360, 6.00 m span, four-leg 10 mm stirrups. The demand never reaches the
 * concrete-only level anywhere on this span, so the schedule is one zone at the minimum web reinforcement, which the
 * clause's ceiling on vertical stirrup spacing puts at 200 mm: 6000 / 200 = 30 stirrups. The closed stirrup is cut at
 * 2190 mm and a 10 mm bar weighs 0.6165 kg/m, so mark 3 is 0.6165 x 2.190 x 30 = 40.504 kg. The two internal legs of
 * the four-leg stirrup are 500 mm each, 60 of them, so mark 4 is 0.6165 x 0.500 x 60 = 18.495 kg. Together, 58.999 kg.
 *
 * This test used to compare the engine's weight with a takeoff built from the engine's own zones and spacings. That is
 * one number compared with itself through one function and it cannot fail, which is why it is gone. The rules the
 * arithmetic rests on - the zone list, the count of each length, the cut length and the weight per metre - are pinned
 * in BeamStirrupScheduleWeightTest, which needs no engine and states its own beam.
 */
class BeamStirrupLegsWeightTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun wideEcpBeamStirrupWeightCountsInternalLegs() {
        val r = engine.designBeam(
            width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
            deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals(4, r.stirrups.numLegs)
        // The hand number above, not a value read back from the engine.
        assertEquals(58.999050, r.stirrups.weightKg, 1e-6)

        val takeoff = BeamSteelTakeoff.of(
            spanMm = r.span * 1000.0, widthMm = r.width, depthMm = r.depth,
            bottomDiaMm = r.reinforcementBottom.diameter.toDouble(), bottomCount = r.reinforcementBottom.numBars,
            topDiaMm = r.reinforcementTop.diameter.toDouble(), topCount = r.reinforcementTop.numBars,
            stirrupDiaMm = r.stirrups.diameter.toDouble(), stirrupLegs = r.stirrups.numLegs,
            supportSpacingMm = r.stirrups.spacing, midSpacingMm = r.stirrups.spacing, supportZoneMm = 0.0,
            zoneLengths = r.stirrups.zones.map {
                BeamSteelTakeoff.ZoneLength(it.endLocation - it.startLocation, it.spacing)
            },
            code = r.code.name, fyMpa = 360.0, fcuMpa = 25.0
        )
        assertTrue(takeoff.kg("4") > 0.0)
        // The end-to-end claim left in this file: the total the sheet schedules is the total the result carries.
        assertEquals(takeoff.totalKg, r.steelWeight, 1e-6)
    }
}
