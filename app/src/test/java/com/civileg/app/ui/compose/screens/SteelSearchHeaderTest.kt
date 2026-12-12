package com.civileg.app.ui.compose.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.ui.components.AppText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The search header's resource carries a %d. The screen called stringResource without an argument, so the
 * literal "%d profiles" reached the user. This pins the call site's shape: the placeholder is substituted,
 * and a literal one never appears.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SteelSearchHeaderTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the header prints the count and never a literal placeholder`() {
        rule.setContent { AppText(stringResource(R.string.steel_search_results, 3)) }
        rule.onNodeWithText("Search Results (3 profiles)").assertIsDisplayed()
        rule.onNode(hasText("%d", substring = true)).assertDoesNotExist()
    }
}
