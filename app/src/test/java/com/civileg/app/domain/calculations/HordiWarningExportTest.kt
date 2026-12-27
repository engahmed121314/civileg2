// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Positive side of the sheet-language guard for hordi ribs. The SBC rib warnings were Arabic with
 * embedded numbers, so the English twin has to carry the same numbers. A rib 80 mm wide is below the
 * 100 mm minimum of SBC 304-CR-2018 9.8.1.2, so it must warn. For ECP, an undeclared bar bond class
 * must warn that the result is an estimate.
 */
class HordiWarningExportTest {

    private fun assertExportsEnglish(res: SlabDesignResult, mustContain: String) {
        assertTrue("the worked case must warn at all, or this test proves nothing", res.warnings.isNotEmpty())
        assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)
        val exported = exportWarnings(res.warnings, res.warningsEn)
        assertEquals("the export keeps every warning", res.warnings.size, exported.size)
        assertTrue("expected the $mustContain warning in $exported", exported.any { it.contains(mustContain) })
        assertFalse(
            "no exported warning may carry Arabic characters: $exported",
            exported.any { w -> w.any { it.code in 0x0600..0x06FF } }
        )
        assertFalse("no direction marks in the English text: $exported", exported.any { w -> w.any { it.code in 0x2066..0x2069 } })
    }

    @Test
    fun sbcHordiExportsItsWarningsInEnglish() {
        val res = SBCHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 80.0, ribSpacing = 500.0, totalThickness = 300.0,
            toppingThickness = 60.0, span = 3000.0, designMoment = 0.0, designShear = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE, coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 12.0,
            barBondClass = BarBondClass.DEFORMED, supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertExportsEnglish(res, "9.8.1.2: rib width 80 mm < 100 mm (minimum)")
    }

    @Test
    fun ecpHordiExportsItsWarningsInEnglish() {
        val res = ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 120.0, ribSpacing = 500.0, totalThickness = 300.0,
            toppingThickness = 60.0, span = 3000.0, designMoment = 0.0, designShear = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE, coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 12.0,
            barBondClass = BarBondClass.UNKNOWN, supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertExportsEnglish(res, "Bar surface/bond class UNKNOWN")
    }
}
