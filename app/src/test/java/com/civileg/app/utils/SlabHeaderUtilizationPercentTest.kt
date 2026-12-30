package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The slab drawing header prints the utilisation as a whole percent. It used to compute `(ratio * 100).toInt()`,
 * which truncates: a ratio of 0.9994 printed 99 on the sheet while the on-screen card printed 99.9% for the same
 * ratio. These tests fix the header's rule as rounding, and they also state the value the row got wrong - at 1.004
 * the old header already printed 100, so 1.004 is not the case that truncation breaks.
 */
class SlabHeaderUtilizationPercentTest {

    @Test fun headerPercentRoundsToNearestAndDoesNotTruncate() {
        assertEquals("A ratio of 0.9994 is one hundred per cent to the nearest whole percent; truncation prints 99.",
            100L, DesignNumberFormat.wholePercent(0.9994).toLong())
        assertEquals("A ratio of 0.994 rounds down to 99 per cent, so the rule is rounding and not a ceiling.",
            99L, DesignNumberFormat.wholePercent(0.994).toLong())
        assertEquals("A ratio of 0.99 is 99 per cent under either rule, so it cannot prove the change by itself.",
            99L, DesignNumberFormat.wholePercent(0.99).toLong())
        assertEquals("A ratio of 0.995 rounds up to 100 per cent at the tie.",
            100L, DesignNumberFormat.wholePercent(0.995).toLong())
    }

    @Test fun headerPercentAgreesWithTheCardsOneDecimalRuleAtOnePointZeroZeroFour() {
        assertEquals("A ratio of 1.004 is 100 per cent under both rules, so this patch changes nothing there.",
            100L, DesignNumberFormat.wholePercent(1.004).toLong())
        assertEquals("The card prints one decimal for the same ratio, and it rounds.", "100.4%", DesignNumberFormat.percent(1.004, 1))
        assertEquals("The header's old rule printed 99 for 0.9994; that is the value this patch removes.",
            99L, (0.9994 * 100.0).toInt().toLong())
    }
}
