package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.*
import com.civileg.app.viewmodel.steelMemberPdfStatus
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 1.1 stops at 100 mm. A form input above that reaches a refused result carrying the reason, never an exception.
 * Nothing is computed for a refused member, so the capacities are not numbers to compare.
 */
class EcpPlateAboveTableTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val inputs = SteelInputs(axialLoad = 300.0, moment = 40.0, shear = 20.0, unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.ST37)

    private fun section(tf: Double, grade: SteelGrade) =
        SteelSectionType.ISection(h = 600.0, bf = 300.0, tf = tf, tw = 12.0, grade = grade, customName = "plate test")

    @Test
    fun `a 120 mm flange under ECP returns a refused member with the reason, no exception`() {
        val r = engine.calculateSteelMember(section(120.0, SteelGrade.ST37), SteelMemberType.COLUMN, inputs.copy(grade = SteelGrade.ST37), DesignCode.ECP)
        assertNotNull(r.refusal)
        assertTrue(r.refusal!!, r.refusal!!.contains("1.1"))
        assertTrue(r.warningsEn.single().contains("above the 100 mm that ECP 205 LRFD Table 1.1 prints"))
        assertFalse(r.isSafe)
        assertNull(r.connectionDesign)
        assertTrue(steelMemberPdfStatus(r).startsWith("NOT DESIGNED"))
    }

    @Test
    fun `exactly 100 mm is still the last printed band and is designed`() {
        val r = engine.calculateSteelMember(section(100.0, SteelGrade.ST37), SteelMemberType.COLUMN, inputs, DesignCode.ECP)
        assertNull(r.refusal)
    }

    @Test
    fun `a grade ECP does not list keeps its own yield at 120 mm and is not refused`() {
        val r = engine.calculateSteelMember(section(120.0, SteelGrade.A992), SteelMemberType.COLUMN, inputs.copy(grade = SteelGrade.A992), DesignCode.ECP)
        assertNull(r.refusal)
    }

    @Test
    fun `a weld on a 120 mm St 37 plate under ECP returns a refused connection, no exception`() {
        val weld = ConnectionType.Welded(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX)
        val r = SteelConnectionDesign().designConnection(weld, 100.0, 120.0, SteelGrade.ST37)
        assertFalse(r.isSafe)
        assertEquals(0.0, r.capacity, 0.0)
        // The refusal carries its reason as the warning and its twin, and codeNotes stays empty: a refusal cites
        // nothing. This assertion used to read `r.codeNotes.single()`, which asserted the earlier contract where the
        // English refusal sentence was parked in codeNotes (and the Arabic one on the member path). On the refusal
        // that changed, that read threw NoSuchElementException and this test stopped before its other lines.
        assertTrue(r.warnings.single().contains("1.1"))
        assertTrue(r.warningsEn.single().contains("above the 100 mm that ECP 205 LRFD Table 1.1 prints"))
        assertTrue(r.codeNotes.isEmpty())
        // the AISC call is not a Table 1.1 call and still returns a value for the same plate
        assertTrue(AISCSteelDesignEngine().designConnection(weld, 100.0, 120.0, SteelGrade.ST37).capacity > 0.0)
    }
}
