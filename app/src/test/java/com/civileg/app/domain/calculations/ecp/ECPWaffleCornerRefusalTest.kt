package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A corner head is refused for the polar moment the print does not give, and the refusal says so with sources.
 *
 * ECP 203-2025 carries the interior polar moment (Eq 6-23 with Fig 6-14), the edge one (Eq 6-24a with C_AB from
 * Eq 6-24b and Fig 6-15) and the corner strip widths (Fig 6-13) - and no polar moment for a corner section. The widths
 * are an input to the moment transfer; J is what turns the moment into a stress. So the corner is refused whatever the
 * page enters, and the sentence states what the code gives and does not give rather than that something is unavailable.
 *
 * Before this, the corner fell through to the edge refusal, whose sentence said the edge geometry was not established
 * from the print - which stopped being true when the edge section was read, and said nothing about the corner at all.
 */
class ECPWaffleCornerRefusalTest {

    private fun reasonAt(position: ColumnPosition, offsetMm: Double?): String =
        ECPWaffleSlabDesign().design(
            WaffleSlabDesign.WaffleSlabInput(
                supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
                columnPlacement = ColumnPlacement(position, offsetMm)
            )
        ).refusalReason ?: ""

    @Test
    fun `a corner column is refused with the four facts and their sources`() {
        val reason = reasonAt(ColumnPosition.CORNER, 100.0)
        assertTrue("a refusal has to exist: $reason", reason.isNotEmpty())
        assertTrue("it names the interior expression: $reason",
            reason.contains("Eq 6-23") || reason.contains("6-23"))
        assertTrue("and the figure that draws that section: $reason",
            reason.contains("Fig 6-14") || reason.contains("6-14"))
        assertTrue("and the edge expression: $reason",
            reason.contains("Eq 6-24a") || reason.contains("6-24أ"))
        assertTrue("and the corner widths the code does give: $reason",
            reason.contains("Fig 6-13") || reason.contains("6-13"))
        assertTrue("and that no corner polar moment exists: $reason",
            reason.contains("no polar moment for a corner section") ||
                reason.contains("لا يعطي عزماً قطبياً لقطاع الركن"))
    }

    @Test
    fun `it says what an engineer does next, not only that the case is closed`() {
        val reason = reasonAt(ColumnPosition.CORNER, 100.0)
        assertTrue("the next step has to be in the sentence: $reason",
            reason.contains("until a printed expression for the corner section exists") ||
                reason.contains("حتى يوجد نص مطبوع لقطاع الركن"))
    }

    @Test
    fun `a corner is refused even with the free-edge distance entered, and carries no head check`() {
        val result = ECPWaffleSlabDesign().design(
            WaffleSlabDesign.WaffleSlabInput(
                supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS,
                columnPlacement = ColumnPlacement(ColumnPosition.CORNER, 100.0)
            )
        )
        assertTrue("entering the distance does not make a corner checkable: ${result.refusalReason}",
            !result.refusalReason.isNullOrEmpty())
        assertNull("a refused corner carries no head check", result.headPunching)
    }
}
