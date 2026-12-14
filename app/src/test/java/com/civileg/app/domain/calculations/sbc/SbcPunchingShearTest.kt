package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * SBC 304-CR-18 Table 22.6.5.2 (printed p.183): vc is the LEAST of (a) 0.33 sqrt(f'c), (b) 0.17 (1 + 2/beta) sqrt(f'c) and
 * (c) 0.083 (2 + alpha_s d/bo) sqrt(f'c), with alpha_s per 22.6.5.3 (printed p.177) and sqrt(f'c) capped at 8.3 MPa by
 * 22.6.3.1 (printed p.177).
 *
 * Hand values at fcu 30, f'c = 0.8 x 30 = 24 MPa, sqrt(f'c) = 4.898979486:
 *   300 x 1200 column, beta 4, d 500, bo = 2(300 + 1200) + 4 x 500 = 5000:
 *     (a) 0.33 x 4.898979486 = 1.616663
 *     (b) 0.17 x (1 + 2/4) x 4.898979486 = 0.255 x 4.898979486 = 1.249240   <- the least
 *     (c) 0.083 x (2 + 40 x 500/5000) x 4.898979486 = 0.498 x 4.898979486 = 2.439692
 *     capacity 0.75 x 1.249240 x 5000 x 500 / 1000 = 2342.32 kN, against 3031.24 kN for term (a) alone, 29 per cent more.
 *   400 x 400 column, beta 1, d 500, bo = 2(400 + 400) + 4 x 500 = 3600:
 *     (a) 1.616663 governs; (b) 0.51 x 4.898979486 = 2.498480; (c) 0.083 x (2 + 40 x 500/3600) x 4.898979486 = 3.072204
 *   1600 x 2000 column, beta 1.25, d 500, bo = 2(1600 + 2000) + 4 x 500 = 9200, where the position decides the answer:
 *     (a) 1.616663; (b) 0.17 x 2.6 x 4.898979486 = 2.165350
 *     (c) interior 0.083 x (2 + 40 x 500/9200) x 4.898979486 = 1.697177
 *     (c) edge     0.083 x (2 + 30 x 500/9200) x 4.898979486 = 1.476190   <- the least
 *     (c) corner   0.083 x (2 + 20 x 500/9200) x 4.898979486 = 1.255204   <- the least
 */
class SbcPunchingShearTest {

    /** fcu 30 cube to cylinder, SBC 304: f'c = 0.8 x fcu. */
    private val fcPrime = 24.0

    @Test
    fun `a beta 4 column is checked on term b and the bare term would have read 29 per cent high`() {
        // 300 x 1200 column: beta = 1200/300 = 4, interior critical perimeter 5000 mm at d 500.
        val vc = SbcPunchingShear.vcStress(fcPrime, 4.0, 5000.0, 500.0, ColumnPosition.INTERIOR)
        assertEquals(1.249240, vc, 1e-6)
        // Term (a) alone is what SBCFooting.getPunchingShearCapacity used to return, and it is the larger number.
        val bareTerm = 0.33 * sqrt(fcPrime)
        assertEquals(1.616663, bareTerm, 1e-6)
        assertEquals("the bare term overstates by 29 per cent", 1.2941, bareTerm / vc, 0.0005)
        assertEquals(2342.32, SbcPunchingShear.capacityKn(fcPrime, 5000.0, 500.0, 4.0, ColumnPosition.INTERIOR), 0.05)
        assertEquals(3031.24, 0.75 * bareTerm * 5000.0 * 500.0 / 1000.0, 0.05)
    }

    @Test
    fun `a square interior column still takes term a`() {
        // The control that keeps the test honest: a helper that always answered with (b) would pass the beta 4 case and fail
        // this one, because (b) is 2.498480 here while the clause takes (a) at 1.616663.
        val vc = SbcPunchingShear.vcStress(fcPrime, 1.0, 3600.0, 500.0, ColumnPosition.INTERIOR)
        assertEquals(0.33 * sqrt(fcPrime), vc, 1e-9)
        assertEquals(1.616663, vc, 1e-6)
    }

    @Test
    fun `the position decides alpha s and a default of 40 would read high`() {
        // 1600 x 2000 column: (c) governs at the edge and the corner, (a) governs only at the interior. A default of 40
        // would give 1.616663 for all three.
        val interior = SbcPunchingShear.vcStress(fcPrime, 1.25, 9200.0, 500.0, ColumnPosition.INTERIOR)
        val edge = SbcPunchingShear.vcStress(fcPrime, 1.25, 9200.0, 500.0, ColumnPosition.EDGE)
        val corner = SbcPunchingShear.vcStress(fcPrime, 1.25, 9200.0, 500.0, ColumnPosition.CORNER)
        assertEquals(1.616663, interior, 1e-6)
        assertEquals(1.476190, edge, 1e-6)
        assertEquals(1.255204, corner, 1e-6)
        assertTrue("the edge is checked lower than the interior", edge < interior)
        assertTrue("and the corner lower than the edge", corner < edge)
    }

    @Test
    fun `an unstated position is refused rather than taken as interior`() {
        val refused = assertThrows(IllegalArgumentException::class.java) {
            SbcPunchingShear.vcStress(fcPrime, 4.0, 5000.0, 500.0, null)
        }
        val message = refused.message!!
        assertTrue("the refusal names the clause: " + message, message.contains("22.6.5.3"))
        assertTrue("and says 40 is not assumed: " + message, message.contains("40 is the most permissive"))
    }

    @Test
    fun `an unstated beta is refused`() {
        val refused = assertThrows(IllegalArgumentException::class.java) {
            SbcPunchingShear.vcStress(fcPrime, null, 5000.0, 500.0, ColumnPosition.INTERIOR)
        }
        val message = refused.message!!
        assertTrue("the refusal names the table: " + message, message.contains("Table 22.6.5.2"))
        assertTrue("and the term that needs it: " + message, message.contains("term (b)"))
    }

    @Test
    fun `sqrt f c is capped at 8_3 MPa for two way shear`() {
        // 22.6.3.1: at f'c 100 the root is 10 MPa, and the clause uses 8.3, so (a) is 2.739 and not 3.3.
        val vc = SbcPunchingShear.vcStress(100.0, 1.0, 3600.0, 500.0, ColumnPosition.INTERIOR)
        assertEquals(0.33 * 8.3, vc, 1e-9)
        assertEquals(2.739, vc, 1e-6)
    }

    @Test
    fun `a non positive input is refused before the clause runs`() {
        assertThrows(IllegalArgumentException::class.java) {
            SbcPunchingShear.vcStress(0.0, 1.0, 3600.0, 500.0, ColumnPosition.INTERIOR)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SbcPunchingShear.vcStress(fcPrime, 1.0, 0.0, 500.0, ColumnPosition.INTERIOR)
        }
    }
}
