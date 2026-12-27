package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The self-weight warning says where its unit weight comes from, and says it whole.
 *
 * The ECP flat slab page discloses that 25 kN/m3 is the app's value; the SBC pages printed 24 kN/m3 as a bare fact, so a
 * reader could take it for a value the code gives. Two pages that disclose the same kind of constant in different words
 * is how a reader concludes they are different constants - and here they are different numbers, which makes saying where
 * each one comes from the whole point. The assertion is the exact sentence the notes card renders, in both languages.
 */
class SBCSelfWeightDisclosureTest {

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
    fun `the Arabic self-weight warning names the unit weight as the app's and not the code's`() {
        val r = twoWay()
        assertTrue("the warning did not reach the result: ${r.warnings}", r.warnings.contains("الحمل الميت 4.00 kN/m2 أقل من وزن البلاطة الذاتي 4.80 kN/m2 (h = 200 مم عند 24 kN/m3، وهي قيمة التطبيق للوزن النوعي للخرسانة المسلحة، غير منسوبة إلى الكود): تأكد من إدخال الوزن الذاتي"))
    }

    @Test
    fun `the English twin says the same in the same order`() {
        val r = twoWay()
        assertTrue("the English twin did not reach the result: ${r.warningsEn}", r.warningsEn?.contains("Dead load 4.00 kN/m2 is below the slab self-weight 4.80 kN/m2 (h = 200 mm at 24 kN/m3, the app's reinforced concrete unit weight and not a value attributed to the code): confirm that self-weight is included") == true)
    }
}
