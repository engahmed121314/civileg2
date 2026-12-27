package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deflection sentence is proven on the path that prints it, not only at the builder.
 *
 * SBCAdvancedSlab.designSlab is what the advanced design screen calls; it routes a one-way slab into SBCOneWaySlab,
 * which puts the builder's sentence straight into the result's warnings. This test drives that call and reads the
 * warnings a page would render, so a change that keeps the sentence right and the wiring wrong cannot pass.
 */
class SBCOneWayDeflectionWarningPathTest {

    private fun thinOneWay(): AdvancedSlabResult = SBCAdvancedSlab().designSlab(
        SlabType.OneWay(150.0, 5.0, 2.0, EdgeCondition.SIMPLY_SUPPORTED),
        25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE,
        SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15
    )

    @Test
    fun `the Arabic warning the screen prints names the owner clause beside the calculation clause`() {
        val r = thinOneWay()
        // h = 150 mm against Table 7.3.1.1's 5000/20 x (0.4 + 420/700) = 250 mm, so the calculation is required.
        val ar = r.warnings.firstOrNull { it.contains("غير منفَّذ") } ?: ""
        assertTrue("no required-deflection warning reached the result: ${r.warnings}", ar.isNotEmpty())
        assertTrue("owner clause 7.3.2 missing from the printed Arabic warning: $ar", ar.contains("7.3.2"))
        assertTrue("calculation clause missing from the printed Arabic warning: $ar", ar.contains("24.2"))
    }

    @Test
    fun `the English twin of the same warning carries both clauses`() {
        val r = thinOneWay()
        val en = r.warningsEn?.firstOrNull { it.contains("is not implemented here") } ?: ""
        assertTrue("no English twin reached the result: ${r.warningsEn}", en.isNotEmpty())
        assertTrue("owner clause missing from the printed English warning: $en", en.contains("SBC 304 7.3.2"))
        assertTrue("calculation clause missing from the printed English warning: $en", en.contains("SBC 304 24.2"))
    }
}
