package com.civileg.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import com.civileg.app.ui.compose.screens.FrameSettingsNoticeBanner
import com.civileg.app.ui.compose.screens.FrameSettingsNoticeKind
import com.civileg.app.ui.theme.CivilEngineerPremiumTheme
import org.junit.Rule
import org.junit.Test

/**
 * The notice a reopened frame carries is on the page, in the wording its record earns.
 *
 * The review machinery has existed in the view model since the settings block landed - settingsReview,
 * settingsReviewRemaining, verdictTrusted - and nothing on the screen read it, so a record could reopen with every
 * load-bearing setting at the app default and the page said nothing. This asserts what a reader sees: the restored
 * sentence for a record whose block was read back, the legacy sentence for one that predates it, and nothing at all
 * when there is no record.
 *
 * Runs on the device in the page-artifact and unit-test jobs; it is not a Robolectric render, so the text it asserts
 * is the text the app draws.
 */
class FrameSettingsNoticeBannerTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun a_restored_record_prints_the_restored_sentence() {
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = false) {
                FrameSettingsNoticeBanner(kind = FrameSettingsNoticeKind.RESTORED, remaining = emptyList())
            }
        }
        rule.onNodeWithText(
            "Settings restored from the saved record: every setting the verdict depends on was read back.",
            substring = true
        ).assertIsDisplayed()
    }

    @Test
    fun a_legacy_record_prints_the_legacy_sentence_and_names_the_keys() {
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = false) {
                FrameSettingsNoticeBanner(
                    kind = FrameSettingsNoticeKind.LEGACY_RECORD,
                    remaining = listOf("designCode", "eSteel")
                )
            }
        }
        rule.onNodeWithText("saved before settings were stored with it", substring = true).assertIsDisplayed()
        rule.onNodeWithText("designCode, eSteel", substring = true).assertIsDisplayed()
    }

    @Test
    fun no_notice_is_drawn_when_there_is_nothing_to_say() {
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = false) {
                FrameSettingsNoticeBanner(kind = FrameSettingsNoticeKind.NONE, remaining = emptyList())
            }
        }
        rule.onAllNodesWithTag("frame_settings_notice").assertCountEquals(0)
    }
}
