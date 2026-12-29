package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seismic basis sentence names the code the design ran under, and nothing else.
 *
 * These assert the sentence itself rather than the source text that builds it. The suite used to grep SeismicScreen for
 * the literal `basis = "ECP 201 design spectrum "`, which proved the words existed somewhere in the file - not that the
 * export printed them for the right code - and it went red when the sentence moved while the behaviour it was supposed
 * to protect stayed correct.
 */
class SeismicBasisLineTest {

    @Test
    fun `an ECP design names the ECP spectrum and the type the design actually used`() {
        val line = SeismicBasisLine.of(
            code = DesignCode.ECP,
            spectrumType = SeismicSpectrumType.TYPE_2,
            ct = 0.048,
            redSeaCoastFloorApplied = false,
            detailingConfirmed = true
        )
        assertTrue("the line names the code that ran: $line", line.startsWith("ECP 201 design spectrum"))
        assertTrue("and the design's own spectrum type: $line", line.contains(SeismicSpectrumType.TYPE_2.displayName))
        assertTrue("and that type's zone scope: $line", line.contains(SeismicSpectrumType.TYPE_2.appliesTo))
        assertTrue("and Ct: $line", line.contains("Ct = 0.048"))
        assertTrue("and the detailing state: $line", line.contains("detailing confirmed"))
    }

    @Test
    fun `an ASCE design names no ECP spectrum, no ECP type and no other country's zone scope`() {
        val line = SeismicBasisLine.of(
            code = DesignCode.ACI,
            spectrumType = null,
            ct = 0.048,
            redSeaCoastFloorApplied = false,
            detailingConfirmed = false
        )
        assertFalse("the ASCE line must not name the ECP spectrum at all: $line", line.contains("ECP 201"))
        assertTrue("it names the code that ran: $line", line.contains("ASCE 7-16"))
        assertFalse("no ECP type leaks into it: $line", line.contains(SeismicSpectrumType.TYPE_1.displayName))
        assertFalse("no ECP zone scope leaks into it: $line", line.contains(SeismicSpectrumType.TYPE_1.appliesTo))
        assertTrue("and it says so where it holds nothing: $line", line.contains(SeismicBasisLine.NOT_HELD))
    }

    @Test
    fun `an ECP result that holds no spectrum type carries a dash, not a default`() {
        val line = SeismicBasisLine.of(
            code = DesignCode.ECP,
            spectrumType = null,
            ct = 0.048,
            redSeaCoastFloorApplied = true,
            detailingConfirmed = true
        )
        assertTrue("the code is still named: $line", line.startsWith("ECP 201 design spectrum"))
        assertTrue("the missing type reads as a dash: $line", line.contains("design spectrum ${SeismicBasisLine.NOT_HELD}"))
        assertFalse("no invented type: $line", line.contains(SeismicSpectrumType.TYPE_1.displayName))
        assertTrue("the Red Sea floor is named when it applied: $line", line.contains("Red Sea coast"))
    }
}
