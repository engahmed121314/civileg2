package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lap splice the column sheet now carries, on the live path.
 *
 * The sheet printed 60 db, which no clause gives: not the compression lap of SBC 304-CR-18 25.5.5.1 and not the
 * 1.3 lb tension lap of ECP 203-2025 4-2-5-4-1. The row is ColumnLap's now, on the development length the app's
 * one helper gives for the bar the engine chose. These tests pin the wiring and the rule together: the number
 * follows the chosen bar, and the rule is each code's own.
 */
class ColumnLapWiringTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        width: Double = 300.0, depth: Double = 300.0, pu: Double = 1000.0,
        mx: Double = 0.0, my: Double = 0.0,
        fcu: Double = 30.0, fy: Double = 400.0, clearHeight: Double = 3000.0,
        preferredDiameter: Int = 16, code: DesignCode = DesignCode.ECP
    ) = engine.designColumn(
        width = width, depth = depth, pu = pu, mx = mx, my = my,
        fcu = fcu, fy = fy, code = code, clearHeight = clearHeight,
        preferredDiameter = preferredDiameter,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test
    fun `an ECP column reports the 1_3 lb tension lap of the bar it chose`() {
        val r = design()
        val lap = requireNotNull(r.columnLap) { "the ECP column result carries no lap row" }
        assertTrue(lap.assessed)
        val ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength
            .ecpTension(30.0, 400.0, r.reinforcement.diameter.toDouble()).length
        assertEquals(1.3 * ld, lap.lengthMm, 0.1)
        assertTrue(lap.clause.contains("4-2-5-4-1"))
    }

    @Test
    fun `an SBC column reports the 25_5_5_1 compression lap, not 60 db`() {
        val r = design(code = DesignCode.SBC)
        val lap = requireNotNull(r.columnLap) { "the SBC column result carries no lap row" }
        assertTrue("bar ${r.reinforcement.diameter} mm is above Dia 36, so no lap is reported", lap.assessed)
        val db = r.reinforcement.diameter.toDouble()
        // fcu = 30 MPa is above 21, so no one-third increase; fy = 400 is at or below 420.
        assertEquals(maxOf(0.071 * 400.0 * db, 300.0), lap.lengthMm, 0.1)
        assertTrue(lap.clause.contains("25.5.5.1"))
        assertNotEquals("the old constant is not the code's lap", 60.0 * db, lap.lengthMm, 0.5)
    }

    @Test
    fun `the ECP compression lap is refused, not filled from the tension rule`() {
        val lap = com.civileg.app.domain.calculations.column.ColumnLap.design(
            code = DesignCode.ECP,
            branch = com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION,
            barDiameterMm = 20.0, fyMpa = 400.0, fcuMpa = 30.0, ldMm = 800.0
        )
        assertFalse("a compression lap is not reported for ECP", lap.assessed)
        assertEquals(0.0, lap.lengthMm, 0.0)
        assertTrue(lap.notAssessedReason.contains("ECP 203-2025"))
    }
}
