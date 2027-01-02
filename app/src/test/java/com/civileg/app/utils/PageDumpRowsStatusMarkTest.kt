package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A row whose page prints a status mark beside it.
 *
 * The pile page's shear rows print three texts at one top: the value, the label, and the tick that says whether the
 * check passed (ShearCheckRow, PileFoundationScreen.kt:1319-1343). The row model counted that coordinate as three
 * texts, took it for a container's merged text and dropped it, so the reader could not see the row at all - the pile
 * input-change check reported "قص الثقب" as absent from both dumps while the page was printing it three times.
 *
 * The lines below are the page's own, from 05-after-input-change of run 52918326960.
 */
class PageDumpRowsStatusMarkTest {

    private val shearRows = """
        top=8310 left=80 0.05 / 1.30 MPa
        top=8310 left=310 قص الثقب
        top=8310 left=960 ✓
        top=8390 left=80 0.03 / 1.30 MPa
        top=8390 left=310 قص الاختراق بالخوازيق
        top=8390 left=960 ✓
        top=8460 left=80 0.03 / 0.72 MPa
        top=8460 left=310 قص الكمرة
        top=8460 left=960 ✓
    """.trimIndent()

    @Test
    fun aRowWithAStatusMarkReadsItsOwnValue() {
        assertEquals("0.05 / 1.30 MPa", PageDumpRows.rowValue(shearRows, "قص الثقب"))
        assertEquals("0.03 / 0.72 MPa", PageDumpRows.rowValue(shearRows, "قص الكمرة"))
        assertEquals("0.03 / 1.30 MPa", PageDumpRows.rowValue(shearRows, "قص الاختراق بالخوازيق"))
    }

    @Test
    fun aFailedRowReadsItsValueToo() {
        val failed = """
            top=8310 left=80 1.90 / 1.30 MPa
            top=8310 left=310 قص الثقب
            top=8310 left=960 ✗
        """.trimIndent()
        assertEquals("1.90 / 1.30 MPa", PageDumpRows.rowValue(failed, "قص الثقب"))
    }

    @Test
    fun aTwoTextRowStillReadsAsBefore() {
        // The shape every other page's rows have: label at the larger left, value to the left of it. No mark, no change.
        val twoText = """
            top=8490 left=80 2-leg 10 mm @ 200.0 mm
            top=8490 left=900 الكانات
        """.trimIndent()
        assertEquals("2-leg 10 mm @ 200.0 mm", PageDumpRows.rowValue(twoText, "الكانات"))
    }

    @Test
    fun aLabelThatIsNotOnThePageIsStillNull() {
        assertNull(PageDumpRows.rowValue(shearRows, "قص الكمرة للجدار"))
    }

    @Test
    fun aContainerCoordinateIsStillDropped() {
        // Twenty texts at one point is a container, not a row, and the mark rule must not let one in.
        val container = (1..20).joinToString("\n") { "top=8700 left=0 text$it" } +
            "\ntop=8700 left=960 ✓"
        assertNull(PageDumpRows.rowValue(container, "text7"))
    }
}
