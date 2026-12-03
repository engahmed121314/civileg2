package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

class BeamCoverTest {
    @Test
    fun engineDefaults() {
        assertEquals(40.0, BeamCover.defaultMm(DesignCode.ECP), 0.0)
        assertEquals(40.0, BeamCover.defaultMm(DesignCode.ACI), 0.0)
        assertEquals(50.0, BeamCover.defaultMm(DesignCode.SBC), 0.0)
    }

    @Test
    fun recordedValueWinsOverDefault() {
        assertEquals(55.0, BeamCover.of(55.0, DesignCode.ECP), 0.0)
        assertEquals(50.0, BeamCover.of(0.0, DesignCode.SBC), 0.0)
    }

    @Test
    fun designBeamRecordsTheCoverItUsed() {
        val e = CalculatorEngine(io.mockk.mockk(relaxed = true))
        val r = e.designBeam(300.0, 600.0, 6.0, 25.0, 400.0, 20.0, 15.0, 16, DesignCode.ECP)
        assertEquals(40.0, r.coverMm, 0.0)
    }
}
