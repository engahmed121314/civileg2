package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cantilever's required-deflection warning is asserted whole, on the path that prints it.
 *
 * SBCCantileverSlab has no SlabType; the advanced page reaches it through SBCAdvancedSlab.designCantileverKind. That
 * call was read and never driven, so the cantilever's sentence was covered at the builder only. This test drives the
 * entry point the page calls and compares the exact warning the notes card renders.
 */
class SBCCantileverDeflectionWarningPathTest {

    private fun thinCantilever(): AdvancedSlabResult = SBCAdvancedSlab().designCantileverKind(
        120.0, 1.5, 3.0, 1.2, 25.0, 420.0, 4.0, 2.0, LoadCombination.DEAD_LIVE,
        SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    )

    @Test
    fun `the Arabic warning the screen prints names the owner clause then the calculation clause`() {
        // h = 120 mm against Table 7.3.1.1's cantilever 1500/10 x (0.4 + 420/700) = 150 mm.
        val r = thinCantilever()
        assertTrue("the warning did not reach the result: ${r.warnings}", r.warnings.contains("Table 7.3.1.1 cantilever l/10 x (0.4 + fy/700): h 120 مم أقل من 150 مم، فحساب الترخيم للمنشأ SBC 304 7.3.2، وفق SBC 304 24.2، مطلوب وغير منفَّذ هنا"))
    }

    @Test
    fun `the English twin of the same warning carries both clauses`() {
        val r = thinCantilever()
        assertTrue("the English twin did not reach the result: ${r.warningsEn}", r.warningsEn?.contains("Table 7.3.1.1 cantilever l/10 x (0.4 + fy/700): h = 120 mm < 150 mm, so the calculated deflection of SBC 304 7.3.2, per SBC 304 24.2, is required and is not implemented here") == true)
    }
}
