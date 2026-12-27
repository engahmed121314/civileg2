// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 clause 2-2-5-1 and Tables 2-7 and 2-8: a rib given an fy that is not one of the listed bar
 * grades is refused at input, before any limit is computed. 300 N/mm2 lies in the unlisted band
 * between the plain 240 grade and the lowest ribbed grade, 350; 750 N/mm2 is above the highest
 * listed grade and above every concrete grade in Table 2-13, the concrete-grade table.
 *
 * These tests assert the refusal and its clause, not a design value.
 */
class ECPHordiFyGateTest {

    private fun design(fy: Double) =
        ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = fy, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 50.0, span = 4000.0,
            designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )

    @Test
    fun `fy in the unlisted band between 240 and 350 is refused`() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(300.0) }
        assertTrue(e.message!!.contains("2-2-5-1"))
    }

    @Test
    fun `fy above the highest listed grade is refused`() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(750.0) }
        assertTrue(e.message!!.contains("700"))
    }

    @Test
    fun `a listed ribbed grade still designs`() {
        val r = design(420.0)
        assertTrue(r.requiredReinforcement > 0.0)
    }
}
