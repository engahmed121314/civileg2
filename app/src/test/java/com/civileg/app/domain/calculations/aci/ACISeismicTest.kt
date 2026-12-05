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
    fun responseSpectrum_isWithheld_noInventedDefaults() {
        // SDS 0.50 / SD1 0.25 were fallbacks, not site data; no spectrum is produced without them.
        engine.getResponseSpectrum(0.5, 0.05, SoilType.C, 0.0, 1.0)
    }

    @Test
    fun zoneAndSoilFactorTables_areEmpty_asceHasNeither() {
        // ASCE 7 has no seismic zones and no zone factors, and Fa/Fv are two tables that need site data:
        // the absence is a fact about the code, so the getters return nothing.
        assertTrue(engine.getZoneFactors().isEmpty())
        assertTrue(engine.getSeismicZones().isEmpty())
        assertTrue(engine.getSoilFactors().isEmpty())
    }

    @Test(expected = UnsupportedOperationException::class)
    fun highRise_isWithheld() {
        engine.calculateBaseShear(50000.0, SeismicZone.ZONE_4, SoilType.E, 1.25, 8.0, 60.0)
    }
}
