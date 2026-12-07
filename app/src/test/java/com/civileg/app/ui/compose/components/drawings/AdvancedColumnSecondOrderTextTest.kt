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
 *
 * The other half is that a row does not disappear. An ECP column below the Table 6-7 short limit has no added
 * moment, and the row says so; a reader cannot tell "not applicable" from "not computed" if the row is absent.
 */
class AdvancedColumnSecondOrderTextTest {

    private fun ecp(
        slender: Boolean = true,
        deflection: Double? = 12.5,
        madd: Double? = 40.0,
        mx: Double? = 112.4,
        my: Double? = 98.0
    ) = secondOrderStatusRow(
        code = DesignCode.ECP, slender = slender, delta = null, ok = true, stable = true,
        deflectionMm = deflection, addedMoment = madd, designMomentX = mx, designMomentY = my
    )

    private fun factor(code: DesignCode, delta: Double?, ok: Boolean = true, stable: Boolean = true) =
        secondOrderStatusRow(
            code = code, slender = false, delta = delta, ok = ok, stable = stable,
            deflectionMm = null, addedMoment = null, designMomentX = null, designMomentY = null
        )

    @Test
    fun theEcpRowStatesTheAdditionalMomentMethodAndNotAFactor() {
        val row = ecp()
        assertNotNull(row)
        assertEquals("Second-order moment (6-4-5-2)", row!!.label)
        assertTrue("it names the added moment: ${row.value}", row.value.contains("Madd = Pu x delta"))
        assertTrue("it names the deflection clause: ${row.value}", row.value.contains("6-37a/b"))
        assertTrue("it names the added-moment clause: ${row.value}", row.value.contains("6-36"))
        assertTrue("it names the design moment clause: ${row.value}", row.value.contains("6-38"))
        assertTrue("it says what carries the effect: ${row.value}", row.value.contains("not as a magnification factor"))
        assertFalse("no SBC factor clause on the ECP row: ${row.value}", row.value.contains("6.6.4.5"))
        assertFalse("no SBC formula on the ECP row: ${row.value}", row.value.contains("delta x M2"))
        assertTrue("both languages: ${row.value}", row.value.contains("العزمة الإضافية"))
    }

    @Test
    fun theEcpRowNeverDisappears() {
        // Slender with everything published, slender with nothing published, and short: all three print a row.
        assertNotNull("slender", ecp())
        assertNotNull("slender, nothing published", ecp(deflection = null, madd = null, mx = null, my = null))
        assertNotNull("short", ecp(slender = false, deflection = null, madd = null, mx = 50.0, my = 0.0))
    }

    @Test
    fun aShortColumnSaysTheMethodDoesNotApplyAndWhy() {
        val row = ecp(slender = false, deflection = null, madd = null, mx = 50.0, my = 0.0)!!
        assertTrue("it says it does not apply: ${row.value}", row.value.contains("Does not apply"))
        assertTrue("it names the short limit: ${row.value}", row.value.contains("Table 6-7"))
        assertTrue("it says what the design moment is: ${row.value}", row.value.contains("first-order"))
        assertTrue("both languages: ${row.value}", row.value.contains("لا يُطبق"))
        assertFalse("no added moment claimed: ${row.value}", row.value.contains("Madd = Pu x delta"))
    }

    @Test
    fun aRunThatPublishedNothingSaysSoRatherThanPrintingZero() {
        val row = ecp(deflection = null, madd = null, mx = null, my = null)!!
        assertTrue("it says the value was not published: ${row.value}", row.value.contains("not published"))
        assertFalse("it does not print a zero: ${row.value}", row.value.contains("0.0"))
    }

    @Test
    fun sbcAndAciUseTheFactorWordingAndNeverTheEcpOne() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val row = factor(code, 1.2)
            assertNotNull("$code prints its factor", row)
            assertEquals("Second-order moment (6.2.6)", row!!.label)
            assertTrue("$code states the 1.4 limit: ${row.value}", row.value.contains("1.4"))
            assertFalse("$code must not borrow the ECP clause: ${row.value}", row.value.contains("6-4-5-2"))
            assertFalse("$code must not borrow the ECP method: ${row.value}", row.value.contains("Madd"))
        }
    }

    @Test
    fun sbcWithNoFactorAndAStableDesignPrintsNothing() {
        assertNull(factor(DesignCode.SBC, null))
        assertNull(factor(DesignCode.ACI, null))
    }

    @Test
    fun sbcUnstablePrintsTheStopLine() {
        val row = factor(DesignCode.SBC, null, stable = false)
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
            assertTrue("$code keeps the factor formula: $label", label.contains("delta x M2"))
            assertFalse("$code must not name 6-38: $label", label.contains("6-38"))
        }
    }

    @Test
    fun theEcpValueRowsCarryTheNumbersAndOnlyOnASlenderColumn() {
        val rows = ecpSecondOrderValueRows(slender = true, deflectionMm = 12.5, addedMoment = 40.0)
        assertEquals(2, rows.size)
        assertEquals("Deflection delta (6-37a/b)", rows[0].label)
        assertEquals("12.5 mm", rows[0].value)
        assertEquals("Added moment Madd = Pu x delta (6-36)", rows[1].label)
        assertEquals("40.0 kN.m", rows[1].value)
        assertTrue("short column: no rows", ecpSecondOrderValueRows(false, 12.5, 40.0).isEmpty())
        assertTrue("nothing published: no rows", ecpSecondOrderValueRows(true, null, null).isEmpty())
    }

    @Test
    fun theSheetNoteCarriesTheSameNumbersInEnglishOnly() {
        val note = secondOrderSheetNote(slender = true, addedMoment = 40.0, deflectionMm = 12.5, designMomentX = 112.4, designMomentY = 98.0)
        assertTrue("Madd: $note", note.contains("40.0"))
        assertTrue("delta: $note", note.contains("12.5"))
        assertTrue("design moments: $note", note.contains("112.4") && note.contains("98.0"))
        assertTrue("the clauses: $note", note.contains("6-37a/b") && note.contains("6-38"))
        assertFalse("English only on the sheet: $note", note.contains("العزمة"))
    }

    @Test
    fun aShortColumnSheetSaysTheAnswerIsZeroByTheLimitAndNotThatNothingWasChecked() {
        val note = secondOrderSheetNote(slender = false, addedMoment = null, deflectionMm = null, designMomentX = 50.0, designMomentY = 0.0)
        assertTrue("it says there is none: $note", note.contains("none"))
        assertTrue("it names the limit: $note", note.contains("Table 6-7"))
        assertTrue("it says the design moment is first-order: $note", note.contains("first-order"))
        assertFalse("it must not read as not assessed: $note", note.contains("not assessed"))
        assertFalse("it must not read as not checked: $note", note.contains("not checked"))
        assertFalse("no added moment claimed: $note", note.contains("Madd = Pu x delta ="))
    }

    @Test
    fun aRunThatPublishedNothingSaysSoOnTheSheetToo() {
        val note = secondOrderSheetNote(slender = true, addedMoment = null, deflectionMm = null, designMomentX = null, designMomentY = null)
        assertTrue("it says nothing was published: $note", note.contains("published no added moment"))
    }
}
