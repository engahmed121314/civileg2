// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.base.LANDING_DIRECTION_NOT_CHOSEN
import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The landing's span is an input, not min(L, W). A page that supplies the landing's length, width
 * and thickness but not the side it spans on gets no landing design: the two directions are
 * different slabs, and the page never says which one the drawing has. Once the direction is
 * chosen every lane designs the landing on that span.
 */
class StairLandingDirectionTest {
    private val lanes: List<Pair<String, StaircaseDesign>> =
        listOf("ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase())

    private fun input(direction: LandingSpanDirection?) = StaircaseInput(
        stairType = StairType.DOG_LEG, span = 3.0, totalRise = 1.8, stairWidth = 1.2,
        waistThickness = 200.0, fcu = 25.0, fy = 400.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
        landingLengthMm = 3000.0, landingWidthMm = 1200.0, landingThicknessMm = 150.0,
        landingSpanDirection = direction
    )

    /** Steel area per metre from a lane's own callout shape: <count> Ø<dia> @ <spacing> mm. */
    private fun areaOf(callout: String): Double {
        val dia = callout.substringAfter("Ø").substringBefore(" ").toDouble()
        val spacing = callout.substringAfter(" @ ").substringBefore(" mm").toDouble()
        return Math.PI * dia * dia / 4.0 * 1000.0 / spacing
    }

    @Test fun `no direction means no landing design in any lane, and the reason travels with the result`() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(null))
            assertEquals(name, "", r.landingRebar)
            assertTrue("$name carries the reason", r.codeNotes.contains(LANDING_DIRECTION_NOT_CHOSEN))
        }
    }

    @Test fun `every lane designs the landing once the direction is chosen`() {
        for ((name, lane) in lanes) {
            val r = lane.designStaircase(input(LandingSpanDirection.SHORT_SIDE))
            assertTrue("$name landing steel", r.landingRebar.matches(Regex("""^\d+ Ø\d+ @ \d+ mm$""")))
            assertTrue("$name must not carry the not-designed reason", r.codeNotes.none { it == LANDING_DIRECTION_NOT_CHOSEN })
        }
    }

    @Test fun `the chosen direction decides the span and the steel`() {
        for ((name, lane) in lanes) {
            val short = lane.designStaircase(input(LandingSpanDirection.SHORT_SIDE))
            val long = lane.designStaircase(input(LandingSpanDirection.LONG_SIDE))
            // 3000 mm against 1200 mm: the long-side landing carries the larger moment, so more steel.
            assertTrue(
                "$name long side ${long.landingRebar} should carry more steel than short side ${short.landingRebar}",
                areaOf(long.landingRebar) > areaOf(short.landingRebar)
            )
        }
    }

    @Test fun `the direction changes the landing only, never the flight`() {
        for ((name, lane) in lanes) {
            val short = lane.designStaircase(input(LandingSpanDirection.SHORT_SIDE))
            val long = lane.designStaircase(input(LandingSpanDirection.LONG_SIDE))
            assertEquals(name, short.maxMoment, long.maxMoment, 1e-9)
            assertEquals(name, short.mainRebar, long.mainRebar)
            assertEquals(name, short.mainRebarArea, long.mainRebarArea, 1e-9)
        }
    }
}
