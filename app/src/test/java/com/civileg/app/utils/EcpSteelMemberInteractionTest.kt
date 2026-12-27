// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelInputs
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.domain.entities.SteelSectionType
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel member page's ECP path, through CalculatorEngine.calculateSteelMember, which is what
 * SteelViewModel calls.
 *
 * A member carrying axial force and moment together is judged by the AISC H1 interaction on the moment
 * the page already prints. Judged instead by the larger of the two independent ratios, an IPE 300 column
 * at 500 kN and 100 kN.m reads 0.87 and safe, while H1-1a gives 1.50 and refuses it.
 */
class EcpSteelMemberInteractionTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private val ipe300 = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1,
        grade = SteelGrade.ST37, customName = "IPE 300"
    )

    private val columnInputs = SteelInputs(
        axialLoad = 500.0,
        moment = 100.0,
        shear = 20.0,
        unbracedLength = 3000.0,
        length = 3000.0,
        grade = SteelGrade.ST37
    )

    @Test
    fun `a column carrying axial force and moment is judged by the interaction equation`() {
        val r = engine.calculateSteelMember(ipe300, SteelMemberType.COLUMN, columnInputs, DesignCode.ECP)

        val axialRatio = 500.0 / r.axialCapacity
        val flexuralRatio = 100.0 / r.flexuralCapacity
        assertTrue(
            "both independent ratios must pass, or the case proves nothing: axial $axialRatio, flexure $flexuralRatio",
            axialRatio < 1.0 && flexuralRatio < 1.0
        )

        assertTrue(
            "the interaction must refuse this member; utilization was ${r.utilizationRatio}",
            r.utilizationRatio > 1.0
        )
        assertFalse("the member must not be reported safe", r.isSafe)
        assertTrue(
            "the unsafe verdict must carry the interaction warning, not a silent number",
            r.warningsEn.any { it.contains("Interaction equation") }
        )
    }

    @Test
    fun `a member with no axial force is still judged by its moment alone`() {
        val r = engine.calculateSteelMember(
            ipe300, SteelMemberType.BEAM, columnInputs.copy(axialLoad = 0.0), DesignCode.ECP
        )
        assertEquals(
            "with no axial force the utilization is the moment ratio",
            100.0 / r.flexuralCapacity, r.utilizationRatio, 1e-9
        )
    }
}
