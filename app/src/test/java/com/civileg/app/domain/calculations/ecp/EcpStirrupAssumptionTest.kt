package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 10 mm tie the advanced column page takes for granted, pinned against the code's own minimum.
 *
 * ECPAdvancedColumn.STIRRUP_DIA sets d' = cover + 10 mm, and every capacity check on that page is formed at that
 * effective depth. No clause fixes the 10: ECP 203-2025 6-4-7 asks a minimum tie of max(8 mm, bar/4), and the page's
 * bars do not exceed 25 mm, so the code minimum here is 8 mm. The app's floor is the stricter of the two, which is the
 * only reason a silent 10 mm is acceptable at all - so this pins it, and a later edit that lowers the floor below the
 * code's minimum fails here instead of printing a depth the code would not allow.
 */
class EcpStirrupAssumptionTest {

    @Test
    fun `the app's tie floor is not below the code minimum for any bar this page selects`() {
        for (bar in listOf(12.0, 16.0, 20.0, 22.0, 25.0)) {
            val codeMinimum = EcpColumnRules.tieMinDia(bar)
            assertTrue(
                "STIRRUP_DIA ${ECPAdvancedColumn.STIRRUP_DIA} mm is below the ECP 6-4-7 minimum $codeMinimum mm for a $bar mm bar",
                ECPAdvancedColumn.STIRRUP_DIA >= codeMinimum
            )
        }
    }

    @Test
    fun `the floor is the app's and not the code's`() {
        // 8 mm is the code's floor for a small bar; the app takes 10. If this ever reads 8.0 the printed note's
        // wording ("the stricter of the two") stops being true and the note has to change with it.
        assertTrue(
            "the app's floor must stay above the code's 8 mm floor, or the note printed beside d' is wrong",
            ECPAdvancedColumn.STIRRUP_DIA > EcpColumnRules.tieMinDia(12.0)
        )
    }
}
