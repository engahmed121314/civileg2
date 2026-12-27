// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A result the validator has no branch for is not valid: it is unvalidated, and the report names the type.
 * Before this, validate() answered "consistent, no errors" for anything it did not recognise (today that is a footing result and
 * every steel member result).
 */
class CalculationValidatorUnrecognisedTest {
    @Test
    fun `an unrecognised result type is not valid and the report names it`() {
        val r = CalculationValidator.validate("not a calculation result")
        assertFalse(r.isConsistent)
        assertFalse(r.validated)
        assertTrue(r.warnings.single().display, r.warnings.single().display.contains("no validator exists for String"))
    }

    @Test
    fun `a refused steel member is reported invalid with the refusal as the error`() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val section = SteelSectionType.ISection(h = 600.0, bf = 300.0, tf = 120.0, tw = 12.0, grade = SteelGrade.ST37, customName = "thick")
        val res = engine.calculateSteelMember(section, SteelMemberType.COLUMN,
            SteelInputs(axialLoad = 300.0, moment = 40.0, shear = 20.0, unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.ST37), DesignCode.ECP)
        val r = CalculationValidator.validate(res)
        assertFalse(r.isConsistent)
        assertTrue(r.validated)
        // The finding is a Warn pair: display is the Arabic original, en is the export twin. Comparing the
        // English side to res.refusal (the Arabic original) asserts that the PDF prints Arabic.
        assertEquals(res.refusal, r.errors.single().display)
        assertEquals(res.warningsEn.single(), r.errors.single().en)
    }

    @Test
    fun `a steel member with no refusal is unvalidated, not valid`() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val section = SteelSectionType.ISection(h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1, grade = SteelGrade.ST37, customName = "IPE 300")
        val res = engine.calculateSteelMember(section, SteelMemberType.COLUMN,
            SteelInputs(axialLoad = 300.0, moment = 40.0, shear = 20.0, unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.ST37), DesignCode.ECP)
        val r = CalculationValidator.validate(res)
        assertFalse(r.validated)
        // The report is written for the engineer, not for a Kotlin reader: it says "steel member", not the type name.
        assertTrue(r.warnings.single().en.contains("steel member"))
    }
}
