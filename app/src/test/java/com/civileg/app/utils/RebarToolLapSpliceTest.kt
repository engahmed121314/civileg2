package com.civileg.app.utils

import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.LapType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's lap splice against hand-worked values from the clauses.
 *
 * Same bar throughout: d16, fy 360, fcu 25, so f'c = 0.8 fcu = 20 MPa and the development length is
 * 766.8 mm on ECP (Eq 4-66) and 920.0 mm on ACI/SBC (Table 25.4.2.2, other-cases row).
 *
 *  - SBC 304-CR-18 25.5.5.1, compression: 0.071 x 360 x 16 = 409.0 mm, above the 300 mm floor, then
 *    increased by one third because f'c = 20 MPa is below 21: 545.3 mm.
 *  - The same clause on d10: 0.071 x 360 x 10 = 255.6 mm, the 300 mm floor governs, then the third:
 *    400.0 mm.
 *  - Table 25.5.2.1, tension: Class B = 1.3 x 920.0 = 1196.0 mm; Class A = 1.0 x 920.0 = 920.0 mm.
 *  - ECP 203-2025 4-2-5-4-1, tension: 1.3 lb = 1.3 x 766.8 = 996.8 mm; Class A = 766.8 mm.
 *
 * The class tests pin the arithmetic of both classes and not the condition behind the choice: the
 * condition needs As provided, As required and the percentage spliced, none of which this form asks for.
 */
class RebarToolLapSpliceTest {

    private fun lap(
        db: Double = 16.0, fy: Double = 360.0, fcu: Double = 25.0,
        type: LapType = LapType.TENSION, code: DesignCode = DesignCode.ACI_318,
        cls: String = "B"
    ) = RebarCalculator.lapSpliceLength(db, fy, fcu, type, code, spliceClass = cls)

    @Test
    fun `aci compression lap is 25_5_5_1, not the tension development length`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        assertTrue(r.assessed)
        assertEquals(545.3, r.lapLength, 0.5)
        assertTrue(r.clause.contains("25.5.5.1"))
    }

    @Test
    fun `sbc compression lap is the same rule`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.SBC_304)
        assertEquals(545.3, r.lapLength, 0.5)
    }

    @Test
    fun `the 300 mm floor governs before the one third increase`() {
        val r = lap(db = 10.0, type = LapType.COMPRESSION, code = DesignCode.SBC_304)
        assertEquals(400.0, r.lapLength, 0.5)
    }

    @Test
    fun `no compression lap above Dia 36`() {
        val r = lap(db = 40.0, type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        assertFalse("a Dia 40 compression lap is not permitted", r.assessed)
        assertEquals(0.0, r.lapLength, 0.0)
        assertTrue(r.note.contains("Dia 36"))
    }

    @Test
    fun `the ecp compression lap reports the reason and no number`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.ECP_203)
        assertFalse("the ECP compression lap clause is not held", r.assessed)
        assertEquals(0.0, r.lapLength, 0.0)
        assertTrue(r.note.contains("ECP 203-2025"))
        assertTrue(r.note.contains("not a development length"))
    }

    @Test
    fun `ecp tension lap is 1_3 lb`() {
        val r = lap(type = LapType.TENSION, code = DesignCode.ECP_203, cls = "B")
        assertTrue(r.assessed)
        assertEquals(996.8, r.lapLength, 0.6)
        assertTrue(r.clause.contains("4-2-5-4-1"))
    }

    @Test
    fun `aci tension lap class B is 1_3 ld above the 300 mm floor`() {
        val r = lap(type = LapType.TENSION, code = DesignCode.ACI_318, cls = "B")
        assertEquals(1196.0, r.lapLength, 0.6)
        assertTrue(r.clause.contains("25.5.2.1"))
    }

    @Test
    fun `class A arithmetic is pinned, and its condition is said to be unchecked`() {
        val aci = lap(type = LapType.TENSION, code = DesignCode.ACI_318, cls = "A")
        assertEquals(920.0, aci.lapLength, 0.5)
        assertTrue(
            "the note must name the condition it was not given, not claim it is satisfied",
            aci.note.contains("neither number is entered")
        )
        val ecp = lap(type = LapType.TENSION, code = DesignCode.ECP_203, cls = "A")
        assertEquals(766.8, ecp.lapLength, 0.5)
    }

    @Test
    fun `a compression lap is no longer the Class A tension lap`() {
        val compression = lap(type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        val classA = lap(type = LapType.TENSION, code = DesignCode.ACI_318, cls = "A")
        assertNotEquals(
            "the compression lap and the Class A tension lap were the same printed number",
            classA.lapLength, compression.lapLength, 1.0
        )
    }
}
