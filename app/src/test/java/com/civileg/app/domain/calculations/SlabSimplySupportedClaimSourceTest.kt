package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The simply-supported claim has one source: the engine's result.
 *
 * The sheet used to carry its own copy of the sentence ("bottom mesh of a simply supported slab only ..."),
 * written in the view model, while the engine's analysis was described in the engine. Two copies of one claim
 * drift, and the copy a client reads is then not the copy the code decided. The engine now appends the claim to
 * the result's warning pair, and the sheet reads the pair it already printed.
 */
class SlabSimplySupportedClaimSourceTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode) = engine.designSlab(
        lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 300.0, preferredDiameter = 16,
        code = code, type = CalculatorEngine.SlabType.SOLID, columnSize = 500.0
    )

    @Test fun solidSlabCarriesTheClaimAsTheLastWarningPair() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC)) {
            val res = slab(code)
            assertEquals("$code: the Arabic claim must close the warnings", CalculatorEngine.SIMPLY_SUPPORTED_CLAIM_AR, res.warnings.last())
            val en = res.warningsEn
            assertEquals("$code: the English twin must close the pair list", CalculatorEngine.SIMPLY_SUPPORTED_CLAIM_EN, en!!.last())
            assertEquals("$code: warnings and warningsEn must stay index-parallel", res.warnings.size, en.size)
        }
    }

    @Test fun theClaimIsExportedToTheSheetInEnglish() {
        val res = slab(DesignCode.ECP)
        val onSheet = exportWarnings(res.warnings, res.warningsEn)
        assertTrue("the sheet must print the claim", onSheet.contains(CalculatorEngine.SIMPLY_SUPPORTED_CLAIM_EN))
        assertEquals("every warning must reach the sheet", res.warnings.size, onSheet.size)
    }
}
