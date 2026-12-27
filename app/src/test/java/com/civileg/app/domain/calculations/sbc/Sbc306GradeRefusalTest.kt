// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelInputs
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.domain.entities.SteelSectionType
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 306 prints no grade table: 1.3.1.1 permits steel conforming to the ASTM specifications it lists, and the print
 * carries neither that list nor a grade table, so no strength is printed for any grade in this code. The engine holds
 * one for the ASTM grades it carries; St 37, St 44 and St 52 are ECP 205 grades, so the member is refused with the
 * reason instead of being read at an ECP yield inside an AISC-form check. 12.1.2.1 caps the minimum yield stress at
 * 345, 380 or 450 MPa by seismic-force-resisting system, and the refusal names that ceiling because it is the criterion
 * the code does print.
 */
class Sbc306GradeRefusalTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun section(grade: SteelGrade) = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1, grade = grade, customName = "IPE 300"
    )

    private fun inputs(grade: SteelGrade) = SteelInputs(
        axialLoad = 300.0,
        moment = 40.0,
        shear = 20.0,
        unbracedLength = 3000.0,
        length = 3000.0,
        grade = grade
    )

    @Test
    fun `every ECP 205 grade is refused under SBC 306 with the reason`() {
        for (grade in listOf(SteelGrade.ST37, SteelGrade.ST44, SteelGrade.ST52)) {
            val r = engine.calculateSteelMember(section(grade), SteelMemberType.COLUMN, inputs(grade), DesignCode.SBC)
            assertNotNull("$grade must be refused under SBC 306", r.refusal)
            assertTrue("the reason must name the ASTM route", r.refusal!!.contains("ASTM"))
            assertTrue("$grade: no axial capacity is reported", r.axialCapacity == 0.0)
            assertTrue("$grade: no flexural capacity is reported", r.flexuralCapacity == 0.0)
        }
    }

    @Test
    fun `an ASTM grade still designs under SBC 306`() {
        val r = engine.calculateSteelMember(
            section(SteelGrade.A36), SteelMemberType.COLUMN, inputs(SteelGrade.A36), DesignCode.SBC
        )
        assertNull("A36 is named through the ASTM route and must design", r.refusal)
        assertTrue("A36 axial capacity must be > 0", r.axialCapacity > 0.0)
        assertTrue("A36 flexural capacity must be > 0", r.flexuralCapacity > 0.0)
    }

    @Test
    fun `the engine itself refuses an ECP grade at the point it would read its strength`() {
        val thrown = try {
            SBCSteelDesignEngine().designBeam(section(SteelGrade.ST37), SteelGrade.ST37, 10.0, 5.0, 0.0, 3000.0, 3000.0)
            null
        } catch (e: IllegalArgumentException) {
            e.message
        }
        assertNotNull("a direct engine call must not read an ECP yield", thrown)
        assertTrue("the message must name the ASTM route", thrown!!.contains("ASTM"))
    }
}
