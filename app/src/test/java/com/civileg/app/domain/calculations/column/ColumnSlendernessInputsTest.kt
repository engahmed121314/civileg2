package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A blank bracing condition or end condition must render the slenderness row as NOT ASSESSED, naming what is missing.
 * It must never render as a number with a short/slender tag: that is the failure the row exists to prevent.
 */
class ColumnSlendernessInputsTest {

    @Test
    fun blank_bracing_and_blank_end_condition_name_both_missing_inputs() {
        val reason = ColumnSlendernessInputs.missingReason("", "")
        assertNotNull(reason)
        assertTrue(reason!!.startsWith("Not assessed:"))
        assertTrue("names the bracing input", reason.contains("bracing"))
        assertTrue("names the end condition input", reason.contains("end condition"))
    }

    @Test
    fun a_missing_end_condition_names_only_that_input() {
        val reason = ColumnSlendernessInputs.missingReason(ColumnSlendernessInputs.BRACED, "")
        assertNotNull(reason)
        assertTrue(reason!!.contains("end condition"))
        assertTrue("must not claim bracing is missing", !reason.contains("bracing"))
    }

    @Test
    fun both_inputs_present_is_assessed() {
        assertNull(ColumnSlendernessInputs.missingReason(ColumnSlendernessInputs.UNBRACED, ColumnSlendernessInputs.FIXED_PINNED))
    }

    @Test
    fun an_unrecognised_value_is_treated_as_missing() {
        assertNotNull(ColumnSlendernessInputs.missingReason("braced", ColumnSlendernessInputs.FIXED_FIXED))
    }

    @Test
    fun alpha_pairs_follow_eq_6_35s_range_of_1_to_10() {
        assertEquals(1.0 to 1.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_FIXED))
        assertEquals(1.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.FIXED_PINNED))
        assertEquals(10.0 to 10.0, ColumnSlendernessInputs.alphas(ColumnSlendernessInputs.PINNED_PINNED))
        assertNull(ColumnSlendernessInputs.alphas(""))
    }
}
