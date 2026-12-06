package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * SBC 301-CR-2018 defines no seismic zones, so the zone factory cannot produce an engine for it.
 *
 * The refusal is kept - inventing an ECP zone for an SBC design would be inventing an input the code does
 * not have - but it is now a typed refusal that names the code and points at the engine SBC actually uses.
 * Before this, the factory threw a bare UnsupportedOperationException, which a caller could only surface as
 * a crash or as the text of an internal exception.
 */
class SeismicBasisRefusalTest {

    @Test
    fun theZoneFactoryRefusesSbcWithATypedRefusal() {
        try {
            CalculationFactory.getSeismicDesign(DesignCode.SBC)
            fail("SBC must be refused: SBC 301-CR-2018 defines no seismic zones")
        } catch (e: SeismicBasisRefusal) {
            assertEquals(DesignCode.SBC, e.code)
            // The message names the alternative, so a caller's log says what to do rather than what broke.
            assertEquals(true, e.message!!.contains("SbcSeismic301"))
        }
    }

    @Test
    fun theZoneFactoryStillServesEcpAndAci() {
        assertEquals(
            "ECPSeismic",
            CalculationFactory.getSeismicDesign(DesignCode.ECP).javaClass.simpleName
        )
        assertEquals(
            "ACISeismic",
            CalculationFactory.getSeismicDesign(DesignCode.ACI).javaClass.simpleName
        )
    }
}
