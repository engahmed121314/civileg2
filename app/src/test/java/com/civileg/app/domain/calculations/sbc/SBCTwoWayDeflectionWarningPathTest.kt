package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two-way serviceability warning is asserted whole, on the path that prints it.
 *
 * SBCTwoWaySlab was in the harness and its warning site was never exercised: the two-way case was covered at the
 * builder and not at the path, which is the same gap the one-way case had until it caught a missing clause. This test
 * drives SBCAdvancedSlab.designSlab with a TwoWay slab, the call the advanced design screen makes, and compares the
 * exact warning the notes card would render.
 */
class SBCTwoWayDeflectionWarningPathTest {

    private fun twoWay(): AdvancedSlabResult {
        val sup = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
        return SBCAdvancedSlab().designSlab(
            SlabType.TwoWay(200.0, 5.0, 6.0, sup),
            25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE,
            SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15
        )
    }

    @Test
    fun `the Arabic serviceability warning the screen prints is the whole sentence`() {
        val r = twoWay()
        assertTrue("the warning did not reach the result: ${r.warnings}", r.warnings.contains("الترخيم: جدول 8.3.1.2 يحتاج نسبة جساءة الكمرات alpha_fm، والبند 8.3.2 يحتاج حساب ترخيم وفق البند 24.2.2؛ لا هذا ولا ذاك منفَّذ، فالخدمة غير محسوبة"))
    }

    @Test
    fun `the English twin of the same warning is the whole sentence`() {
        val r = twoWay()
        assertTrue("the English twin did not reach the result: ${r.warningsEn}", r.warningsEn?.contains("Table 8.3.1.2 needs the beam stiffness ratio alpha_fm and 8.3.2 a calculated deflection per 24.2.2; neither is implemented, so serviceability is not assessed") == true)
    }
}
