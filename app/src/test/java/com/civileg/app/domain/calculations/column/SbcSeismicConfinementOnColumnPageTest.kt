// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
    fun `the sheet and the BBS get two spacings and three zones, not one spacing over the height`() {
        val stirrups = column(DesignCode.SBC).stirrups
        assertEquals("the confined length at each end", 450.0, stirrups.condensationZoneLength, 1e-9)
        assertEquals("the spacing inside it", 75.0, stirrups.spacingAtSupport, 1e-9)
        assertEquals("the spacing between the zones", 96.0, stirrups.spacingAtMidspan, 1e-9)
        assertEquals("three ranges of the height", 3, stirrups.zones.size)
        assertEquals("the bottom zone starts at the base", 0.0, stirrups.zones[0].startLocation, 1e-9)
        assertEquals("and ends at lo", 450.0, stirrups.zones[0].endLocation, 1e-9)
        assertEquals("at the closer spacing", 75.0, stirrups.zones[0].spacing, 1e-9)
        // endLocation is where the zone ENDS, not how long it is: on a 2400 mm member with 450 mm confined at each
        // end the middle zone runs from 450 to 1950, and 1500 is its length. The assertion said "runs between the two"
        // and was given the length, which is the one thing this test could not have caught without being run.
        assertEquals("the middle zone starts where the bottom zone ends", 450.0, stirrups.zones[1].startLocation, 1e-9)
        assertEquals("and ends where the top zone starts", 1950.0, stirrups.zones[1].endLocation, 1e-9)
        assertEquals("its length is the 1500 the assertion used to give as its end", 1500.0,
            stirrups.zones[1].endLocation - stirrups.zones[1].startLocation, 1e-9)
        assertEquals("at the wider spacing", 96.0, stirrups.zones[1].spacing, 1e-9)
        assertEquals("the top zone ends at the top", 2400.0, stirrups.zones[2].endLocation, 1e-9)
    }

    @Test
    fun `a non-seismic column keeps one spacing and no zones`() {
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 500.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.SBC, clearHeight = 2400.0, preferredDiameter = 16, isSeismic = false
        )
        assertEquals("no zones on a column with no seismic case", 0, r.stirrups.zones.size)
        assertEquals("and no confined length", 0.0, r.stirrups.condensationZoneLength, 1e-9)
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
