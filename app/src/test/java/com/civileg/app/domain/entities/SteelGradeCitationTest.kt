// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The ECP grades cite the clause whose table prints them, and nothing about their strengths moved.
 *
 * ECP 205 §1.3.3 prints the minimum yield and ultimate strength of St 37, St 44 and St 52 in two thickness
 * bands; the numbers in [SteelGrade] are the thin-band ones read as though a t/cm2 were 100 MPa, which is not
 * the conversion EcpSteelStrength uses. They are deliberately left as they were: moving them moves a
 * resistance, and the thickness band is not an input yet. This test is the record of that decision - the
 * citation changes, the numbers do not - so a later row that does change them has to change this pin and say
 * so.
 */
class SteelGradeCitationTest {

    private val ecpGrades = listOf(SteelGrade.ST37, SteelGrade.ST44, SteelGrade.ST52)

    @Test
    fun `the ECP grades cite the clause the table is printed in`() {
        for (grade in ecpGrades) {
            assertEquals(
                "${grade.name} must cite the clause that prints the table, not a section number it is not in",
                "ECP 205 §1.3.3",
                grade.codeReference
            )
        }
    }

    @Test
    fun `the strengths are unchanged by the citation`() {
        assertEquals(listOf(240.0, 360.0), listOf(SteelGrade.ST37.fy, SteelGrade.ST37.fu))
        assertEquals(listOf(280.0, 440.0), listOf(SteelGrade.ST44.fy, SteelGrade.ST44.fu))
        assertEquals(listOf(360.0, 520.0), listOf(SteelGrade.ST52.fy, SteelGrade.ST52.fu))
    }
}
