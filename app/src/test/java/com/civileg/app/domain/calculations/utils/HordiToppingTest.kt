package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hollow block topping is entered, not assumed, so the limit it is checked against is a number the page prints
 * beside the value. These are the numbers the row carries, on all three codes.
 *
 * Hand values for a rib 150 mm wide at 600 mm centres (clear 450 mm):
 *  ECP 203 6-2-2-1: max(50, 450/10 = 45) = 50 mm
 *  SBC 304 9.8.2.1.1:    max(50, 450/12 = 37.5) = 50 mm
 * and for 100 mm wide at 900 mm centres (clear 800 mm):
 *  ECP: max(50, 80) = 80 mm; SBC: max(50, 66.7) = 66.7 mm
 */
class HordiToppingTest {

    @Test
    fun `the clear tenth of ECP governs a wide void and the 50 mm floor governs a narrow one`() {
        assertEquals(80.0, HordiTopping.minimumMm(DesignCode.ECP, 100.0, 900.0), 1e-9)
        assertEquals(50.0, HordiTopping.minimumMm(DesignCode.ECP, 150.0, 600.0), 1e-9)
    }

    @Test
    fun `the clear twelfth of SBC governs a wide void and the floor governs a narrow one`() {
        assertEquals(800.0 / 12.0, HordiTopping.minimumMm(DesignCode.SBC, 100.0, 900.0), 1e-9)
        assertEquals(50.0, HordiTopping.minimumMm(DesignCode.SBC, 150.0, 600.0), 1e-9)
    }

    @Test
    fun `the ACI path takes the SBC limit it is evaluated from, not an ACI clause it does not hold`() {
        assertEquals(
            HordiTopping.minimumMm(DesignCode.SBC, 100.0, 900.0),
            HordiTopping.minimumMm(DesignCode.ACI, 100.0, 900.0),
            1e-9
        )
        assertTrue(HordiTopping.rowName(DesignCode.ACI).contains("no ACI clause held"))
    }

    @Test
    fun `a topping the page used to fix at 50 mm fails where the code asks for more`() {
        // 50 mm was the page's own number. On a 100 mm rib at 900 mm centres ECP needs 80 mm, so the old fixed value
        // fails the row that now exists: this is the case the fixed 50 mm got wrong.
        val ecp = HordiTopping.check(DesignCode.ECP, 50.0, 100.0, 900.0)
        assertEquals(50.0, ecp.enteredMm, 1e-9)
        assertEquals(80.0, ecp.minimumMm, 1e-9)
        assertFalse(ecp.passed)
    }

    @Test
    fun `an entered topping at the limit passes and one millimetre under it fails`() {
        assertTrue(HordiTopping.check(DesignCode.ECP, 80.0, 100.0, 900.0).passed)
        assertFalse(HordiTopping.check(DesignCode.ECP, 79.0, 100.0, 900.0).passed)
    }

    @Test
    fun `the row names the clause on ECP and SBC`() {
        assertTrue(HordiTopping.rowName(DesignCode.ECP).contains("6-2-2-1"))
        assertTrue(HordiTopping.rowName(DesignCode.SBC).contains("9.8.2.1.1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a rib spacing that does not exceed the rib width is refused rather than divided`() {
        HordiTopping.minimumMm(DesignCode.ECP, 200.0, 200.0)
    }
}
