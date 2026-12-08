package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 clause 6-8-2-1: where the limited-ductility detailing of clause 6-8-2-2 is not met, the
 * seismic loads are computed with 85% of the R value for limited-ductility frames from ECP 201. The
 * engine takes the detailing state as an input and reports the R it used.
 */
class Ecp2025ResponseModificationTest {

    @Test
    fun `R drops to 85 percent when the detailing is not met`() {
        val typedR = 5.0
        val reduced = ECPSeismic(meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR, 30.0)
        assertEquals("the result must report the R the clause allows", typedR * 0.85, reduced.responseModification, 1e-9)

        val asReducedR = ECPSeismic(meetsLimitedDuctilityDetailing = true)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR * 0.85, 30.0)
        assertEquals(asReducedR.baseShear, reduced.baseShear, 1e-9)
    }

    @Test
    fun `the spectrum the page prints is the spectrum the base shear used`() {
        // V = Sd(T1) x lambda x W, so the Sd row must be the Sd that produced V. The screen called
        // designSpectrumSd with the typed R, so the row printed a spectrum the design never used: 0.0492 g
        // at R = 5.0 against the 0.0579 g the base shear was computed on, 15 per cent under the design
        // value. Both callers now read the R the engine reports in the result.
        val typedR = 5.0
        val weight = 5000.0
        val engine = ECPSeismic(meetsLimitedDuctilityDetailing = false)
        val result = engine.calculateBaseShear(weight, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR, 20.0)

        val sdDesign = engine.designSpectrumSd(
            result.fundamentalPeriod, SeismicZone.ZONE_3, SoilType.C, 1.0, result.responseModification
        )
        val sdTyped = engine.designSpectrumSd(
            result.fundamentalPeriod, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR
        )

        // lambda is 1.00 here (no storey count is supplied), so V = Sd x W exactly.
        assertEquals("the printed Sd must be the Sd behind V", result.baseShear / weight, sdDesign, 1e-9)
        // Soil C, Zone 3, T between tc and td: the two spectra differ by exactly the R ratio, 4.25 / 5.0.
        assertEquals(result.responseModification / typedR, sdTyped / sdDesign, 1e-9)
        assertTrue("the typed R prints a lower spectrum than the design used", sdTyped < sdDesign)
    }

    @Test
    fun `the typed R stands when the detailing is met`() {
        val full = ECPSeismic(meetsLimitedDuctilityDetailing = true)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0)
        assertEquals(5.0, full.responseModification, 1e-9)
    }
}
