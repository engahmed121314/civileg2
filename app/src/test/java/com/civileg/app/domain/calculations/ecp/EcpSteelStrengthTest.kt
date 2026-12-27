// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.EcpSteelStrength.Printed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 205 LRFD Table 1.1, read from the printed table (t/cm2), converted at 1 t/cm2 = 98.0665 MPa.
 * Every number below is the print times 98.0665, written beside its assertion. None is copied from the engine.
 *
 *            t <= 40 mm        40 < t <= 100 mm
 *            Fy     Fu         Fy     Fu
 *   St 37    2.40   3.70       2.15   3.40
 *   St 44    2.80   4.40       2.55   4.10
 *   St 52    3.60   5.20       3.35   4.90
 */
class EcpSteelStrengthTest {
    // The expected values are print (3 significant figures) x 98.0665 (exact conversion), computed in double here: the engine does the same
    // product, so the only difference is floating point. 0.001 MPa is far above that and far below any digit of the print.
    private val tol = 0.001

    private fun check(g: Printed, t: Double?, fyT: Double, fuT: Double, row: String) {
        val s = EcpSteelStrength.printed(g, t)
        assertEquals("$row Fy", fyT * 98.0665, s.fyMpa, tol)
        assertEquals("$row Fu", fuT * 98.0665, s.fuMpa, tol)
    }

    @Test fun `St 37 thin band, Table 1_1 row St 37 t up to 40`() = check(Printed.ST37, 12.0, 2.40, 3.70, "St37 thin")   // 235.36 and 362.84
    @Test fun `St 44 thin band, Table 1_1 row St 44 t up to 40`() = check(Printed.ST44, 12.0, 2.80, 4.40, "St44 thin")   // 274.59 and 431.49
    @Test fun `St 52 thin band, Table 1_1 row St 52 t up to 40`() = check(Printed.ST52, 12.0, 3.60, 5.20, "St52 thin")   // 353.04 and 509.94
    @Test fun `St 37 thick band, Table 1_1 row St 37 t over 40`() = check(Printed.ST37, 60.0, 2.15, 3.40, "St37 thick") // 210.84 and 333.43
    @Test fun `St 44 thick band, Table 1_1 row St 44 t over 40`() = check(Printed.ST44, 60.0, 2.55, 4.10, "St44 thick") // 250.07 and 402.07
    @Test fun `St 52 thick band, Table 1_1 row St 52 t over 40`() = check(Printed.ST52, 60.0, 3.35, 4.90, "St52 thick") // 328.52 and 480.53

    @Test fun `exactly 40 mm is the thin band and just above is the thick band`() {
        // Table 1.1 prints "t <= 40" for the first band, so 40.0 is thin: St 37 Fy 2.40 x 98.0665 = 235.36
        assertEquals(2.40 * 98.0665, EcpSteelStrength.printed(Printed.ST37, 40.0).fyMpa, tol)
        // 40.0001 is in the 40 to 100 band: 2.15 x 98.0665 = 210.84
        assertEquals(2.15 * 98.0665, EcpSteelStrength.printed(Printed.ST37, 40.0001).fyMpa, tol)
        assertEquals(3.40 * 98.0665, EcpSteelStrength.printed(Printed.ST37, 40.0001).fuMpa, tol)
    }

    @Test fun `no thickness gives the thick band, never the thin one`() {
        // A missing thickness must not read as a thin plate: St 52 Fy 3.35 x 98.0665 = 328.52, not 3.60 x 98.0665 = 353.04
        val s = EcpSteelStrength.printed(Printed.ST52, null)
        assertEquals(3.35 * 98.0665, s.fyMpa, tol)
        assertEquals(4.90 * 98.0665, s.fuMpa, tol)
        assertTrue(s.basis, s.basis.contains("no thickness given"))
    }

    @Test fun `St 37 is 235_36 MPa for a thin part and never 240`() {
        // 2.40 t/cm2 x 98.0665 = 235.3596; the 240 of the old engine enum is not in the table
        val fy = EcpSteelStrength.printed(Printed.ST37, 10.7).fyMpa
        assertEquals(235.36, fy, 0.005)
        assertTrue("must not equal 240, got $fy", kotlin.math.abs(fy - 240.0) > 4.0)
    }

    @Test fun `above 100 mm the table prints nothing, so the lookup refuses and states why`() {
        // Table 1.1 stops at 100 mm. 100.0 is the last printed band; 100.0001 and 120 are outside it.
        assertEquals(2.55 * 98.0665, EcpSteelStrength.printed(Printed.ST44, 100.0).fyMpa, tol)
        for (t in listOf(100.0001, 120.0)) {
            val msg = try { EcpSteelStrength.printed(Printed.ST44, t); null } catch (e: IllegalArgumentException) { e.message }
            assertTrue("t = $t must be refused", msg != null)
            assertTrue(msg!!, msg.contains("above the 100 mm that ECP 205 LRFD Table 1.1 prints"))
            assertTrue(msg, msg.contains("no value is used"))
        }
    }

    @Test fun `a grade the table does not print keeps its own yield and the basis says so`() {
        val s = EcpSteelStrength.own("A992", 345.0, 450.0, "AISC")
        assertEquals(345.0, s.fyMpa, 1e-9)
        assertEquals(450.0, s.fuMpa, 1e-9)
        assertTrue(s.basis, s.basis.contains("lists only St 37, 44 and 52"))
        assertTrue(s.basis, s.basis.contains("a stated reading, not a value the code gives"))
    }

    @Test fun `the basis line names the band, the t per cm2 pair and the thickness`() {
        val b = EcpSteelStrength.printed(Printed.ST37, 10.7).basis
        assertTrue(b, b.contains("Table 1.1"))
        assertTrue(b, b.contains("t <= 40 mm"))
        assertTrue(b, b.contains("10.7 mm"))
    }
}
