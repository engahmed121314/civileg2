package com.civileg.app.domain.calculations

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence the column pages print beside the slenderness comparison.
 *
 * What it must say: the number applied is the limit for a column not braced against sidesway, with its clause, and the
 * braced criterion needs M1 and M2 which the page does not take. What it must not do: call the column unbraced.
 */
class SlendernessCriterionTest {

    @Test
    fun theTiedSentenceNamesTheCriterionAndWhatTheOtherOneNeeds() {
        val en = SlendernessCriterion.english("SBC 304-CR-18 6.2.5(a)", 22.0, spiral = false)
        assertTrue(en, en.contains("22"))
        assertTrue(en, en.contains("SBC 304-CR-18 6.2.5(a)"))
        assertTrue(en, en.contains("not braced against sidesway"))
        assertTrue(en, en.contains("34 + 12(M1/M2)"))
        assertTrue(en, en.contains("does not mean the column is unbraced"))
        assertTrue(en, en.contains("takes neither"))
    }

    @Test
    fun theSpiralValueIsStatedAsQuotedAndNotVerified() {
        val en = SlendernessCriterion.english("ACI 318 22.4.2.1", 28.0, spiral = true)
        assertTrue(en, en.contains("28"))
        assertTrue(en, en.contains("as quoted and not verified"))
        assertTrue(en, !en.contains("22.4.2.1)"))
    }

    @Test
    fun theArabicSentenceSaysTheSameThing() {
        val ar = SlendernessCriterion.arabic("SBC 304-CR-18 6.2.5(a)", 22.0, spiral = false)
        assertTrue(ar, ar.contains("حد النحافة المطبَّق"))
        assertTrue(ar, ar.contains("غير المقيَّد ضد الإزاحة الجانبية"))
        assertTrue(ar, ar.contains("34 + 12(M1/M2)"))
        assertTrue(ar, ar.contains("ولا يعني هذا السطر أن العمود غير مقيَّد"))
    }
}
