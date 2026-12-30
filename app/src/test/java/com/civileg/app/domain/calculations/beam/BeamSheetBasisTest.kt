package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam sheet's bar-values line names the code the beam was designed under.
 *
 * The sheet branched two ways - ECP, and everything else - so an ACI 318 beam was told its lap was "Table 25.5.2.1"
 * of the SBC and the American code appeared nowhere. The ACI line now carries ACI's own clause with the SBC print
 * behind it, in the sentence SlabBarDetailing:216 already writes for the same three codes.
 */
class BeamSheetBasisTest {

    @Test
    fun anAciBeamNamesAciAndTheSbcTextItWasReadFrom() {
        val line = BeamSheetBasis.barValuesLine(DesignCode.ACI)
        assertTrue("an ACI beam has to name ACI 318: $line", line.contains("ACI 318 25.5.2.1 Class B"))
        assertTrue("and the text it was read from: $line", line.contains("evaluated from the SBC 304 text"))
        assertTrue("the lap is still 1.3 ld: $line", line.contains("1.3 ld"))
        assertFalse("an ACI sheet must not cite an ECP clause: $line", line.contains("ECP 203"))
    }

    @Test
    fun anSbcBeamKeepsTheLineItAlreadyPrinted() {
        val line = BeamSheetBasis.barValuesLine(DesignCode.SBC)
        assertEquals(
            "the SBC line is right as it stands and must not move",
            "Bar values: SBC 304 Table 25.3.2 (stirrup 135 deg hook, 4 db bend, extension max 6 db / 75 mm), " +
                "Table 25.3.1, Table 25.5.2.1 (lap 1.3 ld)",
            line
        )
        assertFalse("an SBC sheet must not name ACI: $line", line.contains("ACI"))
    }

    @Test
    fun anEcpBeamKeepsItsOwnLine() {
        val line = BeamSheetBasis.barValuesLine(DesignCode.ECP)
        assertTrue("the ECP line keeps its own lap clause: $line", line.contains("laps ECP 203 4-2-5-4-1"))
        assertFalse("an ECP sheet must not name ACI: $line", line.contains("ACI 318"))
    }
}
