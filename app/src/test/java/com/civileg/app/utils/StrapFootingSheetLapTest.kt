package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap sheet's lap lengths come from the strengths the design record carries.
 *
 * The sheet used to take them from the view model's own fields whenever the record carried none, so a lap on a signed
 * drawing could be computed from a number no design produced. The record is the only source now, and a record that
 * carries none prints that it forms no splice rather than leaving a bar over the stock unsplit and silent.
 *
 * The strap runs 13 m between the column centres, so its bars (13 m less two covers) are longer than the 12 m stock and
 * a lap has to be formed either way.
 */
class StrapFootingSheetLapTest {

    private fun sheet(fyMpa: Double, fcuMpa: Double): String =
        DxfExporter().renderToString(
            ElementDxfDrawings.strapFootingSheet(
                "STRAP FOOTING", 13000.0,
                400.0, 400.0, 400.0, 400.0,
                ElementDxfDrawings.StrapPad(2000.0, 2000.0, 500.0, 20, 16.0, 150.0),
                ElementDxfDrawings.StrapPad(2000.0, 2000.0, 500.0, 20, 16.0, 150.0),
                400.0, 700.0, 75.0,
                4, 20.0, 4, 20.0, 8.0, 200.0,
                fyMpa = fyMpa, fcuMpa = fcuMpa, code = "ECP"
            )
        )

    @Test
    fun theRecordsOwnStrengthsSplitTheBars() {
        val s = sheet(fyMpa = 400.0, fcuMpa = 30.0)
        assertTrue("the sheet split no bar over the 12 m stock", s.contains("LAP x"))
        assertFalse("a record with strengths printed the no-strength sentence", s.contains("LAP NOT COMPUTED"))
    }

    @Test
    fun aRecordWithNoStrengthSaysNoLapIsComputed() {
        val s = sheet(fyMpa = 0.0, fcuMpa = 0.0)
        assertTrue("the sheet left a bar over the stock unsplit and said nothing", s.contains("LAP NOT COMPUTED"))
        assertFalse("the sheet split a bar with no strength on the record", s.contains("LAP x"))
    }
}
