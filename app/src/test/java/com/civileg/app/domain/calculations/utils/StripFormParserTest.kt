// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.StripFormParser.ColumnText
import com.civileg.app.domain.calculations.utils.StripFormParser.Form
import com.civileg.app.domain.calculations.utils.StripFormParser.Parsed
import com.civileg.app.domain.calculations.utils.StripFormParser.Problem
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StripFormParserTest {
    private val col = ColumnText("1000", "400", "400", "840", "600")
    private val form = Form("6000", "1000", "700", "250", "30", "400", "", DesignCode.ACI, "", "", "", listOf(col, col.copy(x = "5000")))

    @Test fun validFormParsesBlankCoverIsCodeMinimumBlankWallIsNoWall() {
        val ok = StripFormParser.parse(form) as Parsed.Ok
        assertEquals(6000.0, ok.input.lengthMm, 0.0)
        assertEquals(2, ok.input.columns.size)
        assertNull(ok.input.coverMm)
        assertNull(ok.input.wall)
    }

    @Test fun wallMustBeCompleteOrAllBlank() {
        val ok = StripFormParser.parse(form.copy(wallThickness = "300", wallPu = "210", wallPs = "150")) as Parsed.Ok
        assertNotNull(ok.input.wall)
        assertEquals(Parsed.Rejected(Problem.WALL), StripFormParser.parse(form.copy(wallThickness = "300")))
        assertEquals(Parsed.Rejected(Problem.WALL), StripFormParser.parse(form.copy(wallThickness = "300", wallPu = "x", wallPs = "150")))
    }

    @Test fun soilModuliAreOptionalButNeverDefaultedOrGuessed() {
        val blank = StripFormParser.parse(form) as Parsed.Ok
        assertNull(blank.input.esoilMpa); assertNull(blank.input.subgradeKnM3)
        val ok = StripFormParser.parse(form.copy(esoil = "20", kSubgrade = "20000")) as Parsed.Ok
        assertEquals(20.0, ok.input.esoilMpa!!, 0.0); assertEquals(20000.0, ok.input.subgradeKnM3!!, 0.0)
        assertEquals(Parsed.Rejected(Problem.FIELDS), StripFormParser.parse(form.copy(esoil = "abc")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), StripFormParser.parse(form.copy(kSubgrade = "-1")))
        assertNotEquals(StripFormParser.signature(form), StripFormParser.signature(form.copy(esoil = "20")))
        assertNotEquals(StripFormParser.signature(form), StripFormParser.signature(form.copy(kSubgrade = "20000")))
    }

    @Test fun blankOrBadFieldsAreRejectedNotDefaulted() {
        assertEquals(Parsed.Rejected(Problem.FIELDS), StripFormParser.parse(form.copy(width = "")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), StripFormParser.parse(form.copy(fcu = "abc")))
        assertEquals(Parsed.Rejected(Problem.FIELDS), StripFormParser.parse(form.copy(cover = "-5")))
        assertEquals(Parsed.Rejected(Problem.COLUMNS), StripFormParser.parse(form.copy(columns = listOf(col.copy(ps = "")))))
        assertEquals(Parsed.Rejected(Problem.NO_LOAD), StripFormParser.parse(form.copy(columns = emptyList())))
    }

    @Test fun everyEditChangesTheSignatureSoTheShownResultIsDropped() {
        val base = StripFormParser.signature(form)
        val edits = listOf(
            form.copy(length = "6001"), form.copy(width = "1001"), form.copy(thickness = "701"), form.copy(soil = "251"),
            form.copy(fcu = "31"), form.copy(fy = "401"), form.copy(cover = "60"), form.copy(code = DesignCode.SBC),
            form.copy(wallThickness = "300"), form.copy(wallPu = "1"), form.copy(wallPs = "1"),
            form.copy(columns = listOf(col.copy(x = "1001"), col.copy(x = "5000"))),
            form.copy(columns = listOf(col.copy(pu = "841"), col.copy(x = "5000"))),
            form.copy(columns = listOf(col, col.copy(x = "5000"), col.copy(x = "3000")))
        )
        edits.forEach { assertNotEquals(base, StripFormParser.signature(it)) }
        assertTrue(base == StripFormParser.signature(form.copy()))
    }

    @Test fun editedInputsGiveADifferentDesign() {
        val a = (StripFormParser.parse(form) as Parsed.Ok).input
        val b = (StripFormParser.parse(form.copy(columns = listOf(col.copy(pu = "1680", ps = "1200"), col.copy(x = "5000")))) as Parsed.Ok).input
        val ra = StripFootingEngine.design(a)
        val rb = StripFootingEngine.design(b)
        assertNotEquals(ra.serviceEndPressuresKpa[0], rb.serviceEndPressuresKpa[0], 1e-9)
        assertNotEquals(ra.steelWeightKg, rb.steelWeightKg, 1e-9)
    }
}
