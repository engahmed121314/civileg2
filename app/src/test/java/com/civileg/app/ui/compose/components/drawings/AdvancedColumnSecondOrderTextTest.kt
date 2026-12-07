package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second-order row is per code, and this is the test that keeps one code's wording off another code's number.
 *
 * A per-code branch that falls through prints a true number under a false formula, which is the failure this page
 * already had once: SBC's "Design moment X = delta x M2" sitting over an ECP design moment that came from the
 * largest-of-four of 6-38. So every case here feeds one code and asserts the label it gets, in both directions.
 */
class AdvancedColumnSecondOrderTextTest {

    private fun ecp(deflection: Double? = 12.5, madd: Double? = 40.0, mx: Double? = 112.4, my: Double? = 98.0) =
        secondOrderStatusRow(
            code = DesignCode.ECP, delta = null, ok = true, stable = true,
            deflectionMm = deflection, addedMoment = madd, designMomentX = mx, designMomentY = my
        )

    private fun sbc(code: DesignCode, delta: Double?, ok: Boolean = true, stable: Boolean = true) =
        secondOrderStatusRow(
            code = code, delta = delta, ok = ok, stable = stable,
            deflectionMm = null, addedMoment = null, designMomentX = null, designMomentY = null
        )

    @Test
    fun theEcpRowStatesTheAdditionalMomentMethodAndNotAFactor() {
        val row = ecp()
        assertNotNull(row)
        assertEquals("Second-order moment (6-4-5-2)", row!!.label)
        assertTrue("it carries the added moment: ${row.value}", row.value.contains("Madd"))
        assertTrue("it names the deflection clause: ${row.value}", row.value.contains("6-37a/b"))
        assertTrue("it names the design moment clause: ${row.value}", row.value.contains("6-38"))
        assertTrue("it says what carries the effect: ${row.value}", row.value.contains("not by a magnification factor"))
        assertFalse("no SBC factor clause on the ECP row: ${row.value}", row.value.contains("6.6.4.5"))
        assertFalse("no SBC formula on the ECP row: ${row.value}", row.value.contains("delta x M2"))
        assertTrue("both languages: ${row.value}", row.value.contains("العزمة الإضافية"))
    }

    @Test
    fun theEcpRowPrintsNothingWhenAnyNumberWasNotPublished() {
        assertNull("no deflection", ecp(deflection = null))
        assertNull("no added moment", ecp(madd = null))
        assertNull("no design moment X", ecp(mx = null))
        assertNull("no design moment Y", ecp(my = null))
    }

    @Test
    fun sbcAndAciUseTheFactorWordingAndNeverTheEcpOne() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val row = sbc(code, 1.2)
            assertNotNull("$code prints its factor", row)
            assertEquals("Second-order moment (6.2.6)", row!!.label)
            assertTrue("$code states the 1.4 limit: ${row.value}", row.value.contains("1.4"))
            assertFalse("$code must not borrow the ECP clause: ${row.value}", row.value.contains("6-4-5-2"))
            assertFalse("$code must not borrow the ECP method: ${row.value}", row.value.contains("Madd"))
        }
    }

    @Test
    fun sbcWithNoFactorAndAStableDesignPrintsNothing() {
        assertNull(sbc(DesignCode.SBC, null))
        assertNull(sbc(DesignCode.ACI, null))
    }

    @Test
    fun sbcUnstablePrintsTheStopLine() {
        val row = sbc(DesignCode.SBC, null, stable = false)
        assertNotNull(row)
        assertEquals("Second-order moment (6.2.6)", row!!.label)
        assertTrue("it says the design stops: ${row.value}", row.value.contains("Design stops"))
    }

    @Test
    fun theDesignMomentLabelIsPerCodeAndPerState() {
        val ecpLabel = designMomentLabel(DesignCode.ECP, "X", additionalMoment = 90.0)
        assertTrue("ECP names 6-38: $ecpLabel", ecpLabel.contains("6-38"))
        assertTrue("ECP says largest of four: $ecpLabel", ecpLabel.contains("largest of four"))
        assertFalse("ECP must not carry the factor formula: $ecpLabel", ecpLabel.contains("delta x M2"))

        // A short ECP column was designed for the entered first-order moment: no 6-38, no factor formula.
        val shortLabel = designMomentLabel(DesignCode.ECP, "Y", additionalMoment = null)
        assertFalse("a short column must not be labelled 6-38: $shortLabel", shortLabel.contains("6-38"))
        assertFalse("a short column must not be labelled with a factor: $shortLabel", shortLabel.contains("delta x M2"))
        assertTrue("a short column is named first-order: $shortLabel", shortLabel.contains("first-order"))

        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val label = designMomentLabel(code, "Y", additionalMoment = null)
            assertTrue("$code keeps its formula: $label", label.contains("delta x M2"))
            assertFalse("$code must not borrow the ECP clause: $label", label.contains("6-38"))
        }
    }

    @Test
    fun theSheetLineIsTheSameStatementAndIsNullWhenTheNumbersAreMissing() {
        val note = secondOrderSheetNote(40.0, 12.5, 112.4, 98.0)
        assertNotNull(note)
        assertTrue("the sheet says what carries the effect: $note", note!!.contains("not by a magnification factor"))
        assertTrue("the sheet carries the added moment: $note", note.contains("Madd"))
        assertNull(secondOrderSheetNote(null, 12.5, 112.4, 98.0))
        assertNull(secondOrderSheetNote(40.0, null, 112.4, 98.0))
        assertNull(secondOrderSheetNote(40.0, 12.5, null, 98.0))
        assertNull(secondOrderSheetNote(40.0, 12.5, 112.4, null))
    }
}
