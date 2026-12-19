package com.civileg.app.ui.compose.screens

import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.entities.FrameAnalysisSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two wordings a reopened record's settings review can carry, and the rule that keeps a third out.
 *
 * A record written before the page kept its settings never names keys: the page cannot know which ones the
 * engineer had changed, so naming them would be a guess dressed as a list. A record that carries the block
 * but not every key names exactly the keys it does not state. A key the page cannot name in both languages
 * falls back to the first wording rather than printing a raw key at the engineer.
 */
class SettingsReviewNoticeTest {

    private fun decoded(hadBlock: Boolean, missing: List<String> = emptyList()) =
        FrameSettingsCodec.Decoded(
            settings = FrameAnalysisSettings(),
            missing = missing,
            invalid = emptyList(),
            hadBlock = hadBlock
        )

    @Test
    fun `no record open means no notice`() {
        assertEquals(SettingsNoticeState.None, settingsNoticeFor(null, emptyList()))
    }

    @Test
    fun `a record saved before the settings block says so and names no keys`() {
        assertEquals(
            SettingsNoticeState.NotRestored,
            settingsNoticeFor(decoded(hadBlock = false, missing = listOf("designCode", "columnBracing")), listOf("designCode", "columnBracing"))
        )
    }

    @Test
    fun `a record saved before the settings block stops asking once its keys are confirmed`() {
        assertEquals(SettingsNoticeState.None, settingsNoticeFor(decoded(hadBlock = false), emptyList()))
    }

    @Test
    fun `a record that carries the block names exactly the keys it does not state`() {
        val state = settingsNoticeFor(
            decoded(hadBlock = true, missing = listOf("columnBracing", "eSteel")),
            listOf("columnBracing", "eSteel")
        )
        assertTrue("expected the named-keys wording, got $state", state is SettingsNoticeState.KeysMissing)
        assertEquals(listOf("columnBracing", "eSteel"), (state as SettingsNoticeState.KeysMissing).keys)
    }

    @Test
    fun `a key the page cannot name falls back to the not-restored wording instead of a raw key`() {
        assertEquals(
            SettingsNoticeState.NotRestored,
            settingsNoticeFor(decoded(hadBlock = true, missing = listOf("someFutureSetting")), listOf("someFutureSetting"))
        )
    }

    @Test
    fun `a record whose keys are all confirmed shows nothing`() {
        assertEquals(SettingsNoticeState.None, settingsNoticeFor(decoded(hadBlock = true), emptyList()))
    }
}
