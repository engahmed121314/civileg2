package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The confined zone is not ECP's alone. SBC 304-CR-18 18.7.5.1 and ECP 6-8-1-3 (و) both apply to any column with a
 * seismic case, so the live column page builds the detailing for an SBC seismic column too - and it must carry the
 * SBC clause's own numbers, not ECP's.
 *
 * Hand figures, 300 x 300 column, clear height 2400 mm, Dia 16 bars:
 *  - SBC 18.7.5.1: lo = max(300, 2400/6 = 400, 450) = 450 mm. ECP's list would give max(300, 400, 500) = 500 mm.
 *  - SBC 18.7.5.3: s  = min(300/4 = 75, 6 x 16 = 96, 100) = 75 mm. ECP 6-8-2-2-3 (أ) gives min(8 x 16 = 128, ...) = 128 mm.
 *  - SBC 18.7.5.5: beyond lo, s = min(6 x 16 = 96, 150) = 96 mm.
 * The two paths differ on all three, which is what makes this a pin rather than a smoke test.
 */
class SbcSeismicConfinementOnColumnPageTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The bar is entered, not auto-designed: the pin lives in SeismicColumnPin, once, for every test that needs it. */
    private fun column(code: DesignCode) = SeismicColumnPin.liveColumn(engine, code)

    @Test
    fun `an SBC seismic column gets its own hinge zone, not ECP's`() {
        val d = column(DesignCode.SBC).detailing
        assertNotNull("an SBC seismic column must get the detailing", d)
        val zone = d!!.seismicConfinement
        assertNotNull("and a confined zone inside it", zone)
        SeismicColumnPin.assertClauseZone(zone, SeismicColumnPin.DIA_MM, "SBC")
    }

    @Test
    fun `the ECP path is unchanged by the SBC wiring`() {
        val zone = column(DesignCode.ECP).detailing!!.seismicConfinement
        assertNotNull(zone)
        assertEquals("6-8-1-3 (و): L0 = max(300, 400, 500)", 500.0, zone!!.confinementZoneLengthMm, 1e-9)
        assertEquals("6-8-2-2-3 (أ): so = min(8 x 16, 24 dt, 150, 150)", 128.0, zone.tieSpacingInZoneMm, 1e-9)
    }

    @Test
    fun `an ACI seismic column gets its own hinge zone from ACI's clauses`() {
        // ACI 318M-14 18.7.5.1, 18.7.5.3 and 18.7.5.5 print the same three terms as SBC 304's parallel clauses, so the
        // numbers agree here because both pages say so - not because one code's constants were copied into the other.
        val zone = column(DesignCode.ACI).detailing!!.seismicConfinement
        assertNotNull(zone)
        SeismicColumnPin.assertClauseZone(zone, SeismicColumnPin.DIA_MM, "ACI")
    }

    @Test
    fun `a non-seismic SBC column still gets no zone`() {
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 500.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.SBC, clearHeight = 2400.0, preferredDiameter = 16,
            autoOptimize = false, manualNumBars = 6, isSeismic = false
        )
        assertEquals("no seismic case, no confined zone", null, r.detailing)
    }
}
