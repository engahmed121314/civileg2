package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 6.6.4.5.2, the print held in this workspace (ACI 318 is not held): delta = Cm/(1 - Pu/(0.75 Pc)) >= 1,
 * with no upper bound printed. Pu is in kN and Pc in N, so the ratio is Pu x 1000 / (0.75 Pc).
 *
 * The app used to return 10 at and above the stability limit and cap the factor at 10. Neither number is in the print,
 * and the cap made a column at 0.99 of the limit design on a tenth of its second-order moment.
 */
class AciMomentMagnifierTest {
    private val column = ACIAdvancedColumn()

    private fun deltaAt(ratio: Double): Double {
        val pc = 1_000_000.0 // N
        val puKn = ratio * 0.75 * pc / 1000.0
        return column.calculateMomentMagnification(puKn, 50.0, pc)
    }

    @Test
    fun `the factor is the printed expression, uncapped`() {
        assertEquals(2.0, deltaAt(0.5), 1e-9)
        assertEquals(10.0, deltaAt(0.9), 1e-9)
        assertEquals(20.0, deltaAt(0.95), 1e-6)
        assertEquals(100.0, deltaAt(0.99), 1e-6)
    }

    @Test
    fun `at and above the stability limit there is no finite factor`() {
        assertTrue("delta must be infinite at Pu = 0.75 Pc", deltaAt(1.0).isInfinite())
        assertTrue("delta must be infinite above Pu = 0.75 Pc", deltaAt(1.2).isInfinite())
    }

    @Test
    fun `no moment means no magnification`() {
        assertEquals(1.0, column.calculateMomentMagnification(500.0, 0.0, 1_000_000.0), 0.0)
    }
}
