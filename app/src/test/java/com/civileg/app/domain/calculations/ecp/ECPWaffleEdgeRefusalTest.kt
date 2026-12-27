package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edge refusal names what it is missing, not just that something is missing.
 *
 * The sentence used to say the edge geometry "is not established from the print". That was true when it was written and
 * is not true now: the edge section's polar moment is read from 6-24a with C_AB from 6-24b and C_CD from Fig 6-15's
 * dimension chain. What is still missing is the free-edge distance that Fig 6-13's edge and corner b0 widths are limited
 * by, and the page collects the column's position without it (WaffleSlabScreen builds ColumnPlacement(position) with no
 * offset). A refusal that names that is worth more than one that says the geometry is unknown, because the next reader
 * knows exactly which input to add.
 *
 * The assertion is the whole sentence in whichever language the locale helper returns, so a reworded or truncated
 * refusal fails here.
 */
class ECPWaffleEdgeRefusalTest {

    private val en = "edge and corner columns: the edge section's polar moment is now read from the print - Eq 6-24a " +
        "with C_AB from Eq 6-24b and C_CD from Fig 6-15's dimension chain - but the strip width b0 that feeds the " +
        "transfer in Fig 6-13's edge and corner cases is limited by the distance from the column face to the free " +
        "edge, and this page does not collect that distance. An edge head designed on a guessed distance is worse " +
        "than a refusal, so the edge and corner cases stay refused until that distance is an input"

    private val ar = "العمود الطرفي أو الركني: العزم القطبي للقطاع الطرفي أصبح مقروءاً من الطبعة - المعادلة 6-24أ مع " +
        "C_AB من المعادلة 6-24ب و C_CD من سلسلة أبعاد الشكل 6-15 - أما عرض الشريحة b0 الذي يدخل في النقل في حالتي " +
        "الطرف والركن بالشكل 6-13 فيحدده البعد من وجه العمود إلى الحافة الحرة، والصفحة لا تطلب هذا البعد. تصميم رأس " +
        "طرفي على مسافة مخمّنة أسوأ من رفضه، فيبقى الرفض حتى يصبح هذا البعد مُدخلاً"

    private fun reasonAt(position: ColumnPosition): String =
        ECPWaffleSlabDesign().design(
            WaffleSlabDesign.WaffleSlabInput(
                supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
                columnPlacement = ColumnPlacement(position)
            )
        ).refusalReason ?: ""

    @Test
    fun `an edge column is refused for the free-edge distance the page does not collect`() {
        val reason = reasonAt(ColumnPosition.EDGE)
        assertTrue("the refusal is neither of the expected sentences: $reason", reason == en || reason == ar)
    }

    @Test
    fun `a corner column is refused for the same distance`() {
        val reason = reasonAt(ColumnPosition.CORNER)
        assertTrue("the corner refusal is neither of the expected sentences: $reason", reason == en || reason == ar)
    }
}
