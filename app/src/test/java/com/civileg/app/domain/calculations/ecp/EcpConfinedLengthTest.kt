package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.sbc.SBCColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * ECP 203-2025 6-8-1-3's critical region length for a column, read from the print.
 *
 * Printed page 6-80, the item beginning "نتيجة التشكلات غير المرنة الناتجة عن عزوم الانحناء": at each end of a column,
 * measured from the face where the column meets the beam, the length is the greatest of one-sixth of the clear height,
 * the larger dimension of the column section, and 500 mm.
 *
 * The tests below pin the two places this is not the SBC rule beside it: the section term is the larger dimension, not
 * the depth, and the floor is 500 mm, not 450. A column that takes the SBC number for an ECP design is short by at
 * least 50 mm of confined length.
 */
class EcpConfinedLengthTest {

    @Test
    fun theLargerSectionDimensionGovernsWhenItIsTheGreatestTerm() {
        assertEquals("a 600 mm side on a 3.0 m clear height: 600 beats 500 and 500", 600.0,
            EcpColumnRules.confinedLengthLo(600.0, 3000.0), 1e-9)
    }

    @Test
    fun theClearHeightOverSixGovernsWhenItIsTheGreatestTerm() {
        assertEquals("a 300 mm side on a 4.2 m clear height: 700 beats 300 and 500", 700.0,
            EcpColumnRules.confinedLengthLo(300.0, 4200.0), 1e-9)
    }

    @Test
    fun theFiveHundredFloorGovernsWhenTheOtherTwoTermsAreSmall() {
        assertEquals("a 300 mm side on a 1.2 m clear height: the 500 mm floor governs, where the SBC floor of 450 " +
            "would have given 450", 500.0, EcpColumnRules.confinedLengthLo(300.0, 1200.0), 1e-9)
    }

    @Test
    fun theEcpRuleIsNotTheSbcRule() {
        val ecp = EcpColumnRules.confinedLengthLo(300.0, 1200.0)
        val sbc = SBCColumn.confinedLengthLo(300.0, 1200.0)
        assertEquals("the SBC clause takes 450 mm as its floor", 450.0, sbc, 1e-9)
        assertNotEquals("applying the SBC formula to an ECP column under-computes the zone", sbc, ecp, 1e-9)
    }
}
