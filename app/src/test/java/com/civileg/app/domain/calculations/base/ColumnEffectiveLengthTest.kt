package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.EndCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The buckling length of a column from each code's own text: the two ECP tables and their gaps, and the 6.6.4.4.3
 * floor the ACI and SBC pages share. A gap in the table is asserted as a gap, because a value invented to fill it would
 * be worse than the refusal.
 */
class ColumnEffectiveLengthTest {

    @Test
    fun `every end condition maps to the ECP end case it is written as`() {
        assertEquals(1, ColumnEffectiveLength.ecpEndCase(EndCondition.FIXED))
        assertEquals(2, ColumnEffectiveLength.ecpEndCase(EndCondition.PARTIAL_FIXED))
        assertEquals(3, ColumnEffectiveLength.ecpEndCase(EndCondition.PINNED))
        assertEquals(3, ColumnEffectiveLength.ecpEndCase(EndCondition.ROLLER))
        assertEquals(4, ColumnEffectiveLength.ecpEndCase(EndCondition.FREE))
    }

    @Test
    fun `the braced table prints what ECP 203-2025 Table 6-10-أ prints`() {
        assertEquals(0.75, ColumnEffectiveLength.ecpHoOverH(true, 1, 1)!!, 1e-9)
        assertEquals(0.80, ColumnEffectiveLength.ecpHoOverH(true, 1, 2)!!, 1e-9)
        assertEquals(0.90, ColumnEffectiveLength.ecpHoOverH(true, 1, 3)!!, 1e-9)
        assertEquals(0.85, ColumnEffectiveLength.ecpHoOverH(true, 2, 2)!!, 1e-9)
        assertEquals(0.95, ColumnEffectiveLength.ecpHoOverH(true, 2, 3)!!, 1e-9)
        assertEquals(1.00, ColumnEffectiveLength.ecpHoOverH(true, 3, 3)!!, 1e-9)
        // the table is symmetric in the two ends
        assertEquals(0.80, ColumnEffectiveLength.ecpHoOverH(true, 2, 1)!!, 1e-9)
        assertEquals(0.95, ColumnEffectiveLength.ecpHoOverH(true, 3, 2)!!, 1e-9)
    }

    @Test
    fun `the braced table has no cantilever row`() {
        assertNull(ColumnEffectiveLength.ecpHoOverH(true, 4, 1))
        assertNull(ColumnEffectiveLength.ecpHoOverH(true, 1, 4))
        assertNull(ColumnEffectiveLength.ecpHoOverH(true, 4, 4))
    }

    @Test
    fun `the unbraced table prints its own values and leaves the two gaps it prints`() {
        assertEquals(1.20, ColumnEffectiveLength.ecpHoOverH(false, 1, 1)!!, 1e-9)
        assertEquals(1.60, ColumnEffectiveLength.ecpHoOverH(false, 1, 3)!!, 1e-9)
        assertEquals(1.80, ColumnEffectiveLength.ecpHoOverH(false, 2, 3)!!, 1e-9)
        assertEquals(2.20, ColumnEffectiveLength.ecpHoOverH(false, 4, 1)!!, 1e-9)
        assertNull(ColumnEffectiveLength.ecpHoOverH(false, 3, 3))
        assertNull(ColumnEffectiveLength.ecpHoOverH(false, 4, 2))
    }

    @Test
    fun `the note names the table, the state and both end cases`() {
        assertEquals(
            "ECP 203-2025 Table 6-10-أ (braced): end case 1 over case 3, H0/H = 0.90, H0 = 2700 mm",
            ColumnEffectiveLength.ecpNote(true, 1, 3, 0.90, 2700.0)
        )
        assertEquals(
            "ECP 203-2025 Table 6-10-ب (unbraced): end case 4 over case 1, H0/H = 2.20, H0 = 6600 mm",
            ColumnEffectiveLength.ecpNote(false, 4, 1, 2.20, 6600.0)
        )
    }

    @Test
    fun `a refusal names the pair, the reason and the way round it`() {
        val bracedCantilever = ColumnEffectiveLength.ecpRefusal(true, 4, 1)
        assertTrue(bracedCantilever, bracedCantilever.contains("case 4 over case 1"))
        assertTrue(bracedCantilever, bracedCantilever.contains("cantilever is not a braced column"))
        assertTrue(bracedCantilever, bracedCantilever.contains("set the page to unbraced"))

        val unbracedCantilever = ColumnEffectiveLength.ecpRefusal(false, 4, 2)
        assertTrue(unbracedCantilever, unbracedCantilever.contains("only over a fixed base"))
        assertTrue(unbracedCantilever, unbracedCantilever.contains("Fix the base"))

        val pinnedUnbraced = ColumnEffectiveLength.ecpRefusal(false, 3, 3)
        assertTrue(pinnedUnbraced, pinnedUnbraced.contains("Eq (6-34)"))
        assertTrue(pinnedUnbraced, pinnedUnbraced.contains("Fix or partially fix one end"))
    }

    @Test
    fun `the ACI and SBC floor is 1_0 and an end condition can only raise it`() {
        assertEquals(1.0, ColumnEffectiveLength.kNotBelowOne(0.65, 0.65), 1e-9)
        assertEquals(1.0, ColumnEffectiveLength.kNotBelowOne(1.0, 0.80), 1e-9)
        assertEquals(2.0, ColumnEffectiveLength.kNotBelowOne(2.0, 0.65), 1e-9)
        assertEquals(1.325, ColumnEffectiveLength.kNotBelowOne(1.325, 1.0), 1e-9)
    }

    @Test
    fun `the code note names the clause and says where a value above 1_0 came from`() {
        val note = ColumnEffectiveLength.codeKNote("ACI 318M-14", 1.0)
        assertEquals(
            "ACI 318M-14 6.6.4.4.3: k = 1.00, where 1.0 is permitted for a nonsway member and is the floor for a sway " +
                "member; a value above 1.0 here comes from the end conditions entered, which the clause does not tabulate",
            note
        )
    }
}
