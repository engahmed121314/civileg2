package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The required-deflection sentence is asserted whole, not by substring.
 *
 * A containment assertion passed on the sentence that had the gap: it checked that the Arabic mentioned 24.2 and never
 * checked what else the sentence said, so a member clause missing from it read as a pass. These assertions compare the
 * exact string, so a dropped clause, a reordered clause or a reworded clause all fail.
 *
 * The expected strings are the sentences this code produces for one fixed input; when a sentence is meant to change,
 * the literal changes with it, deliberately.
 */
class DeflectionNoteOwnerClauseTest {

    private fun note(twoWay: Boolean) = DeflectionNote.thickness(
        DesignCode.SBC, twoWay,
        providedMm = 150.0,
        requiredMm = 250.0,
        basis = "Table 7.3.1.1 l/20 x (0.4 + fy/700)",
        site = "DeflectionNoteOwnerClauseTest"
    )

    @Test
    fun `one-way sentence names the owner clause then the calculation clause, in both languages`() {
        val n = note(twoWay = false)
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h = 150 mm < 250 mm, so the calculated deflection of SBC 304 7.3.2, per SBC 304 24.2, is required and is not implemented here", n.text)
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h 150 مم أقل من 250 مم، فحساب الترخيم للمنشأ SBC 304 7.3.2، وفق SBC 304 24.2، مطلوب وغير منفَّذ هنا", n.textAr)
    }

    @Test
    fun `two-way sentence names 8_3_2 then 24_2_2, in both languages`() {
        val n = note(twoWay = true)
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h = 150 mm < 250 mm, so the calculated deflection of SBC 304 8.3.2, per SBC 304 24.2.2, is required and is not implemented here", n.text)
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h 150 مم أقل من 250 مم، فحساب الترخيم للمنشأ SBC 304 8.3.2، وفق SBC 304 24.2.2، مطلوب وغير منفَّذ هنا", n.textAr)
    }

    @Test
    fun `the exempt sentence is unchanged and still names the owner`() {
        val n = DeflectionNote.thickness(
            DesignCode.SBC, false, providedMm = 300.0, requiredMm = 250.0,
            basis = "Table 7.3.1.1 l/20 x (0.4 + fy/700)", site = "DeflectionNoteOwnerClauseTest"
        )
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h = 300 mm >= 250 mm, so the deflection calculation is exempt (SBC 304 7.3.2)", n.text)
        assertEquals("Table 7.3.1.1 l/20 x (0.4 + fy/700): h 300 مم ≥ 250 مم، فحساب الترخيم معفى (SBC 304 7.3.2)", n.textAr)
    }
}
