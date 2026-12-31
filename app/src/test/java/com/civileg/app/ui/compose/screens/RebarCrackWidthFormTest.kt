package com.civileg.app.ui.compose.screens

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.civileg.app.R
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.viewmodel.RebarToolViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RebarCrackWidthFormTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val fieldIds = listOf(
        R.string.rebar_section_width, R.string.rebar_section_depth, R.string.rebar_effective_depth,
        R.string.rebar_steel_area, R.string.rebar_dia_label, R.string.rebar_fcu_label,
        R.string.rebar_service_moment
    )

    private fun openCrackTab(): RebarToolViewModel {
        val model = RebarToolViewModel().apply { selectTab(4) }
        rule.setContent { MaterialTheme { RebarToolScreen(viewModel = model) } }
        return model
    }

    private fun label(id: Int) = rule.activity.getString(id)

    private fun calculate() {
        rule.onNodeWithText(label(R.string.rebar_calc_crack)).performScrollTo().performClick()
    }

    @Test fun freshFormDoesNotGiveAVerdictAndNamesMissingInputs() {
        val model = openCrackTab()
        calculate()
        rule.runOnIdle { assertNull("Nothing was entered, so no check should run", model.crackResult.value) }
        val fields = (fieldIds + R.string.rebar_exposure_class).joinToString { rule.activity.getString(it) }
        rule.onNodeWithText(fields, substring = true).assertExists()
    }

    @Test fun filledSectionWithoutAClassReachesTheEngineRefusal() {
        val model = openCrackTab()
        for ((id, value) in fieldIds.zip(listOf("250", "600", "544", "804", "16", "30", "130"))) {
            rule.onNode(hasSetTextAction() and (hasText(label(id)) or hasAnyDescendant(hasText(label(id))))).performScrollTo().performTextReplacement(value)
        }
        calculate()
        rule.runOnIdle {
            val result = checkNotNull(model.crackResult.value)
            assertNull(result.calculatedWidth)
            assertEquals(CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED, result.notComputed)
        }
        rule.onNodeWithText(label(R.string.rebar_crack_reason_no_class), substring = true).assertExists()
    }
}
