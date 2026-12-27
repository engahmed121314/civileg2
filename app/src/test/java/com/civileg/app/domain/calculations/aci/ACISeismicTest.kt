// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ACISeismicTest {

    private lateinit var engine: ACISeismic

    @Before
    fun setUp() {
        engine = ACISeismic()
    }

    @Test(expected = UnsupportedOperationException::class)
    fun baseShear_isWithheld_noInventedZoneToSds() {
        // The zone -> SDS map was invented; no ASCE 7 number is produced without sourced SDS/SD1.
        engine.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.5, 20.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeWeight_rejectedByInputGuard() {
        engine.calculateBaseShear(
            totalWeight = -5000.0,
            seismicZone = SeismicZone.ZONE_2,
            soilType = SoilType.D,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 15.0
        )
    }

    @Test(expected = UnsupportedOperationException::class)
    fun highRise_isWithheld() {
        engine.calculateBaseShear(50000.0, SeismicZone.ZONE_4, SoilType.E, 1.25, 8.0, 60.0)
    }
}
