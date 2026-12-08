package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The footing page now renders four footing bodies that it does not own. Each of those bodies
 * scrolls, and the page's own body scrolls too. Compose does not fail that at compile time: it
 * throws at runtime, the first time the nested body is measured. A compile, and therefore the CI
 * compile job, cannot tell a correct wiring from this defect.
 *
 * So this renders the shipped container ([FootingPageShell]) and the shipped selector
 * ([FootingTypeSelector]) with a scrolling body on both sides of the switch, selects Strap, and
 * asserts the page still composes and shows the body it selected. If the shell ever puts one body
 * inside the other, or the selector loses a type, this test fails instead of a man's screen.
 *
 * What it does not reach: the mapping from a type to its real content composable, and the Hilt
 * ViewModels those bodies need. It drives the container, not the whole screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FootingPageShellTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun selectingStrapRendersItsBodyInsideThePage() {
        rule.setContent {
            MaterialTheme {
                var type by remember { mutableStateOf(CalculatorEngine.FootingType.ISOLATED) }
                FootingPageShell(
                    selectedType = type,
                    onTypeSelected = { type = it },
                    nativeBody = {
                        LazyColumn(modifier = Modifier.fillMaxSize().testTag("native_body")) {
                            item { Text("single footing body") }
                        }
                    },
                    embeddedBody = { selected ->
                        LazyColumn(modifier = Modifier.fillMaxSize().testTag("embedded_body_" + selected.name)) {
                            item { Text("embedded body") }
                        }
                    }
                )
            }
        }

        rule.onNodeWithTag("native_body").assertExists()

        rule.onNodeWithTag("footing_type_selector").performClick()
        rule.waitForIdle()

        CalculatorEngine.FootingType.values().forEach { type ->
            rule.onNodeWithTag("footing_type_option_" + type.name).assertExists()
        }

        rule.onNodeWithTag("footing_type_option_STRAP").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("embedded_body_STRAP").assertExists()
        rule.onNodeWithTag("native_body").assertDoesNotExist()
    }
}
