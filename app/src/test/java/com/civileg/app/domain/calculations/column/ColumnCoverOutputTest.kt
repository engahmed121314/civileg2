package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The card and the drawings print the cover the design used, and the table it came from. The engine constant is the
 * fallback for a code that has no rule here and for a saved result that predates the field, never the answer.
 */
class ColumnCoverOutputTest {

    @Test
    fun `the model reads the cover the result carries, with its table and row`() {
        val r = ColumnResult(
            code = DesignCode.ECP,
            coverMm = 60.0,
            coverTable = "Table 2-22",
            coverRow = "cycles of wetting and drying with chloride salts: 60 mm for reinforced concrete", fcu = 30.0, fy = 400.0
        )
        val m = ColumnOutputModel.from(r)
        assertEquals(60.0, m.coverMm, 0.0)
        assertEquals("Table 2-22", m.coverTable)
        assertEquals("cycles of wetting and drying with chloride salts: 60 mm for reinforced concrete", m.coverRow)
    }

    @Test
    fun `a result with no cover falls back to the engine constant and says no table`() {
        val sbc = ColumnOutputModel.from(ColumnResult(code = DesignCode.SBC, fcu = 30.0, fy = 400.0))
        assertEquals(50.0, sbc.coverMm, 0.0)
        assertNull(sbc.coverTable)

        val ecp = ColumnOutputModel.from(ColumnResult(code = DesignCode.ECP, fcu = 30.0, fy = 400.0))
        assertEquals(40.0, ecp.coverMm, 0.0)
        assertNull(ecp.coverRow)
    }

    @Test
    fun `a drawing reads the result cover before the constant`() {
        assertEquals(60.0, ColumnCover.of(ColumnResult(code = DesignCode.ECP, coverMm = 60.0, fcu = 30.0, fy = 400.0)), 0.0)
        assertEquals(40.0, ColumnCover.of(ColumnResult(code = DesignCode.ECP, fcu = 30.0, fy = 400.0)), 0.0)
        assertEquals(50.0, ColumnCover.of(ColumnResult(code = DesignCode.SBC, fcu = 30.0, fy = 400.0)), 0.0)
    }
}
