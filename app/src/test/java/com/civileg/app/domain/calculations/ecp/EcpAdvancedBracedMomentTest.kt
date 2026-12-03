package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The advanced column page must give the simple page's design moment (ECP 203-2025 6-4-5, braced).
 * Hand case, same as EcpColumnAdditionalMomentTest: 300 x 400, fcu 30, Pu 800 kN, Mx 50 kN.m, pinned ends (k = 1), Lu 7000.
 *   lambda_t = 7000 / 300 = 23.3 (weak side) / 17.5 about X (t = 400) > 15, <= 30
 *   delta = 17.5^2 x 400 / 2000 = 61.25 mm, Madd = 800 x 0.06125 = 49.0, Mx = 50 + 49.0 = 99.0 kN.m
 * Old advanced page: Ec = 4400 sqrt30 = 24100, EI = 0.4 Ec Ig / 1.6 = 9.64e12, Pc = pi^2 EI / 7000^2 = 1942 kN,
 * delta = 1 / (1 - 800/1942) = 1.70, Mx = 85.0 kN.m.
 */
class EcpAdvancedBracedMomentTest {
    private val ends = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED)
    private fun run(lu: Double, pu: Double = 800.0) = ECPAdvancedColumn().designAdvancedColumn(
        ColumnType.Rectangular(300.0, 400.0), 30.0, 400.0, pu, 50.0, 0.0, lu, ends,
        ConnectedSlabType.SOLID, false, null, LoadCombination.DEAD_LIVE
    )

    @Test fun bracedDesignMomentMatchesSimplePage() {
        val r = run(7.0)
        assertEquals(99.0, r.designMomentX, 0.05)
        assertFalse(r.slendernessLimitExceeded)
    }

    @Test fun aboveTable68IsAFailure() {
        val r = run(9.5)  // lambda_b = 9500 / 300 = 31.7 > 30
        assertTrue(r.slendernessLimitExceeded)
        assertTrue(r.warnings.any { it.startsWith("FAIL") })
    }

    @Test fun lowAxialLoadIsExempt() {
        val r = run(9.5, pu = 100.0)  // 100 kN <= 0.04 x 30 x 120000 = 144 kN
        assertFalse(r.slendernessLimitExceeded)
        assertEquals(50.0, r.designMomentX, 0.05)
    }
}
