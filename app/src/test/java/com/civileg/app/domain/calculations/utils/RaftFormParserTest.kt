// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFormParser.ColumnText
import com.civileg.app.domain.calculations.utils.RaftFormParser.Form
import com.civileg.app.domain.calculations.utils.RaftFormParser.Parsed
import com.civileg.app.domain.calculations.utils.RaftFormParser.Problem
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RaftFormParserTest {
    private val col = ColumnText("1000", "1500", "400", "400", "1200", "800")
    private val form = Form("6000", "3000", "600", "150", "25", "360", "", "", "", DesignCode.ECP, listOf(col, col.copy(x = "5000")))

    @Test fun validFormParsesAndBlankCoverMeansCodeMinimum() {
        val ok = RaftFormParser.parse(form) as Parsed.Ok
        assertEquals(6000.0, ok.input.raftWidthMm, 0.0)
        assertEquals(2, ok.input.columns.size)
        assertEquals(null, ok.input.coverMm)
    }

    @Test fun blankOrBadFieldsAreRejectedNotDefaulted() {
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(raftB = "")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(fcu = "abc")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(thickness = "0")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(cover = "-5")))
        assertEquals(Parsed.Rejected(Problem.COLUMNS), RaftFormParser.parse(form.copy(columns = listOf(col.copy(ps = "")))))
        assertEquals(Parsed.Rejected(Problem.COLUMNS), RaftFormParser.parse(form.copy(columns = emptyList())))
    }

    @Test fun everyEditChangesTheSignatureSoTheShownResultIsDropped() {
        val base = RaftFormParser.signature(form)
        val edits = listOf(
            form.copy(raftB = "6001"), form.copy(raftL = "3001"), form.copy(thickness = "601"), form.copy(soil = "151"),
            form.copy(fcu = "26"), form.copy(fy = "361"), form.copy(cover = "60"), form.copy(esoil = "20"), form.copy(subgrade = "20000"), form.copy(code = DesignCode.ACI),
            form.copy(columns = listOf(col.copy(x = "1001"), col.copy(x = "5000"))),
            form.copy(columns = listOf(col.copy(pu = "1201"), col.copy(x = "5000"))),
            form.copy(columns = listOf(col, col.copy(x = "5000"), col.copy(x = "3000")))
        )
        edits.forEach { assertNotEquals(base, RaftFormParser.signature(it)) }
        assertTrue(base == RaftFormParser.signature(form.copy()))
    }

    @Test fun esoilAndSubgradeAreOptionalButRejectedWhenEnteredWrong() {
        val ok = RaftFormParser.parse(form.copy(esoil = "20", subgrade = "20000")) as Parsed.Ok
        assertEquals(20.0, ok.input.esoilMpa!!, 1e-9)
        assertEquals(20000.0, ok.input.subgradeKnM3!!, 1e-9)
        val blank = RaftFormParser.parse(form) as Parsed.Ok
        assertTrue(blank.input.esoilMpa == null && blank.input.subgradeKnM3 == null)
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(esoil = "abc")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), RaftFormParser.parse(form.copy(subgrade = "-5")))
    }
}
