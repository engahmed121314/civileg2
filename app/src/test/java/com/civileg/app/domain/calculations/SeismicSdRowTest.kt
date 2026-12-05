package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The printed Sd row and the printed base shear have to reproduce each other.
 *
 * The page prints Sd(T1) as a row and V as its headline. A reader who multiplies the row by lambda and W must land
 * on V, so the row is the Sd the base shear used and nothing else. Every number below is worked from the page's
 * own input and the tables the engine names in its own comments (zone factors Table 8-1, soil parameters Table 8-3,
 * Sd Eq. 8-13), with the arithmetic shown beside the assertion.
 *
 * Authority note: the ECP 201-2012 code is not in this repo's reference set, and the engine's seismic tables were
 * transcribed from the seismic lateral loads lecture (file 56 of the RC design series). These assertions check the
 * engine against its own transcribed tables and against its own printed output, not against the printed code.
 */
class SeismicSdRowTest {

    private val page = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false)

    @Test
    fun `The printed Sd row is the Sd the base shear used, not a second derivation`() {
        // Page input: 5 storeys x 3.0 m = 15 m, W = 5000 kN, zone 3, soil C, I = 1.0, R typed 5.0,
        // limited-ductility detailing not confirmed so the base shear takes 0.85 R = 4.25.
        val res = page.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )

        // T1 = Ct H^0.75 = 0.075 x 15^0.75 = 0.075 x 7.621985 = 0.571649 s.
        assertEquals(0.571649, res.fundamentalPeriod, 1e-6)
        // Zone 3 ag = 0.15, soil C S = 1.5, so ag I S = 0.15 x 1.0 x 1.5 = 0.225.
        // T1 is past tc = 0.25 s and inside td = 1.2 s, so Sd = 0.225 x (2.5 / 4.25) x (0.25 / 0.571649)
        // = 0.225 x 0.588235 x 0.437240 = 0.057882 g. The floor 0.2 ag I = 0.030 g does not govern.
        assertEquals(0.057882, res.spectralAcceleration, 1e-6)
        // R printed beside the row is the one the base shear used, not the typed value.
        assertEquals(4.25, res.responseModification, 1e-9)
        // lambda = 1.00 because T1 = 0.5716 s is not below 2 tc = 0.50 s, so V = 0.057882 x 1.00 x 5000 = 289.41 kN.
        assertEquals(289.41, res.baseShear, 0.01)

        // The row reproduces the headline from the page's own numbers.
        assertEquals(res.baseShear, res.spectralAcceleration * 1.00 * 5000.0, 0.01)

        // What the row used to print: the same spectrum with the typed R = 5.0 instead of 4.25,
        // 0.225 x (2.5 / 5.0) x (0.25 / 0.571649) = 0.049200 g, which multiplies out to 246.0 kN, 15 percent low.
        val typedR = page.designSpectrumSd(res.fundamentalPeriod, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0)
        assertEquals(0.049200, typedR, 1e-6)
        assertEquals(246.0, typedR * 1.00 * 5000.0, 0.1)
        // the row must not print the typed-R spectrum
        assertTrue(kotlin.math.abs(typedR - res.spectralAcceleration) > 1e-4)
    }

    @Test
    fun `The relation holds where lambda is 0_85 as well`() {
        // Same building on soil D: S = 1.8, tb = 0.10, tc = 0.30, td = 1.2.
        // T1 = 0.571649 s is inside td, so Sd = 0.15 x 1.0 x 1.8 x (2.5 / 4.25) x (0.30 / 0.571649)
        // = 0.27 x 0.588235 x 0.524687 = 0.083350 g; the floor 0.2 ag I = 0.030 g does not govern.
        // T1 is below 2 tc = 0.60 s and the building has 5 storeys, so lambda = 0.85 and
        // V = 0.083350 x 0.85 x 5000 = 354.24 kN.
        val res = page.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.D,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        assertEquals(0.083350, res.spectralAcceleration, 1e-6)
        assertEquals(354.24, res.baseShear, 0.02)
        assertEquals(res.baseShear, res.spectralAcceleration * 0.85 * 5000.0, 0.02)
    }
}
