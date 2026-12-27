package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deflection warning is asserted whole, on the path that prints it.
 *
 * SBCAdvancedSlab.designSlab is what the advanced design screen calls; it routes a one-way slab into SBCOneWaySlab,
 * which puts the builder's sentence straight into the result's warnings, which is what the notes card renders. These
 * assertions compare the exact warning strings, so a clause dropped anywhere between the builder and the printed
 * warning fails here even when the builder itself is right.
 */
class SBCOneWayDeflectionWarningPathTest {

    private fun thinOneWay(): AdvancedSlabResult = SBCAdvancedSlab().designSlab(
        SlabType.OneWay(150.0, 5.0, 2.0, EdgeCondition.SIMPLY_SUPPORTED),
        25.0, 420.0, 4.0, 2.0, null, LoadCombination.DEAD_LIVE,
        SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15
    )

    @Test
    fun `the Arabic warning the screen prints is the sentence with both clauses`() {
        // h = 150 mm against Table 7.3.1.1's 5000/20 x (0.4 + 420/700) = 250 mm, so the calculation is required.
        val r = thinOneWay()
        assertTrue("the warning did not reach the result: ${r.warnings}", r.warnings.contains("Table 7.3.1.1 l/20 x (0.4 + fy/700): h 150 مم أقل من 250 مم، فحساب الترخيم للمنشأ SBC 304 7.3.2، وفق SBC 304 24.2، مطلوب وغير منفَّذ هنا"))
    }

    @Test
    fun `the English twin of the same warning is the sentence with both clauses`() {
        val r = thinOneWay()
        assertTrue("the English twin did not reach the result: ${r.warningsEn}", r.warningsEn?.contains("Table 7.3.1.1 l/20 x (0.4 + fy/700): h = 150 mm < 250 mm, so the calculated deflection of SBC 304 7.3.2, per SBC 304 24.2, is required and is not implemented here") == true)
    }
}
