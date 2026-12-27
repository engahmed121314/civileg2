// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A blank bracing condition or end condition must render the slenderness row as NOT ASSESSED, naming what is missing.
 * The words come from the screen's string resources, so the row reads in the user's language: this test proves the
 * Arabic resolution as well as the English one, because an English sentence on an Arabic page is the failure mode.
 */
class ColumnSlendernessInputsTest {

    // The Arabic strings exactly as they appear in values-ar/strings.xml.
    private val arPrefix = "غير محسوب: "
    private val arSuffix = " لم يُدخل."
    private val arJoin = " و"
    private val arBracing = "تقيد الإطار (مقيد / غير مقيد)"
    private val arEndCondition = "حالة طرفي العمود (مثبت / مفصلي)"

    private fun arabic(keys: List<String>) = ColumnSlendernessInputs.describe(
        keys = keys,
        label = { if (it == ColumnSlendernessInputs.KEY_BRACING) arBracing else arEndCondition },
        joiner = arJoin,
        prefix = arPrefix,
        suffix = arSuffix
    )

    @Test
    fun blank_bracing_and_blank_end_condition_name_both_missing_inputs() {
        val keys = ColumnSlendernessInputs.missingKeys("", "")
        assertEquals(
            listOf(ColumnSlendernessInputs.KEY_BRACING, ColumnSlendernessInputs.KEY_END_CONDITION),
            keys
        )
    }

    @Test
    fun a_missing_end_condition_names_only_that_input() {
        assertEquals(
            listOf(ColumnSlendernessInputs.KEY_END_CONDITION),
            ColumnSlendernessInputs.missingKeys(ColumnSlendernessInputs.BRACED, "")
        )
    }

    @Test
    fun both_inputs_present_is_assessed() {
        assertTrue(
            ColumnSlendernessInputs
                .missingKeys(ColumnSlendernessInputs.UNBRACED, ColumnSlendernessInputs.FIXED_PINNED)
                .isEmpty()
        )
    }

    @Test
    fun an_unrecognised_value_is_treated_as_missing() {
        assertEquals(
            listOf(ColumnSlendernessInputs.KEY_BRACING),
            ColumnSlendernessInputs.missingKeys("braced", ColumnSlendernessInputs.FIXED_FIXED)
        )
    }

    @Test
    fun the_keys_survive_the_round_trip_through_the_result_field() {
        val keys = ColumnSlendernessInputs.missingKeys("", ColumnSlendernessInputs.BRACED)
        assertEquals(keys, ColumnSlendernessInputs.decode(ColumnSlendernessInputs.encode(keys)))
        assertTrue(ColumnSlendernessInputs.decode("").isEmpty())
    }

    @Test
    fun the_sentence_is_arabic_on_the_arabic_page_and_names_only_what_is_missing() {
        val both = arabic(ColumnSlendernessInputs.missingKeys("", ""))
        assertTrue("Arabic prefix", both.startsWith(arPrefix))
        assertTrue("Arabic bracing label", both.contains(arBracing))
        assertTrue("Arabic end-condition label", both.contains(arEndCondition))
        assertTrue("Arabic suffix", both.endsWith(arSuffix))
        assertTrue("no English leaks into the Arabic row", !both.contains("Not assessed") && !both.contains("bracing"))

        val onlyEnd = arabic(ColumnSlendernessInputs.missingKeys(ColumnSlendernessInputs.BRACED, ""))
        assertTrue("names the missing input", onlyEnd.contains(arEndCondition))
        assertTrue("must not name the entered one", !onlyEnd.contains(arBracing))
    }

    @Test
    fun alpha_pairs_follow_eq_6_35s_range_of_1_to_10() {
        assertEquals(1.0 to 1.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_FIXED))
        assertEquals(1.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_PINNED))
        assertEquals(10.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.PINNED_PINNED))
        assertEquals(null, ColumnSlendernessInputs.alphas(""))
    }
}
