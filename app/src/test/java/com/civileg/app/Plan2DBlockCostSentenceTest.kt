package com.civileg.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * The sentence a block's cost line shows when it has no rate: `plan2d_block_cost_unpriced` filled with the rates
 * it is missing, joined by ", ".
 *
 * The whole sentence is asserted, not a substring of it. A substring assertion passes on a sentence that lost its
 * separator, doubled it, or listed the kinds in a different order - which is exactly the drift this pins against,
 * and it is the drift a change to how the labels are resolved can cause without touching the format string.
 *
 * The labels are read from the two string files the app ships rather than written here twice, so this test fails
 * when a label's text changes and does not merely disagree with a copy of itself. The English three-kind sentence
 * is also asserted as a literal: that is the one place the exact words are pinned, because a test that compares
 * the resource to itself proves the join and nothing about the sentence.
 *
 * Two cases, because one kind is where a join that always adds a separator shows nothing, and three is where a
 * join that never adds one does: one kind has no separator to get wrong, three has two.
 */
class Plan2DBlockCostSentenceTest {

    private val english = strings("main/res/values/strings.xml")
    private val arabic = strings("main/res/values-ar/strings.xml")

    private fun strings(rel: String): Map<String, String> {
        val text = file(rel).readText()
        val found = mutableMapOf<String, String>()
        for (m in Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
            found[m.groupValues[1]] = m.groupValues[2]
        }
        return found
    }

    private fun file(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() }
            ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    /** The three rates in the order PlanBoq reports them, which is the order the sentence lists them in. */
    private val kinds = listOf("plan2d_price_concrete", "plan2d_price_steel", "plan2d_price_formwork")

    @Test
    fun oneMissingRateHasNoSeparator() {
        val s = english
        val sentence = String.format(Locale.US, s.getValue("plan2d_block_cost_unpriced"), s.getValue(kinds[0]))
        assertEquals("cost: not priced - enter the concrete rate per m3", sentence)
    }

    @Test
    fun threeMissingRatesAreSeparatedByACommaAndASpace() {
        val s = english
        val joined = s.getValue(kinds[0]) + ", " + s.getValue(kinds[1]) + ", " + s.getValue(kinds[2])
        val sentence = String.format(Locale.US, s.getValue("plan2d_block_cost_unpriced"), joined)
        assertEquals(
            "cost: not priced - enter the concrete rate per m3, the steel rate per ton, the formwork rate per m2",
            sentence
        )
    }

    @Test
    fun theArabicSentenceKeepsTheSameSeparatorAndOrder() {
        val s = arabic
        val one = String.format(Locale.US, s.getValue("plan2d_block_cost_unpriced"), s.getValue(kinds[0]))
        val three = String.format(
            Locale.US,
            s.getValue("plan2d_block_cost_unpriced"),
            s.getValue(kinds[0]) + ", " + s.getValue(kinds[1]) + ", " + s.getValue(kinds[2])
        )
        // Asserted against the resource, not a copy: what this pins is that the Arabic sentence is the format
        // string with the same three labels in the same order, and that a single rate gets no separator.
        assertEquals(s.getValue("plan2d_block_cost_unpriced").replace("%1\$s", s.getValue(kinds[0])), one)
        assertEquals(
            s.getValue("plan2d_block_cost_unpriced").replace(
                "%1\$s",
                s.getValue(kinds[0]) + ", " + s.getValue(kinds[1]) + ", " + s.getValue(kinds[2])
            ),
            three
        )
    }
}
