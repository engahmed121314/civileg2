package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The refusal an unbraced slender ECP column gets, in both languages.
 *
 * ECP 203-2025 6-4-6-3 takes a sway column's second-order moment from the storey - Madd = P x delta_av (Eq [6-40])
 * with delta_av = sum(delta)/n (Eq [6-41]) - and a single-column page cannot form it. The refusal has to name the
 * clause, the missing quantity and where the reader can supply it; a bare "not assessed" would be a bug report.
 */
class EcpSwaySecondOrderRefusalTest {

    private val text = EcpColumnRules.swaySecondOrderRefusal()

    @Test
    fun namesTheClauseAndBothEquations() {
        assertTrue("the clause must be named: $text", text.contains("6-4-6-3"))
        assertTrue("Eq 6-40 gives Madd", text.contains("6-40"))
        assertTrue("Eq 6-41 gives delta_av", text.contains("6-41"))
    }

    @Test
    fun saysWhatIsMissingAndWhereToSupplyIt() {
        assertTrue("the missing quantity must be named as a storey one: $text",
            text.contains("storey quantity") && text.contains("delta_av"))
        assertTrue("the reader must be told where the number exists: $text", text.contains("frames page"))
    }

    @Test
    fun carriesTheArabicSentenceToo() {
        assertTrue("an Arabic page must not print this refusal in English only",
            text.contains("\u0627\u0644\u0628\u0646\u062f 6-4-6-3"))
    }
}
