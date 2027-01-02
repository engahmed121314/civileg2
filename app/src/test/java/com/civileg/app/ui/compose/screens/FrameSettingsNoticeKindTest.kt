package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which sentence a reopened frame gets, from the two facts the codec computes.
 *
 * A record that carries a settings block had its settings read back; a record that predates the block carries none of
 * them, so every load-bearing setting stands at the app default. The two are different facts and the page used to say
 * neither: the review machinery existed in the view model and nothing on the screen read it.
 */
class FrameSettingsNoticeKindTest {

    @Test
    fun a_record_whose_block_was_read_back_says_so_even_when_nothing_is_missing() {
        assertEquals(
            FrameSettingsNoticeKind.RESTORED,
            frameSettingsNoticeKind(hadBlock = true, remaining = emptyList())
        )
    }

    @Test
    fun a_record_whose_block_was_read_back_but_dropped_a_key_still_says_it_was_restored() {
        assertEquals(
            FrameSettingsNoticeKind.RESTORED,
            frameSettingsNoticeKind(hadBlock = true, remaining = listOf("designCode", "eSteel"))
        )
    }

    @Test
    fun a_record_that_predates_the_block_gets_the_legacy_sentence_not_the_restored_one() {
        assertEquals(
            FrameSettingsNoticeKind.LEGACY_RECORD,
            frameSettingsNoticeKind(hadBlock = false, remaining = listOf("designCode", "columnBracing"))
        )
    }

    @Test
    fun no_block_and_nothing_blocking_prints_nothing_rather_than_claiming_the_record_was_read() {
        // Cannot occur - no block means every load-bearing key is missing - so the safe reading of a state that should
        // not exist is silence, not a claim about the record.
        assertEquals(
            FrameSettingsNoticeKind.NONE,
            frameSettingsNoticeKind(hadBlock = false, remaining = emptyList())
        )
    }
}
