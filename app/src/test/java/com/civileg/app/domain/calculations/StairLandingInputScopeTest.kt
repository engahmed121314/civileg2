// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Landing dimensions are read by the double-flight landing design only. Supplied on any other type
 * they change nothing, which is why the page must not offer them there: a set entered under another
 * type was collected, discarded, and then read by a later double flight.
 */
class StairLandingInputScopeTest {

    private val ecp = ECPStaircase()

    private fun input(type: StairType, landing: Boolean, support: StairSupportCondition = StairSupportCondition.SIMPLY_SUPPORTED) =
        StaircaseInput(
            stairType = type, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
            fcu = 25.0, fy = 400.0, supportCondition = support,
            landingLengthMm = if (landing) 1200.0 else null,
            landingWidthMm = if (landing) 1200.0 else null,
            landingThicknessMm = if (landing) 150.0 else null,
            landingSpanDirection = if (landing) LandingSpanDirection.SHORT_SIDE else null
        )

    @Test
    fun `landing dimensions change nothing on a type that designs no landing`() {
        for (type in listOf(StairType.STRAIGHT, StairType.OPEN_WELL, StairType.CANTILEVER, StairType.SPIRAL)) {
            val bare = ecp.designStaircase(input(type, landing = false))
            val supplied = ecp.designStaircase(input(type, landing = true))
            assertEquals("$type moment", bare.maxMoment, supplied.maxMoment, 1e-9)
            assertEquals("$type shear", bare.maxShear, supplied.maxShear, 1e-9)
            assertEquals("$type status", bare.analysisStatus, supplied.analysisStatus)
            assertEquals("$type checks", bare.safetyChecks.size, supplied.safetyChecks.size)
            assertEquals("$type landing steel", "", supplied.landingRebar)
        }
    }

    @Test
    fun `the double flight is the type that reads them`() {
        val bare = ecp.designStaircase(input(StairType.DOG_LEG, landing = false))
        val supplied = ecp.designStaircase(input(StairType.DOG_LEG, landing = true))
        assertEquals("", bare.landingRebar)
        assertTrue("the landing slab is designed from the supplied dimensions", supplied.landingRebar.isNotEmpty())
    }
}
