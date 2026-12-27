// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelInputs
import com.civileg.app.domain.entities.SteelMemberType
import com.civileg.app.domain.entities.SteelSectionType
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A deflection check the member page cannot run is not reported as one that ran.
 *
 * No service live load is an input on the steel member page. Before this, SBC turned that run into a
 * DeflectionCheckResult - 0.0 mm against the allowable - and the member report printed it as a passing
 * "Deflection Check" row, and the ACI engine back-solved a load out of the applied moment over a span of
 * Lb or a hardcoded 6000 mm. Both are numbers that look like a serviceability check and are not.
 */
class SteelMemberDeflectionNotRunTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private val ipe300 = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1,
        grade = SteelGrade.ST37, customName = "IPE 300"
    )

    private val inputs = SteelInputs(
        axialLoad = 300.0,
        moment = 40.0,
        shear = 20.0,
        unbracedLength = 3000.0,
        length = 3000.0,
        grade = SteelGrade.ST37
    )

    @Test
    fun `no code reports a deflection check for a member with no service load input`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.calculateSteelMember(ipe300, SteelMemberType.BEAM, inputs, code)
            assertNull(
                "$code must not carry a deflection check that ran against a load of zero",
                r.deflectionCheck
            )
        }
    }

    @Test
    fun `the ACI flexural member carries no deflection ratio derived from the moment`() {
        val r = AISCSteelDesignEngine().designFlexuralMember(
            section = ipe300,
            grade = SteelGrade.ST37,
            Mux = 100.0,
            Muy = 0.0,
            Vux = 20.0,
            Vuy = 0.0,
            Lb = 3000.0
        )
        // No service load and no span are inputs of this call, so no ratio can be computed. The old
        // back-solve gave 5.5 mm over a 3 m span, 0.65 of the allowable, from a load it invented.
        assertEquals("no service load is an input, so no ratio is computed", 0.0, r.deflectionRatio, 0.0)
    }
}
