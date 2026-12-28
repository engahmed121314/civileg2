package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 and ACI 318 6.2.5 give 22 to a column NOT braced against sidesway and 34 + 12(M1/M2), capped at 40, to a
 * braced one. The columns page takes one moment per axis and no M1/M2, so it cannot form the ratio and checks every
 * non-ECP column against 22. For a braced column that is the conservative end of the criterion rather than the
 * criterion, and a limit is never applied without being printed: these tests pin the sentence that says so, and pin
 * that it does not appear where 22 is the code's own value.
 *
 * The frames page forms the ratio from the member's own end moments (SbcSlenderness); this page cannot, and the note
 * says that too rather than leaving a reader to wonder whether 22 was the code's answer or the app's.
 */
class ColumnBracedSlendernessQualifierTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val qualifier = "Slenderness limit applied: 22"

    private fun design(code: DesignCode, bracing: ColumnBracing?) = engine.designColumn(
        width = 300.0, depth = 300.0, pu = 400.0, mx = 20.0, my = 0.0, fcu = 25.0, fy = 420.0,
        code = code, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false, bracing = bracing
    )

    @Test
    fun `a braced SBC column says which limit was applied and why it is not the braced form`() {
        val notes = design(DesignCode.SBC, ColumnBracing.Braced).codeNotes.toString()
        assertTrue(notes, notes.contains(qualifier))
        assertTrue(notes, notes.contains("34 + 12(M1/M2)"))
        assertTrue(notes, notes.contains("conservative end"))
    }

    @Test
    fun `a braced ACI column carries the same sentence`() {
        val notes = design(DesignCode.ACI, ColumnBracing.Braced).codeNotes.toString()
        assertTrue(notes, notes.contains(qualifier))
    }

    @Test
    fun `an unbraced column does not carry it, because 22 is the code's own value there`() {
        val notes = design(DesignCode.SBC, ColumnBracing.Unbraced).codeNotes.toString()
        assertFalse(notes, notes.contains(qualifier))
    }

    @Test
    fun `an ECP column does not carry it, because its limit comes from Table 6-7`() {
        val notes = design(DesignCode.ECP, ColumnBracing.Braced).codeNotes.toString()
        assertFalse(notes, notes.contains(qualifier))
    }
}
