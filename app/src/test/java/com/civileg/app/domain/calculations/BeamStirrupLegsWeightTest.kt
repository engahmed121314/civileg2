// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup steel weight of designBeam is the schedule line the sheet prints: both read one takeoff, so
 * the results card, the schedule total and the BOQ cannot come from two different arithmetics.
 * ECP, b = 600, h = 600: a 4-leg stirrup must weigh more than the outer closed stirrup alone, because the
 * takeoff schedules the (legs - 2) internal legs as mark 4.
 */
class BeamStirrupLegsWeightTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun wideEcpBeamStirrupWeightCountsInternalLegs() {
        val r = engine.designBeam(
            width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
            deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals(4, r.stirrups.numLegs)
        val takeoff = BeamSteelTakeoff.of(
            spanMm = r.span * 1000.0, widthMm = r.width, depthMm = r.depth,
            // The cover the engine designed the beam with, which is the cover the stored weight is taken at.
            coverMm = r.coverMm!!,
            bottomDiaMm = r.reinforcementBottom.diameter.toDouble(), bottomCount = r.reinforcementBottom.numBars,
            topDiaMm = r.reinforcementTop.diameter.toDouble(), topCount = r.reinforcementTop.numBars,
            stirrupDiaMm = r.stirrups.diameter.toDouble(), stirrupLegs = r.stirrups.numLegs,
            supportSpacingMm = r.stirrups.spacing, midSpacingMm = r.stirrups.spacing, supportZoneMm = 0.0,
            code = r.code.name, fyMpa = 360.0, fcuMpa = 25.0
        )
        assertEquals(takeoff.kg("3") + takeoff.kg("4"), r.stirrups.weightKg, 1e-6)
        assertTrue(takeoff.kg("4") > 0.0)
        assertEquals(takeoff.totalKg, r.steelWeight, 1e-6)
    }

    /**
     * The takeoff weighs at the cover it is given, and the stored weight is taken at the design's own cover:
     * 40 mm on ECP and ACI, 50 mm on SBC. Hand check on a 250x600 beam, span 5.00 m, 5d16 / 2d12 / d10@200,
     * fcu 25, fy 360 (kg/m from Detailing, d^2 x 0.006165: d16 1.57824, d12 0.88776, d10 0.6165):
     *
     *   25 stirrups, and the count is the station walk's: one cover in from the left support axis, stepping at
     *   200 to the far cover - floor((5000 - 2 x 40) / 200) + 1 = 25. The axis formula this replaced gave
     *   2 x ceil(1250 / 200) + ceil(2500 / 200) = 14 + 13 = 27, counting the bar at each L/4 zone boundary
     *   twice. The count does not change with the cover; the cut lengths do.
     *
     *   cover 50: barLen 5000 - 100 = 4900 mm
     *             stirrup cut 2 x (150 - 10) + 2 x (500 - 10) = 1260, less 4 x (2rc - pi rc / 2) = 42.9204 of
     *             corners, plus two 135 degree hooks of 133.9049 each = 267.8097, so 1484.8893 ceiled to 1490
     *             bottom 5 x 4.900 x 1.57824 = 38.6669 kg, top 2 x 4.900 x 0.88776 = 8.7000 kg
     *             stirrups 25 x 1.490 x 0.6165 = 22.9646 kg
     *             total 70.331553 kg
     *   cover 40: barLen 5000 - 80 = 4920 mm
     *             the same cut on 170 x 520: 1564.8893 ceiled to 1570
     *             bottom 5 x 4.920 x 1.57824 = 38.8247 kg, top 2 x 4.920 x 0.88776 = 8.7356 kg
     *             stirrups 25 x 1.570 x 0.6165 = 24.1976 kg
     *             total 71.7578874 kg
     * The 1.426 kg between the two totals is the cover and nothing else: 20 mm on each straight bar, 80 mm on
     * each stirrup cut. Both totals are pinned to the full figure rather than to a rounded one: the old
     * assertions read 73.694 and 72.169 with a 1e-3 tolerance, and the real numbers were 73.694's successor
     * 71.7578874 and 72.168791 - a loose pin on a rounded intermediate, which is how the same rounded 72.2
     * came to be quoted as a stirrup weight elsewhere.
     */
    @Test fun theTakeoffWeighsAtTheCoverItIsGiven() {
        val ecp = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 40.0,
            bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 200.0, midSpacingMm = 200.0,
            code = "ECP", fyMpa = 360.0, fcuMpa = 25.0
        )
        assertEquals("ECP design cover: the straight bar is the span less 40 mm each end", 4920.0, ecp.line("1")!!.cutMm, 1e-9)
        assertEquals("the count is the station walk's, not the axis formula's", 25, ecp.line("3")!!.count)
        assertEquals(71.7578874, ecp.totalKg, 1e-6)
        assertEquals(24.197625, ecp.kg("3"), 1e-6)

        val sbc = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
            bottomDiaMm = 16.0, bottomCount = 5, topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 200.0, midSpacingMm = 200.0,
            code = "SBC", fyMpa = 360.0, fcuMpa = 25.0
        )
        assertEquals(4900.0, sbc.line("1")!!.cutMm, 1e-9)
        assertEquals(70.331553, sbc.totalKg, 1e-6)
    }

    /** The engine designs ECP and ACI at 40 mm and SBC at 50 mm, and the stored weight is weighed at that cover. */
    @Test fun theDesignsCoverReachesTheStoredWeight() {
        fun cover(code: DesignCode) = engine.designBeam(
            width = 250.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 360.0,
            deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = code
        ).coverMm
        assertEquals(40.0, cover(DesignCode.ECP)!!, 1e-9)
        assertEquals(40.0, cover(DesignCode.ACI)!!, 1e-9)
        assertEquals(50.0, cover(DesignCode.SBC)!!, 1e-9)
    }
}
