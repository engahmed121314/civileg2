package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A required-deflection note has to name the clause that required the calculation as well as the clause that defines
 * it. The Arabic sentence named only the calculation clause, so a reader told in Arabic which calculation to do was
 * never told which clause put them there.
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
    fun `one-way Arabic sentence names 7_3_2 as the owner beside 24_2`() {
        val n = note(twoWay = false)
        assertTrue("the calculation has to be required: ${n.textAr}", n.textAr.contains("مطلوب وغير منفَّذ هنا"))
        assertTrue("owner clause missing from the Arabic: ${n.textAr}", n.textAr.contains("7.3.2"))
        assertTrue("calculation clause missing from the Arabic: ${n.textAr}", n.textAr.contains("24.2"))
        assertTrue("owner has to be named as the one that required it: ${n.textAr}", n.textAr.contains("للمنشأ SBC 304 7.3.2"))
    }

    @Test
    fun `two-way Arabic sentence names 8_3_2 as the owner beside 24_2_2`() {
        val n = note(twoWay = true)
        assertTrue("owner clause missing from the Arabic: ${n.textAr}", n.textAr.contains("8.3.2"))
        assertTrue("calculation clause missing from the Arabic: ${n.textAr}", n.textAr.contains("24.2.2"))
        assertTrue("owner has to be named as the one that required it: ${n.textAr}", n.textAr.contains("للمنشأ SBC 304 8.3.2"))
    }

    @Test
    fun `the English sentence keeps both clauses`() {
        assertTrue(note(false).text.contains("of SBC 304 7.3.2, per SBC 304 24.2,"))
        assertTrue(note(true).text.contains("of SBC 304 8.3.2, per SBC 304 24.2.2,"))
    }

    @Test
    fun `the exempt sentence is untouched by the owner change`() {
        val n = DeflectionNote.thickness(
            DesignCode.SBC, false, providedMm = 300.0, requiredMm = 250.0,
            basis = "Table 7.3.1.1 l/20 x (0.4 + fy/700)", site = "DeflectionNoteOwnerClauseTest"
        )
        assertTrue(n.textAr.contains("معفى"))
        assertTrue(n.textAr.contains("7.3.2"))
    }
}
