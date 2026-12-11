package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item ٤: the longitudinal grade of a column is capped at 420 N/mm2.
 *
 * Both sides are asserted: a design at the limit still runs, and a design above it is refused with the clause, the item,
 * the limit and the entered value in the message. The third test is the one that keeps the cap ECP's: an ACI column at
 * 500 is a grade that code permits, and this row must not touch it.
 */
class EcpColumnFyLimitTest {

    private fun design(code: DesignCode, fy: Double) = CalculatorEngine(mockk(relaxed = true)).designColumn(
        width = 300.0, depth = 600.0, pu = 1000.0, fcu = 30.0, fy = fy, code = code,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test
    fun `a column at the 420 grade still designs`() {
        val r = design(DesignCode.ECP, 420.0)
        assertTrue("the design runs at the limit: ${r.reinforcement.barString}", r.reinforcement.numBars >= 4)
    }

    @Test
    fun `a grade above the cap is refused, and the message names the clause, the item, the limit and the value`() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(DesignCode.ECP, 500.0) }
        val m = requireNotNull(e.message) { "the refusal carries a message" }
        assertTrue("the clause is in the message: $m", m.contains("4-2-1-5"))
        assertTrue("the item is in the message: $m", m.contains("٤"))
        assertTrue("the limit is in the message: $m", m.contains("420"))
        assertTrue("the entered value is in the message: $m", m.contains("500"))
    }

    @Test
    fun `an ACI column at 500 is not refused by the ECP cap`() {
        val r = design(DesignCode.ACI, 500.0)
        assertTrue("ACI keeps its own grades: ${r.reinforcement.barString}", r.reinforcement.numBars >= 4)
    }
}
