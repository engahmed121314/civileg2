package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The confined-length detail and the development length reach the live column result.
 *
 * Hand numbers: a 300 x 600 SBC column over a 6600 mm clear height has lo = the greatest of the larger section side 600,
 * clear height / 6 = 1100 and 450 = 1100 mm (SBC 304-CR-18 18.7.5.1), the same value the bare field carried before this
 * row. The hoop spacing inside lo is 18.7.5.3's least of a quarter of the 300 mm side, six times the smallest
 * longitudinal bar and so at its 100 mm floor, and it depends on the bar this design selected, so it is asserted against
 * the one shared function both the shear design and the result read rather than against a number typed here. The spacing
 * beyond the confined length is 18.7.5.5's lesser of 6 db and 150 mm.
 */
class ColumnConfinementOnTheLiveResultTest {

    private fun design(code: DesignCode, seismic: Boolean) = CalculatorEngine(mockk(relaxed = true))
        .designColumn(
            width = 300.0, depth = 600.0, pu = 1000.0, fcu = 30.0, fy = 420.0,
            code = code, clearHeight = 6600.0, isSeismic = seismic
        )

    @Test
    fun `a seismic SBC column carries lo, the confined-length spacing, the count and the spacing beyond`() {
        val r = design(DesignCode.SBC, seismic = true)
        val c = requireNotNull(r.confinement) { "the confined-length detail is on the result" }
        val db = r.reinforcement.diameter.toDouble()
        val s0 = SBCColumn.hoopSpacingLimit(minOf(300.0, 600.0), db, null)
        assertEquals(1100.0, c.hingeZoneLengthMm, 1e-9)
        assertEquals(s0, c.hoopSpacingInHingeZoneMm, 1e-9)
        assertEquals(kotlin.math.ceil(1100.0 / s0).toInt(), c.hingeTieCount)
        assertEquals(minOf(6.0 * db, 150.0), c.hoopSpacingBeyondHingeZoneMm, 1e-9)
        assertNull(
            "the live column path counts no cross ties, so the detail leaves the count null rather than zero",
            c.crossTiesRequired
        )
    }

    @Test
    fun `a non-seismic column and a code this engine holds no value for carry no detail`() {
        assertNull("no confinement is designed without seismic detailing", design(DesignCode.SBC, seismic = false).confinement)
        assertNull("no ACI confined length is held", design(DesignCode.ACI, seismic = true).confinement)
    }

    @Test
    fun `the lap carries the development length it was formed from`() {
        val lap = requireNotNull(design(DesignCode.SBC, seismic = true).columnLap) { "the lap is on the result" }
        assertTrue("a development length is stamped: ${lap.ldMm}", lap.ldMm > 0.0)
        assertEquals(
            "a seismic SBC column's lap is the greater of 1.3 ld and 300 mm",
            maxOf(1.3 * lap.ldMm, 300.0), lap.lengthMm, 1e-6
        )
        assertTrue("the basis travels with the number: ${lap.ldBasis}", lap.ldBasis.isNotBlank())
        assertTrue("the note still states the development length: ${lap.note}", lap.note.contains("ld = "))
    }
}
