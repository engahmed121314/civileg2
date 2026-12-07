package com.civileg.app.domain.calculations.slab

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover claim is written once and read by every surface that prints it.
 *
 * The sheet's cover note and the engine's effective-depth note used to carry the same sentence separately, which
 * let one name a clause the other did not. Both read SlabCoverClaim now, so these tests pin the clause each code
 * cites and the twin that a surface printing Arabic would read.
 */
class SlabCoverClaimTest {

    @Test fun ecpClaimNamesTableFourThirteenAndTheClassUsed() {
        val en = SlabCoverClaim.en(DesignCode.ECP, 25.0, 2)
        assertEquals("Cover 25 mm is the value used in the calculation (ECP 203 Table 4-13, slab, exposure class 2 as used)", en)
        assertTrue(SlabCoverClaim.ar(DesignCode.ECP, 25.0, 2).contains("جدول 4-13"))
    }

    @Test fun sbcClaimNamesTheCoverTableAndTheMember() {
        val en = SlabCoverClaim.en(DesignCode.SBC, 20.0, 0)
        assertTrue(en, en.contains("SBC 304 Table 20.6.1.3.1"))
        assertTrue(en, en.contains("Cover 20 mm"))
        assertTrue(SlabCoverClaim.ar(DesignCode.ACI, 20.0, 0).contains("جدول 20.6.1.3.1"))
    }

    @Test fun theBasisCarriesNoNumberSoADNoteCanCiteIt() {
        assertTrue(!SlabCoverClaim.basisEn(DesignCode.ECP, 2).contains("mm"))
    }
}
